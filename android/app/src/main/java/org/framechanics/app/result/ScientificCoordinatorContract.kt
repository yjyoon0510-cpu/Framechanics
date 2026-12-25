package org.framechanics.app.result

import java.io.File
import org.framechanics.app.gate2.ingest.AdmittedGate1Session
import org.framechanics.app.gate2.ingest.Gate2SessionAdmission
import org.framechanics.app.gate2.ingest.Gate2SessionReader
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONObject

const val SUBMIT_SCIENTIFIC_EXECUTION_SCHEMA = "org.framechanics.result.submit_scientific_execution_request"
const val SUBMIT_SCIENTIFIC_EXECUTION_VERSION = "1.0.0"
const val SCIENTIFIC_PIPELINE_VERSION = "theory_first_pipeline_1.0.0"

enum class ScientificExecutionPurpose { PHYSICAL_INFERENCE, ANALYTIC_OR_SYNTHETIC_TEST }

enum class ScientificStageId {
    GATE1_ADMISSION, GATE2_INDEXING_TIMING, CAMERA_HYPOTHESES, WORLD_STATE_GATE3, GATE4_EVENT_CAUSE,
    GATE5_MECHANICS, GATE6_ACOUSTICS, AUDIOVISUAL_ASSOCIATION, MODAL_VIBRATION, GATE7_GLOBAL,
    GATE8_MASS_MATERIAL, CONSISTENCY_AUDIT, DERIVED_PERSISTENCE, RESULT_COORDINATOR,
}

enum class ScientificStageStatus {
    NOT_STARTED, ADMITTED, RUNNING, COMPLETE, PARTIAL, NOT_APPLICABLE, NOT_IDENTIFIABLE,
    INSUFFICIENT_DATA, MODEL_INADEQUATE, REFUSED, RESOURCE_LIMITED, FAILED_IMPLEMENTATION,
}

enum class ScientificFailureCategory {
    NONE, SCIENTIFIC_REFUSAL, IMPLEMENTATION_FAILURE, RESOURCE_LIMIT, CORRUPT_EVIDENCE,
    UNSUPPORTED_DEVICE_EVIDENCE, MODEL_INADEQUACY, NOT_IDENTIFIABLE, INSUFFICIENT_DATA,
}

enum class ScientificTargetAvailability {
    AVAILABLE, NOT_REQUESTED, NOT_APPLICABLE, NO_EVIDENCE, NOT_IDENTIFIABLE, REFUSED, MODEL_INADEQUATE,
}

enum class ScientificResultStrength {
    IDENTIFIED_ABSOLUTE_VALUE, IDENTIFIED_RELATIVE_VALUE, BOUNDED_VALUE, IDENTIFIED_ORDERING,
    IDENTIFIED_PARAMETER_COMBINATION, PROPERTY_MANIFOLD, MULTIPLE_CONDITIONAL_HYPOTHESES,
    NOT_IDENTIFIABLE_OR_INSUFFICIENT_OR_INADEQUATE,
}

enum class ScientificUncertaintyKind {
    NONE, SCALAR_STANDARD_UNCERTAINTY, COVARIANCE, INTERVAL, PROFILE_INTERVAL, ONE_SIDED_BOUND,
    PROPERTY_MANIFOLD, MULTIPLE_DISTRIBUTIONS, DISCRETE_ALTERNATIVES, WITHHELD_MISSING_DEPENDENCY,
}

