package com.tgk.studio.engine

import android.content.Context
import com.tgk.studio.domain.multioutput.DestinationPersistence
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Stores destinations as JSON in the app-private files dir. Only Keystore ciphertext is written;
 * the plaintext stream key never touches disk.
 */
class FileDestinationPersistence(private val file: File) : DestinationPersistence {

    constructor(context: Context) : this(File(context.filesDir, "multistream_destinations.json"))

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val serializer = ListSerializer(OutputDestinationConfig.serializer())

    override fun load(): List<OutputDestinationConfig> {
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString(serializer, file.readText()) }
            .getOrDefault(emptyList())
    }

    @Synchronized
    override fun save(destinations: List<OutputDestinationConfig>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(serializer, destinations))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
