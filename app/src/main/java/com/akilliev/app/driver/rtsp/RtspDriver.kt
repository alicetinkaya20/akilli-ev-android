package com.akilliev.app.driver.rtsp

import android.net.Uri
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
 * Kameralar. Xiaomi kameralar doğrudan RTSP vermez; araya go2rtc konur
 * (go2rtc "xiaomi" kaynağı ile kamerayı okur, rtsp://PC_IP:8554/kamera1 olarak yayınlar).
 * Görüntü CameraScreen içinde Media3/ExoPlayer ile oynatılır.
 */
class RtspDriver : DeviceDriver {

    override suspend fun fetchState(device: Device): DeviceState = safeState {
        val uri = Uri.parse(device.streamUrl.ifBlank { "rtsp://${device.host}:8554" })
        val host = uri.host ?: device.host
        val port = if (uri.port > 0) uri.port else 554
        withContext(Dispatchers.IO) {
            Socket().use { it.connect(InetSocketAddress(host, port), 2000) }
        }
        DeviceState(online = true, statusText = "Canlı yayın hazır")
    }

    override suspend fun send(device: Device, command: DeviceCommand): DeviceState =
        throw UnsupportedCommandException(command)
}
