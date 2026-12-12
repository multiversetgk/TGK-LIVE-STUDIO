package com.tgk.studio.integrations.rtmp

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.media.codec.EncodedAudioPacket
import com.tgk.studio.core.media.codec.EncodedVideoPacket
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Drives the real [RtmpSocketTransport] against an in-process RTMP server that speaks the actual
 * wire protocol (handshake, chunk streams, AMF0 replies, server-chosen chunk size and stream id),
 * proving the publish conversation is honoured rather than assumed.
 */
class RtmpPublishProtocolTest {

    private enum class Mode { ACCEPT, REJECT_BAD_NAME, DROP_AFTER_CONNECT, SILENT }

    private class FakeRtmpServer(private val mode: Mode) : AutoCloseable {
        private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        private var client: Socket? = null
        val port: Int get() = server.localPort
        val commands = CopyOnWriteArrayList<List<Any?>>()
        val publishStreamIds = CopyOnWriteArrayList<Int>()
        val media = CopyOnWriteArrayList<RtmpMessage>()
        val serverChunkSize = 64
        val assignedStreamId = 7

        init {
            thread(isDaemon = true, name = "fake-rtmp-server") {
                try {
                    serve()
                } catch (_: IOException) {
                    // peer went away
                }
            }
        }

        private fun serve() {
            val socket = server.accept().also { client = it }
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            // Handshake: C0+C1 -> S0+S1+S2, then C2
            input.readUnsignedByte()
            val c1 = ByteArray(1536).also { input.readFully(it) }
            output.writeByte(3)
            output.write(ByteArray(1536) { (it % 251).toByte() })
            output.write(c1)
            output.flush()
            input.readFully(ByteArray(1536))

            val reader = RtmpChunkReader(input)
            var outChunk = 128
            fun send(csid: Int, type: Int, streamId: Int, payload: ByteArray) {
                RtmpChunkWriter.write(output, outChunk, csid, 0, type, streamId, payload)
                output.flush()
            }

            while (true) {
                val msg = reader.readMessage()
                when (msg.typeId) {
                    1 -> reader.chunkSize = ((msg.payload[0].toInt() and 0x7F) shl 24) or
                        ((msg.payload[1].toInt() and 0xFF) shl 16) or
                        ((msg.payload[2].toInt() and 0xFF) shl 8) or
                        (msg.payload[3].toInt() and 0xFF)
                    8, 9 -> media += msg
                    20 -> {
                        val values = Amf0Decoder.decodeAll(msg.payload)
                        commands += values
                        val tx = values.getOrNull(1) as? Double ?: 0.0
                        when (values.getOrNull(0)) {
                            "connect" -> {
                                if (mode == Mode.SILENT) continue
                                if (mode == Mode.DROP_AFTER_CONNECT) {
                                    socket.close()
                                    return
                                }
                                send(2, 5, 0, byteArrayOf(0, 0x26, 0x25, 0xA0.toByte())) // window ack size
                                send(2, 6, 0, byteArrayOf(0, 0x26, 0x25, 0xA0.toByte(), 2)) // set peer bandwidth
                                // Smaller server chunk size forces the client to reassemble multi-chunk replies
                                send(2, 1, 0, byteArrayOf(0, 0, 0, serverChunkSize.toByte()))
                                outChunk = serverChunkSize
                                send(
                                    3, 20, 0,
                                    Amf0Encoder.encodeCommand(
                                        "_result", tx, mapOf("fmsVer" to "FMS/3,5,7,7009", "capabilities" to 31.0),
                                        mapOf(
                                            "level" to "status",
                                            "code" to "NetConnection.Connect.Success",
                                            "description" to "Connection succeeded.",
                                            "objectEncoding" to 0.0,
                                        ),
                                    ),
                                )
                            }
                            "createStream" -> send(
                                3, 20, 0, Amf0Encoder.encodeCommand("_result", tx, null, assignedStreamId.toDouble()),
                            )
                            "publish" -> {
                                publishStreamIds += msg.streamId
                                val accepted = mode == Mode.ACCEPT
                                send(
                                    5, 20, assignedStreamId,
                                    Amf0Encoder.encodeCommand(
                                        "onStatus", 0.0, null,
                                        mapOf(
                                            "level" to if (accepted) "status" else "error",
                                            "code" to if (accepted) "NetStream.Publish.Start" else "NetStream.Publish.BadName",
                                            "description" to "publish result",
                                        ),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        override fun close() {
            runCatching { client?.close() }
            runCatching { server.close() }
        }
    }

    private val servers = mutableListOf<FakeRtmpServer>()

    @After
    fun tearDown() {
        servers.forEach { it.close() }
    }

    private fun server(mode: Mode) = FakeRtmpServer(mode).also { servers += it }

    private fun transport(readTimeoutMs: Int = 3_000) = RtmpSocketTransport(
        ioDispatcher = Dispatchers.IO,
        connectTimeoutMs = 2_000,
        readTimeoutMs = readTimeoutMs,
    )

    private fun waitFor(timeoutMs: Long = 3_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(20)
    }

    @Test
    fun `connect completes the full publish conversation and uses the stream id chosen by the server`() = runBlocking {
        val srv = server(Mode.ACCEPT)
        val transport = transport()

        val result = transport.connect("rtmp://127.0.0.1:${srv.port}/live2", "super-secret-key")

        assertThat(result).isInstanceOf(TgkResult.Success::class.java)
        assertThat(transport.state.value).isEqualTo(TransportConnectionState.CONNECTED)
        assertThat(srv.commands.map { it[0] })
            .containsExactly("connect", "releaseStream", "FCPublish", "createStream", "publish").inOrder()

        val connectObject = srv.commands[0][2] as Map<*, *>
        assertThat(connectObject["app"]).isEqualTo("live2")
        assertThat(connectObject["tcUrl"].toString()).contains("/live2")

        val publish = srv.commands.last()
        assertThat(publish[3]).isEqualTo("super-secret-key")
        assertThat(publish[4]).isEqualTo("live")
        assertThat(srv.publishStreamIds).containsExactly(srv.assignedStreamId)
        transport.disconnect()
        assertThat(transport.state.value).isEqualTo(TransportConnectionState.DISCONNECTED)
    }

    @Test
    fun `audio and video are repackaged as FLV with avcC config and length prefixed NAL units`() = runBlocking {
        val srv = server(Mode.ACCEPT)
        val transport = transport()
        assertThat(transport.connect("rtmp://127.0.0.1:${srv.port}/live2", "k")).isInstanceOf(TgkResult.Success::class.java)

        val sps = byteArrayOf(0x67, 0x64, 0x00, 0x1F, 0xAC.toByte())
        val pps = byteArrayOf(0x68, 0xEE.toByte(), 0x3C, 0x80.toByte())
        val startCode = byteArrayOf(0, 0, 0, 1)
        val config = startCode + sps + startCode + pps
        val keyFrame = startCode + byteArrayOf(0x65, 0x88.toByte(), 0x84.toByte(), 0x00, 0x33)
        val deltaFrame = byteArrayOf(0, 0, 1) + byteArrayOf(0x41, 0x9A.toByte(), 0x02)

        transport.sendVideo(EncodedVideoPacket(config, 1_000_000, isKeyFrame = false, isCodecConfig = true))
        transport.sendVideo(EncodedVideoPacket(keyFrame, 1_000_000, isKeyFrame = true, isCodecConfig = false))
        transport.sendVideo(EncodedVideoPacket(deltaFrame, 1_033_000, isKeyFrame = false, isCodecConfig = false))
        transport.sendAudio(EncodedAudioPacket(byteArrayOf(0x11, 0x90.toByte()), 1_000_000, isCodecConfig = true))
        transport.sendAudio(EncodedAudioPacket(byteArrayOf(1, 2, 3, 4), 1_010_000, isCodecConfig = false))

        waitFor { srv.media.size >= 5 }
        assertThat(srv.media.map { it.typeId }).containsExactly(9, 9, 9, 8, 8).inOrder()
        assertThat(srv.media.map { it.streamId }.toSet()).containsExactly(srv.assignedStreamId)

        val (cfg, key, delta, aacCfg, aac) = srv.media
        val expectedAvcc = byteArrayOf(1, 0x64, 0x00, 0x1F, 0xFF.toByte(), 0xE1.toByte(), 0, 5) + sps +
            byteArrayOf(1, 0, 4) + pps
        assertThat(cfg.payload.toList()).isEqualTo((byteArrayOf(0x17, 0, 0, 0, 0) + expectedAvcc).toList())
        assertThat(key.payload.toList()).isEqualTo(
            byteArrayOf(0x17, 1, 0, 0, 0, 0, 0, 0, 5, 0x65, 0x88.toByte(), 0x84.toByte(), 0x00, 0x33).toList(),
        )
        assertThat(delta.payload.toList()).isEqualTo(
            byteArrayOf(0x27, 1, 0, 0, 0, 0, 0, 0, 3, 0x41, 0x9A.toByte(), 0x02).toList(),
        )
        assertThat(aacCfg.payload.toList()).isEqualTo(byteArrayOf(0xAF.toByte(), 0, 0x11, 0x90.toByte()).toList())
        assertThat(aac.payload.toList()).isEqualTo(byteArrayOf(0xAF.toByte(), 1, 1, 2, 3, 4).toList())

        // each stream is relative to its own first packet (audio/video clocks differ), in milliseconds
        assertThat(cfg.timestamp).isEqualTo(0L)
        assertThat(key.timestamp).isEqualTo(0L)
        assertThat(delta.timestamp).isEqualTo(33L)
        assertThat(aacCfg.timestamp).isEqualTo(0L)
        // first audio frame is aligned to its arrival time (a few ms after the first video frame here)
        assertThat(aac.timestamp).isAtLeast(0L)
        assertThat(aac.timestamp).isLessThan(2_000L)
        transport.disconnect()
    }

    @Test
    fun `large frames are split into chunks and reassembled intact`() = runBlocking {
        val srv = server(Mode.ACCEPT)
        val transport = transport()
        transport.connect("rtmp://127.0.0.1:${srv.port}/live2", "k")

        val nal = ByteArray(20_000) { (it % 200 + 10).toByte() }
        val frame = byteArrayOf(0, 0, 0, 1, 0x65) + nal
        transport.sendVideo(EncodedVideoPacket(frame, 5_000, isKeyFrame = true, isCodecConfig = false))

        waitFor { srv.media.isNotEmpty() }
        assertThat(srv.media).hasSize(1)
        val payload = srv.media[0].payload
        assertThat(payload.size).isEqualTo(5 + 4 + 1 + nal.size)
        assertThat(payload.copyOfRange(10, payload.size).toList()).isEqualTo(nal.toList())
        transport.disconnect()
    }

    @Test
    fun `server rejecting the publish is reported as failure and never as connected`() = runBlocking {
        val srv = server(Mode.REJECT_BAD_NAME)
        val transport = transport()

        val result = transport.connect("rtmp://127.0.0.1:${srv.port}/live2", "wrong-key-999")

        assertThat(result).isInstanceOf(TgkResult.Failure::class.java)
        val error = (result as TgkResult.Failure).error
        assertThat(error.code).isEqualTo("RTMP_PUBLISH_REJECTED")
        assertThat(error.userMessage).contains("NetStream.Publish.BadName")
        assertThat(error.userMessage).doesNotContain("wrong-key-999")
        assertThat(transport.state.value).isEqualTo(TransportConnectionState.FAILED)
        assertThat(transport.sendAudio(EncodedAudioPacket(byteArrayOf(1), 0, false)))
            .isInstanceOf(TgkResult.Failure::class.java)
    }

    @Test
    fun `server dropping the connection during negotiation fails the connect`() = runBlocking {
        val srv = server(Mode.DROP_AFTER_CONNECT)
        val transport = transport()

        val result = transport.connect("rtmp://127.0.0.1:${srv.port}/live2", "k")

        assertThat(result).isInstanceOf(TgkResult.Failure::class.java)
        assertThat(transport.state.value).isEqualTo(TransportConnectionState.FAILED)
    }

    @Test
    fun `silent server times out instead of pretending to be connected`() = runBlocking {
        val srv = server(Mode.SILENT)
        val transport = transport(readTimeoutMs = 400)

        val result = transport.connect("rtmp://127.0.0.1:${srv.port}/live2", "k")

        assertThat(result).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((result as TgkResult.Failure).error.userMessage).contains("timed out")
        assertThat(transport.state.value).isEqualTo(TransportConnectionState.FAILED)
    }

    @Test
    fun `connection loss after publishing flips the transport to FAILED`() = runBlocking {
        val srv = server(Mode.ACCEPT)
        val transport = transport()
        transport.connect("rtmp://127.0.0.1:${srv.port}/live2", "k")
        assertThat(transport.state.value).isEqualTo(TransportConnectionState.CONNECTED)

        srv.close()

        waitFor { transport.state.value == TransportConnectionState.FAILED }
        assertThat(transport.state.value).isEqualTo(TransportConnectionState.FAILED)
        transport.disconnect()
    }

    @Test
    fun `annex-b helpers handle 3 and 4 byte start codes and already prefixed data`() {
        val mixed = byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 3, 0, 0, 1, 0x68, 9)
        assertThat(H264AnnexB.splitNalUnits(mixed).map { it.toList() })
            .containsExactly(listOf<Byte>(0x67, 1, 2, 3), listOf<Byte>(0x68, 9)).inOrder()

        val prefixed = byteArrayOf(0, 0, 0, 2, 0x41, 7)
        assertThat(H264AnnexB.toLengthPrefixed(prefixed)).isEqualTo(prefixed)
        assertThat(H264AnnexB.buildAvcDecoderConfig(byteArrayOf(0, 0, 0, 1, 0x65, 1))).isNull()
    }
}
