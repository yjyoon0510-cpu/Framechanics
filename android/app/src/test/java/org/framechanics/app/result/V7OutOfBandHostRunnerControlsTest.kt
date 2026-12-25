package org.framechanics.app.result

import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Focused methods intentionally hosted only by the validation plain-JVM runner. */
class V7OutOfBandHostRunnerControlsTest {
    @Test fun hj01_OUT_OF_BAND_RUNNER_IS_NOT_GRADLE_TEST_WORKER() {
        assertEquals("true", System.getProperty("v7.out_of_band_runner"))
        assertFalse(System.getProperties().stringPropertyNames().any { it.contains("gradle", ignoreCase = true) && it.contains("worker", ignoreCase = true) })
    }

    @Test fun hj02_OUT_OF_BAND_RUNNER_DISCOVERS_EXACT_SINGLE_METHOD() {
        assertEquals("org.framechanics.app.result.V7OutOfBandHostRunnerControlsTest#hj02_OUT_OF_BAND_RUNNER_DISCOVERS_EXACT_SINGLE_METHOD", System.getProperty("v7.out_of_band_selected_method"))
    }

    @Test fun hj03_OUT_OF_BAND_RUNNER_EXECUTES_ORDINARY_PASSING_METHOD() = assertTrue(true)

    @Test fun hj05_OUT_OF_BAND_RUNNER_CAN_HOST_V7_JVM_EXECUTOR_WITHOUT_NESTED_GRADLE_CONFLICT() {
        val entry = V7RvRegistryCatalog.adminPass10Binding().entries.first()
        val result = V7JvmExactTargetExecutor(androidRoot()).execute(entry, "hj05", 1)
        assertEquals(V7AdapterOutcome.PASS, result.outcome)
        assertTrue(result.diagnostic.contains("tests=1"))
    }

    @Test fun hj08_OUT_OF_BAND_EVIDENCE_IS_HASH_BOUND_AND_REPRODUCIBLY_PARSEABLE() {
        val report = File(requireNotNull(System.getProperty("v7.out_of_band_reference_report")))
        val sidecar = File(report.path + ".sha256")
        assertTrue(report.isFile)
        assertTrue(sidecar.isFile)
        val parsed = JSONObject(report.readText())
        assertEquals("V7_OUT_OF_BAND_JUNIT_HOST_RUNNER_V1", parsed.getString("schema"))
        assertEquals(1, parsed.getInt("discoveredCount"))
        assertEquals(1, parsed.getInt("executedCount"))
        assertTrue(sidecar.readText().trim().startsWith(sha(report.readText())))
    }

    private fun androidRoot(): File { val current = File(".").canonicalFile; return when { File(current, "gradlew.bat").isFile -> current; current.name == "app" && File(requireNotNull(current.parentFile), "gradlew.bat").isFile -> current.parentFile; else -> error("ANDROID_GRADLE_ROOT_UNAVAILABLE") } }
    private fun sha(value: String) = java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02X".format(it) }
}

class V7OutOfBandHostRunnerFixtures {
    @Test fun ordinaryPassingFixture() = assertTrue(true)
    @Test fun ordinaryAssertionFailureFixture() = assertTrue("intentional harness assertion failure", false)
    @Test fun ambiguousFixtureOne() = assertTrue(true)
    @Test fun ambiguousFixtureTwo() = assertTrue(true)
}
