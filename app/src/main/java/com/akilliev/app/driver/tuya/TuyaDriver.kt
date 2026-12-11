package com.akilliev.app.driver.tuya

import com.akilliev.app.driver.DeviceDriver
import com.akilliev.app.driver.UnsupportedCommandException
import com.akilliev.app.driver.safeState
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Tuya tabanlı akıllı priz (Günsan GG Smart).
 * Yaygın priz DP'leri: 1 = açık/kapalı, 19 = anlık güç (W x10). Kendi prizinde
 * farklıysa tinytuya ile "scan" yapıp DP listesine bak (README).
 */
class TuyaDriver : DeviceDriver {

    private fun client(d: Device) = TuyaClient(d.host, d.deviceId, d.localKey, d.protocolVersion)

    override suspend fun fetchState(device: Device): DeviceState = safeState {
        val raw = client(device).query()
        val dps = Json.parseToJsonElement(raw).jsonObject["dps"]?.jsonObject
        DeviceState(
            online = true,
            power = dps?.get(DP_SWITCH)?.jsonPrimitive?.booleanOrNull,
            powerWatts = dps?.get(DP_POWER)?.jsonPrimitive?.doubleOrNull?.div(10),
        )
    }

    override suspend fun send(device: Device, command: DeviceCommand): DeviceState = safeState {
        when (command) {
            is DeviceCommand.SetPower -> client(device).control("""{"$DP_SWITCH":${command.on}}""")
            else -> throw UnsupportedCommandException(command)
        }
        fetchState(device)
    }

    companion object {
        const val DP_SWITCH = "1"
        const val DP_POWER = "19"
    }
}
