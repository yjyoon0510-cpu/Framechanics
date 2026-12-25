package org.framechanics.app.result

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * X01-X25 canonical controls.  This class deliberately delegates every state
 * transition to the final V7 orchestrator and every concrete dispatch to the
 * closed executor adapters; it owns no parallel lifecycle implementation.
 */
class V7CanonicalXRegressionTest {
    @Test fun x01_CREATE_REAL_READY_EXPOSURE_ZERO_NO_RV() {
        val root = Files.createTempDirectory("v7-x01-").toFile(); val e = V7DurableOrchestrator(root)
        assertEquals(0, persistedRealRuns(root)); val prepared = e.prepareCreate("x01", V7DurableOrchestrator.RunKind.REAL_SCIENTIFIC_RUN, realIdentity())
        val q = prepared.initialState
        assertEquals("READY", q.getString("lifecycle")); assertEquals(0, q.getInt("scientific_exposure")); assertEquals(0, q.getInt("administrative_exposure"))
        assertEquals(0, started(q, "rv")); assertEquals(0, committed(q, "rv")); assertEquals(0, started(q, "invariants")); assertEquals(0, committed(q, "invariants")); assertFalse(q.has("terminal")); assertFalse(File(root, "x01/terminal_reverification_report.json").exists())
        assertEquals(0, persistedRealRuns(root))
    }

    @Test fun x02_EXPOSURE_REQUIRES_READY() {
        val e = engine("x02"); e.create("x02", admin, adminIdentity())
        e.authorize("x02", adminIdentity()); failure("EXPOSURE_REQUIRES_READY") { e.authorize("x02", adminIdentity()) }
    }

    @Test fun x03_DUPLICATE_REAL_EXPOSURE_REJECTED() {
        val e = engine("x03"); e.create("x03", admin, adminIdentity()); val first = e.authorize("x03", adminIdentity())
        assertEquals(1, first.getInt("administrative_exposure")); failure("EXPOSURE_REQUIRES_READY") { e.authorize("x03", adminIdentity()) }
        val q = e.read("x03"); assertEquals(1, q.getInt("administrative_exposure")); assertEquals(0, q.getInt("scientific_exposure"))
    }

    @Test fun x04_EXECUTE_NEXT_PRE_EXPOSURE_REJECTED() {
        val e = engine("x04"); e.create("x04", admin, adminIdentity()); var callbacks = 0
        failure("NO_DURABLE_EXPOSURE") { e.executeNextRv("x04", adminIdentity(), V7RvAdapter { _, _, _ -> callbacks++; error("callback") }) }; assertEquals(0, callbacks)
    }

    @Test fun x05_AUTOMATIC_EXACT_NEXT_RV() {
        val e = exposed("x05"); val bound = e.resolvedRvRegistry("x05", adminIdentity())
        e.executeNextRv("x05", adminIdentity(), passAdapter()); val q = e.read("x05")
        assertEquals(bound.entries[0].id, q.getJSONArray("rv").getJSONObject(0).getString("id")); assertEquals("COMMITTED_PASS", q.getJSONArray("rv").getJSONObject(0).getString("state")); assertEquals(2, q.getInt("next_rv"))
    }

    @Test fun x06_ARBITRARY_RV_SELECTION_REJECTED() {
        val methods = V7DurableOrchestrator::class.java.methods.filter { it.name == "executeNextRv" }
        assertTrue(methods.isNotEmpty()); assertFalse(methods.any { it.parameterTypes.contains(V7RvEntry::class.java) })
    }

    @Test fun x07_ARBITRARY_EXECUTION_TARGET_REJECTED() {
        val method = V7DurableOrchestrator::class.java.methods.single { it.name == "executeNextRv" }
        assertEquals(listOf(String::class.java, V7DurableOrchestrator.Identity::class.java, V7RvAdapter::class.java), method.parameterTypes.toList())
    }

