package com.aperture.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.aperture.app.data.cloud.AccountSessionState
import com.aperture.app.data.remote.MediaApiConfig
import com.aperture.app.ui.components.GlassPanel
import com.aperture.app.ui.components.ProfileAvatar
import com.aperture.app.ui.screens.details.DetailsScreen
import com.aperture.app.ui.screens.home.HomeScreen
import com.aperture.app.ui.screens.library.LibraryScreen
import com.aperture.app.ui.screens.player.PlayerScreen
import com.aperture.app.ui.screens.search.SearchScreen
import com.aperture.app.ui.screens.settings.SettingsScreen
import com.aperture.app.ui.theme.ApertureColors

enum class TopDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    HOME("home", "Home", Icons.Rounded.Home),
    SEARCH("search", "Search", Icons.Rounded.Search),
    LIBRARY("library", "Saved", Icons.Rounded.Bookmark),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings),
}

@Composable
fun ApertureNavHost(
    playbackSessionHolder: PlaybackSessionHolder,
    accountSession: AccountSessionState = AccountSessionState(),
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showBottomBar = TopDestination.entries.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }
    var pendingSearchQuery by remember { mutableStateOf<String?>(null) }

    fun navigateToTopDestination(dest: TopDestination) {
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateToDetails(id: String, detailPath: String, title: String = "") {
        val safeId = id.ifBlank { "unknown" }
        val encodedSlug = android.net.Uri.encode(detailPath)
        val encodedTitle = android.net.Uri.encode(title)
        navController.navigate("details/$safeId?slug=$encodedSlug&title=$encodedTitle")
    }

    Scaffold(
        containerColor = ApertureColors.PureBlack,
        bottomBar = {
            if (showBottomBar) {
                ApertureGlassNavigationBar(
                    selectedRoute = currentDestination?.route,
                    accountSession = accountSession,
                    onSelect = ::navigateToTopDestination,
                )
            }
        },
    ) { _ ->
        NavHost(
            navController = navController,
            startDestination = TopDestination.HOME.route,
            modifier = Modifier
                .fillMaxSize()
                .background(ApertureColors.PureBlack),
        ) {
            composable(TopDestination.HOME.route) {
                HomeScreen(
                    tabId = MediaApiConfig.TabId.ALL,
                    sectionTitle = "Home",
                    onMediaClick = { item -> navigateToDetails(item.id, item.detailPath, item.title) },
                    onResumeClick = { entry -> navigateToDetails(entry.subjectId, entry.detailPath, entry.title) },
                    onSearchClick = { navigateToTopDestination(TopDestination.SEARCH) },
                )
            }
            composable(TopDestination.SEARCH.route) {
                SearchScreen(
                    onMediaClick = { item -> navigateToDetails(item.id, item.detailPath, item.title) },
                    externalQuery = pendingSearchQuery,
                    onExternalQueryConsumed = { pendingSearchQuery = null },
                )
            }
            composable(TopDestination.LIBRARY.route) {
                LibraryScreen(
                    onMediaClick = { item -> navigateToDetails(item.id, item.detailPath, item.title) },
                    onResumeClick = { entry -> navigateToDetails(entry.subjectId, entry.detailPath, entry.title) },
                    onPlayDownload = { payload ->
                        playbackSessionHolder.currentPayload = payload
                        navController.navigate("player")
                    },
                )
            }
            composable(TopDestination.SETTINGS.route) {
                SettingsScreen()
            }
            composable(
                route = "details/{subjectId}?slug={slug}&title={title}",
                arguments = listOf(
                    navArgument("subjectId") { type = NavType.StringType },
                    navArgument("slug") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("title") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) {
                DetailsScreen(
                    onBack = { navController.popBackStack() },
                    onLaunchPlayer = { payload ->
                        playbackSessionHolder.currentPayload = payload
                        navController.navigate("player")
                    },
                    onFallbackToSearch = { query ->
                        pendingSearchQuery = query
                        if (navController.currentDestination?.route?.startsWith("details/") == true) {
                            navController.popBackStack()
                        }
                        navigateToTopDestination(TopDestination.SEARCH)
                    },
                )
            }
            composable("player") {
                val payload = playbackSessionHolder.currentPayload
                if (payload != null) {
                    PlayerScreen(
                        payload = payload,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ApertureGlassNavigationBar(
    selectedRoute: String?,
    accountSession: AccountSessionState,
    onSelect: (TopDestination) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        GlassPanel(
            shape = RoundedCornerShape(24.dp),
            backgroundColor = Color(0xE00C0C0E),
            borderColor = ApertureColors.GlassBorder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopDestination.entries.forEach { dest ->
                    val selected = selectedRoute == dest.route
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) ApertureColors.CharcoalElevated else Color.Transparent
                            )
                            .then(
                                if (selected) {
                                    Modifier.border(
                                        0.5.dp,
                                        ApertureColors.GlassBorderSubtle,
                                        RoundedCornerShape(16.dp),
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelect(dest) },
                            )
                            .testTag("nav_${dest.route}")
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (dest == TopDestination.SETTINGS && accountSession.signedIn) {
                            ProfileAvatar(
                                avatarData = accountSession.effectiveAvatar,
                                name = accountSession.effectiveDisplayName,
                                accentColorHex = accountSession.effectiveAccentHex,
                                size = 23.dp,
                                showBorder = selected,
                                contentDescriptionText = "Profile and Settings",
                            )
                        } else {
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.label,
                                tint = if (selected) ApertureColors.AccentWhite else ApertureColors.TextTertiary,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Text(
                            text = if (dest == TopDestination.SETTINGS && accountSession.signedIn) {
                                accountSession.effectiveDisplayName.substringBefore(' ').take(10)
                            } else {
                                dest.label
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) ApertureColors.AccentWhite else ApertureColors.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
