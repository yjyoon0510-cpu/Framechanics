package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R1-R7 final prefreeze recovery contracts, ratified before this source was
 * materialized.  Each test creates a new ADMIN-only durable root; it neither
 * creates a REAL run nor invokes a scientific RV target.
 */
class V7FinalRecoveryRegressionTest {
    @Test fun r1_READY_PRE_EXPOSURE_SAME_RUN_RECOVERY() {
        val root = Files.createTempDirectory("v7-r1-").toFile(); val identity = adminIdentity()
        run { V7DurableOrchestrator(root).create("r1", admin, identity) }
        val reopened = V7DurableOrchestrator(root).read("r1")
        assertEquals("r1", reopened.getString("run_id")); assertEquals("READY", reopened.getString("lifecycle"))
        assertEquals(0, reopened.getInt("administrative_exposure")); assertEquals(0, reopened.getInt("scientific_exposure"))
        assertEquals(identity.rvRegistry, reopened.getJSONObject("identity").getString("rv_registry")); assertEquals(1, reopened.getInt("next_rv"))
    }

    @Test fun r2_EXPOSURE_COMMIT_RECOVERS_EXACTLY_ONCE() {
        val root = Files.createTempDirectory("v7-r2-").toFile(); val identity = adminIdentity()
        V7DurableOrchestrator(root).create("r2", admin, identity); V7DurableOrchestrator(root).authorize("r2", identity)
        val recovered = V7DurableOrchestrator(root).recover("r2", identity)
        assertEquals("EXPOSED", recovered.getString("lifecycle")); assertEquals(1, recovered.getInt("administrative_exposure")); assertEquals(0, recovered.getInt("scientific_exposure")); assertEquals(1, recovered.getInt("recovery_count"))
        failure("EXPOSURE_REQUIRES_READY") { V7DurableOrchestrator(root).authorize("r2", identity) }
        assertEquals(1, V7DurableOrchestrator(root).read("r2").getInt("administrative_exposure"))
    }

    @Test fun r3_RV_STARTED_UNCOMMITTED_SAME_RUN_REPLAY() {
        val root = Files.createTempDirectory("v7-r3-").toFile(); val identity = adminIdentity(); val writer = exposed(root, "r3", identity)
        writer.startNextRv("r3", identity); val recovered = V7DurableOrchestrator(root).recover("r3", identity)
        val item = recovered.getJSONArray("rv").getJSONObject(0)
        assertEquals("NOT_STARTED", item.getString("state")); assertEquals("UNCOMMITTED_ITEM_REPLAY", item.getString("diagnostic")); assertEquals(1, recovered.getInt("replay_count")); assertEquals(1, recovered.getInt("next_rv"))
        assertEquals(identity.rvRegistry, recovered.getJSONObject("identity").getString("rv_registry")); assertEquals("ARV01", item.getString("id"))
    }

    @Test fun r4_RV_COMMITTED_RECOVERY_NEVER_RERUNS() {
        val root = Files.createTempDirectory("v7-r4-").toFile(); val identity = adminIdentity(); val writer = exposed(root, "r4", identity)
        val entry = writer.resolvedRvRegistry("r4", identity).entries.first(); var executorCalls = 0
        writer.executeNextRv("r4", identity, V7RvAdapter { expected, id, attempt ->
            executorCalls++; val actual = V7JvmExactTargetExecutor(File(".").canonicalFile).execute(expected, id, attempt)
            assertEquals("actual executor ${actual.diagnostic}", V7AdapterOutcome.PASS, actual.outcome)
            actual
        })
        val recovered = V7DurableOrchestrator(root).recover("r4", identity); val committed = recovered.getJSONArray("rv").getJSONObject(0)
        assertEquals(1, executorCalls); assertEquals(entry.id, committed.getString("id")); assertEquals("COMMITTED_PASS", committed.getString("state")); assertEquals(2, recovered.getInt("next_rv")); assertEquals(0, recovered.getInt("committed_rerun_count"))
    }