    @Test fun x08_JVM_EXACT_TARGET_LAUNCHER() {
        val entry = V7RvRegistryCatalog.adminPass10Binding().entries.first { it.surface == V7ExecutionSurface.JVM }
        val result = jvm().execute(entry, "x08", 1); assertEquals(V7AdapterOutcome.PASS, result.outcome); assertTrue(result.diagnostic.contains("JVM_XML:tests=1:exact=1")); assertTrue(result.evidenceSha256?.matches(sha) == true)
    }

    @Test fun x09_ANDROID_DIRECT_PREINSTALLED_INSTRUMENTATION() {
        val trace = DeviceTrace(); val result = android(trace).execute(androidTarget(V7RvRegistryCatalog.adminPass10Binding().entries.first { it.surface == V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION }, "x09", 1))
        assertEquals(V7AdapterOutcome.PASS, result.outcome); assertEquals(1, trace.instrumentations); assertLifecycleFree(trace)
    }

    @Test fun x10_PASS_MAPS_TO_COMMITTED_PASS() {
        val e = exposed("x10"); val entry = e.resolvedRvRegistry("x10", adminIdentity()).entries.first(); val result = jvm().execute(entry, "x10", 1)
        assertEquals(V7AdapterOutcome.PASS, result.outcome); e.executeNextRv("x10", adminIdentity(), V7RvAdapter { expected, run, attempt -> assertEquals(entry, expected); result.copy(targetId = expected.id, runId = run, attempt = attempt) })
        assertEquals("COMMITTED_PASS", e.read("x10").getJSONArray("rv").getJSONObject(0).getString("state"))
    }

    @Test fun x11_CONTRACT_FAIL_MAPS_TO_COMMITTED_FAIL() {
        val identity = adminIdentity(V7RvRegistryCatalog.adminContractFail10Binding().contentSha256); val e = engine("x11"); e.create("x11", admin, identity); e.authorize("x11", identity)
        val entry = e.resolvedRvRegistry("x11", identity).entries.first(); assertEquals("FRV01", entry.id); val result = jvm().execute(entry, "x11", 1)
        assertEquals(V7AdapterOutcome.CONTRACT_FAIL, result.outcome); e.executeNextRv("x11", identity, V7RvAdapter { expected, run, attempt -> assertEquals(entry, expected); result.copy(targetId = expected.id, runId = run, attempt = attempt) })
        assertEquals("COMMITTED_FAIL", e.read("x11").getJSONArray("rv").getJSONObject(0).getString("state"))
    }

    @Test fun x12_MISSING_OR_UNREADABLE_RESULT_CANNOT_PASS() {
        val e = exposed("x12"); failure("MISSING_EXACT_EXECUTION_RESULT") { e.executeNextRv("x12", adminIdentity(), V7RvAdapter { entry, run, attempt -> V7AdapterResult(entry.id, entry.entrypoint, entry.surface, run, attempt, V7AdapterOutcome.PASS, "no proof", null) }) }
        assertNotEquals("COMMITTED_PASS", e.read("x12").getJSONArray("rv").getJSONObject(0).getString("state"))
    }

    @Test fun x13_STARTED_DURABLE_BEFORE_INVOCATION() {
        val e = exposed("x13"); var sawStarted = false
        e.executeNextRv("x13", adminIdentity(), V7RvAdapter { entry, run, attempt -> sawStarted = e.read("x13").getJSONArray("rv").getJSONObject(0).getString("state") == "STARTED"; passed(entry, run, attempt) })
        assertTrue(sawStarted); assertEquals(listOf("STARTED_PERSISTED", "STARTED_READBACK", "CALLBACK_BEGIN"), e.auditTrail().take(3).map { it.phase })
    }

    @Test fun x14_COMMITTED_DURABLE_BEFORE_ORDINAL_ADVANCE() {
        val e = exposed("x14"); e.executeNextRv("x14", adminIdentity(), passAdapter()); val phases = e.auditTrail().map { it.phase }
        assertTrue(phases.indexOf("COMMITTED_READBACK") < phases.indexOf("ORDINAL_ADVANCED")); assertEquals(2, e.read("x14").getInt("next_rv"))
    }

