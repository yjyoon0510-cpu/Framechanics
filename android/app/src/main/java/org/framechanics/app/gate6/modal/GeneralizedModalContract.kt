package org.framechanics.app.gate6.modal

import java.io.File
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.ScientificLineageContext

const val GENERALIZED_VISUAL_VIBRATION_EVIDENCE_SCHEMA = "org.framechanics.generalized_visual_vibration_evidence"
const val GENERALIZED_STRUCTURAL_GEOMETRY_EVIDENCE_SCHEMA = "org.framechanics.generalized_structural_geometry_evidence"
const val GENERALIZED_STRUCTURAL_BOUNDARY_EVIDENCE_SCHEMA = "org.framechanics.generalized_structural_boundary_evidence"
const val GENERALIZED_MODAL_MIXTURE_SCHEMA = "org.framechanics.generalized_modal_vibration_mixture"
const val GENERALIZED_MODAL_TO_GLOBAL_SCHEMA = "org.framechanics.generalized_modal_to_global_handoff"
const val GENERALIZED_MODAL_VERSION = "1.0.0"
const val GENERALIZED_MODAL_ALGORITHM_ID = "org.framechanics.gate6.generalized_modal_vibration"
const val GENERALIZED_MODAL_ALGORITHM_VERSION = "1.0.0"

enum class VisualMotionAlternative {
    RIGID_TRANSLATION,
    RIGID_ROTATION,
    STRUCTURAL_DEFORMATION_CANDIDATE,
    NONRIGID_BACKGROUND_MOTION,
    CAMERA_RESIDUAL,
    TRACKING_ARTIFACT,
    MULTIPLE_BODY_MOTION,
    MODEL_INADEQUATE,
}

enum class StructuralGeometryScaleStatus { METRIC_ANCHORED, RELATIVE_ONLY, SCALE_FREE, PARTIAL, NOT_AVAILABLE }
enum class StructuralBoundaryKind {
    FREE_FREE,
    FIXED_OR_CLAMPED_LIKE,
    SIMPLY_SUPPORTED_LIKE,
    ELASTIC_SUPPORT,
    POINT_SUPPORT,
    DISTRIBUTED_SUPPORT,
    CONTACT_COUPLED,
    BODY_BODY_COUPLED,
    UNKNOWN_BOUNDARY,
    TIME_VARYING_BOUNDARY,
}
enum class StructuralModelFamily {
    SDOF_LUMPED_OSCILLATOR,
    LOW_ORDER_MDOF_OSCILLATOR,
    AXIAL_OR_STRING_LIKE,
    BEAM_LIKE_FLEXURAL,
    PLATE_LIKE_FLEXURAL,
    SHELL_OR_RING_LIKE,
    COUPLED_BODY_SUPPORT_OSCILLATOR,
    GENERIC_MODAL_BASIS,
    NONLINEAR_OR_TIME_VARYING,
    MODEL_INADEQUATE,
}
enum class StructuralResponseKind { LINEAR_MODAL_MODEL, WEAKLY_NONLINEAR, TIME_VARYING, FREE_RESPONSE, FORCED_RESPONSE, MODEL_INADEQUATE }
enum class ModalOwnerKind { ANONYMOUS_BODY, SUPPORT_OR_ENVIRONMENT, COUPLED_BODY_SUPPORT, ROOM_OR_DEVICE_RESPONSE, HIDDEN_OR_OFFSCREEN, SOURCE_UNRESOLVED, NO_STRUCTURAL_MODE }
enum class ModalFrequencyRelation { COMPATIBLE_SAME_MODE, HARMONICALLY_RELATED, ALIAS_ALTERNATIVE, DISTINCT_MODES, COINCIDENTAL_FREQUENCIES, VISUAL_ONLY, ACOUSTIC_ONLY, NOT_IDENTIFIABLE }
enum class ModalWeightSemantics { RELATIVE_SCORE_NOT_PROBABILITY }
enum class GeneralizedModalStatus { BOUNDED_MIXTURE, MULTIPLE_HYPOTHESES, MODE_ASSOCIATION_NOT_IDENTIFIABLE, INSUFFICIENT_DATA, MODEL_INADEQUATE }

data class VisualModeShapeSample(
    val featureId: String,
    val imageX: Double,
    val imageY: Double,
    val relativeDisplacementReal: Double,
    val relativeDisplacementImaginary: Double,
    val covariance: List<List<Double>>,
    val observed: Boolean,
)

