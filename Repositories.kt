package com.titan.tunnel.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.titan.tunnel.core.model.Profile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal val TitanJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    isLenient = true
}

private val Context.titanStore by preferencesDataStore(name = "titan")

class SettingsRepository(private val ctx: Context) {
    private val key = stringPreferencesKey("settings")

    val settings: Flow<AppSettings> = ctx.titanStore.data.map { decode(it[key]) }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        ctx.titanStore.edit { prefs ->
            prefs[key] = TitanJson.encodeToString(transform(decode(prefs[key])))
        }
    }

    private fun decode(raw: String?): AppSettings =
        raw?.let { runCatching { TitanJson.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
}

class ProfileRepository(private val ctx: Context) {
    private val key = stringPreferencesKey("profiles")

    val profiles: Flow<List<Profile>> = ctx.titanStore.data.map { decode(it[key]) }

    suspend fun get(id: String): Profile? = profiles.first().firstOrNull { it.id == id }

    suspend fun upsert(profile: Profile) = write { list ->
        val i = list.indexOfFirst { it.id == profile.id }
        if (i >= 0) list[i] = profile else list.add(profile)
    }

    suspend fun delete(id: String) = write { list -> list.removeAll { it.id == id } }

    private suspend fun write(block: (MutableList<Profile>) -> Unit) {
        ctx.titanStore.edit { prefs ->
            val list = decode(prefs[key]).toMutableList()
            block(list)
            prefs[key] = TitanJson.encodeToString<List<Profile>>(list)
        }
    }

    private fun decode(raw: String?): List<Profile> =
        raw?.let { runCatching { TitanJson.decodeFromString<List<Profile>>(it) }.getOrNull() } ?: emptyList()
}
