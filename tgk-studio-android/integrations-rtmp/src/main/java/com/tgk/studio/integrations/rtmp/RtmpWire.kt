package com.tgk.studio.integrations.rtmp

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** One fully reassembled RTMP message. */
internal class RtmpMessage(
    val typeId: Int,
    val streamId: Int,
    val timestamp: Long,
    val payload: ByteArray,
)

/** Counts every byte pulled off the wire; needed for RTMP Acknowledgement messages. */
internal class CountingInputStream(source: InputStream) : FilterInputStream(source) {
    @Volatile
    var count: Long = 0L
        private set

    override fun read(): Int = super.read().also { if (it >= 0) count++ }

    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, len).also { if (it > 0) count += it }
}

/**
 * RTMP chunk stream de-multiplexer (RTMP 1.0 spec §5.3): reads chunk headers of format 0-3,
 * basic headers with 1-3 bytes, extended timestamps and interleaved chunk streams, and
 * hands back complete messages. Used for everything the server sends to us.
 */
internal class RtmpChunkReader(private val input: DataInputStream) {
    /** Inbound chunk size; changed by the server through a Set Chunk Size message. */
    var chunkSize: Int = DEFAULT_CHUNK_SIZE

    private class ChunkStreamState {
        var timestamp = 0L
        var timestampDelta = 0L
        var length = 0
        var typeId = 0
        var streamId = 0
        var extendedTimestamp = false
        var buffer: ByteArrayOutputStream? = null
        var remaining = 0
    }

    private val streams = HashMap<Int, ChunkStreamState>()

    @Throws(IOException::class)
    fun readMessage(): RtmpMessage {
        while (true) {
            val first = input.readUnsignedByte()
            val fmt = first ushr 6
            var csid = first and 0x3F
            if (csid == 0) {
                csid = 64 + input.readUnsignedByte()
            } else if (csid == 1) {
                csid = 64 + input.readUnsignedByte() + input.readUnsignedByte() * 256
            }
            val cs = streams.getOrPut(csid) { ChunkStreamState() }
            val startsNewMessage = cs.buffer == null

            when (fmt) {
                0 -> {
                    val ts = readU24()
                    cs.length = readU24()
                    cs.typeId = input.readUnsignedByte()
                    cs.streamId = Integer.reverseBytes(input.readInt())
                    cs.extendedTimestamp = ts == EXTENDED_TS_MARKER
                    cs.timestamp = if (cs.extendedTimestamp) input.readInt().toLong() and 0xFFFFFFFFL else ts.toLong()
                    cs.timestampDelta = 0L
                }
                1 -> {
                    val delta = readU24()
                    cs.length = readU24()
                    cs.typeId = input.readUnsignedByte()
                    cs.extendedTimestamp = delta == EXTENDED_TS_MARKER
                    cs.timestampDelta =
                        if (cs.extendedTimestamp) input.readInt().toLong() and 0xFFFFFFFFL else delta.toLong()
                    if (startsNewMessage) cs.timestamp += cs.timestampDelta
                }
                2 -> {
                    val delta = readU24()
                    cs.extendedTimestamp = delta == EXTENDED_TS_MARKER
                    cs.timestampDelta =
                        if (cs.extendedTimestamp) input.readInt().toLong() and 0xFFFFFFFFL else delta.toLong()
                    if (startsNewMessage) cs.timestamp += cs.timestampDelta
                }
                else -> {
                    // fmt 3: no header. Servers repeat the extended timestamp on every chunk of a message.
                    if (cs.extendedTimestamp) input.readInt()
                    if (startsNewMessage) cs.timestamp += cs.timestampDelta
                }
            }

            if (startsNewMessage) {
                if (cs.length < 0 || cs.length > MAX_MESSAGE_BYTES) {
                    throw IOException("RTMP message length out of range: ${cs.length}")
                }
                cs.buffer = ByteArrayOutputStream(cs.length.coerceAtMost(64 * 1024))
                cs.remaining = cs.length
            }

            val toRead = minOf(chunkSize, cs.remaining)
            if (toRead > 0) {
                val chunk = ByteArray(toRead)
                input.readFully(chunk)
                cs.buffer!!.write(chunk)
                cs.remaining -= toRead
            }

            if (cs.remaining == 0) {
                val payload = cs.buffer!!.toByteArray()
                cs.buffer = null
                return RtmpMessage(cs.typeId, cs.streamId, cs.timestamp, payload)
            }
        }
    }

