package com.focusword.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch

@Composable
internal fun LocalPairingPanel() {
    val context = LocalContext.current
    val control = context.packageControl
    val scope = rememberCoroutineScope()
    var pairingPort by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var connectionPort by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf(false) }
    fun openSettings() = context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
    fun quickPair() {
        busy=true
        message="打开系统配对弹窗后，从通知栏输入一次六位码。"
        scope.launch {
            try {
                val reply = LocalPairingNotification.readCode(context, ::openSettings)
                message="正在查找本机调试服务…"
                control.local.pairWithCode(reply)
                message="本机无线调试已连接。"
                control.retry()
            } catch (_:TimeoutCancellationException) {
                message="未收到配对码，或系统未广播调试端口。请重试，也可打开「手动填写」。"
            } catch (error:CancellationException) {
                throw error
            } catch (error:LocalAuthorizationException) {
                message=error.message.orEmpty()
            } catch (_:Exception) {
                message="快捷配对未完成。请确认通知和无线调试已开启，或使用「手动填写」。"
            } finally {
                busy=false
            }
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) quickPair() else { manual=true; message="可以使用下方的手动配对。" }
    }
    Column {
        Text("本机无线调试", style = MaterialTheme.typography.titleMedium)
        if (Build.VERSION.SDK_INT < 30) {
            Text("本机配对需要 Android 11 或以上。")
            return@Column
        }
        Text("首次使用需要 Android 授权。开启无线调试后打开「使用配对码配对设备」，保持弹窗打开，下拉通知栏，在背完就玩的通知里输入一次六位码。")
        Button(enabled=!busy,onClick={
            if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else quickPair()
        }) { Text("从通知栏配对") }
        TextButton(enabled=!busy,onClick={manual=!manual}) { Text(if(manual)"收起手动设置" else "手动填写") }
        if(message.isNotEmpty())Text(message)
        if(!manual)return@Column
        Text("记录无线调试首页端口。分屏打开系统的配对码弹窗，填写两个端口和配对码。")
        TextButton(onClick={runCatching { openSettings() }.onFailure { message="请从系统设置手动打开开发者选项。" }}) { Text("打开开发者选项") }
        val numbers = KeyboardOptions(keyboardType = KeyboardType.Number)
        OutlinedTextField(connectionPort,{connectionPort=it.filter(Char::isDigit).take(5)},
            label={Text("首页连接端口")},singleLine=true,keyboardOptions=numbers)
        OutlinedTextField(pairingPort,{pairingPort=it.filter(Char::isDigit).take(5)},
            label={Text("首次配对端口")},singleLine=true,keyboardOptions=numbers)
        OutlinedTextField(code,{code=it.filter(Char::isDigit).take(6)},
            label={Text("六位配对码")},singleLine=true,keyboardOptions=numbers,
            visualTransformation=PasswordVisualTransformation())
        val port=connectionPort.toIntOrNull()?.takeIf{it in 1024..65535&&it!=5555}
        val pair=pairingPort.toIntOrNull()?.takeIf{it in 1024..65535&&it!=5555&&it!=port}
        fun connect(first:Boolean) {
            val target=port?:return
            busy=true
            message="正在连接本机…"
            scope.launch {
                try {
                    control.local.connect(if(first) pair else null,code,target)
                    code=""
                    message="本机无线调试已连接。"
                    control.retry()
                } catch (_:TimeoutCancellationException) {
                    code=""
                    message="无线调试操作超时。请确认无线调试已开启，重新核对当前端口。"
                } catch (error:CancellationException) {
                    throw error
                } catch (error:LocalAuthorizationException) {
                    code=""
                    message=error.message.orEmpty()
                } catch (_:Exception) {
                    code=""
                    message=if(first)"配对或连接未完成。请保持系统配对弹窗打开，再核对配对码和两个端口。"
                        else "连接未完成。请确认无线调试仍开启，并核对首页端口。"
                } finally { busy=false }
            }
        }
        Button(onClick={connect(true)},enabled=!busy&&port!=null&&pair!=null&&code.length==6){Text("配对并连接")}
        TextButton(onClick={connect(false)},enabled=!busy&&port!=null){Text("已配对，更新连接")}
    }
}
