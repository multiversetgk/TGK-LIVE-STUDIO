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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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

            var showSetup by rememberSaveable { mutableStateOf(state.issues.values.any { it != null }) }
            TextButton(onClick = { showSetup = !showSetup }) {
                Text(if (showSetup) "Login setup band karo" else "Login setup / guide (Client ID)", color = TgkPalette.NeonCyan)
            }
            if (showSetup) {
                val saved = remember { viewModel.savedClientIds() }
                var ytId by rememberSaveable { mutableStateOf(saved.first) }
                var fbId by rememberSaveable { mutableStateOf(saved.second) }
                Text(
                    "Pehli baar setup: Google Cloud ka Android OAuth Client ID aur Meta ka App ID yahan paste karo " +
                        "(ye secret nahi, public IDs hain).",
                    style = MaterialTheme.typography.labelSmall,
                    color = TgkPalette.TextSecondary,
                )
                OutlinedTextField(
                    value = ytId,
                    onValueChange = { ytId = it },
                    label = { Text("YouTube/Google Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fbId,
                    onValueChange = { fbId = it },
                    label = { Text("Facebook App ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { viewModel.saveClientIds(ytId, fbId) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save IDs") }
                Text(
                    "Save ke baad app poori band karke dobara kholo, tab login chalega.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TgkPalette.TextSecondary,
                )
                LoginSetupGuide()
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

private const val DEBUG_SHA1 = "4D:C5:0B:1D:96:78:C2:1C:CC:2F:53:49:0D:15:51:C0:0A:68:50:17"
private const val DEBUG_FB_KEY_HASH = "TcULHZZ4whzML1NJDRVRwApoUBc="

/** Step by step Google Cloud / Meta setup with copy buttons for the values those consoles ask for. */
@Composable
private fun LoginSetupGuide() {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val pkg = androidx.compose.ui.platform.LocalContext.current.packageName

    @Composable
    fun CopyRow(label: String, value: String) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = TgkPalette.TextSecondary)
                Text(value, style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextPrimary)
            }
            TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(value)) }) { Text("Copy") }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Google / YouTube login kaise banaye", style = MaterialTheme.typography.titleSmall, color = TgkPalette.NeonCyan)
        Text(
            "1. console.cloud.google.com par project banao, \"YouTube Data API v3\" Enable karo.\n" +
                "2. OAuth consent screen: External chuno, apna Gmail \"Test users\" me add karo.\n" +
                "3. Credentials > Create OAuth client ID > Android. Neeche ka package aur SHA-1 daalo.\n" +
                "4. Us client ke \"Advanced settings\" me \"Enable custom URI scheme\" ON karo (Google naye Android clients me ye band rakhta hai, bina iske login fail hoga).\n" +
                "5. Jo Client ID mile use upar paste karke Save IDs dabao.",
            style = MaterialTheme.typography.bodySmall,
            color = TgkPalette.TextSecondary,
        )
        CopyRow("Package name", pkg)
        CopyRow("SHA-1 (is test APK ka)", DEBUG_SHA1)

        Text("Facebook login kaise banaye", style = MaterialTheme.typography.titleSmall, color = TgkPalette.NeonCyan)
        Text(
            "1. developers.facebook.com par app banao, \"Facebook Login\" add karo.\n" +
                "2. Settings > Basic > Add Platform > Android: package aur Key Hash daalo.\n" +
                "3. App ID upar paste karo. Development mode me sirf app ke admin/tester login kar sakte hain; " +
                "Page par live ke liye baad me Meta ka app review lagta hai.",
            style = MaterialTheme.typography.bodySmall,
            color = TgkPalette.TextSecondary,
        )
        CopyRow("Key Hash (is test APK ka)", DEBUG_FB_KEY_HASH)
    }
}
