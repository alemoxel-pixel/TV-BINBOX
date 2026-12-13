package com.binbox.tv.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channels ORDER BY number, name")
    fun observeAll(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels")
    suspend fun getAll(): List<ChannelEntity>

    @Query("SELECT id, fav_order FROM channels WHERE favorite = 1")
    suspend fun favoriteOrders(): List<FavoriteOrder>

    @Query("SELECT COALESCE(MAX(fav_order), 0) FROM channels WHERE favorite = 1")
    suspend fun maxFavoriteOrder(): Int

    @Query("UPDATE channels SET favorite = 1, fav_order = :order WHERE id = :id")
    suspend fun addFavorite(id: String, order: Int)

    @Query("UPDATE channels SET favorite = 0, fav_order = 0 WHERE id = :id")
    suspend fun removeFavorite(id: String)

    @Query("UPDATE channels SET fav_order = :order WHERE id = :id")
    suspend fun setFavoriteOrder(id: String, order: Int)

    @Query("UPDATE channels SET favorite = 0, fav_order = 0 WHERE favorite = 1")
    suspend fun clearFavorites()

    @Query("DELETE FROM channels")
    suspend fun deleteAll()

    @Upsert
    suspend fun upsertAll(items: List<ChannelEntity>)

    @Transaction
    suspend fun replaceAll(items: List<ChannelEntity>) {
        deleteAll()
        upsertAll(items)
    }
}

@Dao
interface EpgDao {
    /** Current programme first, then the next ones (used for the "up next" list). */
    @Query("SELECT * FROM epg WHERE channel_id = :channelId AND stop > :now ORDER BY start LIMIT 4")
    suspend fun nowNext(channelId: String, now: Long): List<ProgrammeEntity>

    @Upsert
    suspend fun insertAll(items: List<ProgrammeEntity>)

    @Query("SELECT EXISTS(SELECT 1 FROM epg WHERE stop > :now)")
    suspend fun hasUpcoming(now: Long): Boolean

    @Query("DELETE FROM epg WHERE stop < :time")
    suspend fun deleteOlderThan(time: Long)
}
