package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SearchHistoryEntity
import com.example.model.DownloadProgress
import com.example.model.MediaEntry
import com.example.model.MediaType
import com.example.ui.components.MediaArtwork
import com.example.ui.components.MeeTubeCategoryBar
import com.example.ui.components.MusicTrackRow
import com.example.ui.components.VideoFeedCard
import kotlinx.coroutines.flow.distinctUntilChanged

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    items: List<MediaEntry>,
    selectedCategory: String,
    isLoading: Boolean,
    isRefreshing: Boolean,
    isLoadingMore: Boolean,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, DownloadProgress>,
    isWideScreen: Boolean,
    bottomContentPadding: Dp,
    onCategorySelected: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onPlayVideo: (MediaEntry) -> Unit,
    onPlayAudio: (MediaEntry) -> Unit,
    onDownload: (MediaEntry) -> Unit,
    onAddToQueue: (MediaEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val categoryItems = if (selectedCategory == "All") {
        items
    } else {
        val exact = items.filter { it.category.equals(selectedCategory, ignoreCase = true) }
        exact.ifEmpty { items }
    }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    LaunchedEffect(listState, categoryItems.size, isWideScreen) {
        if (!isWideScreen) {
            snapshotFlow {
                val layoutInfo = listState.layoutInfo
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible to layoutInfo.totalItemsCount
            }
                .distinctUntilChanged()
                .collect { (lastVisible, totalCount) ->
                    if (totalCount > 0 && lastVisible >= totalCount - 4) {
                        onLoadMore()
                    }
                }
        }
    }

    LaunchedEffect(gridState, categoryItems.size, isWideScreen) {
        if (isWideScreen) {
            snapshotFlow {
                val layoutInfo = gridState.layoutInfo
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible to layoutInfo.totalItemsCount
            }
                .distinctUntilChanged()
                .collect { (lastVisible, totalCount) ->
                    if (totalCount > 0 && lastVisible >= totalCount - 4) {
                        onLoadMore()
                    }
                }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        MeeTubeCategoryBar(
            selectedCategory = selectedCategory,
            onCategorySelected = onCategorySelected
        )

        if (isLoading && !isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.Transparent
            )
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            if (categoryItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No videos in this category",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            } else if (isWideScreen) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 320.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottomContentPadding),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(categoryItems, key = { it.id }) { entry ->
                        VideoFeedCard(
                            entry = entry,
                            isDownloaded = entry.id in downloadedIds,
                            downloadProgress = downloadProgress[entry.id],
                            onPlayClick = { onPlayVideo(entry) },
                            onPlayAudioClick = { onPlayAudio(entry) },
                            onDownloadClick = { onDownload(entry) },
                            onAddToQueueClick = { onAddToQueue(entry) }
                        )
                    }
                    if (isLoadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            FeedLoadingFooter()
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottomContentPadding),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(categoryItems, key = { it.id }) { entry ->
                        VideoFeedCard(
                            entry = entry,
                            isDownloaded = entry.id in downloadedIds,
                            downloadProgress = downloadProgress[entry.id],
                            onPlayClick = { onPlayVideo(entry) },
                            onPlayAudioClick = { onPlayAudio(entry) },
                            onDownloadClick = { onDownload(entry) },
                            onAddToQueueClick = { onAddToQueue(entry) }
                        )
                    }
                    if (isLoadingMore) {
                        item {
                            FeedLoadingFooter()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedLoadingFooter() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(26.dp),
            strokeWidth = 2.5.dp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun ShortsScreen(
    allItems: List<MediaEntry>,
    downloadedIds: Set<String>,
    likedIds: Set<String>,
    bottomContentPadding: Dp,
    onLoadMoreShorts: () -> Unit,
    onPlayFullscreen: (MediaEntry) -> Unit,
    onPlayFocusLoop: (MediaEntry) -> Unit,
    onToggleLike: (MediaEntry) -> Unit,
    onDownload: (MediaEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val shortsItems = allItems.filter {
        it.durationSeconds <= 180L || it.mediaType == MediaType.FOCUS
    }.ifEmpty { allItems }

    val pagerState = rememberPagerState(pageCount = { shortsItems.size })

    LaunchedEffect(pagerState, shortsItems.size) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { currentPage ->
                if (shortsItems.isNotEmpty() && currentPage >= shortsItems.size - 2) {
                    onLoadMoreShorts()
                }
            }
    }

    VerticalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize()
    ) { page ->
        val item = shortsItems[page]
        val isLiked = item.id in likedIds
        val isDownloaded = item.id in downloadedIds

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomContentPadding)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable { onPlayFullscreen(item) }
        ) {
            MediaArtwork(
                entry = item,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.2f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.85f)
                            )
                        )
                    )
            )

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.58f),
                modifier = Modifier
                    .size(64.dp)
                    .align(Alignment.Center)
            ) {
                IconButton(
                    onClick = { onPlayFullscreen(item) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play short",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ShortsActionButton(
                    icon = Icons.Default.ThumbUp,
                    label = if (isLiked) "Liked" else "Like",
                    tint = if (isLiked) MaterialTheme.colorScheme.primary else Color.White,
                    onClick = { onToggleLike(item) }
                )
                if (item.youtubeVideoId == null) {
                    ShortsActionButton(
                        icon = if (isDownloaded) Icons.Default.CheckCircle else Icons.Default.Download,
                        label = if (isDownloaded) "Saved" else "Save",
                        tint = if (isDownloaded) MaterialTheme.colorScheme.secondary else Color.White,
                        onClick = { if (!isDownloaded) onDownload(item) }
                    )
                }
                ShortsActionButton(
                    icon = Icons.Default.Spa,
                    label = "Focus",
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = { onPlayFocusLoop(item) }
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, end = 84.dp, bottom = 20.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "${item.channelName} • ${item.durationLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Swipe up or down • Tap to play",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }
    }
}

