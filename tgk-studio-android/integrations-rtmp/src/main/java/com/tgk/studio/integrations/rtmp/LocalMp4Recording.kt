package com.tgk.studio.integrations.rtmp

import com.tgk.studio.core.i18n.TgkI18n
import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import com.tgk.studio.core.recording.RecordingPaths
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationAdapter
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.EncodedMediaPacket
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputTransportHandle
import com.tgk.studio.domain.multioutput.PacketMediaType
import com.tgk.studio.domain.multioutput.ResolvedIngestTarget
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Local MP4" destination: instead of a network socket, the same encoded packets that go to
 * YouTube/Facebook are muxed into a real .mp4 file on the device. No stream key needed.
 */
@Singleton
class LocalMp4DestinationAdapter @Inject constructor(
    @ApplicationContext private val context: Context,
) : DestinationAdapter {

    override val adapterKey: String = RecordingPaths.ADAPTER_KEY
    override val platform: DestinationPlatform = DestinationPlatform.CUSTOM_ADAPTER
    override val displayName: String = "Local MP4 Recording"

    override fun recommendedMaxBitrateBps(): Int = 50_000_000
    override fun recommendedMaxFps(): Int = 60

    override fun validateConfiguration(config: OutputDestinationConfig): TgkResult<Unit> = TgkResult.Success(Unit)

    override suspend fun resolveIngestTarget(
        config: OutputDestinationConfig,
        decryptedStreamKey: String,
    ): TgkResult<ResolvedIngestTarget> {
        val dir = LocalMp4Paths.recordingsDir(context)
        return TgkResult.Success(
            ResolvedIngestTarget(
                ingestUrl = RecordingPaths.LOCAL_URL,
                streamKey = "local",
                host = "localhost",
                port = 0,
                useTls = false,
                platformMetadata = mapOf(
                    "platform" to RecordingPaths.META_PLATFORM,
                    RecordingPaths.META_OUTPUT_DIR to dir.absolutePath,
                    RecordingPaths.META_WIDTH to config.profile.resolution.width.toString(),
                    RecordingPaths.META_HEIGHT to config.profile.resolution.height.toString(),
                ),
            ),
        )
    }
}

object LocalMp4Paths {
    fun recordingsDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(base, RecordingPaths.SUBDIR)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LocalMp4AdapterModule {
    @Binds
    @IntoSet
    abstract fun bindLocalMp4Adapter(impl: LocalMp4DestinationAdapter): DestinationAdapter
}

/**
 * Pure-JVM helpers (unit-testable): H.264 Annex-B NAL splitting and AAC AudioSpecificConfig parsing.
 */
internal object Mp4ConfigParser {
    private val AAC_RATES = intArrayOf(
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350,
    )

    /** Splits an Annex-B buffer into NAL units that each keep their 00 00 00 01 start code. */
    fun splitAnnexB(data: ByteArray): List<ByteArray> {
        val starts = ArrayList<Int>()
        var i = 0
        while (i + 3 <= data.size) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                if (data[i + 2] == 1.toByte()) {
                    starts += i
                    i += 3
                    continue
                }
                if (i + 3 < data.size && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()) {
                    starts += i
                    i += 4
                    continue
                }
            }
            i++
        }
        if (starts.isEmpty()) return listOf(data)
        return starts.mapIndexed { idx, s ->
            val end = if (idx + 1 < starts.size) starts[idx + 1] else data.size
            val raw = data.copyOfRange(s, end)
            if (raw[2] == 1.toByte()) byteArrayOf(0, 0, 0, 1) + raw.copyOfRange(3, raw.size) else raw
        }
    }

    /** Returns (sampleRate, channels) from a 2+ byte AAC AudioSpecificConfig, or null when invalid. */
    fun parseAsc(asc: ByteArray): Pair<Int, Int>? {
        if (asc.size < 2) return null
        val bits = ((asc[0].toInt() and 0xFF) shl 8) or (asc[1].toInt() and 0xFF)
        val freqIdx = (bits shr 7) and 0x0F
        val channels = (bits shr 3) and 0x0F
        val rate = AAC_RATES.getOrNull(freqIdx) ?: return null
        if (channels !in 1..7) return null
        return rate to channels
    }
}

/**
 * Writes encoded AVC + AAC packets into an MP4 using MediaMuxer.
 *
 * Audio PTS comes from the System.nanoTime() clock and video PTS from the camera/GL clock, so each
 * stream is rebased to its own first packet (offset by arrival wall-clock) exactly like the RTMP path.
 * The muxer starts once both track configs are known (or after [AUDIO_WAIT_MS] with video only).
 */
class Mp4FileTransport : OutputTransportHandle {

    private var muxer: MediaMuxer? = null
    private var outFile: File? = null
    private var width = 1280
    private var height = 720

    private var videoFormat: MediaFormat? = null
    private var audioFormat: MediaFormat? = null
    private var videoTrack = -1
    private var audioTrack = -1
    private var started = false
    private var firstVideoConfigMs = 0L

    private var videoBaseUs = Long.MIN_VALUE
    private var audioBaseUs = Long.MIN_VALUE
    private var videoOffsetUs = 0L
    private var audioOffsetUs = 0L
    private var sessionStartMs = 0L
    private var lastVideoUs = -1L
    private var lastAudioUs = -1L
    private var seenKeyFrame = false
    private var samplesWritten = 0L
    private val pending = ArrayList<EncodedMediaPacket>()

