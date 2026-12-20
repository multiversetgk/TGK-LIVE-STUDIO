package com.tgk.studio.integrations.youtube

import java.io.ByteArrayOutputStream

/**
 * Splits a streamed JSON array (`[ {..}, {..} ...` that may still be open) into its top-level
 * objects as soon as each one is complete. Works on raw bytes: `{ } " \` are ASCII and never
 * appear inside a multi-byte UTF-8 sequence, so chunks may be cut anywhere.
 */
class JsonObjectStreamSplitter {
    private val current = ByteArrayOutputStream()
    private var depth = 0
    private var inString = false
    private var escaped = false

    /** Feeds [length] bytes and returns every object completed by them (as UTF-8 text). */
    fun feed(bytes: ByteArray, length: Int): List<String> {
        var out: MutableList<String>? = null
        for (i in 0 until length) {
            val b = bytes[i].toInt()
            if (depth == 0) {
                if (b == '{'.code) {
                    depth = 1
                    current.reset()
                    current.write(b)
                }
                continue
            }
            current.write(b)
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (b == '\\'.code) {
                    escaped = true
                } else if (b == '"'.code) {
                    inString = false
                }
                continue
            }
            when (b) {
                '"'.code -> inString = true
                '{'.code -> depth++
                '}'.code -> {
                    depth--
                    if (depth == 0) {
                        if (out == null) out = mutableListOf()
                        out.add(current.toString(Charsets.UTF_8.name()))
                        current.reset()
                    }
                }
            }
        }
        return out ?: emptyList()
    }
}
