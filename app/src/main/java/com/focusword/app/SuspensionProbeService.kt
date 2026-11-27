package com.focusword.app

import android.os.Binder
import android.os.Process
import java.util.concurrent.TimeUnit

/** The shell-side verification interface accepts no package, user or command from the UI. */
class SuspensionProbeService : ISuspensionProbe.Stub() {
    private val fixture = "com.focusword.smoketest"

    override fun destroy() = kotlin.system.exitProcess(0)

    override fun setTestSuspended(suspended: Boolean): String {
        val operation = if (suspended) "suspend" else "unsuspend"
        return execute("/system/bin/cmd", "package", operation, "--user", callerUser(), fixture)
    }

    override fun tryTestLaunch(): String = execute(
        "/system/bin/am", "start", "--user", callerUser(), "-W", "-n", "$fixture/.MainActivity"
    )

    private fun callerUser(): String = (Binder.getCallingUid() / 100000).toString()

    override fun changeSelectedPackage(packageName: String, suspend: Boolean): String {
        require(packageName.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")))
        require(packageName != "com.focusword.app" && packageName != "moe.shizuku.privileged.api" &&
            !packageName.startsWith("com.android.") && !packageName.startsWith("com.maimemo."))
        return execute("/system/bin/cmd", "package", if (suspend) "suspend" else "unsuspend",
            "--user", callerUser(), packageName)
    }

    private fun execute(vararg args: String): String {
        check(Process.myUid() == 2000) { "请通过无线调试启动 Shizuku" }
        val process = ProcessBuilder(*args).redirectErrorStream(true).start()
        try {
            check(process.waitFor(8, TimeUnit.SECONDS)) { "系统命令超时" }
            val output = process.inputStream.bufferedReader().use { it.readText().take(2048) }
            check(process.exitValue() == 0) { output.take(240) }
            return output
        } finally {
            process.destroyForcibly()
        }
    }
}
