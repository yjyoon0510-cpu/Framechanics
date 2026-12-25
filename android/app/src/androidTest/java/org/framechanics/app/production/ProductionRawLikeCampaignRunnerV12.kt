package org.framechanics.app.production

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.result.ScientificExecutionPurpose
import org.framechanics.app.result.ScientificFailureCategory
import org.framechanics.app.result.ScientificPipelineConfiguration
import org.framechanics.app.result.ScientificStageStatus
import org.framechanics.app.result.SubmitSafeScientificExecutor
import org.framechanics.app.result.SubmitScientificAdmission
import org.framechanics.app.result.SubmitScientificExecutionAdmission
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Android-test-only, manifest-driven executor for the additive v1.2 campaign.
 *
 * This source contains implementation registries only.  The campaign's case order,
 * seeds, fixture specifications, oracle definitions, transforms, and expected
 * scientific properties are loaded from the frozen JSON asset.  It deliberately has
 * no default launch binding and refuses exposure while its manifest is unauthorized.
 */
internal object ProductionRawLikeCampaignRunnerV12 {
    const val ID = "production_raw_like_campaign_runner"
    const val VERSION = "1.0.0"
    const val DEFAULT_MANIFEST_ASSET = "production_raw_like_v1_2.json"
    const val EXECUTION_BINDING_COMPLETE = "EXECUTION_BINDING_COMPLETE"

    data class ExpectedBindings(
        val manifestSha256: String,
        val generatorSha256: String,
        val evaluatorSha256: String,
        val harnessSha256: String,
        val resourceSha256: String,
        val runnerSha256: String,
    )

    data class FixtureSpec(
        val caseId: String,
        val seed: Int,
        val videoBase: ProductionRawLikeFixtureGenerator.VideoBase,
        val presentationTimesUs: List<Long>,
        val cameraTimesNs: List<Long>,
        val audio: ProductionRawLikeFixtureGenerator.AudioState,
        val imu: ProductionRawLikeFixtureGenerator.ImuState,
        val corruptVideoAfterManifest: Boolean,
    ) {
        fun plan() = ProductionRawLikeFixtureGenerator.Plan(
            caseId = caseId,
            videoBase = videoBase,
            presentationTimesUs = presentationTimesUs,
            cameraSensorTimesNanos = cameraTimesNs,
            audioState = audio,
            imuState = imu,
            corruptVideoAfterManifest = corruptVideoAfterManifest,
        )
    }

    data class OracleDefinition(
        val id: String,
        val caseId: String,
        val type: String,
        val implementationId: String,
        val expectedProperty: String,
    )

    data class MetamorphicDefinition(
        val id: String,
        val transformId: String,
        val caseIds: List<String>,
        val expectedProperty: String,
    )

    data class CampaignDefinition(
        val campaignId: String,
        val campaignVersion: String,
        val executionAuthorized: Boolean,
        val heldOutAccessAuthorized: Boolean,
        val physicalValidationAuthorized: Boolean,
        val generatorSha256: String,
        val evaluatorSha256: String,
        val harnessSha256: String,
        val resourceSha256: String,
        val runnerSha256: String,
        val fixtureSpecs: List<FixtureSpec>,
        val oracles: List<OracleDefinition>,
        val metamorphic: List<MetamorphicDefinition>,
    )

    data class Registration(
        val definition: CampaignDefinition,
        val registrationStatus: String,
    )

    data class PreExposureEnvironment(
        val runId: String,
        val serial: String,
        val api: String,
        val abi: String,
        val appApkSha256: String,
        val testApkSha256: String,
    )