@Composable
private fun ShortsActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.5f),
            modifier = Modifier.size(48.dp)
        ) {
            IconButton(onClick = onClick) {
                Icon(imageVector = icon, contentDescription = label, tint = tint)
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

@Composable
fun SearchAndMusicScreen(
    allItems: List<MediaEntry>,
    searchQuery: String,
    isSuggestionsVisible: Boolean,
    searchSuggestions: List<String>,
    searchHistory: List<SearchHistoryEntity>,
    searchResults: List<MediaEntry>,
    isSearching: Boolean,
    isLoadingMoreSearch: Boolean,
    currentMediaId: String?,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, DownloadProgress>,
    bottomContentPadding: Dp,
    onQueryChange: (String) -> Unit,
    onFillQuery: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onLoadMoreSearch: () -> Unit,
    onDeleteHistory: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onPlayVideo: (MediaEntry) -> Unit,
    onPlayAudio: (MediaEntry) -> Unit,
    onDownload: (MediaEntry) -> Unit,
    onAddToQueue: (MediaEntry) -> Unit,
    onAddStreamClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val musicTracks = allItems.filter {
        it.mediaType == MediaType.MUSIC || it.mediaType == MediaType.FOCUS
    }

    LaunchedEffect(listState, searchResults.size, searchQuery) {
        if (searchQuery.isNotBlank()) {
            snapshotFlow {
                val layoutInfo = listState.layoutInfo
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible to layoutInfo.totalItemsCount
            }
                .distinctUntilChanged()
                .collect { (lastVisible, totalCount) ->
                    if (totalCount > 0 && lastVisible >= totalCount - 4) {
                        onLoadMoreSearch()
                    }
                }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboardController?.hide()
                                onSubmitSearch(searchQuery)
                            }
                        ),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { onFocusChanged(it.isFocused) }
                            .testTag("search_input"),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search MeeTube...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            inner()
                        }
                    )
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onAddStreamClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                shape = RoundedCornerShape(24.dp)
            ) {
                Icon(Icons.Default.AddLink, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text("URL")
            }
        }

        if (isSearching) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.Transparent
            )
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                top = 4.dp,
                bottom = bottomContentPadding
            ),
            modifier = Modifier.fillMaxSize()
        ) {
            if (isSuggestionsVisible && searchQuery.isNotBlank() && searchSuggestions.isNotEmpty()) {
                items(searchSuggestions, key = { "sug_$it" }) { suggestion ->
                    AutoSuggestionRow(
                        text = suggestion,
                        query = searchQuery,
                        isHistory = false,
                        onSelect = {
                            keyboardController?.hide()
                            onSubmitSearch(suggestion)
                        },
                        onSecondaryAction = { onFillQuery(suggestion) }
                    )
                }
                if (searchResults.isNotEmpty()) {
                    item {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            } else if (isSuggestionsVisible && searchQuery.isBlank() && searchHistory.isNotEmpty()) {
                items(searchHistory.take(6), key = { "hist_${it.query}" }) { hist ->
                    AutoSuggestionRow(
                        text = hist.query,
                        query = "",
                        isHistory = true,
                        onSelect = {
                            keyboardController?.hide()
                            onSubmitSearch(hist.query)
                        },
                        onSecondaryAction = { onDeleteHistory(hist.query) }
                    )
                }
            }

            if (searchQuery.isNotBlank()) {
                if (searchResults.isNotEmpty()) {
                    item {
                        Text(
                            text = "Results for \"$searchQuery\"",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                    items(searchResults, key = { "res_${it.id}" }) { entry ->
                        VideoFeedCard(
                            entry = entry,
                            isDownloaded = entry.id in downloadedIds,
                            downloadProgress = downloadProgress[entry.id],
                            onPlayClick = {
                                keyboardController?.hide()
                                onPlayVideo(entry)
                            },
                            onPlayAudioClick = {
                                keyboardController?.hide()
                                onPlayAudio(entry)
                            },
                            onDownloadClick = { onDownload(entry) },
                            onAddToQueueClick = { onAddToQueue(entry) }
                        )
                    }
                    if (isLoadingMoreSearch) {
                        item {
                            FeedLoadingFooter()
                        }
                    }
                } else if (!isSearching && searchSuggestions.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.SearchOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "No results found for \"$searchQuery\"",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                }
            } else {
                if (musicTracks.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primaryContainer,
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            )
                                        )
                                    )
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_music_cover_1796759908913),
                                    contentDescription = "MeeTube Music",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Headphones,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "BACKGROUND MUSIC",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "MeeTube Audio Mix",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Low-data audio & lock-screen controls",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(
                                    onClick = { onPlayAudio(musicTracks.shuffled().first()) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(18.dp)
                                ) {
                                    Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Play")
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Music & Focus Audio",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }

                    items(musicTracks, key = { "music_${it.id}" }) { track ->
                        MusicTrackRow(
                            entry = track,
                            isPlayingCurrent = track.id == currentMediaId,
                            isDownloaded = track.id in downloadedIds,
                            downloadProgress = downloadProgress[track.id],
                            onPlayClick = { onPlayAudio(track) },
                            onDownloadClick = { onDownload(track) },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoSuggestionRow(
    text: String,
    query: String,
    isHistory: Boolean,
    onSelect: () -> Unit,
    onSecondaryAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("suggestion_row_$text"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isHistory) Icons.Default.History else Icons.Default.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))

        val formatted = buildAnnotatedString {
            val idx = if (query.isNotBlank()) text.indexOf(query, ignoreCase = true) else -1
            if (idx >= 0) {
                append(text.substring(0, idx))
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)) {
                    append(text.substring(idx, idx + query.length))
                }
                append(text.substring(idx + query.length))
            } else {
                append(text)
            }
        }

        Text(
            text = formatted,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        IconButton(
            onClick = onSecondaryAction,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = if (isHistory) Icons.Default.Close else Icons.Default.NorthWest,
                contentDescription = if (isHistory) "Remove from history" else "Fill query",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
