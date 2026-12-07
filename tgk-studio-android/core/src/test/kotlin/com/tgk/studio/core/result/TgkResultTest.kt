package com.tgk.studio.core.result

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TgkResultTest {

    @Test
    fun `map transforms success payload without altering failure`() {
        val success: TgkResult<Int> = TgkResult.Success(21)
        val mapped = success.map { it * 2 }
        assertThat(mapped).isEqualTo(TgkResult.Success(42))

        val failure: TgkResult<Int> = TgkResult.Failure(
            TgkError.Validation(userMessage = "Invalid bitrate", field = "bitrateBps"),
        )
        assertThat(failure.map { it * 2 }).isEqualTo(failure)
    }
}
