package com.binbox.tv.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.binbox.tv.BuildConfig
import com.binbox.tv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Updates from GitHub Releases of the project repo: latest release → its APK asset → system installer.
 * The repo is public, so a plain unauthenticated API call is enough.
 */
class AppUpdater(private val context: Context, private val http: OkHttpClient) {

    data class Release(val version: String, val title: String, val notes: String, val apkUrl: String)

    sealed class State {
        data object Idle : State()
        data object Checking : State()
        data object UpToDate : State()
        data class Available(val release: Release) : State()
        data class Downloading(val percent: Int) : State()
        data class Ready(val file: File) : State()
        data class Error(val message: String) : State()
    }

    val state = MutableStateFlow<State>(State.Idle)

    suspend fun check() = withContext(Dispatchers.IO) {
        state.value = State.Checking
        try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .build()
            val body = http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                resp.body.string()
            }
            val root = JSONObject(body)
            val assets = root.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0))
                .mapNotNull { assets?.optJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") }
                ?: throw IOException(context.getString(R.string.update_no_asset))
            val release = Release(
                version = root.optString("tag_name").removePrefix("v"),
                title = root.optString("name"),
                notes = root.optString("body"),
                apkUrl = apk.optString("browser_download_url"),
            )
            state.value = if (isNewer(release.version, BuildConfig.VERSION_NAME)) State.Available(release) else State.UpToDate
        } catch (e: Exception) {
            state.value = State.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    suspend fun download(release: Release) = withContext(Dispatchers.IO) {
        state.value = State.Downloading(0)
        try {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "binbox-${release.version}.apk")
            http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val length = resp.body.contentLength()
                var read = 0L
                resp.body.byteStream().use { input ->
                    file.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            read += n
                            if (length > 0) state.value = State.Downloading((read * 100 / length).toInt())
                        }
                    }
                }
            }
            state.value = State.Ready(file)
        } catch (e: Exception) {
            state.value = State.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Hands the APK to the system installer; on first use Android sends the user to allow "unknown sources". */
    fun install(file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun isNewer(candidate: String, current: String): Boolean {
        val c = candidate.split('.').map { it.toIntOrNull() ?: 0 }
        val cur = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(c.size, cur.size)) {
            val a = c.getOrElse(i) { 0 }
            val b = cur.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}
