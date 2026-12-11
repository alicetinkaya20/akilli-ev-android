package com.akilliev.app.driver.homeassistant

import com.akilliev.app.driver.DeviceDriver
import com.akilliev.app.driver.UnsupportedCommandException
import com.akilliev.app.driver.safeState
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/**
 * Home Assistant köprüsü (isteğe bağlı ama zor cihazlar için en kolay yol).
 * Evde bir bilgisayar / Raspberry Pi'de Home Assistant çalışıyorsa, doğrudan protokolü
 * henüz yazılmamış her cihaz (Kaira klima, kameralar...) bu sürücüyle kontrol edilir.
 *
 * Cihaz kaydında: host = "http://192.168.1.10:8123", token = HA uzun ömürlü erişim jetonu,
 * deviceId = entity_id (örn. "climate.kaira_salon").
 */
class HomeAssistantDriver : DeviceDriver {

    override suspend fun fetchState(device: Device): DeviceState = safeState {
        val obj = Json.parseToJsonElement(
            http(device, "GET", "/api/states/${device.deviceId}", null),
        ).jsonObject
        val state = obj["state"]?.jsonPrimitive?.contentOrNull
        val attrs = obj["attributes"]?.jsonObject ?: JsonObject(emptyMap())
        DeviceState(
            online = state != "unavailable",
            power = state?.let { it != "off" },
            mode = attrs["hvac_mode"]?.jsonPrimitive?.contentOrNull ?: state,
            targetTemperature = attrs["temperature"]?.jsonPrimitive?.doubleOrNull,
            currentTemperature = attrs["current_temperature"]?.jsonPrimitive?.doubleOrNull,
            fanSpeed = attrs["fan_mode"]?.jsonPrimitive?.contentOrNull,
            battery = attrs["battery_level"]?.jsonPrimitive?.intOrNull,
            statusText = state,
        )
    }

    override suspend fun send(device: Device, command: DeviceCommand): DeviceState = safeState {
        val entity = device.deviceId
        val domain = entity.substringBefore('.')
        val extras = mutableMapOf<String, JsonPrimitive>("entity_id" to JsonPrimitive(entity))
        val service = when (command) {
            is DeviceCommand.SetPower -> if (command.on) "turn_on" else "turn_off"
            is DeviceCommand.SetTemperature -> { extras["temperature"] = JsonPrimitive(command.celsius); "set_temperature" }
            is DeviceCommand.SetMode -> { extras["hvac_mode"] = JsonPrimitive(command.mode); "set_hvac_mode" }
            is DeviceCommand.SetFanSpeed -> { extras["fan_mode"] = JsonPrimitive(command.speed); "set_fan_mode" }
            DeviceCommand.StartCleaning -> "start"
            DeviceCommand.PauseCleaning -> "pause"
            DeviceCommand.ReturnToDock -> "return_to_base"
            else -> throw UnsupportedCommandException(command)
        }
        val body = JsonObject(extras).toString()
        http(device, "POST", "/api/services/$domain/$service", body)
        fetchState(device)
    }

    private suspend fun http(device: Device, method: String, path: String, body: String?): String =
        withContext(Dispatchers.IO) {
            val conn = URL(device.host.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                conn.requestMethod = method
                conn.connectTimeout = 4000
                conn.readTimeout = 6000
                conn.setRequestProperty("Authorization", "Bearer ${device.token}")
                conn.setRequestProperty("Content-Type", "application/json")
                if (body != null) {
                    conn.doOutput = true
                    conn.outputStream.use { it.write(body.toByteArray()) }
                }
                if (conn.responseCode !in 200..299) error("Home Assistant HTTP ${conn.responseCode}")
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
}
