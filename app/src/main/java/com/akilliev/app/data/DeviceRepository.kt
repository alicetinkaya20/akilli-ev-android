package com.akilliev.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.akilliev.app.model.Device
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "devices")

/**
 * Cihaz listesini telefonda saklar (JSON olarak DataStore'da).
 * token ve localKey alanları Android Keystore AES-256-GCM anahtarıyla şifrelenerek saklanır.
 */
class DeviceRepository(private val context: Context) {

    private val key = stringPreferencesKey("device_list")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val devices: Flow<List<Device>> = context.dataStore.data.map { prefs ->
        prefs[key]?.let { raw ->
            runCatching { json.decodeFromString<List<Device>>(raw) }
                .getOrNull()
                ?.map { it.decryptSecrets() }
        } ?: emptyList()
    }

    suspend fun upsert(device: Device) = update { list ->
        list.filterNot { it.id == device.id } + device
    }

    suspend fun remove(id: String) = update { list -> list.filterNot { it.id == id } }

    private suspend fun update(transform: (List<Device>) -> List<Device>) {
        context.dataStore.edit { prefs ->
            val current = prefs[key]?.let { raw ->
                runCatching { json.decodeFromString<List<Device>>(raw) }
                    .getOrNull()
                    ?.map { it.decryptSecrets() }
            } ?: emptyList()
            val updated = transform(current).map { it.encryptSecrets() }
            prefs[key] = json.encodeToString(updated)
        }
    }

    private fun Device.encryptSecrets(): Device = copy(
        token = SecretCipher.encrypt(token),
        localKey = SecretCipher.encrypt(localKey),
    )

    private fun Device.decryptSecrets(): Device = copy(
        token = SecretCipher.decrypt(token),
        localKey = SecretCipher.decrypt(localKey),
    )
}
