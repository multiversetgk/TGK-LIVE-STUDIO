package com.tgk.studio.integrations.rtmp

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Minimal RFC-compliant AMF0 binary serializer for RTMP 1.0 command messages
 * (connect, releaseStream, FCPublish, createStream, publish).
 */
internal object Amf0Encoder {
    private const val MARKER_NUMBER: Int = 0x00
    private const val MARKER_BOOLEAN: Int = 0x01
    private const val MARKER_STRING: Int = 0x02
    private const val MARKER_OBJECT: Int = 0x03
    private const val MARKER_NULL: Int = 0x05
    private const val MARKER_OBJECT_END: Int = 0x09

    fun writeString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeByte(MARKER_STRING)
        out.writeShort(bytes.size)
        out.write(bytes)
    }

    fun writeNumber(out: DataOutputStream, value: Double) {
        out.writeByte(MARKER_NUMBER)
        out.writeLong(java.lang.Double.doubleToRawLongBits(value))
    }

    fun writeBoolean(out: DataOutputStream, value: Boolean) {
        out.writeByte(MARKER_BOOLEAN)
        out.writeByte(if (value) 1 else 0)
    }

    fun writeNull(out: DataOutputStream) {
        out.writeByte(MARKER_NULL)
    }

    fun writeObject(out: DataOutputStream, properties: Map<String, Any>) {
        out.writeByte(MARKER_OBJECT)
        for ((key, value) in properties) {
            val keyBytes = key.toByteArray(Charsets.UTF_8)
            out.writeShort(keyBytes.size)
            out.write(keyBytes)
            when (value) {
                is String -> writeString(out, value)
                is Number -> writeNumber(out, value.toDouble())
                is Boolean -> writeBoolean(out, value)
                else -> writeNull(out)
            }
        }
        out.writeShort(0)
        out.writeByte(MARKER_OBJECT_END)
    }

    fun encodeCommand(
        commandName: String,
        transactionId: Double,
        commandObject: Map<String, Any>?,
        vararg args: Any?,
    ): ByteArray {
        val buffer = ByteArrayOutputStream()
        val data = DataOutputStream(buffer)
        writeString(data, commandName)
        writeNumber(data, transactionId)
        if (commandObject != null) {
            writeObject(data, commandObject)
        } else {
            writeNull(data)
        }
        for (arg in args) {
            when (arg) {
                null -> writeNull(data)
                is String -> writeString(data, arg)
                is Number -> writeNumber(data, arg.toDouble())
                is Boolean -> writeBoolean(data, arg)
                is Map<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    writeObject(data, arg as Map<String, Any>)
                }
            }
        }
        data.flush()
        return buffer.toByteArray()
    }
}
