package com.tgk.studio.feature.livestudio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.streaming.VideoSourceKind

/**
 * First thing the LIVE tab shows (Prism style): a full-screen preview, the Screen / Camera mode pill and one big
 * "Ready" button. Everything else (channels, title, quality, ...) lives on the preparation page behind "Ready".
 */
@Composable
internal fun LiveLauncher(
    state: LiveStudioUiState,
    viewModel: LiveStudioViewModel,
    onReady: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val source = state.controls.selectedVideoSource
    val isCamera = source != VideoSourceKind.SCREEN_CAPTURE

    // Camera mode shows the real camera right away; screen mode must not trigger the capture permission yet.
    LaunchedEffect(isCamera) {
        if (isCamera && !state.isMasterRunning) viewModel.startPreview()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (isCamera) {
            Box(
                modifier = Modifier
                    .fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                    ScenePreviewSurface(
                        previewId = "landscape",
                        controller = viewModel.previewController,
                        sceneRunning = state.isMasterRunning,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFF14161F), Color(0xFF08090D)))),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 36.dp),
                ) {
                    Text(
                        TgkI18n.t("Screen live", "Screen live"),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Prism.TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        TgkI18n.t(
                            "Go live with your game or whole screen. Tap Ready to pick the game, channels and quality.",
                            "Apna game ya poori screen live karo. Ready dabao: game, channels aur quality wahan chunna.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Prism.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Top bar: menu, flip camera, profile
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RoundIconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.MoreHoriz, contentDescription = "Settings", tint = Color.White)
                }
                if (isCamera) {
                    RoundIconButton(onClick = viewModel::flipCameraFacing) {
                        Icon(Icons.Filled.FlipCameraAndroid, contentDescription = "Flip camera", tint = Color.White)
                    }
                }
            }
            RoundIconButton(onClick = onOpenProfile) {
                Icon(Icons.Filled.AccountCircle, contentDescription = "Profile", tint = Color.White)
            }
        }

        // Bottom: Screen | Camera pill + Ready
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ModePill(
                isCamera = isCamera,
                onScreen = { viewModel.selectLauncherSource(VideoSourceKind.SCREEN_CAPTURE) },
                onCamera = {
                    viewModel.selectLauncherSource(
                        if (viewModel.preferredCameraBack()) VideoSourceKind.CAMERA_BACK else VideoSourceKind.CAMERA_FRONT,
                    )
                },
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onReady,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                modifier = Modifier
                    .width(220.dp)
                    .height(56.dp),
            ) {
                Text(
                    TgkI18n.t("Ready", "Ready"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun RoundIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color(0x66000000))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun ModePill(isCamera: Boolean, onScreen: () -> Unit, onCamera: () -> Unit) {
    Surface(shape = RoundedCornerShape(50), color = Color(0x99262626)) {
        Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            ModeItem(TgkI18n.t("Screen", "Screen"), selected = !isCamera, onClick = onScreen)
            ModeItem(TgkI18n.t("Camera", "Camera"), selected = isCamera, onClick = onCamera)
        }
    }
}

@Composable
private fun ModeItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Color.Black else Color(0xFFD0D0D0),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
