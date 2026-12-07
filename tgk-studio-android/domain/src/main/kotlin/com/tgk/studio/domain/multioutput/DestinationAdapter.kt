package com.tgk.studio.domain.multioutput

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult

/**
 * Resolved RTMP/RTMPS broadcast target returned by a DestinationAdapter.
 * Overrides toString() to guarantee stream keys are NEVER printed in logs or crash dumps.
 */
data class ResolvedIngestTarget(
    val ingestUrl: String,
    val streamKey: String,
    val host: String,
    val port: Int,
    val useTls: Boolean,
    val platformMetadata: Map<String, String> = emptyMap(),
) {
    override fun toString(): String =
        "ResolvedIngestTarget(ingestUrl=$ingestUrl, host=$host, port=$port, useTls=$useTls, streamKey=[REDACTED])"
}

/**
 * Pluggable platform adapter contract supporting multiple YouTube channels,
 * Facebook Live Pages, custom RTMP/RTMPS servers, and future streaming platforms.
 */
interface DestinationAdapter {
    val adapterKey: String
    val platform: DestinationPlatform
    val displayName: String

    fun supportsOrientation(orientation: OutputOrientation): Boolean = true
    fun recommendedMaxBitrateBps(): Int
    fun recommendedMaxFps(): Int

    fun validateConfiguration(config: OutputDestinationConfig): TgkResult<Unit>

    suspend fun resolveIngestTarget(
        config: OutputDestinationConfig,
        decryptedStreamKey: String,
    ): TgkResult<ResolvedIngestTarget>
}

/**
 * Thread-safe registry for built-in and future platform adapters.
 * New platforms can be registered without modifying OutputSessionManager.
 */
class DestinationAdapterRegistry(
    initialAdapters: Collection<DestinationAdapter> = emptyList(),
) {
    private val adaptersByKey = LinkedHashMap<String, DestinationAdapter>()

    init {
        initialAdapters.forEach { register(it) }
    }

    @Synchronized
    fun register(adapter: DestinationAdapter) {
        adaptersByKey[adapter.adapterKey] = adapter
    }

    @Synchronized
    fun findByKey(adapterKey: String): DestinationAdapter? = adaptersByKey[adapterKey]

    @Synchronized
    fun findForConfig(config: OutputDestinationConfig): TgkResult<DestinationAdapter> {
        val byKey = adaptersByKey[config.adapterKey]
        if (byKey != null) return TgkResult.Success(byKey)

        val byPlatform = adaptersByKey.values.firstOrNull { it.platform == config.platform }
        if (byPlatform != null) return TgkResult.Success(byPlatform)

        return TgkResult.Failure(
            TgkError.Validation(
                code = "UNSUPPORTED_DESTINATION_ADAPTER",
                userMessage = "No registered DestinationAdapter for '${config.adapterKey}' (${config.platform}).",
                field = "adapterKey",
            ),
        )
    }

    @Synchronized
    fun registeredAdapters(): List<DestinationAdapter> = adaptersByKey.values.toList()
}
