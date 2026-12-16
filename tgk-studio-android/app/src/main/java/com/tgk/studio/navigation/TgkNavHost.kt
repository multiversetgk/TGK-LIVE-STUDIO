package com.tgk.studio.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.ViewQuilt
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.tgk.studio.core.ui.layout.StudioNavItem
import com.tgk.studio.core.ui.layout.TgkAdaptiveScaffold
import com.tgk.studio.core.ui.layout.resolveStudioLayoutMode
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.feature.analytics.navigation.analyticsScreen
import com.tgk.studio.feature.audio.navigation.audioScreen
import com.tgk.studio.feature.chat.navigation.chatScreen
import com.tgk.studio.feature.home.navigation.creatorHubScreen
import com.tgk.studio.feature.home.navigation.homeScreen
import com.tgk.studio.feature.home.navigation.studioHubScreen
import com.tgk.studio.feature.livestudio.navigation.gamingScreencastScreen
import com.tgk.studio.feature.livestudio.navigation.livePreparationScreen
import com.tgk.studio.feature.livestudio.navigation.liveStudioScreen
import com.tgk.studio.feature.livestudio.navigation.streamSetupScreen
import com.tgk.studio.feature.livestudio.navigation.streamEndedScreen
import com.tgk.studio.feature.multistream.navigation.multistreamScreen
import com.tgk.studio.feature.overlays.navigation.overlaysScreen
import com.tgk.studio.feature.recordings.navigation.recordingsScreen
import com.tgk.studio.feature.scenes.navigation.scenesScreen
import com.tgk.studio.feature.settings.navigation.settingsScreen
import com.tgk.studio.feature.video.navigation.videoScreen

/**
 * Primary 5-tab TGK STUDIO navigation architecture:
 * HOME | LIVE | STUDIO | MEDIA | PROFILE
 * Secondary studio sub-tools remain accessible in the expanded tablet drawer and inside STUDIO/PROFILE hubs.
 */
private val StudioNavigationItems = listOf(
    StudioNavItem(TgkRoute.Home, "HOME", Icons.Outlined.Home, isPrimaryBar = true),
    StudioNavItem(TgkRoute.LivePreparation, "LIVE", Icons.Outlined.Videocam, isPrimaryBar = true),
    StudioNavItem(TgkRoute.StudioHub, "STUDIO", Icons.Outlined.Tune, isPrimaryBar = true),
    StudioNavItem(TgkRoute.Recordings, "MEDIA", Icons.Outlined.Movie, isPrimaryBar = true),
    StudioNavItem(TgkRoute.Profile, "PROFILE", Icons.Outlined.Person, isPrimaryBar = true),
    // Direct studio tool shortcuts for expanded tablet permanent drawer
    StudioNavItem(TgkRoute.LiveStudio, "Live Console", Icons.Outlined.Videocam),
    StudioNavItem(TgkRoute.GamingScreencast, "Gaming Screencast", Icons.Outlined.Videocam),
    StudioNavItem(TgkRoute.Multistream, "Multi-Stream", Icons.Outlined.Hub),
    StudioNavItem(TgkRoute.Audio, "Audio Studio", Icons.Outlined.GraphicEq),
    StudioNavItem(TgkRoute.Video, "Video Studio", Icons.Outlined.CameraAlt),
    StudioNavItem(TgkRoute.Scenes, "Scene Editor", Icons.Outlined.ViewQuilt),
    StudioNavItem(TgkRoute.Overlays, "Overlay Editor", Icons.Outlined.Layers),
    StudioNavItem(TgkRoute.Chat, "Chat Studio", Icons.Outlined.Forum),
    StudioNavItem(TgkRoute.Analytics, "Analytics", Icons.Outlined.Analytics),
    StudioNavItem(TgkRoute.CreatorHub, "Creator Hub", Icons.Outlined.AutoAwesome),
    StudioNavItem(TgkRoute.Settings, "Settings", Icons.Outlined.Settings),
)

private fun resolvePrimaryTabRoute(route: TgkRoute): TgkRoute = when (route) {
    TgkRoute.Home -> TgkRoute.Home
    TgkRoute.LivePreparation, TgkRoute.StreamSetup, TgkRoute.StreamEnded, TgkRoute.LiveStudio, TgkRoute.GamingScreencast -> TgkRoute.LivePreparation
    TgkRoute.StudioHub,
    TgkRoute.Multistream,
    TgkRoute.Audio,
    TgkRoute.Video,
    TgkRoute.Scenes,
    TgkRoute.Overlays,
    TgkRoute.Chat,
    -> TgkRoute.StudioHub
    TgkRoute.Recordings -> TgkRoute.Recordings
    TgkRoute.Profile,
    TgkRoute.Analytics,
    TgkRoute.CreatorHub,
    TgkRoute.Settings,
    -> TgkRoute.Profile
}

@Composable
fun TgkStudioRoot(
    windowWidthSizeClass: WindowWidthSizeClass,
    windowHeightSizeClass: WindowHeightSizeClass,
    isLandscape: Boolean,
    navController: NavHostController = rememberNavController(),
) {
    val layoutMode = resolveStudioLayoutMode(
        widthSizeClass = windowWidthSizeClass,
        heightSizeClass = windowHeightSizeClass,
        isLandscape = isLandscape,
    )
    var currentRoute by remember { mutableStateOf<TgkRoute>(TgkRoute.Home) }

    val navigateTo: (TgkRoute) -> Unit = { target ->
        currentRoute = target
        navController.navigate(target) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val highlightedRoute = if (layoutMode == StudioLayoutMode.TABLET_LANDSCAPE) {
        currentRoute
    } else {
        resolvePrimaryTabRoute(currentRoute)
    }

    TgkAdaptiveScaffold(
        layoutMode = layoutMode,
        navItems = StudioNavigationItems,
        currentRoute = highlightedRoute,
        onSelectRoute = navigateTo,
    ) { activeLayoutMode ->
        TgkNavHost(
            navController = navController,
            layoutMode = activeLayoutMode,
            onNavigate = navigateTo,
        )
    }
}

@Composable
fun TgkNavHost(
    navController: NavHostController,
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = TgkRoute.Home,
    ) {
        homeScreen(layoutMode = layoutMode, onNavigate = onNavigate)
        livePreparationScreen(layoutMode = layoutMode, onNavigate = onNavigate)
        streamSetupScreen(layoutMode = layoutMode, onNavigate = onNavigate)
        streamEndedScreen(onNavigate = onNavigate)
        liveStudioScreen(layoutMode = layoutMode, onNavigate = onNavigate)
        gamingScreencastScreen(layoutMode = layoutMode, onNavigate = onNavigate)
        studioHubScreen(layoutMode = layoutMode, onNavigate = onNavigate)
        multistreamScreen(layoutMode = layoutMode)
        audioScreen(layoutMode = layoutMode)
        videoScreen(layoutMode = layoutMode)
        scenesScreen(layoutMode = layoutMode)
        overlaysScreen(layoutMode = layoutMode)
        chatScreen(layoutMode = layoutMode)
        recordingsScreen(layoutMode = layoutMode)
        analyticsScreen(layoutMode = layoutMode)
        creatorHubScreen(layoutMode = layoutMode, onNavigate = onNavigate)
        settingsScreen(layoutMode = layoutMode, onNavigate = onNavigate)
    }
}
