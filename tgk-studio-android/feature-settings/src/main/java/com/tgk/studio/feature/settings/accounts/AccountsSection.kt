package com.tgk.studio.feature.settings.accounts

import com.tgk.studio.core.i18n.TgkI18n
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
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

/** Login rows (Prism style): one tap on Google or Facebook, connected channels/pages listed under each. */
@Composable
fun AccountsSection(viewModel: AccountsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pendingPlatform by rememberSaveable { mutableStateOf<String?>(null) }
    var showSetup by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val platform = pendingPlatform?.let { runCatching { LoginPlatform.valueOf(it) }.getOrNull() }
        pendingPlatform = null
        if (platform != null) viewModel.onLoginResult(platform, result.data)
    }

    fun connect(platform: LoginPlatform) {
        val issue = state.issues[platform]
        if (issue != null) {
            // First time: open the setup guide instead of a dead (disabled) button.
            showSetup = true
            viewModel.reportIssue(issue)
            return
        }
        val intent = viewModel.loginIntent(platform) ?: return
        pendingPlatform = platform.name
        launcher.launch(intent)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ProfileHeader(state.accounts)

        SectionLabel("LOGIN")
        LoginPlatform.entries.forEach { platform ->
            val mine = state.accounts.filter { it.platform == platform }
            PlatformLoginCard(
                platform = platform,
                accounts = mine,
                busy = state.busy,
                onConnect = { connect(platform) },
                onDisconnect = viewModel::disconnect,
            )
        }

        state.notice?.let { message ->
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, if (state.noticeIsError) TgkPalette.SignalCritical else TgkPalette.SignalNominal),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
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
        }
        if (state.busy) {
            Text("Please wait…", style = MaterialTheme.typography.bodySmall, color = TgkPalette.TextMuted)
        }

        TextButton(onClick = { showSetup = !showSetup }) {
            Text(
                if (showSetup) TgkI18n.t("Close login setup", "Login setup band karo") else "Login setup (pehli baar: Client ID)",
                color = TgkPalette.NeonCyan,
            )
        }
        if (showSetup) {
            Surface(
                color = TgkPalette.SurfacePanel,
                border = BorderStroke(1.dp, TgkPalette.BorderHairline),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val saved = remember { viewModel.savedClientIds() }
                    var ytId by rememberSaveable { mutableStateOf(saved.first) }
                    var fbId by rememberSaveable { mutableStateOf(saved.second) }
                    Text(
                        TgkI18n.t("Paste the Google Cloud Android OAuth Client ID and the Meta App ID here (these are public IDs, not secrets). ", "Google Cloud ka Android OAuth Client ID aur Meta ka App ID yahan paste karo (ye public IDs hain, secret nahi). ") +
                            TgkI18n.t("Login works as soon as you save; no app restart needed.", "Save karte hi login chalu, app restart ki zaroorat nahi."),
                        style = MaterialTheme.typography.labelSmall,
                        color = TgkPalette.TextSecondary,
                    )
                    OutlinedTextField(
                        value = ytId,
                        onValueChange = { ytId = it },
                        label = { Text("Google / YouTube Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = fbId,
                        onValueChange = { fbId = it },
                        label = { Text("Facebook App ID (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.saveClientIds(ytId, fbId) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(TgkI18n.t("Save", "Save karo")) }
                    LoginSetupGuide()
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = TgkPalette.TextMuted,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun Badge(letter: String, color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(44.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, color = androidx.compose.ui.graphics.Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
}

/** Top card: who is logged in (or a hint to log in), like the profile row in Prism. */
@Composable
private fun ProfileHeader(accounts: List<ConnectedAccountUi>) {
    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val first = accounts.firstOrNull()
            Badge(first?.name?.firstOrNull()?.uppercase() ?: "T", TgkPalette.ElectricBlue)
            Column(Modifier.weight(1f)) {
                Text(
                    first?.name ?: "TGK Studio",
                    style = MaterialTheme.typography.titleMedium,
                    color = TgkPalette.TextPrimary,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                )
                Text(
                    if (accounts.isEmpty()) TgkI18n.t("Log in and go live directly; no stream key needed.", "Login karo aur seedha live jao, stream key ki zaroorat nahi.")
                    else TgkI18n.t("${accounts.size} channel/page connected, go live from the Live tab.", "${accounts.size} channel/page connected, Live tab se Go Live karo."),
                    style = MaterialTheme.typography.bodySmall,
                    color = TgkPalette.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun PlatformLoginCard(
    platform: LoginPlatform,
    accounts: List<ConnectedAccountUi>,
    busy: Boolean,
    onConnect: () -> Unit,
    onDisconnect: (ConnectedAccountUi) -> Unit,
) {
    val isYt = platform == LoginPlatform.YOUTUBE
    Surface(
        color = TgkPalette.SurfacePanel,
        border = BorderStroke(1.dp, TgkPalette.BorderHairline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Badge(if (isYt) "G" else "f", if (isYt) androidx.compose.ui.graphics.Color(0xFFE53935) else androidx.compose.ui.graphics.Color(0xFF1877F2))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (isYt) "Google (YouTube)" else "Facebook",
                        style = MaterialTheme.typography.titleSmall,
                        color = TgkPalette.TextPrimary,
                    )
                    Text(
                        if (accounts.isEmpty()) {
                            if (isYt) "Apne YouTube channel par live jao" else "Apne Facebook Page par live jao"
                        } else {
                            "${accounts.size} connected"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TgkPalette.TextSecondary,
                    )
                }
                Button(onClick = onConnect, enabled = !busy) { Text(if (accounts.isEmpty()) "Login" else "+ Add") }
            }
            accounts.forEach { account ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(account.name, style = MaterialTheme.typography.bodyMedium, color = TgkPalette.TextPrimary)
                        Text(
                            listOf(account.statusLabel, account.detail).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (account.needsAttention) TgkPalette.SignalWarning else TgkPalette.TextSecondary,
                        )
                    }
                    TextButton(onClick = { onDisconnect(account) }, enabled = !busy) {
                        Text(TgkI18n.t("Logout", "Logout karo"), color = TgkPalette.SignalCritical)
                    }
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
            TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(value)) }) { Text(TgkI18n.t("Copy", "Copy karo")) }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Google / YouTube login kaise banaye", style = MaterialTheme.typography.titleSmall, color = TgkPalette.NeonCyan)
        Text(
            TgkI18n.t("1. Create a project at console.cloud.google.com and enable \"YouTube Data API v3\".\n", "1. console.cloud.google.com par project banao, \"YouTube Data API v3\" Enable karo.\n") +
                TgkI18n.t("2. OAuth consent screen: choose External and add your Gmail under \"Test users\".\n", "2. OAuth consent screen: External chuno, apna Gmail \"Test users\" me add karo.\n") +
                TgkI18n.t("3. Credentials > Create OAuth client ID > Android. Enter the package and SHA-1 shown below.\n", "3. Credentials > Create OAuth client ID > Android. Neeche ka package aur SHA-1 daalo.\n") +
                TgkI18n.t("4. In that client's \"Advanced settings\" turn ON \"Enable custom URI scheme\" (Google keeps it off for new Android clients; login fails without it).\n", "4. Us client ke \"Advanced settings\" me \"Enable custom URI scheme\" ON karo (Google naye Android clients me ye band rakhta hai, bina iske login fail hoga).\n") +
                "5. Jo Client ID mile use upar paste karke Save IDs dabao.",
            style = MaterialTheme.typography.bodySmall,
            color = TgkPalette.TextSecondary,
        )
        CopyRow("Package name", pkg)
        CopyRow("SHA-1 (is test APK ka)", DEBUG_SHA1)

        Text("Facebook login kaise banaye", style = MaterialTheme.typography.titleSmall, color = TgkPalette.NeonCyan)
        Text(
            TgkI18n.t("1. Create an app at developers.facebook.com and add \"Facebook Login\".\n", "1. developers.facebook.com par app banao, \"Facebook Login\" add karo.\n") +
                TgkI18n.t("2. Settings > Basic > Add Platform > Android: enter the package and Key Hash.\n", "2. Settings > Basic > Add Platform > Android: package aur Key Hash daalo.\n") +
                TgkI18n.t("3. Paste the App ID above. In development mode only the app's admins/testers can log in; ", "3. App ID upar paste karo. Development mode me sirf app ke admin/tester login kar sakte hain; ") +
                TgkI18n.t("Going live on a Page later needs Meta app review.", "Page par live ke liye baad me Meta ka app review lagta hai."),
            style = MaterialTheme.typography.bodySmall,
            color = TgkPalette.TextSecondary,
        )
        CopyRow("Key Hash (is test APK ka)", DEBUG_FB_KEY_HASH)
    }
}
