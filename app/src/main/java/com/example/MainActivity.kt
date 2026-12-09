package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DownloadStatus
import com.example.model.MainTab
import com.example.ui.MuTubeViewModel
import com.example.ui.components.AddStreamDialog
import com.example.ui.components.FloatingGlassBottomBar
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.MuTubeTopBar
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SearchAndMusicScreen
import com.example.ui.screens.ShortsScreen
import com.example.ui.screens.WatchPlayerScreen
import com.example.ui.screens.YouHubScreen
import com.example.ui.theme.MuTubeTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MuTubeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var isDarkTheme by rememberSaveable { mutableStateOf(true) }
            MuTubeTheme(darkTheme = isDarkTheme) {
                MeeTubeApp(
                    viewModel = viewModel,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = { isDarkTheme = !isDarkTheme }
                )
            }
        }
    }
}

@Composable
fun MeeTubeApp(
    viewModel: MuTubeViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val catalog by viewModel.allCatalog.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()

    val downloadedIds = downloads.map { it.mediaId }.toSet()
    val likedIds = history.filter { it.isLiked }.map { it.mediaId }.toSet()
    val hasActiveDownloads = downloadProgress.values.any { it.status == DownloadStatus.DOWNLOADING }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val ensureNotificationPermissionIfNeeded: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    if (uiState.isWatchExpanded && uiState.currentMedia != null) {
        BackHandler {
            if (uiState.isFullscreen) {
                viewModel.toggleFullscreen()
            } else {
                viewModel.collapseWatchScreen()
            }
        }
    } else if (uiState.selectedTab != MainTab.HOME) {
        BackHandler {
            viewModel.selectTab(MainTab.HOME)
        }
    }

    val navItems = listOf(
        Triple(MainTab.HOME, "Home", Pair(Icons.Filled.Home, Icons.Outlined.Home)),
        Triple(MainTab.SHORTS, "Shorts", Pair(Icons.Filled.SmartDisplay, Icons.Outlined.SmartDisplay)),
        Triple(MainTab.SEARCH, "Search", Pair(Icons.Filled.Search, Icons.Outlined.Search)),
        Triple(MainTab.DOWNLOADS, "Downloads", Pair(Icons.Filled.Download, Icons.Outlined.Download)),
        Triple(MainTab.YOU, "You", Pair(Icons.Filled.Person, Icons.Outlined.Person))
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideScreen = maxWidth >= 600.dp
        val showMiniPlayer = uiState.currentMedia != null && !uiState.isWatchExpanded
        val contentBottomPadding = when {
            isWideScreen && showMiniPlayer -> 92.dp
            isWideScreen -> 24.dp
            showMiniPlayer -> 176.dp
            else -> 110.dp
        }

        Row(modifier = Modifier.fillMaxSize()) {
            if (isWideScreen) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    navItems.forEach { (tab, label, icons) ->
                        val selected = uiState.selectedTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { viewModel.selectTab(tab) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) icons.first else icons.second,
                                    contentDescription = label
                                )
                            },
                            label = { Text(label) }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .statusBarsPadding()
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    MuTubeTopBar(
                        hasActiveDownloads = hasActiveDownloads,
                        onAddStreamClick = { viewModel.setAddStreamSheetVisible(true) },
                        onNotificationsClick = { viewModel.setNotificationsSheetVisible(true) }
                    )

                    Box(modifier = Modifier.weight(1f)) {
                        when (uiState.selectedTab) {
                            MainTab.HOME -> {
                                HomeScreen(
                                    items = catalog,
                                    selectedCategory = uiState.selectedCategory,
                                    isLoading = uiState.isHomeFeedLoading,
                                    isRefreshing = uiState.isHomeRefreshing,
                                    isLoadingMore = uiState.isHomeLoadingMore,
                                    downloadedIds = downloadedIds,
                                    downloadProgress = downloadProgress,
                                    isWideScreen = isWideScreen,
                                    bottomContentPadding = contentBottomPadding,
                                    onCategorySelected = { viewModel.selectCategory(it) },
                                    onRefresh = { viewModel.refreshHomeFeed() },
                                    onLoadMore = { viewModel.loadMoreHomeFeed() },
                                    onPlayVideo = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.playMedia(it, audioOnly = false, expandWatch = true)
                                    },
                                    onPlayAudio = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.playMedia(it, audioOnly = true, expandWatch = true)
                                    },
                                    onDownload = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.startDownload(it)
                                    },
                                    onAddToQueue = { viewModel.addToQueue(it) }
                                )
                            }

                            MainTab.SHORTS -> {
                                ShortsScreen(
                                    allItems = catalog,
                                    downloadedIds = downloadedIds,
                                    likedIds = likedIds,
                                    bottomContentPadding = contentBottomPadding,
                                    onLoadMoreShorts = { viewModel.loadMoreHomeFeed() },
                                    onPlayFullscreen = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.playMedia(it, audioOnly = false, expandWatch = true)
                                    },
                                    onPlayFocusLoop = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.startFocusSession(it, uiState.focusTimer.selectedMinutes)
                                    },
                                    onToggleLike = { viewModel.toggleLike(it) },
                                    onDownload = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.startDownload(it)
                                    }
                                )
                            }

                            MainTab.SEARCH -> {
                                SearchAndMusicScreen(
                                    allItems = catalog,
                                    searchQuery = uiState.searchQuery,
                                    isSuggestionsVisible = uiState.isSuggestionsVisible,
                                    searchSuggestions = uiState.searchSuggestions,
                                    searchHistory = searchHistory,
                                    searchResults = uiState.searchResults,
                                    isSearching = uiState.isSearching,
                                    isLoadingMoreSearch = uiState.isLoadingMoreSearch,
                                    currentMediaId = uiState.currentMedia?.id,
                                    downloadedIds = downloadedIds,
                                    downloadProgress = downloadProgress,
                                    bottomContentPadding = contentBottomPadding,
                                    onQueryChange = { viewModel.updateSearchQuery(it, triggerAutoSearch = true) },
                                    onFillQuery = { viewModel.updateSearchQuery(it, triggerAutoSearch = true) },
                                    onSubmitSearch = { viewModel.submitSearch(it) },
                                    onLoadMoreSearch = { viewModel.loadMoreSearchResults() },
                                    onDeleteHistory = { viewModel.deleteSearchHistoryItem(it) },
                                    onFocusChanged = { viewModel.onSearchInputFocusChanged(it) },
                                    onPlayVideo = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.playMedia(it, audioOnly = false, expandWatch = true)
                                    },
                                    onPlayAudio = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.playMedia(it, audioOnly = true, expandWatch = false)
                                    },
                                    onDownload = {
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.startDownload(it)
                                    },
                                    onAddToQueue = { viewModel.addToQueue(it) },
                                    onAddStreamClick = { viewModel.setAddStreamSheetVisible(true) }
                                )
                            }

                            MainTab.DOWNLOADS -> {
                                DownloadsScreen(
                                    allItems = catalog,
                                    downloads = downloads,
                                    downloadProgress = downloadProgress,
                                    bottomContentPadding = contentBottomPadding,
                                    onPlayOffline = { viewModel.playDownloadedOffline(it) },
                                    onDeleteOffline = { viewModel.deleteDownload(it) },
                                    onCancelDownload = { viewModel.cancelDownload(it) }
                                )
                            }

                            MainTab.YOU -> {
                                YouHubScreen(
                                    allItems = catalog,
                                    focusTimer = uiState.focusTimer,
                                    history = history,
                                    subscriptions = subscriptions,
                                    isDarkTheme = isDarkTheme,
                                    bottomContentPadding = contentBottomPadding,
                                    onToggleTheme = onToggleTheme,
                                    onSelectDuration = { viewModel.selectFocusDuration(it) },
                                    onToggleTimer = { viewModel.toggleFocusTimer() },
                                    onStartFocusStream = { entry, mins ->
                                        ensureNotificationPermissionIfNeeded()
                                        viewModel.startFocusSession(entry, mins)
                                    },
                                    onPlayEntry = {
                                        viewModel.playMedia(it, audioOnly = false, expandWatch = true)
                                    },
                                    onChannelClick = {
                                        viewModel.openChannel(it)
                                    },
                                    onUnsubscribe = {
                                        viewModel.toggleSubscription(it.channelName, it.channelHandle)
                                    }
                                )
                            }
                        }
                    }
                }

                // Floating Mini-Player + Floating Frosted Glass Bottom Bar overlay
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (showMiniPlayer) {
                        val current = uiState.currentMedia!!
                        val duration = uiState.playback.durationMs.coerceAtLeast(1L)
                        val fraction = uiState.playback.currentPositionMs.toFloat() / duration.toFloat()
                        MiniPlayerBar(
                            entry = current,
                            isPlaying = uiState.playback.isPlaying,
                            isAudioOnlyMode = uiState.isAudioOnlyMode,
                            progressFraction = fraction,
                            onExpand = { viewModel.expandWatchScreen() },
                            onTogglePlayPause = { viewModel.togglePlayPause() },
                            onNext = { viewModel.playNextInQueue() },
                            onClose = { viewModel.dismissMiniPlayer() },
                            modifier = if (isWideScreen) {
                                Modifier.navigationBarsPadding().padding(bottom = 12.dp)
                            } else {
                                Modifier.padding(bottom = 4.dp)
                            }
                        )
                    }

                    if (!isWideScreen) {
                        FloatingGlassBottomBar(
                            selectedTab = uiState.selectedTab,
                            onSelectTab = { viewModel.selectTab(it) }
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.isWatchExpanded && uiState.currentMedia != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            val current = uiState.currentMedia
            if (current != null) {
                val historyEntry = history.find { it.mediaId == current.id }
                val isSubscribed = subscriptions.any { it.channelName == current.channelName }
                WatchPlayerScreen(
                    entry = current,
                    player = player,
                    playback = uiState.playback,
                    focusTimer = uiState.focusTimer,
                    upNextQueue = uiState.upNextQueue,
                    isAudioOnlyMode = uiState.isAudioOnlyMode,
                    isFullscreen = uiState.isFullscreen,
                    isResolvingYoutubeStream = uiState.isResolvingYoutubeStream,
                    useYoutubeWebFallback = uiState.useYoutubeWebFallback,
                    isLiked = historyEntry?.isLiked ?: false,
                    isSaved = historyEntry?.isSaved ?: false,
                    isSubscribed = isSubscribed,
                    isDownloaded = current.id in downloadedIds,
                    downloadProgress = downloadProgress[current.id],
                    isWideScreen = isWideScreen,
                    onCollapse = { viewModel.collapseWatchScreen() },
                    onTogglePlayPause = { viewModel.togglePlayPause() },
                    onSeekTo = { viewModel.seekTo(it) },
                    onSeekBy = { viewModel.seekBy(it) },
                    onCycleSpeed = { viewModel.setPlaybackSpeed(it) },
                    onToggleRepeatOne = { viewModel.toggleRepeatOne() },
                    onToggleAudioOnly = { viewModel.toggleAudioOnlyMode() },
                    onToggleFullscreen = { viewModel.toggleFullscreen() },
                    onToggleLike = { viewModel.toggleLike(current) },
                    onToggleSave = { viewModel.toggleSave(current) },
                    onToggleSubscribe = {
                        viewModel.toggleSubscription(current.channelName, current.channelHandle)
                    },
                    onChannelClick = { viewModel.openChannel(it) },
                    onDownload = {
                        ensureNotificationPermissionIfNeeded()
                        viewModel.startDownload(current)
                    },
                    onSelectUpNext = { viewModel.playMedia(it, audioOnly = uiState.isAudioOnlyMode) },
                    onToggleFocusTimer = { viewModel.toggleFocusTimer() }
                )
            }
        }

        if (uiState.showAddStreamSheet) {
            AddStreamDialog(
                onDismiss = { viewModel.setAddStreamSheetVisible(false) },
                onAddStream = { title, url, type ->
                    ensureNotificationPermissionIfNeeded()
                    viewModel.addAndPlayCustomStream(title, url, type)
                }
            )
        }

        if (uiState.showNotificationsSheet) {
            NotificationsDialog(
                downloadsCount = downloads.size,
                activeDownloadsCount = downloadProgress.values.count { it.status == DownloadStatus.DOWNLOADING },
                historyCount = history.size,
                onOpenDownloads = {
                    viewModel.setNotificationsSheetVisible(false)
                    viewModel.selectTab(MainTab.DOWNLOADS)
                },
                onDismiss = { viewModel.setNotificationsSheetVisible(false) }
            )
        }
    }
}

@Composable
private fun NotificationsDialog(
    downloadsCount: Int,
    activeDownloadsCount: Int,
    historyCount: Int,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = "Activity & Downloads",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DownloadDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "$downloadsCount offline files saved • $activeDownloadsCount downloading",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "$historyCount videos & tracks in your watch history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onOpenDownloads) {
                        Text("View Downloads")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            }
        }
    }
}
