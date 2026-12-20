package com.tgk.studio.core.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class PcmAudioChunk(
    val samples: ShortArray,
    val sampleRateHz: Int,
    val channelCount: Int,
    val presentationTimeUs: Long,
    val rmsDbfs: Float,
)

/**
 * Native Android AudioRecord microphone capture manager.
 * Supports explicit RECORD_AUDIO permission gating, preferred USB/Bluetooth/built-in
 * AudioDeviceInfo selection, RMS level metering, and guaranteed AudioRecord stop/release.
 */
class AudioRecordCaptureEngine(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val running = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var aec: android.media.audiofx.AcousticEchoCanceler? = null
    private var ns: android.media.audiofx.NoiseSuppressor? = null
    private var captureJob: Job? = null

    fun listInputDevices(): List<AudioDeviceInfo> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return emptyList()
        return audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).toList()
    }

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        sampleRateHz: Int = 48_000,
        channelCount: Int = 2,
        preferredDeviceId: Int? = null,
        onChunk: (PcmAudioChunk) -> Unit,
        onError: (TgkError) -> Unit,
    ): TgkResult<Unit> {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "RECORD_AUDIO_PERMISSION_DENIED",
                    userMessage = "Microphone permission is required to capture audio.",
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
                    code = "AUDIO_RECORD_UNSUPPORTED_FORMAT",
                    userMessage = "Device AudioRecord does not support ${sampleRateHz}Hz PCM capture.",
                ),
            )
        }

        return try {
            val bufferBytes = maxOf(minBufBytes * 2, FRAME_SAMPLES * channelCount * 2)
            val record = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRateHz)
                        .setChannelMask(channelMask)
                        .build(),
                )
                .setBufferSizeInBytes(bufferBytes)
                .build()

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return TgkResult.Failure(
                    TgkError.Hardware(
                        code = "AUDIO_RECORD_INIT_FAILED",
                        userMessage = "AudioRecord failed to initialize on this device.",
                    ),
                )
            }

            if (preferredDeviceId != null) {
                listInputDevices()
                    .firstOrNull { it.id == preferredDeviceId }
                    ?.let { record.preferredDevice = it }
            }

            // Full-range mic (not the narrow "phone call" source) with the phone's own echo
            // canceller + noise suppressor when it has them, so the game from the speaker is not doubled.
            attachVoiceEffects(record.audioSessionId)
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
                            val rms = AudioPcmMixer.computeRmsDbfs(slice)
                            onChunk(
                                PcmAudioChunk(
                                    samples = slice,
                                    sampleRateHz = sampleRateHz,
                                    channelCount = channelCount,
                                    presentationTimeUs = System.nanoTime() / 1_000L,
                                    rmsDbfs = rms,
                                ),
                            )
                        }

                        readCount < 0 -> {
                            onError(
                                TgkError.Hardware(
                                    code = "AUDIO_RECORD_READ_ERROR",
                                    userMessage = "Microphone read interrupted (code=$readCount).",
                                ),
                            )
                            break
                        }
                    }
                }
            }
            TgkResult.Success(Unit)
        } catch (_: Exception) {
            stopAndRelease()
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "AUDIO_RECORD_START_FAILED",
                    userMessage = "Unable to start microphone capture.",
                ),
            )
        }
    }

    private fun attachVoiceEffects(sessionId: Int) {
        runCatching {
            if (android.media.audiofx.AcousticEchoCanceler.isAvailable()) {
                aec = android.media.audiofx.AcousticEchoCanceler.create(sessionId)?.also { it.enabled = true }
            }
        }
        runCatching {
            if (android.media.audiofx.NoiseSuppressor.isAvailable()) {
                ns = android.media.audiofx.NoiseSuppressor.create(sessionId)?.also { it.enabled = true }
            }
        }
    }

    private fun releaseVoiceEffects() {
        runCatching { aec?.release() }
        runCatching { ns?.release() }
        aec = null
        ns = null
    }

    fun stopAndRelease() {
        releaseVoiceEffects()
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
