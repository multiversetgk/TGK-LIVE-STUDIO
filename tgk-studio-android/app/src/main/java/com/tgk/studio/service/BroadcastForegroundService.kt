package com.tgk.studio.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.tgk.studio.MainActivity
import com.tgk.studio.core.coroutines.DispatcherProvider
import com.tgk.studio.core.media.gl.MultiTargetGlEsSceneCompositor
import com.tgk.studio.domain.gaming.GamingScreencastController
import com.tgk.studio.domain.streaming.MediaEngine
import com.tgk.studio.domain.streaming.StreamLifecycleState
import com.tgk.studio.overlay.FloatingGamingOverlayManager
import com.tgk.studio.permissions.MediaProjectionConsentToken
import com.tgk.studio.permissions.StudioPermissionManager
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Production Android 14/15 Foreground Service owning the active broadcast, MediaProjection
 * screencast, OpenGL ES privacy slate sync, and SYSTEM_ALERT_WINDOW floating control panel lifecycle.
 *
 * Lifecycle Guarantees:
 * - Promotes to foreground with exact runtime-validated foregroundServiceType flags
 *   BEFORE acquiring MediaProjection (required on Android 14+).
 * - Syncs Privacy Screen & FLAG_SECURE protected content flags directly into
 *   MultiTargetGlEsSceneCompositor so captured frames are blocked immediately without dropping RTMP.
 * - Attaches/detaches FloatingGamingOverlayManager safely on user toggle, permission revocation,
 *   Android 15 FGS timeout, or service destroy.
 */
@AndroidEntryPoint
class BroadcastForegroundService : Service() {

    @Inject lateinit var mediaEngine: MediaEngine
    @Inject lateinit var multiOutputEngine: com.tgk.studio.domain.multioutput.MultiOutputEngine
    @Inject lateinit var permissionManager: StudioPermissionManager
    @Inject lateinit var dispatchers: DispatcherProvider
    @Inject lateinit var reliabilityMonitor: com.tgk.studio.reliability.AndroidDeviceReliabilityMonitor
    @Inject lateinit var gamingScreencastController: GamingScreencastController
    @Inject lateinit var floatingOverlayManager: FloatingGamingOverlayManager
    @Inject lateinit var overlaySettings: com.tgk.studio.overlay.OverlaySettingsStore
    @Inject lateinit var sceneCompositor: MultiTargetGlEsSceneCompositor
    @Inject lateinit var webOverlayRenderer: com.tgk.studio.engine.WebOverlayRenderer
    @Inject lateinit var masterCapture: com.tgk.studio.domain.multioutput.MasterCaptureController

    private val binder = LocalBinder()
    private lateinit var serviceScope: CoroutineScope
    private var activeMediaProjection: MediaProjection? = null

    inner class LocalBinder : Binder() {
        fun getService(): BroadcastForegroundService = this@BroadcastForegroundService
    }

    override fun onCreate() {
        super.onCreate()
        com.tgk.studio.core.media.gl.MemorySaver.active = false
        serviceScope = CoroutineScope(SupervisorJob() + dispatchers.main)
        ensureNotificationChannel()
        observeEngineStateForNotification()
        observeGamingScreencastState()
        // Hot phone / low battery: lower the stream bitrate instead of stopping the live (restored when it cools down).
        serviceScope.launch {
            reliabilityMonitor.coordinator.state
                .map { reliabilityMonitor.coordinator.bitrateCapPercent() }
                .distinctUntilChanged()
                .collect { cap -> runCatching { multiOutputEngine.setProtectionBitrateCapPercent(cap) } }
        }
        reliabilityMonitor.startMonitoring { directive ->
            when (directive.action) {
                com.tgk.studio.domain.reliability.ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN ->
                    serviceScope.launch { performGracefulShutdown(reason = directive.reason) }
                com.tgk.studio.domain.reliability.ReliabilityActionKind.TRIM_OVERLAY_AND_PREVIEW_CACHES -> {
                    clearOtherAppsForMemory()
                    dropWebOverlaysForMemory()
                }
                else -> Unit
            }
        }
        startRamWatchdog()
    }

    private var lastSavedFreeMb = -1L
    private var lastSavedCaptureInfo = ""

