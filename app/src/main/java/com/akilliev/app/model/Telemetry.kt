package com.akilliev.app.model

import kotlinx.serialization.Serializable

/** 30 dakikada bir kaydedilen oda sıcaklığı + nem ölçümü. */
@Serializable
data class TemperatureSample(
    val timestampMs: Long,
    val temperatureC: Double,
    val humidity: Int? = null,
    val deviceId: String = "",
)

/** 30 dakikada bir kaydedilen priz anlık güç ölçümü. */
@Serializable
data class EnergySample(
    val timestampMs: Long,
    val deviceId: String,
    val watts: Double,
)

@Serializable
enum class CombiAlertState {
    NORMAL,
    COLD_ALERTED,
    HOT_ALERTED,
}

enum class CombiAlertAction {
    NONE,
    TURN_ON_COMBI,
    TURN_OFF_COMBI,
}

@Serializable
enum class ThemeMode(val label: String) {
    DARK("Koyu tema"),
    LIGHT("Açık tema"),
    AUTO_NIGHT("Gece otomatik (20:00–07:00)"),
}

/** Sıcaklık takibi, kombi eşikleri, enerji birim fiyatı, TV ADB, Geofence ve tema ayarları. */
@Serializable
data class AppSettings(
    // Görev F: Sıcaklık & Kombi eşikleri
    val nightTrackingEnabled: Boolean = false,
    val nightStartHour: Int = 22,
    val nightEndHour: Int = 8,
    val temperatureDeviceId: String = "",
    val minTempThreshold: Double = 20.0,
    val maxTempThreshold: Double = 23.0,
    val combiState: CombiAlertState = CombiAlertState.NORMAL,
    val combiAcknowledged: Boolean = false,

    // Görev G: Enerji birim fiyatı
    val electricityPriceTlPerKwh: Double = 2.60,

    // Görev E: Opsiyonel ADB TV ekran yoklaması (varsayılan kapalı)
    val tvAdbProbeEnabled: Boolean = false,

    // Görev I: Opsiyonel konum tabanlı otomasyon (geofence)
    val geofenceEnabled: Boolean = false,
    val homeLatitude: Double = 0.0,
    val homeLongitude: Double = 0.0,
    val homeRadiusMeters: Float = 150f,
    val enterHomeSceneId: String = "",
    val exitHomeSceneId: String = "",

    // Görev L: Tema modu
    val themeMode: ThemeMode = ThemeMode.DARK,
)

/**
 * Kombi eşik bildirim durum makinesi:
 * - Sıcaklık alt eşiğin altına düşerse yalnızca bir kez "kombiyi aç" uyarısı üretir.
 * - Sıcaklık üst eşiğin üstüne çıkarsa yalnızca bir kez "kombiyi kapat" uyarısı üretir.
 * - "Anladım" ile susturulmuşsa sıcaklık normal banda dönene kadar tekrar uyarmaz.
 */
object CombiThresholdMachine {
    data class Transition(
        val newState: CombiAlertState,
        val newAcknowledged: Boolean,
        val alert: CombiAlertAction,
    )

    fun evaluate(
        temperatureC: Double,
        minTemp: Double,
        maxTemp: Double,
        currentState: CombiAlertState,
        acknowledged: Boolean,
    ): Transition = when {
        temperatureC < minTemp -> {
            if (currentState != CombiAlertState.COLD_ALERTED) {
                Transition(CombiAlertState.COLD_ALERTED, false, CombiAlertAction.TURN_ON_COMBI)
            } else {
                Transition(currentState, acknowledged, CombiAlertAction.NONE)
            }
        }
        temperatureC > maxTemp -> {
            if (currentState != CombiAlertState.HOT_ALERTED) {
                Transition(CombiAlertState.HOT_ALERTED, false, CombiAlertAction.TURN_OFF_COMBI)
            } else {
                Transition(currentState, acknowledged, CombiAlertAction.NONE)
            }
        }
        else -> {
            // Normal banda döndü -> bir sonraki eşik geçişinde yeniden uyarılabilir.
            Transition(CombiAlertState.NORMAL, false, CombiAlertAction.NONE)
        }
    }

    /** Gece takip saat aralığında olup olmadığını kontrol eder (örn. 22:00–08:00 gece yarısını aşabilir). */
    fun isWithinWindow(hour: Int, startHour: Int, endHour: Int): Boolean =
        if (startHour <= endHour) {
            hour in startHour until endHour
        } else {
            hour >= startHour || hour < endHour
        }
}
