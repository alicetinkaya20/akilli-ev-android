package com.akilliev.app.model

import kotlinx.serialization.Serializable

/**
 * DeviceCommand'ın DataStore'da JSON olarak saklanabilen karşılığı.
 * model/Device.kt içindeki DeviceCommand arayüzünü bozmadan sahne ve kurallarda kullanılır.
 */
@Serializable
data class SerializableCommand(
    val type: CommandKind,
    val powerOn: Boolean = true,
    val mode: String = "cool",
    val temperature: Double = 24.0,
    val fanSpeed: String = "Otomatik",
    val cookTemp: Int = 180,
    val cookMinutes: Int = 15,
) {
    fun toDeviceCommand(): DeviceCommand = when (type) {
        CommandKind.SET_POWER -> DeviceCommand.SetPower(powerOn)
        CommandKind.SET_MODE -> DeviceCommand.SetMode(mode)
        CommandKind.SET_TEMPERATURE -> DeviceCommand.SetTemperature(temperature)
        CommandKind.SET_FAN_SPEED -> DeviceCommand.SetFanSpeed(fanSpeed)
        CommandKind.START_CLEANING -> DeviceCommand.StartCleaning
        CommandKind.PAUSE_CLEANING -> DeviceCommand.PauseCleaning
        CommandKind.RETURN_TO_DOCK -> DeviceCommand.ReturnToDock
        CommandKind.START_COOKING -> DeviceCommand.StartCooking(cookTemp, cookMinutes)
        CommandKind.STOP_COOKING -> DeviceCommand.StopCooking
    }

    fun summaryLabel(): String = when (type) {
        CommandKind.SET_POWER -> if (powerOn) "Aç" else "Kapat"
        CommandKind.SET_MODE -> "Mod: $mode"
        CommandKind.SET_TEMPERATURE -> "Sıcaklık: ${temperature.toInt()}°C"
        CommandKind.SET_FAN_SPEED -> "Fan: $fanSpeed"
        CommandKind.START_CLEANING -> "Temizliği başlat"
        CommandKind.PAUSE_CLEANING -> "Temizliği duraklat"
        CommandKind.RETURN_TO_DOCK -> "İstasyona dön"
        CommandKind.START_COOKING -> "Pişir (${cookTemp}°C, ${cookMinutes} dk)"
        CommandKind.STOP_COOKING -> "Pişirmeyi durdur"
    }
}

@Serializable
enum class CommandKind(val label: String) {
    SET_POWER("Aç / Kapat"),
    SET_MODE("Mod ayarla"),
    SET_TEMPERATURE("Sıcaklık ayarla"),
    SET_FAN_SPEED("Fan hızı"),
    START_CLEANING("Temizliği başlat"),
    PAUSE_CLEANING("Temizliği duraklat"),
    RETURN_TO_DOCK("İstasyona dön"),
    START_COOKING("Pişirmeye başla"),
    STOP_COOKING("Pişirmeyi durdur"),
}

@Serializable
enum class SceneIcon(val label: String) {
    LEAVE("Evden çıkış"),
    ARRIVE("Eve dönüş"),
    SLEEP("Uyku"),
    MOVIE("Film"),
    MORNING("Günaydın"),
    ENERGY("Tasarruf"),
}

/** Bir sahnenin hedef cihaz + komut adımı. */
@Serializable
data class SceneAction(
    val deviceId: String,
    val command: SerializableCommand,
)

/**
 * Kalıcı olarak saklanan sahne kaydı (DataStore JSON).
 * Örn. "Evden çıkıyorum" = klima kapat, priz kapat, süpürgeyi başlat.
 */
@Serializable
data class Scene(
    val id: String,
    val name: String,
    val icon: SceneIcon = SceneIcon.LEAVE,
    val actions: List<SceneAction> = emptyList(),
)

/** Hızlı şablonlar: kullanıcı cihazlarına göre tek tıkla sahne üretebilir. */
object SceneTemplates {
    fun buildForDevices(template: SceneIcon, devices: List<Device>): Scene {
        val (name, actions) = when (template) {
            SceneIcon.LEAVE -> "Evden çıkıyorum" to devices.mapNotNull { d ->
                when (d.type) {
                    DeviceType.AIR_CONDITIONER, DeviceType.PLUG, DeviceType.AIR_PURIFIER ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_POWER, powerOn = false))
                    DeviceType.VACUUM ->
                        SceneAction(d.id, SerializableCommand(CommandKind.START_CLEANING))
                    else -> null
                }
            }
            SceneIcon.ARRIVE -> "Eve geldim" to devices.mapNotNull { d ->
                when (d.type) {
                    DeviceType.AIR_CONDITIONER, DeviceType.AIR_PURIFIER ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_POWER, powerOn = true))
                    DeviceType.VACUUM ->
                        SceneAction(d.id, SerializableCommand(CommandKind.RETURN_TO_DOCK))
                    else -> null
                }
            }
            SceneIcon.SLEEP -> "Uyku" to devices.mapNotNull { d ->
                when (d.type) {
                    DeviceType.PLUG ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_POWER, powerOn = false))
                    DeviceType.AIR_PURIFIER ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_MODE, mode = "Uyku"))
                    DeviceType.VACUUM ->
                        SceneAction(d.id, SerializableCommand(CommandKind.PAUSE_CLEANING))
                    else -> null
                }
            }
            SceneIcon.MOVIE -> "Film" to devices.mapNotNull { d ->
                when (d.type) {
                    DeviceType.AIR_PURIFIER ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_MODE, mode = "Uyku"))
                    DeviceType.AIR_CONDITIONER ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_TEMPERATURE, temperature = 23.0))
                    else -> null
                }
            }
            SceneIcon.MORNING -> "Günaydın" to devices.mapNotNull { d ->
                when (d.type) {
                    DeviceType.AIR_PURIFIER ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_MODE, mode = "Otomatik"))
                    DeviceType.PLUG ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_POWER, powerOn = true))
                    else -> null
                }
            }
            SceneIcon.ENERGY -> "Tasarruf" to devices.mapNotNull { d ->
                when (d.type) {
                    DeviceType.AIR_CONDITIONER, DeviceType.PLUG ->
                        SceneAction(d.id, SerializableCommand(CommandKind.SET_POWER, powerOn = false))
                    else -> null
                }
            }
        }
        return Scene(
            id = "tpl_${template.name.lowercase()}",
            name = name,
            icon = template,
            actions = actions,
        )
    }
}
