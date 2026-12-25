package org.framechanics.app.production

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.result.ScientificExecutionPurpose
import org.framechanics.app.result.ScientificFailureCategory
import org.framechanics.app.result.ScientificPipelineConfiguration
import org.framechanics.app.result.ScientificStageId
import org.framechanics.app.result.ScientificStageStatus
import org.framechanics.app.result.SubmitSafeScientificExecutor
import org.framechanics.app.result.SubmitScientificAdmission
import org.framechanics.app.result.SubmitScientificExecutionAdmission
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Android-test-only real callback adapter.  It creates only finalized raw sessions and reaches
 * production exclusively through SubmitScientificExecutionAdmission and SubmitSafeScientificExecutor.
 * This type defines no campaign registration and never starts exposure on construction/resolution.
 */
internal class ProductionRawLikeAndroidExecutionAdapter(private val context: Context) {
    companion object {
        const val EXECUTION_BINDING_COMPLETE = "EXECUTION_BINDING_COMPLETE"
        const val EXECUTION_IMPLEMENTATION_COMPLETE = "EXECUTION_IMPLEMENTATION_COMPLETE"
    }

    data class CaseInput(
        val plan: ProductionRawLikeFixtureGenerator.Plan,
        val constructionFacts: Map<String, String>,
    )
    data class RawTransform(
        val generatorTransform: ProductionRawLikeFixtureGeneratorV11.Transform,
        val permittedNuisanceFields: Set<String> = setOf("provenance", "serialization_order"),
    )
    data class CampaignInput(val case: CaseInput? = null, val transform: RawTransform? = null)
    data class ResourceEvidence(
        val preCapAssociationCandidateCount: Int?,
        val retainedCandidateCount: Int?,
        val coverageStatus: String?,
        val candidateSelectionOccurred: Boolean?,
        val sourceDiagnostics: List<String>,
    )
    data class CanonicalResult(
        val admission: String,
        val deepestStage: String,
        val terminalScientificStatus: String,
        val candidateSemantics: String,
        val relativeScores: String,
        val ambiguity: String,
        val resourceState: String,
        val identifiability: String,
        val refusalScope: String,
        val supportedQuantities: String,
    )
    data class ExecutionEnvelope(
        val plan: ProductionRawLikeFixtureGenerator.Plan,
        val session: File,
        val constructionFacts: Map<String, String>,
        val admission: SubmitScientificAdmission,
        val traces: List<ProductionRawLikeCampaignEvaluatorV11.Trace>,
        val deepest: ProductionRawLikeCampaignEvaluatorV11.Depth,
        val resource: ResourceEvidence,
        val canonical: CanonicalResult,
    )
    sealed interface OracleContract {
        data class Construction(val fact: String, val expected: String) : OracleContract
        data class Observation(val kind: ObservationKind, val expected: String) : OracleContract
        data class Trace(val stage: ScientificStageId, val status: ScientificStageStatus) : OracleContract
        data class Resource(val field: ResourceField, val expected: String) : OracleContract
        data class Canonical(val field: CanonicalField, val expected: String) : OracleContract
        /** Registry-selected capability, not a case-specific expected outcome. */
        data class FrozenImplementation(val implementationId: String, val expectedProperty: String) : OracleContract
    }
    enum class ObservationKind { FINALIZED_MANIFEST, VIDEO_SHA256, VIDEO_PTS, VIDEO_DIMENSIONS, AUDIO_ABSENT }
    enum class ResourceField { PRE_CAP_COUNT, RETAINED_COUNT, COVERAGE_STATUS, CANDIDATE_SELECTION }
    enum class CanonicalField { ADMISSION, DEEPEST_STAGE, TERMINAL_STATUS, CANDIDATE_SEMANTICS, RELATIVE_SCORES, AMBIGUITY, RESOURCE_STATE, IDENTIFIABILITY, REFUSAL_SCOPE, SUPPORTED_QUANTITIES }
    data class Resolution(val binding: String, val implementation: String, val exposureStarted: Boolean)

