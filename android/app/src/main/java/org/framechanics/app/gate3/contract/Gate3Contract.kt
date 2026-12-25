package org.framechanics.app.gate3.contract

const val GATE3_PRODUCT_SCHEMA_NAME = "org.framechanics.anonymous_body_observations"
const val GATE3_PRODUCT_SCHEMA_VERSION = "1.1.0"
const val GATE3_ALGORITHM_ID = "org.framechanics.gate3.sparse_tracklets"
const val GATE3_ALGORITHM_VERSION = "1.1.0"

enum class Gate3WeightSemantics {
    RELATIVE_SCORE,
    UNWEIGHTED_SET,
}

enum class Gate3Identifiability {
    IDENTIFIABLE,
    WEAKLY_IDENTIFIABLE,
    NOT_IDENTIFIABLE,
    INSUFFICIENT_DATA,
}

enum class Gate3BodyCountScope {
    ADMITTED_VISUAL_HYPOTHESES_ONLY,
    LEGACY_UNSCOPED,
}

enum class ObservationQualityLevel {
    GOOD,
    DEGRADED,
    POOR,
    INSUFFICIENT,
}

enum class GlobalMotionQuality {
    GOOD,
    DEGRADED,
    POOR,
    INSUFFICIENT_EVIDENCE,
}

enum class VisibilityState {
    VISIBLE,
    PARTIALLY_OCCLUDED,
    FULLY_OCCLUDED,
    MERGED_OBSERVATION,
    IDENTITY_AMBIGUOUS,
    LOST,
    EXITED_FRAME,
}

enum class TrackletTerminationReason {
    ACTIVE_AT_RECORDING_END,
    PATCH_MATCH_FAILED,
    LOW_TEXTURE,
    OUT_OF_FRAME,
    OCCLUDED_OR_MERGED,
    FRAME_GAP,
    EVIDENCE_LOST,
}

enum class BodyBirthReason {
    ENTERED_FRAME,
    NEWLY_MOVING_PRIOR_STATIONARY_SUPPORT,
    NEWLY_SEPARATED_FROM_OCCLUSION,
    NEWLY_OBSERVABLE_REGION,
    UNCERTAIN_ORIGIN,
}

enum class BodyTerminationReason {
    ACTIVE_AT_RECORDING_END,
    LEFT_FRAME,
    FULLY_OCCLUDED,
    EVIDENCE_LOST,
    MERGED_INTO_UNRESOLVED_OBSERVATION,
    REJECTED_AS_NUISANCE_OR_ARTIFACT,
    RECORDING_ENDED,
}

enum class MotionSourceRole {
    DOMINANT_SCENE_MOTION,
    BACKGROUND_CANDIDATE,
    ANONYMOUS_BODY_CANDIDATE,
    NUISANCE_MOTION,
    TRANSIENT_ARTIFACT,
    UNRESOLVED_MOVING_REGION,
}

enum class DecodedSampleIdentityStatus {
    EXACT_PTS_UNIQUE,
    AMBIGUOUS_DUPLICATE_PTS,
    UNMATCHED_DECODER_PTS,
}

enum class Gate3ValidationStatus {
    IMPLEMENTED,
    ANALYTICALLY_VERIFIED,
    SYNTHETICALLY_VERIFIED,
    UNVERIFIED,
    KNOWN_INVALID,
}

data class Gate3SourceRef(
    val sessionId: String,
    val gate1ManifestSha256: String,
    val gate2ObservationIndexSha256: String,
    val gate2SchemaName: String,
    val gate2SchemaVersion: String,
    val gate2AlgorithmId: String,
    val gate2AlgorithmVersion: String,
    val gate2VideoStreamId: String,
    val gate2VideoArtifactSha256: String,
    val cameraMp4AssociationStatus: String,
    val cameraMp4AssociationIdentifiability: String,
    val cameraMp4MappingApplied: Boolean,
)

data class Gate3AnalysisConfiguration(
    val maximumAnalysisWidthPx: Int,
    val maximumAnalysisHeightPx: Int,
    val maximumFeatureCount: Int,
    val pyramidLevels: Int,
    val patchRadiusPx: Int,
    val searchRadiusPerLevelPx: Int,
    val minimumTrackLength: Int,
    val maximumOcclusionFrames: Int,
    val maximumGlobalHypotheses: Int,
    val deterministicSeed: Long,
)

