package org.framechanics.app.worldstate

import org.framechanics.app.camera.CameraMotionModelKind
import org.framechanics.app.camera.Vector2

const val WORLD_STATE_SCHEMA = "org.framechanics.camera_conditioned_world_state"
const val WORLD_STATE_VERSION = "1.1.0"
const val WORLD_STATE_ALGORITHM_ID = "org.framechanics.worldstate.bounded_delayed_hypothesis_graph"
const val WORLD_STATE_ALGORITHM_VERSION = "1.1.0"
const val WORLD_STATE_TO_GATE4_HANDOFF_SCHEMA = "org.framechanics.world_state_to_event_handoff"
const val WORLD_STATE_TO_GATE4_HANDOFF_VERSION = "1.1.0"

enum class WorldWeightSemantics { RELATIVE_SCORE_NOT_PROBABILITY }
enum class WorldIdentifiability { IDENTIFIABLE, WEAKLY_IDENTIFIABLE, MODEL_DEPENDENT, NOT_IDENTIFIABLE, INSUFFICIENT_DATA }
enum class VisualEvidenceKind { SPARSE_FEATURE_DISPLACEMENT, LOCAL_TRACK_FRAGMENT, REGION_SUPPORT, SPLIT_MERGE_SUPPORT }
enum class VisualQuality { GOOD, DEGRADED_BLUR, LOW_TEXTURE, REPETITIVE_APPEARANCE, CORRESPONDENCE_AMBIGUOUS, INSUFFICIENT }
enum class AnonymousRole {
    DOMINANT_SCENE, BACKGROUND_STRUCTURE, ANONYMOUS_BODY_CANDIDATE, STATIONARY_BODY_CANDIDATE,
    NUISANCE_MOTION, TRANSIENT_ARTIFACT, REFLECTION_LIKE, SHADOW_LIKE, UNRESOLVED_MOVING_REGION,
}
enum class WorldVisibility {
    VISIBLE, PARTIALLY_OCCLUDED, FULLY_OCCLUDED, MERGED_OBSERVATION, SPLIT_OBSERVATION,
    IDENTITY_AMBIGUOUS, LOST_OBSERVATION, EXITED_FRAME, VISIBILITY_NOT_IDENTIFIABLE,
}
enum class ExistenceEvidence { BODY_EXISTS_CONDITIONALLY, BODY_EXISTENCE_NOT_IDENTIFIABLE, REJECTED_AS_NON_BODY_UNDER_HYPOTHESIS }
enum class StateEvidenceSemantics { DIRECT_IMAGE_OBSERVATION, CAMERA_CONDITIONED_INFERENCE, OCCLUSION_PREDICTION, NO_STATE_ESTIMATE }
enum class BirthAlternative { ENTERED_FRAME, NEWLY_VISIBLE, NEWLY_MOVING, SEPARATED_FROM_OCCLUSION, PREVIOUSLY_UNRESOLVED, OBSERVATION_FRAGMENT, UNKNOWN_ORIGIN }
enum class TerminationAlternative { EXITED_FRAME, FULLY_OCCLUDED, EVIDENCE_LOST, MERGED_UNRESOLVED, REJECTED_AS_ARTIFACT, RECORDING_ENDED, UNKNOWN }
enum class DeformationState { APPROXIMATELY_RIGID_SUPPORTED, DEFORMATION_SUPPORTED, DEFORMATION_VERSUS_MULTIPLE_BODIES_UNRESOLVED, NOT_OBSERVABLE }
enum class DepthEvidenceState { METRIC_DEPTH_CONDITIONAL, RELATIVE_DEPTH_LAYER, MULTIPLE_DEPTH_ALTERNATIVES, UNKNOWN_DEPTH }
enum class WorldStateStatus { BOUNDED_MIXTURE, RESOURCE_LIMITED, NOT_IDENTIFIABLE, INSUFFICIENT_DATA, MODEL_INADEQUATE, INVALID_INPUT }

data class WorldStateConfiguration(
    val maximumWorldHypotheses: Int,
    val maximumIdentityTopologiesPerCamera: Int,
    val minimumObservationsPerTrackFragment: Int,
    val maximumReconnectionGapUs: Long,
    /** Predeclared squared Mahalanobis acceptance limit, e.g. a chi-square quantile. */
    val associationSquaredMahalanobisLimit: Double,
    val maximumWorkingObservations: Int,
)

data class LocalVisualObservation(
    val observationId: String,
    val evidenceKind: VisualEvidenceKind,
    val trackFragmentId: String,
    val fromPresentationTimeUs: Long,
    val toPresentationTimeUs: Long,
    val fromSensorPixel: Vector2,
    val toSensorPixel: Vector2,
    val covarianceComponentIndices: List<Int>,
    val descriptorEvidenceId: String?,
    val scaleEvidence: Double?,
    val orientationEvidenceRadians: Double?,
    val blurExtentPx: Double?,
    val quality: VisualQuality,
    val relativeInverseDepth: Double?,
    val inverseDepthIsMetric: Boolean,
    val staticSceneMembershipHypothesis: Boolean,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
)

data class LocalTrackFragment(
    val trackFragmentId: String,
    val orderedObservationIds: List<String>,
    val firstPresentationTimeUs: Long,
    val lastPresentationTimeUs: Long,
    val medianImageVelocityPxPerSecond: Vector2?,
    val terminationAlternatives: List<TerminationAlternative>,
    val quality: VisualQuality,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
)

data class RelativeRoleAlternative(val role: AnonymousRole, val relativeScore: Double, val evidence: List<String>)