    private fun readU24(): Int =
        (input.readUnsignedByte() shl 16) or (input.readUnsignedByte() shl 8) or input.readUnsignedByte()

    companion object {
        const val DEFAULT_CHUNK_SIZE = 128
        const val EXTENDED_TS_MARKER = 0xFFFFFF
        const val MAX_MESSAGE_BYTES = 16 * 1024 * 1024
    }
}

/** Writes RTMP messages as chunk stream format-0 / format-3 chunks. */
internal object RtmpChunkWriter {
    /** @return number of bytes written to [out] (headers + payload). */
    fun write(
        out: OutputStream,
        chunkSize: Int,
        csid: Int,
        timestampMs: Int,
        messageTypeId: Int,
        streamId: Int,
        payload: ByteArray,
    ): Int {
        val data = DataOutputStream(out)
        var written = 0
        var offset = 0
        val extended = timestampMs >= 0xFFFFFF
        val headerTs = if (extended) 0xFFFFFF else timestampMs.coerceAtLeast(0)

        if (payload.isEmpty()) {
            // Still needs one header so zero-length messages are delivered.
            written += writeFirstHeader(data, csid, headerTs, 0, messageTypeId, streamId, extended, timestampMs)
            return written
        }
        while (offset < payload.size) {
            if (offset == 0) {
                written += writeFirstHeader(
                    data, csid, headerTs, payload.size, messageTypeId, streamId, extended, timestampMs,
                )
            } else {
                data.writeByte(0xC0 or (csid and 0x3F))
                written += 1
                if (extended) {
                    data.writeInt(timestampMs)
                    written += 4
                }
            }
            val toSend = minOf(chunkSize, payload.size - offset)
            data.write(payload, offset, toSend)
            offset += toSend
            written += toSend
        }
        return written
    }

    private fun writeFirstHeader(
        out: DataOutputStream,
        csid: Int,
        headerTs: Int,
        length: Int,
        typeId: Int,
        streamId: Int,
        extended: Boolean,
        timestampMs: Int,
    ): Int {
        out.writeByte(csid and 0x3F) // fmt 0
        out.writeByte((headerTs ushr 16) and 0xFF)
        out.writeByte((headerTs ushr 8) and 0xFF)
        out.writeByte(headerTs and 0xFF)
        out.writeByte((length ushr 16) and 0xFF)
        out.writeByte((length ushr 8) and 0xFF)
        out.writeByte(length and 0xFF)
        out.writeByte(typeId and 0xFF)
        out.writeInt(Integer.reverseBytes(streamId)) // message stream id is little-endian
        var n = 12
        if (extended) {
            out.writeInt(timestampMs)
            n += 4
        }
        return n
    }
}

/** Minimal AMF0 reader for server command replies (_result / _error / onStatus). */
internal object Amf0Decoder {
    /** Decodes as many top-level values as possible; a malformed tail is dropped, never thrown. */
    fun decodeAll(data: ByteArray): List<Any?> {
        val input = DataInputStream(ByteArrayInputStream(data))
        val values = ArrayList<Any?>()
        try {
            while (input.available() > 0) values += readValue(input)
        } catch (_: IOException) {
            // keep what parsed cleanly
        }
        return values
    }

    private fun readValue(input: DataInputStream): Any? {
        return when (val marker = input.readUnsignedByte()) {
            0x00 -> input.readDouble()
            0x01 -> input.readUnsignedByte() != 0
            0x02 -> readUtf(input, input.readUnsignedShort())
            0x03 -> readProperties(input)
            0x05, 0x06 -> null
            0x08 -> {
                input.readInt() // approximate count, entries are terminated by the end marker
                readProperties(input)
            }
            0x0A -> {
                val count = input.readInt()
                if (count < 0 || count > 10_000) throw IOException("bad AMF0 array")
                List(count) { readValue(input) }
            }
            0x0B -> {
                val ms = input.readDouble()
                input.readShort()
                ms
            }
            0x0C -> readUtf(input, input.readInt())
            else -> throw IOException("Unsupported AMF0 marker 0x${marker.toString(16)}")
        }
    }

