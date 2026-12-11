package com.akilliev.app.background

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.akilliev.app.SmartHomeApp
import com.akilliev.app.model.CombiAlertAction
import com.akilliev.app.model.CombiThresholdMachine
import com.akilliev.app.model.DeviceType
import com.akilliev.app.model.EnergySample
import com.akilliev.app.model.TemperatureSample
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * 30 dakikada bir çalışan arka plan işçisi:
 *  - Görev F: Gece takibi açıksa ve saat aralığındaysa seçili sıcaklık kaynağını (varsayılan hava temizleyici)
 *    okur, kaydeder ve kombi eşik durum makinesine göre tek seferlik bildirim gönderir.
 *  - Görev G: Akıllı prizlerin anlık gücünü (W) kaydeder (kWh ve TL maliyeti hesabı için).
 */
class HomeMonitorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? SmartHomeApp ?: return Result.success()
        val devices = app.repository.devices.first()
        val settings = app.telemetryRepository.currentSettings()
        val now = System.currentTimeMillis()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        // 1. Sıcaklık ölçümü ve kombi eşik kontrolü (Görev F)
        if (settings.nightTrackingEnabled &&
            CombiThresholdMachine.isWithinWindow(hour, settings.nightStartHour, settings.nightEndHour)
        ) {
            val tempSource = devices.firstOrNull { it.id == settings.temperatureDeviceId }
                ?: devices.firstOrNull { it.type == DeviceType.AIR_PURIFIER }
                ?: devices.firstOrNull { it.type == DeviceType.AIR_CONDITIONER }

            if (tempSource != null) {
                val state = withTimeoutOrNull(5_000L) {
                    app.drivers.driverFor(tempSource).fetchState(tempSource)
                }
                val temp = state?.currentTemperature
                if (state != null && state.online && temp != null) {
                    app.telemetryRepository.addTemperatureSample(
                        TemperatureSample(
                            timestampMs = now,
                            temperatureC = temp,
                            humidity = state.humidity,
                            deviceId = tempSource.id,
                        ),
                    )
                    val transition = CombiThresholdMachine.evaluate(
                        temperatureC = temp,
                        minTemp = settings.minTempThreshold,
                        maxTemp = settings.maxTempThreshold,
                        currentState = settings.combiState,
                        acknowledged = settings.combiAcknowledged,
                    )
                    app.telemetryRepository.updateSettings {
                        it.copy(
                            combiState = transition.newState,
                            combiAcknowledged = transition.newAcknowledged,
                        )
                    }
                    when (transition.alert) {
                        CombiAlertAction.TURN_ON_COMBI -> NotificationHelper.showCombiAlert(
                            applicationContext,
                            "Kombiyi Aç",
                            "Oda %.1f°C'ye düştü — kombiyi aç".format(temp),
                        )
                        CombiAlertAction.TURN_OFF_COMBI -> NotificationHelper.showCombiAlert(
                            applicationContext,
                            "Kombiyi Kapat",
                            "Oda %.1f°C — kombiyi kapat".format(temp),
                        )
                        CombiAlertAction.NONE -> Unit
                    }
                }
            }
        }

        // 2. Priz anlık güç kaydı (Görev G)
        val plugs = devices.filter { it.type == DeviceType.PLUG }
        val energySamples = plugs.mapNotNull { plug ->
            val state = withTimeoutOrNull(4_000L) {
                app.drivers.driverFor(plug).fetchState(plug)
            }
            val watts = state?.powerWatts
            if (state != null && state.online && watts != null) {
                EnergySample(timestampMs = now, deviceId = plug.id, watts = watts)
            } else null
        }
        if (energySamples.isNotEmpty()) {
            app.telemetryRepository.addEnergySamples(energySamples)
        }

        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK = "akilliev_30min_monitor"

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<HomeMonitorWorker>(30, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }
    }
}
