package com.focusword.app

import android.content.Context
import android.os.Build
import android.os.Process
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.android.AdbMdns
import java.net.NetworkInterface
import java.security.KeyPairGenerator
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.math.BigInteger
import java.util.Date
import java.util.concurrent.TimeUnit
import java.io.File
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.bouncycastle.asn1.ASN1Encodable
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERNull
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator

/** A user-paired connection to this phone. The only supported operations are suspend and restore. */
internal class LocalPackageControl(private val app: Context) {
    private val ownPackage = app.packageName
    private val prefs = app.getSharedPreferences("local_package_control", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val manager by lazy { Connection(File(app.noBackupFilesDir, "local-adb-identity")) }
    @Volatile private var connectedPort = 0
    val configured get() = Build.VERSION.SDK_INT >= 30 && prefs.getInt("port", 0) in 1024..65535
    val ready get() = connectedPort != 0 && manager.isConnected

    suspend fun pairWithCode(code: String) {
        require(code.matches(Regex("[0-9]{6}")))
        val pairingPort = discoverPort(AdbMdns.SERVICE_TYPE_TLS_PAIRING)
        val connectionPort = discoverPort(AdbMdns.SERVICE_TYPE_TLS_CONNECT)
        connect(pairingPort, code, connectionPort)
    }

    private suspend fun discoverPort(type: String): Int {
        val result = CompletableDeferred<Int>()
        val discovery = AdbMdns(app, type) { host, port ->
            val local = host != null && (host.isLoopbackAddress ||
                runCatching { NetworkInterface.getByInetAddress(host) != null }.getOrDefault(false))
            if (local && port in 1024..65535 && port != 5555) result.complete(port)
        }
        try {
            discovery.start()
            return withTimeout(6000) { result.await() }
        } finally {
            discovery.stop()
        }
    }

    suspend fun connect(pairingPort: Int?, pairingCode: String, connectionPort: Int) = request {
        check(Build.VERSION.SDK_INT >= 30) { "本机无线调试需要 Android 11 或以上" }
        require(connectionPort in 1024..65535 && connectionPort != 5555)
        if (pairingPort != null) {
            require(pairingPort in 1024..65535 && pairingPort != connectionPort && pairingPort != 5555)
            require(pairingCode.matches(Regex("[0-9]{6}")))
            val paired = try {
                manager.pair(LOOPBACK, pairingPort, pairingCode)
            } catch (error: Exception) {
                throw LocalAuthorizationException("无法完成系统配对。请确认系统配对窗口仍打开，并核对配对端口与配对码。", error)
            }
            if (!paired) throw LocalAuthorizationException("系统未接受配对。请重新生成配对码后重试。")
        }
        ensureConnected(connectionPort)
        check(prefs.edit().putInt("port", connectionPort).commit()) { "未能保存连接端口" }
    }

    suspend fun reconnect() {
        check(configured)
        try {
            request { ensureConnected(prefs.getInt("port", 0)) }
        } catch (_: LocalAuthorizationException) {
            val currentPort = discoverPort(AdbMdns.SERVICE_TYPE_TLS_CONNECT)
            connect(null, "", currentPort)
        }
    }

    suspend fun setSuspended(pkg: String, suspended: Boolean) = request {
        require(pkg.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")))
        require(pkg != ownPackage && pkg != "com.focusword.app" && pkg != "moe.shizuku.privileged.api" &&
            !pkg.startsWith("com.android.") && !pkg.startsWith("com.maimemo."))
        check(configured) { "请先完成本机无线调试授权" }
        ensureConnected(prefs.getInt("port", 0))
        val operation = if (suspended) "suspend" else "unsuspend"
        val user = Process.myUid() / 100000
        try {
            manager.openStream("shell:cmd package $operation --user $user $pkg").use { stream ->
                stream.openInputStream().use { input ->
                    val buffer = ByteArray(256)
                    var bytes = 0
                    while (true) {
                        val size = input.read(buffer)
                        if (size < 0) break
                        bytes += size
                        check(bytes <= 4096) { "系统返回超出预期" }
                    }
                }
            }
        } catch (error: IOException) {
            // adbd can close a short-lived shell stream before the client reads its output.
            // Only accept that outcome if PackageManager confirms the requested final state.
            if (app.packageManager.isPackageSuspended(pkg) != suspended) throw error
        }
    }

    private suspend fun <T> request(block: () -> T): T =
        withTimeout(16000) {
            lock.withLock { runInterruptible(Dispatchers.IO) { block() } }
        }

    private fun ensureConnected(port: Int) {
        if (connectedPort == port && manager.isConnected) return
        connectedPort = 0
        manager.disconnect()
        val connected = try {
            manager.connect(LOOPBACK, port)
        } catch (error: Exception) {
            throw LocalAuthorizationException("无法连接无线调试。请核对无线调试首页的连接端口，确认本应用仍在已配对列表中。", error)
        }
        if (!connected) throw LocalAuthorizationException("系统尚未接受无线调试连接。请核对无线调试首页的连接端口。")
        connectedPort = port
    }

    private class Connection(identityFile: File) : AbsAdbConnectionManager() {
        private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        private val key: PrivateKey
        private val certificate: Certificate
        init {
            setApi(Build.VERSION.SDK_INT)
            setTimeout(7, TimeUnit.SECONDS)
            setThrowOnUnauthorised(true)
            if (!store.containsAlias(ALIAS)) {
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                    init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
                }.generateKey()
            }
            val secret = store.getKey(ALIAS, null) as SecretKey
            val file = AtomicFile(identityFile)
            val factory = CertificateFactory.getInstance("X.509")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            if (identityFile.exists()) {
                val encrypted = file.readFully()
                cipher.init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,encrypted.copyOfRange(0,12)))
                val clear = cipher.doFinal(encrypted,12,encrypted.size-12)
                val identity = try {
                    java.io.DataInputStream(ByteArrayInputStream(clear)).use { input ->
                        val encoded = ByteArray(input.readUnsignedShort()).also { input.readFully(it) }
                        val privateKey = try { KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(encoded)) }
                            finally { encoded.fill(0) }
                        privateKey to factory.generateCertificate(input)
                    }
                } finally { clear.fill(0) }
                key=identity.first
                certificate=identity.second
            } else {
                val generated = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
                key = generated.private
                val algorithm = AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption,DERNull.INSTANCE)
                val name = X500Name("CN=FocusWord Local ADB")
                val tbs = V3TBSCertificateGenerator().apply {
                    setSerialNumber(ASN1Integer(BigInteger(128,SecureRandom()).add(BigInteger.ONE)))
                    setSignature(algorithm)
                    setIssuer(name);setSubject(name)
                    setStartDate(Time(Date(System.currentTimeMillis()-60000)))
                    setEndDate(Time(Date(System.currentTimeMillis()+315360000000L)))
                    setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(generated.public.encoded))
                }.generateTBSCertificate()
                val signature = Signature.getInstance("SHA256withRSA").apply { initSign(key);update(tbs.encoded) }.sign()
                val encodedCertificate = DERSequence(arrayOf<ASN1Encodable>(tbs,algorithm,DERBitString(signature))).encoded
                certificate = factory.generateCertificate(ByteArrayInputStream(encodedCertificate))
                val encodedKey = key.encoded
                try {
                    val data=java.nio.ByteBuffer.allocate(2+encodedKey.size+encodedCertificate.size)
                        .putShort(encodedKey.size.toShort()).put(encodedKey).put(encodedCertificate).array()
                    try {
                        cipher.init(Cipher.ENCRYPT_MODE,secret)
                        check(cipher.iv.size==12)
                        val encrypted=cipher.iv+cipher.doFinal(data)
                        val output=file.startWrite()
                        try { output.write(encrypted);file.finishWrite(output) }
                        catch(e:Exception){file.failWrite(output);throw e}
                    } finally { data.fill(0) }
                } finally { encodedKey.fill(0) }
            }
        }
        override fun getPrivateKey(): PrivateKey = key
        override fun getCertificate(): Certificate = certificate
        override fun getDeviceName() = "FocusWord-local"
    }

    private companion object {
        const val ALIAS = "focusword.local_adb.wrap.v2"
        const val LOOPBACK = "127.0.0.1"
    }
}

internal class LocalAuthorizationException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)
