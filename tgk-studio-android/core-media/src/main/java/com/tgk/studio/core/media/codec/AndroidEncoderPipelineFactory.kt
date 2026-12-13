package com.tgk.studio.core.media.codec

import com.tgk.studio.core.media.gl.MultiTargetGlEsSceneCompositor
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.model.OrientationProfile
import com.tgk.studio.domain.multioutput.EncodedMediaPacket
import com.tgk.studio.domain.multioutput.EncoderPipelineFactory
import com.tgk.studio.domain.multioutput.OutputEncodingProfile
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.PacketMediaType
import com.tgk.studio.domain.multioutput.SharedEncoderPipelineHandle
import com.tgk.studio.domain.streaming.VideoEncodeRequest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native Android EncoderPipelineFactory backed by MediaCodecVideoEncoder + MediaCodecAudioEncoder
 * and attached to TGK STUDIO's single MultiTargetGlEsSceneCompositor.
 *
 * All PCM audio frames from the master audio mixer can be fanned into active pipelines via
 * [submitMasterAudioPcm], while video frames arrive zero-copy via OpenGL ES EGLWindowSurfaces.
 */
@Singleton
class AndroidEncoderPipelineFactory @Inject constructor(
    private val quotaManager: HardwareEncoderQuotaManager,
    private val sceneCompositor: MultiTargetGlEsSceneCompositor,
) : EncoderPipelineFactory {

    private val activeAudioEncoders = ConcurrentHashMap<String, Pair<MediaCodecAudioEncoder, (EncodedMediaPacket) -> Unit>>()

    override suspend fun createAndStart(
        pipelineId: String,
        profile: OutputEncodingProfile,
        onEncodedPacket: (EncodedMediaPacket) -> Unit,
        onPipelineError: (TgkError) -> Unit,
    ): TgkResult<SharedEncoderPipelineHandle> {
        val videoEncoder = MediaCodecVideoEncoder(quotaManager)
        val videoRequest = VideoEncodeRequest(
            width = profile.resolution.width,
            height = profile.resolution.height,
            fps = profile.fps,
            bitrateBps = profile.videoBitrateBps,
            keyframeIntervalSeconds = profile.keyframeIntervalSeconds,
            orientation = when (profile.orientation) {
                OutputOrientation.PORTRAIT_9_16 -> OrientationProfile.PORTRAIT_9_16
                else -> OrientationProfile.LANDSCAPE_16_9
            },
            allowSoftwareFallback = profile.allowSoftwareFallback,
        )

        val encoderSurface = when (
            val startRes = videoEncoder.start(
                request = videoRequest,
                onPacket = { packet ->
                    onEncodedPacket(
                        EncodedMediaPacket(
                            mediaType = PacketMediaType.VIDEO_AVC,
                            data = packet.data,
                            presentationTimeUs = packet.presentationTimeUs,
                            isKeyFrame = packet.isKeyFrame,
                            isCodecConfig = packet.isCodecConfig,
                        ),
                    )
                },
                onError = onPipelineError,
            )
        ) {
            is TgkResult.Failure -> {
                videoEncoder.stopAndRelease()
                return startRes
            }
            is TgkResult.Success -> startRes.data
        }

        val attachRes = sceneCompositor.attachOutputSurface(
            pipelineId = pipelineId,
            encoderInputSurface = encoderSurface,
            outputWidth = profile.resolution.width,
            outputHeight = profile.resolution.height,
        )
        if (attachRes is TgkResult.Failure) {
            videoEncoder.stopAndRelease()
            return attachRes
        }

        val audioEncoder = MediaCodecAudioEncoder()
        val audioStart = audioEncoder.start(
            sampleRateHz = 48_000,
            channelCount = 2,
            bitrateBps = profile.audioBitrateBps,
        )
        if (audioStart is TgkResult.Failure) {
            sceneCompositor.detachOutputSurface(pipelineId)
            videoEncoder.stopAndRelease()
            audioEncoder.stopAndRelease()
            return audioStart
        }

        activeAudioEncoders[pipelineId] = audioEncoder to onEncodedPacket

        return TgkResult.Success(
            AndroidSharedEncoderPipelineHandle(
                pipelineId = pipelineId,
                profile = profile,
                videoEncoder = videoEncoder,
                audioEncoder = audioEncoder,
                onRelease = {
                    activeAudioEncoders.remove(pipelineId)
                    sceneCompositor.detachOutputSurface(pipelineId)
                    videoEncoder.stopAndRelease()
                    audioEncoder.stopAndRelease()
                },
            ),
        )
    }

    /**
     * Feeds mixed 16-bit PCM bytes from the master audio mixer into every active
     * shared encoding pipeline.
     */
    fun submitMasterAudioPcm(pcmBytes: ByteArray, presentationTimeUs: Long) {
        for ((audioEncoder, packetCallback) in activeAudioEncoders.values) {
            audioEncoder.encodePcmFrame(pcmBytes, presentationTimeUs) { aac ->
                packetCallback(
                    EncodedMediaPacket(
                        mediaType = PacketMediaType.AUDIO_AAC,
                        data = aac.data,
                        presentationTimeUs = aac.presentationTimeUs,
                        isKeyFrame = false,
                        isCodecConfig = aac.isCodecConfig,
                    ),
                )
            }
        }
    }

    private class AndroidSharedEncoderPipelineHandle(
        override val pipelineId: String,
        override val profile: OutputEncodingProfile,
        private val videoEncoder: MediaCodecVideoEncoder,
        private val audioEncoder: MediaCodecAudioEncoder,
        private val onRelease: () -> Unit,
    ) : SharedEncoderPipelineHandle {

        override val encoderName: String
            get() = videoEncoder.encoderName ?: "unknown"

        override val isHardwareAccelerated: Boolean
            get() = videoEncoder.isHardwareAccelerated

        override fun requestKeyFrame() {
            videoEncoder.requestKeyFrame()
        }

        override fun setVideoBitrateBps(bitrateBps: Int) {
            videoEncoder.setBitrate(bitrateBps)
        }

        override suspend fun stopAndRelease() {
            onRelease()
        }
    }
}
