package com.tgk.studio.engine

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.coroutines.DispatcherProvider
import com.tgk.studio.core.media.codec.EncoderCapabilityProvider
import com.tgk.studio.core.media.codec.HardwareEncoderQuotaManager
import com.tgk.studio.core.media.codec.VideoEncoderCapability
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.streaming.AudioCaptureSelection
import com.tgk.studio.domain.streaming.BroadcastTargetSpec
import com.tgk.studio.domain.streaming.StreamLifecycleState
import com.tgk.studio.domain.streaming.StreamSessionConfig
import com.tgk.studio.domain.streaming.VideoEncodeRequest
import com.tgk.studio.domain.streaming.VideoSourceKind
import com.tgk.studio.permissions.PermissionPreflightResult
import com.tgk.studio.permissions.StudioPermissionManager
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.mockk.verify
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TgkMediaEnginePermissionAndCleanupTest {

    @Test
    fun `startSession blocks and enters AwaitingPermissions when MediaProjection consent is missing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val default: CoroutineDispatcher = dispatcher
        }
        val context = mockk<Context>(relaxed = true)
        val permissionManager = mockk<StudioPermissionManager>()
        val secretStore = mockk<KeystoreSecretStore>()
        val quotaManager = HardwareEncoderQuotaManager(
            object : EncoderCapabilityProvider {
                override fun discoverVideoEncoders(mimeType: String): List<VideoEncoderCapability> = emptyList()
            },
        )

        val config = StreamSessionConfig(
            videoSource = VideoSourceKind.SCREEN_CAPTURE,
            videoEncode = VideoEncodeRequest(),
            audioCapture = AudioCaptureSelection(enableMicrophone = true, enableInternalAudio = true),
            target = BroadcastTargetSpec(
                destinationId = "yt-1",
                ingestUrl = "rtmps://a.rtmps.youtube.com/live2",
                keystoreSecretAlias = "alias_1",
                encryptedStreamKey = "ciphertext",
            ),
        )

        every { permissionManager.evaluatePreflight(config) } returns PermissionPreflightResult(
            missingRuntimePermissions = listOf("android.permission.RECORD_AUDIO"),
            needsMediaProjectionConsent = true,
        )
        every { permissionManager.requestRuntimePermissions(any()) } just Runs
        every { permissionManager.requestScreenCapture() } just Runs

        val engine = TgkMediaEngine(
            context = context,
            dispatchers = dispatchers,
            permissionManager = permissionManager,
            quotaManager = quotaManager,
            secretStore = secretStore,
        )

        val result = engine.startSession(config)
        assertThat(result).isInstanceOf(TgkResult.Failure::class.java)
        val state = engine.lifecycleState.value
        assertThat(state).isInstanceOf(StreamLifecycleState.AwaitingPermissions::class.java)
        val awaiting = state as StreamLifecycleState.AwaitingPermissions
        assertThat(awaiting.requiresMediaProjectionConsent).isTrue()
        assertThat(awaiting.missingPermissions).contains("android.permission.RECORD_AUDIO")
        // The engine has no Activity: it must ask the host to show the OS dialog (permissions first).
        verify(exactly = 1) { permissionManager.requestRuntimePermissions(listOf("android.permission.RECORD_AUDIO")) }
        verify(exactly = 0) { permissionManager.requestScreenCapture() }
        assertThat(quotaManager.activeReservationCount()).isEqualTo(0)

        // Safe idempotent stop returns cleanly to Idle
        val stopResult = engine.stopSession()
        assertThat(stopResult).isInstanceOf(TgkResult.Success::class.java)
        assertThat(engine.lifecycleState.value).isEqualTo(StreamLifecycleState.Idle)
    }
}
