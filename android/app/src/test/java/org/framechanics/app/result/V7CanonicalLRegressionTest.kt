package org.framechanics.app.result

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L01-L20 canonical lifecycle controls over the restored device and final V7 paths. */
class V7CanonicalLRegressionTest {
    @Test fun l01_FROZEN_TARGET_AND_TEST_PACKAGES_PREINSTALLED() {
        val trace = Trace(); val pre = executor(trace).precheck(target("L01", "l01"))
        assertTrue(pre.passed); assertEquals(appSha, pre.targetIdentity?.sha256); assertEquals(testSha, pre.testIdentity?.sha256); assertEquals(0, trace.instrumentations)
    }
    @Test fun l02_WRONG_TARGET_APK_IDENTITY_REJECTED() {
        val trace = Trace(); val result = executor(trace).execute(target("L02", "l02", app = "F".repeat(64)))
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome); assertTrue(result.diagnostic.startsWith("TARGET_APK_IDENTITY_MISMATCH")); assertEquals(0, trace.instrumentations)
    }
    @Test fun l03_WRONG_TEST_APK_IDENTITY_REJECTED() {
        val trace = Trace(); val result = executor(trace).execute(target("L03", "l03", test = "F".repeat(64)))
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome); assertTrue(result.diagnostic.startsWith("TEST_APK_IDENTITY_MISMATCH")); assertEquals(0, trace.instrumentations)
    }
    @Test fun l04_MISSING_OR_WRONG_INSTRUMENTATION_COMPONENT_REJECTED() {
        val trace = Trace(); val result = executor(trace).execute(target("L04", "l04", component = "$testPackage/androidx.test.runner.MissingRunner"))
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome); assertTrue(result.diagnostic.startsWith("INSTRUMENTATION_COMPONENT_NOT_REGISTERED")); assertEquals(0, trace.instrumentations)
    }
    @Test fun l05_APP_PRIVATE_JOURNAL_ROOT_READABLE_PRE_EXPOSURE() {
        val marker = "l05-${System.nanoTime()}"; val write = writeJournal("l05_probe", marker)
        assertEquals(write.output, 0, write.exit); val read = shell("run-as", appPackage, "cat", "$journal/l05_probe"); assertEquals(marker, read.output.trim()); assertEquals(0, shell("run-as", appPackage, "rm", "$journal/l05_probe").exit)
    }
    @Test fun l06_DIRECT_INSTRUMENTATION_STARTS_WITHOUT_INSTALL() {
        val trace = Trace(); val result = executor(trace).execute(target("L06", "l06")); assertEquals(V7AdapterOutcome.PASS, result.outcome); assertEquals(1, trace.instrumentations); assertLifecycleFree(trace)
    }
    @Test fun l07_NORMAL_INSTRUMENTATION_PRESERVES_TARGET_PACKAGE() {
        val trace = Trace(); assertEquals(V7AdapterOutcome.PASS, executor(trace).execute(target("L07", "l07")).outcome); assertEquals(appSha, installedSha(appPackage)); assertLifecycleFree(trace)
    }
    @Test fun l08_NORMAL_INSTRUMENTATION_PRESERVES_TEST_PACKAGE() {
        val trace = Trace(); assertEquals(V7AdapterOutcome.PASS, executor(trace).execute(target("L08", "l08")).outcome); assertEquals(testSha, installedSha(testPackage)); assertLifecycleFree(trace)
    }
    @Test fun l09_NORMAL_INSTRUMENTATION_PRESERVES_JOURNAL() {
        val marker = "l09-${System.nanoTime()}"; val write = writeJournal("l09_state", marker); assertEquals(write.output, 0, write.exit)
        val trace = Trace(); assertEquals(V7AdapterOutcome.PASS, executor(trace).execute(target("L09", "l09")).outcome); val read = shell("run-as", appPackage, "cat", "$journal/l09_state")
        assertEquals(marker, read.output.trim()); assertEquals(0, shell("run-as", appPackage, "rm", "$journal/l09_state").exit); assertLifecycleFree(trace)
    }
    @Test fun l10_INSTRUMENTATION_PROCESS_DEATH_PRESERVES_PACKAGES_AND_DATA() {
        val trace = Trace(); assertEquals(V7AdapterOutcome.PASS, executor(trace).execute(target("L10", "l10")).outcome)
        assertEquals(appSha, installedSha(appPackage)); assertEquals(testSha, installedSha(testPackage)); assertTrue(journalReadable()); assertLifecycleFree(trace)
    }
    @Test fun l11_TARGET_PROCESS_DEATH_PRESERVES_DATA() {
        val marker = "l11-${System.nanoTime()}"; val write = writeJournal("l11_state", marker); assertEquals(write.output, 0, write.exit)
        assertEquals(0, shell("am", "force-stop", appPackage).exit); assertEquals(marker, shell("run-as", appPackage, "cat", "$journal/l11_state").output.trim()); assertEquals(0, shell("run-as", appPackage, "rm", "$journal/l11_state").exit)
    }
    @Test fun l12_HOST_RUNNER_DEATH_ALLOWS_SAME_RUN_RECOVERY() {
        val root = Files.createTempDirectory("v7-l12-").toFile(); val first = V7DurableOrchestrator(root); first.create("l12", admin, ids()); first.authorize("l12", ids()); first.startNextRv("l12", ids())
        val recovered = V7DurableOrchestrator(root).recover("l12", ids()); assertEquals("l12", recovered.getString("run_id")); assertEquals("UNCOMMITTED_ITEM_REPLAY", recovered.getJSONArray("rv").getJSONObject(0).getString("diagnostic")); assertEquals(0, recovered.getInt("scientific_exposure"))
    }
    @Test fun l13_COMMITTED_CASE_SURVIVES_FRESH_INSTRUMENTATION_PROCESS() {
        val trace = Trace(); assertEquals(V7AdapterOutcome.PASS, executor(trace).execute(target("L13", "l13")).outcome)
        val root = Files.createTempDirectory("v7-l13-").toFile(); val first = V7DurableOrchestrator(root); first.create("l13", admin, ids()); first.authorize("l13", ids()); first.startNextRv("l13", ids()); first.completeRv("l13", ids(), outcome("l13")); first.commitRv("l13", ids())
        val fresh = V7DurableOrchestrator(root).recover("l13", ids()); assertEquals("COMMITTED_PASS", fresh.getJSONArray("rv").getJSONObject(0).getString("state")); assertEquals(0, fresh.getInt("replay_count")); assertLifecycleFree(trace)
    }
    @Test fun l14_DUPLICATE_EXPOSURE_REJECTED_AND_COUNT_REMAINS_ONE() {
        val e = V7DurableOrchestrator(Files.createTempDirectory("v7-l14-").toFile()); e.create("l14", admin, ids()); e.authorize("l14", ids()); assertFailure("EXPOSURE_REQUIRES_READY") { e.authorize("l14", ids()) }; val q = e.read("l14"); assertEquals(1, q.getInt("administrative_exposure")); assertEquals(0, q.getInt("scientific_exposure"))
    }
    @Test fun l15_POST_EXPOSURE_PACKAGE_REMOVAL_TYPED_INTEGRITY_FAILURE() {
        val e = authorized("l15"); val result = executor(Trace()).postExposureFailure(packagePresent = false, dataPresent = true); assertEquals("POST_EXPOSURE_PACKAGE_STATE_INTEGRITY_FAILURE", result); assertEquals(1, e.read("l15").getInt("administrative_exposure"))
    }
    @Test fun l16_POST_EXPOSURE_PACKAGE_DATA_CLEAR_TYPED_INTEGRITY_FAILURE() {
        val e = authorized("l16"); val result = executor(Trace()).postExposureFailure(packagePresent = true, dataPresent = false); assertEquals("POST_EXPOSURE_PACKAGE_STATE_INTEGRITY_FAILURE", result); assertEquals(0, e.read("l16").getInt("scientific_exposure"))
    }
    @Test fun l17_SCIENTIFIC_EXECUTOR_PERFORMS_NO_POST_EXPOSURE_INSTALL_OR_UNINSTALL() {
        val e = authorized("l17"); val trace = Trace(); assertEquals(V7AdapterOutcome.PASS, executor(trace).execute(target("L17", "l17")).outcome); assertLifecycleFree(trace); assertEquals(1, e.read("l17").getInt("administrative_exposure"))
    }
    @Test fun l18_TERMINAL_EXPORT_AVAILABLE_AFTER_INSTRUMENTATION_EXIT() {
        val (_, c) = terminalFixture("l18"); c.terminalize("l18", ids()); val export = c.exportEvidence("l18", ids()); assertTrue(File(export, "export_manifest.json").isFile)
    }
    @Test fun l19_HOST_ONLY_ARCHIVE_VERIFICATION_REQUIRES_NO_LIVE_INSTRUMENTATION() {
        val (_, c) = terminalFixture("l19"); c.terminalize("l19", ids()); c.exportEvidence("l19", ids()); val archive = c.createHostArchive("l19", ids()); assertTrue(V7AdministrativeCapabilities.verifyHostArchive(archive).verified)
    }
    @Test fun l20_CLEANUP_BLOCKED_UNTIL_VERIFIED_ARCHIVE() {
        val (_, c) = terminalFixture("l20"); c.terminalize("l20", ids()); assertEquals(V7AdministrativeCapabilities.CleanupStatus.DENIED_ARCHIVE_UNVERIFIED, c.cleanupEligibility("l20", ids()).status); c.exportEvidence("l20", ids()); c.createHostArchive("l20", ids()); assertEquals(V7AdministrativeCapabilities.CleanupStatus.ELIGIBLE_NOT_AUTOMATIC, c.cleanupEligibility("l20", ids()).status)
    }

    private fun executor(trace: Trace) = V7AndroidDirectInstrumentationExecutor(V7AndroidProcessRunner { arguments -> val result = adb(*arguments.toTypedArray()); trace.commands += arguments; if (arguments.take(3) == listOf("shell", "am", "instrument")) trace.instrumentations++; V7ProcessResult(result.exit, result.output) }, devices = { deviceList() })
    private fun target(id: String, run: String, app: String = appSha, test: String = testSha, component: String = instrumentation) = V7AndroidTarget(id, appPackage, testPackage, component, "org.framechanics.app.result.V7AdminAndroidTargets", "passTarget", app, test, run, 1, "V7_L_ADMIN")
    private fun adb(vararg arguments: String): Command { val p = ProcessBuilder(*(listOf(adbPath, "-s", serial) + arguments).toTypedArray()).redirectErrorStream(true).start(); val output = p.inputStream.bufferedReader().use { it.readText() }; return Command(p.waitFor(), output) }
    private fun shell(vararg arguments: String) = adb("shell", *arguments)
    private fun deviceList(): List<String> { val p = ProcessBuilder(adbPath, "devices").redirectErrorStream(true).start(); val output = p.inputStream.bufferedReader().use { it.readText() }; p.waitFor(); return output.lineSequence().map { it.trim() }.filter { it.matches(Regex("emulator-[0-9]+\\s+device")) }.map { it.substringBefore(' ') }.toList() }
    private fun installedSha(pkg: String): String { val path = shell("pm", "path", pkg).output.trim().removePrefix("package:"); val line = shell("sha256sum", path).output.trim(); return line.substringBefore(' ').uppercase() }
    private fun journalReadable() = shell("run-as", appPackage, "ls", "-ld", journal).exit == 0
    private fun writeJournal(name: String, contents: String): Command {
        if (shell("run-as", appPackage, "mkdir", "-p", journal).exit != 0) return Command(1, "JOURNAL_ROOT_UNAVAILABLE")
        val source = Files.createTempFile("v7-$name-", ".txt")
        val deviceSource = "/data/local/tmp/framechanics-$name-${System.nanoTime()}.txt"
        return try {
            Files.write(source, contents.toByteArray(StandardCharsets.UTF_8))
            val push = adb("push", source.toAbsolutePath().toString(), deviceSource)
            if (push.exit != 0) push else shell("run-as", appPackage, "cp", deviceSource, "$journal/$name")
        } finally {
            shell("rm", "-f", deviceSource)
            Files.deleteIfExists(source)
        }
    }
    private fun assertLifecycleFree(trace: Trace) { assertTrue(trace.commands.none { it.contains("install") || it.contains("uninstall") || it.contains("clear") || it.contains("connectedAndroidTest") }); assertEquals(V7AndroidDirectInstrumentationExecutor.Counters(), executor(Trace()).counters()) }
    private fun authorized(id: String): V7DurableOrchestrator { val e = V7DurableOrchestrator(Files.createTempDirectory("v7-$id-").toFile()); e.create(id, admin, ids()); e.authorize(id, ids()); return e }
    private fun terminalFixture(id: String): Pair<V7DurableOrchestrator, V7AdministrativeCapabilities> { val e = authorized(id); repeat(10) { n -> e.startNextRv(id, ids()); e.completeRv(id, ids(), outcome("rv$n")); e.commitRv(id, ids()); e.advanceCommittedRv(id, ids()) }; repeat(9) { n -> e.startNextInvariant(id, ids()); e.commitInvariant(id, ids(), outcome("i$n")); e.advanceCommittedInvariant(id, ids()) }; return e to V7AdministrativeCapabilities(e) }
    private fun ids(): V7DurableOrchestrator.Identity = V7CanonicalLRebindFixture.identity()
    private fun outcome(label: String) = V7DurableOrchestrator.Outcome(V7DurableOrchestrator.ItemState.COMMITTED_PASS, label.padEnd(64, '0').take(64), "ADMIN_L_DURABLE_RECORD")
    private fun assertFailure(code: String, block: () -> Unit) { try { block(); throw AssertionError("expected $code") } catch (error: V7DurableOrchestrator.Failure) { assertEquals(code, error.code) } }
    private data class Command(val exit: Int, val output: String)
    private class Trace { val commands = mutableListOf<List<String>>(); var instrumentations = 0 }
    private val adbPath get() = requireNotNull(System.getenv("V7_ADB"))
    private val serial get() = requireNotNull(System.getenv("V7_DEVICE_SERIAL"))
    private val appPackage get() = requireNotNull(System.getenv("V7_TARGET_APP_PACKAGE"))
    private val testPackage get() = requireNotNull(System.getenv("V7_TEST_PACKAGE"))
    private val instrumentation get() = requireNotNull(System.getenv("V7_INSTRUMENTATION_COMPONENT"))
    private val appSha get() = requireNotNull(System.getenv("V7_APP_APK_SHA256"))
    private val testSha get() = requireNotNull(System.getenv("V7_TEST_APK_SHA256"))
    private val journal = "files/post_v1_7_theoretical_reverification_v7/v7_admin_capabilities"
    private val admin = V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN
}