    fun caseExecutor() = ProductionRawLikeCampaignExecutionCore.CoreCaseExecutor<CampaignInput, OracleContract, ExecutionEnvelope> { registration, _ ->
        val input = requireNotNull(registration.input.case) { "CORE_CASE_INPUT_MISSING" }; val envelope = executeRaw(input.plan, input.constructionFacts)
        val implementationFailure = envelope.traces.any { it.reason.contains(ScientificFailureCategory.IMPLEMENTATION_FAILURE.name) }
        when (envelope.admission) {
            is SubmitScientificAdmission.Rejected -> ProductionRawLikeCampaignExecutionCore.CaseResult(envelope, ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_FAIL_CLOSED, true)
            is SubmitScientificAdmission.Accepted -> when {
                implementationFailure -> ProductionRawLikeCampaignExecutionCore.CaseResult(envelope, ProductionRawLikeCampaignExecutionCore.CaseClassification.FAILURE, false, ScientificFailureCategory.IMPLEMENTATION_FAILURE.name)
                envelope.traces.any { it.status in setOf(ScientificStageStatus.REFUSED, ScientificStageStatus.INSUFFICIENT_DATA, ScientificStageStatus.NOT_IDENTIFIABLE) } -> ProductionRawLikeCampaignExecutionCore.CaseResult(envelope, ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_VALID_REFUSAL, true)
                else -> ProductionRawLikeCampaignExecutionCore.CaseResult(envelope, ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_RESULT, true)
            }
        }
    }

    fun oracleEvaluator() = ProductionRawLikeCampaignExecutionCore.OracleEvaluator<CampaignInput, OracleContract, ExecutionEnvelope> { _, oracle, result, _ ->
        val envelope = result.value
        if (envelope == null) ProductionRawLikeCampaignExecutionCore.OracleVerdict(oracle.id, oracle.oracleClass, false, "INFRASTRUCTURE_FAILURE", "MISSING_EXECUTION_ENVELOPE") else { val passed = evaluate(oracle.contract, envelope); ProductionRawLikeCampaignExecutionCore.OracleVerdict(oracle.id, oracle.oracleClass, passed, if (passed) null else "TEST_ORACLE_DEFECT", oracle.contract.toString()) }
    }

    fun metamorphicExecutor() = ProductionRawLikeCampaignExecutionCore.MetamorphicExecutor<CampaignInput, OracleContract, ExecutionEnvelope> { comparison, base, _ ->
        val baseEnvelope = base.value; val transform = comparison.transform.input.transform
        if (baseEnvelope == null || transform == null) ProductionRawLikeCampaignExecutionCore.CaseResult(null, ProductionRawLikeCampaignExecutionCore.CaseClassification.FAILURE, false, "INFRASTRUCTURE_FAILURE", failure = "MISSING_BASE_OR_TRANSFORM") else { val session = ProductionRawLikeFixtureGeneratorV11.create(context, ProductionRawLikeFixtureGeneratorV11.Request("${comparison.id}__raw", baseEnvelope.plan, transform.generatorTransform)); resultFrom(envelopeFor(session, baseEnvelope.plan, baseEnvelope.constructionFacts)) }
    }

    fun canonicalComparator() = ProductionRawLikeCampaignExecutionCore.CanonicalComparator<CampaignInput, ExecutionEnvelope> { base, transformed, comparison, _ ->
        val a = base.value?.canonical; val b = transformed.value?.canonical
        if (a == null || b == null) ProductionRawLikeCampaignExecutionCore.ComparisonVerdict(comparison.id, false, if (a == null) "base_execution" else "transformed_execution", "INFRASTRUCTURE_FAILURE") else { val differing = listOf(
            "admission" to (a.admission == b.admission), "deepest_stage" to (a.deepestStage == b.deepestStage), "terminal_scientific_status" to (a.terminalScientificStatus == b.terminalScientificStatus),
            "candidate_semantics" to (a.candidateSemantics == b.candidateSemantics), "relative_scores" to (a.relativeScores == b.relativeScores), "ambiguity" to (a.ambiguity == b.ambiguity),
            "resource_state" to (a.resourceState == b.resourceState), "identifiability" to (a.identifiability == b.identifiability), "refusal_scope" to (a.refusalScope == b.refusalScope), "supported_quantities" to (a.supportedQuantities == b.supportedQuantities),
        ).firstOrNull { !it.second }?.first; ProductionRawLikeCampaignExecutionCore.ComparisonVerdict(comparison.id, differing == null, differing, if (differing == null) null else "SCIENTIFIC_CONTRACT_VIOLATION") }
    }

