package com.allformat.player.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allformat.player.domain.model.VideoItem
import com.allformat.player.ui.home.components.VideoThumbnail
import com.allformat.player.ui.home.components.VideoTitle
import com.allformat.player.util.TimeUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun VideosScreen(
    viewModel: HomeViewModel,
    onOpenVideo: (List<VideoItem>, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val videos = remember(state.videos, state.sort) { viewModel.sortedVideos() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var sortMenuOpen by remember { mutableStateOf(false) }
    var contextVideo by remember { mutableStateOf<VideoItem?>(null) }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        viewModel.clearMessage()
        snackbarHostState.showSnackbar(msg)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("Videos") },
                actions = {
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            sortOption(VideoSort.NEWEST, "Newest first", state.sort) { viewModel.setSort(it) }
                            sortOption(VideoSort.OLDEST, "Oldest first", state.sort) { viewModel.setSort(it) }
                            sortOption(VideoSort.NAME, "Name (A-Z)", state.sort) { viewModel.setSort(it) }
                            sortOption(VideoSort.SIZE, "Size (large first)", state.sort) { viewModel.setSort(it) }
                            sortOption(VideoSort.DURATION, "Duration (long first)", state.sort) { viewModel.setSort(it) }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )

            when {
                state.loading && videos.isEmpty() -> Box(
                    Modifier.fillMaxSize(), contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                videos.isEmpty() -> Box(
                    Modifier.fillMaxSize(), contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No videos found on this device",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(videos, key = { _, v -> v.id }) { index, video ->
                        Column(
                            Modifier.combinedClickable(
                                onClick = { onOpenVideo(videos, index) },
                                onLongClick = { contextVideo = video }
                            )
                        ) {
                            Box {
                                VideoThumbnail(
                                    video = video,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                )
                                if (state.movingVideoId == video.id) {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .padding(8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.width(28.dp),
                                            strokeWidth = 3.dp
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            VideoTitle(video)
                            Text(
                                text = "${TimeUtils.formatSize(video.sizeBytes)} • ${TimeUtils.formatDate(video.dateAddedSec)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Long-press menu
        contextVideo?.let { video ->
            DropdownMenu(
                expanded = true,
                onDismissRequest = { contextVideo = null }
            ) {
                DropdownMenuItem(
                    text = { Text("Play") },
                    leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                    onClick = {
                        contextVideo = null
                        val idx = videos.indexOfFirst { it.id == video.id }
                        if (idx >= 0) onOpenVideo(videos, idx)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Move to Private") },
                    leadingIcon = { Icon(Icons.Default.Lock, null) },
                    onClick = {
                        contextVideo = null
                        viewModel.requestMoveToVault(video)
                    }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        )
    }
}

@Composable
private fun sortOption(
    sort: VideoSort,
    label: String,
    current: VideoSort,
    onSelect: (VideoSort) -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                label,
                color = if (sort == current) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
        },
        onClick = { onSelect(sort) }
    )
}
