package com.tgk.studio.integrations.facebook

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputEncodingProfile
import kotlinx.coroutines.runBlocking
import org.junit.Test

class FacebookLiveDestinationAdapterTest {

    private val adapter = FacebookLiveDestinationAdapter()

    @Test
    fun `rejects plaintext rtmp scheme because Facebook Live mandates rtmps`() {
        val plaintextConfig = OutputDestinationConfig(
            id = "fb-plain",
            displayName = "Gaming Page",
            platform = DestinationPlatform.FACEBOOK_LIVE,
            adapterKey = FacebookLiveDestinationAdapter.ADAPTER_KEY,
            accountOrPageId = "PAGE_9001",
            ingestUrl = "rtmp://live-api-s.facebook.com:80/rtmp",
            keystoreSecretAlias = "fb_alias",
            encryptedStreamKey = "enc",
        )

        val result = adapter.validateConfiguration(plaintextConfig)
        assertThat(result).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((result as TgkResult.Failure).error.code).isEqualTo("FACEBOOK_RTMPS_REQUIRED")
    }

    @Test
    fun `enforces 9 Mbps bitrate cap and redacts stream key`() = runBlocking {
        val validConfig = OutputDestinationConfig(
            id = "fb-page-1",
            displayName = "TGK Official Page",
            platform = DestinationPlatform.FACEBOOK_LIVE,
            adapterKey = FacebookLiveDestinationAdapter.ADAPTER_KEY,
            accountOrPageId = "PAGE_1001",
            ingestUrl = FacebookLiveDestinationAdapter.DEFAULT_RTMPS_INGEST,
            keystoreSecretAlias = "fb_alias",
            encryptedStreamKey = "enc",
            profile = OutputEncodingProfile(videoBitrateBps = 6_000_000),
        )

        val secret = "FB-SECRET-KEY-XYZ-777"
        val resolved = adapter.resolveIngestTarget(validConfig, secret)
        assertThat(resolved).isInstanceOf(TgkResult.Success::class.java)
        assertThat((resolved as TgkResult.Success).data.toString()).doesNotContain(secret)

        val tooHighBitrate = validConfig.copy(
            profile = OutputEncodingProfile(videoBitrateBps = 12_000_000),
        )
        val bitrateRes = adapter.validateConfiguration(tooHighBitrate)
        assertThat(bitrateRes).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((bitrateRes as TgkResult.Failure).error.code).isEqualTo("FACEBOOK_BITRATE_EXCEEDED")
    }
}