    @Test fun x15_COMMITTED_RV_NEVER_RERUNS() {
        val e = exposed("x15"); var calls = 0; val adapter = V7RvAdapter { entry, run, attempt -> calls++; passed(entry, run, attempt) }
        e.executeNextRv("x15", adminIdentity(), adapter); assertEquals(1, calls); failure("RV_START_INVALID") { e.startNextRv("x15", adminIdentity()); e.executeNextRv("x15", adminIdentity(), adapter) }; assertEquals(1, calls)
    }

    @Test fun x16_UNCOMMITTED_SAME_RUN_REPLAY() {
        val e = exposed("x16"); e.startNextRv("x16", adminIdentity()); val recovered = e.recover("x16", adminIdentity())
        assertEquals("UNCOMMITTED_ITEM_REPLAY", recovered.getJSONArray("rv").getJSONObject(0).getString("diagnostic")); assertEquals("NOT_STARTED", recovered.getJSONArray("rv").getJSONObject(0).getString("state"))
    }

    @Test fun x17_MIXED_JVM_ANDROID_JVM_ONE_LOGICAL_RUN() {
        val e = exposed("x17"); val before = e.read("x17"); val binding = before.getJSONObject("identity").getString("rv_registry")
        val first = e.resolvedRvRegistry("x17", adminIdentity()).entries[0]; val second = e.resolvedRvRegistry("x17", adminIdentity()).entries[1]; val third = e.resolvedRvRegistry("x17", adminIdentity()).entries[2]
        executeActual(e, "x17", first); executeActual(e, "x17", second); executeActual(e, "x17", third); val q = e.read("x17")
        assertEquals("x17", q.getString("run_id")); assertEquals(binding, q.getJSONObject("identity").getString("rv_registry")); assertEquals(1, q.getInt("administrative_exposure")); assertEquals(4, q.getInt("next_rv"))
    }

    @Test fun x18_JVM_EXECUTION_ANDROID_PACKAGE_NEUTRAL() {
        val beforeApp = installedSha(appPackage); val beforeTest = installedSha(testPackage); val entry = V7RvRegistryCatalog.adminPass10Binding().entries.first { it.surface == V7ExecutionSurface.JVM }
        assertEquals(V7AdapterOutcome.PASS, jvm().execute(entry, "x18", 1).outcome); assertEquals(beforeApp, installedSha(appPackage)); assertEquals(beforeTest, installedSha(testPackage))
    }

    @Test fun x19_ANDROID_EXECUTION_RETAINS_PACKAGES_AND_JOURNAL() {
        val beforeApp = installedSha(appPackage); val beforeTest = installedSha(testPackage); val trace = DeviceTrace(); val entry = V7RvRegistryCatalog.adminPass10Binding().entries.first { it.surface == V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION }
        assertEquals(V7AdapterOutcome.PASS, android(trace).execute(androidTarget(entry, "x19", 1)).outcome); assertEquals(beforeApp, installedSha(appPackage)); assertEquals(beforeTest, installedSha(testPackage)); assertEquals(0, shell("run-as", appPackage, "ls", "-ld", journal).exit); assertLifecycleFree(trace)
    }

    @Test fun x20_NORMAL_RV_STAGE_REQUIRES_TEN_OF_TEN_COMMITS() {
        val e = exposed("x20"); repeat(9) { e.executeNextRv("x20", adminIdentity(), passAdapter()) }; assertEquals(10, e.read("x20").getInt("next_rv")); failure("RV_STAGE_INCOMPLETE") { e.startNextInvariant("x20", adminIdentity()) }
        e.executeNextRv("x20", adminIdentity(), passAdapter()); assertEquals(11, e.read("x20").getInt("next_rv")); e.startNextInvariant("x20", adminIdentity())
    }

