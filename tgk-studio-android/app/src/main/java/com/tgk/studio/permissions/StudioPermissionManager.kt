package com.tgk.studio.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.tgk.studio.domain.creator.LocalMediaPermissionState
import com.tgk.studio.domain.gaming.ScreencastCaptureMode
import com.tgk.studio.domain.streaming.StreamSessionConfig
import com.tgk.studio.domain.streaming.VideoSourceKind
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class MediaProjectionConsentToken(
    val resultCode: Int,
    val data: Intent,
    val captureMode: ScreencastCaptureMode = ScreencastCaptureMode.FULL_SCREEN,
)

data class StudioPermissionSnapshot(
    val cameraGranted: Boolean = false,
    val microphoneGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val bluetoothConnectGranted: Boolean = true,
    val overlayPermissionGranted: Boolean = false,
    val hasMediaProjectionConsent: Boolean = false,
    val selectedAppCaptureSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
)

data class PermissionPreflightResult(
    val missingRuntimePermissions: List<String>,
    val needsMediaProjectionConsent: Boolean,
    val needsOverlayPermission: Boolean = false,
) {
    val isSatisfied: Boolean
        get() = missingRuntimePermissions.isEmpty() && !needsMediaProjectionConsent && !needsOverlayPermission
}

/**
 * Explicit Android runtime permission, SYSTEM_ALERT_WINDOW overlay permission, and
 * MediaProjection user-consent coordinator.
 *
 * - Uses MediaProjectionConfig.createConfigForUserChoice() on Android 14+ (API 34+) when
 *   Selected App capture is requested, and MediaProjectionConfig.createConfigForDefaultDisplay()
 *   for Full Screen capture.
 * - Never bypasses consent checks or fakes permission grants.
 */
sealed interface StudioPermissionRequest {
    data class RuntimePermissions(val permissions: List<String>) : StudioPermissionRequest
    data object ScreenCapture : StudioPermissionRequest
}

@Singleton
class StudioPermissionManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val _snapshot = MutableStateFlow(readCurrentSnapshot(hasConsent = false))
    val snapshot: StateFlow<StudioPermissionSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var projectionConsentToken: MediaProjectionConsentToken? = null

    /** True while the broadcast service holds a live MediaProjection (consent tokens are single-use). */
    @Volatile
    private var projectionActive: Boolean = false

    private val _requests = MutableSharedFlow<StudioPermissionRequest>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Asks the host activity to show an OS permission / consent dialog (engine and UI have no Activity). */
    val requests: SharedFlow<StudioPermissionRequest> = _requests.asSharedFlow()

    fun requestRuntimePermissions(permissions: List<String>) {
        if (permissions.isNotEmpty()) _requests.tryEmit(StudioPermissionRequest.RuntimePermissions(permissions.distinct()))
    }

    fun requestScreenCapture() {
        _requests.tryEmit(StudioPermissionRequest.ScreenCapture)
    }

    fun markProjectionActive(active: Boolean) {
        projectionActive = active
        refreshRuntimePermissions()
    }

    fun supportsSelectedAppCapture(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    fun canDrawOverlays(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

    fun createOverlayPermissionIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun refreshRuntimePermissions(): StudioPermissionSnapshot {
        val updated = readCurrentSnapshot(hasConsent = projectionConsentToken != null || projectionActive)
        _snapshot.value = updated
        return updated
    }

    fun createScreenCaptureConsentIntent(
        captureMode: ScreencastCaptureMode = ScreencastCaptureMode.FULL_SCREEN,
    ): Intent {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val config = when (captureMode) {
                ScreencastCaptureMode.SELECTED_APP ->
                    MediaProjectionConfig.createConfigForUserChoice()
                ScreencastCaptureMode.FULL_SCREEN ->
                    MediaProjectionConfig.createConfigForDefaultDisplay()
            }
            manager.createScreenCaptureIntent(config)
        } else {
            manager.createScreenCaptureIntent()
        }
    }

    fun recordMediaProjectionConsent(
        resultCode: Int,
        data: Intent?,
        captureMode: ScreencastCaptureMode = ScreencastCaptureMode.FULL_SCREEN,
    ) {
        projectionConsentToken = if (resultCode == Activity.RESULT_OK && data != null) {
            MediaProjectionConsentToken(resultCode, Intent(data), captureMode)
        } else {
            null
        }
        refreshRuntimePermissions()
    }

    fun hasPendingMediaProjectionConsent(): Boolean = projectionConsentToken != null

    fun consumeMediaProjectionConsent(): MediaProjectionConsentToken? {
        // Android 14+ treats MediaProjection consent tokens as single-use; clear upon consumption.
        val token = projectionConsentToken
        projectionConsentToken = null
        refreshRuntimePermissions()
        return token
    }

    fun evaluatePreflight(
        config: StreamSessionConfig,
        requireFloatingOverlay: Boolean = false,
    ): PermissionPreflightResult {
        val current = refreshRuntimePermissions()
        val missing = mutableListOf<String>()

        if (config.videoSource != VideoSourceKind.SCREEN_CAPTURE && !current.cameraGranted) {
            missing += Manifest.permission.CAMERA
        }
        if ((config.audioCapture.enableMicrophone || config.audioCapture.enableInternalAudio) &&
            !current.microphoneGranted
        ) {
            missing += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !current.notificationsGranted) {
            missing += Manifest.permission.POST_NOTIFICATIONS
        }

        val requiresProjection = config.videoSource == VideoSourceKind.SCREEN_CAPTURE ||
            config.audioCapture.enableInternalAudio

        return PermissionPreflightResult(
            missingRuntimePermissions = missing,
            needsMediaProjectionConsent = requiresProjection && !current.hasMediaProjectionConsent,
            needsOverlayPermission = requireFloatingOverlay && !current.overlayPermissionGranted,
        )
    }

    private fun readCurrentSnapshot(hasConsent: Boolean): StudioPermissionSnapshot =
        StudioPermissionSnapshot(
            cameraGranted = isGranted(Manifest.permission.CAMERA),
            microphoneGranted = isGranted(Manifest.permission.RECORD_AUDIO),
            notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                isGranted(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                true
            },
            bluetoothConnectGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                isGranted(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                true
            },
            overlayPermissionGranted = canDrawOverlays(),
            hasMediaProjectionConsent = hasConsent,
            selectedAppCaptureSupported = supportsSelectedAppCapture(),
        )

    fun readLocalMediaPermissions(): LocalMediaPermissionState =
        LocalMediaPermissionState(
            androidApiLevel = Build.VERSION.SDK_INT,
            readMediaImages = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                isGranted(Manifest.permission.READ_MEDIA_IMAGES),
            readMediaVideo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                isGranted(Manifest.permission.READ_MEDIA_VIDEO),
            readMediaAudio = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                isGranted(Manifest.permission.READ_MEDIA_AUDIO),
            readMediaVisualUserSelected = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED),
            legacyReadExternalStorage = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                isGranted(Manifest.permission.READ_EXTERNAL_STORAGE),
        )

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
