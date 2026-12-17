package com.aperture.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.ui.components.ApertureBrandMark
import com.aperture.app.ui.components.ContinueWatchingCard
import com.aperture.app.ui.components.ErrorStateView
import com.aperture.app.ui.components.MediaHorizontalRow
import com.aperture.app.ui.components.SkeletonHomeFeed
import com.aperture.app.ui.theme.ApertureColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    tabId: MediaApiConfig.TabId,
    sectionTitle: String,
    onMediaClick: (MediaItem) -> Unit,
    onResumeClick: (WatchProgressEntity) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.stateForTab(tabId).collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val recentlyWatched by viewModel.recentlyWatched.collectAsStateWithLifecycle()
    val watchlist by viewModel.watchlistItems.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ApertureColors.PureBlack),
    ) {
        when {
            uiState.isLoading && uiState.feed == null -> {
                SkeletonHomeFeed(modifier = Modifier.statusBarsPadding())
            }
            uiState.error != null && uiState.feed == null -> {
                ErrorStateView(
                    message = uiState.error ?: "Failed to load feed",
                    onRetry = { viewModel.loadTab(tabId, forceRefresh = true) },
                )
            }
            uiState.feed != null && uiState.feed!!.featuredBanners.isEmpty() && uiState.feed!!.sections.isEmpty() -> {
                ErrorStateView(
                    message = "No titles returned for $sectionTitle. Check connection or retry.",
                    onRetry = { viewModel.loadTab(tabId, forceRefresh = true) },
                )
            }
            else -> {
                val feed = uiState.feed
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = { viewModel.loadTab(tabId, forceRefresh = true) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 110.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        if (feed != null && feed.featuredBanners.isNotEmpty()) {
                            item(key = "hero_banners") {
                                FeaturedBannerPager(
                                    banners = feed.featuredBanners,
                                    sectionTitle = sectionTitle,
                                    onItemClick = onMediaClick,
                                )
                            }
                        } else {
                            item(key = "top_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    ApertureBrandMark()
                                    Text(
                                        text = sectionTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ApertureColors.TextSecondary,
                                    )
                                }
                            }
                        }

                        if (tabId == MediaApiConfig.TabId.ALL && continueWatching.isNotEmpty()) {
                            item(key = "continue_watching") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "Continue Watching",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = ApertureColors.TextPrimary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        items(continueWatching, key = { it.key }) { entry ->
                                            ContinueWatchingCard(
                                                entry = entry,
                                                onClick = { onResumeClick(entry) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (tabId == MediaApiConfig.TabId.ALL && recentlyWatched.isNotEmpty()) {
                            item(key = "recently_watched") {
                                MediaHorizontalRow(
                                    title = "Recently Seen",
                                    items = recentlyWatched,
                                    onItemClick = onMediaClick,
                                )
                            }
                        }

                        if (tabId == MediaApiConfig.TabId.ALL && watchlist.isNotEmpty()) {
                            item(key = "watchlist_row") {
                                MediaHorizontalRow(
                                    title = "From Your Watchlist",
                                    items = watchlist,
                                    onItemClick = onMediaClick,
                                )
                            }
                        }

                        if (feed != null) {
                            itemsIndexed(
                                items = feed.sections,
                                key = { idx, sec -> "${tabId.value}_${idx}_${sec.title}" },
                            ) { _, section ->
                                MediaHorizontalRow(
                                    title = section.title,
                                    items = section.items,
                                    onItemClick = onMediaClick,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedBannerPager(
    banners: List<MediaItem>,
    sectionTitle: String,
    onItemClick: (MediaItem) -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { banners.size })

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(450.dp),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = banners[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onItemClick(item) },
            ) {
                AsyncImage(
                    model = item.backdropUrl.ifBlank { item.posterUrl },
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.55f),
                                0.4f to Color.Transparent,
                                0.72f to Color.Black.copy(alpha = 0.72f),
                                1.0f to ApertureColors.PureBlack,
                            )
                        ),
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (item.genres.isNotEmpty()) {
                        Text(
                            text = item.genres.take(3).joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            color = ApertureColors.TextSecondary,
                        )
                    }

                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = ApertureColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { onItemClick(item) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ApertureColors.AccentWhite,
                                contentColor = ApertureColors.PureBlack,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Watch Now", fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = { onItemClick(item) },
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, ApertureColors.GlassBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.45f),
                                contentColor = ApertureColors.TextPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Details")
                        }
                    }
                }
            }
        }

        // Top overlay bar with brand mark
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ApertureBrandMark()
            if (sectionTitle != "Home") {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.border(0.75.dp, ApertureColors.GlassBorder, RoundedCornerShape(50)),
                ) {
                    Text(
                        text = sectionTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = ApertureColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Pager indicator
        if (banners.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                repeat(banners.size.coerceAtMost(8)) { idx ->
                    val selected = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .size(width = if (selected) 16.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) ApertureColors.AccentWhite else Color.White.copy(alpha = 0.3f)
                            ),
                    )
                }
            }
        }
    }
}
