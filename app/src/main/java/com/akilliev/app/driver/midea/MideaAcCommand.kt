package com.akilliev.app.driver.midea

/**
 * Midea / Kaira klima 0xAA komut çerçevesi kodlayıcı ve yanıt çözücü.
 * Referans: mill1000/midea-msmart (command.py, crc8.py, device/AC).
 */
object MideaAcCommand {

    const val APPLIANCE_TYPE_AC: Byte = 0xAC.toByte()
    const val FRAME_MAGIC: Byte = 0xAA.toByte()
    const val CMD_TYPE_SET: Byte = 0x02
    const val CMD_TYPE_QUERY: Byte = 0x03

    /** Midea AC mod kodları. */
    val MODE_TO_CODE = mapOf(
        "auto" to 1,
        "cool" to 2,
        "dry" to 3,
        "heat" to 4,
        "fan_only" to 5,
    )

    val CODE_TO_MODE = MODE_TO_CODE.entries.associate { (k, v) -> v to k }

    /** Fan hızı eşlemeleri. */
    val FAN_TO_CODE = mapOf(
        "silent" to 20,
        "low" to 40,
        "medium" to 60,
        "high" to 80,
        "max" to 100,
        "auto" to 102,
        "Sessiz" to 20,
        "Düşük" to 40,
        "Orta" to 60,
        "Yüksek" to 80,
        "Otomatik" to 102,
    )

    data class AcStatus(
        val power: Boolean,
        val mode: String,
        val targetTemperature: Double,
        val indoorTemperature: Double?,
        val outdoorTemperature: Double?,
        val fanSpeed: String,
        val fanSpeedRaw: Int,
    )

    /** 0x41 durum sorgulama 0xAA çerçevesi üretir. */
    fun buildQueryFrame(msgId: Int = 1): ByteArray {
        val body = byteArrayOf(
            0x41, 0x81.toByte(), 0x00, 0xFF.toByte(),
            0x03, 0xFF.toByte(), 0x00, 0x02,
            0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x03, (msgId and 0xFF).toByte(),
        )
        return finalizeFrame(CMD_TYPE_QUERY, body)
    }

    /** 0x40 durum ayarlama 0xAA çerçevesi üretir. */
    fun buildSetFrame(
        power: Boolean,
        mode: String = "cool",
        targetTemp: Double = 24.0,
        fanSpeed: String = "auto",
        promptTone: Boolean = true,
        msgId: Int = 1,
    ): ByteArray {
        val clampedTemp = targetTemp.coerceIn(16.0, 30.0)
        val wholeTemp = clampedTemp.toInt()
        val halfBit = if ((clampedTemp - wholeTemp) >= 0.5) 0x10 else 0x00
        val modeCode = MODE_TO_CODE[mode] ?: 2
        val fanCode = FAN_TO_CODE[fanSpeed] ?: 102

        val body = ByteArray(25)
        body[0] = 0x40
        body[1] = ((if (power) 0x01 else 0x00) or (if (promptTone) 0x40 else 0x00)).toByte()
        body[2] = (((modeCode and 0x07) shl 5) or halfBit or ((wholeTemp - 16) and 0x0F)).toByte()
        body[3] = (fanCode and 0x7F).toByte()
        body[7] = 0x30 // salınım varsayılan kapalı
        body[24] = (msgId and 0xFF).toByte()
        return finalizeFrame(CMD_TYPE_SET, body)
    }

    /** 0xAA çerçeve başlığı, CRC8 ve toplam checksum ekler. */
    fun finalizeFrame(commandType: Byte, body: ByteArray): ByteArray {
        val bodyWithCrc = body + crc8(body).toByte()
        val totalLength = 10 + bodyWithCrc.size + 1
        val frame = ByteArray(totalLength)
        frame[0] = FRAME_MAGIC
        frame[1] = (totalLength - 1).toByte()
        frame[2] = APPLIANCE_TYPE_AC
        // 3..8 = 0x00
        frame[9] = commandType
        System.arraycopy(bodyWithCrc, 0, frame, 10, bodyWithCrc.size)
        frame[totalLength - 1] = checksum(frame, 1, totalLength - 1).toByte()
        return frame
    }

