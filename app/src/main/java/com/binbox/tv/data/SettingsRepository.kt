package com.binbox.tv.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class SourceType { M3U, XTREAM }
enum class ClockCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }
enum class ClockSize { SMALL, MEDIUM, LARGE }

/** Auto-refresh intervals offered in settings, in hours; 0 switches the refresh off. */
val RefreshIntervals = listOf(0, 2, 6, 24)

data class Settings(
    val sourceType: SourceType = SourceType.M3U,
    val playlistUrl: String = "",
    val xtreamServer: String = "",
    val xtreamUser: String = "",
    val xtreamPassword: String = "",
    val epgUrl: String = "",
    val lastChannelId: String = "",
    val previewEnabled: Boolean = true,
    val clockEnabled: Boolean = true,
    val clockCorner: ClockCorner = ClockCorner.TOP_RIGHT,
    val clockSize: ClockSize = ClockSize.MEDIUM,
    val autostartOnBoot: Boolean = false,
    val startOnLastChannel: Boolean = true,
    val playlistRefreshHours: Int = 24,
    val epgRefreshHours: Int = 6,
    val playlistUpdatedAt: Long = 0,
    val epgUpdatedAt: Long = 0,
) {
    val configured: Boolean
        get() = when (sourceType) {
            SourceType.M3U -> playlistUrl.isNotBlank()
            SourceType.XTREAM -> xtreamServer.isNotBlank() && xtreamUser.isNotBlank() && xtreamPassword.isNotBlank()
        }

    /** Everything that defines where channels and guide come from; a change here means "reload". */
    val sourceKey: String
        get() = "$sourceType|$playlistUrl|$xtreamServer|$xtreamUser|$xtreamPassword|$epgUrl"
}

class SettingsRepository(private val context: Context) {

    private object K {
        val type = stringPreferencesKey("source_type")
        val url = stringPreferencesKey("playlist_url")
        val server = stringPreferencesKey("xtream_server")
        val user = stringPreferencesKey("xtream_user")
        val password = stringPreferencesKey("xtream_password")
        val epg = stringPreferencesKey("epg_url")
        val lastChannel = stringPreferencesKey("last_channel_id")
        val preview = booleanPreferencesKey("preview_enabled")
        val clock = booleanPreferencesKey("clock_enabled")
        val clockCorner = stringPreferencesKey("clock_corner")
        val clockSize = stringPreferencesKey("clock_size")
        val autostartBoot = booleanPreferencesKey("autostart_on_boot")
        val startLast = booleanPreferencesKey("start_on_last_channel")
        val playlistHours = intPreferencesKey("playlist_refresh_hours")
        val epgHours = intPreferencesKey("epg_refresh_hours")
        val playlistUpdated = longPreferencesKey("playlist_updated_at")
        val epgUpdated = longPreferencesKey("epg_updated_at")
    }

    private val flow: Flow<Settings> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            Settings(
                sourceType = parse(p[K.type], SourceType.M3U),
                playlistUrl = p[K.url].orEmpty(),
                xtreamServer = p[K.server].orEmpty(),
                xtreamUser = p[K.user].orEmpty(),
                xtreamPassword = p[K.password].orEmpty(),
                epgUrl = p[K.epg].orEmpty(),
                lastChannelId = p[K.lastChannel].orEmpty(),
                previewEnabled = p[K.preview] ?: true,
                clockEnabled = p[K.clock] ?: true,
                clockCorner = parse(p[K.clockCorner], ClockCorner.TOP_RIGHT),
                clockSize = parse(p[K.clockSize], ClockSize.MEDIUM),
                autostartOnBoot = p[K.autostartBoot] ?: false,
                startOnLastChannel = p[K.startLast] ?: true,
                playlistRefreshHours = p[K.playlistHours] ?: 24,
                epgRefreshHours = p[K.epgHours] ?: 6,
                playlistUpdatedAt = p[K.playlistUpdated] ?: 0L,
                epgUpdatedAt = p[K.epgUpdated] ?: 0L,
            )
        }

    val settings: Flow<Settings> get() = flow

    suspend fun current(): Settings = flow.first()

    suspend fun save(s: Settings) {
        context.dataStore.edit { p ->
            p[K.type] = s.sourceType.name
            p[K.url] = s.playlistUrl.trim()
            p[K.server] = s.xtreamServer.trim()
            p[K.user] = s.xtreamUser.trim()
            p[K.password] = s.xtreamPassword
            p[K.epg] = s.epgUrl.trim()
            p[K.preview] = s.previewEnabled
            p[K.clock] = s.clockEnabled
            p[K.clockCorner] = s.clockCorner.name
            p[K.clockSize] = s.clockSize.name
            p[K.autostartBoot] = s.autostartOnBoot
            p[K.startLast] = s.startOnLastChannel
            p[K.playlistHours] = s.playlistRefreshHours
            p[K.epgHours] = s.epgRefreshHours
        }
    }

    suspend fun setLastChannel(id: String) {
        context.dataStore.edit { it[K.lastChannel] = id }
    }

    suspend fun markUpdated(playlist: Boolean = false, epg: Boolean = false) {
        context.dataStore.edit { p ->
            val now = System.currentTimeMillis()
            if (playlist) p[K.playlistUpdated] = now
            if (epg) p[K.epgUpdated] = now
        }
    }

    private inline fun <reified E : Enum<E>> parse(raw: String?, default: E): E =
        raw?.let { r -> enumValues<E>().firstOrNull { it.name == r } } ?: default
}
