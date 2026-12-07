package com.tgk.studio.integrations.rtmp

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkResult
import org.junit.Test

class RtmpEndpointValidatorTest {

    @Test
    fun `accepts valid rtmps ingest endpoint`() {
        val result = RtmpEndpointValidator.validateIngestUrl("rtmps://live-api-s.facebook.com:443/rtmp/")
        assertThat(result).isInstanceOf(TgkResult.Success::class.java)
    }

    @Test
    fun `rejects http or blank ingest endpoints`() {
        val httpResult = RtmpEndpointValidator.validateIngestUrl("http://example.com/live")
        val blankResult = RtmpEndpointValidator.validateIngestUrl("   ")
        assertThat(httpResult).isInstanceOf(TgkResult.Failure::class.java)
        assertThat(blankResult).isInstanceOf(TgkResult.Failure::class.java)
    }
}