    @Test fun x21_TERMINAL_REPORT_PERSISTED_VERIFIED_BEFORE_TERMINAL() {
        val (e, c) = completeDeterministic("x21"); val terminal = c.terminalize("x21", adminIdentity()); val report = File(e.runDirectory("x21"), "terminal_reverification_report.json")
        assertEquals("TERMINAL", terminal.getString("lifecycle")); assertEquals(e.sha256(report.readBytes()), terminal.getString("terminal_report_sha256")); assertEquals(terminal.getString("terminal_report_sha256"), c.verifyTerminalReport("x21", adminIdentity()))
    }

    @Test fun x22_TERMINAL_STATE_BINDS_EXACT_REPORT_HASH() {
        val (e, c) = completeDeterministic("x22"); c.terminalize("x22", adminIdentity()); val report = File(e.runDirectory("x22"), "terminal_reverification_report.json"); report.appendText("tamper")
        capabilityFailure("TERMINAL_REPORT_DIGEST_MISMATCH") { c.verifyTerminalReport("x22", adminIdentity()) }
    }

    @Test fun x23_REPORT_BEFORE_TERMINAL_RECOVERY_DETERMINISTIC() {
        val (e, c) = completeDeterministic("x23"); val shaBefore = c.stageTerminalReport("x23", adminIdentity()); val report = File(e.runDirectory("x23"), "terminal_reverification_report.json"); val bytes = report.readBytes()
        val terminal = c.terminalize("x23", adminIdentity()); assertTrue(bytes.contentEquals(report.readBytes())); assertEquals(shaBefore, terminal.getString("terminal_report_sha256"))
    }

    @Test fun x24_ADMIN_SHADOW_CANNOT_INVOKE_REAL_RV_CALLBACK() {
        val e = exposed("x24"); e.executeNextRv("x24", adminIdentity(), passAdapter()); val q = e.read("x24")
        assertEquals(0, q.getInt("scientific_exposure")); assertEquals(0, q.getInt("real_rv_callback_count")); assertTrue(e.resolvedRvRegistry("x24", adminIdentity()).entries.none { it.id.startsWith("RV") })
    }

    @Test fun x25_COMPLETE_SURROGATE_RUN_TERMINALIZES_EXPORTS_AND_HOST_VERIFIES() {
        val e = exposed("x25"); val identity = adminIdentity(); val entries = e.resolvedRvRegistry("x25", identity).entries
        entries.forEach { executeActual(e, "x25", it) }; assertEquals(11, e.read("x25").getInt("next_rv")); e.evaluateAllInvariants("x25", identity)
        val c = V7AdministrativeCapabilities(e); val terminal = c.terminalize("x25", identity); val export = c.exportEvidence("x25", identity); val archive = c.createHostArchive("x25", identity); val verified = V7AdministrativeCapabilities.verifyHostArchive(archive)
        assertEquals("TERMINAL", terminal.getString("lifecycle")); assertTrue(export.isDirectory); assertTrue(verified.verified); assertEquals(V7AdministrativeCapabilities.CleanupStatus.ELIGIBLE_NOT_AUTOMATIC, c.cleanupEligibility("x25", identity).status)
        val state = e.read("x25"); assertEquals(0, state.getInt("scientific_exposure")); assertEquals(0, state.getInt("real_rv_callback_count")); assertEquals(9, state.getInt("surrogate_invariant_callback_count"))
    }

