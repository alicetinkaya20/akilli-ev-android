package com.akilliev.app.background

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.akilliev.app.R

object NotificationHelper {
    const val CHANNEL_MONITOR = "channel_monitor_bg"
    const val CHANNEL_ALERTS = "channel_combi_alerts"
    const val NOTIF_ID_FOREGROUND = 1001
    const val NOTIF_ID_COMBI = 1002
    const val NOTIF_ID_DEVICE_DONE = 1003

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val monitor = NotificationChannel(
            CHANNEL_MONITOR,
            "Gece Sıcaklık Takibi",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Arka planda oda sıcaklığı ve enerji ölçümü"
            setShowBadge(false)
        }
        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            "Kombi ve Cihaz Uyarıları",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Sıcaklık eşiği ve cihaz tamamlanma bildirimleri"
        }
        nm.createNotificationChannel(monitor)
        nm.createNotificationChannel(alerts)
    }

    fun canPostNotifications(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun showCombiAlert(context: Context, title: String, message: String) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val ackIntent = Intent(context, CombiAlertReceiver::class.java).apply {
            action = CombiAlertReceiver.ACTION_ACK
        }
        val ackPending = PendingIntent.getBroadcast(
            context,
            2001,
            ackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_dev_purifier)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(0, "Anladım", ackPending)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID_COMBI, notif)
    }

    fun showDeviceEvent(context: Context, title: String, message: String) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_dev_vacuum)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIF_ID_DEVICE_DONE, notif)
    }
}
