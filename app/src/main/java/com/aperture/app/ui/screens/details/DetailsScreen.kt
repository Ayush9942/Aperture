package com.aperture.app.ui.screens.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.aperture.app.domain.model.CastMember
import com.aperture.app.domain.model.ContentSafetyFilter
import com.aperture.app.domain.model.EpisodeQueryParser
import com.aperture.app.domain.model.deduplicatedByName
import com.aperture.app.ui.components.ErrorStateView
import com.aperture.app.ui.components.GlassPanel
import com.aperture.app.ui.components.LocalAllowNsfw
import com.aperture.app.ui.theme.ApertureColors

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(
    onBack: () -> Unit,
    onLaunchPlayer: (PlaybackLaunchPayload) -> Unit,
    onFallbackToSearch: (String) -> Unit = {},
    viewModel: DetailsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val libraryEntry by viewModel.libraryEntry.collectAsStateWithLifecycle()
    val latestProgress by viewModel.latestProgress.collectAsStateWithLifecycle()
    val episodeProgressList by viewModel.episodeProgressList.collectAsStateWithLifecycle()
    val subjectDownloads by viewModel.subjectDownloads.collectAsStateWithLifecycle()
    val allowNsfw = LocalAllowNsfw.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.downloadMessage) {
        val message = state.downloadMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearDownloadMessage()
        }
    }

    var synopsisExpanded by remember { mutableStateOf(false) }
    var hasRedirectedToSearch by rememberSaveable(viewModel.subjectId, viewModel.detailPath) {
        mutableStateOf(false)
    }
    val fallbackQuery = remember(viewModel.fallbackTitle, viewModel.detailPath) {
        deriveSearchQuery(viewModel.fallbackTitle, viewModel.detailPath)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ApertureColors.PureBlack),
    ) {
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(12.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = ApertureColors.TextPrimary,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (viewModel.fallbackTitle.isNotBlank()) {
                            Text(
                                text = viewModel.fallbackTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ApertureColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        CircularProgressIndicator(color = ApertureColors.AccentWhite)
                        Text(
                            text = "Loading metadata…",
                            style = MaterialTheme.typography.bodySmall,
                            color = ApertureColors.TextTertiary,
                        )
                    }
                }
            }
            state.error != null && state.detail == null -> {
                val errorText = state.error.orEmpty()
                val blockedBySafety = ContentSafetyFilter.isBlockedError(errorText)
                val shouldRedirect = !blockedBySafety && fallbackQuery.isNotBlank()

                if (shouldRedirect) {
                    LaunchedEffect(state.error, fallbackQuery) {
                        if (!hasRedirectedToSearch) {
                            hasRedirectedToSearch = true
                            onFallbackToSearch(fallbackQuery)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("details_redirecting_to_search"),
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .statusBarsPadding()
                                .padding(12.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .border(0.75.dp, ApertureColors.GlassBorder, CircleShape)
                                .testTag("details_error_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = ApertureColors.TextPrimary,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(color = ApertureColors.AccentWhite)
                            Text(
                                text = "Metadata not found — opening Search for \"$fallbackQuery\"…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ApertureColors.TextSecondary,
                            )
                            OutlinedButton(
                                onClick = { onFallbackToSearch(fallbackQuery) },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, ApertureColors.GlassBorder),
                                modifier = Modifier.testTag("details_open_search_button"),
                            ) {
                                Text("Search \"$fallbackQuery\"", color = ApertureColors.TextPrimary)
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ErrorStateView(
                            message = state.error ?: "Failed to load details",
                            onRetry = viewModel::loadDetails,
                        )
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .statusBarsPadding()
                                .padding(12.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .border(0.75.dp, ApertureColors.GlassBorder, CircleShape)
                                .testTag("details_error_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = ApertureColors.TextPrimary,
                            )
                        }
                    }
                }
            }
            state.detail != null && !allowNsfw && !ContentSafetyFilter.isSafe(state.detail!!) -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    ErrorStateView(
                        message = "This title is blocked by content safety filters. Enable NSFW in Settings to view 18+ content.",
                        onRetry = onBack,
                    )
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(12.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(0.75.dp, ApertureColors.GlassBorder, CircleShape)
                            .testTag("details_nsfw_blocked_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = ApertureColors.TextPrimary,
                        )
                    }
                }
            }
            state.detail != null -> {
                val detail = state.detail!!
                val item = detail.item
                val isSeries = detail.seasons.isNotEmpty() || detail.totalSeasons > 0
                val uniqueCast = remember(detail.cast) { detail.cast.deduplicatedByName() }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 80.dp),
                ) {
                    // Backdrop + Poster Header
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(390.dp),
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
                                            0.45f to Color.Black.copy(alpha = 0.25f),
                                            0.8f to Color.Black.copy(alpha = 0.85f),
                                            1.0f to ApertureColors.PureBlack,
                                        )
                                    ),
                            )

                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .statusBarsPadding()
                                    .padding(12.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .border(0.75.dp, ApertureColors.GlassBorder, CircleShape),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = ApertureColors.TextPrimary,
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                AsyncImage(
                                    model = item.posterUrl,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(105.dp)
                                        .aspectRatio(0.67f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(0.75.dp, ApertureColors.GlassBorder, RoundedCornerShape(12.dp)),
                                )

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ApertureColors.TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (detail.originalTitle.isNotBlank() && detail.originalTitle != item.title) {
                                        Text(
                                            text = detail.originalTitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = ApertureColors.TextTertiary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (item.rating.isNotBlank() && item.rating != "0" && item.rating != "0.0") {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Star,
                                                    contentDescription = null,
                                                    tint = ApertureColors.RatingGold,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                                Text(
                                                    text = item.rating,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = ApertureColors.TextPrimary,
                                                )
                                            }
                                        }
                                        val meta = listOfNotNull(
                                            item.releaseYear.takeIf { it.isNotBlank() },
                                            formatRuntime(item.durationSeconds),
                                            detail.contentRating.takeIf { it.isNotBlank() },
                                        ).joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = ApertureColors.TextSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Primary Actions
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val resumeEntry = latestProgress
                            val playLabel = when {
                                resumeEntry != null && !resumeEntry.completed && resumeEntry.positionMs > 5000L -> {
                                    if (isSeries) {
                                        "Continue S${resumeEntry.season} E${resumeEntry.episode}"
                                    } else {
                                        "Continue Watching"
                                    }
                                }
                                isSeries -> "Play S${state.selectedSeason} E${state.selectedEpisode}"
                                else -> "Play Now"
                            }

                            val targetSeason = resumeEntry?.takeIf { !it.completed && it.season > 0 }?.season
                                ?: state.selectedSeason
                            val targetEpisode = resumeEntry?.takeIf { !it.completed && it.episode > 0 }?.episode
                                ?: state.selectedEpisode

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.resolveAndPlay(
                                            season = targetSeason,
                                            episode = targetEpisode,
                                            openSheetOnly = false,
                                            onReadyToPlay = onLaunchPlayer,
                                        )
                                    },
                                    enabled = !state.isResolvingSources,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ApertureColors.AccentWhite,
                                        contentColor = ApertureColors.PureBlack,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("details_play_button"),
                                ) {
                                    if (state.isResolvingSources) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = ApertureColors.PureBlack,
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(playLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                Surface(
                                    onClick = {
                                        viewModel.openDownloadSheet(
                                            season = targetSeason,
                                            episode = targetEpisode,
                                        )
                                    },
                                    enabled = !state.isResolvingSources,
                                    shape = RoundedCornerShape(14.dp),
                                    color = ApertureColors.CharcoalElevated,
                                    border = BorderStroke(1.dp, ApertureColors.GlassBorder),
                                    modifier = Modifier
                                        .size(50.dp)
                                        .testTag("details_download_button"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Download",
                                            tint = ApertureColors.AccentWhite,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val inWatchlist = libraryEntry?.inWatchlist == true
                                val isFav = libraryEntry?.isFavorite == true

                                OutlinedButton(
                                    onClick = viewModel::toggleWatchlist,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ApertureColors.GlassBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = ApertureColors.Charcoal,
                                        contentColor = ApertureColors.TextPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = if (inWatchlist) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (inWatchlist) "Saved" else "Watchlist", maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = viewModel::toggleFavorite,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ApertureColors.GlassBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = ApertureColors.Charcoal,
                                        contentColor = ApertureColors.TextPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = null,
                                        tint = if (isFav) ApertureColors.ErrorRed else ApertureColors.TextPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isFav) "Favorited" else "Favorite", maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = {
                                        viewModel.resolveAndPlay(
                                            season = state.selectedSeason,
                                            episode = state.selectedEpisode,
                                            openSheetOnly = true,
                                            onReadyToPlay = onLaunchPlayer,
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ApertureColors.GlassBorder),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = ApertureColors.Charcoal,
                                        contentColor = ApertureColors.TextPrimary,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Dns,
                                        contentDescription = "Sources",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Genres & Synopsis
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (item.genres.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    item.genres.forEach { g ->
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = ApertureColors.Charcoal,
                                            modifier = Modifier.border(
                                                0.75.dp,
                                                ApertureColors.GlassBorderSubtle,
                                                RoundedCornerShape(50),
                                            ),
                                        ) {
                                            Text(
                                                text = g,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = ApertureColors.TextSecondary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            if (item.description.isNotBlank()) {
                                Text(
                                    text = item.description,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ApertureColors.TextSecondary,
                                    maxLines = if (synopsisExpanded) Int.MAX_VALUE else 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { synopsisExpanded = !synopsisExpanded },
                                )
                            }
                        }
                    }

                    // Seasons & Episodes
                    if (detail.seasons.isNotEmpty()) {
                        item {
                            val currentSeason = detail.seasons.firstOrNull { it.seasonNumber == state.selectedSeason }
                                ?: detail.seasons.first()
                            val epCount = currentSeason.totalEpisodes.coerceAtLeast(1)
                            val availableSeasonNums = remember(detail.seasons) {
                                detail.seasons.map { it.seasonNumber }
                            }
                            var isEpisodeSearchOpen by remember(detail.item.id) { mutableStateOf(false) }
                            var episodeSearchQuery by remember(detail.item.id) { mutableStateOf("") }
                            val keyboard = LocalSoftwareKeyboardController.current

                            val parsedSearch = remember(
                                episodeSearchQuery,
                                currentSeason.seasonNumber,
                                epCount,
                                availableSeasonNums,
                            ) {
                                EpisodeQueryParser.filterEpisodes(
                                    query = episodeSearchQuery,
                                    availableSeasons = availableSeasonNums,
                                    currentSeason = currentSeason.seasonNumber,
                                    totalEpisodes = epCount,
                                )
                            }

                            LaunchedEffect(parsedSearch.targetSeason) {
                                val targetS = parsedSearch.targetSeason
                                if (targetS != null && targetS != state.selectedSeason) {
                                    viewModel.selectSeason(targetS)
                                }
                            }

                            val displayedEpisodes = remember(
                                episodeSearchQuery,
                                parsedSearch,
                                epCount,
                            ) {
                                if (episodeSearchQuery.isNotBlank()) {
                                    parsedSearch.filteredEpisodes
                                } else {
                                    (1..epCount).toList()
                                }
                            }

                            fun launchEpisode(epNum: Int) {
                                keyboard?.hide()
                                viewModel.selectEpisode(epNum)
                                viewModel.resolveAndPlay(
                                    season = currentSeason.seasonNumber,
                                    episode = epNum,
                                    openSheetOnly = false,
                                    onReadyToPlay = onLaunchPlayer,
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Seasons & Episodes",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = ApertureColors.TextPrimary,
                                    )
                                    if (epCount > 1 || detail.seasons.size > 1) {
                                        IconButton(
                                            onClick = {
                                                isEpisodeSearchOpen = !isEpisodeSearchOpen
                                                if (!isEpisodeSearchOpen) {
                                                    episodeSearchQuery = ""
                                                    keyboard?.hide()
                                                }
                                            },
                                            modifier = Modifier.testTag("episode_search_toggle_button"),
                                        ) {
                                            Icon(
                                                imageVector = if (isEpisodeSearchOpen) Icons.Rounded.Clear else Icons.Rounded.Search,
                                                contentDescription = if (isEpisodeSearchOpen) "Close episode search" else "Search episodes",
                                                tint = ApertureColors.TextSecondary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }

                                AnimatedVisibility(visible = isEpisodeSearchOpen) {
                                    OutlinedTextField(
                                        value = episodeSearchQuery,
                                        onValueChange = { episodeSearchQuery = it },
                                        placeholder = {
                                            Text(
                                                text = "Search episode (e.g. 145 or S1E145)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = ApertureColors.TextTertiary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Search,
                                                contentDescription = null,
                                                tint = ApertureColors.TextSecondary,
                                            )
                                        },
                                        trailingIcon = {
                                            if (episodeSearchQuery.isNotEmpty()) {
                                                IconButton(onClick = { episodeSearchQuery = "" }) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Clear,
                                                        contentDescription = "Clear episode search",
                                                        tint = ApertureColors.TextSecondary,
                                                    )
                                                }
                                            }
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(
                                            onGo = {
                                                val targetEp = parsedSearch.exactEpisode
                                                    ?: parsedSearch.filteredEpisodes.firstOrNull()
                                                if (targetEp != null) {
                                                    launchEpisode(targetEp)
                                                } else {
                                                    keyboard?.hide()
                                                }
                                            },
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = ApertureColors.Charcoal,
                                            unfocusedContainerColor = ApertureColors.Charcoal,
                                            focusedBorderColor = ApertureColors.GlassBorder,
                                            unfocusedBorderColor = ApertureColors.GlassBorderSubtle,
                                            focusedTextColor = ApertureColors.TextPrimary,
                                            unfocusedTextColor = ApertureColors.TextPrimary,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                            .testTag("episode_search_input"),
                                    )
                                }

                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(detail.seasons, key = { it.seasonNumber }) { season ->
                                        val selected = season.seasonNumber == state.selectedSeason
                                        FilterChip(
                                            selected = selected,
                                            onClick = { viewModel.selectSeason(season.seasonNumber) },
                                            label = { Text("Season ${season.seasonNumber}") },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = ApertureColors.AccentWhite,
                                                selectedLabelColor = ApertureColors.PureBlack,
                                                containerColor = ApertureColors.Charcoal,
                                                labelColor = ApertureColors.TextSecondary,
                                            ),
                                        )
                                    }
                                }

                                if (displayedEpisodes.isEmpty()) {
                                    Text(
                                        text = "No episodes matching \"$episodeSearchQuery\" in Season ${currentSeason.seasonNumber} (1–$epCount).",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ApertureColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    )
                                } else {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        items(
                                            items = displayedEpisodes,
                                            key = { epNum -> "s${currentSeason.seasonNumber}_e$epNum" },
                                        ) { epNum ->
                                            val epProgress = episodeProgressList.firstOrNull {
                                                it.season == currentSeason.seasonNumber && it.episode == epNum
                                            }
                                            val isSelected = state.selectedEpisode == epNum
                                            GlassPanel(
                                                shape = RoundedCornerShape(14.dp),
                                                backgroundColor = if (isSelected) ApertureColors.CharcoalElevated else ApertureColors.Charcoal,
                                                borderColor = if (isSelected) ApertureColors.AccentWhite else ApertureColors.GlassBorderSubtle,
                                                modifier = Modifier
                                                    .width(120.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .testTag("episode_card_$epNum")
                                                    .clickable { launchEpisode(epNum) },
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            text = "EP $epNum",
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = ApertureColors.TextPrimary,
                                                        )
                                                        Icon(
                                                            imageVector = Icons.Rounded.PlayArrow,
                                                            contentDescription = null,
                                                            tint = ApertureColors.TextSecondary,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                    val statusText = when {
                                                        epProgress == null -> "Not started"
                                                        epProgress.completed -> "Watched"
                                                        else -> "In progress"
                                                    }
                                                    Text(
                                                        text = statusText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = ApertureColors.TextTertiary,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Cast & Crew
                    if (uniqueCast.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Cast & Crew",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = ApertureColors.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    itemsIndexed(
                                        items = uniqueCast,
                                        key = { idx, member -> "cast_${idx}_${member.name.lowercase()}" },
                                    ) { _, member ->
                                        CastCard(member)
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.showSourcesSheet) {
                    ModalBottomSheet(
                        onDismissRequest = viewModel::dismissSourcesSheet,
                        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                        containerColor = ApertureColors.SurfaceDark,
                        contentColor = ApertureColors.TextPrimary,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = "Available Playback Sources",
                                style = MaterialTheme.typography.titleLarge,
                                color = ApertureColors.TextPrimary,
                            )
                            if (state.sourceError != null) {
                                Text(
                                    text = state.sourceError!!,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ApertureColors.ErrorRed,
                                )
                            }
                            state.providerResults.forEach { res ->
                                Text(
                                    text = res.providerName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ApertureColors.TextSecondary,
                                )
                                if (res.error != null && res.streams.isEmpty()) {
                                    Text(
                                        text = res.error,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = ApertureColors.TextTertiary,
                                    )
                                }
                                res.streams.forEach { stream ->
                                    GlassPanel(
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                viewModel.dismissSourcesSheet()
                                                viewModel.buildPayloadForStream(stream)?.let(onLaunchPlayer)
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column {
                                                Text(
                                                    text = "${stream.qualityLabel} • ${stream.format}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = ApertureColors.TextPrimary,
                                                )
                                                if (stream.codec.isNotBlank()) {
                                                    Text(
                                                        text = stream.codec,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = ApertureColors.TextTertiary,
                                                    )
                                                }
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "Play",
                                                tint = ApertureColors.AccentWhite,
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }
                }
                if (state.showDownloadSheet) {
                    DownloadOptionsSheet(
                        detail = detail,
                        state = state,
                        existingDownloads = subjectDownloads,
                        onDismiss = viewModel::dismissDownloadSheet,
                        onChangeSelection = { season, episode, dubId, audioLabel ->
                            viewModel.loadDownloadSources(
                                season = season,
                                episode = episode,
                                dubSubjectId = dubId,
                                audioLabel = audioLabel,
                            )
                        },
                        onConfirmDownload = { episodes, season, stream, audioLabel, subtitle ->
                            viewModel.startDownloads(
                                episodes = episodes,
                                season = season,
                                selectedStream = stream,
                                audioLabel = audioLabel,
                                selectedSubtitle = subtitle,
                            )
                        },
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
        )
    }
}

@Composable
private fun CastCard(member: CastMember) {
    Column(
        modifier = Modifier.width(86.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AsyncImage(
            model = member.avatarUrl,
            contentDescription = member.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(ApertureColors.Charcoal)
                .border(0.75.dp, ApertureColors.GlassBorderSubtle, CircleShape),
        )
        Text(
            text = member.name,
            style = MaterialTheme.typography.labelMedium,
            color = ApertureColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (member.character.isNotBlank()) {
            Text(
                text = member.character,
                style = MaterialTheme.typography.labelSmall,
                color = ApertureColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatRuntime(seconds: Int): String? {
    if (seconds <= 0) return null
    val mins = seconds / 60
    val hrs = mins / 60
    val remMins = mins % 60
    return if (hrs > 0) "${hrs}h ${remMins}m" else "${mins}m"
}

private fun deriveSearchQuery(title: String, detailPath: String): String {
    val cleanTitle = title.trim()
    if (cleanTitle.isNotEmpty() && !cleanTitle.equals("unknown", ignoreCase = true)) {
        return cleanTitle
    }
    val slug = detailPath
        .substringBefore('?')
        .substringBefore('#')
        .trim('/')
        .substringAfterLast('/')
        .trim()
    if (slug.isEmpty() || slug.equals("unknown", ignoreCase = true)) return ""

    val tokens = slug
        .replace('-', ' ')
        .replace('_', ' ')
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
    val withoutTrailingId = if (tokens.size >= 2 && tokens.last().length >= 5 && tokens.last().all { it.isDigit() }) {
        tokens.dropLast(1)
    } else {
        tokens
    }
    return withoutTrailingId.joinToString(" ").trim()
}

