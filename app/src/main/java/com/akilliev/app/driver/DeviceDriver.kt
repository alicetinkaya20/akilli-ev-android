package com.akilliev.app.driver

import com.akilliev.app.driver.homeassistant.HomeAssistantDriver
import com.akilliev.app.driver.midea.MideaDriver
import com.akilliev.app.driver.miio.MiioDriver
import com.akilliev.app.driver.rtsp.RtspDriver
import com.akilliev.app.driver.tplink.TpLinkExtenderDriver
import com.akilliev.app.driver.tuya.TuyaDriver
import com.akilliev.app.driver.tv.AndroidTvDriver
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import com.akilliev.app.model.Protocol

/**
 * Her protokol bu arayüzü uygular. Arayüz kodu cihazın markasını bilmez;
 * yeni bir marka eklemek = yeni bir DeviceDriver yazmak.
 */
interface DeviceDriver {
    /** Cihazın güncel durumunu yerel ağdan okur. Hata olursa DeviceState(error=...) döner. */
    suspend fun fetchState(device: Device): DeviceState

    /** Komutu gönderir, ardından güncel durumu döner. */
    suspend fun send(device: Device, command: DeviceCommand): DeviceState
}

class UnsupportedCommandException(command: DeviceCommand) :
    IllegalArgumentException("Bu cihaz şu komutu desteklemiyor: ${command::class.simpleName}")

/** Protokol -> sürücü eşlemesi. */
class DriverRegistry(
    homeAssistant: HomeAssistantDriver,
    isTvAdbProbeEnabled: () -> Boolean = { false },
) {
    private val drivers: Map<Protocol, DeviceDriver> = mapOf(
        Protocol.MIIO to MiioDriver(),
        Protocol.TUYA to TuyaDriver(),
        Protocol.MIDEA to MideaDriver(),
        Protocol.TPLINK_HTTP to TpLinkExtenderDriver(),
        Protocol.ANDROID_TV to AndroidTvDriver(isTvAdbProbeEnabled),
        Protocol.RTSP to RtspDriver(),
        Protocol.HOME_ASSISTANT to homeAssistant,
    )

    fun driverFor(device: Device): DeviceDriver = drivers.getValue(device.protocol)
}

/** Sürücülerde ortak hata yakalama. */
internal inline fun safeState(block: () -> DeviceState): DeviceState =
    try {
        block()
    } catch (e: Exception) {
        DeviceState(online = false, error = e.message ?: e::class.simpleName)
    }
