package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM downloaded_media ORDER BY downloadedAt DESC")
    fun observeDownloads(): Flow<List<DownloadedMediaEntity>>

    @Query("SELECT * FROM downloaded_media WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getDownloadById(mediaId: String): DownloadedMediaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(entity: DownloadedMediaEntity)

    @Query("DELETE FROM downloaded_media WHERE mediaId = :mediaId")
    suspend fun deleteDownload(mediaId: String)

    @Query("SELECT * FROM custom_media ORDER BY createdAt DESC")
    fun observeCustomMedia(): Flow<List<CustomMediaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomMedia(entity: CustomMediaEntity)

    @Query("DELETE FROM custom_media WHERE id = :id")
    suspend fun deleteCustomMedia(id: String)

    @Query("SELECT * FROM watch_history ORDER BY watchedAt DESC")
    fun observeHistory(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getHistoryItem(mediaId: String): WatchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entity: WatchHistoryEntity)

    @Query("SELECT * FROM channel_subscriptions ORDER BY subscribedAt DESC")
    fun observeSubscriptions(): Flow<List<ChannelSubscriptionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun subscribe(entity: ChannelSubscriptionEntity)

    @Query("DELETE FROM channel_subscriptions WHERE channelName = :channelName")
    suspend fun unsubscribe(channelName: String)

    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 12")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun deleteSearchHistory(query: String)
}
