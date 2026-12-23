package com.nexora.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class NexoraMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        getSharedPreferences("nexora_local", MODE_PRIVATE).edit()
            .putString("fcm_push_token", token).apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] != "nexora_login_code") return
        val code = message.data["code"].orEmpty()
        val body = if (code.matches(Regex("\\d{6}"))) {
            "Код входа: $code. Действует 30 минут. Никому его не сообщай."
        } else {
            message.notification?.body ?: "Получен код подтверждения входа."
        }
        val channelId = "nexora_login_codes"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Коды входа NEXORA", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("NEXORA · Код входа")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(this).notify(4701, notification) }
    }
}
