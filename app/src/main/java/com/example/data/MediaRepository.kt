package com.example.data

import com.example.data.local.ChannelSubscriptionEntity
import com.example.data.local.CustomMediaEntity
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.MediaDao
import com.example.data.local.SearchHistoryEntity
import com.example.data.local.WatchHistoryEntity
import com.example.model.DownloadProgress
import com.example.model.MediaEntry
import com.example.model.MediaType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import java.io.File

class MediaRepository(
    private val mediaDao: MediaDao,
    private val downloadManager: MediaDownloadManager,
    private val searchService: YouTubeSearchService = YouTubeSearchService()
) {
    val downloads: Flow<List<DownloadedMediaEntity>> = mediaDao.observeDownloads()
    val history: Flow<List<WatchHistoryEntity>> = mediaDao.observeHistory()
    val subscriptions: Flow<List<ChannelSubscriptionEntity>> = mediaDao.observeSubscriptions()
    val searchHistory: Flow<List<SearchHistoryEntity>> = mediaDao.observeSearchHistory()
    val downloadProgress: StateFlow<Map<String, DownloadProgress>> = downloadManager.progressMap

    val customEntries: Flow<List<MediaEntry>> = mediaDao.observeCustomMedia().map { list ->
        list.map { custom ->
            MediaEntry(
                id = custom.id,
                title = custom.title,
                channelName = custom.channelName,
                channelHandle = "@LocalStream",
                category = "Custom",
                mediaType = runCatching { MediaType.valueOf(custom.mediaType) }
                    .getOrDefault(MediaType.VIDEO),
                streamUrl = custom.streamUrl,
                durationLabel = "Stream",
                durationSeconds = 0L,
                viewsLabel = "Added by you",
                publishedLabel = "Custom",
                description = "Custom stream or local media added to your MeeTube library.",
                isHls = custom.streamUrl.contains(".m3u8", ignoreCase = true),
                isCustom = true
            )
        }
    }

    suspend fun fetchSuggestions(query: String): List<String> =
        searchService.fetchSuggestions(query)

    suspend fun searchVideosPaged(query: String): PagedFeedResult =
        searchService.searchVideosPaged(query)

    suspend fun fetchCategoryFeed(category: String, pageOffset: Int = 0): PagedFeedResult =
        searchService.fetchCategoryFeed(category, pageOffset)

    suspend fun fetchContinuationPage(continuationToken: String, categoryHint: String = "All"): PagedFeedResult =
        searchService.fetchContinuationPage(continuationToken, categoryHint)

    suspend fun resolveYouTubeStreamUrl(videoId: String): String? =
        searchService.resolvePlayableStreamUrl(videoId)

    suspend fun saveSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isNotEmpty()) {
            mediaDao.upsertSearchHistory(SearchHistoryEntity(query = clean))
        }
    }

    suspend fun deleteSearchQuery(query: String) {
        mediaDao.deleteSearchHistory(query)
    }

    suspend fun recordWatch(entry: MediaEntry, positionMs: Long = 0L) {
        val existing = mediaDao.getHistoryItem(entry.id)
        mediaDao.upsertHistory(
            WatchHistoryEntity(
                mediaId = entry.id,
                title = entry.title,
                channelName = entry.channelName,
                thumbnailUrl = entry.thumbnailUrl,
                durationLabel = entry.durationLabel,
                lastPositionMs = if (positionMs > 0L) positionMs else (existing?.lastPositionMs ?: 0L),
                isLiked = existing?.isLiked ?: false,
                isSaved = existing?.isSaved ?: false,
                watchedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleLike(entry: MediaEntry) {
        val existing = mediaDao.getHistoryItem(entry.id)
        mediaDao.upsertHistory(
            WatchHistoryEntity(
                mediaId = entry.id,
                title = entry.title,
                channelName = entry.channelName,
                thumbnailUrl = entry.thumbnailUrl,
                durationLabel = entry.durationLabel,
                lastPositionMs = existing?.lastPositionMs ?: 0L,
                isLiked = !(existing?.isLiked ?: false),
                isSaved = existing?.isSaved ?: false,
                watchedAt = existing?.watchedAt ?: System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleSave(entry: MediaEntry) {
        val existing = mediaDao.getHistoryItem(entry.id)
        mediaDao.upsertHistory(
            WatchHistoryEntity(
                mediaId = entry.id,
                title = entry.title,
                channelName = entry.channelName,
                thumbnailUrl = entry.thumbnailUrl,
                durationLabel = entry.durationLabel,
                lastPositionMs = existing?.lastPositionMs ?: 0L,
                isLiked = existing?.isLiked ?: false,
                isSaved = !(existing?.isSaved ?: false),
                watchedAt = existing?.watchedAt ?: System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleSubscription(channelName: String, channelHandle: String, currentlySubscribed: Boolean) {
        if (currentlySubscribed) {
            mediaDao.unsubscribe(channelName)
        } else {
            mediaDao.subscribe(
                ChannelSubscriptionEntity(
                    channelName = channelName,
                    channelHandle = channelHandle
                )
            )
        }
    }

    suspend fun addCustomStream(title: String, url: String, mediaType: MediaType): MediaEntry {
        val id = "custom_${System.currentTimeMillis()}"
        val cleanTitle = title.ifBlank {
            url.substringAfterLast('/').substringBefore('?').ifBlank { "Custom Stream" }
        }
        val entity = CustomMediaEntity(
            id = id,
            title = cleanTitle,
            channelName = if (url.startsWith("content://")) "Device Media" else "Direct Stream",
            streamUrl = url.trim(),
            mediaType = mediaType.name
        )
        mediaDao.upsertCustomMedia(entity)
        return MediaEntry(
            id = entity.id,
            title = entity.title,
            channelName = entity.channelName,
            channelHandle = "@LocalStream",
            category = "Custom",
            mediaType = mediaType,
            streamUrl = entity.streamUrl,
            durationLabel = "Stream",
            durationSeconds = 0L,
            viewsLabel = "Added by you",
            publishedLabel = "Just now",
            description = "Added via URL or Device Media Picker.",
            isHls = entity.streamUrl.contains(".m3u8", ignoreCase = true),
            isCustom = true
        )
    }

    fun startDownload(entry: MediaEntry) = downloadManager.startDownload(entry)

    fun cancelDownload(mediaId: String) = downloadManager.cancelDownload(mediaId)

    suspend fun deleteDownload(entity: DownloadedMediaEntity) =
        downloadManager.removeDownloadedMedia(entity)

    suspend fun resolvePlayableUri(entry: MediaEntry): String {
        val downloaded = mediaDao.getDownloadById(entry.id)
        if (downloaded != null) {
            val file = File(downloaded.localFilePath)
            if (file.exists() && file.length() > 0L) {
                return file.toURI().toString()
            }
        }
        return entry.streamUrl
    }
}