    @Test fun r5_INVARIANT_STARTED_UNCOMMITTED_RECOVERY_AND_ACCOUNTING() {
        val root = Files.createTempDirectory("v7-r5-").toFile(); val identity = adminIdentity(); val writer = ready(root, "r5", identity)
        writer.startNextInvariant("r5", identity)
        val recovery = V7DurableOrchestrator(root).recover("r5", identity)
        assertEquals("NOT_STARTED", recovery.getJSONArray("invariants").getJSONObject(0).getString("state")); assertEquals("UNCOMMITTED_ITEM_REPLAY", recovery.getJSONArray("invariants").getJSONObject(0).getString("diagnostic"))
        val resumed = V7DurableOrchestrator(root); val committed = resumed.executeNextInvariant("r5", identity)
        val record = committed.getJSONArray("invariants").getJSONObject(0)
        assertEquals("COMMITTED_PASS", record.getString("state")); assertTrue(record.getString("diagnostic").startsWith("ACTUAL_TYPED_CALLBACK:")); assertEquals(1, committed.getInt("surrogate_invariant_callback_count")); assertEquals(1, resumed.auditTrail().count { it.section == "invariants" && it.phase == "CALLBACK_RETURN" })
    }

    @Test fun r6_REPORT_BEFORE_TERMINAL_DETERMINISTIC_RECOVERY() {
        val root = Files.createTempDirectory("v7-r6-").toFile(); val identity = adminIdentity(); val writer = ready(root, "r6", identity)
        writer.evaluateAllInvariants("r6", identity); val capabilities = V7AdministrativeCapabilities(writer)
        val stagedSha = capabilities.stageTerminalReport("r6", identity); val report = File(writer.runDirectory("r6"), "terminal_reverification_report.json"); val bytes = report.readBytes()
        val recoveredEngine = V7DurableOrchestrator(root); val terminal = V7AdministrativeCapabilities(recoveredEngine).terminalize("r6", identity)
        assertTrue(bytes.contentEquals(report.readBytes())); assertEquals(stagedSha, terminal.getString("terminal_report_sha256")); assertEquals(stagedSha, V7AdministrativeCapabilities(recoveredEngine).verifyTerminalReport("r6", identity)); assertEquals("TERMINAL", terminal.getString("lifecycle"))
    }

    @Test fun r7_TERMINAL_ARCHIVE_SURVIVES_LIVE_EXECUTION_STATE_LOSS() {
        val root = Files.createTempDirectory("v7-r7-").toFile(); val identity = adminIdentity(); val writer = ready(root, "r7", identity)
        writer.evaluateAllInvariants("r7", identity); V7AdministrativeCapabilities(writer).terminalize("r7", identity)
        val recoveredEngine = V7DurableOrchestrator(root); val capabilities = V7AdministrativeCapabilities(recoveredEngine)
        val export = capabilities.exportEvidence("r7", identity); val archive = capabilities.createHostArchive("r7", identity); val host = V7AdministrativeCapabilities.verifyHostArchive(archive)
        assertTrue(export.isDirectory); assertTrue(host.verified); assertEquals(V7AdministrativeCapabilities.CleanupStatus.ELIGIBLE_NOT_AUTOMATIC, capabilities.cleanupEligibility("r7", identity).status); assertTrue(recoveredEngine.auditTrail().isEmpty())
        val state = recoveredEngine.read("r7"); assertEquals("TERMINAL", state.getString("lifecycle")); assertEquals(0, state.getInt("scientific_exposure")); assertEquals(0, state.getInt("real_rv_callback_count")); assertFalse(state.getBoolean("exported"))
    }

    private fun ready(root: File, id: String, identity: V7DurableOrchestrator.Identity): V7DurableOrchestrator {
        val engine = exposed(root, id, identity)
        repeat(10) { ordinal -> engine.startNextRv(id, identity); engine.completeRv(id, identity, outcome("$id-rv-${ordinal + 1}")); engine.commitRv(id, identity); engine.advanceCommittedRv(id, identity) }
        return engine
    }
    private fun exposed(root: File, id: String, identity: V7DurableOrchestrator.Identity): V7DurableOrchestrator { val engine = V7DurableOrchestrator(root); engine.create(id, admin, identity); engine.authorize(id, identity); return engine }
    private fun outcome(label: String) = V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, label.padEnd(64, '0').take(64), label)
    private fun adminIdentity() = V7DurableOrchestrator.Identity(digest, V7RvRegistryCatalog.adminPass10Binding().contentSha256, digest, digest, digest, digest, digest)
    private fun failure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7DurableOrchestrator.Failure) { assertEquals(code, error.code) } }
    private val admin = V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN
    private val digest = "A".repeat(64)
}
