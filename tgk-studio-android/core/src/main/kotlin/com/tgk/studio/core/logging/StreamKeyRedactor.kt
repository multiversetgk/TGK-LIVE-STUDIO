package com.tgk.studio.core.logging

/**
 * Redacts RTMP stream keys, OAuth bearer tokens, and query-string secrets before any log emission.
 * Enforces the security invariant: NEVER expose stream keys or tokens in Logcat or crash telemetry.
 */
object StreamKeyRedactor {
    private val rtmpKeyRegex = Regex(
        pattern = """(rtmps?://[^/\s]+/[^/\s]+/)([^\s?&#]+)""",
        option = RegexOption.IGNORE_CASE,
    )
    private val bearerRegex = Regex(
        pattern = """(Bearer\s+)([A-Za-z0-9\-._~+/]+=*)""",
        option = RegexOption.IGNORE_CASE,
    )
    private val sensitiveParamRegex = Regex(
        pattern = """([?&](?:stream_key|key|access_token|refresh_token|token)=)([^&\s]+)""",
        option = RegexOption.IGNORE_CASE,
    )

    fun redact(raw: String): String = raw
        .replace(rtmpKeyRegex, "$1[REDACTED_STREAM_KEY]")
        .replace(bearerRegex, "$1[REDACTED_TOKEN]")
        .replace(sensitiveParamRegex, "$1[REDACTED]")
}
