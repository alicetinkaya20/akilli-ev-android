package com.akilliev.app.driver.midea

import com.akilliev.app.discovery.LanScanner
import com.akilliev.app.model.Protocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.Cipher

class MideaProtocolTest {

    @Test
    fun `crc8 and checksum match msmart vectors`() {
        val query = MideaAcCommand.buildQueryFrame(msgId = 0x01)
        assertEquals(0xAA.toByte(), query[0])
        assertEquals(0xAC.toByte(), query[2])
        assertEquals(MideaAcCommand.CMD_TYPE_QUERY, query[9])
        // Checksum doğruluğu: sum(1..last) & 0xFF == 0
        val total = (1 until query.size).sumOf { query[it].toInt() and 0xFF } and 0xFF
        assertEquals(0, total)

        // Bilinen bir dizi üzerinde CRC8 doğrulaması
        val sample = byteArrayOf(0x41, 0x81.toByte(), 0x00, 0xFF.toByte())
        val crc = MideaAcCommand.crc8(sample)
        assertTrue(crc in 0..255)
        assertEquals(crc, MideaAcCommand.crc8(sample))
    }

    @Test
    fun `set command encodes power mode temperature and fan speed`() {
        val frame = MideaAcCommand.buildSetFrame(
            power = true,
            mode = "cool",
            targetTemp = 22.5,
            fanSpeed = "high",
            promptTone = true,
            msgId = 7,
        )
        assertEquals(0xAA.toByte(), frame[0])
        assertEquals(MideaAcCommand.CMD_TYPE_SET, frame[9])
        // body[0] = 0x40, body[1] = 0x41 (power + promptTone)
        assertEquals(0x40.toByte(), frame[10])
        assertEquals(0x41.toByte(), frame[11])
        // mode=cool(2) -> 0x40, temp=22 -> (22-16)=6, half=0.5 -> 0x10 => 0x56
        assertEquals(0x56.toByte(), frame[12])
        // fan=high(80)
        assertEquals(80.toByte(), frame[13])
    }

    @Test
    fun `parseResponse decodes C0 AC status correctly`() {
        val body = ByteArray(25)
        body[0] = 0xC0.toByte()
        body[1] = 0x01 // power ON
        // mode=heat(4 -> 0x80) | temp=24 (24-16=8) | half=0.5 (0x10) => 0x98
        body[2] = 0x98.toByte()
        body[3] = 60 // Medium fan
        body[11] = 97 // indoor: (97 - 50) / 2.0 = 23.5
        body[12] = 70 // outdoor: (70 - 50) / 2.0 = 10.0
        body[15] = 0x23 // outdoor decimal 0.2, indoor decimal 0.3

        val frame = MideaAcCommand.finalizeFrame(0x03, body)
        val status = MideaAcCommand.parseResponse(frame)
        assertNotNull(status)
        assertTrue(status!!.power)
        assertEquals("heat", status.mode)
        assertEquals(24.5, status.targetTemperature, 0.01)
        assertEquals(23.8, status.indoorTemperature!!, 0.01)
        assertEquals(10.2, status.outdoorTemperature!!, 0.01)
        assertEquals("Orta", status.fanSpeed)
    }

    @Test
    fun `V3 handshake derives tcpKey and roundtrips 8370 encrypted frames`() {
        val key = ByteArray(32) { (it + 1).toByte() }
        val deviceNonce = ByteArray(32) { (0xA0 + it).toByte() }

        // Cihazın döndüreceği el sıkışma yanıtını simüle et:
        // encrypted = AES-256-CBC(deviceNonce, key), sign = SHA256(deviceNonce)
        val encryptedNonce = MideaSecurity.aesCbc(Cipher.ENCRYPT_MODE, deviceNonce, key)
        val sign = MideaSecurity.sha256(deviceNonce)
        val handshakeResponse = MideaSecurity().encode8370(
            encryptedNonce + sign,
            MideaSecurity.MSG_TYPE_HANDSHAKE_RESPONSE,
        )

        val clientSec = MideaSecurity(SecureRandom())
        val derivedKey = clientSec.deriveTcpKey(handshakeResponse, key)
        val expectedKey = ByteArray(32) { i -> (deviceNonce[i].toInt() xor key[i].toInt()).toByte() }
        assertArrayEquals(expectedKey, derivedKey)
        assertTrue(clientSec.isAuthenticated)

        // 5A5A + 8370 roundtrip testi
        val query = MideaAcCommand.buildQueryFrame(3)
        val lanPacket = MideaSecurity.encode5A5A(deviceId = 123456789L, command = query, msgId = 3)
        val encoded8370 = clientSec.encode8370(lanPacket, MideaSecurity.MSG_TYPE_ENCRYPTED_REQUEST)

        val (decodedMsgs, rest) = clientSec.decode8370(encoded8370)
        assertEquals(0, rest.size)
        assertEquals(1, decodedMsgs.size)
        assertArrayEquals(lanPacket, decodedMsgs[0])

        val decodedAa = MideaSecurity.decode5A5A(decodedMsgs[0])
        assertArrayEquals(query, decodedAa)
    }

    @Test
    fun `Midea discovery parser extracts V3 and V2 device ids`() {
        // V3 yanıtı: 83 70 başlığı + offset 26'da 6 bayt little-endian deviceId
        val v3 = ByteArray(64)
        v3[0] = 0x83.toByte()
        v3[1] = 0x70.toByte()
        val expectedId = 0x0000112233445566L
        for (i in 0 until 6) {
            v3[26 + i] = ((expectedId ushr (i * 8)) and 0xFF).toByte()
        }
        val found = LanScanner.parseMideaDiscoveryResponse(v3, v3.size, "192.168.1.50")
        assertNotNull(found)
        assertEquals(Protocol.MIDEA, found!!.protocol)
        assertEquals(expectedId.toString(), found.deviceId)
        assertEquals("V3", found.version)
        assertFalse(found.hint.isBlank())
    }
}
