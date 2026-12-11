package com.akilliev.app.driver.miio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import java.util.concurrent.atomic.AtomicInteger

/**
 * Xiaomi miIO yerel protokolü (UDP 54321).
 *
 * Paket: 32 bayt başlık + AES-128-CBC ile şifreli JSON.
 *  - magic 0x2131 | uzunluk(2) | 0x00000000 | deviceId(4) | stamp(4) | MD5 checksum(16)
 *  - key = MD5(token), iv = MD5(key + token)
 *  - checksum = MD5(başlığın ilk 16 baytı + token + şifreli veri)
 *
 * Önce "hello" paketi gönderilip cihazın deviceId ve stamp değerleri öğrenilir.
 */
class MiioClient(
    private val host: String,
    tokenHex: String,
    private val timeoutMs: Int = 3000,
) {
    private val token: ByteArray = tokenHex.trim().hexToBytes().also {
        require(it.size == 16) { "miIO token 32 karakter (hex) olmalı" }
    }
    private val key = md5(token)
    private val iv = md5(key + token)

    private var deviceId: Int = 0
    private var stamp: Int = 0
    private var stampReceivedAt: Long = 0
    private val nextId = AtomicInteger((1..9000).random())

    suspend fun call(method: String, params: JsonElement): JsonElement = withContext(Dispatchers.IO) {
        DatagramSocket().use { socket ->
            socket.soTimeout = timeoutMs
            val address = InetAddress.getByName(host)
            handshake(socket, address)

            val id = nextId.incrementAndGet()
            val request = buildJsonObject {
                put("id", id)
                put("method", method)
                put("params", params)
            }.toString()

            val packet = encode(request.toByteArray())
            socket.send(DatagramPacket(packet, packet.size, address, PORT))

            val buffer = ByteArray(4096)
            val response = DatagramPacket(buffer, buffer.size)
            socket.receive(response)
            val json = decode(buffer.copyOf(response.length))
            val obj = Json.parseToJsonElement(json).jsonObject
            obj["error"]?.let { error(it.toString()) }
            obj["result"] ?: JsonObject(emptyMap())
        }
    }

    private fun handshake(socket: DatagramSocket, address: InetAddress) {
        val hello = ByteArray(32) { 0xFF.toByte() }.apply {
            this[0] = 0x21; this[1] = 0x31; this[2] = 0x00; this[3] = 0x20
        }
        socket.send(DatagramPacket(hello, hello.size, address, PORT))
        val buffer = ByteArray(64)
        val response = DatagramPacket(buffer, buffer.size)
        socket.receive(response)
        val bb = ByteBuffer.wrap(buffer)
        deviceId = bb.getInt(8)
        stamp = bb.getInt(12)
        stampReceivedAt = System.currentTimeMillis()
    }

    private fun encode(plain: ByteArray): ByteArray {
        val encrypted = aes(Cipher.ENCRYPT_MODE, plain)
        val elapsed = ((System.currentTimeMillis() - stampReceivedAt) / 1000).toInt()
        val header = ByteBuffer.allocate(16)
            .putShort(0x2131)
            .putShort((32 + encrypted.size).toShort())
            .putInt(0)
            .putInt(deviceId)
            .putInt(stamp + elapsed)
            .array()
        val checksum = md5(header + token + encrypted)
        return header + checksum + encrypted
    }

    private fun decode(packet: ByteArray): String {
        if (packet.size <= 32) error("Cihaz boş yanıt verdi (token yanlış olabilir)")
        val decrypted = aes(Cipher.DECRYPT_MODE, packet.copyOfRange(32, packet.size))
        return String(decrypted).trimEnd('\u0000')
    }

    private fun aes(mode: Int, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    companion object {
        const val PORT = 54321
        fun md5(data: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(data)
    }
}

internal fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0) { "Geçersiz hex" }
    return ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}

/** MIoT get_properties yanıtındaki değeri bulur. */
internal fun JsonElement.miotValue(siid: Int, piid: Int): JsonElement? =
    (this as? kotlinx.serialization.json.JsonArray)?.firstOrNull {
        val o = it.jsonObject
        o["siid"]?.jsonPrimitive?.int == siid && o["piid"]?.jsonPrimitive?.int == piid &&
            (o["code"]?.jsonPrimitive?.int ?: 0) == 0
    }?.jsonObject?.get("value")
