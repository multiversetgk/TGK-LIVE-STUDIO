package com.tgk.studio.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tgk.studio.domain.onboarding.FirstTimeStep
import com.tgk.studio.domain.onboarding.RememberedOnboardingPreferences
import com.tgk.studio.domain.onboarding.SmartFirstTimeExperienceEngine
import com.tgk.studio.domain.ux.StudioExperienceMode

/**
 * Native Jetpack Compose 10-step Smart First-Time Experience flow.
 * Keeps beginners focused on simple choices with Skip, Help, Tooltips,
 * Remembered Preferences, and always-available Pro Mode toggle.
 */
@Composable
fun FirstTimeOnboardingScreen(
    preferences: RememberedOnboardingPreferences,
    onPreferencesChange: (RememberedOnboardingPreferences) -> Unit,
    onSkip: () -> Unit,
    onComplete: (RememberedOnboardingPreferences) -> Unit,
    onToggleProMode: (StudioExperienceMode) -> Unit,
) {
    var step by remember { mutableStateOf(FirstTimeStep.WELCOME) }
    var showTooltip by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = "Step ${step.stepNumber} of ${FirstTimeStep.entries.size} · ${step.shortLabel}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { showHelpDialog = !showHelpDialog }) {
                    Text(text = "Help")
                }
                TextButton(
                    onClick = {
                        val nextMode = if (preferences.experienceMode == StudioExperienceMode.EASY) {
                            StudioExperienceMode.PRO
                        } else {
                            StudioExperienceMode.EASY
                        }
                        onToggleProMode(nextMode)
                    },
                ) {
                    Text(text = if (preferences.experienceMode == StudioExperienceMode.PRO) "Pro Mode" else "Switch to Pro")
                }
                TextButton(onClick = onSkip) {
                    Text(text = "Skip")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = step.title)
                Text(text = step.simpleExplanation)

                TextButton(onClick = { showTooltip = !showTooltip }) {
                    Text(text = if (showTooltip) "Hide Tip" else "Why this matters?")
                }
                if (showTooltip) {
                    Text(text = step.tooltipHint)
                }

                if (step == FirstTimeStep.PRIVATE_TEST_STREAM) {
                    val yt = SmartFirstTimeExperienceEngine.evaluatePlatformTestStreamSupport("YOUTUBE")
                    val fb = SmartFirstTimeExperienceEngine.evaluatePlatformTestStreamSupport("FACEBOOK_LIVE")
                    Text(text = "${yt.platformName}: ${yt.honestExplanation}")
                    Text(text = "${fb.platformName}: ${fb.honestExplanation}")
                }
            }
        }

        if (showHelpDialog) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = "Quick Beginner Help")
                    Text(text = "• Camera Live streams your front or back camera.")
                    Text(text = "• Screen Live shares games/apps with a 1-tap Privacy Screen.")
                    Text(text = "• You can switch to Pro Mode anytime for manual bitrate, FPS, and multi-stream controls.")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (step.stepNumber > 1) {
                OutlinedButton(
                    onClick = {
                        showTooltip = false
                        step = SmartFirstTimeExperienceEngine.previousStep(step)
                    },
                ) {
                    Text(text = "Back")
                }
            }
            if (step.stepNumber < FirstTimeStep.entries.size) {
                Button(
                    onClick = {
                        showTooltip = false
                        step = SmartFirstTimeExperienceEngine.nextStep(step)
                    },
                ) {
                    Text(text = "Continue")
                }
            } else {
                Button(
                    onClick = {
                        val saved = preferences.copy(hasCompletedOnboarding = true, wasSkipped = false)
                        onPreferencesChange(saved)
                        onComplete(saved)
                    },
                ) {
                    Text(text = "Finish & Open Studio")
                }
            }
        }
    }
}
