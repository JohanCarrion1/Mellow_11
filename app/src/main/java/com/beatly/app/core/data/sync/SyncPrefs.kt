package com.beatly.app.core.data.sync

import android.content.Context
import com.beatly.app.core.data.auth.TokenStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Lo sincronizado la última vez, para saber qué se borró en cada lado. */
@Serializable
data class SyncBase(
    val userId: String? = null,
    val likes: Map<String, String> = emptyMap(),
    val playlists: Map<String, String> = emptyMap(),
)

interface SyncBaseStore {
    fun load(userId: String): SyncBase
    fun save(base: SyncBase)
}

class PrefsTokenStore(context: Context) : TokenStore {
    private val prefs = context.getSharedPreferences("beatly_session", Context.MODE_PRIVATE)
    override fun load(): String? = prefs.getString("tokens", null)
    override fun loadOwner(): String? = prefs.getString("library_owner", null)
    override fun save(value: String?, ownerId: String?) {
        prefs.edit().putString("tokens", value).putString("library_owner", ownerId).apply()
    }
}

class PrefsSyncBaseStore(context: Context) : SyncBaseStore {
    private val prefs = context.getSharedPreferences("beatly_sync", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun legacyOwner(): String? = read("base")?.userId

    override fun load(userId: String): SyncBase = read("base:$userId") ?: SyncBase(userId)

    override fun save(base: SyncBase) {
        val userId = requireNotNull(base.userId)
        prefs.edit().putString("base:$userId", json.encodeToString(base)).apply()
    }

    private fun read(key: String): SyncBase? =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString<SyncBase>(it) }.getOrNull() }
}
