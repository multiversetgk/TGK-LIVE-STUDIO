package com.tgk.studio.feature.livestudio

import com.tgk.studio.core.i18n.TgkI18n
import com.tgk.studio.domain.interaction.TwitchIrcParser
import com.tgk.studio.domain.interaction.VtuberAndInteractionManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

data class TwitchChatState(val channel: String? = null, val connected: Boolean = false, val status: String? = null)

/**
 * Reads a public Twitch channel's chat over Twitch's documented anonymous IRC-over-WebSocket (read-only,
 * no login, no token, nothing is ever sent to the chat) and feeds it to the unified chat list.
 */
@Singleton
class TwitchChatReader @Inject constructor(
    httpClient: OkHttpClient,
    private val interaction: VtuberAndInteractionManager,
) {
    // Chat is idle for long stretches: no read timeout, keep the socket alive with periodic pings.
    private val http = httpClient.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(60, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val _state = MutableStateFlow(TwitchChatState())
    val state: StateFlow<TwitchChatState> = _state.asStateFlow()

    fun connect(rawChannel: String) {
        val channel = sanitize(rawChannel)
        disconnect()
        if (channel.isEmpty()) return
        _state.value = TwitchChatState(channel, false, TgkI18n.t("Connecting to Twitch chat...", "Twitch chat se judh rahe hain..."))
        job = scope.launch { run(channel) }
    }

    fun disconnect() {
        job?.cancel()
        job = null
        _state.value = TwitchChatState()
    }

    private suspend fun run(channel: String) {
        var failures = 0
        while (scope.isActive) {
            val closed = CompletableDeferred<Boolean>()
            var joined = false
            val ws: WebSocket = http.newWebSocket(
                Request.Builder().url("wss://irc-ws.chat.twitch.tv:443").build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send("CAP REQ :twitch.tv/tags")
                        webSocket.send("PASS SCHMOOZE")
                        webSocket.send("NICK justinfan${Random.nextInt(10_000, 99_999)}")
                        webSocket.send("JOIN #$channel")
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val now = System.currentTimeMillis()
                        val parsed = ArrayList<com.tgk.studio.domain.interaction.UnifiedChatMessage>()
                        for (line in text.split("\r\n")) {
                            when {
                                line.isEmpty() -> Unit
                                TwitchIrcParser.isPing(line) -> webSocket.send("PONG :tmi.twitch.tv")
                                line.contains(" 366 ") -> {
                                    joined = true
                                    _state.value = TwitchChatState(channel, true, null)
                                }
                                else -> TwitchIrcParser.parsePrivmsg(line, now)?.let { parsed += it }
                            }
                        }
                        if (parsed.isNotEmpty()) interaction.ingestVerifiedPlatformMessages(parsed)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { closed.complete(joined) }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { closed.complete(joined) }
                },
            )
            try {
                val hadConnection = closed.await()
                failures = if (hadConnection) 0 else failures + 1
            } finally {
                ws.cancel()
            }
            if (failures >= 6) {
                _state.value = TwitchChatState(null, false, TgkI18n.t("Could not connect to Twitch chat.", "Twitch chat se judh nahi paye."))
                return
            }
            _state.value = TwitchChatState(channel, false, TgkI18n.t("Reconnecting to Twitch chat...", "Twitch chat dobara jod rahe hain..."))
            delay((2_000L * (failures + 1)).coerceAtMost(30_000L))
        }
    }

    private fun sanitize(raw: String) = raw.trim().removePrefix("#").lowercase().filter { it.isLetterOrDigit() || it == '_' }.take(25)
}
