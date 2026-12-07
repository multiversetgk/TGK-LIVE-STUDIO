package com.tgk.studio.feature.multistream.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.feature.multistream.MultistreamScreen

fun NavGraphBuilder.multistreamScreen(layoutMode: StudioLayoutMode) {
    composable<TgkRoute.Multistream> {
        MultistreamScreen(layoutMode = layoutMode)
    }
}
