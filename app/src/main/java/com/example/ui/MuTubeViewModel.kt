package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.example.data.MediaCatalog
import com.example.data.MediaDownloadManager
import com.example.data.MediaRepository
import com.example.data.local.ChannelSubscriptionEntity
import com.example.data.local.DownloadedMediaEntity
import com.example.data.local.MuTubeDatabase
import com.example.data.local.SearchHistoryEntity
import com.example.data.local.WatchHistoryEntity
import com.example.model.DownloadProgress
import com.example.model.MainTab
import com.example.model.MediaEntry
import com.example.model.MediaType
import com.example.playback.MuTubePlayerManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class PlaybackSnapshot(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatOne: Boolean = false,
    val errorMessage: String? = null
)

data class FocusTimerState(
    val selectedMinutes: Int = 25,
    val remainingSeconds: Int = 25 * 60,
    val isRunning: Boolean = false,
    val distractionFreePlayer: Boolean = false
)

data class CategoryFeedState(
    val items: List<MediaEntry> = emptyList(),
    val continuationToken: String? = null,
    val pageOffset: Int = 0
)

data class MuTubeUiState(
    val selectedTab: MainTab = MainTab.HOME,
    val selectedCategory: String = "All",
    val searchQuery: String = "",
    val isSuggestionsVisible: Boolean = false,
    val searchSuggestions: List<String> = emptyList(),
    val searchResults: List<MediaEntry> = emptyList(),
    val isSearching: Boolean = false,
    val isLoadingMoreSearch: Boolean = false,
    val isHomeFeedLoading: Boolean = false,
    val isHomeRefreshing: Boolean = false,
    val isHomeLoadingMore: Boolean = false,
    val currentMedia: MediaEntry? = null,
    val upNextQueue: List<MediaEntry> = emptyList(),
    val isWatchExpanded: Boolean = false,
    val isAudioOnlyMode: Boolean = false,
    val isFullscreen: Boolean = false,
    val isResolvingYoutubeStream: Boolean = false,
    val useYoutubeWebFallback: Boolean = false,
    val showAddStreamSheet: Boolean = false,
    val showNotificationsSheet: Boolean = false,
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val focusTimer: FocusTimerState = FocusTimerState()
)

class MuTubeViewModel(application: Application) : AndroidViewModel(application) {
    private val database = MuTubeDatabase.getInstance(application)
    private val downloadManager = MediaDownloadManager(application, database.mediaDao())
    private val repository = MediaRepository(database.mediaDao(), downloadManager)

    private val _uiState = MutableStateFlow(MuTubeUiState())
    val uiState: StateFlow<MuTubeUiState> = _uiState.asStateFlow()

    private val exoPlayer = MuTubePlayerManager.getOrCreatePlayer(application)
    private val _player = MutableStateFlow<Player?>(exoPlayer)
    val player: StateFlow<Player?> = _player.asStateFlow()

    val downloads: StateFlow<List<DownloadedMediaEntity>> = repository.downloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadProgress: StateFlow<Map<String, DownloadProgress>> = repository.downloadProgress

    val history: StateFlow<List<WatchHistoryEntity>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subscriptions: StateFlow<List<ChannelSubscriptionEntity>> = repository.subscriptions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchHistory: StateFlow<List<SearchHistoryEntity>> = repository.searchHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val liveCategoryFeeds = MutableStateFlow<Map<String, CategoryFeedState>>(emptyMap())
    private var searchContinuationToken: String? = null
    private var searchPageCount = 0

