package com.tgk.studio.domain.streaming

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult

/**
 * Enforces deterministic stream lifecycle transitions and guarantees safe transitions to Stopping/Idle
 * from any active or failed state.
 */
class StreamStateMachine(
    initialState: StreamLifecycleState = StreamLifecycleState.Idle,
) {
    var current: StreamLifecycleState = initialState
        private set

    fun transitionTo(next: StreamLifecycleState): TgkResult<StreamLifecycleState> {
        if (!isTransitionAllowed(current, next)) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "ILLEGAL_STATE_TRANSITION",
                    userMessage = "Cannot transition stream state from ${current::class.simpleName} to ${next::class.simpleName}.",
                    field = "lifecycleState",
                ),
            )
        }
        current = next
        return TgkResult.Success(current)
    }

    fun forceResetToIdle() {
        current = StreamLifecycleState.Idle
    }

    companion object {
        fun isTransitionAllowed(
            from: StreamLifecycleState,
            to: StreamLifecycleState,
        ): Boolean = when (from) {
            is StreamLifecycleState.Idle -> to is StreamLifecycleState.AwaitingPermissions ||
                to is StreamLifecycleState.Preparing ||
                to is StreamLifecycleState.Error ||
                to is StreamLifecycleState.Idle

            is StreamLifecycleState.AwaitingPermissions -> to is StreamLifecycleState.Preparing ||
                to is StreamLifecycleState.Idle ||
                to is StreamLifecycleState.Error ||
                to is StreamLifecycleState.AwaitingPermissions

            is StreamLifecycleState.Preparing -> to is StreamLifecycleState.Preparing ||
                to is StreamLifecycleState.Connecting ||
                to is StreamLifecycleState.Stopping ||
                to is StreamLifecycleState.Error

            is StreamLifecycleState.Connecting -> to is StreamLifecycleState.Live ||
                to is StreamLifecycleState.Reconnecting ||
                to is StreamLifecycleState.Stopping ||
                to is StreamLifecycleState.Error

            is StreamLifecycleState.Live -> to is StreamLifecycleState.Reconnecting ||
                to is StreamLifecycleState.Stopping ||
                to is StreamLifecycleState.Error

            is StreamLifecycleState.Reconnecting -> to is StreamLifecycleState.Connecting ||
                to is StreamLifecycleState.Live ||
                to is StreamLifecycleState.Stopping ||
                to is StreamLifecycleState.Error

            is StreamLifecycleState.Stopping -> to is StreamLifecycleState.Idle ||
                to is StreamLifecycleState.Error

            is StreamLifecycleState.Error -> to is StreamLifecycleState.Idle ||
                to is StreamLifecycleState.Preparing ||
                to is StreamLifecycleState.Stopping ||
                to is StreamLifecycleState.AwaitingPermissions
        }
    }
}
