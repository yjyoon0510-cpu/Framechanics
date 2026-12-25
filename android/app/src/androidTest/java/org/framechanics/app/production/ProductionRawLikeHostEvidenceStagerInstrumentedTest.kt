package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Dummy-only proof for the administrative device half of host evidence export. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeHostEvidenceStagerInstrumentedTest {
    // Target-private internal storage is used because this emulator's test
    // package does not provision a writable Context cache/files directory.
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val stagingRoot get() = File(context.filesDir, "host_evidence_staging")

    @Test fun stagesDummyBundleWithExactPrimaryBytes() = withDummy("dummy_stage_exact") { dummy ->
        val staged = ProductionRawLikeHostEvidenceStager(stagingRoot).stage(dummy.request)
        assertArrayEquals(dummy.stateBytes, File(staged.directory, "primary/run_state.json").readBytes())
        assertArrayEquals(dummy.reportBytes, File(staged.directory, "primary/terminal_campaign_report.json").readBytes())
        assertEquals(ProductionRawLikeHostEvidenceContract.sha256(dummy.stateBytes), ProductionRawLikeHostEvidenceContract.sha256(File(staged.directory, "primary/run_state.json").readBytes()))
        assertEquals(ProductionRawLikeHostEvidenceContract.sha256(dummy.reportBytes), ProductionRawLikeHostEvidenceContract.sha256(File(staged.directory, "primary/terminal_campaign_report.json").readBytes()))
        assertEquals(ProductionRawLikeHostEvidenceContract.EVIDENCE_MANIFEST_SCHEMA, JSONObject(staged.evidenceManifest.readText()).getString("schema_version"))
    }

    @Test fun missingPrimaryRunStateFailsClosed() = withDummy("dummy_missing_state") { dummy ->
        assertTrue(dummy.stateFile.delete())
        expect("RUN_STATE_MISSING") { ProductionRawLikeHostEvidenceStager(stagingRoot).stage(dummy.request) }
    }

    @Test fun missingTerminalReportFailsClosed() = withDummy("dummy_missing_report") { dummy ->
        assertTrue(File(dummy.request.authoritativeRunDirectory, "reports/terminal_campaign_report.json").delete())
        expect("TERMINAL_REPORT_MISSING") { ProductionRawLikeHostEvidenceStager(stagingRoot).stage(dummy.request) }
    }

    @Test fun frozenManifestDigestMismatchFailsClosed() = withDummy("dummy_manifest_mismatch") { dummy ->
        expect("FROZEN_MANIFEST_DIGEST_MISMATCH") { ProductionRawLikeHostEvidenceStager(stagingRoot).stage(dummy.request.copy(frozenManifestSha256 = "0".repeat(64))) }
    }

    @Test fun bindingSummaryMismatchFailsClosed() = withDummy("dummy_binding_mismatch") { dummy ->
        val wrong = ProductionRawLikeHostEvidenceContract.sourceBindingSummaryBytes("wrong", dummy.identity.campaignVersion, dummy.manifestSha, "registry-dummy", listOf("dummy.kt" to "A".repeat(64)), ProductionRawLikeCampaignRunStore.SCHEMA_VERSION, ProductionRawLikeTerminalReportLocator.TERMINAL_REPORT_SCHEMA, "dummy-harness", "dummy-resource", "NUMERIC_CAMERA_COVARIANCE_NOT_ADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE")
        expect("SOURCE_BINDING_SUMMARY_IDENTITY_MISMATCH") { ProductionRawLikeHostEvidenceStager(stagingRoot).stage(dummy.request.copy(sourceBindingSummary = wrong)) }
    }

    @Test fun stagedTamperAndWrongIdentityFailClosed() = withDummy("dummy_staged_tamper") { dummy ->
        val stager = ProductionRawLikeHostEvidenceStager(stagingRoot)
        val staged = stager.stage(dummy.request)
        File(staged.directory, "primary/terminal_campaign_report.json").writeBytes("tampered test-only bytes".toByteArray())
        expect("STAGED_ARTIFACT_DIGEST_MISMATCH") { stager.verifyStaged(staged.directory, dummy.identity) }
    }

    @Test fun wrongRunAndCampaignIdentityFailClosed() = withDummy("dummy_identity") { dummy ->
        val stager = ProductionRawLikeHostEvidenceStager(stagingRoot)
        val staged = stager.stage(dummy.request)
        expect("STAGED_RUN_ID_MISMATCH") { stager.verifyStaged(staged.directory, dummy.identity.copy(runId = "other-run")) }
        expect("STAGED_CAMPAIGN_IDENTITY_MISMATCH") { stager.verifyStaged(staged.directory, dummy.identity.copy(campaignId = "other-campaign")) }
    }

    /** Target this method before the host exporter; it creates only dummy cache/test-package files. */
    @Test fun stageDummyBundleForActualHostExporter() {
        val runId = "dummy_host_export_20260909_v2"
        deleteDummy(runId)
        val dummy = createDummy(runId)
        val staged = ProductionRawLikeHostEvidenceStager(stagingRoot).stage(dummy.request)
        assertTrue(staged.evidenceManifest.isFile)
        assertEquals(ProductionRawLikeHostEvidenceContract.STATUS_DEVICE_EXPORT_STAGED, JSONObject(staged.evidenceManifest.readText()).getString("export_status"))
    }

    private data class Dummy(
        val request: ProductionRawLikeHostEvidenceStager.Request,
        val identity: ProductionRawLikeTerminalReportLocator.Identity,
        val stateFile: File,
        val stateBytes: ByteArray,
        val reportBytes: ByteArray,
        val manifestSha: String,
    )

    private fun withDummy(runId: String, block: (Dummy) -> Unit) {
        deleteDummy(runId)
        try { block(createDummy(runId)) } finally { deleteDummy(runId) }
    }

    private fun createDummy(runId: String): Dummy {
        val cache = context.cacheDir
        if (!cache.isDirectory && !cache.mkdirs()) throw AssertionError("Cannot create test cache directory")
        val root = File(cache, "host_evidence_dummy_$runId")
        if (!root.isDirectory && !root.mkdirs()) throw AssertionError("Cannot create dummy root")
        val identity = ProductionRawLikeTerminalReportLocator.Identity("dummy_campaign", "0.test", runId)
        val reportBytes = "{\n  \"run_id\" : \"$runId\", \"schema_version\":\"production_raw_like_terminal_report_v2\", \"campaign_id\":\"dummy_campaign\", \"campaign_version\":\"0.test\", \"distinctive\":\" report bytes must not be normalized \"\n}\n".toByteArray()
        val report = File(root, "reports/terminal_campaign_report.json")
        if (!report.parentFile!!.isDirectory && !report.parentFile!!.mkdirs()) throw AssertionError("Cannot create dummy report directory")
        report.writeBytes(reportBytes)
        val reportSha = ProductionRawLikeHostEvidenceContract.sha256(reportBytes)
        val stateBytes = "{ \"terminal_report_sha256\" : \"$reportSha\", \"run_id\" : \"$runId\", \"metamorphic\": [ ], \"schema_version\" : \"production_raw_like_run_state_v2\", \"terminal_report_path\" : \"reports/terminal_campaign_report.json\", \"lifecycle\" : \"TERMINAL\", \"campaign_version\" : \"0.test\", \"campaign_id\" : \"dummy_campaign\" }\n".toByteArray()
        val state = File(root, ProductionRawLikeHostEvidenceStager.AUTHORITATIVE_RUN_STATE_FILE).also { it.writeBytes(stateBytes) }
        val frozen = File(root, "dummy_frozen_manifest.json").also { it.writeBytes("{ \"intentionally\" : \"raw frozen dummy bytes\", \"order\" : [3,1,2] }\n".toByteArray()) }
        val manifestSha = ProductionRawLikeHostEvidenceContract.sha256(frozen.readBytes())
        val binding = ProductionRawLikeHostEvidenceContract.sourceBindingSummaryBytes(identity.campaignId, identity.campaignVersion, manifestSha, "registry-dummy", listOf("dummy/stager.kt" to "A".repeat(64)), ProductionRawLikeCampaignRunStore.SCHEMA_VERSION, ProductionRawLikeTerminalReportLocator.TERMINAL_REPORT_SCHEMA, "dummy-harness-binding", "dummy-resource-binding", "NUMERIC_CAMERA_COVARIANCE_NOT_ADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE")
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val appDigest = ProductionRawLikeHostEvidenceContract.sha256(File(context.applicationInfo.sourceDir).readBytes())
        val testDigest = ProductionRawLikeHostEvidenceContract.sha256(File(testContext.applicationInfo.sourceDir).readBytes())
        val environment = ProductionRawLikeHostEvidenceContract.executionEnvironmentBytes(runId, "emulator-5554", android.os.Build.VERSION.SDK_INT.toString(), android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "UNKNOWN", "${context.packageName}/${packageInfo.versionName ?: "UNKNOWN"}", appDigest, testDigest, identity.campaignId, identity.campaignVersion, "2026-09-09T00:00:00Z")
        return Dummy(ProductionRawLikeHostEvidenceStager.Request(root, identity, frozen, manifestSha, binding, environment), identity, state, stateBytes, reportBytes, manifestSha)
    }

    private fun deleteDummy(runId: String) {
        File(File(stagingRoot, "dummy_campaign"), runId).deleteRecursively()
        File(context.cacheDir, "host_evidence_dummy_$runId").deleteRecursively()
    }

    private fun expect(code: String, block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected $code")
        } catch (failure: ProductionRawLikeHostEvidenceContract.Failure) {
            assertEquals(code, failure.code)
        } catch (failure: ProductionRawLikeTerminalReportLocator.Failure) {
            assertEquals(code, failure.code)
        }
    }
}
