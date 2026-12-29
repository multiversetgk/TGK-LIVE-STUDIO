package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.interaction.ChatPlatformSource
import com.tgk.studio.domain.interaction.LiveChatPlatformProvider
import com.tgk.studio.domain.interaction.VtuberAndInteractionManager
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputEncodingProfile
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.platform.BroadcastCreateRequest
import com.tgk.studio.domain.platform.BroadcastLifecycleStatus
import com.tgk.studio.domain.platform.BroadcastPrivacy
import com.tgk.studio.domain.platform.PlatformAdapter
import com.tgk.studio.domain.platform.PlatformAdapterRegistry
import com.tgk.studio.domain.platform.PlatformBroadcast
import com.tgk.studio.domain.platform.PlatformTokenStore
import com.tgk.studio.domain.platform.StreamIngestHealth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** A logged-in YouTube channel or Facebook Page that can go live without a stream key. */
data class LiveAccountOption(
    val platform: DestinationPlatform,
    val accountId: String,
    val name: String,
)

/** What happened during one login-based live; shown on the "Stream Ended" screen. */
data class LiveSummary(
    val startedAtMs: Long,
    val endedAtMs: Long,
    val peakViewers: Long,
    val viewersKnown: Boolean,
    val targetBitrateKbps: Int,
    val fps: Int,
    val shortHeight: Int,
    val channels: List<ChannelSummary>,
    /** Set once the summary screen has been opened, so it is not opened again. */
    val shown: Boolean = false,
)

data class ChannelSummary(val label: String, val platform: DestinationPlatform, val peakViewers: Long?, val watchUrl: String? = null)

enum class SessionPhase { CREATING, CONNECTING, WAITING_PLATFORM, LIVE, FAILED }

data class AccountLiveSession(
    val key: String,
    val label: String,
    val platform: DestinationPlatform,
    val accountId: String,
    val broadcastId: String,
    val destinationId: String,
    val phase: SessionPhase,
    val message: String,
    val watchUrl: String? = null,
    val liveChatId: String? = null,
)

data class AccountLiveUiState(
    val accounts: List<LiveAccountOption> = emptyList(),
    val sessions: List<AccountLiveSession> = emptyList(),
    val working: Boolean = false,
    val notice: String? = null,
    /** Short status of the live chat reader, e.g. why chat is empty. */
    val chatStatus: String? = null,
    /** "fast" while chat arrives by push stream, "slow" while it is polled every few seconds. */
    val chatMode: String? = null,
    /** Why chat is slow (last stream error), shown next to the fast/slow label so a problem can be traced. */
    val chatNote: String? = null,
    /** True once the first account lookup finished (so the UI can tell 'still loading' from 'none connected'). */
    val loaded: Boolean = false,
)

/**
 * "Login se Go Live": for each chosen YouTube channel / Facebook Page it creates the broadcast through the official
 * API, receives the ingest address + stream key (encrypted straight into the Android Keystore, never shown or logged),
 * starts the shared encoder output and then moves the broadcast to LIVE once the platform sees the video.
 */
