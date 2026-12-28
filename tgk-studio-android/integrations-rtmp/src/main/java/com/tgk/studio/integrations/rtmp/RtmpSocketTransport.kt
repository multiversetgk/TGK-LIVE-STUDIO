package com.tgk.studio.integrations.rtmp

import com.tgk.studio.core.logging.StreamKeyRedactor
import com.tgk.studio.core.media.codec.EncodedAudioPacket
import com.tgk.studio.core.media.codec.EncodedVideoPacket
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** Raised when the server answers but refuses the connection / publish (bad key, not live yet, ...). */
internal class RtmpRejectedException(val serverCode: String) : IOException("RTMP server rejected: $serverCode")

/**
 * Real native Kotlin TCP/TLS RTMP 1.0 & RTMPS publisher.
 *
 * Security & Honesty Guarantees:
 * - Performs a real TCP / TLS handshake (SNI + hostname verification for rtmps://) followed by the
 *   RTMP C0/C1/C2 + S0/S1/S2 handshake and the full publish conversation:
 *   connect -> _result, createStream -> _result (stream id), publish -> onStatus NetStream.Publish.Start.
 * - NEVER fakes a successful connection: CONNECTED is only reported after the server confirmed
 *   NetStream.Publish.Start. Any socket, TLS, handshake, timeout, rejection or I/O failure returns
 *   TgkResult.Failure and transitions state to FAILED. A server that drops the link later also
 *   flips the state to FAILED so the reconnect coordinator can react.
 * - Stream keys are passed only over the active socket and NEVER logged or placed in errors.
 * - H.264 is repackaged from MediaCodec's Annex-B into FLV/AVCC (avcC config + length prefixed NALUs).
 */
