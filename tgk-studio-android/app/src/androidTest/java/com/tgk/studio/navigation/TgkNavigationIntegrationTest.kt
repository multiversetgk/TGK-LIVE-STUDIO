package com.tgk.studio.navigation

import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tgk.studio.core.ui.theme.TgkTheme
import org.junit.Rule
import org.junit.Test

class TgkNavigationIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun navigatingFromHomeToLiveStudioDisplaysFoundationContract() {
        composeRule.setContent {
            TgkTheme {
                TgkStudioRoot(
                    windowWidthSizeClass = WindowWidthSizeClass.Expanded,
                    windowHeightSizeClass = WindowHeightSizeClass.Medium,
                    isLandscape = true,
                )
            }
        }

        composeRule.onNodeWithText("Production Workspace Directory").assertIsDisplayed()
        composeRule.onNodeWithText("Studio").performClick()
        composeRule.onNodeWithText("Live Studio Shell").assertIsDisplayed()
    }
}
