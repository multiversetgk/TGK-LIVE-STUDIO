package com.tgk.studio.core.result

/**
 * Structured error & result envelope shared across all layers.
 * Prohibits silent exception swallowing or leaking raw secrets into error messages.
 */
sealed interface TgkResult<out T> {
    data class Success<T>(val data: T) : TgkResult<T>
    data class Failure(val error: TgkError) : TgkResult<Nothing>
}

sealed interface TgkError {
    val code: String
    val userMessage: String

    data class Network(
        override val code: String = "NET_UNAVAILABLE",
        override val userMessage: String,
        val httpStatus: Int? = null,
    ) : TgkError

    data class Authentication(
        override val code: String = "AUTH_REQUIRED",
        override val userMessage: String,
        val requiresReauth: Boolean = false,
    ) : TgkError

    data class Security(
        override val code: String = "KEYSTORE_FAILURE",
        override val userMessage: String,
    ) : TgkError

    data class Validation(
        override val code: String = "VALIDATION_ERROR",
        override val userMessage: String,
        val field: String,
    ) : TgkError

    data class Hardware(
        override val code: String = "HARDWARE_UNAVAILABLE",
        override val userMessage: String,
    ) : TgkError

    data class Unexpected(
        override val code: String = "UNEXPECTED_ERROR",
        override val userMessage: String,
        val redactedCause: String? = null,
    ) : TgkError
}

inline fun <T, R> TgkResult<T>.map(transform: (T) -> R): TgkResult<R> = when (this) {
    is TgkResult.Success -> TgkResult.Success(transform(data))
    is TgkResult.Failure -> this
}
