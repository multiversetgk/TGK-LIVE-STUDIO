package com.tgk.studio.integrations.rtmp

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.streaming.ReconnectPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

interface NetworkAvailabilityObserver {
    val isNetworkValidated: StateFlow<Boolean>
    fun startObserving()
    fun stopObserving()
}

class AndroidNetworkAvailabilityObserver(
    context: Context,
) : NetworkAvailabilityObserver {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val _isNetworkValidated = MutableStateFlow(true)
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _isNetworkValidated.value = true
        }

        override fun onLost(network: Network) {
            _isNetworkValidated.value = checkCurrentNetwork()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            _isNetworkValidated.value =
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
    }

    override val isNetworkValidated: StateFlow<Boolean> = _isNetworkValidated.asStateFlow()

    override fun startObserving() {
        if (registered) return
        _isNetworkValidated.value = checkCurrentNetwork()
        runCatching {
            connectivityManager?.registerDefaultNetworkCallback(callback)
            registered = true
        }
    }

    override fun stopObserving() {
        if (!registered) return
        registered = false
        runCatching { connectivityManager?.unregisterNetworkCallback(callback) }
    }

    private fun checkCurrentNetwork(): Boolean {
        val cm = connectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

/**
 * Coordinates bounded exponential-backoff reconnects while honoring live Android network state.
 * Waits for validated connectivity when offline instead of burning retry attempts blindly.
 */
class ReconnectCoordinator(
    private val networkObserver: NetworkAvailabilityObserver,
) {
    suspend fun executeWithReconnect(
        policy: ReconnectPolicy,
        onSchedulingAttempt: (attempt: Int, delayMs: Long) -> Unit,
        attemptConnect: suspend (attempt: Int) -> TgkResult<Unit>,
    ): TgkResult<Unit> {
        var lastError: TgkError = TgkError.Network(
            code = "RECONNECT_EXHAUSTED",
            userMessage = "Unable to re-establish RTMP connection.",
        )

        for (attempt in 1..policy.maxAttempts) {
            val delayMs = policy.delayForAttempt(attempt)
            onSchedulingAttempt(attempt, delayMs)

            if (!networkObserver.isNetworkValidated.value) {
                withTimeoutOrNull(policy.maxDelayMs) {
                    networkObserver.isNetworkValidated.first { it }
                }
            }

            delay(delayMs)

            when (val result = attemptConnect(attempt)) {
                is TgkResult.Success -> return result
                is TgkResult.Failure -> {
                    lastError = result.error
                }
            }
        }

        return TgkResult.Failure(
            TgkError.Network(
                code = "RECONNECT_EXHAUSTED",
                userMessage = "Reconnect failed after ${policy.maxAttempts} attempts: ${lastError.userMessage}",
            ),
        )
    }
}
