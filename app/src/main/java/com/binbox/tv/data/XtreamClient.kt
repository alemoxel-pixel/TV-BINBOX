package com.binbox.tv.data

import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStreamReader

/** Xtream Codes portal: live categories + live streams, parsed as a stream so 20k entries stay cheap. */
class XtreamClient(private val http: OkHttpClient) {

    class Result(val channels: List<Channel>, val epgUrl: String)

    suspend fun load(serverRaw: String, user: String, password: String): Result = withContext(Dispatchers.IO) {
        val server = normalize(serverRaw)
        checkAccount(apiUrl(server, user, password, null))

        val categories = HashMap<String, String>()
        call(apiUrl(server, user, password, "get_live_categories")).use { resp ->
            JsonReader(InputStreamReader(resp.body.byteStream(), Charsets.UTF_8)).use { r ->
                parseCategories(r, categories)
            }
        }

        val channels = ArrayList<Channel>()
        call(apiUrl(server, user, password, "get_live_streams")).use { resp ->
            JsonReader(InputStreamReader(resp.body.byteStream(), Charsets.UTF_8)).use { r ->
                parseStreams(r, categories, server, user, password, channels)
            }
        }
        Result(channels, "$server/xmltv.php?username=$user&password=$password")
    }

    private fun normalize(raw: String): String {
        val s = raw.trim().trimEnd('/')
        return if (s.startsWith("http://") || s.startsWith("https://")) s else "http://$s"
    }

    private fun apiUrl(server: String, user: String, password: String, action: String?): HttpUrl {
        val b = "$server/player_api.php".toHttpUrl().newBuilder()
            .addQueryParameter("username", user)
            .addQueryParameter("password", password)
        if (action != null) b.addQueryParameter("action", action)
        return b.build()
    }

    private fun call(url: HttpUrl) = http.newCall(Request.Builder().url(url).build()).execute()

    private fun requireOk(resp: okhttp3.Response) {
        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
    }

    private fun checkAccount(url: HttpUrl) {
        call(url).use { resp ->
            requireOk(resp)
            JsonReader(InputStreamReader(resp.body.byteStream(), Charsets.UTF_8)).use { r ->
                var status = ""
                var auth = ""
                var message = ""
                r.beginObject()
                while (r.hasNext()) {
                    if (r.nextName() == "user_info") {
                        r.beginObject()
                        while (r.hasNext()) {
                            when (r.nextName()) {
                                "status" -> status = str(r)
                                "auth" -> auth = str(r)
                                "message" -> message = str(r)
                                else -> r.skipValue()
                            }
                        }
                        r.endObject()
                    } else {
                        r.skipValue()
                    }
                }
                r.endObject()
                val blocked = auth == "0" || status.equals("Disabled", true) || status.equals("Banned", true)
                if (blocked) throw IOException(message.ifBlank { "Учётная запись не активна ($status)" })
            }
        }
    }

    private fun parseCategories(r: JsonReader, out: MutableMap<String, String>) {
        r.beginArray()
        while (r.hasNext()) {
            var id = ""
            var name = ""
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "category_id" -> id = str(r)
                    "category_name" -> name = str(r)
                    else -> r.skipValue()
                }
            }
            r.endObject()
            if (id.isNotBlank()) out[id] = name
        }
        r.endArray()
    }

    private fun parseStreams(
        r: JsonReader,
        categories: Map<String, String>,
        server: String,
        user: String,
        password: String,
        out: MutableList<Channel>,
    ) {
        r.beginArray()
        while (r.hasNext()) {
            var name = ""
            var streamId = ""
            var icon = ""
            var category = ""
            var epgId = ""
            var num = ""
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "name" -> name = str(r)
                    "stream_id" -> streamId = str(r)
                    "stream_icon" -> icon = str(r)
                    "category_id" -> category = str(r)
                    "epg_channel_id" -> epgId = str(r)
                    "num" -> num = str(r)
                    else -> r.skipValue()
                }
            }
            r.endObject()
            if (streamId.isBlank() || name.isBlank()) continue
            val channelName = name.trim()
            out += Channel(
                id = M3uParser.channelId(epgId, channelName, channelName),
                name = channelName,
                group = categories[category] ?: category,
                url = "$server/$user/$password/$streamId.$LIVE_EXT",
                logo = icon.ifBlank { null },
                tvgId = epgId.ifBlank { null },
                tvgName = channelName,
                favorite = false,
                number = num.toIntOrNull() ?: (out.size + 1),
            )
        }
        r.endArray()
    }

    /** Works for strings and numbers alike; nulls become "". */
    private fun str(r: JsonReader): String = if (r.peek() == JsonToken.NULL) {
        r.skipValue()
        ""
    } else {
        r.nextString()
    }

    companion object {
        const val LIVE_EXT = "m3u8"
    }
}
