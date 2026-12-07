package com.tgk.studio.integrations.rtmp

import com.tgk.studio.core.media.codec.EncodedAudioPacket
import com.tgk.studio.core.media.codec.EncodedVideoPacket
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.flow.StateFlow
import java.net.URI

data class ParsedRtmpEndpoint(
    val scheme: String,
    val host: String,
    val port: Int,
    val appPath: String,
    val useTls: Boolean,
) {
    val sanitizedTcUrl: String
        get() = "$scheme://$host:$port/$appPath"
}

enum class TransportConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    FAILED,
}

/**
 * Independent Transport Layer contract for RTMP/RTMPS broadcast output.
 * Implementations MUST perform real socket/TLS handshakes and NEVER fabricate success states.
 */
interface StreamTransport {
    val state: StateFlow<TransportConnectionState>
    val totalBytesSent: Long

    suspend fun connect(
        ingestUrl: String,
        streamKey: String,
    ): TgkResult<ParsedRtmpEndpoint>

    suspend fun sendVideo(packet: EncodedVideoPacket): TgkResult<Int>
    suspend fun sendAudio(packet: EncodedAudioPacket): TgkResult<Int>
    suspend fun disconnect()
}

object RtmpEndpointParser {
    fun parse(ingestUrl: String): TgkResult<ParsedRtmpEndpoint> {
        val validated = RtmpEndpointValidator.validateIngestUrl(ingestUrl)
        val cleanUrl = when (validated) {
            is TgkResult.Failure -> return validated
            is TgkResult.Success -> validated.data
        }
        return try {
            val uri = URI(cleanUrl)
            val scheme = uri.scheme?.lowercase()
                ?: return TgkResult.Failure(
                    TgkError.Validation(userMessage = "Missing RTMP scheme.", field = "ingestUrl"),
                )
            val host = uri.host
                ?: return TgkResult.Failure(
                    TgkError.Validation(userMessage = "Missing RTMP server host.", field = "ingestUrl"),
                )
            val useTls = scheme == "rtmps"
            val defaultPort = if (useTls) 443 else 1935
            val port = if (uri.port > 0) uri.port else defaultPort
            val appPath = uri.path.orEmpty().trim('/')
            if (appPath.isBlank()) {
                return TgkResult.Failure(
                    TgkError.Validation(
                        userMessage = "RTMP ingest URL must include an application path (e.g. /live2).",
                        field = "ingestUrl",
                    ),
                )
            }
            TgkResult.Success(
                ParsedRtmpEndpoint(
                    scheme = scheme,
                    host = host,
                    port = port,
                    appPath = appPath,
                    useTls = useTls,
                ),
            )
        } catch (_: Exception) {
            TgkResult.Failure(
                TgkError.Validation(
                    userMessage = "Malformed RTMP/RTMPS ingest URI.",
                    field = "ingestUrl",
                ),
            )
        }
    }
}
