package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/** Focused, read-only observation of terminal evidence plus pure locator boundary tests. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeTerminalReportLocatorInstrumentedTest {
    private val identity = ProductionRawLikeTerminalReportLocator.Identity("campaign", "1.0", "run")

    @Test fun relativePathResolvesInsideAuthoritativeRunDirectory() = fixture { run ->
        val report = File(run, "terminal_campaign_report.json").also { it.writeText(report(identity).toString()) }
        val observed = observe(run, report.name, identity)
        assertEquals(report.canonicalFile, observed.file)
        assertFalse(observed.persistedPathWasAbsolute)
    }

    @Test fun nestedRelativePathResolvesInsideAuthoritativeRunDirectory() = fixture { run ->
        val report = File(run, "reports/terminal_campaign_report.json").also { it.parentFile!!.mkdirs(); it.writeText(report(identity).toString()) }
        assertEquals(report.canonicalFile, observe(run, "reports/terminal_campaign_report.json", identity).file)
    }

    @Test fun absolutePathIsAcceptedAsExplicitAbsoluteLocation() = fixture { run ->
        val report = File(run.parentFile, "absolute-terminal-report.json").also { it.writeText(report(identity).toString()) }
        val observed = observe(run, report.absolutePath, identity)
        assertEquals(report.canonicalFile, observed.file)
        assertTrue(observed.persistedPathWasAbsolute)
    }

    @Test fun relativeTraversalIsRejectedBeforeFileLookup() = fixture { run ->
        expect("TERMINAL_REPORT_PATH_ESCAPES_RUN_DIRECTORY") {
            ProductionRawLikeTerminalReportLocator.resolve(run, "../terminal_campaign_report.json")
        }
    }

    @Test fun missingReportIsRejected() = fixture { run ->
        expect("TERMINAL_REPORT_MISSING") {
            ProductionRawLikeTerminalReportLocator.observe(run, "absent.json", "00", identity)
        }
    }

    @Test fun digestMismatchIsRejected() = fixture { run ->
        val report = File(run, "terminal_campaign_report.json").also { it.writeText(report(identity).toString()) }
        expect("TERMINAL_REPORT_DIGEST_MISMATCH") {
            ProductionRawLikeTerminalReportLocator.observe(run, report.name, "00", identity)
        }
    }

    @Test fun campaignIdentityMismatchIsRejected() = fixture { run ->
        val mismatched = identity.copy(campaignId = "other")
        val report = File(run, "terminal_campaign_report.json").also { it.writeText(report(mismatched).toString()) }
        expect("TERMINAL_REPORT_CAMPAIGN_IDENTITY_MISMATCH") { observe(run, report.name, identity) }
    }

    @Test fun runIdentityMismatchIsRejected() = fixture { run ->
        val mismatched = identity.copy(runId = "other-run")
        val report = File(run, "terminal_campaign_report.json").also { it.writeText(report(mismatched).toString()) }
        expect("TERMINAL_REPORT_RUN_ID_MISMATCH") { observe(run, report.name, identity) }
    }

    @Test fun observesImmutableV16TerminalEvidenceWithoutCampaignExecution() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val run = File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/production_raw_like_v1_6/run_20260908_01")
        val stateFile = File(run, "run_state.json")
        assertTrue("Immutable v1.6 run state must exist", stateFile.isFile)
        val state = JSONObject(stateFile.readText())
        assertEquals("production_raw_like_run_state_v2", state.getString("schema_version"))
        assertEquals("production_raw_like_v1_6", state.getString("campaign_id"))
        assertEquals("1.6.0", state.getString("campaign_version"))
        assertEquals("run_20260908_01", state.getString("run_id"))
        assertEquals("TERMINAL", state.getString("lifecycle"))
        assertTrue(state.getBoolean("exposure_started"))
        assertTrue(state.isNull("current"))
        assertTrue(state.isNull("terminal_reason"))
        assertEquals(12, state.getJSONArray("core").length())
        assertEquals(36, state.getJSONArray("oracles").length())
        assertEquals(11, state.getJSONArray("metamorphic").length())
        val persistedPath = state.getString("terminal_report_path")
        val persistedDigest = state.getString("terminal_report_sha256")
        assertEquals("terminal_campaign_report.json", persistedPath)
        assertEquals("FF18430E0BA2C60FAE8B820940CF3D794D2EF8B3356E877AB31760E8B66ACDAA", persistedDigest)

        val observed = ProductionRawLikeTerminalReportLocator.observe(
            run,
            persistedPath,
            persistedDigest,
            ProductionRawLikeTerminalReportLocator.Identity("production_raw_like_v1_6", "1.6.0", "run_20260908_01"),
        )
        assertEquals(File(run, persistedPath).canonicalFile, observed.file)
        assertEquals(9_612, observed.bytes.size)
        assertEquals(persistedDigest, observed.sha256)
        val report = observed.report
        assertEquals("production_raw_like_terminal_report_v2", report.getString("schema_version"))
        assertEquals(12, report.getInt("committed_core_count"))
        assertEquals(36, report.getInt("committed_oracle_count"))
        assertEquals(11, report.getInt("committed_metamorphic_count"))
        assertTrue(report.getBoolean("milestone_eligible"))
        assertTrue(report.isNull("first_failure"))
        assertEquals(36, countPassed(report.getJSONArray("oracles")))
        assertEquals(11, countPassed(report.getJSONArray("metamorphic")))
        listOf("FIXTURE_DEFECT", "TEST_ORACLE_DEFECT", "PRODUCTION_INTEGRATION_DEFECT", "SCIENTIFIC_CONTRACT_VIOLATION", "RESOURCE_SEMANTICS_DEFECT", "INFRASTRUCTURE_FAILURE").forEach {
            assertEquals(0, report.getJSONObject("failure_counts").getInt(it))
        }

        val prl11 = core(state, "PRL11_ASSOCIATION_RESOURCE_PRESSURE")
        assertEquals("PASS_VALID_REFUSAL", prl11.getString("classification"))
        val prl11Payload = JSONObject(prl11.getString("payload"))
        val prl11Trace = traceReasons(prl11Payload)
        assertTrue(prl11Trace.any { it.contains("CAMERA2_MP4_ADMISSIBLE_CANDIDATE_COUNT_21") })
        assertTrue(prl11Trace.any { it.contains("CAMERA2_MP4_CANDIDATE_COUNT_8") })
        assertTrue(prl11Trace.any { it.contains("INCOMPLETE_HYPOTHESIS_COVERAGE") })
        assertTrue(prl11Trace.any { it.contains("RETAINED_ALTERNATIVES_NOT_EXHAUSTIVE") })
        assertTrue(prl11Trace.any { it.contains("ASSOCIATION_AMBIGUOUS_RETAINED") })

        val prl12 = core(state, "PRL12_CORRUPTED_REQUIRED_RAW_EVIDENCE")
        assertEquals("PASS_FAIL_CLOSED", prl12.getString("classification"))
        val prl12Payload = JSONObject(prl12.getString("payload"))
        assertTrue(prl12Payload.getJSONObject("plan").getBoolean("corrupt"))
        assertEquals(0, prl12Payload.getJSONArray("traces").length())
        assertEquals("REJECTED_INTEGRITY", prl12Payload.getJSONObject("canonical").getString("admission"))
        assertEquals("ADMISSION_INTEGRITY", prl12Payload.getJSONObject("canonical").getString("deepest"))
    }

    private fun fixture(block: (File) -> Unit) {
        val root = File(requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir), "terminal-report-locator-${System.nanoTime()}")
        val run = File(root, "run"); assertTrue(run.mkdirs())
        try {
            block(run)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun observe(run: File, persistedPath: String, expected: ProductionRawLikeTerminalReportLocator.Identity): ProductionRawLikeTerminalReportLocator.Observation {
        val file = if (File(persistedPath).isAbsolute) File(persistedPath) else File(run, persistedPath)
        return ProductionRawLikeTerminalReportLocator.observe(run, persistedPath, sha256(file.readBytes()), expected)
    }

    private fun report(identity: ProductionRawLikeTerminalReportLocator.Identity) = JSONObject()
        .put("schema_version", "production_raw_like_terminal_report_v2")
        .put("campaign_id", identity.campaignId)
        .put("campaign_version", identity.campaignVersion)
        .put("run_id", identity.runId)

    private fun expect(code: String, block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected $code")
        } catch (failure: ProductionRawLikeTerminalReportLocator.Failure) {
            assertEquals(code, failure.code)
        }
    }

    private fun countPassed(rows: JSONArray) = (0 until rows.length()).count { rows.getJSONObject(it).getBoolean("passed") }
    private fun core(state: JSONObject, id: String) = (0 until state.getJSONArray("core").length()).map { state.getJSONArray("core").getJSONObject(it) }.single { it.getString("id") == id }
    private fun traceReasons(payload: JSONObject) = (0 until payload.getJSONArray("traces").length()).map { payload.getJSONArray("traces").getJSONObject(it).getString("reason") }
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
}
