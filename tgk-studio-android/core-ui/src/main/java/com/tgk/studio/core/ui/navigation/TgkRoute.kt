package com.tgk.studio.core.ui.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe Jetpack Compose Navigation route hierarchy for all 11 TGK STUDIO feature modules.
 * Hosted in :core-ui so feature modules navigate via callbacks without cross-feature dependencies.
 */
@Serializable
sealed interface TgkRoute {
    // 5 Primary Bottom/Rail Navigation Destinations: HOME, LIVE, STUDIO, MEDIA, PROFILE
    @Serializable data object Home : TgkRoute
    @Serializable data object LivePreparation : TgkRoute
    @Serializable data object StudioHub : TgkRoute
    @Serializable data object Recordings : TgkRoute // MEDIA tab
    @Serializable data object Profile : TgkRoute

    // Dedicated Studio & Broadcast Feature Destinations
    @Serializable data object LiveStudio : TgkRoute
    @Serializable data object StreamSetup : TgkRoute
    @Serializable data object StreamEnded : TgkRoute
    @Serializable data object GamingScreencast : TgkRoute
    @Serializable data object Multistream : TgkRoute
    @Serializable data object Audio : TgkRoute
    @Serializable data object Video : TgkRoute
    @Serializable data object Scenes : TgkRoute
    @Serializable data object Overlays : TgkRoute
    @Serializable data object Chat : TgkRoute
    @Serializable data object Analytics : TgkRoute
    @Serializable data object CreatorHub : TgkRoute
    @Serializable data object Settings : TgkRoute
}

enum class StudioLayoutMode {
    PHONE_PORTRAIT,
    PHONE_LANDSCAPE,
    TABLET_PORTRAIT,
    TABLET_LANDSCAPE,
}
