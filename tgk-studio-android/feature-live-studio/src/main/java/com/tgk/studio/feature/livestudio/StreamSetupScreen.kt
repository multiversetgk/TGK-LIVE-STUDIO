package com.tgk.studio.feature.livestudio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraFront
import androidx.compose.material.icons.outlined.CameraRear
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.ui.components.PrismBadge
import com.tgk.studio.core.ui.components.PrismGlassCard
import com.tgk.studio.core.ui.components.PrismPillChip
import com.tgk.studio.core.ui.components.PrismPrimaryButton
import com.tgk.studio.core.ui.components.PrismTopBar
import com.tgk.studio.core.ui.navigation.TgkRoute
import com.tgk.studio.core.ui.theme.Prism
import com.tgk.studio.domain.multioutput.LowLatencyConfig
import com.tgk.studio.domain.studio.BroadcastPreparationService
import com.tgk.studio.domain.studio.BroadcastStreamingMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

enum class SetupSource { SCREEN, FRONT, BACK }
enum class SetupOrientation { PORTRAIT, LANDSCAPE, DUAL }
enum class CheckLevel { OK, WARN, BAD }
enum class CheckAction { NONE, MIC_PERMISSION, DESTINATIONS }

data class HealthItem(
    val value: String,
    val level: CheckLevel,
    val hint: String? = null,
    val action: CheckAction = CheckAction.NONE,
)

data class SetupHealth(
    val network: HealthItem,
    val audio: HealthItem,
    val destinations: HealthItem,
    val battery: HealthItem,
) {
    private val all get() = listOf(network, audio, destinations, battery)
    val issueCount: Int get() = all.count { it.level != CheckLevel.OK }
    val hasBlocker: Boolean get() = all.any { it.level == CheckLevel.BAD }
}

private val CHECKING = HealthItem("…", CheckLevel.WARN)