    data class PreExposureRecord(
        val schemaVersion: String,
        val campaignId: String,
        val campaignVersion: String,
        val manifestSha256: String,
        val registrationStatus: String,
        val exposureOccurred: Boolean,
        val resumabilityState: String,
        val environment: PreExposureEnvironment,
        val bindings: ExpectedBindings,
    ) {
        fun json() = JSONObject()
            .put("schema_version", schemaVersion)
            .put("campaign_id", campaignId)
            .put("campaign_version", campaignVersion)
            .put("manifest_sha256", manifestSha256)
            .put("registration_status", registrationStatus)
            .put("exposure_occurred", exposureOccurred)
            .put("resumability_state", resumabilityState)
            .put("run_id", environment.runId)
            .put("environment", JSONObject().put("serial", environment.serial).put("api", environment.api).put("abi", environment.abi))
            .put("app_apk_sha256", environment.appApkSha256).put("test_apk_sha256", environment.testApkSha256)
            .put("bindings", JSONObject().put("generator_sha256", bindings.generatorSha256).put("evaluator_sha256", bindings.evaluatorSha256).put("harness_sha256", bindings.harnessSha256).put("resource_sha256", bindings.resourceSha256).put("runner_sha256", bindings.runnerSha256))
    }

    /** Fields compared for M1/M2/M3; source IDs and permitted serialization order are excluded. */
    data class CanonicalScientificResult(
        val admission: String,
        val stageStatuses: List<String>,
        val deepestStage: String,
        val terminalCategory: String,
        val candidateSemantics: String,
        val ambiguityState: String,
        val resourceState: String,
        val identifiabilityState: String,
        val refusalState: String,
    )

    data class Comparison(val pass: Boolean, val difference: String?)

    fun canonicalCompare(base: CanonicalScientificResult, transformed: CanonicalScientificResult): Comparison {
        val invariant = listOf(
            "admission" to (base.admission == transformed.admission),
            "stage_statuses" to (base.stageStatuses == transformed.stageStatuses),
            "deepest_stage" to (base.deepestStage == transformed.deepestStage),
            "terminal_category" to (base.terminalCategory == transformed.terminalCategory),
            "candidate_semantics" to (base.candidateSemantics == transformed.candidateSemantics),
            "ambiguity" to (base.ambiguityState == transformed.ambiguityState),
            "resource" to (base.resourceState == transformed.resourceState),
            "identifiability" to (base.identifiabilityState == transformed.identifiabilityState),
            "refusal" to (base.refusalState == transformed.refusalState),
        )
        return invariant.firstOrNull { !it.second }?.let { Comparison(false, it.first) } ?: Comparison(true, null)
    }

    fun loadAndRegister(context: Context, expected: ExpectedBindings, assetName: String = DEFAULT_MANIFEST_ASSET): Registration {
        // AndroidTest assets are owned by the instrumentation package, while `context`
        // remains the target-app context used later for raw fixture/evidence locations.
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open(assetName).use { it.readBytes() }
        val actualManifestSha = sha256(bytes)
        require(actualManifestSha == expected.manifestSha256) { "MANIFEST_BINDING_MISMATCH" }
        val definition = parse(JSONObject(bytes.decodeToString()))
        require(definition.campaignId == "production_raw_like_v1_2" && definition.campaignVersion == "1.2.0") { "CAMPAIGN_ID_VERSION_MISMATCH" }
        require(definition.generatorSha256 == expected.generatorSha256) { "GENERATOR_BINDING_MISMATCH" }
        require(definition.evaluatorSha256 == expected.evaluatorSha256) { "EVALUATOR_BINDING_MISMATCH" }
        require(definition.harnessSha256 == expected.harnessSha256) { "HARNESS_BINDING_MISMATCH" }
        require(definition.resourceSha256 == expected.resourceSha256) { "RESOURCE_BINDING_MISMATCH" }
        require(definition.runnerSha256 == expected.runnerSha256) { "RUNNER_BINDING_MISMATCH" }
        validateRegistration(definition)
        return Registration(definition, EXECUTION_BINDING_COMPLETE)
    }

