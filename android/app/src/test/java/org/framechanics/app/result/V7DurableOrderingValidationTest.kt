package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** O01-O04 executable ordering checks over the real V7 orchestrator paths. */
class V7DurableOrderingValidationTest {
    @Test fun o01RvStartedBeforeActualJvmCallback() {
        val receipt = receipt()
        assertOrdered(receipt.getValue("events"), "STARTED_PERSISTED", "STARTED_READBACK", "CALLBACK_BEGIN")
        assertEquals("0", receipt["real_rv_callback_count"])
        println("O01=$receipt")
    }

    @Test fun o02RvCommittedBeforeAdvanceAndDoesNotRerun() {
        val receipt = receipt()
        assertOrdered(receipt.getValue("events"), "CALLBACK_RETURN", "COMMITTED_PERSISTED", "COMMITTED_READBACK", "ORDINAL_ADVANCED")
        assertEquals("COMMITTED_PASS", receipt["state"]); assertEquals("2", receipt["state_next_admin_rv"])
        assertEquals("NO_REMAINING_ADMIN_RV", receipt["rerun"])
        println("O02=$receipt")
    }

    @Test fun o03InvariantStartedBeforeCallback() {
        val engine = engine(); engine.create("o03", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity()); engine.authorize("o03", identity())
        engine.executeAdminInvariantOrdering("o03", identity())
        assertOrdered(engine.auditTrail().joinToString(",") { it.phase }, "STARTED_PERSISTED", "STARTED_READBACK", "CALLBACK_BEGIN")
        println("O03_EVENTS=${engine.auditTrail()}")
    }

    @Test fun o04InvariantCommittedBeforeAdvance() {
        val engine = engine(); engine.create("o04", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity()); engine.authorize("o04", identity())
        val state = engine.executeAdminInvariantOrdering("o04", identity())
        assertOrdered(engine.auditTrail().joinToString(",") { it.phase }, "CALLBACK_RETURN", "COMMITTED_PERSISTED", "COMMITTED_READBACK", "ORDINAL_ADVANCED")
        assertEquals("COMMITTED_PASS", state.getJSONArray("admin_invariants").getJSONObject(0).getString("state")); assertEquals(2, state.getInt("next_admin_invariant"))
        println("O04_EVENTS=${engine.auditTrail()}")
    }

    private fun receipt(): Map<String, String> = File(requireNotNull(System.getenv("V7_ORDERING_RECEIPT"))).readLines().associate { line ->
        val index = line.indexOf('='); line.substring(0, index) to line.substring(index + 1)
    }
    private fun assertOrdered(events: String, vararg required: String) { var index = -1; required.forEach { phase -> val next = events.indexOf(phase); assertTrue("missing/out-of-order $phase in $events", next > index); index = next } }
    private fun engine() = V7DurableOrchestrator(Files.createTempDirectory("v7-order-").toFile())
    private fun identity(): V7DurableOrchestrator.Identity { val digest = "A".repeat(64); return V7DurableOrchestrator.Identity(digest, digest, digest, digest, digest, digest, digest) }
}
