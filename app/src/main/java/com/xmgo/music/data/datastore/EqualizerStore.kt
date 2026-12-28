package com.xmgo.music.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 均衡器设置（总开关 + 预设 id + 各频段 dB 值，按设备实际频段数存）。 */
@Serializable
data class EqualizerSettings(
    val enabled: Boolean = false,
    val presetId: String = "flat",
    val levels: List<Float> = emptyList()
)

class EqualizerStore(private val dataStore: DataStore<Preferences>) {
    private val key = stringPreferencesKey("equalizer_settings_json")
    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<EqualizerSettings> = dataStore.data.map { prefs ->
        prefs[key]?.let { raw ->
            runCatching { json.decodeFromString<EqualizerSettings>(raw) }.getOrNull()
        } ?: EqualizerSettings()
    }

    suspend fun save(value: EqualizerSettings) {
        dataStore.edit { prefs ->
            // 原值损坏时保留不覆盖，避免一次字段不兼容把用户设置清空
            if (prefs[key] != null && runCatching {
                    json.decodeFromString<EqualizerSettings>(prefs[key]!!)
                }.getOrNull() == null) return@edit
            prefs[key] = json.encodeToString(value)
        }
    }
}
