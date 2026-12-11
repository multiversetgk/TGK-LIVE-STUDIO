package com.tgk.studio.engine

import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileDestinationPersistenceTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun config(id: String) = OutputDestinationConfig(
        id = id,
        displayName = "Twitch",
        platform = DestinationPlatform.CUSTOM_RTMP,
        adapterKey = "custom_rtmp",
        accountOrPageId = "acc",
        ingestUrl = "rtmps://ingest.example.com:443/app",
        keystoreSecretAlias = "tgk_stream_key_$id",
        encryptedStreamKey = "CIPHERTEXT",
        selectedForBatchStart = false,
    )

    @Test
    fun savedDestinationsAreRestoredByANewInstance() {
        val file = tmp.newFile("dest.json")
        FileDestinationPersistence(file).save(listOf(config("a"), config("b")))

        val restored = FileDestinationPersistence(file).load()
        assertEquals(listOf("a", "b"), restored.map { it.id })
        assertEquals(config("a"), restored.first())
    }

    @Test
    fun missingOrCorruptFileLoadsAsEmpty() {
        val file = java.io.File(tmp.root, "none.json")
        assertTrue(FileDestinationPersistence(file).load().isEmpty())
        file.writeText("{not json")
        assertTrue(FileDestinationPersistence(file).load().isEmpty())
    }
}
