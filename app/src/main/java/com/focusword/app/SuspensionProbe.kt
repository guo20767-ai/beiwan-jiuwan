package com.focusword.app

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import rikka.shizuku.Shizuku

private object SuspensionProbe {
    private const val fixture = "com.focusword.smoketest"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val message = MutableStateFlow("用 FocusWord Test 检查系统暂停、启动与恢复。")
    val busy = MutableStateFlow(false)

    fun start(context: Context, restoreOnly: Boolean) {
        if (busy.value) return
        val prefs = context.getSharedPreferences("suspension_probe", Context.MODE_PRIVATE)
        busy.value = true
        scope.launch {
            val args = Shizuku.UserServiceArgs(ComponentName(context, SuspensionProbeService::class.java))
                .processNameSuffix("suspend_probe").daemon(false).version(1)
            val ready = CompletableDeferred<ISuspensionProbe>()
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    ready.complete(ISuspensionProbe.Stub.asInterface(binder))
                }
                override fun onServiceDisconnected(name: ComponentName) {
                    ready.completeExceptionally(IllegalStateException("Shizuku 已断开"))
                }
            }
            var bound = false
            try {
                check(Shizuku.pingBinder()) { "请先通过无线调试启动 Shizuku" }
                if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(963)
                    message.value = "请在 Shizuku 弹窗授权后，再点一次此按钮。"
                    return@launch
                }
                message.value = "正在连接 Shizuku…"
                Shizuku.bindUserService(args, connection)
                bound = true
                val service = withTimeout(10000) { ready.await() }
                message.value = withContext(Dispatchers.IO) {
                    val pm = context.packageManager
                    fun suspended() = pm.getApplicationInfo(fixture, 0).flags and
                        android.content.pm.ApplicationInfo.FLAG_SUSPENDED != 0
                    fun restore() {
                        service.setTestSuspended(false)
                        check(!suspended()) { "系统仍显示测试应用已暂停" }
                        check(prefs.edit().remove("pending").commit()) { "无法保存恢复结果" }
                    }
                    if (prefs.getBoolean("pending", false)) {
                        restore()
                        return@withContext "上次验证留下的测试应用已恢复，可以重新验证。"
                    }
                    if (restoreOnly) return@withContext "没有本应用待恢复的测试记录。"
                    check(!suspended()) { "测试应用原本已暂停，请先检查其他限制来源。" }
                    check(prefs.edit().putBoolean("pending", true).commit()) { "无法保存恢复记录" }
                    val blocked = try {
                        service.setTestSuspended(true)
                        check(suspended()) { "MagicOS 未确认暂停，测试未通过" }
                        val output = service.tryTestLaunch()
                        output.lineSequence().any { it.trimStart().startsWith("Activity:") &&
                            it.contains("SuspendedAppActivity") }
                    } finally {
                        restore()
                    }
                    val launched = service.tryTestLaunch().lineSequence().any {
                        it.trim().let { line -> line == "Activity: $fixture/.MainActivity" ||
                            line == "Activity: $fixture/$fixture.MainActivity" }
                    }
                    if (blocked && launched) "真机验证通过：暂停时系统拒绝启动，恢复后测试应用已正常打开。"
                    else "测试应用已恢复。暂停状态曾生效，启动结果未全部验证（系统拦截页=$blocked，恢复启动=$launched）。"
                }
            } catch (error: Exception) {
                val reason = if (error is PackageManager.NameNotFoundException) "请安装配套的 FocusWord Test" else
                    error.message?.take(180) ?: error.javaClass.simpleName
                val recovery = if (prefs.getBoolean("pending", false)) "。请启动并授权 Shizuku，点「恢复测试应用」。" else ""
                message.value = "验证未完成：$reason$recovery"
            } finally {
                if (bound) runCatching { Shizuku.unbindUserService(args, connection, true) }
                busy.value = false
            }
        }
    }
}

@Composable
internal fun SuspensionProbePanel() {
    val context = LocalContext.current.applicationContext
    val message by SuspensionProbe.message.collectAsState()
    val busy by SuspensionProbe.busy.collectAsState()
    Column {
        Text("系统暂停验证", style = MaterialTheme.typography.titleMedium)
        Text(message)
        Button(onClick = { SuspensionProbe.start(context, false) }, enabled = !busy) {
            Text("授权并验证测试应用")
        }
        TextButton(onClick = { SuspensionProbe.start(context, true) }, enabled = !busy) {
            Text("恢复测试应用")
        }
    }
}