    override suspend fun connect(target: ResolvedIngestTarget): TgkResult<Unit> {
        return try {
            val dir = File(target.platformMetadata[RecordingPaths.META_OUTPUT_DIR] ?: return fail("Recording folder unknown."))
            if (!dir.exists() && !dir.mkdirs()) return fail(TgkI18n.t("Could not create the recording folder.", "Recording folder nahi ban paya."))
            width = target.platformMetadata[RecordingPaths.META_WIDTH]?.toIntOrNull() ?: 1280
            height = target.platformMetadata[RecordingPaths.META_HEIGHT]?.toIntOrNull() ?: 720
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val f = File(dir, "${RecordingPaths.FILE_PREFIX}$stamp.${RecordingPaths.FILE_EXTENSION}")
            outFile = f
            muxer = MediaMuxer(f.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            started = false
            videoTrack = -1; audioTrack = -1
            videoFormat = null; audioFormat = null
            videoBaseUs = Long.MIN_VALUE; audioBaseUs = Long.MIN_VALUE
            lastVideoUs = -1; lastAudioUs = -1
            seenKeyFrame = false; samplesWritten = 0
            sessionStartMs = System.currentTimeMillis()
            pending.clear()
            TgkResult.Success(Unit)
        } catch (t: Throwable) {
            fail(TgkI18n.t("Could not open the recording file: ${t.message}", "Recording file nahi khul paayi: ${t.message}"))
        }
    }

    override suspend fun sendPacket(packet: EncodedMediaPacket): TgkResult<Int> {
        val m = muxer ?: return fail(TgkI18n.t("Recording did not start.", "Recording start nahi hui."))
        return try {
            if (packet.isCodecConfig) {
                handleConfig(packet)
            } else if (!started) {
                if (pending.size < MAX_PENDING) pending += packet
            } else {
                writeSample(m, packet)
            }
            if (!started) tryStart(m)
            TgkResult.Success(packet.data.size)
        } catch (t: Throwable) {
            fail("Recording write fail: ${t.message}")
        }
    }

    private fun handleConfig(p: EncodedMediaPacket) {
        when (p.mediaType) {
            PacketMediaType.VIDEO_AVC -> if (videoFormat == null) {
                val nals = Mp4ConfigParser.splitAnnexB(p.data)
                val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
                f.setByteBuffer("csd-0", ByteBuffer.wrap(nals.first()))
                nals.getOrNull(1)?.let { f.setByteBuffer("csd-1", ByteBuffer.wrap(it)) }
                videoFormat = f
                firstVideoConfigMs = System.currentTimeMillis()
            }
            PacketMediaType.AUDIO_AAC -> if (audioFormat == null) {
                val (rate, ch) = Mp4ConfigParser.parseAsc(p.data) ?: (44100 to 2)
                val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, ch)
                f.setByteBuffer("csd-0", ByteBuffer.wrap(p.data))
                audioFormat = f
            }
        }
    }

    private fun tryStart(m: MediaMuxer) {
        val v = videoFormat ?: return
        val a = audioFormat
        val waitedEnough = System.currentTimeMillis() - firstVideoConfigMs >= AUDIO_WAIT_MS
        if (a == null && !waitedEnough) return
        videoTrack = m.addTrack(v)
        if (a != null) audioTrack = m.addTrack(a)
        m.start()
        started = true
        val queued = pending.toList()
        pending.clear()
        queued.forEach { writeSample(m, it) }
    }

    private fun writeSample(m: MediaMuxer, p: EncodedMediaPacket) {
        val isVideo = p.mediaType == PacketMediaType.VIDEO_AVC
        val track = if (isVideo) videoTrack else audioTrack
        if (track < 0) return
        if (isVideo && !seenKeyFrame) {
            if (!p.isKeyFrame) return
            seenKeyFrame = true
        }
        val nowOffsetUs = (System.currentTimeMillis() - sessionStartMs) * 1000L
        var ts: Long
        if (isVideo) {
            if (videoBaseUs == Long.MIN_VALUE) { videoBaseUs = p.presentationTimeUs; videoOffsetUs = nowOffsetUs }
            ts = p.presentationTimeUs - videoBaseUs + videoOffsetUs
            if (ts <= lastVideoUs) ts = lastVideoUs + 1
            lastVideoUs = ts
        } else {
            if (audioBaseUs == Long.MIN_VALUE) { audioBaseUs = p.presentationTimeUs; audioOffsetUs = nowOffsetUs }
            ts = p.presentationTimeUs - audioBaseUs + audioOffsetUs
            if (ts <= lastAudioUs) ts = lastAudioUs + 1
            lastAudioUs = ts
        }
        val info = MediaCodec.BufferInfo()
        info.set(0, p.data.size, ts, if (p.isKeyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        m.writeSampleData(track, ByteBuffer.wrap(p.data), info)
        samplesWritten++
    }

    override suspend fun disconnect() {
        val m = muxer ?: return
        muxer = null
        try {
            if (started) m.stop()
        } catch (_: Throwable) {
            // stop() throws if nothing was written; the file is removed below.
        }
        try { m.release() } catch (_: Throwable) {}
        if (samplesWritten == 0L) outFile?.delete()
        started = false
    }

    private fun <T> fail(msg: String): TgkResult<T> = TgkResult.Failure(
        TgkError.Validation(code = "LOCAL_MP4_ERROR", userMessage = msg, field = "recording"),
    )

    private companion object {
        const val AUDIO_WAIT_MS = 2500L
        const val MAX_PENDING = 600
    }
}
