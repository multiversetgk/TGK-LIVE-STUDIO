package com.tgk.studio.integrations.rtmp

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationAdapter
import com.tgk.studio.domain.multioutput.DestinationAdapterRegistry
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.ResolvedIngestTarget
import kotlinx.coroutines.runBlocking
import org.junit.Test

class DestinationAdaptersTest {

    @Test
    fun `custom RTMP adapter resolves valid server and registry supports plugging in future platform adapters`() =
        runBlocking {
            val customAdapter = CustomRtmpDestinationAdapter()
            val futureAdapter = object : DestinationAdapter {
                override val adapterKey: String = "future_platform_v1"
                override val platform: DestinationPlatform = DestinationPlatform.CUSTOM_ADAPTER
                override val displayName: String = "Future Platform"
                override fun recommendedMaxBitrateBps(): Int = 15_000_000
                override fun recommendedMaxFps(): Int = 60
                override fun validateConfiguration(config: OutputDestinationConfig) = TgkResult.Success(Unit)
                override suspend fun resolveIngestTarget(
                    config: OutputDestinationConfig,
                    decryptedStreamKey: String,
                ) = TgkResult.Success(
                    ResolvedIngestTarget(
                        ingestUrl = config.ingestUrl,
                        streamKey = decryptedStreamKey,
                        host = "ingest.future.tv",
                        port = 443,
                        useTls = true,
                    ),
                )
            }

            val registry = DestinationAdapterRegistry(listOf(customAdapter))
            registry.register(futureAdapter)

            val rtmpConfig = OutputDestinationConfig(
                id = "custom-1",
                displayName = "Studio Nginx RTMP",
                platform = DestinationPlatform.CUSTOM_RTMP,
                adapterKey = CustomRtmpDestinationAdapter.ADAPTER_KEY,
                accountOrPageId = "studio-srv",
                ingestUrl = "rtmps://ingest.studio.internal:443/live",
                keystoreSecretAlias = "custom_alias",
                encryptedStreamKey = "enc",
            )
            val resolved = customAdapter.resolveIngestTarget(rtmpConfig, "super-secret-custom-key")
            assertThat(resolved).isInstanceOf(TgkResult.Success::class.java)
            assertThat((resolved as TgkResult.Success).data.toString())
                .doesNotContain("super-secret-custom-key")

            val futureConfig = rtmpConfig.copy(
                id = "future-1",
                platform = DestinationPlatform.CUSTOM_ADAPTER,
                adapterKey = "future_platform_v1",
            )
            val foundFuture = registry.findForConfig(futureConfig)
            assertThat(foundFuture).isInstanceOf(TgkResult.Success::class.java)
            assertThat((foundFuture as TgkResult.Success).data.adapterKey)
                .isEqualTo("future_platform_v1")
        }
}
