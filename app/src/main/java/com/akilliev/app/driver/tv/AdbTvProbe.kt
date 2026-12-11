package com.akilliev.app.driver.tv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Opsiyonel ileri seviye ADB ekran durumu yoklayıcısı (varsayılan KAPALI).
 * TV'de ağ ADB (5555) açıksa ve cihaz daha önce yetkilendirildiyse,
 * "shell:dumpsys power" çıktısından ekranın gerçekten ON mu OFF/DOZE mu olduğunu okur.
 */
object AdbTvProbe {

    private const val A_CNXN = 0x4E584E43
    private const val A_OPEN = 0x4E45504F
    private const val A_WRTE = 0x45545257
    private const val A_CLSE = 0x45534C43
    private const val A_OKAY = 0x59414B4F

    enum class DisplayState { ON, OFF, UNKNOWN }

    suspend fun probeDisplayState(host: String, port: Int = 5555, timeoutMs: Int = 1200): DisplayState =
        withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                    socket.soTimeout = timeoutMs
                    val out = socket.getOutputStream()
                    val inp = socket.getInputStream()

                    // 1. ADB CNXN el sıkışması
                    out.write(buildAdbPacket(A_CNXN, 0x01000000, 4096, "host::akilliev\u0000".toByteArray()))
                    out.flush()
                    val cnxnResp = readAdbPacket(inp) ?: return@withContext DisplayState.UNKNOWN
                    if (cnxnResp.command != A_CNXN) return@withContext DisplayState.UNKNOWN

                    // 2. shell:dumpsys power komutu aç
                    val localId = 1
                    out.write(buildAdbPacket(A_OPEN, localId, 0, "shell:dumpsys power | grep -i 'Display Power'\u0000".toByteArray()))
                    out.flush()

                    val sb = StringBuilder()
                    repeat(8) {
                        val pkt = readAdbPacket(inp) ?: return@repeat
                        when (pkt.command) {
                            A_WRTE -> {
                                sb.append(String(pkt.data, Charsets.UTF_8))
                                out.write(buildAdbPacket(A_OKAY, localId, pkt.arg0, ByteArray(0)))
                                out.flush()
                            }
                            A_CLSE -> return@repeat
                        }
                    }

                    val text = sb.toString()
                    when {
                        text.contains("state=ON", ignoreCase = true) -> DisplayState.ON
                        text.contains("state=OFF", ignoreCase = true) ||
                            text.contains("state=DOZE", ignoreCase = true) -> DisplayState.OFF
                        else -> DisplayState.UNKNOWN
                    }
                }
            }.getOrDefault(DisplayState.UNKNOWN)
        }

    private data class AdbPacket(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private fun buildAdbPacket(command: Int, arg0: Int, arg1: Int, data: ByteArray): ByteArray {
        val checksum = data.sumOf { it.toInt() and 0xFF }
        val buf = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(command)
        buf.putInt(arg0)
        buf.putInt(arg1)
        buf.putInt(data.size)
        buf.putInt(checksum)
        buf.putInt(command xor -1)
        buf.put(data)
        return buf.array()
    }

    private fun readAdbPacket(input: InputStream): AdbPacket? {
        val header = ByteArray(24)
        if (!readExact(input, header)) return null
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = bb.int
        val arg0 = bb.int
        val arg1 = bb.int
        val len = bb.int
        bb.int // checksum
        bb.int // magic
        if (len < 0 || len > 65536) return null
        val data = ByteArray(len)
        if (len > 0 && !readExact(input, data)) return null
        return AdbPacket(cmd, arg0, arg1, data)
    }

    private fun readExact(input: InputStream, buf: ByteArray): Boolean {
        var read = 0
        while (read < buf.size) {
            val n = input.read(buf, read, buf.size - read)
            if (n < 0) return false
            read += n
        }
        return true
    }
}
