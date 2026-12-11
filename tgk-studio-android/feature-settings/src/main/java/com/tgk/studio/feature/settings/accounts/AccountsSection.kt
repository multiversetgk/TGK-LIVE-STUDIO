package com.tgk.studio.feature.settings.accounts

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgk.studio.core.ui.theme.TgkPalette

/** Connect / disconnect YouTube channels and Facebook Pages. */
@Composable
fun AccountsSection(viewModel: AccountsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pendingPlatform by rememberSaveable { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val platform = pendingPlatform?.let { runCatching { LoginPlatform.valueOf(it) }.getOrNull() }
        pendingPlatform = null
        if (platform != null) viewModel.onLoginResult(platform, result.data)
    }

    fun connect(platform: LoginPlatform) {
        val intent = viewModel.loginIntent(platform) ?: return
        pendingPlatform = platform.name
        launcher.launch(intent)
    }

    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Connected Accounts", style = MaterialTheme.typography.titleSmall, color = TgkPalette.NeonCyan)
            Text(
                "YouTube channel ya Facebook Page se login karo taaki seedha Go Live ho sake.",
                style = MaterialTheme.typography.bodySmall,
                color = TgkPalette.TextSecondary,
            )

            LoginPlatform.entries.forEach { platform ->
                val issue = state.issues[platform]
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Button(
                        onClick = { connect(platform) },
                        enabled = issue == null && !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Connect ${platform.label}") }
                    if (issue != null) {
                        Text(issue, style = MaterialTheme.typography.labelSmall, color = TgkPalette.SignalWarning)
                    }
                }
            }

            state.notice?.let { message ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        message,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.noticeIsError) TgkPalette.SignalCritical else TgkPalette.SignalNominal,
                    )
                    TextButton(onClick = viewModel::dismissNotice) { Text("OK") }
                }
            }

            if (state.busy || state.loading) {
                Text("Please wait…", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextMuted)
            } else if (state.accounts.isEmpty()) {
                Text("Abhi koi account connected nahi hai.", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextMuted)
            }

            state.accounts.forEach { account ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${account.platform.label}: ${account.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TgkPalette.TextPrimary,
                        )
                        Text(
                            listOf(account.statusLabel, account.detail).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (account.needsAttention) TgkPalette.SignalWarning else TgkPalette.TextSecondary,
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.disconnect(account) },
                        enabled = !state.busy,
                    ) { Text("Disconnect") }
                }
            }
        }
    }
}
