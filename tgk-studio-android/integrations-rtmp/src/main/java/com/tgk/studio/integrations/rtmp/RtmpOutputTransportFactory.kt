package com.tgk.studio.integrations.rtmp

import com.tgk.studio.core.coroutines.DispatcherProvider
import com.tgk.studio.core.media.codec.EncodedAudioPacket
import com.tgk.studio.core.media.codec.EncodedVideoPacket
import com.tgk.studio.core.recording.RecordingPaths
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.EncodedMediaPacket
import com.tgk.studio.domain.multioutput.OutputTransportFactory
import com.tgk.studio.domain.multioutput.OutputTransportHandle
import com.tgk.studio.domain.multioutput.PacketMediaType
import com.tgk.studio.domain.multioutput.ResolvedIngestTarget
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Spawns an independent TCP/TLS RtmpSocketTransport per destination so every platform
 * maintains its own socket, RTMP handshake, chunk stream, and failure isolation boundary.
 */
@Singleton
class RtmpOutputTransportFactory @Inject constructor(
    private val dispatchers: DispatcherProvider,
) : OutputTransportFactory {

    override fun createTransport(outputId: String): OutputTransportHandle {
        val delegate = RtmpSocketTransport(ioDispatcher = dispatchers.io)
        val local = Mp4FileTransport()
        var useLocal = false
        return object : OutputTransportHandle {
            override suspend fun connect(target: ResolvedIngestTarget): TgkResult<Unit> {
                useLocal = target.platformMetadata["platform"] == RecordingPaths.META_PLATFORM
                if (useLocal) return local.connect(target)
                return when (val res = delegate.connect(target.ingestUrl, target.streamKey)) {
                    is TgkResult.Failure -> res
                    is TgkResult.Success -> TgkResult.Success(Unit)
                }
            }

            override suspend fun sendPacket(packet: EncodedMediaPacket): TgkResult<Int> {
                if (useLocal) return local.sendPacket(packet)
                return when (packet.mediaType) {
                    PacketMediaType.VIDEO_AVC -> delegate.sendVideo(
                        EncodedVideoPacket(
                            data = packet.data,
                            presentationTimeUs = packet.presentationTimeUs,
                            isKeyFrame = packet.isKeyFrame,
                            isCodecConfig = packet.isCodecConfig,
                        ),
                    )

                    PacketMediaType.AUDIO_AAC -> delegate.sendAudio(
                        EncodedAudioPacket(
                            data = packet.data,
                            presentationTimeUs = packet.presentationTimeUs,
                            isCodecConfig = packet.isCodecConfig,
                        ),
                    )
                }
            }

            override suspend fun disconnect() {
                if (useLocal) local.disconnect() else delegate.disconnect()
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RtmpTransportFactoryModule {
    @Binds
    @Singleton
    abstract fun bindOutputTransportFactory(
        impl: RtmpOutputTransportFactory,
    ): OutputTransportFactory
}
