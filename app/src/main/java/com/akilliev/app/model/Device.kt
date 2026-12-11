package com.akilliev.app.model

import kotlinx.serialization.Serializable

/** Cihazın türü: arayüzde hangi kontrollerin görüneceğini belirler. */
@Serializable
enum class DeviceType(val label: String) {
    VACUUM("Robot süpürge"),
    AIR_PURIFIER("Hava temizleyici"),
    CAMERA("Kamera"),
    AIR_FRYER("Fritöz"),
    AIR_CONDITIONER("Klima"),
    PLUG("Akıllı priz"),
    RANGE_EXTENDER("Menzil genişletici"),
    TV("Televizyon"),
    OTHER("Diğer"),
}

/** Cihazla hangi yerel protokolle konuşulacağı. */
@Serializable
enum class Protocol(val label: String) {
    MIIO("Xiaomi miIO / MIoT (UDP 54321)"),
    TUYA("Tuya yerel (TCP 6668) – Günsan GG Smart"),
    MIDEA("Midea yerel (TCP 6444) – Kaira / NetHome Plus"),
    TPLINK_HTTP("TP-Link web arayüzü (HTTP)"),
    ANDROID_TV("Android TV durum (TCP)"),
    RTSP("RTSP görüntü akışı (go2rtc vb.)"),
    HOME_ASSISTANT("Home Assistant köprüsü (REST)"),
}

/**
 * Kalıcı olarak saklanan cihaz kaydı.
 * Gizli anahtarlar (token / localKey / key) bu kayıtta tutulur; bkz. README "Güvenlik" notu.
 */
@Serializable
data class Device(
    val id: String,
    val name: String,
    val room: String = "Salon",
    val type: DeviceType,
    val protocol: Protocol,
    val host: String,                       // IP adresi ya da URL
    val token: String = "",                 // miIO token (32 hex) / Midea token
    val localKey: String = "",              // Tuya local key / Midea key
    val deviceId: String = "",              // Tuya devId / Midea id / HA entity_id
    val protocolVersion: String = "3.3",    // Tuya: 3.3 (3.4/3.5 için bkz. Antigravity görevleri)
    val model: String = "",                 // örn. zhimi.airp.mb4, xiaomi.vacuum.c107
    val streamUrl: String = "",             // kameralar için rtsp://...
)

/** Ekranda gösterilen anlık durum. Sürücüler bildiği alanları doldurur. */
data class DeviceState(
    val online: Boolean = false,
    val power: Boolean? = null,
    val mode: String? = null,
    val targetTemperature: Double? = null,
    val currentTemperature: Double? = null,
    val humidity: Int? = null,
    val fanSpeed: String? = null,
    val pm25: Int? = null,
    val battery: Int? = null,
    val powerWatts: Double? = null,
    val statusText: String? = null,
    val error: String? = null,
)

/** Arayüzden sürücüye giden komutlar. */
sealed interface DeviceCommand {
    data class SetPower(val on: Boolean) : DeviceCommand
    data class SetMode(val mode: String) : DeviceCommand
    data class SetTemperature(val celsius: Double) : DeviceCommand
    data class SetFanSpeed(val speed: String) : DeviceCommand
    data object StartCleaning : DeviceCommand
    data object PauseCleaning : DeviceCommand
    data object ReturnToDock : DeviceCommand
    data class StartCooking(val celsius: Int, val minutes: Int) : DeviceCommand
    data object StopCooking : DeviceCommand
}
