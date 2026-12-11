package com.akilliev.app.driver.tuya

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Tuya yerel protokolü: sürüm 3.3, 3.4 ve 3.5 desteği (TCP 6668).
 * Günsan akıllı priz ("GG Smart") Tuya altyapılıdır. Referans: jasonacox/tinytuya (core.py).
 *
 * - 3.3: 0x000055AA çerçevesi, AES-128-ECB (localKey), CRC32
 * - 3.4: 0x000055AA çerçevesi, cmd 3/4/5 oturum anahtarı müzakeresi, AES-128-ECB (sessionKey), HMAC-SHA256
 * - 3.5: 0x00006699 çerçevesi, cmd 3/4/5 oturum anahtarı müzakeresi, AES-128-GCM (sessionKey, 12B IV + 16B tag)
 */
class TuyaClient(
    private val host: String,
    private val devId: String,
    localKey: String,
    private val version: String = "3.3",
    private val timeoutMs: Int = 4000,
    private val random: SecureRandom = SecureRandom(),
) {
    private val localKeyBytes = localKey.toByteArray(Charsets.UTF_8).also {
        require(it.size == 16) { "Tuya local key 16 karakter olmalı" }
    }
    private val localKeySpec = SecretKeySpec(localKeyBytes, "AES")
    private var seq = 1

    init {
        require(version in SUPPORTED_VERSIONS) {
            "Desteklenmeyen Tuya sürümü: $version (desteklenenler: 3.3, 3.4, 3.5)"
        }
    }

    /** Tüm DP değerlerini okur. Örn. {"dps":{"1": true, "19": 1234}} */
    suspend fun query(): String {
        val cmd = if (version == "3.3") CMD_DP_QUERY else CMD_DP_QUERY_NEW
        val json = """{"gwId":"$devId","devId":"$devId","uid":"$devId","t":"${now()}"}"""
        return exchange(cmd, json)
    }

    /** DP değer(ler)ini yazar. Örn. dpsJson = """{"1":true}""" */
    suspend fun control(dpsJson: String): String {
        val cmd = if (version == "3.3") CMD_CONTROL else CMD_CONTROL_NEW
        val json = if (version == "3.3") {
            """{"devId":"$devId","uid":"$devId","t":"${now()}","dps":$dpsJson}"""
        } else {
            """{"protocol":5,"t":${now()},"data":{"dps":$dpsJson}}"""
        }
        return exchange(cmd, json)
    }

    private suspend fun exchange(cmd: Int, json: String): String = withContext(Dispatchers.IO) {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, PORT), timeoutMs)
            socket.soTimeout = timeoutMs
            val out = socket.getOutputStream()
            val input = DataInputStream(socket.getInputStream())

            when (version) {
                "3.3" -> {
                    val frame = buildFrame33(cmd, json.toByteArray(), seq++)
                    out.write(frame); out.flush()
                    readPayload33(input)
                }
                "3.4" -> {
                    val sessionKey = negotiateSessionKey34(out, input)
                    val frame = buildFrame34(cmd, json.toByteArray(), sessionKey, seq++, addVersionHeader = cmd == CMD_CONTROL_NEW)
                    out.write(frame); out.flush()
                    readPayload34(input, sessionKey)
                }
                "3.5" -> {
                    val sessionKey = negotiateSessionKey35(out, input)
                    val frame = buildFrame35(cmd, json.toByteArray(), sessionKey, seq++, addVersionHeader = cmd == CMD_CONTROL_NEW)
                    out.write(frame); out.flush()
                    readPayload35(input, sessionKey)
                }
                else -> error("Desteklenmeyen sürüm: $version")
            }
        }
    }

    // --- Tuya 3.3 ---

    internal fun buildFrame33(cmd: Int, plaintext: ByteArray, seqNo: Int): ByteArray {
        val encrypted = aesEcb(Cipher.ENCRYPT_MODE, plaintext, localKeySpec)
        val payload = if (cmd == CMD_DP_QUERY) encrypted
        else "3.3".toByteArray() + ByteArray(12) + encrypted

        val head = ByteBuffer.allocate(16)
            .putInt(PREFIX_55AA).putInt(seqNo).putInt(cmd).putInt(payload.size + 8).array()
        val body = head + payload
        val crc = CRC32().apply { update(body) }.value.toInt()
        return body + ByteBuffer.allocate(8).putInt(crc).putInt(SUFFIX_AA55).array()
    }

    private fun readPayload33(input: DataInputStream): String {
        repeat(3) {
            val prefix = input.readInt()
            check(prefix == PREFIX_55AA) { "Beklenmeyen Tuya 3.3 yanıtı" }
            input.readInt() // seq
            input.readInt() // cmd
            val len = input.readInt()
            val rest = ByteArray(len).also { input.readFully(it) }
            var data = rest.copyOfRange(4, len - 8)
            if (data.isEmpty()) return@repeat
            if (data.size >= 15 && String(data, 0, 3) == "3.3") data = data.copyOfRange(15, data.size)
            return String(aesEcb(Cipher.DECRYPT_MODE, data, localKeySpec))
        }
        return "{}"
    }

    // --- Tuya 3.4 (HMAC-SHA256 + cmd 3/4/5 oturum anahtarı) ---

    private fun negotiateSessionKey34(out: OutputStream, input: DataInputStream): ByteArray {
        val localNonce = ByteArray(16).also { random.nextBytes(it) }
        out.write(buildFrame34(CMD_SESS_KEY_NEG_START, localNonce, localKeyBytes, seq++, addVersionHeader = false))
        out.flush()

        val respPlain = readRawPayload34(input, localKeyBytes)
        require(respPlain.size >= 48) { "Tuya 3.4 el sıkışma yanıtı eksik (${respPlain.size} bayt)" }
        val remoteNonce = respPlain.copyOfRange(0, 16)
        val rkeyHmac = respPlain.copyOfRange(16, 48)
        val expectedHmac = hmacSha256(localKeyBytes, localNonce)
        check(rkeyHmac.contentEquals(expectedHmac)) { "Tuya 3.4 cihaz HMAC doğrulaması başarısız" }

        val finishPayload = hmacSha256(localKeyBytes, remoteNonce)
        out.write(buildFrame34(CMD_SESS_KEY_NEG_FINISH, finishPayload, localKeyBytes, seq++, addVersionHeader = false))
        out.flush()

        return deriveSessionKey34(localNonce, remoteNonce, localKeyBytes)
    }

    internal fun buildFrame34(
        cmd: Int,
        plaintext: ByteArray,
        keyBytes: ByteArray,
        seqNo: Int,
        addVersionHeader: Boolean,
    ): ByteArray {
        val raw = if (addVersionHeader) "3.4".toByteArray() + ByteArray(12) + plaintext else plaintext
        val encrypted = aesEcb(Cipher.ENCRYPT_MODE, raw, SecretKeySpec(keyBytes, "AES"))
        val head = ByteBuffer.allocate(16)
            .putInt(PREFIX_55AA)
            .putInt(seqNo)
            .putInt(cmd)
            .putInt(encrypted.size + 36) // 32B HMAC + 4B suffix
            .array()
        val body = head + encrypted
        val hmac = hmacSha256(keyBytes, body)
        val tail = ByteBuffer.allocate(4).putInt(SUFFIX_AA55).array()
        return body + hmac + tail
    }

    internal fun parseFrame34(frame: ByteArray, keyBytes: ByteArray): ByteArray {
        require(frame.size >= 52) { "Tuya 3.4 çerçevesi çok kısa" }
        val bb = ByteBuffer.wrap(frame)
        check(bb.int == PREFIX_55AA) { "Geçersiz Tuya 3.4 başlığı" }
        bb.int // seq
        bb.int // cmd
        val len = bb.int
        val bodyEnd = 16 + len - 36
        val hmacStart = bodyEnd
        val hmacEnd = hmacStart + 32
        val headerAndData = frame.copyOfRange(0, bodyEnd)
        val receivedHmac = frame.copyOfRange(hmacStart, hmacEnd)
        check(hmacSha256(keyBytes, headerAndData).contentEquals(receivedHmac)) {
            "Tuya 3.4 HMAC doğrulaması başarısız"
        }
        // retcode (4 bayt) şifreli yükün önünde gelir (cihaz yanıtlarında)
        val encrypted = if (bodyEnd > 20 && (bodyEnd - 20) % 16 == 0) {
            frame.copyOfRange(20, bodyEnd)
        } else {
            frame.copyOfRange(16, bodyEnd)
        }
        if (encrypted.isEmpty()) return ByteArray(0)
        var plain = aesEcb(Cipher.DECRYPT_MODE, encrypted, SecretKeySpec(keyBytes, "AES"))
        if (plain.size >= 15 && String(plain, 0, 3) == "3.4") {
            plain = plain.copyOfRange(15, plain.size)
        }
        return plain
    }

    private fun readRawPayload34(input: DataInputStream, keyBytes: ByteArray): ByteArray {
        repeat(3) {
            val prefix = input.readInt()
            check(prefix == PREFIX_55AA) { "Beklenmeyen Tuya 3.4 yanıtı" }
            val seqNo = input.readInt()
            val cmd = input.readInt()
            val len = input.readInt()
            val rest = ByteArray(len).also { input.readFully(it) }
            val full = ByteBuffer.allocate(16 + len)
                .putInt(prefix).putInt(seqNo).putInt(cmd).putInt(len).put(rest).array()
            val plain = parseFrame34(full, keyBytes)
            if (plain.isNotEmpty()) return plain
        }
        return ByteArray(0)
    }

    private fun readPayload34(input: DataInputStream, sessionKey: ByteArray): String {
        val plain = readRawPayload34(input, sessionKey)
        return if (plain.isEmpty()) "{}" else String(plain, Charsets.UTF_8)
    }

    // --- Tuya 3.5 (6699 öneki + AES-128-GCM + cmd 3/4/5 oturum anahtarı) ---

    private fun negotiateSessionKey35(out: OutputStream, input: DataInputStream): ByteArray {
        val localNonce = ByteArray(16).also { random.nextBytes(it) }
        out.write(buildFrame35(CMD_SESS_KEY_NEG_START, localNonce, localKeyBytes, seq++, addVersionHeader = false))
        out.flush()

        val respPlain = readRawPayload35(input, localKeyBytes)
        require(respPlain.size >= 48) { "Tuya 3.5 el sıkışma yanıtı eksik (${respPlain.size} bayt)" }
        val remoteNonce = respPlain.copyOfRange(0, 16)
        val rkeyHmac = respPlain.copyOfRange(16, 48)
        val expectedHmac = hmacSha256(localKeyBytes, localNonce)
        check(rkeyHmac.contentEquals(expectedHmac)) { "Tuya 3.5 cihaz HMAC doğrulaması başarısız" }

        val finishPayload = hmacSha256(localKeyBytes, remoteNonce)
        out.write(buildFrame35(CMD_SESS_KEY_NEG_FINISH, finishPayload, localKeyBytes, seq++, addVersionHeader = false))
        out.flush()

        return deriveSessionKey35(localNonce, remoteNonce, localKeyBytes)
    }

    internal fun buildFrame35(
        cmd: Int,
        plaintext: ByteArray,
        keyBytes: ByteArray,
        seqNo: Int,
        addVersionHeader: Boolean,
        ivOverride: ByteArray? = null,
    ): ByteArray {
        val raw = if (addVersionHeader) "3.5".toByteArray() + ByteArray(12) + plaintext else plaintext
        val iv = ivOverride ?: ByteArray(12).also { random.nextBytes(it) }
        require(iv.size == 12) { "AES-GCM IV 12 bayt olmalı" }

        val payloadLen = iv.size + raw.size + 16 // IV(12) + ciphertext + GCM tag(16)
        val header = ByteBuffer.allocate(18)
            .putInt(PREFIX_6699)
            .putShort(0) // unknown / reserved
            .putInt(seqNo)
            .putInt(cmd)
            .putInt(payloadLen)
            .array()
        val aad = header.copyOfRange(4, 18) // 14 bayt AAD

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            updateAAD(aad)
        }
        val encryptedWithTag = cipher.doFinal(raw)
        val tail = ByteBuffer.allocate(4).putInt(SUFFIX_9966).array()
        return header + iv + encryptedWithTag + tail
    }

    internal fun parseFrame35(frame: ByteArray, keyBytes: ByteArray, hasRetcode: Boolean = true): ByteArray {
        require(frame.size >= 18 + 12 + 16 + 4) { "Tuya 3.5 çerçevesi çok kısa" }
        val bb = ByteBuffer.wrap(frame)
        check(bb.int == PREFIX_6699) { "Geçersiz Tuya 3.5 başlığı" }
        bb.short // unknown
        bb.int // seq
        bb.int // cmd
        val len = bb.int
        val aad = frame.copyOfRange(4, 18)
        val iv = frame.copyOfRange(18, 30)
        val encryptedWithTag = frame.copyOfRange(30, 18 + len)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            updateAAD(aad)
        }
        var plain = cipher.doFinal(encryptedWithTag)
        if (hasRetcode && plain.size >= 4) {
            plain = plain.copyOfRange(4, plain.size)
        }
        if (plain.size >= 15 && String(plain, 0, 3) == "3.5") {
            plain = plain.copyOfRange(15, plain.size)
        }
        return plain
    }

    private fun readRawPayload35(input: DataInputStream, keyBytes: ByteArray): ByteArray {
        repeat(3) {
            val prefix = input.readInt()
            check(prefix == PREFIX_6699) { "Beklenmeyen Tuya 3.5 yanıtı" }
            val unknown = input.readShort()
            val seqNo = input.readInt()
            val cmd = input.readInt()
            val len = input.readInt()
            val rest = ByteArray(len + 4).also { input.readFully(it) }
            val full = ByteBuffer.allocate(18 + len + 4)
                .putInt(prefix).putShort(unknown).putInt(seqNo).putInt(cmd).putInt(len).put(rest).array()
            val plain = parseFrame35(full, keyBytes, hasRetcode = true)
            if (plain.isNotEmpty()) return plain
        }
        return ByteArray(0)
    }

    private fun readPayload35(input: DataInputStream, sessionKey: ByteArray): String {
        val plain = readRawPayload35(input, sessionKey)
        return if (plain.isEmpty()) "{}" else String(plain, Charsets.UTF_8)
    }

    private fun now() = System.currentTimeMillis() / 1000

    companion object {
        const val PORT = 6668
        const val PREFIX_55AA = 0x000055AA
        const val SUFFIX_AA55 = 0x0000AA55
        const val PREFIX_6699 = 0x00006699
        const val SUFFIX_9966 = 0x00009966

        const val CMD_SESS_KEY_NEG_START = 3
        const val CMD_SESS_KEY_NEG_RESP = 4
        const val CMD_SESS_KEY_NEG_FINISH = 5
        const val CMD_CONTROL = 7
        const val CMD_DP_QUERY = 10
        const val CMD_CONTROL_NEW = 13
        const val CMD_DP_QUERY_NEW = 16

        val SUPPORTED_VERSIONS = setOf("3.3", "3.4", "3.5")

        fun aesEcb(mode: Int, data: ByteArray, key: SecretKeySpec): ByteArray =
            Cipher.getInstance("AES/ECB/PKCS5Padding").apply { init(mode, key) }.doFinal(data)

        fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
            Mac.getInstance("HmacSHA256").apply {
                init(SecretKeySpec(key, "HmacSHA256"))
            }.doFinal(data)

        /** Tuya 3.4 oturum anahtarı: AES-128-ECB-NoPadding(localKey, localNonce XOR remoteNonce). */
        fun deriveSessionKey34(localNonce: ByteArray, remoteNonce: ByteArray, localKey: ByteArray): ByteArray {
            require(localNonce.size == 16 && remoteNonce.size == 16)
            val xored = ByteArray(16) { i -> (localNonce[i].toInt() xor remoteNonce[i].toInt()).toByte() }
            return Cipher.getInstance("AES/ECB/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(localKey, "AES"))
            }.doFinal(xored)
        }

        /** Tuya 3.5 oturum anahtarı: AES-128-GCM(localKey, iv=localNonce[0..12], localNonce XOR remoteNonce)[0..16]. */
        fun deriveSessionKey35(localNonce: ByteArray, remoteNonce: ByteArray, localKey: ByteArray): ByteArray {
            require(localNonce.size == 16 && remoteNonce.size == 16)
            val xored = ByteArray(16) { i -> (localNonce[i].toInt() xor remoteNonce[i].toInt()).toByte() }
            val iv = localNonce.copyOfRange(0, 12)
            val out = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(localKey, "AES"), GCMParameterSpec(128, iv))
            }.doFinal(xored)
            return out.copyOfRange(0, 16)
        }
    }
}
