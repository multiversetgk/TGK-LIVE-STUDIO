package com.tgk.studio.core.logging

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StreamKeyRedactorTest {

    @Test
    fun `redact strips RTMP stream keys while keeping server host`() {
        val input = "Connecting to rtmps://a.rtmps.youtube.com/live2/abcd-1234-efgh-5678"
        val redacted = StreamKeyRedactor.redact(input)

        assertThat(redacted).contains("rtmps://a.rtmps.youtube.com/live2/[REDACTED_STREAM_KEY]")
        assertThat(redacted).doesNotContain("abcd-1234-efgh-5678")
    }

    @Test
    fun `redact strips OAuth Bearer tokens and query parameters`() {
        val input = "Authorization: Bearer ya29.secretTokenValue GET /live?access_token=tok_999&part=snippet"
        val redacted = StreamKeyRedactor.redact(input)

        assertThat(redacted).doesNotContain("ya29.secretTokenValue")
        assertThat(redacted).doesNotContain("tok_999")
        assertThat(redacted).contains("Bearer [REDACTED_TOKEN]")
        assertThat(redacted).contains("access_token=[REDACTED]")
    }
}
