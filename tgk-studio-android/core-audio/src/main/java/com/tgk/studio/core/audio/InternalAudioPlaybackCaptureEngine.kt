package com.tgk.studio.core.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Build
import androidx.core.content.ContextCompat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native Android 10+ (API 29+) AudioPlaybackCapture engine for internal game/media audio.
 * Strictly honors Android platform rules:
 * - Requires RECORD_AUDIO permission and an active user-consented MediaProjection token.
 * - Only captures apps that permit playback capture (USAGE_GAME, USAGE_MEDIA, USAGE_UNKNOWN);
 *   apps declaring android:allowAudioPlaybackCapture="false" remain silent per OS policy.
 */
class InternalAudioPlaybackCaptureEngine(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val running = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var captureJob: Job? = null

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        mediaProjection: MediaProjection?,
        sampleRateHz: Int = 48_000,
        channelCount: Int = 2,
        onChunk: (PcmAudioChunk) -> Unit,
        onError: (TgkError) -> Unit,
    ): TgkResult<Unit> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "INTERNAL_AUDIO_API_UNSUPPORTED",
                    userMessage = "Internal device audio capture requires Android 10 (API 29) or higher.",
                ),
            )
        }

        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "RECORD_AUDIO_PERMISSION_DENIED",
                    userMessage = "RECORD_AUDIO permission is required for AudioPlaybackCapture.",
                ),
            )
        }

        if (mediaProjection == null) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "MEDIA_PROJECTION_REQUIRED_FOR_INTERNAL_AUDIO",
                    userMessage = "Internal device audio requires an active MediaProjection session.",
                ),
            )
        }

        stopAndRelease()

        val channelMask = if (channelCount == 1) {
            AudioFormat.CHANNEL_IN_MONO
        } else {
            AudioFormat.CHANNEL_IN_STEREO
        }
        val minBufBytes = AudioRecord.getMinBufferSize(
            sampleRateHz,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBufBytes <= 0) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "INTERNAL_AUDIO_UNSUPPORTED_FORMAT",
                    userMessage = "Unsupported PCM format for internal AudioPlaybackCapture.",
                ),
            )
        }

        return try {
            val playbackConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val audioFormat = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRateHz)
                .setChannelMask(channelMask)
                .build()

            val record = AudioRecord.Builder()
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(maxOf(minBufBytes * 2, FRAME_SAMPLES * channelCount * 2))
                .setAudioPlaybackCaptureConfig(playbackConfig)
                .build()

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return TgkResult.Failure(
                    TgkError.Hardware(
                        code = "INTERNAL_AUDIO_INIT_FAILED",
                        userMessage = "AudioPlaybackCapture failed to initialize.",
                    ),
                )
            }

            record.startRecording()
            audioRecord = record
            running.set(true)

            captureJob = scope.launch(ioDispatcher) {
                val readBuffer = ShortArray(FRAME_SAMPLES * channelCount)
                while (isActive && running.get()) {
                    val readCount = record.read(readBuffer, 0, readBuffer.size)
                    when {
                        readCount > 0 -> {
                            val slice = readBuffer.copyOf(readCount)
                            onChunk(
                                PcmAudioChunk(
                                    samples = slice,
                                    sampleRateHz = sampleRateHz,
                                    channelCount = channelCount,
                                    presentationTimeUs = System.nanoTime() / 1_000L,
                                    rmsDbfs = AudioPcmMixer.computeRmsDbfs(slice),
                                ),
                            )
                        }

                        readCount < 0 -> {
                            onError(
                                TgkError.Hardware(
                                    code = "INTERNAL_AUDIO_READ_ERROR",
                                    userMessage = "Internal audio capture interrupted (code=$readCount).",
                                ),
                            )
                            break
                        }
                    }
                }
            }
            TgkResult.Success(Unit)
        } catch (_: SecurityException) {
            stopAndRelease()
            TgkResult.Failure(
                TgkError.Authentication(
                    code = "INTERNAL_AUDIO_SECURITY_ERROR",
                    userMessage = "OS denied AudioPlaybackCapture; ensure mediaProjection foreground service is active.",
                ),
            )
        } catch (_: Exception) {
            stopAndRelease()
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "INTERNAL_AUDIO_START_FAILED",
                    userMessage = "Unable to start internal device audio capture.",
                ),
            )
        }
    }

    fun stopAndRelease() {
        running.set(false)
        captureJob?.cancel()
        captureJob = null
        val record = audioRecord
        audioRecord = null
        if (record != null) {
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            }
            runCatching { record.release() }
        }
    }

    private companion object {
        const val FRAME_SAMPLES = 1024
    }
}
