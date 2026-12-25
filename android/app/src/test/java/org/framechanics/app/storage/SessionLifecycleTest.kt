package org.framechanics.app.storage

import org.framechanics.app.contract.SessionLifecycleState
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLifecycleTest {
    @Test
    fun `legal capture path reaches terminal finalization`() {
        SessionLifecycle.requireTransition(
            SessionLifecycleState.CREATING,
            SessionLifecycleState.RECORDING,
        )
        SessionLifecycle.requireTransition(
            SessionLifecycleState.RECORDING,
            SessionLifecycleState.FINALIZING,
        )
        SessionLifecycle.requireTransition(
            SessionLifecycleState.FINALIZING,
            SessionLifecycleState.FINALIZED,
        )
        assertTrue(SessionLifecycle.isTerminal(SessionLifecycleState.FINALIZED))
    }

    @Test
    fun `finalized evidence cannot transition or be reopened`() {
        assertThrows(InvalidSessionTransitionException::class.java) {
            SessionLifecycle.requireTransition(
                SessionLifecycleState.FINALIZED,
                SessionLifecycleState.RECORDING,
            )
        }
        assertThrows(InvalidSessionTransitionException::class.java) {
            SessionLifecycle.requireTransition(
                SessionLifecycleState.INTERRUPTED,
                SessionLifecycleState.FINALIZED,
            )
        }
        assertThrows(InvalidSessionTransitionException::class.java) {
            SessionLifecycle.requireTransition(
                SessionLifecycleState.FINALIZATION_FAILED,
                SessionLifecycleState.FINALIZED,
            )
        }
    }
}
