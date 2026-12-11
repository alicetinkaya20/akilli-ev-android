package com.akilliev.app.driver.tuya

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class TuyaProtocolTest {

    private val testKey = "0123456789abcdef" // 16 bayt
    private val testKeyBytes = testKey.toByteArray()

    @Test
    fun `tuya 3_3 builds valid 55AA frame with version header on control`() {
        val client = TuyaClient("192.168.1.20", "dev123", testKey, version = "3.3")
        val frame = client.buildFrame33(TuyaClient.CMD_CONTROL, """{"dps":{"1":true}}""".toByteArray(), 1)
        val bb = ByteBuffer.wrap(frame)
        assertEquals(TuyaClient.PREFIX_55AA, bb.int)
        assertEquals(1, bb.int)
        assertEquals(TuyaClient.CMD_CONTROL, bb.int)
        val suffix = ByteBuffer.wrap(frame, frame.size - 4, 4).int
        assertEquals(TuyaClient.SUFFIX_AA55, suffix)
    }

    @Test
    fun `tuya 3_4 session key derivation and HMAC frame roundtrip`() {
        val localNonce = "0123456789abcdef".toByteArray()
        val remoteNonce = "fedcba9876543210".toByteArray()
        val sessionKey = TuyaClient.deriveSessionKey34(localNonce, remoteNonce, testKeyBytes)
        assertEquals(16, sessionKey.size)

        val client = TuyaClient("192.168.1.20", "dev123", testKey, version = "3.4")
        val json = """{"protocol":5,"t":1700000000,"data":{"dps":{"1":true}}}"""
        val frame = client.buildFrame34(
            cmd = TuyaClient.CMD_CONTROL_NEW,
            plaintext = json.toByteArray(),
            keyBytes = sessionKey,
            seqNo = 4,
            addVersionHeader = true,
        )

        val bb = ByteBuffer.wrap(frame)
        assertEquals(TuyaClient.PREFIX_55AA, bb.int)
        assertEquals(4, bb.int)
        assertEquals(TuyaClient.CMD_CONTROL_NEW, bb.int)

        val parsed = client.parseFrame34(frame, sessionKey)
        assertEquals(json, String(parsed, Charsets.UTF_8))
    }

    @Test
    fun `tuya 3_5 session key derivation and 6699 AES-GCM frame roundtrip`() {
        val localNonce = ByteArray(16) { (it + 1).toByte() }
        val remoteNonce = ByteArray(16) { (0xF0 - it).toByte() }
        val sessionKey = TuyaClient.deriveSessionKey35(localNonce, remoteNonce, testKeyBytes)
        assertEquals(16, sessionKey.size)

        val client = TuyaClient("192.168.1.20", "dev123", testKey, version = "3.5")
        val json = """{"dps":{"1":true,"19":425}}"""
        val iv = "123456789012".toByteArray()
        val frame = client.buildFrame35(
            cmd = TuyaClient.CMD_CONTROL_NEW,
            plaintext = json.toByteArray(),
            keyBytes = sessionKey,
            seqNo = 7,
            addVersionHeader = true,
            ivOverride = iv,
        )

        val bb = ByteBuffer.wrap(frame)
        assertEquals(TuyaClient.PREFIX_6699, bb.int)
        assertEquals(0.toShort(), bb.short)
        assertEquals(7, bb.int)
        assertEquals(TuyaClient.CMD_CONTROL_NEW, bb.int)
        val suffix = ByteBuffer.wrap(frame, frame.size - 4, 4).int
        assertEquals(TuyaClient.SUFFIX_9966, suffix)

        val parsed = client.parseFrame35(frame, sessionKey, hasRetcode = false)
        assertEquals(json, String(parsed, Charsets.UTF_8))
    }

    @Test
    fun `tuya 3_5 rejects tampered ciphertext via GCM tag`() {
        val client = TuyaClient("192.168.1.20", "dev123", testKey, version = "3.5")
        val frame = client.buildFrame35(
            cmd = TuyaClient.CMD_DP_QUERY_NEW,
            plaintext = """{"gwId":"x"}""".toByteArray(),
            keyBytes = testKeyBytes,
            seqNo = 2,
            addVersionHeader = false,
            ivOverride = "000000000001".toByteArray(),
        )
        // Şifreli veriden 1 bayt değiştir -> GCM doğrulaması hata fırlatmalı
        frame[32] = (frame[32].toInt() xor 0xFF).toByte()
        var failed = false
        try {
            client.parseFrame35(frame, testKeyBytes, hasRetcode = false)
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun `hmacSha256 produces 32-byte deterministic signature`() {
        val sig1 = TuyaClient.hmacSha256(testKeyBytes, "hello".toByteArray())
        val sig2 = TuyaClient.hmacSha256(testKeyBytes, "hello".toByteArray())
        assertEquals(32, sig1.size)
        assertArrayEquals(sig1, sig2)
    }
}
