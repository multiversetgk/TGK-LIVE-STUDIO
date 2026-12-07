package com.tgk.studio.domain.streaming

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import org.junit.Test

class StreamStateMachineTest {

    @Test
    fun `allows valid live lifecycle path with reconnect recovery and safe stop`() {
        val sm = StreamStateMachine()

        assertThat(sm.transitionTo(StreamLifecycleState.Preparing("encoder"))).isInstanceOf(TgkResult.Success::class.java)
        assertThat(sm.transitionTo(StreamLifecycleState.Connecting("a.rtmps.youtube.com", 1))).isInstanceOf(TgkResult.Success::class.java)
        assertThat(
            sm.transitionTo(
                StreamLifecycleState.Live(
                    endpointHost = "a.rtmps.youtube.com",
                    encoderName = "c2.qti.avc.encoder",
                    isHardwareAccelerated = true,
                    startedAtEpochMs = 1_700_000_000_000L,
                ),
            ),
        ).isInstanceOf(TgkResult.Success::class.java)
        assertThat(
            sm.transitionTo(
                StreamLifecycleState.Reconnecting(
                    endpointHost = "a.rtmps.youtube.com",
                    attempt = 1,
                    maxAttempts = 5,
                    nextRetryDelayMs = 1500L,
                    reason = "socket_reset",
                ),
            ),
        ).isInstanceOf(TgkResult.Success::class.java)
        assertThat(sm.transitionTo(StreamLifecycleState.Stopping)).isInstanceOf(TgkResult.Success::class.java)
        assertThat(sm.transitionTo(StreamLifecycleState.Idle)).isInstanceOf(TgkResult.Success::class.java)
    }

    @Test
    fun `rejects skipping directly from Idle to Live without preparing or connecting`() {
        val sm = StreamStateMachine()
        val result = sm.transitionTo(
            StreamLifecycleState.Live(
                endpointHost = "example.com",
                encoderName = "c2.android.avc.encoder",
                isHardwareAccelerated = false,
                startedAtEpochMs = 0L,
            ),
        )
        assertThat(result).isInstanceOf(TgkResult.Failure::class.java)
        assertThat(sm.current).isEqualTo(StreamLifecycleState.Idle)
    }

    @Test
    fun `reconnect policy applies bounded exponential backoff`() {
        val policy = ReconnectPolicy(
            maxAttempts = 5,
            initialDelayMs = 1_500L,
            maxDelayMs = 10_000L,
            backoffMultiplier = 2.0,
        )
        assertThat(policy.delayForAttempt(1)).isEqualTo(1_500L)
        assertThat(policy.delayForAttempt(2)).isEqualTo(3_000L)
        assertThat(policy.delayForAttempt(3)).isEqualTo(6_000L)
        assertThat(policy.delayForAttempt(4)).isEqualTo(10_000L)
        assertThat(policy.delayForAttempt(5)).isEqualTo(10_000L)
    }

    @Test
    fun `recovers cleanly from Error state back to Idle`() {
        val sm = StreamStateMachine()
        sm.transitionTo(
            StreamLifecycleState.Error(
                error = TgkError.Hardware("ENCODER_EXHAUSTED", "All hardware encoders in use."),
                recoverable = true,
            ),
        )
        assertThat(sm.transitionTo(StreamLifecycleState.Idle)).isInstanceOf(TgkResult.Success::class.java)
    }
}