@HiltViewModel
class StreamSetupViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val prep: BroadcastPreparationService,
    private val accountLive: AccountLiveController,
) : ViewModel() {

    private val prefs = ctx.getSharedPreferences("tgk_live_prefs", Context.MODE_PRIVATE)

    // Home's "Game Live" / "Camera Live" buttons decide the starting choice; camera remembers front/back.
    private val _source = MutableStateFlow(
        run {
            val saved = runCatching { SetupSource.valueOf(prefs.getString("setup_source", "SCREEN").orEmpty()) }.getOrDefault(SetupSource.SCREEN)
            when (prep.draft.value.streamingMode) {
                BroadcastStreamingMode.SCREEN_GAME -> SetupSource.SCREEN
                BroadcastStreamingMode.CAMERA -> if (saved == SetupSource.BACK) SetupSource.BACK else SetupSource.FRONT
                else -> saved
            }
        },
    )
    val source: StateFlow<SetupSource> = _source

    private val _orientation = MutableStateFlow(
        when {
            prefs.getBoolean("lf_portrait_only", false) -> SetupOrientation.PORTRAIT
            !prefs.contains("lf_vertical") -> SetupOrientation.DUAL
            prefs.getBoolean("lf_vertical", false) -> SetupOrientation.DUAL
            else -> SetupOrientation.LANDSCAPE
        },
    )
    val orientation: StateFlow<SetupOrientation> = _orientation

    private val kick = MutableStateFlow(0)

    // Go Live form (channels, title, privacy) shared with the Live screen through the same prefs.
    private val _form = MutableStateFlow(
        GoLiveForm(
            selectedKeys = prefs.getStringSet("lf_keys", emptySet()).orEmpty().toSet(),
            title = prefs.getString("lf_title", "").orEmpty(),
            privacy = runCatching { com.tgk.studio.domain.platform.BroadcastPrivacy.valueOf(prefs.getString("lf_privacy", "PUBLIC").orEmpty()) }
                .getOrDefault(com.tgk.studio.domain.platform.BroadcastPrivacy.PUBLIC),
            description = prefs.getString("lf_desc", "").orEmpty(),
            madeForKids = prefs.getBoolean("lf_kids", false),
            lowLatencyConfig = try {
                prefs.getString("lf_lowlat_config", "").let {
                    if (it.isBlank()) LowLatencyConfig() else it.decodeFromString<LowLatencyConfig>()
                } catch (e: Exception) {
                    LowLatencyConfig()
                },
            dvr = prefs.getBoolean("lf_dvr", true),
        ),
    )
    val form: StateFlow<GoLiveForm> = _form
    val accounts: StateFlow<List<LiveAccountOption>> = accountLive.state
        .map { it.accounts }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val qualityLabel: String? = QualityPreset.values()
        .firstOrNull { it.name == prefs.getString("quality_preset", null) }
        ?.let { "${it.shortHeight}p${it.fps}" }

    private fun editForm(change: (GoLiveForm) -> GoLiveForm) {
        _form.update(change)
        val f = _form.value
        prefs.edit()
            .putStringSet("lf_keys", f.selectedKeys)
            .putString("lf_title", f.title)
            .putString("lf_desc", f.description)
            .putString("lf_privacy", f.privacy.name)
            .putBoolean("lf_kids", f.madeForKids)
            .putString("lf_lowlat_config", f.lowLatencyConfig.encodeToString())
            .putBoolean("lf_dvr", f.dvr)
            .apply()
    }

    fun toggleAccount(o: LiveAccountOption) = editForm {
        val k = o.formKey()
        it.copy(selectedKeys = if (k in it.selectedKeys) it.selectedKeys - k else it.selectedKeys + k)
    }
    fun setTitle(t: String) = editForm { it.copy(title = t.take(95)) }
    fun setDescription(t: String) = editForm { it.copy(description = t.take(1000)) }
    fun setMadeForKids(on: Boolean) = editForm { it.copy(madeForKids = on) }
    fun setLowLatency(config: LowLatencyConfig) = editForm { it.copy(lowLatencyConfig = config) }
    fun setDvr(on: Boolean) = editForm { it.copy(dvr = on) }
    fun setPrivacy(p: com.tgk.studio.domain.platform.BroadcastPrivacy) = editForm { it.copy(privacy = p) }

    init {
        viewModelScope.launch { runCatching { accountLive.refreshAccounts() } }
    }

    fun selectSource(s: SetupSource) {
        _source.value = s
        prefs.edit().putString("setup_source", s.name).apply()
    }

    fun selectOrientation(o: SetupOrientation) {
        _orientation.value = o
        prefs.edit()
            .putBoolean("lf_vertical", o == SetupOrientation.DUAL)
            .putBoolean("lf_portrait_only", o == SetupOrientation.PORTRAIT)
            .apply()
    }

    fun refresh() = kick.update { it + 1 }

    /** Tells the Live screen which video source / outputs to use; it picks them up when it opens. */
    fun commit() {
        prefs.edit()
            .putString("setup_source", _source.value.name)
            .putBoolean("lf_vertical", _orientation.value == SetupOrientation.DUAL)
            .putBoolean("lf_portrait_only", _orientation.value == SetupOrientation.PORTRAIT)
            .apply()
        prep.startWizardWithMode(
            if (_source.value == SetupSource.SCREEN) BroadcastStreamingMode.SCREEN_GAME else BroadcastStreamingMode.CAMERA,
        )
    }

    private val ticker = flow {
        while (true) {
            emit(Unit)
            delay(4_000L)
        }
    }

    val health: StateFlow<SetupHealth> = combine(ticker, kick, accountLive.state) { _, _, acc ->
        SetupHealth(
            network = readNetwork(),
            audio = readAudio(),
            destinations = readDestinations(acc.accounts.map { "${it.platform.name}:${it.accountId}" }),
            battery = readBattery(),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        SetupHealth(CHECKING, CHECKING, CHECKING, CHECKING),
    )

    // ACCESS_NETWORK_STATE is declared in the app manifest.
    @android.annotation.SuppressLint("MissingPermission")
    private fun readNetwork(): HealthItem {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
            ?: return HealthItem(TgkI18n.t("Unknown", "Pata nahi"), CheckLevel.WARN)
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return HealthItem(TgkI18n.t("No internet", "Internet nahi hai"), CheckLevel.BAD)
        }
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            return HealthItem(TgkI18n.t("No internet access", "Net chal nahi raha"), CheckLevel.BAD)
        }
        val kind = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TgkI18n.t("Mobile data", "Mobile data")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> TgkI18n.t("Network", "Network")
        }
        val mbps = caps.linkUpstreamBandwidthKbps / 1000
        val hint = TgkI18n.t("Upload speed is Android's estimate", "Upload speed Android ka andaza hai")
        return when {
            mbps <= 0 -> HealthItem(TgkI18n.t("Connected • $kind", "Connected • $kind"), CheckLevel.OK, hint)
            mbps < 3 -> HealthItem("~$mbps Mbps • $kind", CheckLevel.WARN, TgkI18n.t("Slow upload, pick a lighter quality", "Upload slow hai, halki quality chuno"))
            mbps < 6 -> HealthItem("~$mbps Mbps • $kind", CheckLevel.WARN, hint)
            else -> HealthItem("~$mbps Mbps • $kind", CheckLevel.OK, hint)
        }
    }

    private fun readAudio(): HealthItem {
        val granted = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return HealthItem(
                TgkI18n.t("Allow mic", "Mic allow karo"),
                CheckLevel.WARN,
                TgkI18n.t("Tap to give microphone permission", "Mic permission dene ke liye tap karo"),
                CheckAction.MIC_PERMISSION,
            )
        }
        val am = ctx.getSystemService(AudioManager::class.java)
        val types = am?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.map { it.type }.orEmpty()
        val wired = types.any {
            it == AudioDeviceInfo.TYPE_WIRED_HEADSET || it == AudioDeviceInfo.TYPE_USB_DEVICE || it == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        val bluetooth = types.any { it == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
        return when {
            wired -> HealthItem(TgkI18n.t("External Mic Ready", "External Mic Ready"), CheckLevel.OK)
            bluetooth -> HealthItem(
                TgkI18n.t("Bluetooth mic", "Bluetooth mic"), CheckLevel.WARN,
                TgkI18n.t("Bluetooth mics sound lower quality", "Bluetooth mic ki quality kam hoti hai"),
            )
            else -> HealthItem(TgkI18n.t("Phone Mic Ready", "Phone Mic Ready"), CheckLevel.OK)
        }
    }

    private fun readDestinations(connectedKeys: List<String>): HealthItem {
        val chosen = prefs.getStringSet("lf_keys", emptySet()).orEmpty()
        val active = connectedKeys.count { it in chosen }
        return when {
            connectedKeys.isEmpty() -> HealthItem(
                TgkI18n.t("Log in", "Login karo"), CheckLevel.WARN,
                TgkI18n.t("Tap to log in to YouTube / Facebook", "YouTube / Facebook login ke liye tap karo"),
                CheckAction.DESTINATIONS,
            )
            active == 0 -> HealthItem(
                TgkI18n.t("${connectedKeys.size} connected", "${connectedKeys.size} connected"), CheckLevel.WARN,
                TgkI18n.t("Tap to choose channels", "Channel chunne ke liye tap karo"),
                CheckAction.DESTINATIONS,
            )
            else -> HealthItem(
                if (active == 1) TgkI18n.t("1 Channel Active", "1 Channel Active") else TgkI18n.t("$active Channels Active", "$active Channels Active"),
                CheckLevel.OK,
                action = CheckAction.DESTINATIONS,
            )
        }
    }

    private fun readBattery(): HealthItem {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return HealthItem("—", CheckLevel.WARN)
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level < 0) -1 else level * 100 / scale
        val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) / 10f
        val charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val text = buildString {
            append(if (pct >= 0) "$pct%" else "—")
            if (temp > 0f) append(" • ${temp.roundToInt()}°C")
            if (charging) append(" ⚡")
        }
        val tempHint = TgkI18n.t("Phone is hot, lower the quality or cool it", "Phone garam hai, quality kam karo ya thanda karo")
        return when {
            temp >= 43f -> HealthItem(text, CheckLevel.BAD, tempHint)
            temp >= 39f -> HealthItem(text, CheckLevel.WARN, tempHint)
            pct in 0..9 && !charging -> HealthItem(text, CheckLevel.BAD, TgkI18n.t("Battery very low, plug in the charger", "Battery bahut kam hai, charger lagao"))
            pct in 0..19 && !charging -> HealthItem(text, CheckLevel.WARN, TgkI18n.t("Battery is low, charger recommended", "Battery kam hai, charger lagana behtar"))
            else -> HealthItem(text, CheckLevel.OK)
        }
    }
}