    val allCatalog: StateFlow<List<MediaEntry>> = combine(
        repository.customEntries,
        liveCategoryFeeds,
        _uiState
    ) { custom, feeds, state ->
        val categoryFeed = feeds[state.selectedCategory]?.items.orEmpty()
        (custom + categoryFeed + MediaCatalog.items).distinctBy { it.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MediaCatalog.items)

    private var progressPollJob: Job? = null
    private var focusTimerJob: Job? = null
    private var suggestJob: Job? = null
    private var autoSearchJob: Job? = null
    private var homeFeedJob: Job? = null
    private var loadMoreJob: Job? = null
    private var searchMoreJob: Job? = null
    private var playMediaJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncSnapshot()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncSnapshot()
            if (playbackState == Player.STATE_ENDED) {
                playNextInQueue()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val activeYoutube = _uiState.value.currentMedia?.youtubeVideoId != null
            if (activeYoutube && !_uiState.value.useYoutubeWebFallback) {
                exoPlayer.pause()
                exoPlayer.clearMediaItems()
                _uiState.update { state ->
                    state.copy(
                        isResolvingYoutubeStream = false,
                        useYoutubeWebFallback = true,
                        playback = state.playback.copy(
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = null
                        )
                    )
                }
            } else {
                _uiState.update { state ->
                    state.copy(
                        playback = state.playback.copy(
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = "Playback issue: ${error.errorCodeName}"
                        )
                    )
                }
            }
        }
    }

    init {
        exoPlayer.addListener(playerListener)
        MuTubePlayerManager.onSkipNextRequested = { playNextInQueue() }
        syncSnapshot()
        startProgressPolling()
        loadCategoryFeed("All")
    }

    private fun startProgressPolling() {
        progressPollJob?.cancel()
        progressPollJob = viewModelScope.launch {
            while (isActive) {
                syncSnapshot()
                delay(450L)
            }
        }
    }

    private fun syncSnapshot() {
        val duration = exoPlayer.duration.coerceAtLeast(0L)
        val position = exoPlayer.currentPosition.coerceAtLeast(0L)
        val buffered = exoPlayer.bufferedPosition.coerceAtLeast(0L)
        _uiState.update { state ->
            state.copy(
                playback = state.playback.copy(
                    isPlaying = exoPlayer.isPlaying,
                    isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING,
                    currentPositionMs = position,
                    durationMs = duration,
                    bufferedPositionMs = buffered,
                    playbackSpeed = exoPlayer.playbackParameters.speed,
                    repeatOne = exoPlayer.repeatMode == Player.REPEAT_MODE_ONE
                )
            )
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update {
            it.copy(
                selectedTab = tab,
                isSuggestionsVisible = if (tab == MainTab.SEARCH && it.searchResults.isEmpty()) true else it.isSuggestionsVisible
            )
        }
    }

    fun selectCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
        loadCategoryFeed(category)
    }

    private fun loadCategoryFeed(category: String) {
        if (liveCategoryFeeds.value.containsKey(category)) return
        homeFeedJob?.cancel()
        homeFeedJob = viewModelScope.launch {
            _uiState.update { it.copy(isHomeFeedLoading = true) }
            val result = repository.fetchCategoryFeed(category, pageOffset = 0)
            if (result.items.isNotEmpty()) {
                liveCategoryFeeds.update {
                    it + (category to CategoryFeedState(
                        items = result.items,
                        continuationToken = result.continuationToken,
                        pageOffset = 0
                    ))
                }
            }
            _uiState.update { it.copy(isHomeFeedLoading = false) }
        }
    }

    fun refreshHomeFeed() {
        val category = _uiState.value.selectedCategory
        if (_uiState.value.isHomeRefreshing) return
        homeFeedJob?.cancel()
        homeFeedJob = viewModelScope.launch {
            _uiState.update { it.copy(isHomeRefreshing = true) }
            val currentOffset = liveCategoryFeeds.value[category]?.pageOffset ?: 0
            val nextOffset = currentOffset + 1
            val result = repository.fetchCategoryFeed(category, pageOffset = nextOffset)
            if (result.items.isNotEmpty()) {
                liveCategoryFeeds.update { map ->
                    val existing = map[category]?.items.orEmpty()
                    val merged = (result.items + existing).distinctBy { it.id }
                    map + (category to CategoryFeedState(
                        items = merged,
                        continuationToken = result.continuationToken,
                        pageOffset = nextOffset
                    ))
                }
            }
            _uiState.update { it.copy(isHomeRefreshing = false) }
        }
    }