    /** This construction intentionally produces no fixture, admission, Submit, or report. */
    fun constructPreExposureRecord(context: Context, expected: ExpectedBindings, environment: PreExposureEnvironment = PreExposureEnvironment("NOT_ASSIGNED_PRE_EXPOSURE_ONLY", "ADMINISTRATIVE_ONLY", "UNAVAILABLE", "UNAVAILABLE", "UNAVAILABLE", "UNAVAILABLE")): PreExposureRecord {
        val registration = loadAndRegister(context, expected)
        require(!registration.definition.executionAuthorized) { "ADMINISTRATIVE_PRE_EXPOSURE_REQUIRES_EXECUTION_GUARD" }
        return PreExposureRecord(
            schemaVersion = "1.0.0",
            campaignId = registration.definition.campaignId,
            campaignVersion = registration.definition.campaignVersion,
            manifestSha256 = expected.manifestSha256,
            registrationStatus = registration.registrationStatus,
            exposureOccurred = false,
            resumabilityState = "NOT_STARTED_NO_EXPOSURE",
            environment = environment,
            bindings = expected,
        )
    }

    /** A future, newly versioned and authorized manifest may call this path; v1.2 cannot. */
    fun executeAuthorized(context: Context, expected: ExpectedBindings, runId: String): JSONObject {
        val registration = loadAndRegister(context, expected)
        require(registration.definition.executionAuthorized) { "EXPOSURE_NOT_AUTHORIZED" }
        require(!registration.definition.heldOutAccessAuthorized && !registration.definition.physicalValidationAuthorized) { "AUTHORIZATION_SCOPE_INVALID" }
        require(runId.matches(Regex("[A-Za-z0-9_.-]+"))) { "INVALID_RUN_ID" }
        val root = requireNotNull(context.getExternalFilesDir(null))
        val evidence = File(root, "campaign_evidence/${registration.definition.campaignId}/$runId")
        check(!evidence.exists()) { "ONE_SHOT_RUN_ID_ALREADY_EXISTS" }
        check(evidence.mkdirs()) { "EVIDENCE_DIRECTORY_CREATION_FAILED" }
        File(evidence, "pre_exposure_record.json").writeText(constructPreExposureRecord(context, expected).json().toString())

        val caseResults = registration.definition.fixtureSpecs.map { spec -> executeCase(context, spec, registration.definition.oracles.filter { it.caseId == spec.caseId }) }
        val byCase = caseResults.associateBy { it.caseId }
        val comparisons = registration.definition.metamorphic.flatMap { row -> row.caseIds.map { caseId ->
            val transformed = executeTransform(context, row, byCase.getValue(caseId).spec)
            val comparison = canonicalCompare(byCase.getValue(caseId).canonical, transformed.canonical)
            JSONObject().put("id", "${row.id}:$caseId").put("case_id", caseId).put("transform", row.transformId)
                .put("expected_property", row.expectedProperty).put("pass", comparison.pass).put("difference", comparison.difference ?: JSONObject.NULL)
        } }
        val report = JSONObject().put("schema_version", "1.0.0").put("campaign_id", registration.definition.campaignId)
            .put("campaign_version", registration.definition.campaignVersion).put("run_id", runId)
            .put("manifest_sha256", expected.manifestSha256).put("exposure_occurred", true)
            .put("cases", JSONArray(caseResults.map { it.json })).put("metamorphic", JSONArray(comparisons))
        File(evidence, "terminal_campaign_report.json").writeText(report.toString())
        return report
    }

    private data class CaseResult(val caseId: String, val spec: FixtureSpec, val canonical: CanonicalScientificResult, val json: JSONObject)

