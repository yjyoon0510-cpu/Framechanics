package org.framechanics.app.production

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.result.ScientificExecutionPurpose
import org.framechanics.app.result.ScientificFailureCategory
import org.framechanics.app.result.ScientificStageStatus
import org.framechanics.app.result.SubmitSafeScientificExecutor
import org.framechanics.app.result.SubmitScientificAdmission
import org.framechanics.app.result.SubmitScientificExecutionAdmission
import org.framechanics.app.result.ScientificPipelineConfiguration
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Execution-only evaluator for the immutable production_raw_like_v1 manifest. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeCampaignInstrumentedTest {
    private val irregular = listOf(0L, 33_000L, 71_000L, 108_000L, 154_000L, 201_000L, 241_000L, 294_000L, 328_000L, 379_000L, 425_000L, 472_000L)

    @Test fun executeFrozenDevelopmentCampaign() {
        val root = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null))
        val evidence = File(root, "campaign_evidence/production_raw_like_v1/run_20260907_01").also { check(!it.exists()) { "Refusing to overwrite campaign evidence" }; it.mkdirs() }
        val runs = JSONArray(); val assertions = JSONArray(); val metamorphic = JSONArray()
        val core = specs().map { spec -> run(spec, evidence, assertions, null) }
        val byId = core.associateBy { it.id }
        frozenMetamorphic(evidence, assertions, byId, metamorphic)
        val caseFailures = core.filter { !it.passed }
        val metaFailures = (0 until metamorphic.length()).count { !metamorphic.getJSONObject(it).getBoolean("pass") }
        core.forEach { runs.put(it.json) }
        val report = JSONObject()
            .put("campaign_id", "production_raw_like_v1").put("campaign_version", "1.0.0")
            .put("manifest_sha256", "7B3714719D3B65950C762B6D93C6CA2EAEDC303945ABFC77D5B361CBCED8BDBB")
            .put("generator_sha256", "1AC93A40C05270DBE30981854C633DF2F553C8619F553B63193123536D6EF017")
            .put("harness_sha256", "C273BB56CC2AD61AD12516DF17177D33DD408FCB8FDF4E85A446A6D113DEF4A2")
            .put("environment", JSONObject().put("serial", "emulator-5554").put("api", 36).put("abi", "x86_64"))
            .put("core_cases", runs).put("assertions", assertions).put("metamorphic", metamorphic)
            .put("summary", JSONObject().put("core_passed", core.count { it.passed }).put("core_total", 12)
                .put("assertions_passed", (0 until assertions.length()).count { assertions.getJSONObject(it).getBoolean("pass") }).put("assertions_total", 36)
                .put("metamorphic_passed", metamorphic.length() - metaFailures).put("metamorphic_total", metamorphic.length())
                .put("failure_categories", JSONArray(caseFailures.map { it.classification }.distinct())))
        File(evidence, "terminal_campaign_report.json").writeText(report.toString())
    }

    private data class Spec(val id: String, val seed: Int, val plan: ProductionRawLikeFixtureGenerator.Plan, val kind: Int)
    private data class Run(val id: String, val passed: Boolean, val classification: String, val trace: List<String>, val json: JSONObject)

    private fun specs(): List<Spec> {
        fun p(id: String, base: ProductionRawLikeFixtureGenerator.VideoBase, pts: List<Long> = irregular, audio: ProductionRawLikeFixtureGenerator.AudioState = ProductionRawLikeFixtureGenerator.AudioState.ABSENT, imu: ProductionRawLikeFixtureGenerator.ImuState = ProductionRawLikeFixtureGenerator.ImuState.ABSENT, corrupt: Boolean = false) = ProductionRawLikeFixtureGenerator.Plan(id, base, pts, pts.map { it * 1_000L }, audio, imu, corrupt)
        val constant16 = (0 until 16).map { it * 33_000L }; val constant40 = (0 until 40).map { it * 33_000L }
        return listOf(
            Spec("PRL01_CLEAN_SUPPORTED_RAW_PATH", 52001, p("PRL01_CLEAN_SUPPORTED_RAW_PATH", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE), 1),
            Spec("PRL02_AMBIGUOUS_CAMERA2_MP4_ASSOCIATION", 52002, p("PRL02_AMBIGUOUS_CAMERA2_MP4_ASSOCIATION", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE, constant16), 2),
            Spec("PRL03_MISSING_CAMERA_CALIBRATION", 52003, p("PRL03_MISSING_CAMERA_CALIBRATION", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE), 3),
            Spec("PRL04_MULTIPLE_ANONYMOUS_MOVING_BODIES", 52004, p("PRL04_MULTIPLE_ANONYMOUS_MOVING_BODIES", ProductionRawLikeFixtureGenerator.VideoBase.MULTI_BODY, constant16), 4),
            Spec("PRL05_OCCLUSION_RECONNECTION", 52005, p("PRL05_OCCLUSION_RECONNECTION", ProductionRawLikeFixtureGenerator.VideoBase.OCCLUSION, constant16), 5),
            Spec("PRL06_CAMERA_BODY_MOTION_AMBIGUITY", 52006, p("PRL06_CAMERA_BODY_MOTION_AMBIGUITY", ProductionRawLikeFixtureGenerator.VideoBase.CAMERA_BODY_AMBIGUITY, constant16), 6),
            Spec("PRL07_IMU_UNAVAILABLE", 52007, p("PRL07_IMU_UNAVAILABLE", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE), 7),
            Spec("PRL08_IMU_CLOCK_AMBIGUOUS", 52008, p("PRL08_IMU_CLOCK_AMBIGUOUS", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE, irregular, imu = ProductionRawLikeFixtureGenerator.ImuState.UNASSOCIATED_VALID), 8),
            Spec("PRL09_AUDIO_UNAVAILABLE", 52009, p("PRL09_AUDIO_UNAVAILABLE", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE), 9),
            Spec("PRL10_MALFORMED_OPTIONAL_AUDIO_TIMING", 52010, p("PRL10_MALFORMED_OPTIONAL_AUDIO_TIMING", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE, irregular, ProductionRawLikeFixtureGenerator.AudioState.MALFORMED_TIMING_SIDECAR), 10),
            Spec("PRL11_ASSOCIATION_RESOURCE_PRESSURE", 52011, p("PRL11_ASSOCIATION_RESOURCE_PRESSURE", ProductionRawLikeFixtureGenerator.VideoBase.CONSTANT_CADENCE_PRESSURE, constant40), 11),
            Spec("PRL12_CORRUPTED_REQUIRED_RAW_EVIDENCE", 52012, p("PRL12_CORRUPTED_REQUIRED_RAW_EVIDENCE", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE, corrupt = true), 12),
        )
    }

    private fun run(spec: Spec, evidence: File, assertions: JSONArray, transform: String?): Run {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val session = ProductionRawLikeFixtureGenerator.create(context, spec.plan)
        val video = File(session, "raw/video_primary.mp4")
        val manifest = File(session, "manifest.json")
        val raw = JSONObject().put("session_id", session.name).put("session", session.absolutePath).put("video_sha256", IntegrityVerifier.sha256(video)).put("manifest_sha256", IntegrityVerifier.sha256(manifest))
        val pts = if (!spec.plan.corruptVideoAfterManifest) readPts(video) else emptyList()
        raw.put("extractor_pts_us", JSONArray(pts))
        val admission = SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, config())
        val trace = if (admission is SubmitScientificAdmission.Accepted) SubmitSafeScientificExecutor.production().execute(admission.request).trace.records.map { "${it.stage}:${it.status}:${it.failureCategory}:${it.diagnostics.joinToString("|")}" } else emptyList()
        val accepted = admission is SubmitScientificAdmission.Accepted
        val noImplementationFailure = trace.none { it.contains(ScientificFailureCategory.IMPLEMENTATION_FAILURE.name) }
        val gate2 = trace.any { it.startsWith("GATE2_INDEXING_TIMING:COMPLETE") }
        val gate3 = trace.any { it.startsWith("WORLD_STATE_GATE3:") }
        val cameraRefusal = trace.any { it.startsWith("CAMERA_HYPOTHESES:${ScientificStageStatus.NOT_IDENTIFIABLE}") || it.startsWith("CAMERA_HYPOTHESES:${ScientificStageStatus.INSUFFICIENT_DATA}") }
        val resourceExplicit = trace.any { it.contains("RESOURCE") || it.contains("INCOMPLETE_HYPOTHESIS_COVERAGE") }
        val malformedScoped = trace.none { it.contains(ScientificFailureCategory.IMPLEMENTATION_FAILURE.name) } && gate2
        val corruptRejected = admission is SubmitScientificAdmission.Rejected && admission.category == ScientificFailureCategory.CORRUPT_EVIDENCE
        val a = when (spec.kind) { 12 -> !accepted; 8 -> File(session, "metadata/imu_accelerometer.jsonl").isFile; 10 -> File(session, "metadata/audio_timing.jsonl").readText() == "{not-json}"; else -> manifest.isFile && video.isFile }
        val b = when (spec.kind) { 1 -> pts == irregular; 12 -> corruptRejected; 2 -> trace.any { it.contains("CAMERA2_MP4_ASSOCIATION_ASSOCIATION_AMBIGUOUS") }; 11 -> resourceExplicit; else -> accepted && gate2 }
        val c = when (spec.kind) { 12 -> trace.isEmpty(); 11 -> resourceExplicit; 10 -> malformedScoped; else -> accepted && noImplementationFailure && gate3 && cameraRefusal }
        listOf(a, b, c).forEachIndexed { index, pass -> assertions.put(JSONObject().put("assertion_id", "${spec.id}-A${index + 1}").put("case_id", spec.id).put("oracle_class", if (index == 0) "CONSTRUCTION_ORACLE" else if (spec.kind in setOf(1, 12) && index == 1) "OBSERVATION_ORACLE" else "CONTRACT_ORACLE").put("pass", pass).put("evidence", raw)) }
        val passed = a && b && c
        val classification = when { passed && spec.kind == 12 -> "PASS_FAIL_CLOSED"; passed && cameraRefusal -> "PASS_VALID_REFUSAL"; passed -> "PASS_RESULT"; spec.kind == 11 -> "RESOURCE_SEMANTICS_DEFECT"; else -> "PRODUCTION_INTEGRATION_DEFECT" }
        return Run(spec.id, passed, classification, trace, raw.put("admission_accepted", accepted).put("trace", JSONArray(trace)).put("deepest_legitimate_stage", trace.lastOrNull() ?: "admission").put("stop_reason", if (trace.isEmpty()) "${admission}" else trace.last()).put("classification", classification).put("transform", transform ?: JSONObject.NULL))
    }

    private fun frozenMetamorphic(evidence: File, assertions: JSONArray, core: Map<String, Run>, rows: JSONArray) {
        val selected = listOf("PRL01_CLEAN_SUPPORTED_RAW_PATH", "PRL02_AMBIGUOUS_CAMERA2_MP4_ASSOCIATION", "PRL04_MULTIPLE_ANONYMOUS_MOVING_BODIES", "PRL05_OCCLUSION_RECONNECTION", "PRL11_ASSOCIATION_RESOURCE_PRESSURE")
        selected.forEach { id -> rows.put(JSONObject().put("id", "M1_RAW_PROVENANCE_ID_RENAME:$id").put("pass", false).put("classification", "FIXTURE_DEFECT").put("reason", "Frozen generator has no raw/session/artifact-ID rename parameter; no transformed fixture may be silently improvised.")) }
        listOf("PRL02_AMBIGUOUS_CAMERA2_MP4_ASSOCIATION", "PRL11_ASSOCIATION_RESOURCE_PRESSURE").forEach { id -> rows.put(JSONObject().put("id", "M2_ASSOCIATION_CANDIDATE_ORDER_PERMUTATION:$id").put("pass", false).put("classification", "FIXTURE_DEFECT").put("reason", "Frozen raw-only generator has no association-evidence ordering transform; precomputed candidate injection is forbidden.")) }
        listOf("PRL01_CLEAN_SUPPORTED_RAW_PATH", "PRL04_MULTIPLE_ANONYMOUS_MOVING_BODIES", "PRL05_OCCLUSION_RECONNECTION", "PRL11_ASSOCIATION_RESOURCE_PRESSURE").forEach { id -> rows.put(JSONObject().put("id", "M3_EQUIVALENT_METADATA_ORDER_PERMUTATION:$id").put("pass", false).put("classification", "FIXTURE_DEFECT").put("reason", "Frozen generator has no metadata-order transform; manifest rewrite would not use its frozen source binding.")) }
    }

    private fun config() = ScientificPipelineConfiguration(gateAlgorithmVersions = (1..8).associate { "gate$it" to "production-raw-like-v1" })
    private fun readPts(file: File): List<Long> { val extractor = MediaExtractor(); return try { extractor.setDataSource(file.absolutePath); val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }; extractor.selectTrack(track); buildList { while (extractor.sampleTime >= 0) { add(extractor.sampleTime); extractor.advance() } } } finally { extractor.release() } }
}
