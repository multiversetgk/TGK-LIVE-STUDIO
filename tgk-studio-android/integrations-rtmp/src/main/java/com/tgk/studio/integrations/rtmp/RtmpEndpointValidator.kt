package com.tgk.studio.integrations.rtmp

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult

/**
 * Validates custom RTMP / RTMPS ingest endpoints before persisting or initializing sockets.
 * Never embeds or logs stream keys.
 */
object RtmpEndpointValidator {
    private val allowedSchemes = setOf("rtmp://", "rtmps://")

    fun validateIngestUrl(url: String): TgkResult<String> {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    userMessage = "Ingest URL must not be empty.",
                    field = "ingestUrl",
                ),
            )
        }
        val hasValidScheme = allowedSchemes.any { trimmed.startsWith(it, ignoreCase = true) }
        if (!hasValidScheme) {
            return TgkResult.Failure(
                TgkError.Validation(
                    userMessage = "Ingest URL must start with rtmp:// or rtmps://.",
                    field = "ingestUrl",
                ),
            )
        }
        val withoutScheme = trimmed.substringAfter("://")
        if (withoutScheme.isBlank() || withoutScheme.contains(" ")) {
            return TgkResult.Failure(
                TgkError.Validation(
                    userMessage = "Ingest URL contains an invalid host or whitespace.",
                    field = "ingestUrl",
                ),
            )
        }
        return TgkResult.Success(trimmed)
    }
}
