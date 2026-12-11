package com.akilliev.app.driver.midea

import com.akilliev.app.driver.DeviceDriver
import com.akilliev.app.driver.UnsupportedCommandException
import com.akilliev.app.driver.safeState
import com.akilliev.app.model.Device
import com.akilliev.app.model.DeviceCommand
import com.akilliev.app.model.DeviceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Kaira klima (NetHome Plus uygulaması) — Midea V3 yerel protokol sürücüsü (TCP 6444).
 *
 * Cihaz kaydında:
 *  - host = IP adresi
 *  - deviceId = Midea cihaz kimliği (sayısal)
 *  - token = V3 token (hex)
 *  - localKey = V3 key (64 hex karakter / 32 bayt)
 */
class MideaDriver : DeviceDriver {

    private val lastKnownStatus = ConcurrentHashMap<String, MideaAcCommand.AcStatus>()
    private val msgCounter = AtomicInteger(1)

    override suspend fun fetchState(device: Device): DeviceState = safeState {
        val status = exchange(device, MideaAcCommand.buildQueryFrame(nextMsgId()))
        lastKnownStatus[device.id] = status
        status.toDeviceState()
    }

    override suspend fun send(device: Device, command: DeviceCommand): DeviceState = safeState {
        val current = lastKnownStatus[device.id]
            ?: runCatching { exchange(device, MideaAcCommand.buildQueryFrame(nextMsgId())) }.getOrNull()

        var power = current?.power ?: true
        var mode = current?.mode ?: "cool"
        var targetTemp = current?.targetTemperature ?: 24.0
        var fanSpeed = current?.fanSpeed ?: "auto"

        when (command) {
            is DeviceCommand.SetPower -> power = command.on
            is DeviceCommand.SetMode -> {
                require(command.mode in MideaAcCommand.MODE_TO_CODE) { "Geçersiz klima modu: ${command.mode}" }
                mode = command.mode
                power = true
            }
            is DeviceCommand.SetTemperature -> {
                targetTemp = command.celsius
                power = true
            }
            is DeviceCommand.SetFanSpeed -> {
                fanSpeed = command.speed
            }
            else -> throw UnsupportedCommandException(command)
        }

        val setFrame = MideaAcCommand.buildSetFrame(
            power = power,
            mode = mode,
            targetTemp = targetTemp,
            fanSpeed = fanSpeed,
            msgId = nextMsgId(),
        )
        val status = exchange(device, setFrame)
        lastKnownStatus[device.id] = status
        status.toDeviceState()
    }

    private suspend fun exchange(device: Device, aaCommand: ByteArray): MideaAcCommand.AcStatus =
        withContext(Dispatchers.IO) {
            require(device.token.isNotBlank() && device.localKey.isNotBlank()) {
                "Midea V3 için token ve key gerekli (msmart-ng discover)"
            }
            val devId = device.deviceId.trim().toLongOrNull()
                ?: throw IllegalArgumentException("Midea cihaz ID sayısal olmalı")
            val tokenBytes = MideaSecurity.hexToBytes(device.token)
            val keyBytes = MideaSecurity.hexToBytes(device.localKey)
            val security = MideaSecurity()

            Socket().use { socket ->
                socket.connect(InetSocketAddress(device.host, PORT), TIMEOUT_MS)
                socket.soTimeout = TIMEOUT_MS
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                // 1. V3 el sıkışma (token ile auth, key ile oturum anahtarı türetme)
                out.write(security.buildHandshakeRequest(tokenBytes))
                out.flush()
                val handshakeResp = readAvailable8370(input)
                security.deriveTcpKey(handshakeResp, keyBytes)

                // 2. 0xAA komutunu 0x5A5A -> 0x8370 olarak gönder
                val lanPacket = MideaSecurity.encode5A5A(devId, aaCommand, nextMsgId())
                val frame8370 = security.encode8370(lanPacket, MideaSecurity.MSG_TYPE_ENCRYPTED_REQUEST)
                out.write(frame8370)
                out.flush()

                // 3. Yanıtı oku ve 0xC0 AC durumunu çöz
                var buffer = ByteArray(0)
                repeat(4) {
                    val chunk = readAvailable8370(input)
                    if (chunk.isEmpty()) return@repeat
                    val (messages, rest) = security.decode8370(buffer + chunk)
                    buffer = rest
                    for (msg in messages) {
                        val inner = if (msg.size >= 56 && msg[0] == 0x5A.toByte() && msg[1] == 0x5A.toByte()) {
                            MideaSecurity.decode5A5A(msg)
                        } else msg
                        MideaAcCommand.parseResponse(inner)?.let { return@withContext it }
                    }
                }
                throw IllegalStateException("Klimadan geçerli durum yanıtı alınamadı")
            }
        }

    private fun readAvailable8370(input: InputStream): ByteArray {
        val header = ByteArray(6)
        readFully(input, header, 0, 6)
        require(header[0] == 0x83.toByte() && header[1] == 0x70.toByte()) {
            "Beklenmeyen Midea 8370 yanıt başlığı"
        }
        val size = ((header[2].toInt() and 0xFF) shl 8) or (header[3].toInt() and 0xFF)
        val body = ByteArray(size)
        readFully(input, body, 0, size)
        return header + body
    }

    private fun readFully(input: InputStream, buf: ByteArray, offset: Int, length: Int) {
        var read = 0
        while (read < length) {
            val n = input.read(buf, offset + read, length - read)
            if (n < 0) throw IllegalStateException("Midea bağlantısı beklenmedik şekilde kapandı")
            read += n
        }
    }

    private fun MideaAcCommand.AcStatus.toDeviceState(): DeviceState {
        val modeTr = when (mode) {
            "cool" -> "Soğutma"
            "heat" -> "Isıtma"
            "dry" -> "Nem alma"
            "fan_only" -> "Fan"
            else -> "Otomatik"
        }
        return DeviceState(
            online = true,
            power = power,
            mode = mode,
            targetTemperature = targetTemperature,
            currentTemperature = indoorTemperature,
            fanSpeed = fanSpeed,
            statusText = if (power) "$modeTr • Fan: $fanSpeed" else "Kapalı",
        )
    }

    private fun nextMsgId(): Int = msgCounter.getAndIncrement() and 0xFF

    companion object {
        const val PORT = 6444
        const val DISCOVERY_PORT = 6445
        const val TIMEOUT_MS = 4000
    }
}
