package com.tgk.studio.integrations.youtube

import org.junit.Assert.assertEquals
import org.junit.Test

class JsonObjectStreamSplitterTest {
    private fun feedAll(splitter: JsonObjectStreamSplitter, text: String, chunk: Int): List<String> {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val out = mutableListOf<String>()
        var i = 0
        while (i < bytes.size) {
            val n = minOf(chunk, bytes.size - i)
            out += splitter.feed(bytes.copyOfRange(i, i + n), n)
            i += n
        }
        return out
    }

    @Test
    fun splitsObjectsOfAnOpenArrayAcrossArbitraryChunks() {
        val text = "[{\"a\":\"x}y\",\"n\":{\"k\":1}},\n{\"b\":\"quote \\\" } {\",\"t\":\"नमस्ते\"}"
        for (chunk in listOf(1, 3, 7, 100)) {
            val objs = feedAll(JsonObjectStreamSplitter(), text, chunk)
            assertEquals("chunk=$chunk", 2, objs.size)
            assertEquals("{\"a\":\"x}y\",\"n\":{\"k\":1}}", objs[0])
            assertEquals("{\"b\":\"quote \\\" } {\",\"t\":\"नमस्ते\"}", objs[1])
        }
    }

    @Test
    fun incompleteObjectIsNotEmittedYet() {
        val splitter = JsonObjectStreamSplitter()
        assertEquals(0, feedAll(splitter, "[{\"a\":1", 4).size)
        assertEquals(listOf("{\"a\":1}"), feedAll(splitter, "}", 4))
    }
}