    private fun readProperties(input: DataInputStream): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        while (true) {
            val keyLength = input.readUnsignedShort()
            if (keyLength == 0) {
                val end = input.readUnsignedByte()
                if (end != 0x09) throw IOException("AMF0 object not terminated")
                return map
            }
            val key = readUtf(input, keyLength)
            map[key] = readValue(input)
        }
    }

    private fun readUtf(input: DataInputStream, length: Int): String {
        if (length < 0 || length > 1_000_000) throw IOException("bad AMF0 string length")
        val bytes = ByteArray(length)
        try {
            input.readFully(bytes)
        } catch (e: EOFException) {
            throw IOException("truncated AMF0 string", e)
        }
        return String(bytes, Charsets.UTF_8)
    }
}

/**
 * MediaCodec emits H.264 in Annex-B (00 00 00 01 start codes) and its codec-config buffer holds raw
 * SPS+PPS. FLV/RTMP needs an AVCDecoderConfigurationRecord for the config packet and 4-byte
 * length-prefixed NAL units for frames; without this conversion players receive undecodable video.
 */
internal object H264AnnexB {
    fun hasStartCode(data: ByteArray): Boolean = startCodeLengthAt(data, 0) > 0

    /** Splits an Annex-B buffer into NAL units (without start codes). */
    fun splitNalUnits(data: ByteArray): List<ByteArray> {
        val starts = ArrayList<Pair<Int, Int>>() // (index of start code, start code length)
        var i = 0
        while (i < data.size - 2) {
            val len = startCodeLengthAt(data, i)
            if (len > 0) {
                starts += i to len
                i += len
            } else {
                i++
            }
        }
        if (starts.isEmpty()) return emptyList()
        return starts.mapIndexed { idx, (pos, len) ->
            val from = pos + len
            val to = if (idx + 1 < starts.size) starts[idx + 1].first else data.size
            data.copyOfRange(from, to)
        }.filter { it.isNotEmpty() }
    }

    /** Annex-B (or already length-prefixed) frame data -> 4-byte length-prefixed NAL units. */
    fun toLengthPrefixed(data: ByteArray): ByteArray {
        if (!hasStartCode(data)) return data
        val out = ByteArrayOutputStream(data.size + 8)
        val dos = DataOutputStream(out)
        for (nal in splitNalUnits(data)) {
            dos.writeInt(nal.size)
            dos.write(nal)
        }
        return out.toByteArray()
    }

    /** Builds an AVCDecoderConfigurationRecord from Annex-B SPS+PPS; null when either is missing. */
    fun buildAvcDecoderConfig(annexBConfig: ByteArray): ByteArray? {
        val nals = if (hasStartCode(annexBConfig)) splitNalUnits(annexBConfig) else return null
        val sps = nals.firstOrNull { (it[0].toInt() and 0x1F) == 7 && it.size >= 4 } ?: return null
        val pps = nals.firstOrNull { (it[0].toInt() and 0x1F) == 8 } ?: return null
        val out = ByteArrayOutputStream()
        val dos = DataOutputStream(out)
        dos.writeByte(1) // configurationVersion
        dos.writeByte(sps[1].toInt() and 0xFF) // AVCProfileIndication
        dos.writeByte(sps[2].toInt() and 0xFF) // profile_compatibility
        dos.writeByte(sps[3].toInt() and 0xFF) // AVCLevelIndication
        dos.writeByte(0xFC or 0x03) // reserved + lengthSizeMinusOne = 3 (4-byte NAL lengths)
        dos.writeByte(0xE0 or 1) // reserved + numOfSequenceParameterSets
        dos.writeShort(sps.size)
        dos.write(sps)
        dos.writeByte(1) // numOfPictureParameterSets
        dos.writeShort(pps.size)
        dos.write(pps)
        return out.toByteArray()
    }

    private fun startCodeLengthAt(data: ByteArray, i: Int): Int {
        if (i + 3 <= data.size && data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte()) return 3
        if (i + 4 <= data.size && data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
            data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()
        ) {
            return 4
        }
        return 0
    }
}
