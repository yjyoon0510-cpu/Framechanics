package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One fresh, complete ADMIN/PASS10 shadow; it is independent of X25 and R1-R7. */
class V7FinalAdminShadowTest {
    @Test fun final_ADMIN_PASS10_MIXED_shadow_terminal_archive_host_verified() {
        val runId = "final_admin_shadow_20260923"; val root = Files.createTempDirectory("v7-final-admin-shadow-").toFile(); val identity = adminIdentity()
        val engine = V7DurableOrchestrator(root); engine.create(runId, V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity)
        val ready = engine.read(runId); assertEquals("READY", ready.getString("lifecycle")); assertEquals(0, ready.getInt("administrative_exposure")); assertEquals(0, ready.getInt("scientific_exposure"))
        engine.authorize(runId, identity); val entries = engine.resolvedRvRegistry(runId, identity).entries; val trace = DeviceTrace()
        entries.forEach { entry -> executeActual(engine, runId, entry, trace) }
        val afterRv = engine.read(runId); assertEquals(11, afterRv.getInt("next_rv")); assertEquals(10, committed(afterRv, "rv")); assertEquals(0, afterRv.getInt("scientific_exposure")); assertEquals(0, afterRv.getInt("real_rv_callback_count")); assertEquals(4, trace.instrumentations)
        val afterInvariants = engine.evaluateAllInvariants(runId, identity)
        assertEquals(10, afterInvariants.getInt("next_invariant")); assertEquals(9, committed(afterInvariants, "invariants")); assertEquals(9, afterInvariants.getInt("surrogate_invariant_callback_count")); assertEquals(9, engine.auditTrail().count { it.section == "invariants" && it.phase == "CALLBACK_RETURN" })
        val capabilities = V7AdministrativeCapabilities(engine); val terminal = capabilities.terminalize(runId, identity); val reportSha = capabilities.verifyTerminalReport(runId, identity); val export = capabilities.exportEvidence(runId, identity); val archive = capabilities.createHostArchive(runId, identity); val host = V7AdministrativeCapabilities.verifyHostArchive(archive); val cleanup = capabilities.cleanupEligibility(runId, identity)
        assertEquals("TERMINAL", terminal.getString("lifecycle")); assertEquals(reportSha, terminal.getString("terminal_report_sha256")); assertTrue(export.isDirectory); assertTrue(host.verified); assertEquals(V7AdministrativeCapabilities.CleanupStatus.ELIGIBLE_NOT_AUTOMATIC, cleanup.status)
        val final = engine.read(runId); assertEquals(0, final.getInt("scientific_exposure")); assertEquals(0, final.getInt("real_rv_callback_count")); assertEquals(9, final.getInt("surrogate_invariant_callback_count")); assertLifecycleFree(trace)
    }

    private fun executeActual(engine: V7DurableOrchestrator, runId: String, entry: V7RvEntry, trace: DeviceTrace) {
        val actual = when (entry.surface) {
            V7ExecutionSurface.JVM -> V7JvmExactTargetExecutor(File(".").canonicalFile).execute(entry, runId, entry.ordinal)
            V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION -> android(trace).execute(androidTarget(entry, runId, entry.ordinal))
        }
        assertEquals("actual executor ${entry.id}: ${actual.diagnostic}", V7AdapterOutcome.PASS, actual.outcome)
        engine.executeNextRv(runId, adminIdentity(), V7RvAdapter { expected, id, attempt -> assertEquals(entry, expected); actual.copy(targetId = expected.id, entrypoint = expected.entrypoint, surface = expected.surface, runId = id, attempt = attempt) })
    }
    private fun committed(state: org.json.JSONObject, section: String) = (0 until state.getJSONArray(section).length()).count { state.getJSONArray(section).getJSONObject(it).getString("state") == "COMMITTED_PASS" }
    private fun adminIdentity() = V7DurableOrchestrator.Identity(digest, V7RvRegistryCatalog.adminPass10Binding().contentSha256, digest, digest, digest, digest, digest)
    private fun android(trace: DeviceTrace) = V7AndroidDirectInstrumentationExecutor(V7AndroidProcessRunner { arguments -> val result = adb(*arguments.toTypedArray()); trace.commands += arguments; if (arguments.take(3) == listOf("shell", "am", "instrument")) trace.instrumentations++; V7ProcessResult(result.exit, result.output) }, devices = { deviceList() })
    private fun androidTarget(entry: V7RvEntry, run: String, attempt: Int) = V7AndroidTarget(entry.id, appPackage, testPackage, instrumentation, entry.entrypoint.substringBefore("#"), entry.entrypoint.substringAfter("#"), appSha, testSha, run, attempt, "V7_FINAL_ADMIN_SHADOW")
    private fun adb(vararg arguments: String): Command { val p = ProcessBuilder(*(listOf(adbPath, "-s", serial) + arguments).toTypedArray()).redirectErrorStream(true).start(); val output = p.inputStream.bufferedReader().use { it.readText() }; return Command(p.waitFor(), output) }
    private fun deviceList(): List<String> { val p = ProcessBuilder(adbPath, "devices").redirectErrorStream(true).start(); val output = p.inputStream.bufferedReader().use { it.readText() }; p.waitFor(); return output.lineSequence().map { it.trim() }.filter { it.matches(Regex("emulator-[0-9]+\\s+device")) }.map { it.substringBefore(' ') }.toList() }
    private fun assertLifecycleFree(trace: DeviceTrace) { assertTrue(trace.commands.none { it.contains("install") || it.contains("uninstall") || it.contains("clear") || it.contains("connectedAndroidTest") }); assertEquals(V7AndroidDirectInstrumentationExecutor.Counters(), android(DeviceTrace()).counters()) }
    private data class Command(val exit: Int, val output: String)
    private class DeviceTrace { val commands = mutableListOf<List<String>>(); var instrumentations = 0 }
    private val adbPath get() = requireNotNull(System.getenv("V7_ADB"))
    private val serial get() = requireNotNull(System.getenv("V7_DEVICE_SERIAL"))
    private val appPackage get() = requireNotNull(System.getenv("V7_TARGET_APP_PACKAGE"))
    private val testPackage get() = requireNotNull(System.getenv("V7_TEST_PACKAGE"))
    private val instrumentation get() = requireNotNull(System.getenv("V7_INSTRUMENTATION_COMPONENT"))
    private val appSha get() = requireNotNull(System.getenv("V7_APP_APK_SHA256"))
    private val testSha get() = requireNotNull(System.getenv("V7_TEST_APK_SHA256"))
    private val digest = "A".repeat(64)
}