data class Gate3DerivedArtifactRef(
    val artifactId: String,
    val relativePath: String,
    val mediaType: String,
    val recordCount: Long,
    val byteLength: Long,
    val sha256: String,
    val sourceArtifactIds: List<String>,
)

data class DecodedFrameObservation(
    val decodedFrameId: String,
    val decoderSequenceIndex: Long,
    val decoderPresentationTimeUs: Long,
    val gate2SampleIds: List<String>,
    val sampleIdentityStatus: DecodedSampleIdentityStatus,
    val sourceWidthPx: Int,
    val sourceHeightPx: Int,
    val analysisWidthPx: Int,
    val analysisHeightPx: Int,
    val sourceToAnalysisScaleX: Double,
    val sourceToAnalysisScaleY: Double,
    val qualityLevel: ObservationQualityLevel,
    val blurScore: Double,
    val qualityFlags: List<String>,
)

data class FeatureObservation(
    val featureObservationId: String,
    val trackletId: String,
    val decodedFrameId: String,
    val gate2SampleIds: List<String>,
    val presentationTimeUs: Long,
    val xPx: Double,
    val yPx: Double,
    val coordinateFrameId: String,
    val localizationIntervalRadiusPx: Double,
    val localizationUncertaintySemantics: String,
    val trackabilityScore: Double,
    val patchResidual: Double?,
    val reverseErrorPx: Double?,
    val scaleEvidencePx: Double?,
    val orientationEvidenceRad: Double?,
    val appearanceEvidenceHash: String?,
    val qualityFlags: List<String>,
)

data class Tracklet(
    val trackletId: String,
    val orderedFeatureObservationIds: List<String>,
    val firstPresentationTimeUs: Long,
    val lastPresentationTimeUs: Long,
    val observedFrameCount: Int,
    val medianVelocityXPxPerSecond: Double?,
    val medianVelocityYPxPerSecond: Double?,
    val trackletQualityScore: Double,
    val trackletQualitySemantics: String,
    val visibilityState: VisibilityState,
    val terminationReason: TrackletTerminationReason,
    val sourceRoleScores: Map<MotionSourceRole, Double>,
    val weightSemantics: Gate3WeightSemantics,
)

data class GlobalMotionEvidence(
    val fromDecodedFrameId: String,
    val toDecodedFrameId: String,
    val modelType: String,
    val translationXPx: Double?,
    val translationYPx: Double?,
    val medianResidualPx: Double?,
    val medianAbsoluteDeviationPx: Double?,
    val inlierFraction: Double?,
    val spatialCoverageFraction: Double?,
    val supportingTrackletIds: List<String>,
    val quality: GlobalMotionQuality,
    val appliedToResidualMotion: Boolean,
    val limitations: List<String>,
)

data class MotionGroupObservation(
    val motionGroupId: String,
    val decodedFrameId: String,
    val presentationTimeUs: Long,
    val supportingTrackletIds: List<String>,
    val centerXPx: Double,
    val centerYPx: Double,
    val extentRadiusPx: Double,
    val residualMotionXPx: Double,
    val residualMotionYPx: Double,
    val coherenceScore: Double,
    val coherenceSemantics: String,
    val sourceRoleScores: Map<MotionSourceRole, Double>,
    val weightSemantics: Gate3WeightSemantics,
    val visualOverlapGroupIds: List<String>,
)

data class BodyStateObservation(
    val decodedFrameId: String,
    val presentationTimeUs: Long,
    val visibilityState: VisibilityState,
    val locationObserved: Boolean,
    val centerXPx: Double?,
    val centerYPx: Double?,
    val inferredExtentRadiusPx: Double?,
    val locationIntervalRadiusPx: Double?,
    val supportingMotionGroupIds: List<String>,
    val stateSemantics: String,
)

