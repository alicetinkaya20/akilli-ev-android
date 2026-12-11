package com.akilliev.app.driver.tplink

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
 * TP-Link menzil genişletici (Tether uygulaması).
 * Genişletici açma/kapama gibi bir şey sunmaz; burada çevrimiçi mi değil mi gösterilir
 * ve detay ekranından web yönetim arayüzü (http://IP) açılır.
 * Yeni TP-Link yazılımları şifreli oturum açma kullandığı için bağlı cihaz listesi gibi
 * veriler okunmaz; istenirse ileride eklenebilir.
 */
class TpLinkExtenderDriver : DeviceDriver {

    override suspend fun fetchState(device: Device): DeviceState = safeState {
        val start = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            Socket().use { it.connect(InetSocketAddress(device.host, 80), 2000) }
        }
        DeviceState(online = true, statusText = "Çevrimiçi • ${System.currentTimeMillis() - start} ms")
    }

    override suspend fun send(device: Device, command: DeviceCommand): DeviceState =
        throw UnsupportedCommandException(command)
}
