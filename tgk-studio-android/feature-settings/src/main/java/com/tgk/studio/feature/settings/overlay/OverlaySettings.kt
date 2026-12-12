package com.tgk.studio.feature.settings.overlay

import kotlinx.coroutines.flow.StateFlow

enum class OverlayPanelSize(val label: String, val widthDp: Int) {
    SMALL("Small", 240),
    MEDIUM("Medium", 292),
    LARGE("Large", 340),
}

/** Tabs of the floating ScreenCast panel the user may hide (Controls is always shown). */
enum class OverlayTab(val label: String) {
    AUDIO("Audio"),
    SCENES("Scenes"),
    CHAT("Chat"),
    OVERLAYS("Overlays"),
    STATS("Stats"),
}

/** User-tunable look & behaviour of the floating screen-cast overlay. */
data class OverlayPrefs(
    /** Show the floating panel over other apps while any output is live. */
    val enabledDuringLive: Boolean = true,
    val opacityPercent: Int = 95,
    val size: OverlayPanelSize = OverlayPanelSize.MEDIUM,
    val hiddenTabs: Set<OverlayTab> = emptySet(),
    /** Privacy screen turns itself off after this many seconds; 0 = stays until switched off manually. */
    val privacyAutoOffSec: Int = 0,
) {
    companion object {
        const val MIN_OPACITY = 40
        const val MAX_OPACITY = 100
        val AUTO_OFF_CHOICES_SEC = listOf(0, 5, 30, 60, 300, 600)
    }
}

/** Implemented in the app module (persists to disk); read by the overlay window and the Settings screen. */
interface OverlaySettingsGateway {
    val prefs: StateFlow<OverlayPrefs>
    fun update(transform: (OverlayPrefs) -> OverlayPrefs)
}