    private fun executeActual(e: V7DurableOrchestrator, run: String, entry: V7RvEntry) {
        val actual = when (entry.surface) { V7ExecutionSurface.JVM -> jvm().execute(entry, run, entry.ordinal); V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION -> android(DeviceTrace()).execute(androidTarget(entry, run, entry.ordinal)) }
        assertEquals("actual executor ${entry.id}: ${actual.diagnostic}", V7AdapterOutcome.PASS, actual.outcome)
        e.executeNextRv(run, adminIdentity(), V7RvAdapter { expected, id, attempt -> assertEquals(entry, expected); actual.copy(targetId = expected.id, entrypoint = expected.entrypoint, surface = expected.surface, runId = id, attempt = attempt) })
    }
    private fun completeDeterministic(id: String): Pair<V7DurableOrchestrator, V7AdministrativeCapabilities> { val e = exposed(id); repeat(10) { e.executeNextRv(id, adminIdentity(), passAdapter()) }; e.evaluateAllInvariants(id, adminIdentity()); return e to V7AdministrativeCapabilities(e) }
    private fun engine(id: String) = V7DurableOrchestrator(Files.createTempDirectory("v7-$id-").toFile())
    private fun exposed(id: String): V7DurableOrchestrator { val e = engine(id); e.create(id, admin, adminIdentity()); e.authorize(id, adminIdentity()); return e }
    private fun adminIdentity(registry: String = V7RvRegistryCatalog.adminPass10Binding().contentSha256) = V7DurableOrchestrator.Identity(digest, registry, digest, digest, digest, digest, digest)
    private fun realIdentity() = V7DurableOrchestrator.Identity(digest, V7RvRegistryCatalog.productionBinding().contentSha256, digest, digest, digest, digest, digest)
    private fun passAdapter() = V7RvAdapter { entry, run, attempt -> passed(entry, run, attempt) }
    private fun passed(entry: V7RvEntry, run: String, attempt: Int) = V7AdapterResult(entry.id, entry.entrypoint, entry.surface, run, attempt, V7AdapterOutcome.PASS, "CANONICAL_X_TYPED_PASS", digest)
    private fun started(q: org.json.JSONObject, key: String) = (0 until q.getJSONArray(key).length()).count { q.getJSONArray(key).getJSONObject(it).getString("state") == "STARTED" }
    private fun committed(q: org.json.JSONObject, key: String) = (0 until q.getJSONArray(key).length()).count { q.getJSONArray(key).getJSONObject(it).getString("state").startsWith("COMMITTED") }
    private fun persistedRealRuns(root: File) = root.listFiles().orEmpty().count { File(it, "run_state.json").isFile && File(it, "run_state.json").readText().contains("REAL_SCIENTIFIC_RUN") }
    private fun failure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7DurableOrchestrator.Failure) { assertEquals(code, error.code) } }
    private fun capabilityFailure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7AdministrativeCapabilities.CapabilityFailure) { assertEquals(code, error.code) } }
    private fun jvm() = V7JvmExactTargetExecutor(File(".").canonicalFile)
    private fun android(trace: DeviceTrace) = V7AndroidDirectInstrumentationExecutor(V7AndroidProcessRunner { arguments -> val result = adb(*arguments.toTypedArray()); trace.commands += arguments; if (arguments.take(3) == listOf("shell", "am", "instrument")) trace.instrumentations++; V7ProcessResult(result.exit, result.output) }, devices = { deviceList() })
    private fun androidTarget(entry: V7RvEntry, run: String, attempt: Int) = V7AndroidTarget(entry.id, appPackage, testPackage, instrumentation, entry.entrypoint.substringBefore("#"), entry.entrypoint.substringAfter("#"), appSha, testSha, run, attempt, "V7_X_ANDROID_DIRECT")
    private fun adb(vararg arguments: String): Command { val p = ProcessBuilder(*(listOf(adbPath, "-s", serial) + arguments).toTypedArray()).redirectErrorStream(true).start(); val output = p.inputStream.bufferedReader().use { it.readText() }; return Command(p.waitFor(), output) }
    private fun shell(vararg arguments: String) = adb("shell", *arguments)
    private fun deviceList(): List<String> { val p = ProcessBuilder(adbPath, "devices").redirectErrorStream(true).start(); val output = p.inputStream.bufferedReader().use { it.readText() }; p.waitFor(); return output.lineSequence().map { it.trim() }.filter { it.matches(Regex("emulator-[0-9]+\\s+device")) }.map { it.substringBefore(' ') }.toList() }
    private fun installedSha(pkg: String): String { val path = shell("pm", "path", pkg).output.trim().removePrefix("package:"); return shell("sha256sum", path).output.trim().substringBefore(' ').uppercase() }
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
    private val journal = "files/post_v1_7_theoretical_reverification_v7/v7_admin_capabilities"
    private val admin = V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN
    private val digest = "A".repeat(64)
    private val sha = Regex("[0-9A-F]{64}")
}
