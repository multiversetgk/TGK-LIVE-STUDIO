package com.tgk.studio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.res.Configuration
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.ui.platform.LocalConfiguration
import com.tgk.studio.core.ui.theme.TgkTheme
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.engine.AndroidMultiOutputMasterCapture
import com.tgk.studio.engine.TgkMediaEngine
import com.tgk.studio.navigation.TgkStudioRoot
import com.tgk.studio.permissions.StudioPermissionManager
import com.tgk.studio.service.BroadcastForegroundService
import dagger.hilt.android.AndroidEntryPoint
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

        setContent {
            val windowSizeClass = calculateWindowSizeClass(activity = this)
            val configuration = LocalConfiguration.current
            val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            TgkTheme {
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
        super.onStop()
    }

    fun requestMissingPermissions(permissions: List<String>) {
        if (permissions.isNotEmpty()) {
            runtimePermissionLauncher.launch(permissions.toTypedArray())
        }
    }

    fun requestScreenCaptureConsent() {
        mediaProjectionConsentLauncher.launch(
            permissionManager.createScreenCaptureConsentIntent(),
        )
    }
}
