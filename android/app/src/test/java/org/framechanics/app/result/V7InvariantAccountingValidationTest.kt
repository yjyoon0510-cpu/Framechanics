package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** AC01-AC08: focused proof that durable invariant accounting follows real callbacks only. */
class V7InvariantAccountingValidationTest {
    @Test fun ac01_each_counted_invocation_is_a_bound_evaluator_callback() {
        val (engine, identity) = ready("ac01")
        val state = engine.evaluateAllInvariants("ac01", identity)
        val records = invariantRecords(state)
        assertEquals(9, engine.auditTrail().count { it.section == "invariants" && it.phase == "CALLBACK_RETURN" })
        assertEquals(9, records.count { it.getString("diagnostic").startsWith("ACTUAL_TYPED_CALLBACK:") })
        assertEquals(9, state.getInt("surrogate_invariant_callback_count"))
    }

    @Test fun ac02_nine_callbacks_have_nine_distinct_durable_execution_records() {
        val (engine, identity) = ready("ac02")
        val records = invariantRecords(engine.evaluateAllInvariants("ac02", identity))
        assertEquals(InvariantExecutionRegistryV7.checked().map { it.id }, records.map { it.getString("id") })
        assertEquals(9, records.map { it.getString("id") to it.getString("evidence") }.toSet().size)
        assertTrue(records.all { it.getString("state") == "COMMITTED_PASS" && it.getString("diagnostic").contains("typed_record=V7InvariantRecord(") })
    }

    @Test fun ac03_count_survives_fresh_context_readback() {
        val root = Files.createTempDirectory("v7-ac03-").toFile(); val (engine, identity) = ready("ac03", root)
        engine.evaluateAllInvariants("ac03", identity)
        assertEquals(9, V7DurableOrchestrator(root).read("ac03").getInt("surrogate_invariant_callback_count"))
    }

    @Test fun ac04_missing_or_skipped_callbacks_cannot_produce_nine() {
        val (engine, identity) = ready("ac04")
        repeat(8) { engine.executeNextInvariant("ac04", identity) }
        val state = engine.read("ac04")
        assertEquals(8, state.getInt("surrogate_invariant_callback_count")); assertEquals(9, state.getInt("next_invariant"))
        assertFalse(invariantRecords(state).last().getString("state") == "COMMITTED_PASS")
    }

    @Test fun ac05_static_synthetic_or_manual_commit_cannot_satisfy_accounting() {
        val (engine, identity) = ready("ac05")
        engine.startNextInvariant("ac05", identity)
        engine.commitInvariant("ac05", identity, outcome("STATIC_DIGEST_AND_MANUAL_RESULT"))
        val state = engine.read("ac05")
        assertEquals(0, state.getInt("surrogate_invariant_callback_count"))
        assertFalse(invariantRecords(state).first().getString("diagnostic").startsWith("ACTUAL_TYPED_CALLBACK:"))
        val noBinding = V7InvariantEvaluatorAdapter(emptyList()).execute(InvariantExecutionRegistryV7.checked().first(), "ac05", 1)
        assertEquals(0, noBinding.callbackCount); assertTrue(noBinding.outcome != V7AdapterOutcome.PASS)
    }

    @Test fun ac06_recovery_and_replay_do_not_double_count_committed_callbacks() {
        val (engine, identity) = ready("ac06")
        engine.executeNextInvariant("ac06", identity); assertEquals(1, engine.read("ac06").getInt("surrogate_invariant_callback_count"))
        engine.recover("ac06", identity); assertEquals(1, engine.read("ac06").getInt("surrogate_invariant_callback_count"))
        engine.executeNextInvariant("ac06", identity); assertEquals(2, engine.read("ac06").getInt("surrogate_invariant_callback_count"))
    }

    @Test fun ac07_corrupt_or_inconsistent_callback_evidence_fails_closed() {
        val root = Files.createTempDirectory("v7-ac07-").toFile(); val (engine, identity) = ready("ac07", root)
        engine.executeNextInvariant("ac07", identity)
        val inconsistent = engine.read("ac07").put("surrogate_invariant_callback_count", 9)
        failure("INVARIANT_CALLBACK_ACCOUNTING_MISMATCH") { engine.persistAdministrativeState("ac07", inconsistent) }
        File(engine.runDirectory("ac07"), "run_state.json").writeText("corrupted")
        failure("RUN_STATE_HASH_MISMATCH") { engine.read("ac07") }
    }

    @Test fun ac08_complete_invariant_path_has_nine_actual_callbacks_and_commits() {
        val (engine, identity) = ready("ac08")
        val state = engine.evaluateAllInvariants("ac08", identity)
        assertEquals(9, state.getInt("surrogate_invariant_callback_count"))
        assertEquals(10, state.getInt("next_invariant")); assertEquals(9, invariantRecords(state).count { it.getString("state") == "COMMITTED_PASS" })
        assertEquals(9, engine.auditTrail().count { it.section == "invariants" && it.phase == "COMMITTED_READBACK" })
    }

    private fun ready(id: String, root: File = Files.createTempDirectory("v7-$id-").toFile()): Pair<V7DurableOrchestrator, V7DurableOrchestrator.Identity> {
        val engine = V7DurableOrchestrator(root); val identity = identity(); engine.create(id, V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity); engine.authorize(id, identity)
        repeat(10) { index -> engine.startNextRv(id, identity); engine.completeRv(id, identity, outcome("$id-rv$index")); engine.commitRv(id, identity); engine.advanceCommittedRv(id, identity) }
        return engine to identity
    }

    private fun invariantRecords(state: org.json.JSONObject) = (0 until state.getJSONArray("invariants").length()).map { state.getJSONArray("invariants").getJSONObject(it) }
    private fun identity(): V7DurableOrchestrator.Identity { val d = "A".repeat(64); return V7DurableOrchestrator.Identity(d, V7RvRegistryCatalog.adminPass10Binding().contentSha256, d, d, d, d, d) }
    private fun outcome(label: String) = V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, label.padEnd(64, '0').take(64), label)
    private fun failure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7DurableOrchestrator.Failure) { assertEquals(code, error.code) } }
}
