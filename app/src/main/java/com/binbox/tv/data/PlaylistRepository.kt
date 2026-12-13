package com.binbox.tv.data

import com.binbox.tv.db.AppDatabase
import com.binbox.tv.db.toEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

class PlaylistRepository(private val http: OkHttpClient, private val db: AppDatabase, private val xtream: XtreamClient) {

    class Outcome(val count: Int, val epgUrl: String?)

    suspend fun refresh(settings: Settings): Outcome {
        val favorites = db.channelDao().favoriteOrders().associate { it.id to it.favOrder }
        val result = when (settings.sourceType) {
            SourceType.M3U -> parseM3U(settings.playlistUrl).let { it.channels to it.epgUrl }
            SourceType.XTREAM -> xtream.load(settings.xtreamServer, settings.xtreamUser, settings.xtreamPassword).let { it.channels to it.epgUrl }
        }
        val entities = result.first.map { it.copy(favorite = it.id in favorites, favOrder = favorites[it.id] ?: 0).toEntity() }
        db.channelDao().replaceAll(entities)
        return Outcome(entities.size, result.second)
    }

    private suspend fun parseM3U(url: String): M3uParser.Result = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", UA).build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            resp.body.charStream().use { M3uParser.parse(it) }
        }
    }

    companion object {
        const val UA = "Mozilla/5.0 (Linux; Android 9; AndroidTV) Binbox/0.1"
    }
}
