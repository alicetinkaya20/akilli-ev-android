package com.akilliev.app.discovery

import android.content.Context
import android.net.wifi.WifiManager
import com.akilliev.app.driver.midea.MideaAcCommand
import com.akilliev.app.driver.midea.MideaDriver
import com.akilliev.app.driver.miio.MiioClient
import com.akilliev.app.model.Protocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/** Ağda bulunan, henüz eklenmemiş cihaz. */
data class FoundDevice(
    val ip: String,
    val protocol: Protocol,
    val hint: String,          // örn. "miIO id 123456" ya da Tuya gwId
    val deviceId: String = "",
    val version: String = "",
)

/**
 * Yerel ağı tarar:
 *  - Xiaomi: UDP 54321'e "hello" yayını, yanıt veren her cihaz miIO'dur.
 *  - Tuya (Günsan priz): cihazlar UDP 6667 portuna kendini duyurur; o yayınlar dinlenir.
 *  - Midea (Kaira klima): UDP 6445'e keşif yayını gönderilir, yanıt veren V2/V3 cihazlar toplanır.
 */
class LanScanner(private val context: Context) {

    suspend fun scan(durationMs: Int = 6000): List<FoundDevice> = withMulticastLock {
        coroutineScope {
            val miio = async { scanMiio(durationMs) }
            val tuya = async { listenTuya(durationMs) }
            val midea = async { scanMidea(durationMs) }
            (miio.await() + tuya.await() + midea.await()).distinctBy { it.ip to it.protocol }
        }
    }

    private suspend fun scanMiio(durationMs: Int): List<FoundDevice> = withContext(Dispatchers.IO) {
        val found = mutableListOf<FoundDevice>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 500
                val hello = ByteArray(32) { 0xFF.toByte() }.apply {
                    this[0] = 0x21; this[1] = 0x31; this[2] = 0x00; this[3] = 0x20
                }
                val target = InetAddress.getByName("255.255.255.255")
                repeat(3) { socket.send(DatagramPacket(hello, hello.size, target, MiioClient.PORT)) }

                val end = System.currentTimeMillis() + durationMs
                val buf = ByteArray(64)
                while (System.currentTimeMillis() < end) {
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        socket.receive(p)
                        val id = ByteBuffer.wrap(buf).getInt(8).toUInt().toString()
                        found += FoundDevice(p.address.hostAddress ?: continue, Protocol.MIIO, "miIO id $id", id)
                    } catch (_: SocketTimeoutException) { /* devam */ }
                }
            }
        }
        found
    }

    private suspend fun scanMidea(durationMs: Int): List<FoundDevice> = withContext(Dispatchers.IO) {
        val found = mutableListOf<FoundDevice>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 500
                val target = InetAddress.getByName("255.255.255.255")
                val packet = MideaAcCommand.DISCOVERY_PACKET
                repeat(3) {
                    socket.send(DatagramPacket(packet, packet.size, target, MideaDriver.DISCOVERY_PORT))
                }

                val end = System.currentTimeMillis() + durationMs
                val buf = ByteArray(512)
                while (System.currentTimeMillis() < end) {
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        socket.receive(p)
                        val ip = p.address.hostAddress ?: continue
                        val parsed = parseMideaDiscoveryResponse(buf, p.length, ip) ?: continue
                        found += parsed
                    } catch (_: SocketTimeoutException) { /* devam */ }
                }
            }
        }
        found
    }

    private suspend fun listenTuya(durationMs: Int): List<FoundDevice> = withContext(Dispatchers.IO) {
        val found = mutableListOf<FoundDevice>()
        val udpKey = SecretKeySpec(MiioClient.md5("yGAdlopoPVldABfn".toByteArray()), "AES")
        runCatching {
            DatagramSocket(TUYA_BROADCAST_PORT).use { socket ->
                socket.soTimeout = 500
                val end = System.currentTimeMillis() + durationMs
                val buf = ByteArray(1024)
                while (System.currentTimeMillis() < end) {
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        socket.receive(p)
                        if (p.length < 28) continue
                        val enc = buf.copyOfRange(20, p.length - 8)
                        val json = Cipher.getInstance("AES/ECB/PKCS5Padding")
                            .apply { init(Cipher.DECRYPT_MODE, udpKey) }.doFinal(enc).decodeToString()
                        val o = Json.parseToJsonElement(json).jsonObject
                        found += FoundDevice(
                            ip = o["ip"]?.jsonPrimitive?.contentOrNull ?: p.address.hostAddress ?: continue,
                            protocol = Protocol.TUYA,
                            hint = "Tuya ${o["productKey"]?.jsonPrimitive?.contentOrNull.orEmpty()}",
                            deviceId = o["gwId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            version = o["version"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        )
                    } catch (_: SocketTimeoutException) {
                    } catch (_: Exception) { /* çözülemeyen paket: atla */ }
                }
            }
        }
        found
    }

    private suspend fun <T> withMulticastLock(block: suspend () -> T): T {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("akilliev-scan").apply { setReferenceCounted(false); acquire() }
        return try { block() } finally { lock.release() }
    }

    companion object {
        const val TUYA_BROADCAST_PORT = 6667

        /** UDP 6445 Midea keşif yanıtını (V2: 5A5A veya V3: 8370) çözümler. */
        internal fun parseMideaDiscoveryResponse(buf: ByteArray, length: Int, ip: String): FoundDevice? {
            if (length < 32) return null
            val isV3 = buf[0] == 0x83.toByte() && buf[1] == 0x70.toByte()
            val isV2 = buf[0] == 0x5A.toByte() && buf[1] == 0x5A.toByte()
            if (!isV3 && !isV2) return null

            val idOffset = if (isV3) 26 else 20
            if (length < idOffset + 6) return null

            var deviceId = 0L
            for (i in 0 until 6) {
                deviceId = deviceId or ((buf[idOffset + i].toLong() and 0xFF) shl (i * 8))
            }
            val version = if (isV3) "V3" else "V2"
            return FoundDevice(
                ip = ip,
                protocol = Protocol.MIDEA,
                hint = "Midea / Kaira ($version) id $deviceId",
                deviceId = deviceId.toString(),
                version = version,
            )
        }
    }
}