@Singleton
class AccountLiveController @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val registry: PlatformAdapterRegistry,
    private val engine: MultiOutputEngine,
    private val tokenStore: PlatformTokenStore,
    private val interaction: VtuberAndInteractionManager,
    private val chatProviders: Map<ChatPlatformSource, @JvmSuppressWildcards LiveChatPlatformProvider>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(AccountLiveUiState())
    private val _summary = MutableStateFlow<LiveSummary?>(null)
    val summary: StateFlow<LiveSummary?> = _summary
    private var liveStartedAtMs = 0L
    private var liveBitrateKbps = 0
    private var liveFps = 30
    private var liveShortHeight = 720
    private val lastViewers = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val peakPerSession = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile private var peakTotalViewers = 0L
    @Volatile private var viewersSeen = false

    private val _viewers = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** Latest concurrent viewers per live session key (only what the platform reported). */
    val viewers: StateFlow<Map<String, Long>> = _viewers

    private val _portraitOnly = MutableStateFlow(false)
    /** True while the running live goes out as 9:16 only (so previews show the same shape). */
    val portraitOnly: StateFlow<Boolean> = _portraitOnly

    fun markSummaryShown() = _summary.update { it?.copy(shown = true) }
    fun clearSummary() { _summary.value = null }
    val state: StateFlow<AccountLiveUiState> = _state

    private fun adapter(platform: DestinationPlatform): PlatformAdapter? =
        (registry.requireAdapter(platform) as? TgkResult.Success)?.data

    suspend fun refreshAccounts() {
        val out = mutableListOf<LiveAccountOption>()
        for (p in listOf(DestinationPlatform.YOUTUBE, DestinationPlatform.FACEBOOK_LIVE)) {
            val list = (adapter(p)?.listAuthorizedAccounts() as? TgkResult.Success)?.data.orEmpty()
            list.forEach { out += LiveAccountOption(p, it.accountId, it.displayName) }
        }
        _state.update { it.copy(accounts = out, loaded = true) }
    }

    fun isBusy(): Boolean = _state.value.working || _state.value.sessions.any { it.phase != SessionPhase.FAILED }

    suspend fun start(
        selected: List<LiveAccountOption>,
        title: String,
        privacy: BroadcastPrivacy,
        alsoVertical: Boolean,
        width: Int,
        height: Int,
        fps: Int,
        bitrateKbps: Int,
        description: String = "",
        thumbnailPath: String? = null,
        portraitOnly: Boolean = false,
        /** Form keys of channels that go live in 9:16 only, while the rest keep the normal orientation(s). */
        portraitKeys: Set<String> = emptySet(),
        madeForKids: Boolean = false,
        lowLatency: Boolean = true,
        enableDvr: Boolean = false,
    ): TgkResult<Unit> {
        if (selected.isEmpty()) return fail(TgkI18n.t("Choose at least one account (log in in Settings > Accounts).", "Kam se kam ek account chuno (Settings > Accounts me login karo)."))
        val cleanTitle = title.trim().ifBlank { "TGK Live" }.take(95)
        interaction.clearChatMessages()
        liveStartedAtMs = System.currentTimeMillis()
        liveBitrateKbps = bitrateKbps
        liveFps = fps
        liveShortHeight = minOf(width, height)
        lastViewers.clear(); peakPerSession.clear(); peakTotalViewers = 0L; viewersSeen = false
        sessionChatModes.clear(); sessionChatNotes.clear()
        _viewers.value = emptyMap()
        _portraitOnly.value = portraitOnly
        _summary.value = null
        _state.update { it.copy(working = true, sessions = emptyList(), notice = TgkI18n.t("Creating the broadcast…", "Broadcast ban raha hai…")) }

        var firstError: String? = null
        for (acc in selected) {
            val ad = adapter(acc.platform) ?: continue
            val accPortraitOnly = portraitOnly || acc.formKey() in portraitKeys
            val orientations = buildList {
                if (accPortraitOnly) {
                    add(OutputOrientation.PORTRAIT_9_16)
                } else {
                    add(OutputOrientation.LANDSCAPE_16_9)
                    if (alsoVertical) add(OutputOrientation.PORTRAIT_9_16)
                }
            }
            for (orient in orientations) {
                // Facebook Pages take a single landscape live; vertical doubles are a YouTube feature here.
                if (orient == OutputOrientation.PORTRAIT_9_16 && !accPortraitOnly && acc.platform != DestinationPlatform.YOUTUBE) continue
                val portrait = orient == OutputOrientation.PORTRAIT_9_16
                val label = acc.name + if (portrait) " · 9:16" else ""
                val vertical = portrait && !accPortraitOnly
                val w = if (portrait) minOf(width, height) else maxOf(width, height)
                val h = if (portrait) maxOf(width, height) else minOf(width, height)
                val req = BroadcastCreateRequest(
                    title = if (vertical) "$cleanTitle (Vertical)" else cleanTitle,
                    description = description.trim().take(4900),
                    thumbnailPath = thumbnailPath,
                    privacy = privacy,
                    madeForKids = madeForKids,
                    lowLatency = lowLatency,
                    enableDvr = enableDvr,
                    resolutionLabel = if (minOf(w, h) >= 1080) "1080p" else "720p",
                    frameRateLabel = if (fps >= 60) "60fps" else "30fps",
                )
                val created = when (val r = ad.createBroadcast(acc.accountId, req)) {
                    is TgkResult.Failure -> {
                        if (firstError == null) firstError = "$label: ${r.error.userMessage}"
                        continue
                    }
                    is TgkResult.Success -> r.data
                }
                val stream = created.boundStream
                if (stream == null) {
                    if (firstError == null) firstError = TgkI18n.t("$label: the platform did not give an ingest address.", "$label: platform ne ingest address nahi diya.")
                    continue
                }
                val destId = "out-${UUID.randomUUID().toString().substring(0, 8)}"
                // Aliases match the ones the platform adapters used when they encrypted the key.
                val alias = when (acc.platform) {
                    DestinationPlatform.YOUTUBE -> "tgk_yt_stream_${acc.accountId}_${stream.streamId}"
                    else -> "tgk_fb_stream_${acc.accountId}_${created.broadcastId}"
                }
                val cfg = OutputDestinationConfig(
                    id = destId,
                    displayName = label,
                    platform = acc.platform,
                    adapterKey = if (acc.platform == DestinationPlatform.YOUTUBE) "youtube_live" else "facebook_live",
                    accountOrPageId = acc.accountId,
                    ingestUrl = stream.ingestionAddress,
                    keystoreSecretAlias = alias,
                    encryptedStreamKey = stream.encryptedStreamKeyRef,
                    reconnectPolicy = if (com.tgk.studio.core.ui.settings.TgkSettings.autoReconnect(appContext)) {
                        com.tgk.studio.domain.streaming.ReconnectPolicy()
                    } else {
                        com.tgk.studio.domain.streaming.ReconnectPolicy(maxAttempts = 0)
                    },
                    profile = OutputEncodingProfile(
                        orientation = orient,
                        resolution = OutputResolution(w, h),
                        fps = fps,
                        videoBitrateBps = bitrateKbps * 1_000,
                    ),
                    selectedForBatchStart = false,
                )
                val session = AccountLiveSession(
                    key = destId,
                    label = label,
                    platform = acc.platform,
                    accountId = acc.accountId,
                    broadcastId = created.broadcastId,
                    destinationId = destId,
                    phase = SessionPhase.CONNECTING,
                    message = TgkI18n.t("Encoder is connecting…", "Encoder connect ho raha hai…"),
                    watchUrl = created.watchUrl,
                    liveChatId = created.liveChatId,
                )
                when (val added = engine.addDestination(cfg)) {
                    is TgkResult.Failure -> {
                        if (firstError == null) firstError = "$label: ${added.error.userMessage}"
                        runCatching { ad.endBroadcast(acc.accountId, created.broadcastId) }
                        continue
                    }
                    is TgkResult.Success -> Unit
                }
                _state.update { it.copy(sessions = it.sessions + session) }
                when (val started = engine.startOutput(destId)) {
                    is TgkResult.Failure -> {
                        if (firstError == null) firstError = "$label: ${started.error.userMessage}"
                        setSession(destId) { it.copy(phase = SessionPhase.FAILED, message = started.error.userMessage) }
                        runCatching { ad.endBroadcast(acc.accountId, created.broadcastId) }
                        engine.removeDestination(destId)
                    }
                    is TgkResult.Success -> {
                        scope.launch { promoteToLive(ad, session, created) }
                        scope.launch { pollChat(ad, session, created) }
                        scope.launch { sampleViewers(ad, session, created) }
                    }
                }
            }
        }
        val anyStarted = _state.value.sessions.any { it.phase != SessionPhase.FAILED }
        _state.update { it.copy(working = false, notice = if (anyStarted) null else firstError) }
        return if (anyStarted) {
            TgkResult.Success(Unit)
        } else {
            fail(firstError ?: TgkI18n.t("Could not start the live.", "Live shuru nahi ho paaya."))
        }
    }

    private fun fail(msg: String): TgkResult.Failure {
        _state.update { it.copy(working = false, notice = msg) }
        return TgkResult.Failure(TgkError.Validation(code = "ACCOUNT_LIVE_FAILED", userMessage = msg, field = "live"))
    }

    private fun setSession(key: String, change: (AccountLiveSession) -> AccountLiveSession) {
        _state.update { st -> st.copy(sessions = st.sessions.map { if (it.key == key) change(it) else it }) }
    }

    /** Waits for the encoder to be connected, then lets the platform see video and switches the broadcast to LIVE. */
    private suspend fun promoteToLive(ad: PlatformAdapter, s: AccountLiveSession, b: PlatformBroadcast) {
        val connected = withTimeoutOrNull(45_000L) {
            engine.snapshot.first { it.statuses[s.destinationId] is OutputConnectionStatus.Live }
        }
        if (connected == null) {
            setSession(s.key) { it.copy(phase = SessionPhase.FAILED, message = TgkI18n.t("The encoder could not connect to the platform (check the network/permissions).", "Encoder platform se connect nahi ho paaya (net/permission check karo).")) }
            return
        }
        setSession(s.key) { it.copy(phase = SessionPhase.WAITING_PLATFORM, message = TgkI18n.t("Sending video, waiting for the platform to go LIVE…", "Video bhej raha hu, platform ke LIVE hone ka wait…")) }

        var waitedPolls = 0
        repeat(60) { // about 3 minutes
            if (_state.value.sessions.none { it.key == s.key }) return // stopped by the user
            val snap = (ad.getBroadcastStatus(s.accountId, b.broadcastId) as? TgkResult.Success)?.data
            if (snap != null) {
                if (snap.lifecycleStatus == BroadcastLifecycleStatus.LIVE) {
                    setSession(s.key) { it.copy(phase = SessionPhase.LIVE, message = TgkI18n.t("You are LIVE!", "LIVE ho gaye!")) }
                    return
                }
                // YouTube reports a weak stream ("bad"/"revoked" health) as DEGRADED even though it IS receiving video; a
                // second channel often starts like that. It can still go LIVE, so only wait for "receiving", not "healthy".
                val receiving = snap.streamHealth == StreamIngestHealth.ACTIVE || snap.streamHealth == StreamIngestHealth.DEGRADED
                waitedPolls++
                // After ~20 s try anyway (a refused transition is harmless and is retried every 3 s).
                val active = receiving || waitedPolls >= 7
                if (active || s.platform == DestinationPlatform.FACEBOOK_LIVE) {
                    // Broadcasts are created without the monitor (test) step, so LIVE is requested directly.
                    ad.transitionBroadcast(s.accountId, b.broadcastId, BroadcastLifecycleStatus.LIVE)
                }
            }
            delay(3_000L)
        }
        setSession(s.key) {
            it.copy(
                phase = SessionPhase.FAILED,
                message = TgkI18n.t("The platform did not confirm LIVE. Check YouTube Studio / Facebook (the channel must be enabled for live).", "Platform ne LIVE confirm nahi kiya. YouTube Studio / Facebook me check karo (channel live ke liye enabled hona chahiye)."),
            )
        }
    }

    /** Every 20 s while this session lives: asks the platform for the real concurrent viewers and keeps the peak. */
    private suspend fun sampleViewers(ad: PlatformAdapter, s: AccountLiveSession, b: PlatformBroadcast) {
        while (true) {
            val cur = _state.value.sessions.firstOrNull { it.key == s.key } ?: return
            if (cur.phase == SessionPhase.FAILED) return
            if (cur.phase == SessionPhase.LIVE) {
                val v = (ad.getBroadcastStatus(s.accountId, b.broadcastId) as? TgkResult.Success)?.data?.concurrentViewers
                if (v != null) {
                    viewersSeen = true
                    lastViewers[s.key] = v
                    _viewers.value = lastViewers.toMap()
                    peakPerSession.merge(s.key, v) { a, c -> maxOf(a, c) }
                    val total = lastViewers.values.sum()
                    if (total > peakTotalViewers) peakTotalViewers = total
                }
            }
            delay(20_000L)
        }
    }

    /** Reads real viewer chat (official API only) once the broadcast is LIVE and feeds it to the chat list. */
    /** One chat mode per live session; the label shows "slow" as soon as any session is slow. */
    private val sessionChatModes = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val sessionChatNotes = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun setSessionChatMode(key: String, mode: String, note: String? = null) {
        sessionChatModes[key] = mode
        if (note != null) sessionChatNotes[key] = note else sessionChatNotes.remove(key)
        val combined = if (sessionChatModes.values.any { it == "slow" }) "slow" else "fast"
        val combinedNote = if (combined == "slow") sessionChatNotes.values.firstOrNull() else null
        _state.update { it.copy(chatMode = combined, chatNote = combinedNote) }
    }

    private suspend fun pollChat(ad: PlatformAdapter, s: AccountLiveSession, b: PlatformBroadcast) {
        val source = if (s.platform == DestinationPlatform.YOUTUBE) ChatPlatformSource.YOUTUBE else ChatPlatformSource.FACEBOOK_LIVE
        val provider = chatProviders[source] ?: return
        val resourceId = if (source == ChatPlatformSource.YOUTUBE) b.liveChatId else b.broadcastId
        if (resourceId.isNullOrBlank()) {
            _state.update { it.copy(chatStatus = TgkI18n.t("${s.label}: no chat id found.", "${s.label}: chat id nahi mili.")) }
            return
        }
        // Wait until the platform says LIVE (or the session is gone).
        while (true) {
            val cur = _state.value.sessions.firstOrNull { it.key == s.key } ?: return
            if (cur.phase == SessionPhase.FAILED) return
            if (cur.phase == SessionPhase.LIVE) break
            delay(2_000L)
        }
        var pageToken: String? = null
        var failures = 0
        var announcedFirstPoll = false
        // Push-style chat first (messages arrive as soon as YouTube has them); if it keeps failing we
        // fall back to polling and try the stream again after a few minutes.
        var streamFailures = 0
        var streamRetryAtMs = 0L
        var lastResyncMs = System.currentTimeMillis()
        var lastStreamError: String? = null
        while (_state.value.sessions.any { it.key == s.key && it.phase != SessionPhase.FAILED }) {
            runCatching { ad.refreshAuthorization(s.accountId, false) }
            val token = (tokenStore.loadTokens(s.platform, s.accountId) as? TgkResult.Success)?.data?.accessToken
            if (token.isNullOrBlank()) {
                _state.update { it.copy(chatStatus = TgkI18n.t("${s.label}: log in again for chat.", "${s.label}: chat ke liye dobara login karo.")) }
                return
            }
            if (System.currentTimeMillis() >= streamRetryAtMs) {
                val startedAt = System.currentTimeMillis()
                var gotPage = false
                val res = provider.streamMessages(token, resourceId, pageToken) { page ->
                    if (!gotPage) setSessionChatMode(s.key, "fast")
                    gotPage = true
                    pageToken = page.nextPageToken ?: pageToken
                    val tagged = page.messages.map { it.copy(sourceChannelName = s.label) }
                    interaction.ingestVerifiedPlatformMessages(tagged)
                    if (!announcedFirstPoll) {
                        announcedFirstPoll = true
                        _state.update { it.copy(chatStatus = null) }
                    }
                }
                val tooQuick = System.currentTimeMillis() - startedAt < 2_000L && !gotPage
                if (res is TgkResult.Success && !tooQuick) {
                    streamFailures = 0
                    // Safety net: now and then read the recent chat history once more. Messages the stream missed
                    // (dropped connection, gap between two streams) show up here; duplicates are removed by id.
                    if (System.currentTimeMillis() - lastResyncMs >= 30_000L) {
                        lastResyncMs = System.currentTimeMillis()
                        (provider.pollMessages(token, resourceId, null) as? TgkResult.Success)?.let {
                            interaction.ingestVerifiedPlatformMessages(it.data.messages.map { m -> m.copy(sourceChannelName = s.label) })
                        }
                    }
                    delay(150L)
                    continue
                }
                if (res is TgkResult.Failure) lastStreamError = res.error.userMessage.take(60)
                streamFailures++
                if (streamFailures < 3) {
                    delay(1_000L)
                    continue
                }
                streamFailures = 0
                streamRetryAtMs = System.currentTimeMillis() + 3 * 60_000L
                setSessionChatMode(s.key, "slow", lastStreamError)
            }
            var waitMs = 3_000L
            when (val res = provider.pollMessages(token, resourceId, pageToken)) {
                is TgkResult.Success -> {
                    failures = 0
                    pageToken = res.data.nextPageToken ?: pageToken
                    waitMs = res.data.pollingIntervalMillis.coerceIn(2_500L, 6_000L)
                    interaction.ingestVerifiedPlatformMessages(res.data.messages.map { it.copy(sourceChannelName = s.label) })
                    if (!announcedFirstPoll) {
                        announcedFirstPoll = true
                        _state.update { it.copy(chatStatus = null) }
                    }
                }
                is TgkResult.Failure -> {
                    failures++
                    // Keep retrying (slower) instead of giving up for good: a short network drop must not kill chat.
                    waitMs = if (failures >= 8) 25_000L else 5_000L
                    _state.update { it.copy(chatStatus = TgkI18n.t("${s.label}: chat is not coming through (${res.error.userMessage.take(90)})", "${s.label}: chat nahi aa rahi (${res.error.userMessage.take(90)})")) }
                }
            }
            delay(waitMs)
        }
    }

    /** Stops the encoder outputs we created, ends the broadcasts and forgets their (one-time) destinations. */
    suspend fun finish() {
        val sessions = _state.value.sessions
        if (sessions.any { it.phase != SessionPhase.FAILED }) {
            _summary.value = LiveSummary(
                startedAtMs = liveStartedAtMs,
                endedAtMs = System.currentTimeMillis(),
                peakViewers = peakTotalViewers,
                viewersKnown = viewersSeen,
                targetBitrateKbps = liveBitrateKbps,
                fps = liveFps,
                shortHeight = liveShortHeight,
                channels = sessions.filter { it.phase != SessionPhase.FAILED }
                    .map { ChannelSummary(it.label, it.platform, peakPerSession[it.key], it.watchUrl) },
            )
        }
        _state.update { it.copy(sessions = emptyList(), working = false, chatStatus = null, chatMode = null, chatNote = null) }
        for (s in sessions) {
            runCatching { engine.stopOutput(s.destinationId, "user_stopped_from_live_studio") }
            if (s.phase != SessionPhase.FAILED || s.broadcastId.isNotBlank()) {
                runCatching { adapter(s.platform)?.endBroadcast(s.accountId, s.broadcastId) }
            }
            runCatching { engine.removeDestination(s.destinationId) }
        }
    }

    fun clearNotice() = _state.update { it.copy(notice = null) }
}