data class VisualVibrationObservation(
    val observationId: String,
    val candidateBodyIds: List<String>,
    val identityTopologyId: String,
    val cameraHypothesisId: String,
    val startPresentationTimeUs: Long,
    val endPresentationTimeUs: Long,
    val frequencyIntervalHz: ClosedFloatingPointRange<Double>?,
    val frequencyStandardDeviationHz: Double?,
    val samplingRateHz: Double,
    val exposureDurationSeconds: ClosedFloatingPointRange<Double>,
    val rollingReadoutSeconds: ClosedFloatingPointRange<Double>,
    val amplitudeInImageCoordinates: Double?,
    val phaseRadians: Double?,
    val modeShapeSamples: List<VisualModeShapeSample>,
    val motionAlternatives: List<VisualMotionAlternative>,
    val responseAlternatives: List<StructuralResponseKind>,
    val aliasFrequencyIntervalsHz: List<ClosedFloatingPointRange<Double>>,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class GeneralizedVisualVibrationEvidence(
    val evidenceId: String,
    val sessionId: String,
    val sourceAssociationNodeId: String,
    val coordinateFrameId: String,
    val clockDomainId: String,
    val observations: List<VisualVibrationObservation>,
    val sourceEvidenceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val evidenceClass: EvidenceClass,
    val validationStatus: String,
    internal val canonicalPath: String,
    internal val artifactSha256: String,
)

data class StructuralDimensionEvidence(
    val quantity: String,
    val interval: ClosedFloatingPointRange<Double>,
    val unit: String,
    val coordinateFrameId: String,
    val metricAnchorNodeId: String?,
)

data class StructuralGeometryHypothesis(
    val hypothesisId: String,
    val candidateBodyIds: List<String>,
    val identityTopologyIds: List<String>,
    val shapeFamilyAlternatives: List<String>,
    val dimensions: List<StructuralDimensionEvidence>,
    val scaleStatus: StructuralGeometryScaleStatus,
    val relativeScore: Double,
    val dependencyGroupIds: List<String>,
    val assumptions: List<String>,
)

data class GeneralizedStructuralGeometryEvidence(
    val evidenceId: String,
    val sessionId: String,
    val sourceAssociationNodeId: String,
    val hypotheses: List<StructuralGeometryHypothesis>,
    val sourceEvidenceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val evidenceClass: EvidenceClass,
    val validationStatus: String,
    internal val canonicalPath: String,
    internal val artifactSha256: String,
)

data class StructuralBoundaryHypothesis(
    val hypothesisId: String,
    val kind: StructuralBoundaryKind,
    val candidateBodyIds: List<String>,
    val identityTopologyIds: List<String>,
    val supportCandidateIds: List<String>,
    val startPresentationTimeUs: Long?,
    val endPresentationTimeUs: Long?,
    val relativeScore: Double,
    val directlyKnown: Boolean,
    val dependencyGroupIds: List<String>,
    val assumptions: List<String>,
)

data class GeneralizedStructuralBoundaryEvidence(
    val evidenceId: String,
    val sessionId: String,
    val sourceAssociationNodeId: String,
    val hypotheses: List<StructuralBoundaryHypothesis>,
    val sourceEvidenceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val evidenceClass: EvidenceClass,
    val validationStatus: String,
    internal val canonicalPath: String,
    internal val artifactSha256: String,
)

internal class AdmittedModalVibrationEvidence private constructor(
    val boundary: GeneralizedModalVibrationInput,
    val visual: GeneralizedVisualVibrationEvidence,
    val geometry: GeneralizedStructuralGeometryEvidence,
    val structuralBoundary: GeneralizedStructuralBoundaryEvidence,
    val context: ScientificLineageContext,
) {
    companion object {
        internal fun verified(boundary: GeneralizedModalVibrationInput, visual: GeneralizedVisualVibrationEvidence,
            geometry: GeneralizedStructuralGeometryEvidence, structuralBoundary: GeneralizedStructuralBoundaryEvidence,
            context: ScientificLineageContext) = AdmittedModalVibrationEvidence(boundary, visual, geometry, structuralBoundary, context)
    }
}

data class ProjectedModeShapeEvidence(
    val visualObservationId: String,
    val samples: List<VisualModeShapeSample>,
    val normalizationGauge: String,
    val phaseSignGauge: String,
    val coverageStatus: String,
    val identifiability: ScientificIdentifiabilityStatus,
    val diagnostics: List<String>,
)

data class StructuralIdentifiabilityConstraint(
    val constraintId: String,
    val expression: String,
    val interval: ClosedFloatingPointRange<Double>?,
    val unit: String?,
    val status: ScientificIdentifiabilityStatus,
    val dependencyGroupIds: List<String>,
    val assumptions: List<String>,
    val missingEvidence: List<String>,
)

data class StructuralGauge(
    val gaugeId: String,
    val parameterIds: List<String>,
    val dimensionlessNullDirections: List<List<Double>>,
    val identifiableCombination: String,
    val diagnostics: List<String>,
)

data class ModeIndexAlternative(val modeIndex: Int?, val relativeScore: Double, val diagnostics: List<String>)

data class StructuralModeCandidate(
    val modeHypothesisId: String,
    val ownerKind: ModalOwnerKind,
    val candidateBodyIds: List<String>,
    val supportCandidateIds: List<String>,
    val acousticComponentIds: List<String>,
    val visualObservationIds: List<String>,
    val eventHypothesisIds: List<String>,
    val identityTopologyIds: List<String>,
    val cameraHypothesisIds: List<String>,
    val structuralModelFamily: StructuralModelFamily,
    val boundaryHypothesisId: String?,
    val responseAlternatives: List<StructuralResponseKind>,
    val frequencyRelation: ModalFrequencyRelation,
    val frequencyIntervalHz: ClosedFloatingPointRange<Double>?,
    val dampingEvidenceJson: String?,
    val modeIndexAlternatives: List<ModeIndexAlternative>,
    val projectedModeShape: ProjectedModeShapeEvidence?,
    val geometryHypothesisIds: List<String>,
    val constraints: List<StructuralIdentifiabilityConstraint>,
    val gauges: List<StructuralGauge>,
    val relativeScore: Double,
    val weightSemantics: ModalWeightSemantics,
    val identifiability: ScientificIdentifiabilityStatus,
    val modelAdequacy: String,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class ModalCountAlternative(
    val alternativeId: String,
    val countInterval: IntRange,
    val relativeScore: Double,
    val status: ScientificIdentifiabilityStatus,
    val diagnostics: List<String>,
)

data class ModalPruningRecord(val hypothesisId: String, val deterministicRank: Int, val relativeScore: Double, val reason: String)
data class GeneralizedModalPerformance(
    val acousticComponentCount: Int,
    val visualObservationCount: Int,
    val generatedCandidateCount: Int,
    val retainedCandidateCount: Int,
    val prunedCandidateCount: Int,
    val estimatedStateBytes: Long,
    val runtimeNanos: Long,
)

data class GeneralizedModalVibrationProduct(
    val sourceAssociationNodeId: String,
    val sourceAssociationSha256: String,
    val visualEvidenceId: String,
    val geometryEvidenceId: String,
    val boundaryEvidenceId: String,
    val status: GeneralizedModalStatus,
    val candidates: List<StructuralModeCandidate>,
    val countAlternatives: List<ModalCountAlternative>,
    val pruningRecords: List<ModalPruningRecord>,
    val identifiability: ScientificIdentifiabilityStatus,
    val modelAdequacy: String,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
    val performance: GeneralizedModalPerformance,
    val schemaName: String = GENERALIZED_MODAL_MIXTURE_SCHEMA,
    val schemaVersion: String = GENERALIZED_MODAL_VERSION,
    val algorithmId: String = GENERALIZED_MODAL_ALGORITHM_ID,
    val algorithmVersion: String = GENERALIZED_MODAL_ALGORITHM_VERSION,
    val validationStatus: String = "SYNTHETICALLY_VERIFIED",
)

data class GeneralizedModalConfiguration(
    val maximumCandidates: Int,
    val maximumWorkingHypotheses: Int,
    val maximumModelFamiliesPerEvidencePair: Int,
    val maximumModeIndicesPerCandidate: Int,
    val retainedHarmonicOrders: IntRange,
)

internal class LineageBoundGeneralizedModalProduct private constructor(
    val productJson: String,
    val resultNodeId: String,
    val product: GeneralizedModalVibrationProduct,
    val admitted: AdmittedModalVibrationEvidence,
    val context: ScientificLineageContext,
) {
    companion object {
        internal fun verified(json: String, node: String, product: GeneralizedModalVibrationProduct,
            admitted: AdmittedModalVibrationEvidence, context: ScientificLineageContext) =
            LineageBoundGeneralizedModalProduct(json, node, product, admitted, context)
    }
}

class GeneralizedModalToGlobalHandoff private constructor(
    val schemaName: String,
    val schemaVersion: String,
    val sourceModalNodeId: String,
    val sourceModalSha256: String,
    val structuralConstraintMixtureJson: String,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(node: String, digest: String, payload: String, diagnostics: List<String>, context: ScientificLineageContext) =
            GeneralizedModalToGlobalHandoff(GENERALIZED_MODAL_TO_GLOBAL_SCHEMA, GENERALIZED_MODAL_VERSION, node, digest, payload, diagnostics, context)
    }
}

internal fun exactEvidenceBytes(file: File, label: String): ByteArray {
    require(file.isFile) { "${label}_FILE_MISSING" }
    return file.readBytes()
}
