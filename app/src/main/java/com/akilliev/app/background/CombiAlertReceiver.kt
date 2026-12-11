package com.akilliev.app.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.akilliev.app.SmartHomeApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Kombi bildirimindeki "Anladım" aksiyonunu yakalar ve bir sonraki geçişe kadar susturur. */
class CombiAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_ACK) return
        NotificationManagerCompat.from(context).cancel(NotificationHelper.NOTIF_ID_COMBI)
        val app = context.applicationContext as? SmartHomeApp ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.telemetryRepository.updateSettings { it.copy(combiAcknowledged = true) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ACK = "com.akilliev.app.ACTION_COMBI_ACK"
    }
}
