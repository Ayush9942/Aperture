package com.aperture.app.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.ui.components.AperturePosterCard
import com.aperture.app.ui.components.ContinueWatchingCard
import com.aperture.app.ui.components.GlassPanel
import com.aperture.app.ui.components.LocalAllowNsfw
import com.aperture.app.ui.theme.ApertureColors

@Composable
fun LibraryScreen(
    onMediaClick: (MediaItem) -> Unit,
    onResumeClick: (WatchProgressEntity) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val watchlist by viewModel.watchlist.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()

    val tabs = listOf("Continue", "Watchlist", "Favorites", "History")
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ApertureColors.PureBlack)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Saved",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = ApertureColors.TextPrimary,
            )
            if (selectedTab == 3 && history.isNotEmpty()) {
                TextButton(
                    onClick = viewModel::clearHistory,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("saved_clear_history_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = ApertureColors.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Clear", color = ApertureColors.TextSecondary)
                }
            }
        }

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = ApertureColors.PureBlack,
            contentColor = ApertureColors.TextPrimary,
            edgePadding = 16.dp,
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                    color = ApertureColors.AccentWhite,
                )
            },
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    modifier = Modifier.testTag("saved_tab_${title.lowercase()}"),
                    text = {
                        Text(
                            text = title,
                            color = if (selectedTab == index) ApertureColors.TextPrimary else ApertureColors.TextTertiary,
                        )
                    },
                )
            }
        }

        when (selectedTab) {
            0 -> {
                if (continueWatching.isEmpty()) {
                    EmptyLibraryMessage(
                        icon = Icons.Rounded.PlayCircleOutline,
                        message = "Nothing in progress yet. Start watching any title to resume here.",
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 168.dp),
                        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(
                            items = continueWatching,
                            key = { idx, entry -> "continue_${idx}_${entry.key}" },
                        ) { _, entry ->
                            ContinueWatchingCard(
                                entry = entry,
                                onClick = { onResumeClick(entry) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("saved_continue_card_${entry.subjectId}"),
                            )
                        }
                    }
                }
            }
            1 -> {
                if (watchlist.isEmpty()) {
                    EmptyLibraryMessage(
                        icon = Icons.Rounded.BookmarkBorder,
                        message = "Your watchlist is empty. Save movies, shows, or anime to watch later.",
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 112.dp),
                        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(
                            items = watchlist,
                            key = { idx, item -> "watchlist_${idx}_${item.id}" },
                        ) { _, item ->
                            AperturePosterCard(
                                item = item,
                                onClick = { onMediaClick(item) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("saved_watchlist_card_${item.id}"),
                            )
                        }
                    }
                }
            }
            2 -> {
                if (favorites.isEmpty()) {
                    EmptyLibraryMessage(
                        icon = Icons.Rounded.FavoriteBorder,
                        message = "No favorites yet. Tap Favorite on any title to add it here.",
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 112.dp),
                        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(
                            items = favorites,
                            key = { idx, item -> "favorite_${idx}_${item.id}" },
                        ) { _, item ->
                            AperturePosterCard(
                                item = item,
                                onClick = { onMediaClick(item) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("saved_favorite_card_${item.id}"),
                            )
                        }
                    }
                }
            }
            3 -> {
                if (history.isEmpty()) {
                    EmptyLibraryMessage(
                        icon = Icons.Rounded.History,
                        message = "Your watch history is empty.",
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 196.dp),
                        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(
                            items = history,
                            key = { idx, entry -> "history_${idx}_${entry.key}" },
                        ) { _, entry ->
                            HistoryCompactBox(
                                entry = entry,
                                onClick = { onResumeClick(entry) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCompactBox(
    entry: WatchProgressEntity,
    onClick: () -> Unit,
) {
    val allowNsfw = LocalAllowNsfw.current
    if (!allowNsfw && !ContentSafetyFilter.isSafeMetadata(entry.title, entry.detailPath)) return

    GlassPanel(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 76.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("saved_history_card_${entry.subjectId}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AsyncImage(
                model = entry.posterUrl,
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 46.dp, height = 64.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(ApertureColors.Charcoal),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = ApertureColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.season > 0 && entry.episode > 0) {
                    Text(
                        text = "S${entry.season} • E${entry.episode}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ApertureColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = if (entry.completed) "Completed" else "In Progress",
                    style = MaterialTheme.typography.labelSmall,
                    color = ApertureColors.TextTertiary,
                    maxLines = 1,
                )
            }
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Play ${entry.title}",
                tint = ApertureColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun EmptyLibraryMessage(
    icon: ImageVector,
    message: String,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ApertureColors.TextTertiary,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = ApertureColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}