data class AnonymousBodyHypothesis(
    val bodyHypothesisId: String,
    val supportingTrackletIds: List<String>,
    val supportingMotionGroupIds: List<String>,
    val firstPresentationTimeUs: Long,
    val lastPresentationTimeUs: Long,
    val bodyStates: List<BodyStateObservation>,
    val birthReason: BodyBirthReason,
    val terminationReason: BodyTerminationReason,
    val membershipScore: Double,
    val membershipScoreSemantics: String,
    val roleScores: Map<MotionSourceRole, Double>,
    val weightSemantics: Gate3WeightSemantics,
    val identityIdentifiability: Gate3Identifiability,
    val competingBodyHypothesisIds: List<String>,
)

data class IdentityLinkCandidate(
    val identityLinkId: String,
    val predecessorBodyHypothesisId: String,
    val successorBodyHypothesisId: String,
    val temporalGapUs: Long,
    val predictedPositionResidualPx: Double?,
    val velocityContinuityResidualPxPerSecond: Double?,
    val appearanceDissimilarityScore: Double?,
    val scaleChangeRatio: Double?,
    val relativeScore: Double,
    val evidence: List<String>,
)

data class GlobalIdentityHypothesis(
    val globalIdentityHypothesisId: String,
    val selectedIdentityLinkIds: List<String>,
    val unassignedBodyHypothesisIds: List<String>,
    val relativeScore: Double,
    val weightSemantics: Gate3WeightSemantics,
    val identifiability: Gate3Identifiability,
    /** Topology-local persistent anonymous identity for each Gate 3 body segment. */
    val bodyIdentityMapping: Map<String, String> = emptyMap(),
    /** Tracklet, motion-group, and body-state observations supporting this topology. */
    val supportingObservationIds: List<String> = emptyList(),
    /** Deterministic pruning records relevant to the retained hypothesis set. */
    val pruningProvenance: List<String> = emptyList(),
    /** Shared evidence groups; equal IDs mean dependence must be retained downstream. */
    val dependencyGroupIds: List<String> = emptyList(),
)

data class PruningDiagnostic(
    val hypothesisId: String,
    val reason: String,
    val relativeScore: Double,
    val deterministicRank: Int,
)

data class Gate3Diagnostic(
    val code: String,
    val severity: String,
    val message: String,
    val decodedFrameId: String? = null,
    val relatedIds: List<String> = emptyList(),
)

data class Gate3Performance(
    val decodedFrameCount: Int,
    val analyzedFrameCount: Int,
    val totalRuntimeMillis: Long,
    val maximumObservedJavaHeapBytes: Long?,
    val maximumEstimatedScratchBytes: Long,
    val framesDownsampled: Int,
)

data class AnonymousBodyObservationProduct(
    val schemaName: String = GATE3_PRODUCT_SCHEMA_NAME,
    val schemaVersion: String = GATE3_PRODUCT_SCHEMA_VERSION,
    val algorithmId: String = GATE3_ALGORITHM_ID,
    val algorithmVersion: String = GATE3_ALGORITHM_VERSION,
    val source: Gate3SourceRef,
    val configuration: Gate3AnalysisConfiguration,
    val decodedFrames: List<DecodedFrameObservation>,
    val featureObservationsArtifact: Gate3DerivedArtifactRef,
    val tracklets: List<Tracklet>,
    val globalMotion: List<GlobalMotionEvidence>,
    val motionGroups: List<MotionGroupObservation>,
    val bodyHypotheses: List<AnonymousBodyHypothesis>,
    val identityLinkCandidates: List<IdentityLinkCandidate>,
    val globalIdentityHypotheses: List<GlobalIdentityHypothesis>,
    val identityWeightSemantics: Gate3WeightSemantics,
    val bodyCountMinimum: Int,
    val bodyCountMaximum: Int,
    val bodyCountIdentifiability: Gate3Identifiability,
    val bodyCountScope: Gate3BodyCountScope = Gate3BodyCountScope.ADMITTED_VISUAL_HYPOTHESES_ONLY,
    val pruningDiagnostics: List<PruningDiagnostic>,
    val diagnostics: List<Gate3Diagnostic>,
    val performance: Gate3Performance,
    val validationStatus: Gate3ValidationStatus,
)
