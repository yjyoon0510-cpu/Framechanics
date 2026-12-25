package org.framechanics.app.result

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** IAD01-IAD06: framework-visible controls for the closed invariant callback boundary. */
class V7InvariantEvaluatorAdapterValidationTest {
    @Test fun iad01AllNineInvariantCallbackBindingsResolveExactlyOnce() {
        val registry = InvariantExecutionRegistryV7.checked()
        val bindings = V7InvariantCallbackBindings.checked()
        registry.forEach { entry -> assertEquals(1, bindings.count { binding -> binding.invariantId == entry.id }); assertTrue(V7InvariantCallbackBindings.resolve(entry) != null) }
        println("IAD01 registry=${registry.size};bindings=${bindings.size};missing=0;duplicate=0")
    }

    @Test fun iad02AllNineInvariantsExecuteThroughConcreteAdapter() {
        val engine = V7DurableOrchestrator(Files.createTempDirectory("v7-iad02-").toFile())
        val identity = identity(); engine.create("iad02", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity); engine.authorize("iad02", identity)
        repeat(10) { index -> engine.startNextRv("iad02", identity); engine.completeRv("iad02", identity, outcome("iad02-rv$index")); engine.commitRv("iad02", identity); engine.advanceCommittedRv("iad02", identity) }
        val state = engine.evaluateAllInvariants("iad02", identity)
        val callbacks = engine.auditTrail().count { it.section == "invariants" && it.phase == "CALLBACK_RETURN" }
        val records = (0 until state.getJSONArray("invariants").length()).map { state.getJSONArray("invariants").getJSONObject(it) }
        assertEquals(9, callbacks); assertEquals(9, records.count { it.getString("diagnostic").contains("typed_record=V7InvariantRecord") })
        assertTrue(records.all { it.getString("state") == "COMMITTED_PASS" }); assertTrue(records.none { it.getString("diagnostic").contains("STATIC") })
        println(records.joinToString("|") { "${it.getString("id")}:${it.getString("diagnostic")}" })
    }

    @Test fun iad03PassEvaluatorMapsPass() {
        val entry = InvariantExecutionRegistryV7.entries.first()
        val result = testAdapter(entry) { valid(entry, V7InvariantStatus.PASS) }.execute(entry, "iad03", 1)
        assertEquals(V7AdapterOutcome.PASS, result.outcome); assertEquals(1, result.callbackCount)
    }

    @Test fun iad04FailEvaluatorMapsContractFail() {
        val entry = InvariantExecutionRegistryV7.entries.first()
        val result = testAdapter(entry) { valid(entry, V7InvariantStatus.FAIL) }.execute(entry, "iad04", 1)
        assertEquals(V7AdapterOutcome.CONTRACT_FAIL, result.outcome); assertEquals(1, result.callbackCount)
    }

    @Test fun iad05ThrowingEvaluatorMapsInfrastructureError() {
        val entry = InvariantExecutionRegistryV7.entries.first()
        val result = testAdapter(entry) { throw IllegalStateException("TEST_ONLY_THROW") }.execute(entry, "iad05", 1)
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome); assertEquals(1, result.callbackCount)
    }

    @Test fun iad06StaticDigestCannotSatisfyInvariantExecution() {
        val entry = InvariantExecutionRegistryV7.entries.first()
        val apparentDigest = "A".repeat(64)
        val result = V7InvariantEvaluatorAdapter(emptyList()).execute(entry, "iad06-$apparentDigest", 1)
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertEquals(0, result.callbackCount)
        assertTrue(result.outcome != V7AdapterOutcome.PASS)
    }

    private fun testAdapter(entry: InvariantExecutionRegistryV7.Entry, callback: () -> V7InvariantRecord): V7InvariantEvaluatorAdapter {
        val binding = V7InvariantCallbackBindings.bindings.single { it.invariantId == entry.id }.copy(callback = { callback() })
        return V7InvariantEvaluatorAdapter(listOf(binding))
    }

    private fun valid(entry: InvariantExecutionRegistryV7.Entry, status: V7InvariantStatus) = V7InvariantRecord(
        entry.id, "org.framechanics.v7.invariant.${entry.id}", "test", entry.contract, "test-evidence", status,
        listOf("test-lineage"), "TEST_ONLY_$status", "test-only callback binding",
    )
    private fun identity(): V7DurableOrchestrator.Identity { val d = "A".repeat(64); return V7DurableOrchestrator.Identity(d, d, d, d, d, d, d) }
    private fun outcome(label: String) = V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, label.padEnd(64, '0').take(64), "ADMIN_SETUP_ONLY")
}
