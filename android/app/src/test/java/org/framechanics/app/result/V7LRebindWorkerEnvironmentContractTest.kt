package org.framechanics.app.result

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** LE01-LE05: explicit, test-worker-only environment contract controls for L12-L20. */
class V7LRebindWorkerEnvironmentContractTest {
    @Test fun le01_L_REBIND_WORKER_EXPOSES_EXACT_ACCEPTED_V7_INSTRUMENTATION() {
        assertEquals(component, V7LRebindWorkerEnvironment.instrumentation())
    }

    @Test fun le02_MISSING_V7_INSTRUMENTATION_STILL_FAILS_CLOSED() {
        var failed = false
        try { V7LRebindWorkerEnvironment.instrumentation(emptyMap()) } catch (_: IllegalArgumentException) { failed = true }
        assertTrue(failed)
    }

    @Test fun le03_WRONG_V7_INSTRUMENTATION_STILL_FAILS_CLOSED() {
        val result = executor().precheck(target(component = "org.framechanics.app.test/androidx.test.runner.WrongRunner"))
        assertFalse(result.passed); assertEquals("INSTRUMENTATION_COMPONENT_NOT_REGISTERED", result.diagnostic)
    }

    @Test fun le04_CORRECT_V7_INSTRUMENTATION_REACHES_ACCEPTED_ANDROID_EXECUTOR_PRECHECK() {
        val result = executor().precheck(target())
        assertTrue(result.passed); assertEquals("PACKAGE_IDENTITY_PRECHECK_PASS", result.diagnostic)
    }

    @Test fun le05_ENVIRONMENT_REPAIR_DOES_NOT_INSTALL_UNINSTALL_OR_CLEAR_PACKAGES() {
        val trace = mutableListOf<List<String>>(); val executor = executor(trace)
        assertTrue(executor.precheck(target()).passed)
        assertTrue(trace.none { command -> command.any { it.contains("install") || it.contains("uninstall") || it.contains("clear") } })
        assertEquals(V7AndroidDirectInstrumentationExecutor.Counters(), executor.counters())
    }

    private fun executor(trace: MutableList<List<String>> = mutableListOf()) = V7AndroidDirectInstrumentationExecutor(
        runner = V7AndroidProcessRunner { arguments -> trace += arguments; runAdb(arguments) },
        devices = { deviceList() },
    )

    private fun target(component: String = V7LRebindWorkerEnvironment.instrumentation()) = V7AndroidTarget(
        targetId = "LE04", appPackage = required("V7_TARGET_APP_PACKAGE"), testPackage = required("V7_TEST_PACKAGE"), component = component,
        testClass = "org.framechanics.app.result.V7AdminAndroidTargets", testMethod = "passTarget",
        appIdentity = required("V7_APP_APK_SHA256"), testIdentity = required("V7_TEST_APK_SHA256"), runId = "le04", attempt = 1, adapterId = "V7_L_ENVIRONMENT_CONTROL",
    )

    private fun runAdb(arguments: List<String>): V7ProcessResult {
        val process = ProcessBuilder(*(listOf(required("V7_ADB"), "-s", required("V7_DEVICE_SERIAL")) + arguments).toTypedArray()).redirectErrorStream(true).start()
        return V7ProcessResult(process.waitFor(), process.inputStream.bufferedReader().use { it.readText() })
    }

    private fun deviceList(): List<String> {
        val process = ProcessBuilder(required("V7_ADB"), "devices").redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }; process.waitFor()
        return output.lineSequence().map { it.trim() }.filter { it.matches(Regex("emulator-[0-9]+\\s+device")) }.map { it.substringBefore(' ') }.toList()
    }

    private fun required(name: String) = requireNotNull(System.getenv(name)) { "$name is required" }

    private companion object {
        const val component = "org.framechanics.app.test/androidx.test.runner.AndroidJUnitRunner"
    }
}
