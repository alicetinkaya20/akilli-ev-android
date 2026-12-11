package com.akilliev.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.akilliev.app.model.Scene
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.sceneDataStore by preferencesDataStore(name = "scenes")

/** Sahne listesini telefonda DataStore'da JSON olarak saklar. */
class SceneRepository(private val context: Context) {

    private val key = stringPreferencesKey("scene_list")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val scenes: Flow<List<Scene>> = context.sceneDataStore.data.map { prefs ->
        prefs[key]?.let { runCatching { json.decodeFromString<List<Scene>>(it) }.getOrNull() }
            ?: emptyList()
    }

    suspend fun upsert(scene: Scene) = update { list ->
        list.filterNot { it.id == scene.id } + scene
    }

    suspend fun remove(id: String) = update { list -> list.filterNot { it.id == id } }

    private suspend fun update(transform: (List<Scene>) -> List<Scene>) {
        context.sceneDataStore.edit { prefs ->
            val current = prefs[key]?.let { runCatching { json.decodeFromString<List<Scene>>(it) }.getOrNull() }
                ?: emptyList()
            prefs[key] = json.encodeToString(transform(current))
        }
    }
}
