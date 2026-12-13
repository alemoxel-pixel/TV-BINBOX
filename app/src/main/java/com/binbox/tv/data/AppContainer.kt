package com.binbox.tv.data

import android.content.Context
import com.binbox.tv.db.AppDatabase
import okhttp3.OkHttpClient

/** Process-wide singletons built once in TVApp. */
class AppContainer(context: Context, val http: OkHttpClient) {
    private val appContext = context.applicationContext
    val db: AppDatabase = AppDatabase.build(appContext)
    val settings = SettingsRepository(appContext)
    val playlist = PlaylistRepository(http, db, XtreamClient(http))
    val epg = EpgRepository(http, db)
    val backup = BackupRepository(appContext, settings, db, playlist)
}
