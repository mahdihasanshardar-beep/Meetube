package com.example.model

import androidx.annotation.DrawableRes

enum class MediaType {
    VIDEO,
    MUSIC,
    FOCUS
}

enum class DownloadStatus {
    NONE,
    DOWNLOADING,
    COMPLETED,
    FAILED
}

data class MediaEntry(
    val id: String,
    val title: String,
    val channelName: String,
    val channelHandle: String,
    val category: String,
    val mediaType: MediaType,
    val streamUrl: String,
    val youtubeVideoId: String? = null,
    val thumbnailUrl: String? = null,
    val channelAvatarUrl: String? = null,
    @DrawableRes val localDrawableRes: Int? = null,
    val durationLabel: String,
    val durationSeconds: Long,
    val viewsLabel: String,
    val publishedLabel: String,
    val description: String,
    val isHls: Boolean = false,
    val isCustom: Boolean = false
)

data class DownloadProgress(
    val mediaId: String,
    val status: DownloadStatus = DownloadStatus.NONE,
    val progress: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val errorMessage: String? = null
)

enum class MainTab {
    HOME,
    SHORTS,
    SEARCH,
    DOWNLOADS,
    YOU
}
