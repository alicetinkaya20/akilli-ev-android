package com.akilliev.app.data

import com.akilliev.app.model.AppSettings
import com.akilliev.app.model.AutomationRule
import com.akilliev.app.model.Device
import com.akilliev.app.model.Scene
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val devices: List<Device>,
    val scenes: List<Scene>,
    val rules: List<AutomationRule>,
    val settings: AppSettings,
)

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = "akilliev-backup-v1",
    val saltB64: String,
    val ivB64: String,
    val cipherB64: String,
)

/**
 * Görev K: Cihazlar (token/key dahil), sahneler, kurallar ve ayarları
 * kullanıcı parolası ile PBKDF2-HMAC-SHA256 + AES-256-GCM kullanarak şifreler / çözer.
 */
object BackupCrypto {
    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encryptBackup(payload: BackupPayload, password: String): String {
        require(password.length >= 4) { "Yedek parolası en az 4 karakter olmalı" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveKey(password, salt)

        val plainBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        }
        val encrypted = cipher.doFinal(plainBytes)

        val envelope = EncryptedBackupEnvelope(
            saltB64 = Base64.getEncoder().encodeToString(salt),
            ivB64 = Base64.getEncoder().encodeToString(iv),
            cipherB64 = Base64.getEncoder().encodeToString(encrypted),
        )
        return json.encodeToString(envelope)
    }

    fun decryptBackup(envelopeJson: String, password: String): BackupPayload {
        val envelope = json.decodeFromString<EncryptedBackupEnvelope>(envelopeJson)
        require(envelope.format == "akilliev-backup-v1") { "Desteklenmeyen yedek dosyası biçimi" }
        val salt = Base64.getDecoder().decode(envelope.saltB64)
        val iv = Base64.getDecoder().decode(envelope.ivB64)
        val cipherBytes = Base64.getDecoder().decode(envelope.cipherB64)
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        }
        val plain = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        return json.decodeFromString(plain)
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}