@Composable
fun StreamSetupScreen(
    onNavigate: (TgkRoute) -> Unit,
    viewModel: StreamSetupViewModel = hiltViewModel(),
) {
    val source by viewModel.source.collectAsStateWithLifecycle()
    val orientation by viewModel.orientation.collectAsStateWithLifecycle()
    val health by viewModel.health.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    var showDest by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.refresh() }
    val onRowTap: (CheckAction) -> Unit = { action ->
        when (action) {
            CheckAction.MIC_PERMISSION -> micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            CheckAction.DESTINATIONS -> showDest = true
            CheckAction.NONE -> Unit
        }
    }

    if (showDest) {
        DestinationsSheet(
            accounts = accounts,
            form = form,
            qualityLabel = viewModel.qualityLabel,
            locked = false,
            onToggle = viewModel::toggleAccount,
            onTitle = viewModel::setTitle,
            onDescription = viewModel::setDescription,
            onPrivacy = viewModel::setPrivacy,
            onMadeForKids = viewModel::setMadeForKids,
            onLowLatency = viewModel::setLowLatency,
            onDvr = viewModel::setDvr,
            onAddRtmp = { showDest = false; onNavigate(TgkRoute.Multistream) },
            onDismiss = { showDest = false; viewModel.refresh() },
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Prism.ObsidianBg),
    ) {
        PrismTopBar(
            title = "Stream Setup",
            onBack = { onNavigate(TgkRoute.Home) },
            trailing = { PrismBadge("TGK LIVE") },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle(TgkI18n.t("Capture Source", "Capture Source (kya dikhana hai)"))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrismPillChip("Screen Cast", source == SetupSource.SCREEN, { viewModel.selectSource(SetupSource.SCREEN) }, Modifier.weight(1f), Icons.Outlined.ScreenShare)
                        PrismPillChip("Front Cam", source == SetupSource.FRONT, { viewModel.selectSource(SetupSource.FRONT) }, Modifier.weight(1f), Icons.Outlined.CameraFront)
                        PrismPillChip("Back Cam", source == SetupSource.BACK, { viewModel.selectSource(SetupSource.BACK) }, Modifier.weight(1f), Icons.Outlined.CameraRear)
                    }
                }
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionTitle(TgkI18n.t("Output Orientation", "Output Orientation (kis shape me live)"))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OrientationTile("Portrait 9:16", SetupOrientation.PORTRAIT, orientation, Modifier.weight(1f)) { viewModel.selectOrientation(it) }
                        OrientationTile("Landscape 16:9", SetupOrientation.LANDSCAPE, orientation, Modifier.weight(1f)) { viewModel.selectOrientation(it) }
                        OrientationTile("Dual Output", SetupOrientation.DUAL, orientation, Modifier.weight(1f)) { viewModel.selectOrientation(it) }
                    }
                    if (orientation == SetupOrientation.DUAL) {
                        Text(
                            TgkI18n.t(
                                "Both 16:9 and 9:16 go live together. If this phone cannot run two encoders, it goes live in 16:9 only.",
                                "16:9 aur 9:16 dono ek saath live. Agar phone do encoder nahi chala paya to sirf 16:9 me live hoga.",
                            ),
                            color = Prism.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            PrismGlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(TgkI18n.t("Pre-Flight Health Check", "Pre-Flight Health Check (live se pehle jaanch)"))
                    HealthRow(TgkI18n.t("Network Speed", "Network Speed"), health.network, onRowTap)
                    HealthRow(TgkI18n.t("Audio Input", "Audio Input"), health.audio, onRowTap)
                    HealthRow(TgkI18n.t("Destinations", "Destinations"), health.destinations, onRowTap)
                    HealthRow(TgkI18n.t("Battery & Temp", "Battery & Temp"), health.battery, onRowTap)
                    ReadyFooter(health)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            PrismPrimaryButton(
                text = TgkI18n.t("Launch Studio HUD  ›", "Studio HUD kholo  ›"),
                onClick = {
                    viewModel.commit()
                    onNavigate(TgkRoute.LiveStudio)
                },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Prism.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
}

@Composable
private fun OrientationTile(
    label: String,
    value: SetupOrientation,
    selected: SetupOrientation,
    modifier: Modifier,
    onSelect: (SetupOrientation) -> Unit,
) {
    val isSel = value == selected
    val shape = RoundedCornerShape(14.dp)
    val border = if (isSel && value == SetupOrientation.DUAL) {
        Modifier.border(1.5.dp, Prism.RimBrush, shape)
    } else if (isSel) {
        Modifier.border(1.5.dp, Prism.NeonLime, shape)
    } else {
        Modifier.border(1.dp, Prism.HairlineBorder, shape)
    }
    val art = if (isSel) Prism.NeonLime else Prism.TextSecondary
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (isSel) Color(0xFF232738) else Color(0xFF151824))
            .then(border)
            .clickable { onSelect(value) }
            .padding(vertical = 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.size(width = 62.dp, height = 56.dp)) {
            val stroke = Stroke(width = 2.dp.toPx())
            val r = CornerRadius(5.dp.toPx())
            fun portrait(topLeft: Offset, w: Float, h: Float) = drawRoundRect(art, topLeft, Size(w, h), r, stroke)
            when (value) {
                SetupOrientation.PORTRAIT -> portrait(Offset(size.width / 2 - 14.dp.toPx(), 2.dp.toPx()), 28.dp.toPx(), 52.dp.toPx())
                SetupOrientation.LANDSCAPE -> portrait(Offset(2.dp.toPx(), size.height / 2 - 14.dp.toPx()), 58.dp.toPx(), 28.dp.toPx())
                SetupOrientation.DUAL -> {
                    portrait(Offset(2.dp.toPx(), 4.dp.toPx()), 24.dp.toPx(), 46.dp.toPx())
                    portrait(Offset(20.dp.toPx(), 22.dp.toPx()), 40.dp.toPx(), 24.dp.toPx())
                }
            }
        }
        Text(label, color = if (isSel) Prism.TextPrimary else Prism.TextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 2)
    }
}

