package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** C01-C17 focused validation over final V7 administrative capability paths. */
class V7AdministrativeCapabilitiesValidationTest {
    @Test fun c01ProbeCreateWriteReadDeleteRoundtrip() {
        val c = capability()
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_OK, c.probeCreate("c01", admin).status)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_OK, c.probeWrite("c01", admin, bytes("payload")).status)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_OK, c.probeRead("c01", admin).status)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_OK, c.probeDelete("c01", admin).status)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_OK, c.probeVerifyDeleted("c01", admin).status)
    }

    @Test fun c02ProbeExactContentMismatchDetected() {
        val c = capability(); c.probeCreate("c02", admin); c.probeWrite("c02", admin, bytes("actual"))
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_CONTENT_MISMATCH, c.probeCompare("c02", admin, bytes("expected")).status)
    }

    @Test fun c03MissingProbeTypedFailure() = assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_MISSING, capability().probeRead("missing", admin).status)

    @Test fun c04TransportFailureDistinctFromFilesystemFailure() {
        val root = Files.createTempDirectory("v7-c04-").toFile(); val engine = V7DurableOrchestrator(root)
        val c = V7AdministrativeCapabilities(engine, V7AdministrativeCapabilities.ProbeTransport { _, _ -> throw V7AdministrativeCapabilities.ProbeTransportFailure("offline") })
        c.probeCreate("c04", admin)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_TRANSPORT_ERROR, c.probeWrite("c04", admin, bytes("x")).status)
    }

    @Test fun c05ProbePathAndRootEscapeRejected() {
        val c = capability(); val result = c.probeCreate("../escape", admin)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_ROOT_MISMATCH, result.status)
        assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_ROOT_MISMATCH, c.validateAuthoritativeRoot(Files.createTempDirectory("wrong-v7-root-").toFile()))
    }

    @Test fun c06RepeatedProbeCycleHasNoStaleCollision() {
        val c = capability()
        repeat(2) { c.probeCreate("repeat", admin); c.probeWrite("repeat", admin, bytes("$it")); c.probeDelete("repeat", admin); assertEquals(V7AdministrativeCapabilities.ProbeStatus.PROBE_OK, c.probeVerifyDeleted("repeat", admin).status) }
    }

    @Test fun c07AdminProbeCannotSatisfyRealRunIdentity() = assertEquals(
        V7AdministrativeCapabilities.ProbeStatus.PROBE_REAL_KIND_FORBIDDEN,
        capability().probeCreate("real", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN).status,
    )

    @Test fun c08TerminalReportPersistsReadbacksAndHashBindsBeforeTerminal() {
        val (engine, c) = terminalFixture("c08")
        val state = c.terminalize("c08", identity())
        assertEquals("TERMINAL", state.getString("lifecycle")); assertTrue(c.verifyTerminalReport("c08", identity()).matches(Regex("[0-9A-F]{64}")))
        assertTrue(c.journalExists("c08")); assertEquals(0, state.getInt("scientific_exposure")); assertEquals(1, state.getInt("administrative_exposure"))
    }

    @Test fun c09MissingOrHashMismatchedTerminalReportFailsClosed() {
        val (engine, c) = terminalFixture("c09"); c.terminalize("c09", identity())
        File(engine.runDirectory("c09"), "terminal_reverification_report.json").delete()
        assertFailure("MISSING_REQUIRED_TERMINAL_REPORT") { c.verifyTerminalReport("c09", identity()) }
        val (tamperedEngine, tampered) = terminalFixture("c09-tampered"); tampered.terminalize("c09-tampered", identity())
        File(tamperedEngine.runDirectory("c09-tampered"), "terminal_reverification_report.json").appendText("tamper")
        assertFailure("TERMINAL_REPORT_DIGEST_MISMATCH") { tampered.verifyTerminalReport("c09-tampered", identity()) }
    }

    @Test fun c10ConflictingTerminalReportRejected() {
        val (engine, c) = terminalFixture("c10"); c.stageTerminalReport("c10", identity())
        File(engine.runDirectory("c10"), "terminal_reverification_report.json").writeText("{\"conflict\":true}")
        assertFailure("CONFLICTING_TERMINAL_REPORT") { c.terminalize("c10", identity()) }
    }

    @Test fun c11ReportBeforeTerminalRecoveryReusesExactReport() {
        val (engine, c) = terminalFixture("c11"); val report = File(engine.runDirectory("c11"), "terminal_reverification_report.json")
        c.stageTerminalReport("c11", identity()); val before = report.readBytes()
        c.terminalize("c11", identity())
        assertTrue(before.contentEquals(report.readBytes())); assertEquals("TERMINAL", engine.read("c11").getString("lifecycle"))
    }

    @Test fun c12AuthoritativeExportContainsMandatoryEvidence() {
        val (_, c) = terminalFixture("c12"); c.terminalize("c12", identity()); val export = c.exportEvidence("c12", identity())
        listOf("run_state.json", "run_state.sha256", "terminal_reverification_report.json", "export_manifest.json").forEach { assertTrue(File(export, it).isFile) }
    }

    @Test fun c13ConflictingHostArchiveDestinationRejected() {
        val (_, c) = terminalFixture("c13"); c.terminalize("c13", identity()); c.exportEvidence("c13", identity()); c.createHostArchive("c13", identity())
        assertCapabilityFailure("CONFLICTING_HOST_ARCHIVE") { c.createHostArchive("c13", identity()) }
    }

    @Test fun c14HostArchiveTamperDetected() {
        val (_, c) = terminalFixture("c14"); c.terminalize("c14", identity()); c.exportEvidence("c14", identity()); val archive = c.createHostArchive("c14", identity())
        File(archive, "terminal_reverification_report.json").appendText("tamper")
        val result = V7AdministrativeCapabilities.verifyHostArchive(archive)
        assertFalse(result.verified); assertEquals("HOST_ARCHIVE_ARTIFACT_DIGEST_MISMATCH", result.code)
    }

    @Test fun c15HostOnlyVerificationSucceedsWithoutLiveDeviceOrProcess() {
        val (_, c) = terminalFixture("c15"); c.terminalize("c15", identity()); c.exportEvidence("c15", identity()); val archive = c.createHostArchive("c15", identity())
        val result = V7AdministrativeCapabilities.verifyHostArchive(archive)
        assertTrue(result.verified); assertEquals("HOST_ARCHIVE_VERIFIED", result.code)
    }

    @Test fun c16CleanupDeniedBeforeVerifiedArchive() {
        val (_, c) = terminalFixture("c16"); c.terminalize("c16", identity())
        assertEquals(V7AdministrativeCapabilities.CleanupStatus.DENIED_ARCHIVE_UNVERIFIED, c.cleanupEligibility("c16", identity()).status)
    }

    @Test fun c17CleanupEligibleOnlyAfterVerifiedArchiveAndReceipt() {
        val (_, c) = terminalFixture("c17"); c.terminalize("c17", identity()); c.exportEvidence("c17", identity()); c.createHostArchive("c17", identity())
        assertEquals(V7AdministrativeCapabilities.CleanupStatus.ELIGIBLE_NOT_AUTOMATIC, c.cleanupEligibility("c17", identity()).status)
    }

    private val admin = V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN
    private fun bytes(value: String) = value.toByteArray()
    private fun capability(): V7AdministrativeCapabilities = V7AdministrativeCapabilities(V7DurableOrchestrator(Files.createTempDirectory("v7-cap-").toFile()))
    private fun identity(): V7DurableOrchestrator.Identity { val digest = "A".repeat(64); return V7DurableOrchestrator.Identity(digest, digest, digest, digest, digest, digest, digest) }
    private fun terminalFixture(id: String): Pair<V7DurableOrchestrator, V7AdministrativeCapabilities> {
        val engine = V7DurableOrchestrator(Files.createTempDirectory("v7-terminal-").toFile()); val identity = identity()
        engine.create(id, admin, identity); engine.authorize(id, identity)
        repeat(10) { index -> engine.startNextRv(id, identity); engine.completeRv(id, identity, outcome("rv$index")); engine.commitRv(id, identity); engine.advanceCommittedRv(id, identity) }
        repeat(9) { index -> engine.startNextInvariant(id, identity); engine.commitInvariant(id, identity, outcome("i$index")); engine.advanceCommittedInvariant(id, identity) }
        return engine to V7AdministrativeCapabilities(engine)
    }
    private fun outcome(label: String) = V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, label.padEnd(64, '0').take(64), "ADMIN_CAPABILITY_SYNTHETIC_DURABLE_RECORD")
    private fun assertFailure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7AdministrativeCapabilities.CapabilityFailure) { assertEquals(code, error.code) } }
    private fun assertCapabilityFailure(code: String, block: () -> Unit) = assertFailure(code, block)
}
