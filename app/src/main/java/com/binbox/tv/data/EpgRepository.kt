package com.binbox.tv.data

import android.util.Xml
import com.binbox.tv.db.AppDatabase
import com.binbox.tv.db.ProgrammeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream

/** XMLTV downloader: stream-parsed into Room in batches, so a week-long guide for 20k channels never sits in memory. */
class EpgRepository(private val http: OkHttpClient, private val db: AppDatabase) {

    class Outcome(val inserted: Int, val skipped: Int)

    suspend fun refresh(url: String): Outcome = withContext(Dispatchers.IO) {
        val channels = db.channelDao().getAll()
        val byTvgId = HashMap<String, String>()
        val byName = HashMap<String, String>()
        for (c in channels) {
            c.tvgId?.takeIf { it.isNotBlank() }?.let { byTvgId.putIfAbsent(it, c.id) }
            byName.putIfAbsent(M3uParser.norm(c.name), c.id)
            c.tvgName?.takeIf { it.isNotBlank() }?.let { byName.putIfAbsent(M3uParser.norm(it), c.id) }
        }
        val namesById = HashMap<String, MutableList<String>>()
        val resolved = HashMap<String, String>()
        var inserted = 0
        var skipped = 0
        val batch = ArrayList<ProgrammeEntity>(2000)
        val dao = db.epgDao()
        // Only a rolling window is stored: half a day back, three days ahead. The full week of a 650 MB guide
        // would take minutes to insert and hundreds of MB on a box with 1.6 GB free.
        val windowStart = System.currentTimeMillis() - 12L * 3600_000L
        val windowEnd = System.currentTimeMillis() + 72L * 3600_000L

        val request = Request.Builder().url(url).header("User-Agent", PlaylistRepository.UA).build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val parser = Xml.newPullParser()
            gunzipIfNeeded(resp.body.byteStream()).use { input ->
                parser.setInput(input, null)
                var inChannel = false
                var inProgramme = false
                var channelId = ""
                var start = 0L
                var stop = 0L
                var title = ""
                var description: String? = null
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "channel" -> {
                                inChannel = true
                                channelId = parser.getAttributeValue(null, "id").orEmpty()
                            }
                            "display-name" -> if (inChannel) {
                                val n = safeText(parser)
                                if (channelId.isNotBlank() && n.isNotBlank()) {
                                    namesById.getOrPut(channelId) { ArrayList() }.add(n)
                                }
                            }
                            "programme" -> {
                                inProgramme = true
                                channelId = parser.getAttributeValue(null, "channel").orEmpty()
                                start = parseDate(parser.getAttributeValue(null, "start"))
                                stop = parseDate(parser.getAttributeValue(null, "stop"))
                                title = ""
                                description = null
                            }
                            "title" -> if (inProgramme) title = safeText(parser)
                            "desc" -> if (inProgramme) description = safeText(parser)
                        }
                        XmlPullParser.END_TAG -> when (parser.name) {
                            "channel" -> inChannel = false
                            "programme" -> {
                                inProgramme = false
                                val target = resolve(channelId, byTvgId, byName, namesById, resolved)
                                if (target != null && start > 0 && stop > start && stop > windowStart && start < windowEnd) {
                                    batch += ProgrammeEntity(target, start, stop, title.ifBlank { "—" }, description?.takeIf { it.isNotBlank() })
                                    inserted++
                                } else {
                                    skipped++
                                }
                                if (batch.size >= 2000) {
                                    dao.insertAll(batch)
                                    batch.clear()
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
        if (batch.isNotEmpty()) dao.insertAll(batch)
        dao.deleteOlderThan(System.currentTimeMillis() - 36L * 3600_000L)
        Outcome(inserted, skipped)
    }

    private fun resolve(
        xmlId: String,
        byTvgId: Map<String, String>,
        byName: Map<String, String>,
        namesById: Map<String, List<String>>,
        cache: MutableMap<String, String>,
    ): String? {
        if (xmlId.isBlank()) return null
        cache[xmlId]?.let { return it }
        val found = byTvgId[xmlId]
            ?: namesById[xmlId]?.firstNotNullOfOrNull { byName[M3uParser.norm(it)] }
            ?: byName[M3uParser.norm(xmlId)]
        if (found != null) cache[xmlId] = found
        return found
    }

    /** .xml.gz guides come as plain gzip files (no Content-Encoding), which OkHttp does not unzip on its own. */
    private fun gunzipIfNeeded(input: InputStream): InputStream {
        val pb = PushbackInputStream(input, 2)
        val head = ByteArray(2)
        var n = 0
        while (n < 2) {
            val read = pb.read()
            if (read < 0) break
            head[n++] = read.toByte()
        }
        pb.unread(head, 0, n)
        return if (n == 2 && head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte()) GZIPInputStream(pb, 256 * 1024) else pb
    }

    private fun safeText(parser: XmlPullParser): String = try {
        parser.nextText().trim()
    } catch (e: Exception) {
        ""
    }

    private val dateFmt = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

    private fun parseDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val parts = raw.trim().split(Regex("\\s+"), limit = 2)
        var d = parts[0]
        if (d.length == 12) d += "00"
        val ldt = try {
            LocalDateTime.parse(d.take(14), dateFmt)
        } catch (e: Exception) {
            return 0L
        }
        val offset = parts.getOrNull(1)?.let { o ->
            try {
                ZoneOffset.of(o)
            } catch (e: Exception) {
                null
            }
        }
        val instant = offset?.let { ldt.toInstant(it) } ?: ldt.atZone(ZoneId.systemDefault()).toInstant()
        return instant.toEpochMilli()
    }
}