    fun loadMoreHomeFeed() {
        val category = _uiState.value.selectedCategory
        if (_uiState.value.isHomeLoadingMore || _uiState.value.isHomeRefreshing) return
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isHomeLoadingMore = true) }
            val currentState = liveCategoryFeeds.value[category] ?: CategoryFeedState()
            val token = currentState.continuationToken

            val pagedResult = if (token != null) {
                repository.fetchContinuationPage(token, categoryHint = category)
            } else {
                repository.fetchCategoryFeed(category, pageOffset = currentState.pageOffset + 1)
            }

            val nextOffset = if (token != null) currentState.pageOffset else currentState.pageOffset + 1
            val incoming = if (pagedResult.items.isNotEmpty()) {
                pagedResult.items
            } else {
                // Endless fallback cycle if offline or end of continuation
                val fallbackPool = (currentState.items + MediaCatalog.items).distinctBy { it.id }
                val cycle = nextOffset + 1
                fallbackPool.map { item ->
                    item.copy(id = "${item.id}_p$cycle")
                }
            }

            liveCategoryFeeds.update { map ->
                val latest = map[category]?.items ?: currentState.items
                val combined = (latest + incoming).distinctBy { it.id }
                map + (category to CategoryFeedState(
                    items = combined,
                    continuationToken = pagedResult.continuationToken,
                    pageOffset = nextOffset
                ))
            }
            _uiState.update { it.copy(isHomeLoadingMore = false) }
        }
    }

    fun onSearchInputFocusChanged(focused: Boolean) {
        if (focused) {
            _uiState.update { it.copy(isSuggestionsVisible = true) }
        }
    }

    fun updateSearchQuery(query: String, triggerAutoSearch: Boolean = true) {
        _uiState.update {
            it.copy(
                searchQuery = query,
                isSuggestionsVisible = true
            )
        }

        suggestJob?.cancel()
        autoSearchJob?.cancel()

        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchContinuationToken = null
            searchPageCount = 0
            _uiState.update {
                it.copy(
                    searchSuggestions = emptyList(),
                    searchResults = emptyList(),
                    isSearching = false
                )
            }
            return
        }

        suggestJob = viewModelScope.launch {
            delay(150L)
            val remoteSuggestions = repository.fetchSuggestions(trimmed)
            val localMatches = allCatalog.value
                .filter {
                    it.title.contains(trimmed, ignoreCase = true) ||
                        it.channelName.contains(trimmed, ignoreCase = true)
                }
                .map { it.title }
                .take(3)
            val merged = (remoteSuggestions + localMatches).distinct().take(10)
            _uiState.update { it.copy(searchSuggestions = merged) }
        }

        if (triggerAutoSearch) {
            autoSearchJob = viewModelScope.launch {
                delay(420L)
                executeLiveSearch(trimmed, saveToHistory = false, closeSuggestions = false)
            }
        }
    }

    fun submitSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        suggestJob?.cancel()
        autoSearchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = trimmed,
                isSuggestionsVisible = false
            )
        }
        viewModelScope.launch {
            executeLiveSearch(trimmed, saveToHistory = true, closeSuggestions = true)
        }
    }

    private suspend fun executeLiveSearch(
        trimmed: String,
        saveToHistory: Boolean,
        closeSuggestions: Boolean
    ) {
        _uiState.update { it.copy(isSearching = true) }
        if (saveToHistory) {
            repository.saveSearchQuery(trimmed)
        }
        val remotePaged = repository.searchVideosPaged(trimmed)
        searchContinuationToken = remotePaged.continuationToken
        searchPageCount = 0

        val local = allCatalog.value.filter {
            it.title.contains(trimmed, ignoreCase = true) ||
                it.channelName.contains(trimmed, ignoreCase = true) ||
                it.category.contains(trimmed, ignoreCase = true)
        }
        val combined = (remotePaged.items + local).distinctBy { it.id }
        _uiState.update {
            it.copy(
                searchResults = combined,
                isSearching = false,
                isSuggestionsVisible = if (closeSuggestions) false else it.isSuggestionsVisible
            )
        }
    }

    fun loadMoreSearchResults() {
        val query = _uiState.value.searchQuery.trim()
        if (query.isEmpty() || _uiState.value.isLoadingMoreSearch || _uiState.value.isSearching) return
        searchMoreJob?.cancel()
        searchMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreSearch = true) }
            val token = searchContinuationToken
            val result = if (token != null) {
                repository.fetchContinuationPage(token)
            } else {
                searchPageCount += 1
                repository.searchVideosPaged("$query part $searchPageCount")
            }
            searchContinuationToken = result.continuationToken
            if (result.items.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        searchResults = (state.searchResults + result.items).distinctBy { it.id },
                        isLoadingMoreSearch = false
                    )
                }
            } else {
                _uiState.update { it.copy(isLoadingMoreSearch = false) }
            }
        }
    }

    fun deleteSearchHistoryItem(query: String) {
        viewModelScope.launch { repository.deleteSearchQuery(query) }
    }

    fun setAddStreamSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showAddStreamSheet = visible) }
    }

    fun setNotificationsSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showNotificationsSheet = visible) }
    }

    fun openChannel(channelName: String) {
        val clean = channelName.trim()
        if (clean.isEmpty()) return
        _uiState.update {
            it.copy(
                selectedTab = MainTab.SEARCH,
                isWatchExpanded = false,
                isFullscreen = false,
                focusTimer = it.focusTimer.copy(distractionFreePlayer = false)
            )
        }
        submitSearch(clean)
    }

    fun playMedia(
        entry: MediaEntry,
        audioOnly: Boolean = entry.mediaType == MediaType.MUSIC,
        expandWatch: Boolean = true,
        distractionFreeFocus: Boolean = false
    ) {
        val pool = (_uiState.value.searchResults + allCatalog.value).distinctBy { it.id }
        val nextQueue = pool.filter {
            it.id != entry.id && (entry.mediaType != MediaType.MUSIC || it.mediaType == MediaType.MUSIC)
        }

        val isYoutube = entry.youtubeVideoId != null
        _uiState.update { state ->
            state.copy(
                currentMedia = entry,
                upNextQueue = nextQueue,
                isWatchExpanded = expandWatch,
                isAudioOnlyMode = audioOnly,
                isFullscreen = distractionFreeFocus,
                isResolvingYoutubeStream = isYoutube,
                useYoutubeWebFallback = false,
                focusTimer = state.focusTimer.copy(distractionFreePlayer = distractionFreeFocus),
                playback = state.playback.copy(errorMessage = null)
            )
        }

        playMediaJob?.cancel()
        playMediaJob = viewModelScope.launch {
            repository.recordWatch(entry)
            if (isYoutube && entry.youtubeVideoId != null) {
                exoPlayer.pause()
                exoPlayer.clearMediaItems()

                val directStreamUrl = withTimeoutOrNull(4500L) {
                    repository.resolveYouTubeStreamUrl(entry.youtubeVideoId)
                }

                if (_uiState.value.currentMedia?.id != entry.id) return@launch

                if (directStreamUrl.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(
                            isResolvingYoutubeStream = false,
                            useYoutubeWebFallback = true
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        isResolvingYoutubeStream = false,
                        useYoutubeWebFallback = false
                    )
                }

                MuTubePlayerManager.updateNowPlaying(entry.title, entry.channelName)
                val metadata = MediaMetadata.Builder()
                    .setTitle(entry.title)
                    .setArtist(entry.channelName)
                    .setDisplayTitle(entry.title)
                    .build()

                val mediaItem = MediaItem.Builder()
                    .setMediaId(entry.id)
                    .setUri(directStreamUrl)
                    .setMediaMetadata(metadata)
                    .build()

                exoPlayer.setMediaItem(mediaItem)
                exoPlayer.repeatMode = if (distractionFreeFocus) {
                    Player.REPEAT_MODE_ONE
                } else {
                    Player.REPEAT_MODE_OFF
                }
                exoPlayer.prepare()
                exoPlayer.play()
                MuTubePlayerManager.startForegroundPlaybackService(getApplication())
                return@launch
            }

            MuTubePlayerManager.updateNowPlaying(entry.title, entry.channelName)
            val resolvedUri = repository.resolvePlayableUri(entry)

            val metadata = MediaMetadata.Builder()
                .setTitle(entry.title)
                .setArtist(entry.channelName)
                .setDisplayTitle(entry.title)
                .build()

            val mediaItem = MediaItem.Builder()
                .setMediaId(entry.id)
                .setUri(resolvedUri)
                .setMediaMetadata(metadata)
                .build()

            exoPlayer.setMediaItem(mediaItem)
            exoPlayer.repeatMode = if (distractionFreeFocus) {
                Player.REPEAT_MODE_ONE
            } else {
                Player.REPEAT_MODE_OFF
            }
            exoPlayer.prepare()
            exoPlayer.play()
            MuTubePlayerManager.startForegroundPlaybackService(getApplication())
        }
    }

    fun playDownloadedOffline(entity: DownloadedMediaEntity) {
        val entry = MediaEntry(
            id = entity.mediaId,
            title = entity.title,
            channelName = entity.channelName,
            channelHandle = "@Offline",
            category = entity.category,
            mediaType = runCatching { MediaType.valueOf(entity.mediaType) }
                .getOrDefault(MediaType.VIDEO),
            streamUrl = entity.streamUrl,
            thumbnailUrl = entity.thumbnailUrl,
            durationLabel = entity.durationLabel,
            durationSeconds = entity.durationSeconds,
            viewsLabel = "Offline Copy",
            publishedLabel = "Downloaded",
            description = "Playing directly from local device storage with zero mobile data usage."
        )
        playMedia(entry, audioOnly = entry.mediaType == MediaType.MUSIC, expandWatch = true)
    }

    fun playNextInQueue() {
        val queue = _uiState.value.upNextQueue
        if (queue.isNotEmpty()) {
            val next = queue.first()
            playMedia(
                entry = next,
                audioOnly = _uiState.value.isAudioOnlyMode,
                expandWatch = _uiState.value.isWatchExpanded
            )
        }
    }

    fun addToQueue(entry: MediaEntry) {
        _uiState.update { state ->
            val updated = (state.upNextQueue.filterNot { it.id == entry.id }) + entry
            state.copy(upNextQueue = updated)
        }
    }

    fun togglePlayPause() {
        val usingWebFallback =
            _uiState.value.currentMedia?.youtubeVideoId != null && _uiState.value.useYoutubeWebFallback
        if (usingWebFallback) return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
            MuTubePlayerManager.startForegroundPlaybackService(getApplication())
        }
        syncSnapshot()
    }

    fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
        syncSnapshot()
    }

    fun seekBy(deltaMs: Long) {
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(
            0L,
            exoPlayer.duration.coerceAtLeast(0L)
        )
        exoPlayer.seekTo(target)
        syncSnapshot()
    }

    fun setPlaybackSpeed(speed: Float) {
        exoPlayer.setPlaybackSpeed(speed)
        syncSnapshot()
    }

    fun toggleRepeatOne() {
        exoPlayer.repeatMode = if (exoPlayer.repeatMode == Player.REPEAT_MODE_ONE) {
            Player.REPEAT_MODE_OFF
        } else {
            Player.REPEAT_MODE_ONE
        }
        syncSnapshot()
    }

    fun toggleAudioOnlyMode() {
        _uiState.update { it.copy(isAudioOnlyMode = !it.isAudioOnlyMode) }
    }

    fun expandWatchScreen() {
        if (_uiState.value.currentMedia != null) {
            _uiState.update { it.copy(isWatchExpanded = true) }
        }
    }

    fun collapseWatchScreen() {
        _uiState.update {
            it.copy(
                isWatchExpanded = false,
                isFullscreen = false,
                focusTimer = it.focusTimer.copy(distractionFreePlayer = false)
            )
        }
    }

    fun dismissMiniPlayer() {
        MuTubePlayerManager.stopPlaybackService(getApplication())
        _uiState.update {
            it.copy(
                currentMedia = null,
                isWatchExpanded = false,
                isFullscreen = false
            )
        }
    }

    fun toggleFullscreen() {
        _uiState.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun toggleLike(entry: MediaEntry) {
        viewModelScope.launch { repository.toggleLike(entry) }
    }

    fun toggleSave(entry: MediaEntry) {
        viewModelScope.launch { repository.toggleSave(entry) }
    }

    fun toggleSubscription(channelName: String, channelHandle: String) {
        val isSubscribed = subscriptions.value.any { it.channelName == channelName }
        viewModelScope.launch {
            repository.toggleSubscription(channelName, channelHandle, isSubscribed)
        }
    }

    fun startDownload(entry: MediaEntry) {
        repository.startDownload(entry)
    }

    fun cancelDownload(mediaId: String) {
        repository.cancelDownload(mediaId)
    }

    fun deleteDownload(entity: DownloadedMediaEntity) {
        viewModelScope.launch { repository.deleteDownload(entity) }
    }

    fun addAndPlayCustomStream(title: String, url: String, mediaType: MediaType) {
        viewModelScope.launch {
            val created = repository.addCustomStream(title, url, mediaType)
            _uiState.update { it.copy(showAddStreamSheet = false) }
            playMedia(
                entry = created,
                audioOnly = mediaType == MediaType.MUSIC,
                expandWatch = true
            )
        }
    }

    fun selectFocusDuration(minutes: Int) {
        focusTimerJob?.cancel()
        _uiState.update {
            it.copy(
                focusTimer = it.focusTimer.copy(
                    selectedMinutes = minutes,
                    remainingSeconds = minutes * 60,
                    isRunning = false
                )
            )
        }
    }

    fun toggleFocusTimer() {
        val currentlyRunning = _uiState.value.focusTimer.isRunning
        if (currentlyRunning) {
            focusTimerJob?.cancel()
            _uiState.update { it.copy(focusTimer = it.focusTimer.copy(isRunning = false)) }
        } else {
            _uiState.update { it.copy(focusTimer = it.focusTimer.copy(isRunning = true)) }
            focusTimerJob?.cancel()
            focusTimerJob = viewModelScope.launch {
                while (isActive && _uiState.value.focusTimer.remainingSeconds > 0) {
                    delay(1000L)
                    _uiState.update { state ->
                        val next = (state.focusTimer.remainingSeconds - 1).coerceAtLeast(0)
                        state.copy(
                            focusTimer = state.focusTimer.copy(
                                remainingSeconds = next,
                                isRunning = next > 0
                            )
                        )
                    }
                }
            }
        }
    }

    fun startFocusSession(entry: MediaEntry, minutes: Int) {
        selectFocusDuration(minutes)
        toggleFocusTimer()
        playMedia(
            entry = entry,
            audioOnly = false,
            expandWatch = true,
            distractionFreeFocus = true
        )
    }

    override fun onCleared() {
        progressPollJob?.cancel()
        focusTimerJob?.cancel()
        suggestJob?.cancel()
        autoSearchJob?.cancel()
        homeFeedJob?.cancel()
        loadMoreJob?.cancel()
        searchMoreJob?.cancel()
        playMediaJob?.cancel()
        exoPlayer.removeListener(playerListener)
        MuTubePlayerManager.onSkipNextRequested = null
        super.onCleared()
    }
}
