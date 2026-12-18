package com.aperture.app.ui.screens.home

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.aperture.app.data.local.WatchProgressEntity
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.LocalGenreCatalog
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.ui.components.ApertureBrandMark
import com.aperture.app.ui.components.AperturePosterCard
import com.aperture.app.ui.components.ContinueWatchingCard
import com.aperture.app.ui.components.ErrorStateView
import com.aperture.app.ui.components.HomeRefreshingBanner
import com.aperture.app.ui.components.InlineErrorRetryCard
import com.aperture.app.ui.components.LocalAllowNsfw
import com.aperture.app.ui.components.MediaHorizontalRow
import com.aperture.app.ui.components.SkeletonStructuredRow
import com.aperture.app.ui.theme.ApertureColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    tabId: MediaApiConfig.TabId,
    sectionTitle: String,
    onMediaClick: (MediaItem) -> Unit,
    onResumeClick: (WatchProgressEntity) -> Unit,
    onSearchClick: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.stateForTab(tabId).collectAsStateWithLifecycle()
    val continueWatching by viewModel.continueWatching.collectAsStateWithLifecycle()
    val recentlyWatched by viewModel.recentlyWatched.collectAsStateWithLifecycle()
    val watchlist by viewModel.watchlistItems.collectAsStateWithLifecycle()
    val filterChips = remember(tabId) { viewModel.filterChipsForTab(tabId) }
    val hasLocalHomeContent = tabId == MediaApiConfig.TabId.ALL &&
        (continueWatching.isNotEmpty() || recentlyWatched.isNotEmpty() || watchlist.isNotEmpty())

    val remainingStructureTitles = remember(uiState.feed, uiState.isRefreshing, uiState.isLoading, tabId) {
        if (tabId == MediaApiConfig.TabId.ALL && (uiState.isLoading || uiState.isRefreshing)) {
            val loadedTitles = uiState.feed?.sections?.map { it.title.lowercase() }?.toSet().orEmpty()
            LocalGenreCatalog.homeStructureTitles.filter { it.lowercase() !in loadedTitles }
        } else {
            emptyList()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ApertureColors.PureBlack),
    ) {
        when {
            uiState.error != null && uiState.feed == null && !hasLocalHomeContent && !uiState.isLoading && !uiState.isRefreshing -> {
                ErrorStateView(
                    message = uiState.error ?: "Failed to load feed",
                    onRetry = { viewModel.loadTab(tabId, forceRefresh = true) },
                )
            }
            uiState.feed != null &&
                uiState.feed!!.featuredBanners.isEmpty() &&
                uiState.feed!!.sections.isEmpty() &&
                !hasLocalHomeContent &&
                !uiState.isLoading &&
                !uiState.isRefreshing -> {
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
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        if (feed != null && feed.featuredBanners.isNotEmpty()) {
                            item(key = "hero_banners") {
                                FeaturedBannerPager(
                                    banners = feed.featuredBanners,
                                    sectionTitle = sectionTitle,
                                    onItemClick = onMediaClick,
                                    onSearchClick = onSearchClick,
                                )
                            }
                        } else if (uiState.isLoading || uiState.isRefreshing) {
                            item(key = "hero_structure_skeleton") {
                                HeroBannerSkeleton(
                                    onSearchClick = onSearchClick,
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
                                    HomeSearchPillButton(onClick = onSearchClick)
                                }
                            }
                        }

                        if (uiState.isLoading || uiState.isRefreshing) {
                            item(key = "home_refresh_banner") {
                                HomeRefreshingBanner(
                                    onRefreshClick = { viewModel.loadTab(tabId, forceRefresh = true) },
                                )
                            }
                        }

                        // Specific Content / Genre Filter Strip
                        item(key = "category_filter_bar") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(filterChips, key = { "${tabId.value}_chip_$it" }) { chip ->
                                    val selected = uiState.selectedFilter == chip
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.selectFilter(tabId, chip) },
                                        label = { Text(chip) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ApertureColors.AccentWhite,
                                            selectedLabelColor = ApertureColors.PureBlack,
                                            containerColor = ApertureColors.Charcoal,
                                            labelColor = ApertureColors.TextSecondary,
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = ApertureColors.GlassBorderSubtle,
                                        ),
                                        modifier = Modifier.testTag("home_filter_chip_${chip.lowercase()}"),
                                    )
                                }
                            }
                        }

                        if (uiState.selectedFilter != "All") {
                            item(key = "filtered_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${uiState.selectedFilter} • $sectionTitle",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = ApertureColors.TextPrimary,
                                    )
                                    if (uiState.isLoadingFilter) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = ApertureColors.AccentWhite,
                                            strokeWidth = 2.dp,
                                        )
                                    }
                                }
                            }

                            if (!uiState.isLoadingFilter && uiState.filteredItems.isEmpty()) {
                                item(key = "filtered_empty") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 32.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "No titles found for ${uiState.selectedFilter} right now.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = ApertureColors.TextSecondary,
                                        )
                                    }
                                }
                            } else {
                                val rows = uiState.filteredItems.chunked(3)
                                itemsIndexed(
                                    items = rows,
                                    key = { rowIdx, row -> "${tabId.value}_${uiState.selectedFilter}_row_${rowIdx}_${row.firstOrNull()?.id.orEmpty()}" },
                                ) { _, rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        rowItems.forEach { item ->
                                            AperturePosterCard(
                                                item = item,
                                                onClick = { onMediaClick(item) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else {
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
                                        title = "Recently Watched",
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

                            if (remainingStructureTitles.isNotEmpty()) {
                                items(
                                    items = remainingStructureTitles,
                                    key = { title -> "${tabId.value}_structure_$title" },
                                ) { structureTitle ->
                                    SkeletonStructuredRow(title = structureTitle)
                                }
                            } else if (feed == null && uiState.error != null) {
                                item(key = "inline_catalog_error") {
                                    InlineErrorRetryCard(
                                        message = uiState.error ?: "Failed to load catalog",
                                        onRetry = { viewModel.loadTab(tabId, forceRefresh = true) },
                                    )
                                }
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
    onSearchClick: () -> Unit,
) {
    val allowNsfw = LocalAllowNsfw.current
    val safeBanners = remember(banners, allowNsfw) {
        if (allowNsfw) banners else banners.filter { ContentSafetyFilter.isSafe(it) }
    }
    if (safeBanners.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { safeBanners.size })

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(440.dp),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = safeBanners[page]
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
                        .padding(horizontal = 20.dp, vertical = 22.dp),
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

        // Top overlay bar with brand mark and Home search button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ApertureBrandMark()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                HomeSearchPillButton(onClick = onSearchClick)
            }
        }

        // Pager indicator
        if (banners.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 34.dp),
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

@Composable
private fun HeroBannerSkeleton(
    onSearchClick: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "hero_skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hero_skeleton_alpha",
    )
    val shimmer = ApertureColors.CharcoalElevated.copy(alpha = alpha)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(440.dp)
            .background(shimmer),
    ) {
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ApertureBrandMark()
            HomeSearchPillButton(onClick = onSearchClick)
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(140.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.16f)),
            )
            Box(
                modifier = Modifier
                    .width(230.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 132.dp, height = 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.24f)),
                )
                Box(
                    modifier = Modifier
                        .size(width = 112.dp, height = 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, ApertureColors.GlassBorder, RoundedCornerShape(12.dp)),
                )
            }
        }
    }
}

@Composable
private fun HomeSearchPillButton(
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.58f),
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .border(0.75.dp, ApertureColors.GlassBorder, RoundedCornerShape(50))
            .testTag("home_search_button"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search movies, series, and anime",
                tint = ApertureColors.AccentWhite,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Search",
                style = MaterialTheme.typography.labelLarge,
                color = ApertureColors.TextPrimary,
            )
        }
    }
}