data class ConditionalBodyState(
    val cameraHypothesisId: String,
    val presentationTimeUs: Long,
    val existence: ExistenceEvidence,
    val visibility: WorldVisibility,
    val locationObserved: Boolean,
    val centerSensorPixel: Vector2?,
    val locationCovariancePx2: List<List<Double>>?,
    val residualImageVelocityPxPerSecond: Vector2?,
    val stateEvidenceSemantics: StateEvidenceSemantics,
    val depthState: DepthEvidenceState,
    val relativeInverseDepth: Double?,
    val supportingObservationIds: List<String>,
    val diagnostics: List<String>,
)

data class AnonymousBodyWorldHypothesis(
    val bodySegmentId: String,
    val supportingTrackFragmentIds: List<String>,
    val supportingObservationIds: List<String>,
    val firstPresentationTimeUs: Long,
    val lastPresentationTimeUs: Long,
    val conditionalStates: List<ConditionalBodyState>,
    val roleAlternatives: List<RelativeRoleAlternative>,
    val birthAlternatives: List<BirthAlternative>,
    val terminationAlternatives: List<TerminationAlternative>,
    val deformationState: DeformationState,
    val bodyExistenceIdentifiability: WorldIdentifiability,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
)

data class IdentityLinkAlternative(
    val linkId: String,
    val predecessorSegmentId: String,
    val successorSegmentId: String,
    val gapUs: Long,
    val squaredMahalanobisResidual: Double?,
    val relativeScore: Double,
    val evidence: List<String>,
)

data class IdentityTopologyAlternative(
    val topologyId: String,
    val cameraHypothesisId: String,
    val segmentToAnonymousBodyId: Map<String, String>,
    val selectedIdentityLinkIds: List<String>,
    val count: Int,
    val relativeScore: Double,
    val weightSemantics: WorldWeightSemantics,
    val identifiability: WorldIdentifiability,
    val permutationSymmetryGroupId: String?,
    val visibilityCauseAlternatives: List<String>,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
)

data class BodyCountAlternative(
    val count: Int,
    val cameraHypothesisId: String,
    val topologyIds: List<String>,
    val relativeScore: Double,
    val weightSemantics: WorldWeightSemantics,
    val identifiability: WorldIdentifiability,
)

data class WorldHypothesisPruningRecord(
    val hypothesisId: String,
    val deterministicRank: Int,
    val relativeScore: Double,
    val scoreSemantics: WorldWeightSemantics,
    val reason: String,
    val lineageNodeIds: List<String>,
    /** Canonical label-free signature; provenance IDs never determine retention. */
    val semanticSignature: String = "",
    /** Scientifically meaningful coverage axes represented by this candidate. */
    val semanticClasses: List<String> = emptyList(),
    val stage: String = "WORLD",
    /** Number of canonically equivalent provenance entries represented by this summary. */
    val representedCandidateCount: Int = 1,
)

/**
 * Bounded inference provenance. A false value for [coverageComplete] means the
 * retained alternatives are a representative non-exhaustive subset, not a
 * complete enumeration of scientifically admitted worlds.
 */
data class WorldSemanticCoverage(
    val resourceCap: Int,
    val generatedSemanticClasses: List<String>,
    val retainedSemanticClasses: List<String>,
    val prunedSemanticClasses: List<String>,
    val duplicateCollapsedSemanticClasses: List<String>,
    val coverageComplete: Boolean,
)

data class CameraConditionedWorldAlternative(
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val cameraModelKind: CameraMotionModelKind,
    val identityTopologyId: String,
    val bodyCount: Int,
    val bodySegmentIdsTreatedAsBodies: List<String>,
    val bodySegmentIdsTreatedAsNuisance: List<String>,
    val relativeScore: Double,
    val weightSemantics: WorldWeightSemantics,
    val identifiability: WorldIdentifiability,
    val modelAdequacy: String,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
)

data class WorldStatePerformance(
    val inputObservationCount: Int,
    val trackFragmentCount: Int,
    val bodySegmentCount: Int,
    val generatedHypothesisCount: Int,
    val retainedHypothesisCount: Int,
    val prunedHypothesisCount: Int,
    val estimatedStateBytes: Long,
    val runtimeNanos: Long,
)

data class CameraConditionedWorldState(
    val status: WorldStateStatus,
    val observations: List<LocalVisualObservation>,
    val jointLocalizationCovariancePx2: List<List<Double>>,
    val trackFragments: List<LocalTrackFragment>,
    val bodyHypotheses: List<AnonymousBodyWorldHypothesis>,
    val identityLinks: List<IdentityLinkAlternative>,
    val identityTopologies: List<IdentityTopologyAlternative>,
    val bodyCountMinimum: Int,
    val bodyCountMaximum: Int,
    val bodyCountIdentifiability: WorldIdentifiability,
    val bodyCountAlternatives: List<BodyCountAlternative>,
    val worldAlternatives: List<CameraConditionedWorldAlternative>,
    val pruningRecords: List<WorldHypothesisPruningRecord>,
    val diagnostics: List<String>,
    val performance: WorldStatePerformance,
    /** Exact accepted camera timing payload; carried for downstream event intervals, never re-estimated here. */
    val timingReferencePayloadJson: String,
    val rollingShutterState: String,
    val exposureBlurState: String,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
    val schemaName: String = WORLD_STATE_SCHEMA,
    val schemaVersion: String = WORLD_STATE_VERSION,
    val algorithmId: String = WORLD_STATE_ALGORITHM_ID,
    val algorithmVersion: String = WORLD_STATE_ALGORITHM_VERSION,
    val validationStatus: String = "SYNTHETICALLY_VERIFIED",
    val semanticCoverage: WorldSemanticCoverage = WorldSemanticCoverage(0, emptyList(), emptyList(), emptyList(), emptyList(), true),
)