    /** 0xAA veya ham 0xC0 yanıtından AC durumunu çözer. */
    fun parseResponse(data: ByteArray): AcStatus? {
        val bodyOffset = when {
            data.size >= 26 && data[0] == FRAME_MAGIC -> 10
            data.size >= 16 && data[0] == 0xC0.toByte() -> 0
            else -> return null
        }
        val body = data.copyOfRange(bodyOffset, data.size)
        if (body.size < 16 || body[0] != 0xC0.toByte()) return null

        val power = (body[1].toInt() and 0x01) != 0
        val modeCode = (body[2].toInt() and 0xE0) ushr 5
        val mode = CODE_TO_MODE[modeCode] ?: "auto"
        val tempInt = (body[2].toInt() and 0x0F) + 16
        val tempHalf = if ((body[2].toInt() and 0x10) != 0) 0.5 else 0.0
        val targetTemp = tempInt + tempHalf

        val fanRaw = body[3].toInt() and 0x7F
        val fanSpeed = when {
            fanRaw <= 20 -> "Sessiz"
            fanRaw <= 40 -> "Düşük"
            fanRaw <= 60 -> "Orta"
            fanRaw <= 80 -> "Yüksek"
            fanRaw <= 100 -> "Maks"
            else -> "Otomatik"
        }

        val indoorRaw = body[11].toInt() and 0xFF
        val indoorDecimal = (body[15].toInt() and 0x0F) * 0.1
        val indoorTemp = if (indoorRaw in 1..254) {
            val base = (indoorRaw - 50) / 2.0
            if (base >= 0) base + indoorDecimal else base - indoorDecimal
        } else null

        val outdoorRaw = body[12].toInt() and 0xFF
        val outdoorDecimal = ((body[15].toInt() and 0xF0) ushr 4) * 0.1
        val outdoorTemp = if (outdoorRaw in 1..254) {
            val base = (outdoorRaw - 50) / 2.0
            if (base >= 0) base + outdoorDecimal else base - outdoorDecimal
        } else null

        return AcStatus(
            power = power,
            mode = mode,
            targetTemperature = targetTemp,
            indoorTemperature = indoorTemp,
            outdoorTemperature = outdoorTemp,
            fanSpeed = fanSpeed,
            fanSpeedRaw = fanRaw,
        )
    }

    /** Midea CRC-8/MAXIM (crc8_854_table, polinom 0x31 ters çevrilmiş 0x8C). */
    fun crc8(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0
        for (i in offset until offset + length) {
            crc = CRC8_854_TABLE[(crc xor (data[i].toInt() and 0xFF)) and 0xFF]
        }
        return crc and 0xFF
    }

    /** Midea çerçeve checksum: (-sum(bytes)) & 0xFF. */
    fun checksum(data: ByteArray, fromIndex: Int = 1, toIndex: Int = data.size): Int {
        var sum = 0
        for (i in fromIndex until toIndex) {
            sum += data[i].toInt() and 0xFF
        }
        return ((-sum) and 0xFF)
    }

    /** UDP 6445 yerel keşif yayın paketi (48 bayt). */
    val DISCOVERY_PACKET: ByteArray = byteArrayOf(
        0x5A, 0x5A, 0x01, 0x11, 0x48, 0x00, 0x92.toByte(), 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        0x7F, 0x75, 0xBD.toByte(), 0x6B, 0x3E, 0x4F, 0x8B.toByte(), 0x76,
        0x2E, 0x84.toByte(), 0x9C.toByte(), 0x6E, 0x57, 0x8D.toByte(), 0x65, 0x90.toByte(),
        0x03, 0x6E, 0x9D.toByte(), 0x43, 0x42, 0xA5.toByte(), 0x0F, 0x1F,
        0x56, 0x9E.toByte(), 0xB8.toByte(), 0x48, 0xCE.toByte(), 0x29, 0x20, 0x14,
    )

