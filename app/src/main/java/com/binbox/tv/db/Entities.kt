package com.binbox.tv.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.binbox.tv.data.Channel
import com.binbox.tv.data.Programme

@Entity(tableName = "channels", indices = [Index("group_name")])
data class ChannelEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "group_name") val group: String,
    val url: String,
    val logo: String?,
    @ColumnInfo(name = "tvg_id") val tvgId: String?,
    @ColumnInfo(name = "tvg_name") val tvgName: String?,
    val favorite: Boolean,
    val number: Int,
    /** Position inside the favourites list; the user sets it by hand. */
    @ColumnInfo(name = "fav_order", defaultValue = "0") val favOrder: Int,
) {
    fun toModel() = Channel(id, name, group, url, logo, tvgId, tvgName, favorite, number, favOrder)
}

fun Channel.toEntity() = ChannelEntity(id, name, group, url, logo, tvgId, tvgName, favorite, number, favOrder)

/** Projection used to re-apply favourites (and their manual order) after a playlist refresh. */
data class FavoriteOrder(val id: String, @ColumnInfo(name = "fav_order") val favOrder: Int)

@Entity(tableName = "epg", primaryKeys = ["channel_id", "start"], indices = [Index("channel_id", "start")])
data class ProgrammeEntity(
    @ColumnInfo(name = "channel_id") val channelId: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?,
) {
    fun toModel() = Programme(channelId, start, stop, title, description)
}