class RtmpSocketTransport(
    private val ioDispatcher: CoroutineDispatcher,
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 10_000,
) : StreamTransport {

    private val writeMutex = Mutex()
    private val _state = MutableStateFlow(TransportConnectionState.DISCONNECTED)
    private val bytesSent = AtomicLong(0L)
    private val sessionCounter = AtomicInteger(0)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: DataOutputStream? = null
    private var readerJob: Job? = null
    private var chunkSize: Int = DEFAULT_CHUNK_SIZE
    private var publishStreamId: Int = 1
    // Audio comes from AudioRecord (CLOCK_MONOTONIC) while camera / MediaProjection frames carry their own
    // clock, so the two presentation-time bases can differ by hours. Each stream therefore gets its own
    // base, offset by the wall-clock time its first packet arrived, which keeps A/V roughly in sync.
    private var sessionStartNanos: Long = -1L
    private var videoBaseUs: Long = -1L
    private var videoOffsetMs: Long = 0L
    private var audioBaseUs: Long = -1L
    private var audioOffsetMs: Long = 0L

    override val state: StateFlow<TransportConnectionState> = _state.asStateFlow()
    override val totalBytesSent: Long
        get() = bytesSent.get()

    private class ControlState {
        var peerWindow: Long = 0L
        var lastAckAt: Long = 0L
    }

    override suspend fun connect(
        ingestUrl: String,
        streamKey: String,
    ): TgkResult<ParsedRtmpEndpoint> = withContext(ioDispatcher) {
        if (streamKey.isBlank()) {
            _state.value = TransportConnectionState.FAILED
            return@withContext TgkResult.Failure(
                TgkError.Validation(
                    code = "STREAM_KEY_EMPTY",
                    userMessage = "Stream key must not be empty.",
                    field = "streamKey",
                ),
            )
        }

        val parsed = when (val result = RtmpEndpointParser.parse(ingestUrl)) {
            is TgkResult.Failure -> {
                _state.value = TransportConnectionState.FAILED
                return@withContext result
            }
            is TgkResult.Success -> result.data
        }

        disconnectInternal()
        _state.value = TransportConnectionState.CONNECTING
        sessionStartNanos = -1L
        videoBaseUs = -1L
        audioBaseUs = -1L
        chunkSize = DEFAULT_CHUNK_SIZE
        val session = sessionCounter.incrementAndGet()

        return@withContext try {
            val rawSocket = openSocket(parsed)
            socket = rawSocket
            val counting = CountingInputStream(BufferedInputStream(rawSocket.getInputStream()))
            val dataIn = DataInputStream(counting)
            val dataOut = DataOutputStream(BufferedOutputStream(rawSocket.getOutputStream()))

            performRtmpHandshake(dataIn, dataOut)
            val reader = RtmpChunkReader(dataIn)
            val control = ControlState()

            sendControl(dataOut, MSG_TYPE_SET_CHUNK_SIZE, int32(OUTBOUND_CHUNK_SIZE))
            chunkSize = OUTBOUND_CHUNK_SIZE

            // 1) connect -> _result
            sendAmf0Command(
                out = dataOut,
                csid = 3,
                streamId = 0,
                payload = Amf0Encoder.encodeCommand(
                    commandName = "connect",
                    transactionId = 1.0,
                    commandObject = mapOf(
                        "app" to parsed.appPath,
                        "type" to "nonprivate",
                        "flashVer" to "FMLE/3.0 (compatible; TGK-STUDIO)",
                        "tcUrl" to parsed.sanitizedTcUrl,
                    ),
                ),
            )
            dataOut.flush()
            awaitResult(reader, dataOut, counting, control, 1.0)

            // 2) releaseStream / FCPublish (fire and forget) + createStream -> _result with stream id
            sendAmf0Command(dataOut, 3, 0, Amf0Encoder.encodeCommand("releaseStream", 2.0, null, streamKey))
            sendAmf0Command(dataOut, 3, 0, Amf0Encoder.encodeCommand("FCPublish", 3.0, null, streamKey))
            sendAmf0Command(dataOut, 3, 0, Amf0Encoder.encodeCommand("createStream", 4.0, null))
            dataOut.flush()
            val created = awaitResult(reader, dataOut, counting, control, 4.0)
            val streamId = (created.getOrNull(3) as? Double)?.toInt()
                ?.takeIf { it in 1..0xFFFFFF } ?: 1

            // 3) publish -> onStatus NetStream.Publish.Start
            sendAmf0Command(
                out = dataOut,
                csid = 8,
                streamId = streamId,
                payload = Amf0Encoder.encodeCommand("publish", 5.0, null, streamKey, "live"),
            )
            dataOut.flush()
            awaitPublishStart(reader, dataOut, counting, control)

            // Negotiation done: from here the reader loop owns the inbound side (no read timeout).
            rawSocket.soTimeout = 0
            input = dataIn
            output = dataOut
            publishStreamId = streamId
            _state.value = TransportConnectionState.CONNECTED
            startReaderLoop(session, reader, dataOut, counting, control)
            TgkResult.Success(parsed)
        } catch (ex: Exception) {
            disconnectInternal()
            _state.value = TransportConnectionState.FAILED
            TgkResult.Failure(connectFailure(parsed, ex))
        }
    }

    private fun connectFailure(parsed: ParsedRtmpEndpoint, ex: Exception): TgkError.Network {
        if (ex is RtmpRejectedException) {
            val code = ex.serverCode.filter { it.isLetterOrDigit() || it in "._- " }.take(64)
            return TgkError.Network(
                code = "RTMP_PUBLISH_REJECTED",
                userMessage = "${parsed.host} rejected the stream ($code). " +
                    "Check the stream key and that the broadcast is ready to receive video.",
            )
        }
        val reason = when (ex) {
            is SocketTimeoutException -> "timed out waiting for the server to answer"
            else -> StreamKeyRedactor.redact(ex.message ?: ex::class.simpleName.orEmpty())
        }
        return TgkError.Network(
            code = "RTMP_CONNECT_FAILED",
            userMessage = "Failed to connect to ${parsed.host}:${parsed.port} ($reason).",
        )
    }

    /** Blocks (bounded by the socket read timeout) until the `_result` for [transactionId] arrives. */
    private fun awaitResult(
        reader: RtmpChunkReader,
        out: DataOutputStream,
        counting: CountingInputStream,
        control: ControlState,
        transactionId: Double,
    ): List<Any?> {
        while (true) {
            val message = reader.readMessage()
            sendControlReplies(out, controlReplies(message, reader, control, counting.count))
            if (message.typeId != MSG_TYPE_AMF0_COMMAND) continue
            val values = Amf0Decoder.decodeAll(message.payload)
            when (values.getOrNull(0) as? String) {
                "_result" -> if (values.getOrNull(1) == transactionId) {
                    val info = values.getOrNull(3) as? Map<*, *>
                    val code = info?.get("code") as? String
                    if (code != null && code.startsWith("NetConnection.Connect.") &&
                        code != "NetConnection.Connect.Success"
                    ) {
                        throw RtmpRejectedException(code)
                    }
                    return values
                }
                "_error" -> throw RtmpRejectedException(statusCode(values) ?: "_error")
                "onStatus" -> statusCode(values)?.let { code ->
                    if (isFailureStatus(code, values)) throw RtmpRejectedException(code)
                }
            }
        }
    }

    private fun awaitPublishStart(
        reader: RtmpChunkReader,
        out: DataOutputStream,
        counting: CountingInputStream,
        control: ControlState,
    ) {
        while (true) {
            val message = reader.readMessage()
            sendControlReplies(out, controlReplies(message, reader, control, counting.count))
            if (message.typeId != MSG_TYPE_AMF0_COMMAND) continue
            val values = Amf0Decoder.decodeAll(message.payload)
            when (values.getOrNull(0) as? String) {
                "_error" -> throw RtmpRejectedException(statusCode(values) ?: "_error")
                "onStatus" -> {
                    val code = statusCode(values) ?: continue
                    if (code == "NetStream.Publish.Start") return
                    if (isFailureStatus(code, values)) throw RtmpRejectedException(code)
                }
            }
        }
    }

    private fun statusCode(values: List<Any?>): String? =
        (values.lastOrNull { it is Map<*, *> } as? Map<*, *>)?.get("code") as? String

    private fun isFailureStatus(code: String, values: List<Any?>): Boolean {
        val level = (values.lastOrNull { it is Map<*, *> } as? Map<*, *>)?.get("level") as? String
        if (level == "error") return true
        return code.startsWith("NetStream.Publish.") && code != "NetStream.Publish.Start" ||
            code.startsWith("NetStream.Unpublish") ||
            code == "NetConnection.Connect.Closed" ||
            code == "NetConnection.Connect.Rejected" ||
            code == "NetConnection.Connect.Failed"
    }

    /** Protocol-control reactions: chunk size, window sizes, pings and acknowledgements. */
    private fun controlReplies(
        message: RtmpMessage,
        reader: RtmpChunkReader,
        control: ControlState,
        receivedBytes: Long,
    ): List<Pair<Int, ByteArray>> {
        val replies = ArrayList<Pair<Int, ByteArray>>(2)
        val p = message.payload
        when (message.typeId) {
            MSG_TYPE_SET_CHUNK_SIZE -> if (p.size >= 4) {
                val size = readInt32(p, 0) and 0x7FFFFFFF
                if (size in 1..0xFFFFFF) reader.chunkSize = size
            }
            MSG_TYPE_WINDOW_ACK_SIZE -> if (p.size >= 4) {
                control.peerWindow = readInt32(p, 0).toLong() and 0xFFFFFFFFL
            }
            MSG_TYPE_SET_PEER_BANDWIDTH -> if (p.size >= 4) {
                replies += MSG_TYPE_WINDOW_ACK_SIZE to p.copyOfRange(0, 4)
            }
            MSG_TYPE_USER_CONTROL -> if (p.size >= 6 && ((p[0].toInt() and 0xFF) shl 8 or (p[1].toInt() and 0xFF)) == 6) {
                // Ping request -> pong with the same timestamp
                val pong = ByteArray(6)
                pong[1] = 7
                System.arraycopy(p, 2, pong, 2, 4)
                replies += MSG_TYPE_USER_CONTROL to pong
            }
        }
        if (control.peerWindow > 0 && receivedBytes - control.lastAckAt >= control.peerWindow) {
            control.lastAckAt = receivedBytes
            replies += MSG_TYPE_ACKNOWLEDGEMENT to int32((receivedBytes and 0xFFFFFFFFL).toInt())
        }
        return replies
    }

    private fun sendControlReplies(out: DataOutputStream, replies: List<Pair<Int, ByteArray>>) {
        if (replies.isEmpty()) return
        for ((type, payload) in replies) sendControl(out, type, payload, flush = false)
        out.flush()
    }

    private fun startReaderLoop(
        session: Int,
        reader: RtmpChunkReader,
        out: DataOutputStream,
        counting: CountingInputStream,
        control: ControlState,
    ) {
        readerJob = scope.launch {
            try {
                while (isActive) {
                    val message = reader.readMessage()
                    val replies = controlReplies(message, reader, control, counting.count)
                    if (replies.isNotEmpty()) {
                        writeMutex.withLock { sendControlReplies(out, replies) }
                    }
                    if (message.typeId == MSG_TYPE_AMF0_COMMAND) {
                        val values = Amf0Decoder.decodeAll(message.payload)
                        if (values.getOrNull(0) == "onStatus") {
                            val code = statusCode(values)
                            if (code != null && isFailureStatus(code, values)) {
                                throw RtmpRejectedException(code)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Server closed the link, reset it, or told us to stop. Only report for the live session.
                if (sessionCounter.get() == session && _state.value == TransportConnectionState.CONNECTED) {
                    _state.value = TransportConnectionState.FAILED
                    runCatching { socket?.close() }
                }
            }
        }
    }

    override suspend fun sendVideo(packet: EncodedVideoPacket): TgkResult<Int> =
        withContext(ioDispatcher) {
            writeMutex.withLock {
                val out = output
                if (out == null || _state.value != TransportConnectionState.CONNECTED) {
                    return@withLock TgkResult.Failure(
                        TgkError.Network(
                            code = "RTMP_NOT_CONNECTED",
                            userMessage = "Cannot send video frame while RTMP transport is disconnected.",
                        ),
                    )
                }
                return@withLock try {
                    val timestampMs = if (packet.isCodecConfig) 0 else computeRelativeTimestampMs(packet.presentationTimeUs, isVideo = true)
                    val flvPayload = buildFlvVideoPayload(packet)
                    val sent = RtmpChunkWriter.write(
                        out = out,
                        chunkSize = chunkSize,
                        csid = 6,
                        timestampMs = timestampMs,
                        messageTypeId = MSG_TYPE_VIDEO,
                        streamId = publishStreamId,
                        payload = flvPayload,
                    )
                    out.flush()
                    bytesSent.addAndGet(sent.toLong())
                    TgkResult.Success(sent)
                } catch (_: Exception) {
                    _state.value = TransportConnectionState.FAILED
                    TgkResult.Failure(
                        TgkError.Network(
                            code = "RTMP_WRITE_FAILED",
                            userMessage = "RTMP video packet transmission failed.",
                        ),
                    )
                }
            }
        }

    override suspend fun sendAudio(packet: EncodedAudioPacket): TgkResult<Int> =
        withContext(ioDispatcher) {
            writeMutex.withLock {
                val out = output
                if (out == null || _state.value != TransportConnectionState.CONNECTED) {
                    return@withLock TgkResult.Failure(
                        TgkError.Network(
                            code = "RTMP_NOT_CONNECTED",
                            userMessage = "Cannot send audio frame while RTMP transport is disconnected.",
                        ),
                    )
                }
                return@withLock try {
                    val timestampMs = if (packet.isCodecConfig) 0 else computeRelativeTimestampMs(packet.presentationTimeUs, isVideo = false)
                    val flvPayload = buildFlvAudioPayload(packet)
                    val sent = RtmpChunkWriter.write(
                        out = out,
                        chunkSize = chunkSize,
                        csid = 4,
                        timestampMs = timestampMs,
                        messageTypeId = MSG_TYPE_AUDIO,
                        streamId = publishStreamId,
                        payload = flvPayload,
                    )
                    out.flush()
                    bytesSent.addAndGet(sent.toLong())
                    TgkResult.Success(sent)
                } catch (_: Exception) {
                    _state.value = TransportConnectionState.FAILED
                    TgkResult.Failure(
                        TgkError.Network(
                            code = "RTMP_WRITE_FAILED",
                            userMessage = "RTMP audio packet transmission failed.",
                        ),
                    )
                }
            }
        }

    override suspend fun disconnect() = withContext(ioDispatcher) {
        writeMutex.withLock {
            disconnectInternal()
            _state.value = TransportConnectionState.DISCONNECTED
        }
    }

    private fun openSocket(endpoint: ParsedRtmpEndpoint): Socket {
        val address = InetSocketAddress(endpoint.host, endpoint.port)
        return if (endpoint.useTls) {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val sslSocket = factory.createSocket() as SSLSocket
            sslSocket.tcpNoDelay = true
            sslSocket.soTimeout = readTimeoutMs
            sslSocket.sslParameters = sslSocket.sslParameters.apply {
                serverNames = listOf(SNIHostName(endpoint.host))
            }
            sslSocket.connect(address, connectTimeoutMs)
            sslSocket.startHandshake()
            val verified = HttpsURLConnection.getDefaultHostnameVerifier()
                .verify(endpoint.host, sslSocket.session)
            if (!verified) {
                sslSocket.close()
                throw SecurityException("TLS hostname verification failed for ${endpoint.host}")
            }
            sslSocket
        } else {
            Socket().apply {
                tcpNoDelay = true
                soTimeout = readTimeoutMs
                connect(address, connectTimeoutMs)
            }
        }
    }

    private fun performRtmpHandshake(dataIn: DataInputStream, dataOut: DataOutputStream) {
        // C0 (version 3) + C1 (1536 bytes: 4B time, 4B zero, 1528B random)
        val c1 = ByteArray(HANDSHAKE_SIZE)
        SecureRandom().nextBytes(c1)
        for (i in 0 until 8) c1[i] = 0

        dataOut.writeByte(RTMP_VERSION)
        dataOut.write(c1)
        dataOut.flush()

        // S0 + S1 + S2
        val s0 = dataIn.readByte().toInt() and 0xFF
        require(s0 == RTMP_VERSION) { "Unsupported RTMP protocol version from server: $s0" }
        val s1 = ByteArray(HANDSHAKE_SIZE)
        dataIn.readFully(s1)
        val s2 = ByteArray(HANDSHAKE_SIZE)
        dataIn.readFully(s2)

        // C2 echoes S1
        dataOut.write(s1)
        dataOut.flush()
    }

    private fun sendControl(out: DataOutputStream, typeId: Int, payload: ByteArray, flush: Boolean = true) {
        RtmpChunkWriter.write(
            out = out,
            chunkSize = chunkSize,
            csid = 2,
            timestampMs = 0,
            messageTypeId = typeId,
            streamId = 0,
            payload = payload,
        )
        if (flush) out.flush()
    }

    private fun sendAmf0Command(
        out: DataOutputStream,
        csid: Int,
        streamId: Int,
        payload: ByteArray,
    ) {
        RtmpChunkWriter.write(
            out = out,
            chunkSize = chunkSize,
            csid = csid,
            timestampMs = 0,
            messageTypeId = MSG_TYPE_AMF0_COMMAND,
            streamId = streamId,
            payload = payload,
        )
    }

    private fun buildFlvVideoPayload(packet: EncodedVideoPacket): ByteArray {
        val out = ByteArrayOutputStream(packet.data.size + 16)
        if (packet.isCodecConfig) {
            // AVCPacketType 0: AVCDecoderConfigurationRecord built from MediaCodec's Annex-B SPS+PPS
            out.write(0x10 or CODEC_ID_AVC)
            out.write(0x00)
            out.write(0x00)
            out.write(0x00)
            out.write(0x00)
            out.write(H264AnnexB.buildAvcDecoderConfig(packet.data) ?: packet.data)
        } else {
            out.write((if (packet.isKeyFrame) 0x10 else 0x20) or CODEC_ID_AVC)
            out.write(0x01) // AVCPacketType 1: NALUs (4-byte length prefixed), no B-frames => cts 0
            out.write(0x00)
            out.write(0x00)
            out.write(0x00)
            out.write(H264AnnexB.toLengthPrefixed(packet.data))
        }
        return out.toByteArray()
    }

    private fun buildFlvAudioPayload(packet: EncodedAudioPacket): ByteArray {
        val out = ByteArrayOutputStream(packet.data.size + 2)
        // SoundFormat=10 (AAC), SoundRate=3 (44/48kHz), SoundSize=1 (16-bit), SoundType=1 (Stereo) => 0xAF
        out.write(0xAF)
        out.write(if (packet.isCodecConfig) 0x00 else 0x01)
        out.write(packet.data)
        return out.toByteArray()
    }

    private fun computeRelativeTimestampMs(ptsUs: Long, isVideo: Boolean): Int {
        val nowNanos = System.nanoTime()
        if (sessionStartNanos < 0L) sessionStartNanos = nowNanos
        val arrivalMs = (nowNanos - sessionStartNanos) / 1_000_000L
        val base: Long
        val offset: Long
        if (isVideo) {
            if (videoBaseUs < 0L) { videoBaseUs = ptsUs; videoOffsetMs = arrivalMs }
            base = videoBaseUs
            offset = videoOffsetMs
        } else {
            if (audioBaseUs < 0L) { audioBaseUs = ptsUs; audioOffsetMs = arrivalMs }
            base = audioBaseUs
            offset = audioOffsetMs
        }
        return (offset + (ptsUs - base).coerceAtLeast(0L) / 1_000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun disconnectInternal() {
        sessionCounter.incrementAndGet() // makes any running reader loop stale
        readerJob?.cancel()
        readerJob = null
        runCatching { output?.close() }
        runCatching { input?.close() }
        runCatching { socket?.close() }
        output = null
        input = null
        socket = null
    }

    private fun int32(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(),
        (value ushr 16).toByte(),
        (value ushr 8).toByte(),
        value.toByte(),
    )

    private fun readInt32(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    private companion object {
        const val RTMP_VERSION = 3
        const val HANDSHAKE_SIZE = 1536
        const val DEFAULT_CHUNK_SIZE = 128
        const val OUTBOUND_CHUNK_SIZE = 4096
        const val CODEC_ID_AVC = 0x07
        const val MSG_TYPE_SET_CHUNK_SIZE = 1
        const val MSG_TYPE_ACKNOWLEDGEMENT = 3
        const val MSG_TYPE_USER_CONTROL = 4
        const val MSG_TYPE_WINDOW_ACK_SIZE = 5
        const val MSG_TYPE_SET_PEER_BANDWIDTH = 6
        const val MSG_TYPE_AUDIO = 8
        const val MSG_TYPE_VIDEO = 9
        const val MSG_TYPE_AMF0_COMMAND = 20
    }
}
