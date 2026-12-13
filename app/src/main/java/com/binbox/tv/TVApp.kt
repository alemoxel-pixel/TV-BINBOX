package com.binbox.tv

import android.app.Application
import com.binbox.tv.data.AppContainer
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Builds the process-wide singletons. Coil's default image loader picks up OkHttp via coil-network-okhttp. */
class TVApp : Application() {

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this, http)
    }
}
