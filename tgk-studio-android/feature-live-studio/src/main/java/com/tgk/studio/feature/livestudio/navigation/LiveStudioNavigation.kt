package com.tgk.studio.feature.livestudio.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.feature.livestudio.BroadcastPrepWizardScreen
import com.tgk.studio.feature.livestudio.GamingScreencastScreen
import com.tgk.studio.feature.livestudio.LiveStudioScreen
import com.tgk.studio.feature.livestudio.StreamSetupScreen
import com.tgk.studio.feature.livestudio.StreamEndedScreen

fun NavGraphBuilder.livePreparationScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    composable<TgkRoute.LivePreparation> {
        BroadcastPrepWizardScreen(
            layoutMode = layoutMode,
            onNavigate = onNavigate,
        )
    }
}

fun NavGraphBuilder.streamSetupScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    composable<TgkRoute.StreamSetup> {
        StreamSetupScreen(onNavigate = onNavigate)
    }
}

fun NavGraphBuilder.streamEndedScreen(onNavigate: (TgkRoute) -> Unit) {
    composable<TgkRoute.StreamEnded> {
        StreamEndedScreen(onNavigate = onNavigate)
    }
}

fun NavGraphBuilder.liveStudioScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    composable<TgkRoute.LiveStudio> {
        LiveStudioScreen(
            layoutMode = layoutMode,
            onNavigate = onNavigate,
        )
    }
}

fun NavGraphBuilder.gamingScreencastScreen(
    layoutMode: StudioLayoutMode,
    onNavigate: (TgkRoute) -> Unit,
) {
    composable<TgkRoute.GamingScreencast> {
        GamingScreencastScreen(
            layoutMode = layoutMode,
            onNavigate = onNavigate,
        )
    }
}
