package com.akilliev.app.driver.midea

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Midea V3 yerel ağ güvenlik ve çerçeveleme katmanı (msmart-ng / security.py referanslı).
 * - 8370 dış çerçevesi (V3 el sıkışma + AES-256-CBC + SHA-256 imza)
 * - 5A5A yerel LAN paketi (AES-128-ECB + MD5 imza)
 */
class MideaSecurity(
    private val random: SecureRandom = SecureRandom(),
) {
    private var tcpKey: ByteArray? = null
    private var requestCount: Int = 0
    private var responseCount: Int = 0

    val isAuthenticated: Boolean get() = tcpKey != null

    /**
     * V3 el sıkışma yanıtından (72 baytlık 8370 paketi veya 64 baytlık yük)
     * oturum anahtarını (tcpKey) türetir.
     */
    fun deriveTcpKey(response: ByteArray, key: ByteArray): ByteArray {
        require(key.size == 32) { "Midea V3 key 32 bayt (64 hex karakter) olmalı" }
        val body = when {
            response.size >= 70 && response[0] == 0x83.toByte() && response[1] == 0x70.toByte() ->
                response.copyOfRange(6, 70)
            response.size >= 64 -> response.copyOfRange(0, 64)
            else -> throw IllegalArgumentException("Geçersiz Midea el sıkışma yanıtı (${response.size} bayt)")
        }
        val encrypted = body.copyOfRange(0, 32)
        val sign = body.copyOfRange(32, 64)
        val plain = aesCbc(Cipher.DECRYPT_MODE, encrypted, key)
        val expectedSign = sha256(plain)
        check(expectedSign.contentEquals(sign)) { "Midea el sıkışma imzası doğrulanamadı" }

        val derived = ByteArray(32) { i -> (plain[i].toInt() xor key[i].toInt()).toByte() }
        tcpKey = derived
        requestCount = 0
        responseCount = 0
        return derived
    }

    /** V3 el sıkışma isteği: token baytlarını 8370 çerçevesine sarar (şifresiz, msgType=0x0). */
    fun buildHandshakeRequest(token: ByteArray): ByteArray =
        encode8370(token, MSG_TYPE_HANDSHAKE_REQUEST)

    /** 8370 çerçevesi oluşturur. */
    fun encode8370(data: ByteArray, msgType: Int): ByteArray {
        val header = ByteArray(6)
        header[0] = 0x83.toByte()
        header[1] = 0x70.toByte()
        header[4] = 0x20.toByte()

        var payload = data
        var paddingLen = 0

        if (msgType == MSG_TYPE_ENCRYPTED_REQUEST || msgType == MSG_TYPE_ENCRYPTED_RESPONSE) {
            val key = checkNotNull(tcpKey) { "Önce V3 el sıkışması tamamlanmalı" }
            val withCount = ByteBuffer.allocate(2 + data.size)
                .order(ByteOrder.BIG_ENDIAN)
                .putShort((requestCount and 0xFFFF).toShort())
                .put(data)
                .array()
            requestCount = (requestCount + 1) and 0xFFFF

            val rem = withCount.size % 16
            val padded = if (rem == 0) {
                withCount
            } else {
                paddingLen = 16 - rem
                val pad = ByteArray(paddingLen).also { random.nextBytes(it) }
                withCount + pad
            }

            val totalPayloadSize = padded.size + 32 // şifreli veri + 32 bayt SHA-256 imza
            header[2] = ((totalPayloadSize shr 8) and 0xFF).toByte()
            header[3] = (totalPayloadSize and 0xFF).toByte()
            header[5] = (((paddingLen and 0x0F) shl 4) or (msgType and 0x0F)).toByte()

            val sign = sha256(header + padded)
            val encrypted = aesCbc(Cipher.ENCRYPT_MODE, padded, key)
            payload = encrypted + sign
        } else {
            header[2] = ((payload.size shr 8) and 0xFF).toByte()
            header[3] = (payload.size and 0xFF).toByte()
            header[5] = (msgType and 0x0F).toByte()
        }

        return header + payload
    }

    /** 8370 çerçevesini çözer ve iç yükü (ve kalan tamponu) döner. */
    fun decode8370(packet: ByteArray): Pair<List<ByteArray>, ByteArray> {
        val messages = mutableListOf<ByteArray>()
        var offset = 0

        while (offset + 6 <= packet.size) {
            if (packet[offset] != 0x83.toByte() || packet[offset + 1] != 0x70.toByte()) {
                throw IllegalArgumentException("Geçersiz 8370 başlığı")
            }
            val size = ((packet[offset + 2].toInt() and 0xFF) shl 8) or
                (packet[offset + 3].toInt() and 0xFF)
            val frameEnd = offset + 6 + size
            if (frameEnd > packet.size) break

            val header = packet.copyOfRange(offset, offset + 6)
            val flags = header[5].toInt() and 0xFF
            val padding = (flags shr 4) and 0x0F
            val msgType = flags and 0x0F
            val body = packet.copyOfRange(offset + 6, frameEnd)
            offset = frameEnd

            when (msgType) {
                MSG_TYPE_ENCRYPTED_RESPONSE, MSG_TYPE_ENCRYPTED_REQUEST -> {
                    val key = checkNotNull(tcpKey) { "Oturum anahtarı yok" }
                    require(body.size >= 48) { "Şifreli 8370 paketi çok kısa" }
                    val encrypted = body.copyOfRange(0, body.size - 32)
                    val sign = body.copyOfRange(body.size - 32, body.size)
                    val decrypted = aesCbc(Cipher.DECRYPT_MODE, encrypted, key)
                    val expectedSign = sha256(header + decrypted)
                    check(expectedSign.contentEquals(sign)) { "8370 paket imzası geçersiz" }
                    val unpaddedEnd = (decrypted.size - padding).coerceAtLeast(2)
                    responseCount = ((decrypted[0].toInt() and 0xFF) shl 8) or
                        (decrypted[1].toInt() and 0xFF)
                    messages += decrypted.copyOfRange(2, unpaddedEnd)
                }
                else -> messages += body
            }
        }

        val remaining = if (offset < packet.size) packet.copyOfRange(offset, packet.size) else ByteArray(0)
        return messages to remaining
    }

    companion object {
        const val MSG_TYPE_HANDSHAKE_REQUEST = 0x0
        const val MSG_TYPE_HANDSHAKE_RESPONSE = 0x1
        const val MSG_TYPE_ENCRYPTED_RESPONSE = 0x3
        const val MSG_TYPE_ENCRYPTED_REQUEST = 0x6

        private const val SIGN_KEY = "xhdiwjnchekd4d512chdjx5d8e4c394D2D7S"
        private val ECB_KEY: ByteArray = md5(SIGN_KEY.toByteArray(Charsets.US_ASCII))
        private val ZERO_IV = IvParameterSpec(ByteArray(16))

        /** 0xAA komut çerçevesini Midea 0x5A5A LAN paketine sarar. */
        fun encode5A5A(deviceId: Long, command: ByteArray, msgId: Int = 0): ByteArray {
            val encrypted = aesEcb(Cipher.ENCRYPT_MODE, command)
            val totalLength = 40 + encrypted.size + 16
            val header = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(0x5A.toByte())
                put(0x5A.toByte())
                put(0x01.toByte())
                put(0x11.toByte())
                putShort(totalLength.toShort())
                put(0x20.toByte())
                put(0x00.toByte())
                putInt(msgId)
                putLong(0L) // zaman damgası (opsiyonel)
                // 6 bayt little-endian cihaz ID
                for (i in 0 until 6) {
                    put(((deviceId ushr (i * 8)) and 0xFF).toByte())
                }
            }.array()
            val body = header + encrypted
            val signature = md5(body + SIGN_KEY.toByteArray(Charsets.US_ASCII))
            return body + signature
        }

        /** 0x5A5A LAN paketinin içindeki şifreli 0xAA yanıtını çözer. */
        fun decode5A5A(packet: ByteArray): ByteArray {
            require(packet.size >= 56 && packet[0] == 0x5A.toByte() && packet[1] == 0x5A.toByte()) {
                "Geçersiz 5A5A Midea paketi"
            }
            val totalLen = ((packet[5].toInt() and 0xFF) shl 8) or (packet[4].toInt() and 0xFF)
            val end = totalLen.coerceAtMost(packet.size)
            val encrypted = packet.copyOfRange(40, end - 16)
            return aesEcb(Cipher.DECRYPT_MODE, encrypted)
        }

        fun aesCbc(mode: Int, data: ByteArray, key: ByteArray): ByteArray =
            Cipher.getInstance("AES/CBC/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), ZERO_IV)
            }.doFinal(data)

        fun aesEcb(mode: Int, data: ByteArray): ByteArray =
            Cipher.getInstance("AES/ECB/PKCS5Padding").apply {
                init(mode, SecretKeySpec(ECB_KEY, "AES"))
            }.doFinal(data)

        fun sha256(data: ByteArray): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(data)

        fun md5(data: ByteArray): ByteArray =
            MessageDigest.getInstance("MD5").digest(data)

        fun hexToBytes(hex: String): ByteArray {
            val clean = hex.trim().replace(" ", "")
            require(clean.length % 2 == 0) { "Hex uzunluğu çift olmalı" }
            return ByteArray(clean.length / 2) { i ->
                clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }
    }
}