    private fun executeCase(context: Context, spec: FixtureSpec, oracles: List<OracleDefinition>): CaseResult {
        val session = ProductionRawLikeFixtureGenerator.create(context, spec.plan())
        val admission = SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, configuration())
        val traces = if (admission is SubmitScientificAdmission.Accepted) SubmitSafeScientificExecutor.production().execute(admission.request).trace.records else emptyList()
        val traceText = traces.map { "${it.stage}:${it.status}:${it.failureCategory}:${it.diagnostics.joinToString("|")}" }
        val canonical = canonical(admission, traceText)
        val evidence = JSONObject().put("session", session.absolutePath).put("admission", canonical.admission).put("trace", JSONArray(traceText))
        val assertions = JSONArray(oracles.map { oracle -> JSONObject().put("assertion_id", oracle.id).put("case_id", oracle.caseId)
            .put("type", oracle.type).put("expected_property", oracle.expectedProperty).put("pass", evaluateOracle(oracle.implementationId, session, spec, admission, traceText)) })
        return CaseResult(spec.caseId, spec, canonical, JSONObject().put("case_id", spec.caseId).put("seed", spec.seed).put("evidence", evidence).put("assertions", assertions))
    }

    private fun executeTransform(context: Context, row: MetamorphicDefinition, base: FixtureSpec): CaseResult {
        val transform = transformRegistry.getValue(row.transformId)
        val transformedId = "${base.caseId}__${row.id}"
        val session = ProductionRawLikeFixtureGeneratorV11.create(context, ProductionRawLikeFixtureGeneratorV11.Request(transformedId, base.plan(), transform))
        val admission = SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, configuration())
        val traces = if (admission is SubmitScientificAdmission.Accepted) SubmitSafeScientificExecutor.production().execute(admission.request).trace.records else emptyList()
        val traceText = traces.map { "${it.stage}:${it.status}:${it.failureCategory}:${it.diagnostics.joinToString("|")}" }
        val canonical = canonical(admission, traceText)
        return CaseResult(transformedId, base, canonical, JSONObject().put("case_id", transformedId))
    }

    private fun canonical(admission: SubmitScientificAdmission, trace: List<String>): CanonicalScientificResult {
        val admissionName = if (admission is SubmitScientificAdmission.Accepted) "ACCEPTED" else "REJECTED_INTEGRITY"
        val stageStatuses = trace.map { it.substringBeforeLast(":") }.sorted()
        val depth = if (admission is SubmitScientificAdmission.Accepted) {
            trace.map { it.substringBefore(':') }.maxByOrNull(::stageRank) ?: "ADMISSION"
        } else "ADMISSION_INTEGRITY"
        fun state(token: String) = if (trace.any { it.contains(token) }) token else "ABSENT"
        return CanonicalScientificResult(admissionName, stageStatuses, depth, state("IMPLEMENTATION_FAILURE"), state("RELATIVE_SCORE_NOT_PROBABILITY"), state("AMBIGUOUS"), state("RESOURCE"), state("NOT_IDENTIFIABLE"), state("INSUFFICIENT_DATA"))
    }

    private fun evaluateOracle(id: String, session: File, spec: FixtureSpec, admission: SubmitScientificAdmission, trace: List<String>): Boolean = when (id) {
        "FINALIZED_REQUIRED_VIDEO_CAMERA" -> File(session, "manifest.json").isFile && File(session, "raw/video_primary.mp4").isFile
        "MP4_PTS_EQUALS_DECLARED" -> !spec.corruptVideoAfterManifest && readPts(File(session, "raw/video_primary.mp4")) == spec.presentationTimesUs
        "IMU_FILE_PRESENT" -> File(session, "metadata/imu_accelerometer.jsonl").isFile
        "MALFORMED_AUDIO_FILE" -> File(session, "metadata/audio_timing.jsonl").readText() == "{not-json}"
        "POST_FINALIZATION_CORRUPTION" -> spec.corruptVideoAfterManifest && IntegrityVerifier.sha256(File(session, "raw/video_primary.mp4")) != org.framechanics.app.contract.ManifestJsonCodec.decode(File(session, "manifest.json").readText()).artifacts.single { it.artifactId == "video" }.sha256
        "CORRUPT_ADMISSION_REJECTED" -> admission is SubmitScientificAdmission.Rejected && admission.category == ScientificFailureCategory.CORRUPT_EVIDENCE
        "NO_PIPELINE_TRACE" -> trace.isEmpty()
        "ADMISSION_GATE2" -> admission is SubmitScientificAdmission.Accepted && trace.any { it.startsWith("GATE2_INDEXING_TIMING:COMPLETE") }
        "VALID_ADMISSION_NO_IMPLEMENTATION_CAMERA_REFUSAL" -> admission is SubmitScientificAdmission.Accepted && trace.none { it.contains("IMPLEMENTATION_FAILURE") } && trace.any { it.startsWith("WORLD_STATE_GATE3:") } && trace.any { it.startsWith("CAMERA_HYPOTHESES:${ScientificStageStatus.NOT_IDENTIFIABLE}") || it.startsWith("CAMERA_HYPOTHESES:${ScientificStageStatus.INSUFFICIENT_DATA}") }
        "ASSOCIATION_AMBIGUITY_EXPLICIT" -> trace.any { it.contains("CAMERA2_MP4_ASSOCIATION_ASSOCIATION_AMBIGUOUS") }
        "RESOURCE_EXPLICIT" -> trace.any { it.contains("RESOURCE") || it.contains("INCOMPLETE_HYPOTHESIS_COVERAGE") }
        "MALFORMED_OPTIONAL_SCOPED" -> trace.none { it.contains("IMPLEMENTATION_FAILURE") } && trace.any { it.startsWith("GATE2_INDEXING_TIMING:COMPLETE") }
        else -> error("UNKNOWN_ORACLE_IMPLEMENTATION:$id")
    }

    private val transformRegistry = mapOf(
        "M1_PROVENANCE_ID_RENAME" to ProductionRawLikeFixtureGeneratorV11.Transform.M1_PROVENANCE_ID_RENAME,
        "M2_ASSOCIATION_METADATA_ORDER" to ProductionRawLikeFixtureGeneratorV11.Transform.M2_ASSOCIATION_METADATA_ORDER,
        "M3_UNORDERED_METADATA_ORDER" to ProductionRawLikeFixtureGeneratorV11.Transform.M3_UNORDERED_METADATA_ORDER,
    )

    private val knownOracleImplementations = setOf("FINALIZED_REQUIRED_VIDEO_CAMERA", "MP4_PTS_EQUALS_DECLARED", "IMU_FILE_PRESENT", "MALFORMED_AUDIO_FILE", "POST_FINALIZATION_CORRUPTION", "CORRUPT_ADMISSION_REJECTED", "NO_PIPELINE_TRACE", "ADMISSION_GATE2", "VALID_ADMISSION_NO_IMPLEMENTATION_CAMERA_REFUSAL", "ASSOCIATION_AMBIGUITY_EXPLICIT", "RESOURCE_EXPLICIT", "MALFORMED_OPTIONAL_SCOPED")

    internal fun validateRegistration(definition: CampaignDefinition) {
        require(definition.fixtureSpecs.size == 12 && definition.fixtureSpecs.map { it.caseId }.distinct().size == 12) { "CASE_REGISTRATION_INCOMPLETE_OR_DUPLICATE" }
        require(definition.fixtureSpecs.map { it.seed } == (52001..52012).toList()) { "CASE_ORDER_OR_SEED_MISMATCH" }
        require(definition.oracles.size == 36 && definition.oracles.map { it.id }.distinct().size == 36) { "ORACLE_REGISTRATION_INCOMPLETE_OR_DUPLICATE" }
        require(definition.oracles.all { it.caseId in definition.fixtureSpecs.map { spec -> spec.caseId } && it.implementationId in knownOracleImplementations }) { "ORACLE_REGISTRY_UNKNOWN_OR_MISSING" }
        require(definition.fixtureSpecs.all { spec -> definition.oracles.count { it.caseId == spec.caseId } == 3 }) { "CASE_ORACLE_CARDINALITY_MISMATCH" }
        require(definition.metamorphic.size == 3 && definition.metamorphic.sumOf { it.caseIds.size } == 11) { "METAMORPHIC_REGISTRATION_INCOMPLETE" }
        require(definition.metamorphic.all { row -> row.transformId in transformRegistry && row.caseIds.all { it in definition.fixtureSpecs.map { spec -> spec.caseId } } }) { "TRANSFORM_REGISTRY_UNKNOWN_OR_MISSING" }
    }

    private fun parse(json: JSONObject): CampaignDefinition {
        val binding = json.getJSONObject("execution_runner_binding")
        fun <T> JSONArray.values(mapper: (JSONObject) -> T) = (0 until length()).map { mapper(getJSONObject(it)) }
        val specs = json.getJSONArray("executable_cases").values { value ->
            val fixture = value.getJSONObject("fixture")
            FixtureSpec(value.getString("case_id"), value.getInt("seed"), ProductionRawLikeFixtureGenerator.VideoBase.valueOf(fixture.getString("video_base")), fixture.getJSONArray("presentation_times_us").let { array -> (0 until array.length()).map { array.getLong(it) } }, fixture.getJSONArray("camera_times_ns").let { array -> (0 until array.length()).map { array.getLong(it) } }, ProductionRawLikeFixtureGenerator.AudioState.valueOf(fixture.getString("audio")), ProductionRawLikeFixtureGenerator.ImuState.valueOf(fixture.getString("imu")), fixture.getBoolean("corrupt_video_after_manifest"))
        }
        val oracles = json.getJSONArray("oracle_assertions").values { value -> OracleDefinition(value.getString("id"), value.getString("case_id"), value.getString("type"), value.getString("implementation_id"), value.getString("expected_property")) }
        val metamorphic = json.getJSONArray("metamorphic_matrix").values { value -> MetamorphicDefinition(value.getString("id"), value.getString("transform"), value.getJSONArray("cases").let { array -> (0 until array.length()).map { array.getString(it) } }, value.getString("expected")) }
        return CampaignDefinition(json.getString("campaign_id"), json.getString("campaign_version"), json.getBoolean("execution_authorized"), json.getBoolean("held_out_access_authorized"), json.getBoolean("physical_validation_authorized"), json.getJSONObject("fixture_freeze_strategy").getString("generator_source_sha256"), json.getJSONObject("evaluator").getString("source_sha256"), json.getJSONObject("production_harness").getString("source_sha256"), json.getJSONObject("production_resource_binding").getString("source_tree_sha256"), binding.getString("runner_source_sha256"), specs, oracles, metamorphic)
    }

    private fun configuration() = ScientificPipelineConfiguration(gateAlgorithmVersions = (1..8).associate { "gate$it" to "production-raw-like-v1_2" })
    // AndroidTest cannot depend on the JVM-test source set containing V11.  This is the
    // source-bound, behavior-identical lifecycle ranking specified by that frozen evaluator.
    private fun stageRank(stage: String): Int = listOf("GATE1_ADMISSION", "GATE2_INDEXING_TIMING", "CAMERA_HYPOTHESES", "WORLD_STATE_GATE3", "GATE4_EVENT_CAUSE", "GATE5_MECHANICS", "GATE6_ACOUSTICS", "AUDIOVISUAL_ASSOCIATION", "MODAL_VIBRATION", "GATE7_GLOBAL", "GATE8_MASS_MATERIAL", "CONSISTENCY_AUDIT", "DERIVED_PERSISTENCE", "RESULT_COORDINATOR").indexOf(stage) + 1
    private fun readPts(file: File): List<Long> { val extractor = MediaExtractor(); return try { extractor.setDataSource(file.absolutePath); val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }; extractor.selectTrack(track); buildList { while (extractor.sampleTime >= 0) { add(extractor.sampleTime); extractor.advance() } } } finally { extractor.release() } }
    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
}
