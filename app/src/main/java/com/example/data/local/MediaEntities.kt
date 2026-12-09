package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloaded_media")
data class DownloadedMediaEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val channelName: String,
    val category: String,
    val mediaType: String,
    val streamUrl: String,
    val thumbnailUrl: String?,
    val localFilePath: String,
    val durationLabel: String,
    val durationSeconds: Long,
    val fileSizeBytes: Long,
    val downloadedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_media")
data class CustomMediaEntity(
    @PrimaryKey val id: String,
    val title: String,
    val channelName: String,
    val streamUrl: String,
    val mediaType: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String?,
    val durationLabel: String,
    val lastPositionMs: Long = 0L,
    val isLiked: Boolean = false,
    val isSaved: Boolean = false,
    val watchedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "channel_subscriptions")
data class ChannelSubscriptionEntity(
    @PrimaryKey val channelName: String,
    val channelHandle: String,
    val subscribedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long = System.currentTimeMillis()
)
