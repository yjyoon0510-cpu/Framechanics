package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** D01-D20: independent canonical durability cases against final V7 state and capability paths. */
class V7CanonicalDRegressionTest {
    @Test fun d01_MISSING_RUN_STATE_FAILS_CLOSED() {
        val e = engine(); assertFailure("MISSING_RUN_STATE") { e.read("absent") }
    }

    @Test fun d02_TRUNCATED_OR_MALFORMED_RUN_STATE_FAILS_CLOSED() {
        val e = engine(); e.create("d02", admin, ids()); val state = File(e.runDirectory("d02"), "run_state.json"); val bytes = "{".toByteArray()
        state.writeBytes(bytes); File(e.runDirectory("d02"), "run_state.sha256").writeText(e.sha256(bytes))
        assertFailure("MALFORMED_RUN_STATE") { e.read("d02") }
    }

    @Test fun d03_RUN_IDENTITY_MISMATCH_REJECTED() {
        val e = engine(); e.create("d03", admin, ids())
        assertFailure("RECOVERY_BINDING_MISMATCH") { e.readBoundState("d03", ids(binding = "B".repeat(64))) }
    }

    @Test fun d04_STARTED_UNCOMMITTED_ITEM_RECOVERS_AS_UNCOMMITTED_ITEM_REPLAY() {
        val e = exposed("d04"); e.startNextRv("d04", ids()); val q = e.recover("d04", ids()); val item = q.getJSONArray("rv").getJSONObject(0)
        assertEquals("NOT_STARTED", item.getString("state")); assertEquals("UNCOMMITTED_ITEM_REPLAY", item.getString("diagnostic")); assertEquals(1, q.getInt("replay_count"))
    }

    @Test fun d05_COMMITTED_ITEM_IS_SKIPPED_ON_RECOVERY() {
        val e = exposed("d05"); commitFirstRv(e, "d05"); val q = e.recover("d05", ids())
        assertEquals("COMMITTED_PASS", q.getJSONArray("rv").getJSONObject(0).getString("state")); assertEquals(0, q.getInt("replay_count"))
    }

    @Test fun d06_PROCESS_DEATH_BEFORE_CASE_COMMIT_RECOVERS_AS_UNCOMMITTED() {
        val e = exposed("d06"); e.startNextRv("d06", ids()); val q = e.recover("d06", ids())
        assertEquals("UNCOMMITTED_ITEM_REPLAY", q.getJSONArray("rv").getJSONObject(0).getString("diagnostic"))
    }

    @Test fun d07_PROCESS_DEATH_AFTER_CASE_COMMIT_PRESERVES_COMMIT() {
        val e = exposed("d07"); commitFirstRv(e, "d07"); val q = e.recover("d07", ids())
        assertEquals("COMMITTED_PASS", q.getJSONArray("rv").getJSONObject(0).getString("state")); assertEquals(1, q.getInt("next_rv"))
    }

    @Test fun d08_MISSING_REQUIRED_TERMINAL_REPORT_FAILS_CLOSED() {
        val (e, c) = terminalFixture("d08"); c.terminalize("d08", ids()); File(e.runDirectory("d08"), "terminal_reverification_report.json").delete()
        assertCapabilityFailure("MISSING_REQUIRED_TERMINAL_REPORT") { c.verifyTerminalReport("d08", ids()) }
    }

    @Test fun d09_TERMINAL_REPORT_DIGEST_MISMATCH_FAILS_CLOSED() {
        val (e, c) = terminalFixture("d09"); c.terminalize("d09", ids()); File(e.runDirectory("d09"), "terminal_reverification_report.json").appendText("tamper")
        assertCapabilityFailure("TERMINAL_REPORT_DIGEST_MISMATCH") { c.verifyTerminalReport("d09", ids()) }
    }

    @Test fun d10_CONFLICTING_TERMINAL_REPORT_REJECTED() {
        val (e, c) = terminalFixture("d10"); c.stageTerminalReport("d10", ids()); File(e.runDirectory("d10"), "terminal_reverification_report.json").writeText("{\"conflict\":true}")
        assertCapabilityFailure("CONFLICTING_TERMINAL_REPORT") { c.terminalize("d10", ids()) }
    }

    @Test fun d11_REPORT_WRITTEN_BEFORE_TERMINAL_RECOVERS_DETERMINISTICALLY() {
        val (e, c) = terminalFixture("d11"); val report = File(e.runDirectory("d11"), "terminal_reverification_report.json"); c.stageTerminalReport("d11", ids()); val before = report.readBytes()
        c.terminalize("d11", ids()); assertTrue(before.contentEquals(report.readBytes())); assertEquals("TERMINAL", e.read("d11").getString("lifecycle"))
    }

    @Test fun d12_TERMINAL_STATE_WITHOUT_REPORT_HASH_REJECTED() {
        val e = exposed("d12"); val q = e.read("d12"); q.put("lifecycle", "TERMINAL").put("terminal_report_sha256", JSONObject.NULL)
        assertFailure("TERMINAL_REPORT_HASH_REQUIRED") { e.persistAdministrativeState("d12", q) }
    }