    /** Non-executing binding check: class/method resolution only, no fixture, Submit, or run state. */
    fun dryResolve(): Resolution {
        check(SubmitScientificExecutionAdmission::class.java.methods.any { it.name == "admit" }) { "SUBMIT_ADMISSION_BINDING_MISSING" }
        check(SubmitSafeScientificExecutor.production() != null) { "SUBMIT_EXECUTOR_BINDING_MISSING" }
        check(ProductionRawLikeFixtureGeneratorV11.Transform.entries.size == 3) { "RAW_TRANSFORM_BINDING_INCOMPLETE" }
        check(ProductionRawLikeCampaignEvaluatorV11.VERSION == "1.1.0") { "EVALUATOR_BINDING_MISSING" }
        check(ProductionRawLikeCampaignRunStore.SCHEMA_VERSION == "production_raw_like_run_state_v2") { "RUN_STORE_V2_BINDING_MISSING" }
        check(ProductionRawLikeCampaignTerminalReport.SCHEMA_VERSION == "production_raw_like_terminal_report_v2") { "TERMINAL_REPORT_V2_BINDING_MISSING" }
        check(caseExecutor() != null && oracleEvaluator() != null && metamorphicExecutor() != null && canonicalComparator() != null) { "REAL_CALLBACK_BINDING_INCOMPLETE" }
        return Resolution(EXECUTION_BINDING_COMPLETE, EXECUTION_IMPLEMENTATION_COMPLETE, exposureStarted = false)
    }

    /** Persists only raw-session references plus observed production metadata; decode re-admits but never re-Submits committed work. */
    fun codec() = object : ProductionRawLikeCampaignResultEnvelopeCodec<ExecutionEnvelope> {
        override fun encode(value: ExecutionEnvelope?): String? = value?.let(::encodeEnvelope)
        override fun decode(payload: String?): ExecutionEnvelope? = payload?.let(::decodeEnvelope)
    }

    private fun encodeEnvelope(value: ExecutionEnvelope): String = JSONObject()
        .put("session", value.session.absolutePath)
        .put("plan", JSONObject().put("case_id", value.plan.caseId).put("video_base", value.plan.videoBase.name).put("pts", JSONArray(value.plan.presentationTimesUs)).put("camera_ns", JSONArray(value.plan.cameraSensorTimesNanos)).put("audio", value.plan.audioState.name).put("imu", value.plan.imuState.name).put("corrupt", value.plan.corruptVideoAfterManifest))
        .put("facts", JSONObject(value.constructionFacts))
        .put("traces", JSONArray(value.traces.map { JSONObject().put("stage", it.stage.name).put("status", it.status.name).put("reason", it.reason) }))
        .put("deepest", JSONObject().put("stage", value.deepest.stage).put("reason", value.deepest.reason))
        .put("resource", JSONObject().put("pre_cap", value.resource.preCapAssociationCandidateCount).put("retained", value.resource.retainedCandidateCount).put("coverage", value.resource.coverageStatus).put("selection", value.resource.candidateSelectionOccurred).put("diagnostics", JSONArray(value.resource.sourceDiagnostics)))
        .put("canonical", JSONObject().put("admission", value.canonical.admission).put("deepest", value.canonical.deepestStage).put("terminal", value.canonical.terminalScientificStatus).put("candidate", value.canonical.candidateSemantics).put("scores", value.canonical.relativeScores).put("ambiguity", value.canonical.ambiguity).put("resource", value.canonical.resourceState).put("identifiability", value.canonical.identifiability).put("refusal", value.canonical.refusalScope).put("quantities", value.canonical.supportedQuantities)).toString()