enum class ProductScientificTarget {
    BODY_COUNT, BODY_IDENTITY_STATUS, IMAGE_DOMAIN_MOTION, RELATIVE_DEPTH,
    EVENT_INTERVAL, EVENT_PARTICIPANT_ALTERNATIVES, EVENT_CAUSE_ALTERNATIVES,
    VELOCITY, ANGULAR_VELOCITY, IMPULSE_PER_MASS, MASS_RATIO, RESTITUTION, FRICTION_BOUND,
    ACOUSTIC_TRANSIENT_INTERVAL, ACOUSTIC_FREQUENCY, EFFECTIVE_DAMPING_Q, ACOUSTIC_FINGERPRINT,
    STRUCTURAL_MODE_CANDIDATE, MODE_FREQUENCY, MODE_SHAPE_EVIDENCE, STRUCTURAL_PARAMETER_COMBINATION,
    CONNECTED_PARAMETER_COMPONENT, GAUGE_STATUS, ABSOLUTE_MASS, RELATIVE_MASS, MASS_ORDERING,
    DENSITY, YOUNGS_MODULUS, SHEAR_MODULUS, BULK_MODULUS, POISSON_RATIO, LOSS_PARAMETER,
    EFFECTIVE_STIFFNESS, ANISOTROPY_PARAMETER, PROPERTY_COMBINATION, PROPERTY_MANIFOLD,
}

data class ScientificConditionSet(
    val worldHypothesisId: String?,
    val cameraHypothesisId: String?,
    val identityTopologyId: String?,
    val eventHypothesisIds: List<String>,
    val mechanicsHypothesisIds: List<String>,
    val audiovisualAssociationIds: List<String>,
    val modalHypothesisIds: List<String>,
    val geometryHypothesisIds: List<String>,
    val boundaryHypothesisIds: List<String>,
    val globalHypothesisId: String?,
) {
    fun canonicalKey(): String = listOf(worldHypothesisId.orEmpty(), cameraHypothesisId.orEmpty(), identityTopologyId.orEmpty(),
        eventHypothesisIds.sorted().joinToString(","), mechanicsHypothesisIds.sorted().joinToString(","),
        audiovisualAssociationIds.sorted().joinToString(","), modalHypothesisIds.sorted().joinToString(","),
        geometryHypothesisIds.sorted().joinToString(","), boundaryHypothesisIds.sorted().joinToString(","),
        globalHypothesisId.orEmpty()).joinToString("|")
}

data class ScientificUncertaintyPresentation(
    val kinds: List<ScientificUncertaintyKind>,
    val standardUncertainty: Double?,
    val intervalMinimum: Double?,
    val intervalMaximum: Double?,
    val covarianceReferenceNodeIds: List<String>,
    val description: String,
)

data class ScientificPruningAccounting(
    val stage: ScientificStageId,
    val generatedCount: Int,
    val retainedCount: Int,
    val prunedCount: Int,
    val reasons: List<String>,
    val scoreSemantics: String,
    val exhaustiveCoverageEstablished: Boolean,
)

data class ScientificStageResources(
    val decodedOrVisitedFrameCount: Long = 0,
    val pcmFrameCount: Long = 0,
    val cameraHypothesisCount: Int = 0,
    val worldHypothesisCount: Int = 0,
    val eventHypothesisCount: Int = 0,
    val mechanicsHypothesisCount: Int = 0,
    val acousticComponentCount: Int = 0,
    val audiovisualTopologyCount: Int = 0,
    val modalHypothesisCount: Int = 0,
    val globalHypothesisCount: Int = 0,
    val targetResultCount: Int = 0,
    val estimatedPeakWorkingBytes: Long = 0,
    val elapsedNanos: Long = 0,
)

data class ScientificStageRecord(
    val stage: ScientificStageId,
    val status: ScientificStageStatus,
    val failureCategory: ScientificFailureCategory,
    val sourceNodeIds: List<String>,
    val resultNodeIds: List<String>,
    val diagnostics: List<String>,
    val validationStatus: String,
    val resources: ScientificStageResources,
    val pruning: ScientificPruningAccounting?,
)

data class ScientificExecutionTrace(
    val executionId: String,
    val sessionId: String,
    val records: List<ScientificStageRecord>,
    val overallStatus: ScientificStageStatus,
    val failureCategories: List<ScientificFailureCategory>,
    val incompleteHypothesisCoverage: Boolean,
    val totalElapsedNanos: Long,
    val estimatedPeakWorkingBytes: Long,
)

