package com.akilliev.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.akilliev.app.model.AutomationRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.ruleDataStore by preferencesDataStore(name = "rules")

/** Otomasyon kurallarını telefonda DataStore'da JSON olarak saklar. */
class RuleRepository(private val context: Context) {

    private val key = stringPreferencesKey("rule_list")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val rules: Flow<List<AutomationRule>> = context.ruleDataStore.data.map { prefs ->
        prefs[key]?.let { runCatching { json.decodeFromString<List<AutomationRule>>(it) }.getOrNull() }
            ?: emptyList()
    }

    suspend fun upsert(rule: AutomationRule) = update { list ->
        list.filterNot { it.id == rule.id } + rule
    }

    suspend fun remove(id: String) = update { list -> list.filterNot { it.id == id } }

    suspend fun setEnabled(id: String, enabled: Boolean) = update { list ->
        list.map { if (it.id == id) it.copy(enabled = enabled) else it }
    }

    private suspend fun update(transform: (List<AutomationRule>) -> List<AutomationRule>) {
        context.ruleDataStore.edit { prefs ->
            val current = prefs[key]?.let { runCatching { json.decodeFromString<List<AutomationRule>>(it) }.getOrNull() }
                ?: emptyList()
            prefs[key] = json.encodeToString(transform(current))
        }
    }
}
