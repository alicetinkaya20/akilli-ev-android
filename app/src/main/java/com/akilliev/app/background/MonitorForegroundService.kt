package com.akilliev.app.background

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.akilliev.app.R

/**
 * Gece sıcaklık takibi açıkken düşük öncelikli ön plan servisi bildirimi gösterir;
 * periyodik ölçüm WorkManager (HomeMonitorWorker) tarafından yürütülür.
 */
class MonitorForegroundService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        NotificationHelper.ensureChannels(this)
        val notif = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_dev_purifier)
            .setContentTitle("Akıllı Cetinkaya")
            .setContentText("Gece sıcaklık ve enerji takibi etkin (30 dk)")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        startForeground(NotificationHelper.NOTIF_ID_FOREGROUND, notif)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.akilliev.app.STOP_MONITOR_SERVICE"

        fun start(context: Context) {
            val intent = Intent(context, MonitorForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MonitorForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
