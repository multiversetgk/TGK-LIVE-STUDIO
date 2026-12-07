package com.tgk.studio.integrations.youtube

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputEncodingProfile
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import kotlinx.coroutines.runBlocking
import org.junit.Test

class YouTubeDestinationAdapterTest {

    private val adapter = YouTubeDestinationAdapter()

    @Test
    fun `resolves multiple YouTube channels in 16x9 and 9x16 without leaking stream keys in toString`() =
        runBlocking {
            val channelOne = OutputDestinationConfig(
                id = "yt-main",
                displayName = "Main Channel",
                platform = DestinationPlatform.YOUTUBE,
                adapterKey = YouTubeDestinationAdapter.ADAPTER_KEY,
                accountOrPageId = "UC_MAIN_123",
                ingestUrl = YouTubeDestinationAdapter.DEFAULT_PRIMARY_RTMPS_INGEST,
                keystoreSecretAlias = "yt_main_alias",
                encryptedStreamKey = "enc",
                profile = OutputEncodingProfile(
                    orientation = OutputOrientation.LANDSCAPE_16_9,
                    resolution = OutputResolution.FHD_1080P_LANDSCAPE,
                ),
            )
            val channelShorts = channelOne.copy(
                id = "yt-shorts",
                displayName = "Shorts Channel",
                accountOrPageId = "UC_SHORTS_456",
                profile = OutputEncodingProfile(
                    orientation = OutputOrientation.PORTRAIT_9_16,
                    resolution = OutputResolution.HD_720P_PORTRAIT,
                ),
            )

            val secretKey = "yt-ultra-secret-live-key-9988"
            val res1 = adapter.resolveIngestTarget(channelOne, secretKey)
            val res2 = adapter.resolveIngestTarget(channelShorts, secretKey)

            assertThat(res1).isInstanceOf(TgkResult.Success::class.java)
            assertThat(res2).isInstanceOf(TgkResult.Success::class.java)

            val target1 = (res1 as TgkResult.Success).data
            assertThat(target1.useTls).isTrue()
            assertThat(target1.port).isEqualTo(443)
            assertThat(target1.toString()).doesNotContain(secretKey)
            assertThat(target1.toString()).contains("[REDACTED]")
        }

    @Test
    fun `rejects non-YouTube ingest host`() {
        val badHost = OutputDestinationConfig(
            id = "yt-bad",
            displayName = "Spoofed Host",
            platform = DestinationPlatform.YOUTUBE,
            adapterKey = YouTubeDestinationAdapter.ADAPTER_KEY,
            accountOrPageId = "UC_1",
            ingestUrl = "rtmps://evil.example.com:443/live2",
            keystoreSecretAlias = "a",
            encryptedStreamKey = "e",
        )

        val validation = adapter.validateConfiguration(badHost)
        assertThat(validation).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((validation as TgkResult.Failure).error.code).isEqualTo("YOUTUBE_HOST_MISMATCH")
    }
}
