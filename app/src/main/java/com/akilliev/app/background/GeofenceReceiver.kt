package com.akilliev.app.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import com.akilliev.app.SmartHomeApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Eve giriş / evden çıkış konum geçişinde eşlenen sahneyi çalıştırır. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != GeofenceManager.ACTION_PROXIMITY) return
        val entering = intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false)
        val app = context.applicationContext as? SmartHomeApp ?: return
        val pending = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.telemetryRepository.currentSettings()
                if (!settings.geofenceEnabled) return@launch
                val sceneId = if (entering) settings.enterHomeSceneId else settings.exitHomeSceneId
                if (sceneId.isBlank()) return@launch

                val scene = app.sceneRepository.scenes.first().firstOrNull { it.id == sceneId } ?: return@launch
                val devices = app.repository.devices.first().associateBy { it.id }
                for (act in scene.actions) {
                    val target = devices[act.deviceId] ?: continue
                    withTimeoutOrNull(5_000L) {
                        app.drivers.driverFor(target).send(target, act.command.toDeviceCommand())
                    }
                }
                NotificationHelper.showDeviceEvent(
                    context,
                    if (entering) "Eve geldiniz" else "Evden ayrıldınız",
                    "\"${scene.name}\" sahnesi çalıştırıldı.",
                )
            } finally {
                pending.finish()
            }
        }
    }
}