data class ScientificResourceBudget(
    val maximumVisitedVideoFrames: Long = 1_000_000,
    val maximumVisitedPcmFrames: Long = 100_000_000,
    val maximumCameraHypotheses: Int = 256,
    val maximumWorldHypotheses: Int = 512,
    val maximumEventHypotheses: Int = 1024,
    val maximumMechanicsHypotheses: Int = 1024,
    val maximumAcousticComponents: Int = 4096,
    val maximumAudiovisualTopologies: Int = 4096,
    val maximumModalHypotheses: Int = 4096,
    val maximumGlobalHypotheses: Int = 512,
    val maximumGate8Targets: Int = 1024,
    val maximumEstimatedWorkingBytes: Long = 512L * 1024L * 1024L,
)

data class ScientificPipelineConfiguration(
    val pipelineVersion: String = SCIENTIFIC_PIPELINE_VERSION,
    val configurationVersion: String = "coordinator_config_1.0.0",
    val gateAlgorithmVersions: Map<String, String>,
    val requestedTargets: Set<ProductScientificTarget> = ProductScientificTarget.entries.toSet(),
    val resourceBudget: ScientificResourceBudget = ScientificResourceBudget(),
) {
    init {
        require(pipelineVersion == SCIENTIFIC_PIPELINE_VERSION && configurationVersion.isNotBlank())
        require(gateAlgorithmVersions.keys.containsAll((1..8).map { "gate$it" })) { "COMPLETE_GATE_VERSION_MAP_REQUIRED" }
        require(requestedTargets.isNotEmpty()) { "AT_LEAST_ONE_SCIENTIFIC_TARGET_REQUIRED" }
        require(resourceBudget.maximumCameraHypotheses >= 8 && resourceBudget.maximumWorldHypotheses >= 8 &&
            resourceBudget.maximumGate8Targets >= 16 && resourceBudget.maximumEstimatedWorkingBytes >= 16L * 1024L * 1024L) {
            "SCIENTIFICALLY_ARBITRARY_TINY_RESOURCE_LIMIT_REFUSED"
        }
    }

    fun canonicalJson(): String = JSONObject().put("pipeline_version", pipelineVersion).put("configuration_version", configurationVersion)
        .put("gate_algorithm_versions", JSONObject(gateAlgorithmVersions.toSortedMap())).put("requested_targets", requestedTargets.map { it.name }.sorted())
        .put("resource_budget", JSONObject().put("maximum_visited_video_frames", resourceBudget.maximumVisitedVideoFrames)
            .put("maximum_visited_pcm_frames", resourceBudget.maximumVisitedPcmFrames).put("maximum_camera_hypotheses", resourceBudget.maximumCameraHypotheses)
            .put("maximum_world_hypotheses", resourceBudget.maximumWorldHypotheses).put("maximum_event_hypotheses", resourceBudget.maximumEventHypotheses)
            .put("maximum_mechanics_hypotheses", resourceBudget.maximumMechanicsHypotheses).put("maximum_acoustic_components", resourceBudget.maximumAcousticComponents)
            .put("maximum_audiovisual_topologies", resourceBudget.maximumAudiovisualTopologies).put("maximum_modal_hypotheses", resourceBudget.maximumModalHypotheses)
            .put("maximum_global_hypotheses", resourceBudget.maximumGlobalHypotheses).put("maximum_gate8_targets", resourceBudget.maximumGate8Targets)
            .put("maximum_estimated_working_bytes", resourceBudget.maximumEstimatedWorkingBytes)).toString()
}

class SubmitScientificExecutionRequest private constructor(
    val sessionId: String,
    val rawRootDigest: String,
    val manifestSha256: String,
    val artifactInventoryDigest: String,
    val deviceMetadataDigest: String,
    val calibrationDigest: String,
    val configurationDigest: String,
    val cacheKey: String,
    val purpose: ScientificExecutionPurpose,
    val configuration: ScientificPipelineConfiguration,
    val schemaName: String = SUBMIT_SCIENTIFIC_EXECUTION_SCHEMA,
    val schemaVersion: String = SUBMIT_SCIENTIFIC_EXECUTION_VERSION,
    internal val admittedSession: AdmittedGate1Session,
) {
    companion object {
        internal fun verified(session: AdmittedGate1Session, purpose: ScientificExecutionPurpose, configuration: ScientificPipelineConfiguration,
            raw: String, inventory: String, device: String, calibration: String, config: String, cache: String) = SubmitScientificExecutionRequest(
            session.manifest.sessionId, raw, session.manifestSha256, inventory, device, calibration, config, cache, purpose, configuration,
            admittedSession = session)
    }
}

