package com.akilliev.app.driver.miio

import com.akilliev.app.driver.DeviceDriver
import com.akilliev.app.driver.UnsupportedCommandException
import com.akilliev.app.driver.safeState
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Xiaomi cihazları (robot süpürge, hava temizleyici, fritöz) için MIoT sürücüsü.
 * Kameralar miIO ile görüntü vermez; onlar için RTSP/go2rtc yolunu kullan (README).
 */
class MiioDriver : DeviceDriver {

    private fun client(device: Device) = MiioClient(device.host, device.token)

    override suspend fun fetchState(device: Device): DeviceState = safeState {
        val spec = MiotSpecs.forDevice(device.model, device.type)
        val props = listOfNotNull(
            spec.power, spec.mode, spec.pm25, spec.currentTemperature, spec.humidity,
            spec.battery, spec.status, spec.targetTemperature,
        ).distinct()
        if (props.isEmpty()) return@safeState DeviceState(online = true)

        val result = client(device).call("get_properties", buildJsonArray {
            props.forEach { p ->
                add(buildJsonObject { put("did", device.id); put("siid", p.siid); put("piid", p.piid) })
            }
        })

        fun v(p: Prop?) = p?.let { result.miotValue(it.siid, it.piid) }?.jsonPrimitive
        val modeInt = v(spec.mode)?.intOrNull
        val statusInt = v(spec.status)?.intOrNull
        DeviceState(
            online = true,
            power = v(spec.power)?.booleanOrNull,
            mode = modeInt?.let { m -> spec.modeValues.entries.firstOrNull { it.value == m }?.key ?: m.toString() },
            pm25 = v(spec.pm25)?.intOrNull,
            currentTemperature = v(spec.currentTemperature)?.doubleOrNull,
            humidity = v(spec.humidity)?.intOrNull,
            battery = v(spec.battery)?.intOrNull,
            statusText = MiotSpecs.formatStatus(spec, statusInt) ?: v(spec.status)?.content,
        )
    }

    override suspend fun send(device: Device, command: DeviceCommand): DeviceState = safeState {
        val spec = MiotSpecs.forDevice(device.model, device.type)
        val c = client(device)
        when (command) {
            is DeviceCommand.SetPower -> c.setProp(device, spec.power, JsonPrimitive(command.on))
            is DeviceCommand.SetMode -> c.setProp(
                device, spec.mode,
                JsonPrimitive(spec.modeValues[command.mode] ?: throw UnsupportedCommandException(command)),
            )
            DeviceCommand.StartCleaning -> c.action(device, spec.start)
            DeviceCommand.PauseCleaning -> c.action(device, spec.pause)
            DeviceCommand.ReturnToDock -> c.action(device, spec.dock)
            is DeviceCommand.StartCooking -> {
                c.setProp(device, spec.cookTemperature, JsonPrimitive(command.celsius))
                c.setProp(device, spec.cookMinutes, JsonPrimitive(command.minutes))
                c.action(device, spec.cookStart)
            }
            DeviceCommand.StopCooking -> c.action(device, spec.cookStop)
            else -> throw UnsupportedCommandException(command)
        }
        fetchState(device)
    }

    private suspend fun MiioClient.setProp(device: Device, prop: Prop?, value: JsonElement) {
        requireNotNull(prop) { "Bu model için özellik tanımlı değil (MiotSpecs.kt)" }
        call("set_properties", buildJsonArray {
            add(buildJsonObject {
                put("did", device.id); put("siid", prop.siid); put("piid", prop.piid); put("value", value)
            })
        })
    }

    private suspend fun MiioClient.action(device: Device, action: Action?) {
        requireNotNull(action) { "Bu model için eylem tanımlı değil (MiotSpecs.kt)" }
        call("action", buildJsonObject {
            put("did", device.id); put("siid", action.siid); put("aiid", action.aiid); put("in", JsonArray(emptyList()))
        })
    }
}
