package com.tgk.studio.feature.audio.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.feature.audio.AudioStudioScreen

fun NavGraphBuilder.audioScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Audio> {
        AudioStudioScreen(layoutMode = layoutMode)
    }
}
