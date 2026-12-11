package com.akilliev.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.akilliev.app.model.AppSettings
import com.akilliev.app.model.EnergySample
import com.akilliev.app.model.TemperatureSample
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.telemetryDataStore by preferencesDataStore(name = "telemetry")

/** Sıcaklık kayıtları, enerji ölçümleri ve uygulama ayarlarını DataStore'da JSON saklar. */
class TelemetryRepository(private val context: Context) {

    private val tempKey = stringPreferencesKey("temp_samples")
    private val energyKey = stringPreferencesKey("energy_samples")
    private val settingsKey = stringPreferencesKey("app_settings")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val temperatureSamples: Flow<List<TemperatureSample>> = context.telemetryDataStore.data.map { prefs ->
        prefs[tempKey]?.let { runCatching { json.decodeFromString<List<TemperatureSample>>(it) }.getOrNull() }
            ?: emptyList()
    }

    val energySamples: Flow<List<EnergySample>> = context.telemetryDataStore.data.map { prefs ->
        prefs[energyKey]?.let { runCatching { json.decodeFromString<List<EnergySample>>(it) }.getOrNull() }
            ?: emptyList()
    }

    val settings: Flow<AppSettings> = context.telemetryDataStore.data.map { prefs ->
        prefs[settingsKey]?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() }
            ?: AppSettings()
    }

    suspend fun currentSettings(): AppSettings = settings.first()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.telemetryDataStore.edit { prefs ->
            val current = prefs[settingsKey]?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() }
                ?: AppSettings()
            prefs[settingsKey] = json.encodeToString(transform(current))
        }
    }

    suspend fun addTemperatureSample(sample: TemperatureSample) {
        context.telemetryDataStore.edit { prefs ->
            val current = prefs[tempKey]?.let { runCatching { json.decodeFromString<List<TemperatureSample>>(it) }.getOrNull() }
                ?: emptyList()
            // Son 14 gün (~672 kayıt) saklanır.
            val cutoff = System.currentTimeMillis() - 14L * 24 * 60 * 60 * 1000
            val updated = (current.filter { it.timestampMs >= cutoff } + sample).takeLast(1000)
            prefs[tempKey] = json.encodeToString(updated)
        }
    }

    suspend fun addEnergySamples(samples: List<EnergySample>) {
        if (samples.isEmpty()) return
        context.telemetryDataStore.edit { prefs ->
            val current = prefs[energyKey]?.let { runCatching { json.decodeFromString<List<EnergySample>>(it) }.getOrNull() }
                ?: emptyList()
            // Son 30 gün saklanır.
            val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
            val updated = (current.filter { it.timestampMs >= cutoff } + samples).takeLast(3000)
            prefs[energyKey] = json.encodeToString(updated)
        }
    }
}