    private val CRC8_854_TABLE = intArrayOf(
        0x00, 0x5E, 0xBC, 0xE2, 0x61, 0x3F, 0xDD, 0x83, 0xC2, 0x9C, 0x7E, 0x20, 0xA3, 0xFD, 0x1F, 0x41,
        0x9D, 0xC3, 0x21, 0x7F, 0xFC, 0xA2, 0x40, 0x1E, 0x5F, 0x01, 0xE3, 0xBD, 0x3E, 0x60, 0x82, 0xDC,
        0x23, 0x7D, 0x9F, 0xC1, 0x42, 0x1C, 0xFE, 0xA0, 0xE1, 0xBF, 0x5D, 0x03, 0x80, 0xDE, 0x3C, 0x62,
        0xBE, 0xE0, 0x02, 0x5C, 0xDF, 0x81, 0x63, 0x3D, 0x7C, 0x22, 0xC0, 0x9E, 0x1D, 0x43, 0xA1, 0xFF,
        0x46, 0x18, 0xFA, 0xA4, 0x27, 0x79, 0x9B, 0xC5, 0x84, 0xDA, 0x38, 0x66, 0xE5, 0xBB, 0x59, 0x07,
        0xDB, 0x85, 0x67, 0x39, 0xBA, 0xE4, 0x06, 0x58, 0x19, 0x47, 0xA5, 0xFB, 0x78, 0x26, 0xC4, 0x9A,
        0x65, 0x3B, 0xD9, 0x87, 0x04, 0x5A, 0xB8, 0xE6, 0xA7, 0xF9, 0x1B, 0x45, 0xC6, 0x98, 0x7A, 0x24,
        0xF8, 0xA6, 0x44, 0x1A, 0x99, 0xC7, 0x25, 0x7B, 0x3A, 0x64, 0x86, 0xD8, 0x5B, 0x05, 0xE7, 0xB9,
        0x8C, 0xD2, 0x30, 0x6E, 0xED, 0xB3, 0x51, 0x0F, 0x4E, 0x10, 0xF2, 0xAC, 0x2F, 0x71, 0x93, 0xCD,
        0x11, 0x4F, 0xAD, 0xF3, 0x70, 0x2E, 0xCC, 0x92, 0xD3, 0x8D, 0x6F, 0x31, 0xB2, 0xEC, 0x0E, 0x50,
        0xAF, 0xF1, 0x13, 0x4D, 0xCE, 0x90, 0x72, 0x2C, 0x6D, 0x33, 0xD1, 0x8F, 0x0C, 0x52, 0xB0, 0xEE,
        0x32, 0x6C, 0x8E, 0xD0, 0x53, 0x0D, 0xEF, 0xB1, 0xF0, 0xAE, 0x4C, 0x12, 0x91, 0xCF, 0x2D, 0x73,
        0xCA, 0x94, 0x76, 0x28, 0xAB, 0xF5, 0x17, 0x49, 0x08, 0x56, 0xB4, 0xEA, 0x69, 0x37, 0xD5, 0x8B,
        0x57, 0x09, 0xEB, 0xB5, 0x36, 0x68, 0x8A, 0xD4, 0x95, 0xCB, 0x29, 0x77, 0xF4, 0xAA, 0x48, 0x16,
        0xE9, 0xB7, 0x55, 0x0B, 0x88, 0xD6, 0x34, 0x6A, 0x2B, 0x75, 0x97, 0xC9, 0x4A, 0x14, 0xF6, 0xA8,
        0x74, 0x2A, 0xC8, 0x96, 0x15, 0x4B, 0xA9, 0xF7, 0xB6, 0xE8, 0x0A, 0x54, 0xD7, 0x89, 0x6B, 0x35,
    )
}