    @Test fun d13_PATH_TRAVERSAL_OUTSIDE_AUTHORITATIVE_ROOT_REJECTED() {
        val c = V7AdministrativeCapabilities(engine()); assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_ROOT_MISMATCH, c.probeCreate("../d13", admin).status)
    }

    @Test fun d14_WRONG_AUTHORITATIVE_ROOT_REJECTED() {
        val c = V7AdministrativeCapabilities(engine()); assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_ROOT_MISMATCH, c.validateAuthoritativeRoot(Files.createTempDirectory("wrong-v7-d14-").toFile()))
    }

    @Test fun d15_CONFLICTING_HOST_ARCHIVE_REJECTED() {
        val (_, c) = terminalFixture("d15"); c.terminalize("d15", ids()); c.exportEvidence("d15", ids()); c.createHostArchive("d15", ids())
        assertCapabilityFailure("CONFLICTING_HOST_ARCHIVE") { c.createHostArchive("d15", ids()) }
    }

    @Test fun d16_HOST_ARCHIVE_TAMPER_DETECTED() {
        val (_, c) = terminalFixture("d16"); c.terminalize("d16", ids()); c.exportEvidence("d16", ids()); val archive = c.createHostArchive("d16", ids())
        File(archive, "terminal_reverification_report.json").appendText("tamper"); assertFalse(V7AdministrativeCapabilities.verifyHostArchive(archive).verified)
    }

    @Test fun d17_HOST_ONLY_VERIFICATION_SURVIVES_DEVICE_EXECUTION_STATE_LOSS() {
        val (_, c) = terminalFixture("d17"); c.terminalize("d17", ids()); c.exportEvidence("d17", ids()); val archive = c.createHostArchive("d17", ids())
        val hostOnly = V7AdministrativeCapabilities.verifyHostArchive(archive); assertTrue(hostOnly.verified); assertEquals("HOST_ARCHIVE_VERIFIED", hostOnly.code)
    }

    @Test fun d18_EXPOSURE_READBACK_FAILURE_PREVENTS_SCIENTIFIC_CALLBACK() {
        val e = exposed("d18"); File(e.runDirectory("d18"), "run_state.sha256").writeText("0".repeat(64)); var calls = 0
        val adapter = V7RvAdapter { entry, run, attempt -> calls++; V7AdapterResult(entry.id, entry.entrypoint, entry.surface, run, attempt, V7AdapterOutcome.PASS, "must not run", "A".repeat(64)) }
        assertFailure("RUN_STATE_HASH_MISMATCH") { e.executeNextRv("d18", ids(), adapter) }; assertEquals(0, calls)
    }

    @Test fun d19_DUPLICATE_EXPOSURE_CANNOT_INCREMENT_COUNT() {
        val e = engine(); e.create("d19", admin, ids()); e.authorize("d19", ids()); assertFailure("EXPOSURE_REQUIRES_READY") { e.authorize("d19", ids()) }
        assertEquals(1, e.read("d19").getInt("administrative_exposure")); assertEquals(0, e.read("d19").getInt("scientific_exposure"))
    }

    @Test fun d20_SOURCE_BINDING_MISMATCH_BLOCKS_RECOVERY() {
        val e = exposed("d20"); assertFailure("RECOVERY_BINDING_MISMATCH") { e.recover("d20", ids(binding = "C".repeat(64))) }
    }

    private val admin = V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN
    private fun engine() = V7DurableOrchestrator(Files.createTempDirectory("v7-d-").toFile())
    private fun ids(binding: String = "A".repeat(64)): V7DurableOrchestrator.Identity = V7CanonicalDTestFixture.identity(binding)
    private fun exposed(id: String): V7DurableOrchestrator { val e = engine(); e.create(id, admin, ids()); e.authorize(id, ids()); return e }
    private fun outcome(label: String) = V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, label.padEnd(64, '0').take(64), "ADMIN_DURABILITY_RECORD")
    private fun commitFirstRv(e: V7DurableOrchestrator, id: String) { e.startNextRv(id, ids()); e.completeRv(id, ids(), outcome("rv")); e.commitRv(id, ids()) }
    private fun terminalFixture(id: String): Pair<V7DurableOrchestrator, V7AdministrativeCapabilities> { val e = exposed(id); repeat(10) { i -> e.startNextRv(id, ids()); e.completeRv(id, ids(), outcome("rv$i")); e.commitRv(id, ids()); e.advanceCommittedRv(id, ids()) }; repeat(9) { i -> e.startNextInvariant(id, ids()); e.commitInvariant(id, ids(), outcome("i$i")); e.advanceCommittedInvariant(id, ids()) }; return e to V7AdministrativeCapabilities(e) }
    private fun assertFailure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7DurableOrchestrator.Failure) { assertEquals(code, error.code) } }
    private fun assertCapabilityFailure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7AdministrativeCapabilities.CapabilityFailure) { assertEquals(code, error.code) } }
}
