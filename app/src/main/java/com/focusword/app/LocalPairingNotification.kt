package com.focusword.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout

internal object LocalPairingNotification {
    private const val CHANNEL = "wireless_debugging_pairing"
    private const val ID = 427
    private const val CODE = "wireless_pairing_code"
    private val pending = AtomicReference<CompletableDeferred<String>?>()

    suspend fun readCode(context: Context, openSettings: () -> Unit): String {
        val reply = CompletableDeferred<String>()
        check(pending.compareAndSet(null, reply)) { "已有配对请求" }
        val manager = context.getSystemService(NotificationManager::class.java)
        val receiver = PendingIntent.getBroadcast(
            context, ID, Intent(context, LocalPairingReplyReceiver::class.java),
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE
        )
        try {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "本机无线调试配对", NotificationManager.IMPORTANCE_DEFAULT))
            check(manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE
            ) { "请允许配对通知，或使用手动填写。" }
            val input = RemoteInput.Builder(CODE).setLabel("六位配对码").build()
            val action = Notification.Action.Builder(null, "输入配对码", receiver)
                .addRemoteInput(input).setAllowGeneratedReplies(false).build()
            manager.notify(ID, Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle("背完就玩 · 本机配对")
                .setContentText("在系统配对弹窗出现后，下拉通知栏，点「输入配对码」。")
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setOnlyAlertOnce(true).setTimeoutAfter(120000).addAction(action).build())
            openSettings()
            return withTimeout(120000) { reply.await() }
        } finally {
            pending.compareAndSet(reply, null)
            receiver.cancel()
            manager.cancel(ID)
        }
    }

    fun receive(intent: Intent) {
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CODE)?.toString()?.trim().orEmpty()
        if (code.matches(Regex("[0-9]{6}"))) pending.get()?.complete(code)
        else pending.get()?.completeExceptionally(IllegalArgumentException("请输入系统显示的六位数字。"))
    }
}

class LocalPairingReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LocalPairingNotification.receive(intent)
    }
}
