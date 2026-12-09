package com.tgk.studio.core.security

import com.tgk.studio.core.logging.StreamKeyRedactor
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import java.net.InetAddress
import java.net.URI

/**
 * Production input and API request validator for TGK STUDIO.
 * Blocks malformed schemes, CRLF header injection, oversized payloads,
 * and SSRF attempts against loopback, link-local metadata, or private RFC1918 ranges.
 */
object InputAndApiRequestValidator {

    private val CONTROL_CHAR_REGEX = Regex("[\\r\\n\\u0000-\\u001F\\u007F]")
    private val ALLOWED_OAUTH_REDIRECT_SCHEMES = setOf("com.tgk.studio.oauth")

    fun validateRtmpIngestUrl(
        rawUrl: String,
        requireTls: Boolean = false,
        allowPrivateHostsForTesting: Boolean = false,
    ): TgkResult<URI> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 512 || CONTROL_CHAR_REGEX.containsMatchIn(trimmed)) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "INVALID_RTMP_URL_FORMAT",
                    userMessage = "Ingest URL is empty, too long, or contains illegal control characters.",
                    field = "ingestUrl",
                ),
            )
        }

        val uri = runCatching { URI(trimmed) }.getOrElse {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "MALFORMED_RTMP_URI",
                    userMessage = "Ingest URL is not a valid URI.",
                    field = "ingestUrl",
                ),
            )
        }

        val scheme = uri.scheme?.lowercase()
        val validScheme = if (requireTls) scheme == "rtmps" else (scheme == "rtmp" || scheme == "rtmps")
        if (!validScheme) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = if (requireTls) "RTMPS_REQUIRED" else "INVALID_RTMP_SCHEME",
                    userMessage = if (requireTls) {
                        "This platform requires encrypted rtmps:// transport."
                    } else {
                        "Ingest URL must begin with rtmp:// or rtmps://."
                    },
                    field = "ingestUrl",
                ),
            )
        }

        val host = uri.host?.lowercase()?.trim().orEmpty()
        if (host.isEmpty()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "MISSING_RTMP_HOST",
                    userMessage = "Ingest URL must include a valid host name.",
                    field = "ingestUrl",
                ),
            )
        }

        if (!allowPrivateHostsForTesting && isPrivateOrMetadataHost(host)) {
            return TgkResult.Failure(
                TgkError.Security(
                    code = "SSRF_PRIVATE_HOST_BLOCKED",
                    userMessage = "Localhost, link-local metadata, and private network ingest hosts are blocked.",
                ),
            )
        }

        return TgkResult.Success(uri)
    }

    fun validateHttpsApiUrl(
        rawUrl: String,
        allowedHosts: Set<String> = emptySet(),
        allowLoopbackForTesting: Boolean = false,
    ): TgkResult<URI> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || CONTROL_CHAR_REGEX.containsMatchIn(trimmed)) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "INVALID_API_URL",
                    userMessage = "API endpoint URL is empty or contains illegal characters.",
                    field = "apiUrl",
                ),
            )
        }

        val uri = runCatching { URI(trimmed) }.getOrElse {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "MALFORMED_API_URI",
                    userMessage = "API endpoint URL could not be parsed.",
                    field = "apiUrl",
                ),
            )
        }

        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase().orEmpty()
        val isLoopback = host == "localhost" || host == "127.0.0.1" || host == "::1"

        if (scheme != "https" && !(allowLoopbackForTesting && scheme == "http" && isLoopback)) {
            return TgkResult.Failure(
                TgkError.Security(
                    code = "HTTPS_REQUIRED",
                    userMessage = "All production API traffic must use HTTPS.",
                ),
            )
        }

        if (!allowLoopbackForTesting && isPrivateOrMetadataHost(host)) {
            return TgkResult.Failure(
                TgkError.Security(
                    code = "SSRF_API_HOST_BLOCKED",
                    userMessage = "Requests to loopback, metadata, or private LAN addresses are blocked.",
                ),
            )
        }

        if (allowedHosts.isNotEmpty() && !allowedHosts.any { allowed ->
                host == allowed.lowercase() || host.endsWith(".${allowed.lowercase()}")
            }
        ) {
            return TgkResult.Failure(
                TgkError.Security(
                    code = "UNTRUSTED_API_HOST",
                    userMessage = "API host '$host' is not on the authorized allowlist.",
                ),
            )
        }

        return TgkResult.Success(uri)
    }

    fun validateUserLabel(
        fieldName: String,
        value: String,
        maxLength: Int = 120,
    ): TgkResult<String> {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "EMPTY_${fieldName.uppercase()}",
                    userMessage = "$fieldName cannot be empty.",
                    field = fieldName,
                ),
            )
        }
        if (trimmed.length > maxLength) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "TOO_LONG_${fieldName.uppercase()}",
                    userMessage = "$fieldName must be $maxLength characters or fewer.",
                    field = fieldName,
                ),
            )
        }
        if (CONTROL_CHAR_REGEX.containsMatchIn(trimmed)) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "ILLEGAL_CHARS_${fieldName.uppercase()}",
                    userMessage = "$fieldName contains unsupported control characters.",
                    field = fieldName,
                ),
            )
        }
        return TgkResult.Success(trimmed)
    }

    fun validateOAuthRedirectUri(redirectUri: String): TgkResult<URI> {
        val uri = runCatching { URI(redirectUri.trim()) }.getOrElse {
            return TgkResult.Failure(
                TgkError.Security(
                    code = "INVALID_OAUTH_REDIRECT",
                    userMessage = "OAuth redirect URI is malformed.",
                ),
            )
        }
        if (uri.scheme?.lowercase() !in ALLOWED_OAUTH_REDIRECT_SCHEMES) {
            return TgkResult.Failure(
                TgkError.Security(
                    code = "UNTRUSTED_OAUTH_REDIRECT_SCHEME",
                    userMessage = "OAuth redirect URI scheme is not registered for TGK STUDIO.",
                ),
            )
        }
        return TgkResult.Success(uri)
    }

    fun isPrivateOrMetadataHost(host: String): Boolean {
        val normalized = host.lowercase().trim()
        if (
            normalized == "localhost" ||
            normalized == "127.0.0.1" ||
            normalized == "::1" ||
            normalized == "0.0.0.0" ||
            normalized == "169.254.169.254" ||
            normalized == "metadata.google.internal" ||
            normalized.endsWith(".local") ||
            normalized.endsWith(".internal")
        ) {
            return true
        }
        val ipv4Parts = normalized.split('.')
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4Parts[0].toInt()
            val b = ipv4Parts[1].toInt()
            if (a == 10 || a == 127 || a == 0) return true
            if (a == 169 && b == 254) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
            return false
        }
        // Check literal IPv6 loopback/site-local without performing blocking DNS lookup on hostnames
        if (normalized.contains(':')) {
            return runCatching {
                val addr = InetAddress.getByName(normalized)
                addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isAnyLocalAddress
            }.getOrDefault(true)
        }
        return false
    }
}

