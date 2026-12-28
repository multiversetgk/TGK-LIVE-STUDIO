package com.tgk.studio.core.media.codec

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.streaming.VideoEncodeRequest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class EncodedVideoPacket(
    val data: ByteArray,
    val presentationTimeUs: Long,
    val isKeyFrame: Boolean,
    val isCodecConfig: Boolean,
)

/**
 * Independent Video Encoding Layer built on Android MediaCodec hardware encoders.
 * Discovers hardware capability via HardwareEncoderQuotaManager, handles MediaCodec.CodecException
 * including ERROR_INSUFFICIENT_RESOURCE (encoder exhaustion), and guarantees Surface & codec release.
 */
class MediaCodecVideoEncoder(
    private val quotaManager: HardwareEncoderQuotaManager,
) {
    private val running = AtomicBoolean(false)
    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var callbackThread: HandlerThread? = null
    private var reservationId: String? = null
    private var activeCapability: VideoEncoderCapability? = null

    val encoderName: String?
        get() = activeCapability?.codecName

    val isHardwareAccelerated: Boolean
        get() = activeCapability?.isHardwareAccelerated ?: false

    fun start(
        request: VideoEncodeRequest,
        onPacket: (EncodedVideoPacket) -> Unit,
        onError: (TgkError) -> Unit,
    ): TgkResult<Surface> {
        stopAndRelease()

        val id = "vid-${UUID.randomUUID()}"
        val reservationResult = quotaManager.acquireEncoder(
            reservationId = id,
            requestedWidth = request.width,
            requestedHeight = request.height,
            requestedBitrateBps = request.bitrateBps,
            mimeType = MediaFormat.MIMETYPE_VIDEO_AVC,
            allowSoftwareFallback = request.allowSoftwareFallback,
        )

        val reservation = when (reservationResult) {
            is TgkResult.Failure -> return reservationResult
            is TgkResult.Success -> reservationResult.data
        }

        reservationId = reservation.reservationId
        activeCapability = reservation.capability

        return try {
            val mediaCodec = MediaCodec.createByCodecName(reservation.capability.codecName)
            val format = createBaseFormat(reservation.capability.mimeType, request)
            val lowLatencyFormat = createBaseFormat(reservation.capability.mimeType, request).apply {
                setInteger(MediaFormat.KEY_PRIORITY, 0) // 0 = realtime priority
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    setInteger(MediaFormat.KEY_LATENCY, 0)
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                }
            }

            val thread = HandlerThread("TgkVideoEncoderCb").apply { start() }
            callbackThread = thread

            mediaCodec.setCallback(
                object : MediaCodec.Callback() {
                    override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
                        // Surface-input mode does not use ByteBuffer input queues.
                    }

                    override fun onOutputBufferAvailable(
                        codec: MediaCodec,
                        index: Int,
                        info: MediaCodec.BufferInfo,
                    ) {
                        if (!running.get()) {
                            runCatching { codec.releaseOutputBuffer(index, false) }
                            return
                        }
                        runCatching {
                            val outBuffer = codec.getOutputBuffer(index)
                            if (outBuffer != null && info.size > 0) {
                                outBuffer.position(info.offset)
                                outBuffer.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                outBuffer.get(bytes)
                                val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                val isKey = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                                onPacket(
                                    EncodedVideoPacket(
                                        data = bytes,
                                        presentationTimeUs = info.presentationTimeUs,
                                        isKeyFrame = isKey,
                                        isCodecConfig = isConfig,
                                    ),
                                )
                            }
                        }.also {
                            runCatching { codec.releaseOutputBuffer(index, false) }
                        }
                    }

                    override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                        val exhausted = e.errorCode == MediaCodec.CodecException.ERROR_INSUFFICIENT_RESOURCE
                        val error = TgkError.Hardware(
                            code = if (exhausted) "ENCODER_EXHAUSTED" else "VIDEO_ENCODER_ERROR",
                            userMessage = if (exhausted) {
                                "Hardware video encoder resources were reclaimed by the system."
                            } else {
                                "Hardware video encoder failed (recoverable=${e.isRecoverable})."
                            },
                        )
                        stopAndRelease()
                        onError(error)
                    }

                    override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                        // SPS/PPS are also emitted in BUFFER_FLAG_CODEC_CONFIG packets.
                    }
                },
                Handler(thread.looper),
            )

            try {
                mediaCodec.configure(lowLatencyFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (_: Exception) {
                // Some older hardware codecs reject optional latency/B-frame keys; fall back to baseline format.
                mediaCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            val surface = mediaCodec.createInputSurface()
            mediaCodec.start()

            codec = mediaCodec
            inputSurface = surface
            running.set(true)
            TgkResult.Success(surface)
        } catch (ce: MediaCodec.CodecException) {
            stopAndRelease()
            val exhausted = ce.errorCode == MediaCodec.CodecException.ERROR_INSUFFICIENT_RESOURCE
            TgkResult.Failure(
                TgkError.Hardware(
                    code = if (exhausted) "ENCODER_EXHAUSTED" else "VIDEO_ENCODER_CONFIGURE_FAILED",
                    userMessage = if (exhausted) {
                        "Hardware encoder limit reached on this device."
                    } else {
                        "Failed to configure hardware video encoder ${reservation.capability.codecName}."
                    },
                ),
            )
        } catch (_: Exception) {
            stopAndRelease()
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "VIDEO_ENCODER_INIT_FAILED",
                    userMessage = "Unable to start MediaCodec video encoder.",
                ),
            )
        }
    }

    /** Live bitrate change (no restart). Ignored when the encoder is not running. */
    fun setBitrate(bitrateBps: Int) {
        if (!running.get()) return
        val params = android.os.Bundle().apply {
            putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bitrateBps)
        }
        runCatching { codec?.setParameters(params) }
    }

    fun requestKeyFrame() {
        if (!running.get()) return
        val params = android.os.Bundle().apply {
            putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
        }
        runCatching { codec?.setParameters(params) }
    }

    private fun createBaseFormat(mimeType: String, request: VideoEncodeRequest): MediaFormat =
        MediaFormat.createVideoFormat(mimeType, request.width, request.height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
            )
            setInteger(MediaFormat.KEY_BIT_RATE, request.bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, request.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, request.keyframeIntervalSeconds)
            setInteger(
                MediaFormat.KEY_BITRATE_MODE,
                MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR,
            )
        }

    fun stopAndRelease() {
        running.set(false)
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null

        runCatching { inputSurface?.release() }
        inputSurface = null

        callbackThread?.quitSafely()
        callbackThread = null

        reservationId?.let { quotaManager.releaseEncoder(it) }
        reservationId = null
        activeCapability = null
    }
}