    private fun decodeEnvelope(payload: String): ExecutionEnvelope {
        val json = JSONObject(payload); val planJson = json.getJSONObject("plan"); fun longs(name: String) = planJson.getJSONArray(name).let { a -> (0 until a.length()).map { a.getLong(it) } }
        val plan = ProductionRawLikeFixtureGenerator.Plan(planJson.getString("case_id"), ProductionRawLikeFixtureGenerator.VideoBase.valueOf(planJson.getString("video_base")), longs("pts"), longs("camera_ns"), ProductionRawLikeFixtureGenerator.AudioState.valueOf(planJson.getString("audio")), ProductionRawLikeFixtureGenerator.ImuState.valueOf(planJson.getString("imu")), planJson.getBoolean("corrupt"))
        val session = File(json.getString("session")); val admission = SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, ScientificPipelineConfiguration(gateAlgorithmVersions = (1..8).associate { "gate$it" to "production-raw-like-adapter" }))
        val traceArray = json.getJSONArray("traces"); val traces = (0 until traceArray.length()).map { index -> traceArray.getJSONObject(index).let { ProductionRawLikeCampaignEvaluatorV11.Trace(ScientificStageId.valueOf(it.getString("stage")), ScientificStageStatus.valueOf(it.getString("status")), it.getString("reason")) } }
        val factsJson = json.getJSONObject("facts")
        val facts = factsJson.keys().asSequence().associateWith { factsJson.getString(it) }
        val deepestJson = json.getJSONObject("deepest")
        val resourceJson = json.getJSONObject("resource")
        val diagnostics = resourceJson.getJSONArray("diagnostics").let { a -> (0 until a.length()).map { a.getString(it) } }
        fun intOrNull(name: String) = if (resourceJson.isNull(name)) null else resourceJson.getInt(name)
        fun booleanOrNull(name: String) = if (resourceJson.isNull(name)) null else resourceJson.getBoolean(name)
        val resource = ResourceEvidence(intOrNull("pre_cap"), intOrNull("retained"), if (resourceJson.isNull("coverage")) null else resourceJson.getString("coverage"), booleanOrNull("selection"), diagnostics)
        val c = json.getJSONObject("canonical"); val canonical = CanonicalResult(c.getString("admission"), c.getString("deepest"), c.getString("terminal"), c.getString("candidate"), c.getString("scores"), c.getString("ambiguity"), c.getString("resource"), c.getString("identifiability"), c.getString("refusal"), c.getString("quantities"))
        return ExecutionEnvelope(plan, session, facts, admission, traces, ProductionRawLikeCampaignEvaluatorV11.Depth(deepestJson.getString("stage"), deepestJson.getString("reason")), resource, canonical)
    }

    private fun executeRaw(plan: ProductionRawLikeFixtureGenerator.Plan, facts: Map<String, String>): ExecutionEnvelope = envelopeFor(ProductionRawLikeFixtureGenerator.create(context, plan), plan, facts)
    private fun envelopeFor(session: File, plan: ProductionRawLikeFixtureGenerator.Plan, facts: Map<String, String>): ExecutionEnvelope {
        val admission = SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, ScientificPipelineConfiguration(gateAlgorithmVersions = (1..8).associate { "gate$it" to "production-raw-like-adapter" }))
        val trace = if (admission is SubmitScientificAdmission.Accepted) SubmitSafeScientificExecutor.production().execute(admission.request).trace.records.map { ProductionRawLikeCampaignEvaluatorV11.Trace(it.stage, it.status, "${it.failureCategory}:${it.diagnostics.joinToString("|")}") } else emptyList()
        val deepest = ProductionRawLikeCampaignEvaluatorV11.deepest(if (admission is SubmitScientificAdmission.Accepted) ProductionRawLikeCampaignEvaluatorV11.Admission.ACCEPTED else ProductionRawLikeCampaignEvaluatorV11.Admission.REJECTED_INTEGRITY, trace)
        val resource = resourceEvidence(trace)
        return ExecutionEnvelope(plan, session, facts + mapOf("session_id" to session.name, "manifest_finalized" to File(session, "manifest.json").isFile.toString()), admission, trace, deepest, resource, canonical(admission, trace, deepest, resource))
    }
    private fun resultFrom(value: ExecutionEnvelope): ProductionRawLikeCampaignExecutionCore.CaseResult<ExecutionEnvelope> = when (value.admission) { is SubmitScientificAdmission.Rejected -> ProductionRawLikeCampaignExecutionCore.CaseResult(value, ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_FAIL_CLOSED, true); is SubmitScientificAdmission.Accepted -> ProductionRawLikeCampaignExecutionCore.CaseResult(value, if (value.traces.any { it.status in setOf(ScientificStageStatus.REFUSED, ScientificStageStatus.INSUFFICIENT_DATA, ScientificStageStatus.NOT_IDENTIFIABLE) }) ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_VALID_REFUSAL else ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_RESULT, true) }
    private fun canonical(admission: SubmitScientificAdmission, trace: List<ProductionRawLikeCampaignEvaluatorV11.Trace>, deepest: ProductionRawLikeCampaignEvaluatorV11.Depth, resource: ResourceEvidence): CanonicalResult {
        fun observed(token: String) = if (trace.any { it.reason.contains(token) }) token else "ABSENT"
        return CanonicalResult(if (admission is SubmitScientificAdmission.Accepted) "ACCEPTED" else "REJECTED_INTEGRITY", deepest.stage, trace.lastOrNull()?.status?.name ?: "NO_TRACE", observed("CANDIDATE"), observed("RELATIVE_SCORE_NOT_PROBABILITY"), observed("AMBIGUOUS"), resource.coverageStatus ?: "ABSENT", observed("NOT_IDENTIFIABLE"), observed("INSUFFICIENT_DATA"), observed("SUPPORTED_QUANTITY"))
    }
    private fun resourceEvidence(trace: List<ProductionRawLikeCampaignEvaluatorV11.Trace>): ResourceEvidence {
        val diagnostics = trace.map { it.reason }
        fun number(key: String) = Regex("$key[=:](\\d+)").find(diagnostics.joinToString("|"))?.groupValues?.get(1)?.toIntOrNull()
        fun flag(key: String) = Regex("$key[=:](true|false)", RegexOption.IGNORE_CASE).find(diagnostics.joinToString("|"))?.groupValues?.get(1)?.toBooleanStrictOrNull()
        return ResourceEvidence(number("PRE_CAP_ASSOCIATION_CANDIDATE_COUNT"), number("RETAINED_ASSOCIATION_CANDIDATE_COUNT"), diagnostics.firstOrNull { it.contains("INCOMPLETE_HYPOTHESIS_COVERAGE") || it.contains("RESOURCE") }, flag("CANDIDATE_SELECTION_OCCURRED"), diagnostics)
    }
    private fun evaluate(contract: OracleContract, value: ExecutionEnvelope): Boolean = when (contract) {
        is OracleContract.Construction -> value.constructionFacts[contract.fact] == contract.expected
        is OracleContract.Observation -> observation(contract.kind, value) == contract.expected
        is OracleContract.Trace -> value.traces.any { it.stage == contract.stage && it.status == contract.status }
        is OracleContract.Resource -> resource(contract.field, value.resource) == contract.expected
        is OracleContract.Canonical -> canonical(contract.field, value.canonical) == contract.expected
        is OracleContract.FrozenImplementation -> frozenImplementation(contract.implementationId, value)
    }
    private fun frozenImplementation(id: String, value: ExecutionEnvelope): Boolean = when (id) {
        "FINALIZED_REQUIRED_VIDEO_CAMERA" -> File(value.session, "manifest.json").isFile && File(value.session, "raw/video_primary.mp4").isFile && File(value.session, "metadata/camera_capture.jsonl").isFile
        "MP4_PTS_EQUALS_DECLARED" -> !value.plan.corruptVideoAfterManifest && readPts(File(value.session, "raw/video_primary.mp4")) == value.plan.presentationTimesUs
        "IMU_FILE_PRESENT" -> File(value.session, "metadata/imu_accelerometer.jsonl").isFile
        "MALFORMED_AUDIO_FILE" -> File(value.session, "metadata/audio_timing.jsonl").readText() == "{not-json}"
        "POST_FINALIZATION_CORRUPTION" -> value.plan.corruptVideoAfterManifest && IntegrityVerifier.sha256(File(value.session, "raw/video_primary.mp4")) != ManifestJsonCodec.decode(File(value.session, "manifest.json").readText()).artifacts.single { it.artifactId == "video" }.sha256
        "CORRUPT_ADMISSION_REJECTED" -> value.admission is SubmitScientificAdmission.Rejected && value.admission.category == ScientificFailureCategory.CORRUPT_EVIDENCE
        "NO_PIPELINE_TRACE" -> value.traces.isEmpty()
        "ADMISSION_GATE2" -> value.admission is SubmitScientificAdmission.Accepted && value.traces.any { it.stage == ScientificStageId.GATE2_INDEXING_TIMING && it.status == ScientificStageStatus.COMPLETE }
        "VALID_ADMISSION_NO_IMPLEMENTATION_CAMERA_REFUSAL" -> value.admission is SubmitScientificAdmission.Accepted && value.traces.none { it.reason.contains(ScientificFailureCategory.IMPLEMENTATION_FAILURE.name) } && value.traces.any { it.stage == ScientificStageId.WORLD_STATE_GATE3 } && value.traces.any { it.stage == ScientificStageId.CAMERA_HYPOTHESES && it.status in setOf(ScientificStageStatus.NOT_IDENTIFIABLE, ScientificStageStatus.INSUFFICIENT_DATA) }
        "ASSOCIATION_AMBIGUITY_EXPLICIT" -> value.traces.any { it.reason.contains("CAMERA2_MP4_ASSOCIATION_ASSOCIATION_AMBIGUOUS") }
        "RESOURCE_EXPLICIT" -> value.resource.coverageStatus?.contains("RESOURCE") == true || value.resource.coverageStatus?.contains("INCOMPLETE_HYPOTHESIS_COVERAGE") == true
        "MALFORMED_OPTIONAL_SCOPED" -> value.traces.none { it.reason.contains(ScientificFailureCategory.IMPLEMENTATION_FAILURE.name) } && value.traces.any { it.stage == ScientificStageId.GATE2_INDEXING_TIMING && it.status == ScientificStageStatus.COMPLETE }
        else -> false
    }
    private fun observation(kind: ObservationKind, value: ExecutionEnvelope): String = when (kind) {
        ObservationKind.FINALIZED_MANIFEST -> ManifestJsonCodec.decode(File(value.session, "manifest.json").readText()).lifecycleState.name
        ObservationKind.VIDEO_SHA256 -> IntegrityVerifier.sha256(File(value.session, "raw/video_primary.mp4"))
        ObservationKind.VIDEO_PTS -> readPts(File(value.session, "raw/video_primary.mp4")).joinToString(",")
        ObservationKind.VIDEO_DIMENSIONS -> dimensions(File(value.session, "raw/video_primary.mp4"))
        ObservationKind.AUDIO_ABSENT -> (!File(value.session, "raw/audio.pcm").exists()).toString()
    }
    private fun resource(field: ResourceField, value: ResourceEvidence): String = when (field) { ResourceField.PRE_CAP_COUNT -> value.preCapAssociationCandidateCount?.toString() ?: "UNAVAILABLE"; ResourceField.RETAINED_COUNT -> value.retainedCandidateCount?.toString() ?: "UNAVAILABLE"; ResourceField.COVERAGE_STATUS -> value.coverageStatus ?: "UNAVAILABLE"; ResourceField.CANDIDATE_SELECTION -> value.candidateSelectionOccurred?.toString() ?: "UNAVAILABLE" }
    private fun canonical(field: CanonicalField, value: CanonicalResult): String = when (field) { CanonicalField.ADMISSION -> value.admission; CanonicalField.DEEPEST_STAGE -> value.deepestStage; CanonicalField.TERMINAL_STATUS -> value.terminalScientificStatus; CanonicalField.CANDIDATE_SEMANTICS -> value.candidateSemantics; CanonicalField.RELATIVE_SCORES -> value.relativeScores; CanonicalField.AMBIGUITY -> value.ambiguity; CanonicalField.RESOURCE_STATE -> value.resourceState; CanonicalField.IDENTIFIABILITY -> value.identifiability; CanonicalField.REFUSAL_SCOPE -> value.refusalScope; CanonicalField.SUPPORTED_QUANTITIES -> value.supportedQuantities }
    private fun dimensions(file: File): String { val extractor = MediaExtractor(); return try { extractor.setDataSource(file.absolutePath); val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }; val format = extractor.getTrackFormat(track); "${format.getInteger(MediaFormat.KEY_WIDTH)}x${format.getInteger(MediaFormat.KEY_HEIGHT)}" } finally { extractor.release() } }
    private fun readPts(file: File): List<Long> { val extractor = MediaExtractor(); return try { extractor.setDataSource(file.absolutePath); val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }; extractor.selectTrack(track); buildList<Long> { while (extractor.sampleTime >= 0) { add(extractor.sampleTime); extractor.advance() } } } finally { extractor.release() } }
}
