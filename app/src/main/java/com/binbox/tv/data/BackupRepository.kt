package com.binbox.tv.data

import android.content.Context
import android.os.Environment
import com.binbox.tv.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Export / import of everything the user set up by hand: settings, the playlist source and the
 * favourites with their manual order. The guide and the channel list are re-downloaded on import.
 * File: Download/TV-BINBOX/backup.json (needs storage permission on Android 9).
 */
class BackupRepository(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val db: AppDatabase,
    private val playlist: PlaylistRepository,
) {
    class MissingFile(path: String) : IOException(path)
    data class Imported(val favorites: Int, val channels: Int)

    val file: File
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "TV-BINBOX/backup.json")

    /** Needs no permission; used when Download is not writable (e.g. the permission was granted after the app started). */
    private val fallback: File?
        get() = context.getExternalFilesDir(null)?.let { File(it, "backup.json") }

    suspend fun export(): File = withContext(Dispatchers.IO) {
        val s = settingsRepo.current()
        val favorites = db.channelDao().favoriteOrders().sortedBy { it.favOrder }
        val root = JSONObject()
            .put("app", "tvbinbox")
            .put("format", 1)
            .put("exported_at", System.currentTimeMillis())
            .put(
                "settings", JSONObject()
                    .put("source_type", s.sourceType.name)
                    .put("playlist_url", s.playlistUrl)
                    .put("xtream_server", s.xtreamServer)
                    .put("xtream_user", s.xtreamUser)
                    .put("xtream_password", s.xtreamPassword)
                    .put("epg_url", s.epgUrl)
                    .put("preview", s.previewEnabled)
                    .put("clock", s.clockEnabled)
                    .put("clock_corner", s.clockCorner.name)
                    .put("clock_size", s.clockSize.name)
                    .put("autostart_boot", s.autostartOnBoot)
                    .put("start_last", s.startOnLastChannel)
                    .put("playlist_hours", s.playlistRefreshHours)
                    .put("epg_hours", s.epgRefreshHours)
                    .put("last_channel_id", s.lastChannelId),
            )
            .put(
                "favorites", JSONArray().apply {
                    favorites.forEach { put(JSONObject().put("id", it.id).put("order", it.favOrder)) }
                },
            )
        val json = root.toString(2)
        try {
            file.parentFile?.mkdirs()
            file.writeText(json)
            file
        } catch (e: IOException) {
            val target = fallback ?: throw e
            target.parentFile?.mkdirs()
            target.writeText(json)
            target
        }
    }

    suspend fun import(): Imported = withContext(Dispatchers.IO) {
        val source = when {
            file.exists() -> file
            fallback?.exists() == true -> fallback
            else -> throw MissingFile(file.absolutePath)
        }
        val root = JSONObject(source.readText())
        val j = root.optJSONObject("settings") ?: throw IOException("settings missing")
        val s = Settings(
            sourceType = parse(j.optString("source_type"), SourceType.M3U),
            playlistUrl = j.optString("playlist_url"),
            xtreamServer = j.optString("xtream_server"),
            xtreamUser = j.optString("xtream_user"),
            xtreamPassword = j.optString("xtream_password"),
            epgUrl = j.optString("epg_url"),
            lastChannelId = j.optString("last_channel_id"),
            previewEnabled = j.optBoolean("preview", true),
            clockEnabled = j.optBoolean("clock", true),
            clockCorner = parse(j.optString("clock_corner"), ClockCorner.TOP_RIGHT),
            clockSize = parse(j.optString("clock_size"), ClockSize.MEDIUM),
            autostartOnBoot = j.optBoolean("autostart_boot", false),
            startOnLastChannel = j.optBoolean("start_last", true),
            playlistRefreshHours = j.optInt("playlist_hours", 24),
            epgRefreshHours = j.optInt("epg_hours", 6),
        )
        settingsRepo.save(s)
        // Fresh channel list for the restored source; the current favourites are replaced by the backup's.
        val outcome = playlist.refresh(s)
        db.channelDao().clearFavorites()
        val known = db.channelDao().getAll().map { it.id }.toSet()
        val favorites = root.optJSONArray("favorites") ?: JSONArray()
        var applied = 0
        for (i in 0 until favorites.length()) {
            val f = favorites.optJSONObject(i) ?: continue
            val id = f.optString("id")
            if (id.isNotBlank() && id in known) {
                db.channelDao().addFavorite(id, f.optInt("order", i))
                applied++
            }
        }
        Imported(applied, outcome.count)
    }

    private inline fun <reified E : Enum<E>> parse(raw: String, default: E): E =
        raw.takeIf { it.isNotBlank() }?.let { r -> enumValues<E>().firstOrNull { it.name == r } } ?: default
}
