package com.aperture.app.ui.screens.search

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.domain.model.MediaItem
import com.aperture.app.ui.components.AperturePosterCard
import com.aperture.app.ui.components.ErrorStateView
import com.aperture.app.ui.theme.ApertureColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onMediaClick: (MediaItem) -> Unit,
    externalQuery: String? = null,
    onExternalQueryConsumed: () -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    var sortMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(externalQuery) {
        val q = externalQuery?.trim()
        if (!q.isNullOrEmpty()) {
            keyboard?.hide()
            viewModel.searchWithQuery(q)
            onExternalQueryConsumed()
        }
    }

    val categories = listOf(
        MediaApiConfig.SubjectType.ALL,
        MediaApiConfig.SubjectType.MOVIES,
        MediaApiConfig.SubjectType.TV_SERIES,
        MediaApiConfig.SubjectType.ANIME,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ApertureColors.PureBlack)
            .statusBarsPadding(),
    ) {
        // Search Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = {
                    Text(
                        "Search movies, TV shows, anime...",
                        color = ApertureColors.TextTertiary,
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
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "Clear",
                                tint = ApertureColors.TextSecondary,
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboard?.hide()
                    viewModel.submitSearch()
                }),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ApertureColors.Charcoal,
                    unfocusedContainerColor = ApertureColors.Charcoal,
                    focusedBorderColor = ApertureColors.GlassBorder,
                    unfocusedBorderColor = ApertureColors.GlassBorderSubtle,
                    focusedTextColor = ApertureColors.TextPrimary,
                    unfocusedTextColor = ApertureColors.TextPrimary,
                ),
                modifier = Modifier.weight(1f),
            )

            Box {
                IconButton(
                    onClick = { sortMenuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ApertureColors.Charcoal)
                        .border(0.75.dp, ApertureColors.GlassBorderSubtle, RoundedCornerShape(14.dp)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sort,
                        contentDescription = "Sort",
                        tint = ApertureColors.TextPrimary,
                    )
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                    containerColor = ApertureColors.CharcoalElevated,
                ) {
                    SearchSortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    color = if (state.sortOption == option) {
                                        ApertureColors.AccentWhite
                                    } else {
                                        ApertureColors.TextSecondary
                                    },
                                )
                            },
                            onClick = {
                                sortMenuExpanded = false
                                viewModel.selectSort(option)
                            },
                        )
                    }
                }
            }
        }

        // Category Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(categories) { cat ->
                val selected = state.selectedCategory == cat
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectCategory(cat) },
                    label = { Text(cat.label) },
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
                )
            }
        }

        // Live Typeahead Suggestions
        if (state.typeaheadSuggestions.isNotEmpty() && state.query.isNotBlank()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.typeaheadSuggestions) { suggestion ->
                    SuggestionChip(text = suggestion) {
                        viewModel.onQueryChange(suggestion)
                        viewModel.submitSearch()
                    }
                }
            }
        }

        // Genre Filter Chips when results exist
        if (state.rawResults.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(viewModel.availableGenres) { genre ->
                    val selected = state.selectedGenre == genre
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.selectGenre(genre) },
                        label = { Text(genre, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ApertureColors.CharcoalElevated,
                            selectedLabelColor = ApertureColors.TextPrimary,
                            containerColor = Color.Transparent,
                            labelColor = ApertureColors.TextTertiary,
                        ),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        when {
            !state.hasSearched && state.query.isBlank() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (recentSearches.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Recent Searches",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ApertureColors.TextPrimary,
                                )
                                TextButton(onClick = viewModel::clearRecentSearches) {
                                    Text("Clear", color = ApertureColors.TextSecondary)
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                recentSearches.forEach { term ->
                                    SuggestionChip(text = term) {
                                        viewModel.onQueryChange(term)
                                        viewModel.submitSearch()
                                    }
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Trending Searches",
                            style = MaterialTheme.typography.titleMedium,
                            color = ApertureColors.TextPrimary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            viewModel.popularSuggestions.forEach { term ->
                                SuggestionChip(text = term) {
                                    viewModel.onQueryChange(term)
                                    viewModel.submitSearch()
                                }
                            }
                        }
                    }

                    if (state.trendingTitles.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "New & Popular",
                                style = MaterialTheme.typography.titleMedium,
                                color = ApertureColors.TextPrimary,
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                itemsIndexed(state.trendingTitles, key = { idx, item -> "${idx}_${item.id}" }) { _, item ->
                                    AperturePosterCard(
                                        item = item,
                                        onClick = { onMediaClick(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ApertureColors.AccentWhite)
                }
            }
            state.error != null && state.displayedResults.isEmpty() -> {
                ErrorStateView(
                    message = state.error ?: "Search failed",
                    onRetry = viewModel::submitSearch,
                )
            }
            state.displayedResults.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No results found for \"${state.query}\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ApertureColors.TextSecondary,
                    )
                }
            }
            else -> {
                val gridState = rememberLazyGridState()
                val shouldLoadMore by remember {
                    derivedStateOf {
                        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        lastVisible >= gridState.layoutInfo.totalItemsCount - 4
                    }
                }
                LaunchedEffect(shouldLoadMore) {
                    if (shouldLoadMore) viewModel.loadNextPage()
                }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 110.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(state.displayedResults, key = { idx, item -> "${idx}_${item.id}" }) { _, item ->
                        AperturePosterCard(
                            item = item,
                            onClick = { onMediaClick(item) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.isLoadingMore) {
                        item(span = { GridItemSpan(3) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = ApertureColors.AccentWhite,
                                    strokeWidth = 2.dp,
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
private fun SuggestionChip(text: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = ApertureColors.Charcoal,
        modifier = Modifier
            .border(0.75.dp, ApertureColors.GlassBorderSubtle, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = ApertureColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}
