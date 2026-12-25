package org.framechanics.app.storage

import org.framechanics.app.contract.SessionLifecycleState

class InvalidSessionTransitionException(
    from: SessionLifecycleState,
    to: SessionLifecycleState,
) : IllegalStateException("Invalid session transition: $from -> $to")

object SessionLifecycle {
    private val allowed = mapOf(
        SessionLifecycleState.CREATING to setOf(
            SessionLifecycleState.RECORDING,
            SessionLifecycleState.FAILED,
            SessionLifecycleState.INTERRUPTED,
        ),
        SessionLifecycleState.RECORDING to setOf(
            SessionLifecycleState.FINALIZING,
            SessionLifecycleState.FAILED,
            SessionLifecycleState.INTERRUPTED,
        ),
        SessionLifecycleState.FINALIZING to setOf(
            SessionLifecycleState.FINALIZED,
            SessionLifecycleState.FINALIZATION_FAILED,
            SessionLifecycleState.INTERRUPTED,
        ),
        SessionLifecycleState.FINALIZED to emptySet(),
        SessionLifecycleState.INTERRUPTED to emptySet(),
        SessionLifecycleState.FAILED to emptySet(),
        SessionLifecycleState.FINALIZATION_FAILED to emptySet(),
    )

    fun requireTransition(from: SessionLifecycleState, to: SessionLifecycleState) {
        if (to !in allowed.getValue(from)) {
            throw InvalidSessionTransitionException(from, to)
        }
    }

    fun isTerminal(state: SessionLifecycleState): Boolean = allowed.getValue(state).isEmpty()

    fun isFinalized(state: SessionLifecycleState): Boolean = state == SessionLifecycleState.FINALIZED
}