    /**
     * Some OEM Android skins (Vivo/iQOO/Xiaomi/Realme) kill the foreground service via lmkd before delivering
     * onTrimMemory. Watch free RAM every 10s while capture/live is active, activate MemorySaver + drop WebViews early,
     * and snapshot the latest RAM/capture state for CrashLog diagnostics.
     */
    private fun startRamWatchdog() {
        serviceScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val memInfo = android.app.ActivityManager.MemoryInfo()
            val crashPrefs = getSharedPreferences("tgk_crashlog", Context.MODE_PRIVATE)
            while (isActive) {
                val active = masterCapture.isRunningFlow.value ||
                    gamingScreencastController.state.value.isScreencastActive ||
                    multiOutputEngine.snapshot.value.statuses.values.any {
                        it is OutputConnectionStatus.Live || it is OutputConnectionStatus.Connecting ||
                            it is OutputConnectionStatus.Starting || it is OutputConnectionStatus.Reconnecting
                    }
                if (active) {
                    am.getMemoryInfo(memInfo)
                    val freeMb = memInfo.availMem / (1024L * 1024L)
                    val diag = com.tgk.studio.core.media.capture.CaptureDiagnostics
                    val infoStr = "${diag.masterWidth}x${diag.masterHeight} · memSaver=${com.tgk.studio.core.media.gl.MemorySaver.active} · webOff=${webOverlayRenderer.isMemorySuspended}"
                    if (kotlin.math.abs(freeMb - lastSavedFreeMb) >= 120L || infoStr != lastSavedCaptureInfo) {
                        lastSavedFreeMb = freeMb
                        lastSavedCaptureInfo = infoStr
                        crashPrefs.edit()
                            .putLong("last_free_mb", freeMb)
                            .putString("last_capture_info", infoStr)
                            .apply()
                    }
                    if (memInfo.lowMemory || freeMb < 950L) {
                        com.tgk.studio.core.media.gl.MemorySaver.active = true
                        clearOtherAppsForMemory()
                        dropWebOverlaysForMemory()
                    }
                }
                kotlinx.coroutines.delay(10_000L)
            }
        }
    }

    private var lastFocusBoostMs = 0L

    /** Focus mode during the live: when RAM runs low again, clear other apps once more (at most every 20 s). */
    private fun clearOtherAppsForMemory() {
        val now = System.currentTimeMillis()
        if (now - lastFocusBoostMs < 20_000L) return
        if (!com.tgk.studio.feature.livestudio.FocusBooster.isEnabled(applicationContext)) return
        lastFocusBoostMs = now
        val game = applicationContext
            .getSharedPreferences(com.tgk.studio.feature.livestudio.FocusBooster.PREFS, Context.MODE_PRIVATE)
            .getString(com.tgk.studio.feature.livestudio.FocusBooster.KEY_LAST_GAME, null)
        serviceScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            runCatching {
                com.tgk.studio.feature.livestudio.FocusBooster.boost(applicationContext, setOfNotNull(game))
            }
        }
    }

    /**
     * Android kills the app first when a heavy game + emulator eat all RAM (LOW_MEMORY). The HTML overlay WebViews are
     * the biggest part we control, so free them as soon as the system says memory is low and tell the user once.
     */
    private fun dropWebOverlaysForMemory() {
        // Images/text/GIF overlays stay, but are drawn with fewer pixels until this live ends.
        com.tgk.studio.core.media.gl.MemorySaver.active = true
        if (webOverlayRenderer.isMemorySuspended) return
        // Only tell the streamer when a web overlay was really switched off (no message if none was on).
        if (!webOverlayRenderer.suspendForMemory()) return
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(
                applicationContext,
                com.tgk.studio.core.i18n.TgkI18n.t(
                    "Phone RAM is low: HTML overlays turned off to keep the live running.",
                    "Phone ki RAM kam hai: live bachane ke liye HTML overlay band kiye.",
                ),
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_BROADCAST -> {
                serviceScope.launch {
                    performGracefulShutdown(reason = "notification_stop")
                }
                return START_NOT_STICKY
            }

            ACTION_TOGGLE_PRIVACY_SCREEN -> {
                val current = gamingScreencastController.state.value.privacyScreen.enabled
                gamingScreencastController.setPrivacyScreenEnabled(!current)
            }

            ACTION_PREPARE_FOREGROUND -> {
                val includeCamera = intent.getBooleanExtra(EXTRA_INCLUDE_CAMERA, false)
                val includeMic = intent.getBooleanExtra(EXTRA_INCLUDE_MICROPHONE, false)
                val includeProjection = intent.getBooleanExtra(EXTRA_INCLUDE_PROJECTION, false)
                val token = if (includeProjection) permissionManager.consumeMediaProjectionConsent() else null
                // The mediaProjection service type is only allowed while a fresh, unused consent exists. A second
                // PREPARE intent (token already consumed) used to crash with SecurityException, so in that case keep
                // the projection that is already running (or nothing to prepare) and skip promoting at all.
                if (includeProjection && token == null) return START_NOT_STICKY
                promoteToForeground(
                    statusText = if (token != null) "Screen capture ready" else "Preparing native broadcast pipeline",
                    includeCamera = includeCamera,
                    includeMic = includeMic,
                    includeProjection = token != null,
                )
                // Android 14+: getMediaProjection() needs the mediaProjection foreground service already running.
                if (token != null) acquireMediaProjection(token)
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Must be invoked ONLY after promoteToForeground(..., includeProjection = true) has completed.
     */
    fun acquireMediaProjection(token: MediaProjectionConsentToken): MediaProjection? {
        releaseMediaProjection()
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = runCatching {
            manager.getMediaProjection(token.resultCode, token.data)
        }.getOrNull()
        activeMediaProjection = projection
        permissionManager.markProjectionActive(projection != null)
        gamingScreencastController.updatePermissions(
            hasMediaProjectionConsent = projection != null,
            hasOverlayPermission = permissionManager.canDrawOverlays(),
            hasMicrophonePermission = permissionManager.refreshRuntimePermissions().microphoneGranted,
        )
        return projection
    }

    fun currentMediaProjection(): MediaProjection? = activeMediaProjection

    fun releaseMediaProjection() {
        runCatching { activeMediaProjection?.stop() }
        activeMediaProjection = null
        permissionManager.markProjectionActive(false)
        floatingOverlayManager.detach()
    }

    fun promoteToForeground(
        statusText: String,
        includeCamera: Boolean,
        includeMic: Boolean,
        includeProjection: Boolean,
    ) {
        val notification = buildNotification(statusText)
        val fgsType = computeForegroundServiceTypes(
            includeCamera = includeCamera,
            includeMic = includeMic,
            includeProjection = includeProjection,
        )
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            fgsType,
        )
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // React BEFORE Android LMK kills the live during heavy games: enable RAM saver & free WebViews on MODERATE too.
        if (level >= TRIM_MEMORY_RUNNING_MODERATE) {
            com.tgk.studio.core.media.gl.MemorySaver.active = true
            clearOtherAppsForMemory()
            dropWebOverlaysForMemory()
        }
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL) {
            reliabilityMonitor.coordinator.onMemoryPressure(
                com.tgk.studio.domain.reliability.MemoryPressureLevel.CRITICAL,
            )
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 (API 35) foreground service timeout recovery: safely stop & release hardware.
        serviceScope.launch {
            performGracefulShutdown(reason = "fgs_timeout")
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val outputsActive = multiOutputEngine.snapshot.value.statuses.values.any {
            it is OutputConnectionStatus.Live || it is OutputConnectionStatus.Connecting ||
                it is OutputConnectionStatus.Starting || it is OutputConnectionStatus.Reconnecting
        }
        if (mediaEngine.lifecycleState.value is StreamLifecycleState.Idle &&
            !outputsActive &&
            !gamingScreencastController.state.value.isScreencastActive
        ) {
            stopForegroundAndSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        reliabilityMonitor.stopMonitoring()
        floatingOverlayManager.detach()
        gamingScreencastController.stopScreencast(reason = "service_destroyed")
        serviceScope.launch {
            multiOutputEngine.stopAllOutputs("service_destroyed")
            mediaEngine.stopSession(reason = "service_destroyed")
        }
        releaseMediaProjection()
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun performGracefulShutdown(reason: String) {
        floatingOverlayManager.detach()
        gamingScreencastController.stopScreencast(reason = reason)
        reliabilityMonitor.coordinator.executeGracefulShutdown(reason) { stage ->
            when (stage) {
                com.tgk.studio.domain.reliability.GracefulShutdownStage.STOP_RTMP_TRANSPORTS -> {
                    multiOutputEngine.stopAllOutputs(reason)
                    mediaEngine.stopSession(reason = reason)
                }
                com.tgk.studio.domain.reliability.GracefulShutdownStage.RELEASE_MEDIA_PROJECTION_AND_CAMERA ->
                    releaseMediaProjection()
                com.tgk.studio.domain.reliability.GracefulShutdownStage.STOP_FOREGROUND_SERVICE ->
                    stopForegroundAndSelf()
                else -> Unit
            }
        }
    }

    private fun observeGamingScreencastState() {
        serviceScope.launch {
            combine(
                gamingScreencastController.state,
                multiOutputEngine.snapshot,
                overlaySettings.prefs,
                masterCapture.isRunningFlow,
            ) { sc, multi, prefs, masterRunning ->
                Pair(Pair(sc, multi), Pair(prefs, masterRunning))
            }.collectLatest { (statePair, optsPair) ->
                val (screencastState, multi) = statePair
                val (prefs, masterRunning) = optsPair
                // Push Privacy Screen & FLAG_SECURE states directly to the OpenGL ES compositor
                sceneCompositor.setPrivacyScreenState(
                    enabled = screencastState.privacyScreen.enabled,
                    headline = screencastState.privacyScreen.title,
                    subtitle = screencastState.privacyScreen.subtitle,
                )
                sceneCompositor.setProtectedContentSlateActive(
                    screencastState.compliance.isProtectedContentDetected &&
                        screencastState.privacyScreen.autoEngageOnProtectedContent,
                )

                // Manage SYSTEM_ALERT_WINDOW floating gaming control panel lifecycle cleanly
                val outputsBusy = multi.statuses.values.any {
                    it is OutputConnectionStatus.Starting || it is OutputConnectionStatus.Connecting ||
                        it is OutputConnectionStatus.Reconnecting || it is OutputConnectionStatus.Live
                }
                val showForScreencast = screencastState.floatingPanel.visible && screencastState.isScreencastActive
                // Go Live runs on the multi-output engine: show the floating panel over the game while live.
                // Preview before Live (Launcher "Preview" button): capture is running (masterRunning) before any output
                // starts; the same panel (with the eye) is shown over the game so the streamer can check how it looks.
                val showForLive = (outputsBusy || multi.isMasterCaptureActive || masterRunning) && prefs.enabledDuringLive
                if (showForScreencast || showForLive) {
                    floatingOverlayManager.attachIfPermitted()
                } else {
                    floatingOverlayManager.detach()
                }
            }
        }
    }

    private fun observeEngineStateForNotification() {
        serviceScope.launch {
            // Go Live runs on the multi-output engine, so its outputs count as "broadcast active" too.
            var wasActive = false
            combine(mediaEngine.lifecycleState, multiOutputEngine.snapshot, masterCapture.isRunningFlow) { state, multi, masterRunning ->
                Triple(state, multi, masterRunning)
            }.collectLatest { (state, multi, masterRunning) ->
                    val notificationManager =
                        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    val liveOutputs = multi.statuses.values.count { it is OutputConnectionStatus.Live }
                    val busyOutputs = multi.statuses.values.count {
                        it is OutputConnectionStatus.Starting ||
                            it is OutputConnectionStatus.Connecting ||
                            it is OutputConnectionStatus.Reconnecting ||
                            it is OutputConnectionStatus.Live
                    }
                    val engineBusy = state !is StreamLifecycleState.Idle
                    when {
                        state is StreamLifecycleState.Live -> {
                            wasActive = true
                            ensureStartedAsForeground()
                            notificationManager.notify(
                                NOTIFICATION_ID,
                                buildNotification("Live · ${state.endpointHost} (${state.encoderName})"),
                            )
                        }

                        state is StreamLifecycleState.Reconnecting -> {
                            wasActive = true
                            notificationManager.notify(
                                NOTIFICATION_ID,
                                buildNotification("Reconnecting (${state.attempt}/${state.maxAttempts}) · ${state.endpointHost}"),
                            )
                        }

                        state is StreamLifecycleState.Connecting -> {
                            wasActive = true
                            ensureStartedAsForeground()
                            notificationManager.notify(
                                NOTIFICATION_ID,
                                buildNotification("Connecting to ${state.endpointHost}"),
                            )
                        }

                        busyOutputs > 0 -> {
                            wasActive = true
                            ensureStartedAsForeground()
                            val text = if (liveOutputs > 0) {
                                "Live · $liveOutputs output(s)"
                            } else {
                                "Connecting $busyOutputs output(s)…"
                            }
                            notificationManager.notify(NOTIFICATION_ID, buildNotification(text))
                        }

                        masterRunning -> {
                            wasActive = true
                            ensureStartedAsForeground()
                            notificationManager.notify(
                                NOTIFICATION_ID,
                                buildNotification("Preview active · open your game and tap the eye in the TGK panel"),
                            )
                        }

                        !engineBusy -> {
                            // Only tear down after something was actually running: this flow also emits
                            // Idle right after the service is created, before a broadcast has started.
                            if (wasActive && !gamingScreencastController.state.value.isScreencastActive) {
                                wasActive = false
                                releaseMediaProjection()
                                ServiceCompat.stopForeground(
                                    this@BroadcastForegroundService,
                                    ServiceCompat.STOP_FOREGROUND_REMOVE,
                                )
                                stopSelf() // also ends the "started" state set by ensureStartedAsForeground()
                            }
                        }

                        else -> Unit
                    }
                }
        }
    }

    /**
     * The activity only *binds* to this service, so nothing keeps a broadcast alive once the app is
     * backgrounded. When a session starts, start the service for real and promote it to the foreground
     * (camera/microphone types are only included for permissions that are actually granted).
     */
    private fun ensureStartedAsForeground() {
        val intent = Intent(this, BroadcastForegroundService::class.java)
            .setAction(ACTION_PREPARE_FOREGROUND)
            .putExtra(EXTRA_INCLUDE_CAMERA, true)
            .putExtra(EXTRA_INCLUDE_MICROPHONE, true)
            .putExtra(EXTRA_INCLUDE_PROJECTION, activeMediaProjection != null)
        runCatching { androidx.core.content.ContextCompat.startForegroundService(this, intent) }
    }

    private fun computeForegroundServiceTypes(
        includeCamera: Boolean,
        includeMic: Boolean,
        includeProjection: Boolean,
    ): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        val perms = permissionManager.refreshRuntimePermissions()
        var type = 0
        if (includeProjection) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (includeCamera && perms.cameraGranted) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            if (includeMic && perms.microphoneGranted) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        }
        return type
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TGK STUDIO Live Broadcast",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Active camera, screen capture, and live streaming session status"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val privacyIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, BroadcastForegroundService::class.java).apply {
                action = ACTION_TOGGLE_PRIVACY_SCREEN
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BroadcastForegroundService::class.java).apply {
                action = ACTION_STOP_BROADCAST
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TGK STUDIO")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_lock_lock, "Privacy", privacyIntent)
            .addAction(android.R.drawable.ic_media_pause, "Stop Broadcast", stopIntent)
            .build()
    }

    private fun stopForegroundAndSelf() {
        floatingOverlayManager.detach()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val CHANNEL_ID = "tgk_studio_broadcast_channel"
        const val NOTIFICATION_ID = 4101
        const val ACTION_PREPARE_FOREGROUND = "com.tgk.studio.action.PREPARE_FOREGROUND"
        const val ACTION_STOP_BROADCAST = "com.tgk.studio.action.STOP_BROADCAST"
        const val ACTION_TOGGLE_PRIVACY_SCREEN = "com.tgk.studio.action.TOGGLE_PRIVACY_SCREEN"
        const val EXTRA_INCLUDE_CAMERA = "extra_include_camera"
        const val EXTRA_INCLUDE_MICROPHONE = "extra_include_microphone"
        const val EXTRA_INCLUDE_PROJECTION = "extra_include_projection"
    }
}