@Composable
private fun HealthRow(title: String, item: HealthItem, onTap: (CheckAction) -> Unit) {
    val color = when (item.level) {
        CheckLevel.OK -> Prism.NeonMint
        CheckLevel.WARN -> Prism.SignalAmber
        CheckLevel.BAD -> Prism.BroadcastCrimson
    }
    val symbol = when (item.level) {
        CheckLevel.OK -> "✓"
        CheckLevel.WARN -> "!"
        CheckLevel.BAD -> "✕"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (item.action != CheckAction.NONE) Modifier.clickable { onTap(item.action) } else Modifier)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(color.copy(alpha = 0.18f)).border(1.5.dp, color, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text(symbol, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp) }
        Column(Modifier.weight(1f)) {
            Text(title, color = Prism.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (item.hint != null && item.level != CheckLevel.OK) {
                Text(item.hint, color = Prism.TextSecondary, fontSize = 11.sp)
            }
        }
        Text(
            item.value,
            color = Prism.TextPrimary,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            style = Prism.Tabular,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF10121B))
                .border(1.dp, Prism.HairlineBorder, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ReadyFooter(health: SetupHealth) {
    val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulseAlpha",
    )
    val ready = health.issueCount == 0
    val color = if (health.hasBlocker) Prism.BroadcastCrimson else if (ready) Prism.NeonMint else Prism.SignalAmber
    val text = when {
        ready -> TgkI18n.t("All systems ready for broadcast", "Sab ready hai, live ja sakte ho")
        health.hasBlocker -> TgkI18n.t("Fix the red checks before going live", "Live se pehle laal checks theek karo")
        else -> TgkI18n.t("${health.issueCount} check(s) need attention", "${health.issueCount} check par dhyan do")
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).alpha(pulse.value).clip(CircleShape).background(color))
        Spacer(Modifier.size(8.dp))
        Text(text, color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}