sealed class SubmitScientificAdmission {
    data class Accepted(val request: SubmitScientificExecutionRequest) : SubmitScientificAdmission()
    data class Rejected(val category: ScientificFailureCategory, val reason: String) : SubmitScientificAdmission()
}

object SubmitScientificExecutionAdmission {
    fun admit(sessionDirectory: File, purpose: ScientificExecutionPurpose, configuration: ScientificPipelineConfiguration): SubmitScientificAdmission {
        val admitted = when (val result = Gate2SessionReader.admit(sessionDirectory)) {
            is Gate2SessionAdmission.Accepted -> result.session
            is Gate2SessionAdmission.Rejected -> return SubmitScientificAdmission.Rejected(
                if (result.failure.code.name.contains("INTEGRITY") || result.failure.code.name.contains("MANIFEST")) ScientificFailureCategory.CORRUPT_EVIDENCE
                else ScientificFailureCategory.SCIENTIFIC_REFUSAL, "GATE1_ADMISSION_${result.failure.code.name}:${result.failure.message}")
        }
        if (purpose == ScientificExecutionPurpose.PHYSICAL_INFERENCE && admitted.manifest.validationStatus.name == "SYNTHETICALLY_VERIFIED") {
            return SubmitScientificAdmission.Rejected(ScientificFailureCategory.CORRUPT_EVIDENCE, "SYNTHETIC_SESSION_CANNOT_ENTER_PHYSICAL_PURPOSE_ROUTE")
        }
        val inventoryJson = JSONObject().put("artifacts", admitted.manifest.artifacts.sortedBy { it.artifactId }.map { artifact -> JSONObject()
            .put("artifact_id", artifact.artifactId).put("type", artifact.type).put("relative_path", artifact.relativePath)
            .put("byte_length", artifact.byteLength).put("sha256", artifact.sha256).put("state", artifact.state.name).put("immutable", artifact.immutable) }).toString()
        val inventory = ScientificLineageDigests.sha256(inventoryJson.toByteArray())
        val device = admitted.manifest.deviceProvenance.let { d -> ScientificLineageDigests.sha256(JSONObject()
            .put("manufacturer", d.manufacturer).put("model", d.model).put("device", d.device).put("product", d.product)
            .put("os_release", d.osRelease).put("sdk_int", d.sdkInt).put("app_version_name", d.appVersionName)
            .put("app_version_code", d.appVersionCode).put("build_type", d.buildType).toString().toByteArray()) }
        val calibrationIds = admitted.manifest.artifacts.filter { "CALIBRATION" in it.type.uppercase() }.sortedBy { it.artifactId }
            .map { "${it.artifactId}:${it.sha256}" }
        val calibration = ScientificLineageDigests.sha256((calibrationIds.ifEmpty { listOf("NO_CALIBRATION_ARTIFACTS") }.joinToString("|")).toByteArray())
        val config = ScientificLineageDigests.sha256(configuration.canonicalJson().toByteArray())
        val raw = ScientificLineageDigests.sha256(listOf(admitted.manifestSha256, inventory, device, admitted.manifest.sessionId).joinToString("|").toByteArray())
        val cache = ScientificLineageDigests.sha256(listOf(raw, configuration.pipelineVersion, config, calibration).joinToString("|").toByteArray())
        return SubmitScientificAdmission.Accepted(SubmitScientificExecutionRequest.verified(admitted, purpose, configuration, raw, inventory, device, calibration, config, cache))
    }
}
