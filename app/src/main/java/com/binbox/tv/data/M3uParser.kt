package com.binbox.tv.data

import java.io.BufferedReader
import java.io.Reader

/** Line-streaming M3U parser: a playlist of 20k channels never sits in memory as one string. */
object M3uParser {

    class Result(val channels: List<Channel>, val epgUrl: String?)

    private val attrRegex = Regex("([A-Za-z0-9_-]+)=\"([^\"]*)\"")
    private val epgRegex = Regex("url-tvg=\"?([^\"\\s]+)")

    fun parse(reader: Reader): Result {
        val out = ArrayList<Channel>()
        var epgUrl: String? = null
        var pendingName: String? = null
        var pendingGroup: String? = null
        var attrs: Map<String, String> = emptyMap()
        var counter = 0
        val br = BufferedReader(reader, 256 * 1024)
        while (true) {
            val raw = br.readLine() ?: break
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF:") -> {
                    val parsed = parseExtInf(line.substring(8))
                    pendingName = parsed.first
                    attrs = parsed.second
                }
                line.startsWith("#EXTM3U") -> epgUrl = epgRegex.find(line)?.groupValues?.get(1)
                line.startsWith("#EXTGRP:") -> pendingGroup = line.substring(8).trim()
                line.startsWith("#") -> Unit
                else -> {
                    counter++
                    val name = pendingName?.takeIf { it.isNotBlank() } ?: line.substringAfterLast('/')
                    out += Channel(
                        id = channelId(attrs["tvg-id"], attrs["tvg-name"], name),
                        name = name,
                        group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: pendingGroup ?: "",
                        url = line,
                        logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                        tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() },
                        tvgName = attrs["tvg-name"]?.takeIf { it.isNotBlank() },
                        favorite = false,
                        number = attrs["tvg-no"]?.toIntOrNull() ?: counter,
                    )
                    pendingName = null
                    pendingGroup = null
                    attrs = emptyMap()
                }
            }
        }
        return Result(out, epgUrl)
    }

    /** Stable key for a channel: tvg-id when present, else tvg-name, else the name. */
    fun channelId(tvgId: String?, tvgName: String?, name: String): String =
        (tvgId?.takeIf { it.isNotBlank() } ?: tvgName?.takeIf { it.isNotBlank() } ?: name).trim().lowercase()

    fun norm(s: String): String = s.trim().lowercase()

    private fun parseExtInf(s: String): Pair<String, Map<String, String>> {
        var quoted = false
        var comma = -1
        for (i in s.indices) {
            val c = s[i]
            if (c == '"') quoted = !quoted
            else if (c == ',' && !quoted) {
                comma = i
                break
            }
        }
        val head = if (comma >= 0) s.substring(0, comma) else s
        val title = if (comma >= 0) s.substring(comma + 1).trim() else ""
        val attrs = LinkedHashMap<String, String>()
        for (m in attrRegex.findAll(head)) attrs[m.groupValues[1].lowercase()] = m.groupValues[2]
        return title to attrs
    }
}
