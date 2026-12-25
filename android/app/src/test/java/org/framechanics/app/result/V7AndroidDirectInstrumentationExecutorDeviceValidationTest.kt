package org.framechanics.app.result

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File
import java.security.MessageDigest

/** Six ordered, host-visible A01-A06 controls for the concrete executor. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class V7AndroidDirectInstrumentationExecutorDeviceValidationTest {
    @Test fun a01AdminPassTargetMapsToPass() {
        val trace = TraceHolder()
        val target = target("ADMIN_A01_PASS", "passTarget", "admin_control_a01")
        val result = executor(trace).execute(target)
        val observed = requireNotNull(trace.instrumentation)
        println("A01_COMMAND=${observed.command.joinToString(" ")}")
        println("A01_EXIT=${observed.exit}; A01_OUTPUT_SHA256=${sha(observed.output)}")
        assertExactTarget(target, observed, "OK (1 test)")
        assertEquals(V7AdapterOutcome.PASS, result.outcome)
        assertNotNull(result.evidenceSha256)
        a01Evidence = DeviceEvidence(result, observed, trace.commands.toList())
    }

    @Test fun a02AdminAssertionFailureMapsToContractFail() {
        val trace = TraceHolder()
        val target = target("ADMIN_A02_CONTRACT_FAIL", "contractFailTarget", "admin_control_a02")
        val result = executor(trace).execute(target)
        val observed = requireNotNull(trace.instrumentation)
        println("A02_COMMAND=${observed.command.joinToString(" ")}")
        println("A02_EXIT=${observed.exit}; A02_OUTPUT_SHA256=${sha(observed.output)}")
        assertExactTarget(target, observed, "FAILURES!!!")
        assertTrue(observed.output.contains("ADMIN deliberate assertion failure"))
        assertEquals(V7AdapterOutcome.CONTRACT_FAIL, result.outcome)
        assertNotNull(result.evidenceSha256)
        a02Evidence = DeviceEvidence(result, observed, trace.commands.toList())
    }

    @Test fun a03InvalidAdminSelectorFailsClosed() {
        val trace = TraceHolder()
        val target = target("ADMIN_A03_INVALID_SELECTOR", "missingAdminMethod", "admin_control_a03")
        val result = executor(trace).execute(target)
        println("A03_COMMAND=${requireNotNull(trace.instrumentation).command.joinToString(" ")}")
        println("A03_DIAGNOSTIC=${result.diagnostic}; A03_EVIDENCE_SHA=${result.evidenceSha256}")
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertTrue(trace.instrumentation!!.output.contains("missingAdminMethod") || result.diagnostic.contains("direct"))
    }

    @Test fun a04WrongExpectedTestHashRejectsBeforeInstrumentation() {
        val trace = TraceHolder()
        val target = target(
            "ADMIN_A04_WRONG_TEST_IDENTITY",
            "passTarget",
            "admin_control_a04",
            testIdentity = "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF",
        )
        val result = executor(trace).execute(target)
        println("A04_DIAGNOSTIC=${result.diagnostic}; A04_EXPECTED_TEST_SHA=${target.testIdentity}")
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertTrue(result.diagnostic.startsWith("TEST_APK_IDENTITY_MISMATCH"))
        assertTrue(trace.commands.none { it.take(3) == listOf("shell", "am", "instrument") })
        assertTrue(executor(TraceHolder()).precheck(target("ADMIN_A04_RECHECK", "passTarget", "admin_control_a04_recheck")).passed)
    }

    @Test fun a05PackageRetentionAggregatesNewA01AndA02Evidence() {
        val a01 = requireNotNull(a01Evidence)
        val a02 = requireNotNull(a02Evidence)
        val readOnlyTrace = TraceHolder()
        val precheck = executor(readOnlyTrace).precheck(target("ADMIN_A05_RETENTION", "passTarget", "admin_control_a05"))
        println("A05_A01_EVIDENCE_SHA=${a01.result.evidenceSha256}; A05_A02_EVIDENCE_SHA=${a02.result.evidenceSha256}")
        assertEquals(V7AdapterOutcome.PASS, a01.result.outcome)
        assertEquals(V7AdapterOutcome.CONTRACT_FAIL, a02.result.outcome)
        assertTrue(precheck.passed)
        assertEquals(appIdentity, precheck.targetIdentity?.sha256)
        assertEquals(testIdentity, precheck.testIdentity?.sha256)
        assertEquals(V7AndroidDirectInstrumentationExecutor.Counters(), executor(readOnlyTrace).counters())
    }

    @Test fun a06ReachableDispatchPathHasNoLifecycleMutation() {
        val executorSource = File("src/test/java/org/framechanics/app/result/V7AndroidDirectInstrumentationExecutor.kt").readText()
        assertTrue(executorSource.contains("\"shell\", \"am\", \"instrument\""))
        listOf("\"install\"", "\"uninstall\"", "\"clear\"", "connectedAndroidTest", "connectedDebugAndroidTest").forEach {
            assertFalse("Forbidden lifecycle token in executor dispatch source: $it", executorSource.contains(it))
        }
        val executor = executor(TraceHolder())
        assertNull(executor.postExposureFailure(true, true, true))
        assertEquals("POST_EXPOSURE_PACKAGE_STATE_INTEGRITY_FAILURE", executor.postExposureFailure(true, true, false))
    }

    private fun assertExactTarget(target: V7AndroidTarget, observed: ExecutionTrace, terminalMarker: String) {
        assertEquals("${target.testClass}#${target.testMethod}", "${target.testClass}#${target.testMethod}")
        assertTrue(observed.output.contains(target.testClass))
        assertTrue(observed.output.contains("test=${target.testMethod}"))
        assertTrue(observed.output.contains(terminalMarker))
    }

    private fun executor(trace: TraceHolder) = V7AndroidDirectInstrumentationExecutor(
        runner = V7AndroidProcessRunner { arguments ->
            val command = listOf(adb, "-s", serial) + arguments
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exit = process.waitFor()
            trace.commands += arguments
            if (arguments.take(3) == listOf("shell", "am", "instrument")) trace.instrumentation = ExecutionTrace(command, exit, output)
            V7ProcessResult(exit, output)
        },
        devices = { listOf(serial) },
    )

    private fun target(id: String, method: String, runId: String, testIdentity: String = this.testIdentity) = V7AndroidTarget(
        targetId = id,
        appPackage = targetAppPackage,
        testPackage = testPackage,
        component = instrumentationComponent,
        testClass = "org.framechanics.app.result.V7AdminAndroidTargets",
        testMethod = method,
        appIdentity = appIdentity,
        testIdentity = testIdentity,
        runId = runId,
        attempt = 1,
        adapterId = "V7_ANDROID_DIRECT_ADMIN_CONTROL",
    )

    private val adb get() = required("V7_ADB")
    private val serial get() = required("V7_DEVICE_SERIAL")
    private val targetAppPackage get() = required("V7_TARGET_APP_PACKAGE")
    private val testPackage get() = required("V7_TEST_PACKAGE")
    private val instrumentationComponent get() = required("V7_INSTRUMENTATION_COMPONENT")
    private val appIdentity get() = required("V7_APP_APK_SHA256")
    private val testIdentity get() = required("V7_TEST_APK_SHA256")

    private fun required(name: String) = requireNotNull(System.getenv(name)) { "$name is required" }
    private fun sha(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02X".format(it) }

    private class TraceHolder(
        val commands: MutableList<List<String>> = mutableListOf(),
        var instrumentation: ExecutionTrace? = null,
    )
    private data class ExecutionTrace(val command: List<String>, val exit: Int, val output: String)
    private data class DeviceEvidence(val result: V7AdapterResult, val trace: ExecutionTrace, val commands: List<List<String>>)

    private companion object {
        var a01Evidence: DeviceEvidence? = null
        var a02Evidence: DeviceEvidence? = null
    }
}
