package com.binbox.tv.data

data class Channel(
    val id: String,
    val name: String,
    val group: String,
    val url: String,
    val logo: String?,
    val tvgId: String?,
    val tvgName: String?,
    val favorite: Boolean,
    val number: Int,
    val favOrder: Int = 0,
)

data class Programme(val channelId: String, val start: Long, val stop: Long, val title: String, val description: String?)

data class NowNext(val now: Programme?, val next: List<Programme>)

sealed class LoadStatus {
    data object Idle : LoadStatus()
    data object Loading : LoadStatus()
    data class Loaded(val count: Int) : LoadStatus()
    data class Error(val message: String) : LoadStatus()
}
