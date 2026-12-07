package com.tgk.studio.integrations.rtmp

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.streaming.ReconnectPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RtmpTransportAndReconnectTest {

    @Test
    fun `parses rtmp and rtmps endpoints with correct default ports`() {
        val rtmps = RtmpEndpointParser.parse("rtmps://a.rtmps.youtube.com/live2")
        assertThat(rtmps).isInstanceOf(TgkResult.Success::class.java)
        val parsed = (rtmps as TgkResult.Success).data
        assertThat(parsed.useTls).isTrue()
        assertThat(parsed.port).isEqualTo(443)
        assertThat(parsed.appPath).isEqualTo("live2")

        val rtmp = RtmpEndpointParser.parse("rtmp://ingest.example.com/app")
        assertThat(rtmp).isInstanceOf(TgkResult.Success::class.java)
        val plain = (rtmp as TgkResult.Success).data
        assertThat(plain.useTls).isFalse()
        assertThat(plain.port).isEqualTo(1935)
    }

    @Test
    fun `amf0 encoder writes command name, transaction id, and arguments`() {
        val payload = Amf0Encoder.encodeCommand("publish", 5.0, null, "test-key", "live")
        assertThat(payload[0]).isEqualTo(0x02.toByte()) // AMF0 String marker
        assertThat(payload.toString(Charsets.UTF_8)).contains("publish")
        assertThat(payload.toString(Charsets.UTF_8)).contains("live")
    }

    @Test
    fun `rtmp socket transport never fakes success against unreachable localhost port`() = runTest {
        val transport = RtmpSocketTransport(
            ioDispatcher = Dispatchers.IO,
            connectTimeoutMs = 300,
            readTimeoutMs = 300,
        )
        // Port 1 on loopback refuses connections — transport MUST return Failure and state FAILED.
        val result = transport.connect(
            ingestUrl = "rtmp://127.0.0.1:1/live",
            streamKey = "never-logged-secret-key",
        )

        assertThat(result).isInstanceOf(TgkResult.Failure::class.java)
        val error = (result as TgkResult.Failure).error
        assertThat(error.code).isEqualTo("RTMP_CONNECT_FAILED")
        assertThat(error.userMessage).doesNotContain("never-logged-secret-key")
        assertThat(transport.state.value).isEqualTo(TransportConnectionState.FAILED)
    }

    @Test
    fun `reconnect coordinator retries until connection succeeds or maxAttempts exhausted`() = runTest {
        val observer = object : NetworkAvailabilityObserver {
            override val isNetworkValidated: StateFlow<Boolean> = MutableStateFlow(true)
            override fun startObserving() = Unit
            override fun stopObserving() = Unit
        }
        val coordinator = ReconnectCoordinator(observer)
        val policy = ReconnectPolicy(maxAttempts = 3, initialDelayMs = 10L, maxDelayMs = 40L)

        var attemptsSeen = 0
        val result = coordinator.executeWithReconnect(
            policy = policy,
            onSchedulingAttempt = { _, _ -> },
            attemptConnect = { attempt ->
                attemptsSeen = attempt
                if (attempt < 3) {
                    TgkResult.Failure(TgkError.Network(userMessage = "Connection reset"))
                } else {
                    TgkResult.Success(Unit)
                }
            },
        )

        assertThat(result).isInstanceOf(TgkResult.Success::class.java)
        assertThat(attemptsSeen).isEqualTo(3)
    }
}
