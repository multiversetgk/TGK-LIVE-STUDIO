package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.recording.RecordingPaths
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.MultiOutputEngineSnapshot
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputEncodingProfile
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.multioutput.StreamSecretProtector
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Starts/stops the local MP4 recording output on the multi-output engine. Shared by the Live screen and the
 * floating game panel so both control the same real recording.
 */
@Singleton
class LocalRecordingController @Inject constructor(
    private val engine: MultiOutputEngine,
    private val secretProtector: StreamSecretProtector,
) {
    fun isRecording(snapshot: MultiOutputEngineSnapshot): Boolean {
        val local = snapshot.destinations.firstOrNull { it.adapterKey == RecordingPaths.ADAPTER_KEY } ?: return false
        return when (snapshot.statuses[local.id]) {
            is OutputConnectionStatus.Starting, is OutputConnectionStatus.Connecting,
            is OutputConnectionStatus.Reconnecting, is OutputConnectionStatus.Live,
            -> true
            else -> false
        }
    }

    suspend fun stop() {
        val local = engine.snapshot.value.destinations.firstOrNull { it.adapterKey == RecordingPaths.ADAPTER_KEY } ?: return
        engine.stopOutput(local.id, "user_stopped_recording")
    }

    /** Creates the local MP4 destination if needed (720p / 5 Mbps) and starts it. */
    suspend fun start(): TgkResult<Unit> {
        val existing = engine.snapshot.value.destinations.firstOrNull { it.adapterKey == RecordingPaths.ADAPTER_KEY }
        val id = existing?.id ?: run {
            val newId = "out-${UUID.randomUUID().toString().substring(0, 8)}"
            val alias = "tgk_stream_key_$newId"
            val encrypted = when (val enc = secretProtector.encryptStreamKey(alias, "local")) {
                is TgkResult.Failure -> return enc
                is TgkResult.Success -> enc.data
            }
            val cfg = OutputDestinationConfig(
                id = newId,
                displayName = "Local MP4 Recording",
                platform = DestinationPlatform.CUSTOM_ADAPTER,
                adapterKey = RecordingPaths.ADAPTER_KEY,
                accountOrPageId = "local",
                ingestUrl = RecordingPaths.LOCAL_URL,
                keystoreSecretAlias = alias,
                encryptedStreamKey = encrypted,
                profile = OutputEncodingProfile(
                    orientation = OutputOrientation.LANDSCAPE_16_9,
                    resolution = OutputResolution(1280, 720),
                    fps = 30,
                    videoBitrateBps = 5_000_000,
                ),
                selectedForBatchStart = false,
            )
            when (val added = engine.addDestination(cfg)) {
                is TgkResult.Failure -> return added
                is TgkResult.Success -> newId
            }
        }
        return engine.startOutput(id)
    }
}
