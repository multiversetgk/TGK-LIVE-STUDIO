package com.tgk.studio

import com.tgk.studio.core.i18n.TgkI18n
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.res.Configuration
import android.os.Bundle
import android.os.Build
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.tgk.studio.core.ui.theme.TgkTheme
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.engine.AndroidMultiOutputMasterCapture
import com.tgk.studio.engine.TgkMediaEngine
import com.tgk.studio.navigation.TgkStudioRoot
import com.tgk.studio.permissions.StudioPermissionManager
import com.tgk.studio.permissions.StudioPermissionRequest
import com.tgk.studio.service.BroadcastForegroundService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var permissionManager: StudioPermissionManager
    @Inject lateinit var mediaEngine: TgkMediaEngine
    @Inject lateinit var multiOutputMasterCapture: AndroidMultiOutputMasterCapture
    @Inject lateinit var audioMixerEngine: AudioMixerEngine

    private var broadcastService: BroadcastForegroundService? = null
    private var serviceBound: Boolean = false

    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionManager.refreshRuntimePermissions()
        audioMixerEngine.onPermissionsUpdated()
    }

    private val mediaProjectionConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        permissionManager.recordMediaProjectionConsent(result.resultCode, result.data)
        handOverProjectionConsent()
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as? BroadcastForegroundService.LocalBinder ?: return
            broadcastService = localBinder.getService()
            serviceBound = true
            mediaEngine.attachHostProviders(
                lifecycleOwner = { this@MainActivity },
                mediaProjection = { broadcastService?.currentMediaProjection() },
            )
            multiOutputMasterCapture.attachHostProviders(
                lifecycleOwner = { this@MainActivity },
                mediaProjection = { broadcastService?.currentMediaProjection() },
            )
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            serviceBound = false
            broadcastService = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                permissionManager.requests.collect { request ->
                    when (request) {
                        is StudioPermissionRequest.RuntimePermissions ->
                            requestMissingPermissions(request.permissions)
                        StudioPermissionRequest.ScreenCapture -> requestScreenCaptureConsent()
                    }
                }
            }
        }
        if (savedInstanceState == null) requestBasicPermissionsOnFirstLaunch()

        setContent {
            val windowSizeClass = calculateWindowSizeClass(activity = this)
            val configuration = LocalConfiguration.current
            val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            TgkTheme {
                var crashText by remember { mutableStateOf(CrashLog.consume(this@MainActivity)) }
                crashText?.let { text ->
                    AlertDialog(
                        onDismissRequest = { crashText = null },
                        confirmButton = { TextButton(onClick = { crashText = null }) { Text(TgkI18n.t("OK", "Theek hai")) } },
                        title = { Text(TgkI18n.t("The app closed unexpectedly last time", "Pichhli baar app achanak band hua")) },
                        text = {
                            SelectionContainer {
                                Text(text, fontSize = androidx.compose.ui.unit.TextUnit(10f, androidx.compose.ui.unit.TextUnitType.Sp), modifier = Modifier.verticalScroll(rememberScrollState()))
                            }
                        },
                    )
                }
                TgkStudioRoot(
                    windowWidthSizeClass = windowSizeClass.widthSizeClass,
                    windowHeightSizeClass = windowSizeClass.heightSizeClass,
                    isLandscape = isLandscape,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        permissionManager.refreshRuntimePermissions()
        bindService(
            Intent(this, BroadcastForegroundService::class.java),
            serviceConnection,
            Context.BIND_AUTO_CREATE,
        )
    }

    override fun onStop() {
        if (serviceBound) {
            unbindService(serviceConnection)
            serviceBound = false
        }
        broadcastService = null
        super.onStop()
    }

    private fun requestBasicPermissionsOnFirstLaunch() {
        val snapshot = permissionManager.refreshRuntimePermissions()
        val missing = buildList {
            if (!snapshot.cameraGranted) add(android.Manifest.permission.CAMERA)
            if (!snapshot.microphoneGranted) add(android.Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !snapshot.notificationsGranted) {
                add(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        requestMissingPermissions(missing)
    }

    /**
     * Android 14+ requires the media-projection foreground service type to be active *before*
     * getMediaProjection(): promote first, then give the single-use consent token to the service.
     */
    /**
     * The consent token is consumed by the service itself (see BroadcastForegroundService.onStartCommand) so the
     * MediaProjection always lives in the *running* service instance. Using a bound reference here was unsafe:
     * the consent dialog stops this activity, which unbinds (and destroys) the service, so a stale reference
     * received the projection and the capture source later found none.
     */
    private fun handOverProjectionConsent() {
        if (!permissionManager.hasPendingMediaProjectionConsent()) return
        ContextCompat.startForegroundService(
            this,
            Intent(this, BroadcastForegroundService::class.java)
                .setAction(BroadcastForegroundService.ACTION_PREPARE_FOREGROUND)
                .putExtra(BroadcastForegroundService.EXTRA_INCLUDE_PROJECTION, true)
                .putExtra(BroadcastForegroundService.EXTRA_INCLUDE_MICROPHONE, true),
        )
    }

    fun requestMissingPermissions(permissions: List<String>) {
        if (permissions.isNotEmpty()) {
            runtimePermissionLauncher.launch(permissions.toTypedArray())
        }
    }

    fun requestScreenCaptureConsent() {
        mediaProjectionConsentLauncher.launch(
            // Entire screen (default): TGK launches the chosen game itself after this dialog, so a single-app capture
            // would be locked to TGK / a not-yet-open game and the live would be blank. "User choice" (single app,
            // Prism style) stays available through Settings > Live.
            permissionManager.createScreenCaptureConsentIntent(
                if (com.tgk.studio.core.ui.settings.TgkSettings.captureEntireScreen(this)) {
                    com.tgk.studio.domain.gaming.ScreencastCaptureMode.FULL_SCREEN
                } else {
                    com.tgk.studio.domain.gaming.ScreencastCaptureMode.SELECTED_APP
                },
            ),
        )
    }
}
