package com.focusword.app

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import rikka.shizuku.Shizuku

data class PackageControl(val text: String = "尚未开始系统暂停", val confirmed: Boolean = false)

/** One writer reconciles the persisted session and the write-ahead list after every transition. */
class SystemSuspension(private val app: Context, private val sessions: Flow<Session>,
                       private val currentSession: () -> Session,
                       private val today: () -> String, journalName: String = "system_suspension") {
    private val journal = app.getSharedPreferences(journalName, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val catalog = AppCatalog(app)
    internal val local = LocalPackageControl(app)
    private val status = MutableStateFlow(PackageControl())
    val state = status.asStateFlow()

    init {
        scope.launch {
            for (ignored in changes) {
                try { reconcile() } catch (e: Exception) {
                    status.value = PackageControl("系统暂停待处理：" + (e.message ?: "服务断开") +
                        "。请在设置检查本机无线调试连接。")
                }
            }
        }
        scope.launch {
            sessions.distinctUntilChanged().collect { retry() }
        }
        Shizuku.addBinderReceivedListenerSticky { retry() }
        Shizuku.addBinderDeadListener { retry() }
        Shizuku.addRequestPermissionResultListener { _, _ -> retry() }
    }

    fun retry() { changes.trySend(Unit) }

    fun authorize(): String = try {
        when {
            local.configured -> { retry(); "正在核对本机无线调试和系统暂停。" }
            !Shizuku.pingBinder() -> "请先打开 Shizuku 并启动服务。"
            !authorized() -> { Shizuku.requestPermission(964); "请在手机上允许背完就玩使用 Shizuku。" }
            else -> { retry(); "正在核对系统暂停状态。" }
        }
    } catch (_: Exception) { "无法连接 Shizuku，请重新启动后重试。" }

    fun authorized() = local.ready || shizukuAuthorized()

    private fun shizukuAuthorized() = runCatching { Shizuku.pingBinder() &&
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED && Shizuku.getUid() == 2000
    }.getOrDefault(false)

    private fun sessionTargets(): Set<String> {
        val session = currentSession()
        if (!session.active || session.recovery || session.day != today()) return emptySet()
        return session.restricted
    }

    private fun owned() = journal.getStringSet("owned", emptySet()).orEmpty().toSet()
    private fun record(names: Set<String>) {
        check(journal.edit().putStringSet("owned", names).commit()) { "恢复记录未保存" }
    }

    private fun suspended(pkg: String) = app.packageManager.getApplicationInfo(pkg, 0).flags and
        android.content.pm.ApplicationInfo.FLAG_SUSPENDED != 0

    fun needsRestore() = sessionTargets().isEmpty() && owned().isNotEmpty()

    private suspend fun reconcile() {
        val target = sessionTargets()
        val previous = owned()
        if (target.isEmpty() && previous.isEmpty()) {
            if (local.configured) {
                local.reconnect()
                status.value = PackageControl("本机无线调试已连接，可以开始专注")
            } else {
                status.value = PackageControl("尚未配对，请在设置连接本机无线调试")
            }
            return
        }
        status.value = PackageControl(if (target.isEmpty()) "正在恢复应用…" else "正在确认系统暂停…")
        if (local.configured) {
            val connected = runCatching { local.reconnect() }.isSuccess
            if (connected) {
                reconcilePackages(target,previous,local::setSuspended)
                return
            }
            check(shizukuAuthorized()) { "本机无线调试未连接，请在设置更新连接端口后重试" }
        }
        check(shizukuAuthorized()) { "请在设置完成本机无线调试配对" }
        val args = Shizuku.UserServiceArgs(ComponentName(app, SuspensionProbeService::class.java))
            .tag("focus-package-control").processNameSuffix("package_control").daemon(false).version(2)
        val ready = CompletableDeferred<ISuspensionProbe>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                ready.complete(ISuspensionProbe.Stub.asInterface(binder))
            }
            override fun onServiceDisconnected(name: ComponentName) {
                ready.completeExceptionally(IllegalStateException("控制服务已断开"))
            }
        }
        try {
            Shizuku.bindUserService(args, connection)
            val service = withTimeout(10000) { ready.await() }
            reconcilePackages(target,previous) { pkg, suspend -> service.changeSelectedPackage(pkg,suspend) }
        } finally {
            runCatching { Shizuku.unbindUserService(args, connection, true) }
        }
    }

    private suspend fun reconcilePackages(target:Set<String>,previous:Set<String>,
                                          setSuspended:suspend (String,Boolean)->Unit) {
            val safe = catalog.safeSelection(target)
            val errors = mutableListOf<String>()
            for (pkg in previous - safe) {
                try {
                    if (suspended(pkg)) {
                        setSuspended(pkg, false)
                        check(!suspended(pkg)) { "仍处于暂停状态" }
                    }
                    record(owned() - pkg)
                } catch (_: PackageManager.NameNotFoundException) { record(owned() - pkg) }
                catch (e: Exception) { errors.add("$pkg 恢复未确认") }
            }
            for (pkg in safe) {
                if (pkg !in sessionTargets()) { retry(); return }
                try {
                    if (!suspended(pkg)) {
                        record(owned() + pkg)
                        setSuspended(pkg, true)
                    }
                    check(suspended(pkg))
                } catch (e: Exception) { errors.add("$pkg 暂停未确认") }
            }
            check(errors.isEmpty()) { errors.joinToString("，") }
            check(safe == target) { "名单中存在受保护或不可见的应用，已放行" }
            if (sessionTargets() != target) { retry(); return }
            status.value = if (safe.isEmpty()) PackageControl("本次系统暂停已解除")
                else PackageControl("系统已确认暂停 ${safe.size} 个所选应用", true)
    }
}

val Context.packageControl: SystemSuspension
    get() = (applicationContext as FocusWordApplication).packageControl
