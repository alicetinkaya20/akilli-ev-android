package com.akilliev.app.driver.tv

import com.akilliev.app.driver.DeviceDriver
import com.akilliev.app.driver.UnsupportedCommandException
import com.akilliev.app.driver.safeState
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Android TV (Toshiba vb.) ağ durumu sürücüsü.
 *
 * Chromecast/Cast (8009, 8008), Android TV Remote v2 (6466, 6467) ve ADB (5555)
 * TCP portlarını kısa zaman aşımıyla yoklar.
 * Not: Android TV'ler bekleme (standby) modunda ağda kalabildiği için bu yöntem
 * "TV ağda uyanık mı" bilgisini verir. Opsiyonel ADB yoklaması ayarlardan açılabilir.
 */
class AndroidTvDriver(
    private val isAdbProbeEnabled: () -> Boolean = { false },
) : DeviceDriver {

    override suspend fun fetchState(device: Device): DeviceState = safeState {
        require(device.host.isNotBlank()) { "TV IP adresi girilmemiş" }

        val reachablePort = withContext(Dispatchers.IO) {
            PROBE_PORTS.firstOrNull { port ->
                runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(device.host, port), PORT_TIMEOUT_MS)
                    }
                }.isSuccess
            }
        }

        if (reachablePort == null) {
            return@safeState DeviceState(
                online = false,
                power = false,
                statusText = "Kapalı ya da uykuda",
            )
        }

        if (isAdbProbeEnabled()) {
            when (AdbTvProbe.probeDisplayState(device.host)) {
                AdbTvProbe.DisplayState.ON -> return@safeState DeviceState(
                    online = true,
                    power = true,
                    statusText = "Açık (ekran ON)",
                )
                AdbTvProbe.DisplayState.OFF -> return@safeState DeviceState(
                    online = true,
                    power = false,
                    statusText = "Beklemede (ekran kapalı)",
                )
                AdbTvProbe.DisplayState.UNKNOWN -> Unit
            }
        }

        DeviceState(
            online = true,
            power = true,
            statusText = "Açık / uyanık",
        )
    }

    override suspend fun send(device: Device, command: DeviceCommand): DeviceState {
        throw UnsupportedCommandException(command)
    }

    companion object {
        val PROBE_PORTS = listOf(8009, 8008, 6466, 6467, 5555)
        const val PORT_TIMEOUT_MS = 300
    }
}
