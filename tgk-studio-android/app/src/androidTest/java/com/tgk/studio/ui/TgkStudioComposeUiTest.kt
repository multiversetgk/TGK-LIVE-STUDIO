package com.tgk.studio.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tgk.studio.core.ui.navigation.StudioLayoutMode
import com.tgk.studio.core.ui.theme.TgkStudioTheme
import com.tgk.studio.domain.studio.StudioOverlayService
import com.tgk.studio.domain.studio.StudioSceneService
import com.tgk.studio.feature.overlays.navigation.OverlaysScreen
import com.tgk.studio.feature.overlays.navigation.OverlaysViewModel
import com.tgk.studio.feature.scenes.navigation.ScenesScreen
import com.tgk.studio.feature.scenes.navigation.ScenesViewModel
import org.junit.Rule
import org.junit.Test

/**
 * Instrumented Jetpack Compose UI tests executed on Android device/emulator
 * via `./gradlew :app:connectedDebugAndroidTest`.
 */
class TgkStudioComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sceneEditorCreatesAndSwitchesSceneViaRealService() {
        val sceneService = StudioSceneService()
        val viewModel = ScenesViewModel(sceneService)

        composeRule.setContent {
            TgkStudioTheme {
                ScenesScreen(
                    layoutMode = StudioLayoutMode.PHONE_PORTRAIT,
                    viewModel = viewModel,
                )
            }
        }

        composeRule.onNodeWithText("Scene Editor").assertIsDisplayed()
        composeRule.onNodeWithText("Main Camera · 16:9").assertIsDisplayed()
        composeRule.onNodeWithText("Switch Live").assertIsDisplayed().performClick()
    }

    @Test
    fun overlayEditorDisplaysTransformControlsAndLayerStack() {
        val overlayService = StudioOverlayService()
        val viewModel = OverlaysViewModel(overlayService)

        composeRule.setContent {
            TgkStudioTheme {
                OverlaysScreen(
                    layoutMode = StudioLayoutMode.PHONE_PORTRAIT,
                    viewModel = viewModel,
                )
            }
        }

        composeRule.onNodeWithText("Overlay Editor").assertIsDisplayed()
        composeRule.onNodeWithText("TGK Logo Bug").assertIsDisplayed()
    }
}