/**
 * Production structured logger that guarantees all log lines are scrubbed of RTMP stream keys,
 * OAuth Bearer tokens, access/refresh tokens, and secret parameters before emission.
 */
class SecureStructuredLogger(
    private val sink: (level: String, tag: String, safeMessage: String) -> Unit = { _, _, _ -> },
) {
    private val secretPatterns = listOf(
        Regex("""(Bearer\s+)([A-Za-z0-9\-._~+/]+=*)""", RegexOption.IGNORE_CASE) to "$1[REDACTED_TOKEN]",
        Regex("""([?&](?:access_token|refresh_token|id_token|client_secret|stream_key|key)=)([^&\s]+)""", RegexOption.IGNORE_CASE) to "$1[REDACTED]",
        Regex("""("(?:access_token|refresh_token|client_secret|streamKey|purchaseToken)"\s*:\s*")([^"]+)(")""", RegexOption.IGNORE_CASE) to "$1[REDACTED]$3",
    )

    fun sanitize(rawMessage: String): String {
        var result = StreamKeyRedactor.redact(rawMessage)
        for ((pattern, replacement) in secretPatterns) {
            result = pattern.replace(result, replacement)
        }
        return result
    }

    fun info(tag: String, message: String) = sink("INFO", tag, sanitize(message))
    fun warn(tag: String, message: String) = sink("WARN", tag, sanitize(message))
    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val cause = throwable?.message?.let { " | cause=${sanitize(it)}" }.orEmpty()
        sink("ERROR", tag, sanitize(message) + cause)
    }
}

/**
 * Backend-only entitlement verification contract.
 *
 * SECURITY RULE: Never perform client-side payment verification or unlock paid features
 * based solely on local Google Play Billing purchase state or SharedPreferences flags.
 * Every purchase token MUST be submitted over HTTPS with authenticated user credentials
 * to the TGK backend, which verifies the receipt directly with Google Play Developer API.
 */
data class PurchaseVerificationRequest(
    val userId: String,
    val productId: String,
    val purchaseToken: String,
    val packageName: String = "com.tgk.studio",
) {
    override fun toString(): String =
        "PurchaseVerificationRequest(userId=$userId, productId=$productId, purchaseToken=[REDACTED], packageName=$packageName)"
}

data class BackendEntitlementVerdict(
    val entitled: Boolean,
    val planTier: String,
    val verifiedByBackend: Boolean,
    val expiresAtEpochMs: Long,
    val serverSignaturePresent: Boolean,
)

interface BackendEntitlementVerifier {
    suspend fun verifyEntitlement(
        bearerSessionToken: String,
        request: PurchaseVerificationRequest,
    ): TgkResult<BackendEntitlementVerdict>
}

object EntitlementTrustPolicy {
    fun isVerdictTrustworthy(
        verdict: BackendEntitlementVerdict,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Boolean {
        return verdict.entitled &&
            verdict.verifiedByBackend &&
            verdict.serverSignaturePresent &&
            verdict.expiresAtEpochMs > nowEpochMs
    }
}
