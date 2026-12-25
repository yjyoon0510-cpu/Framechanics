package org.framechanics.app.gate4.worldstate

const val GENERALIZED_GATE4_SCHEMA = "org.framechanics.generalized_event_cause_mixture"
const val GENERALIZED_GATE4_VERSION = "1.0.0"
const val GENERALIZED_GATE4_ALGORITHM_ID = "org.framechanics.gate4.covariance_aware_world_scoped_change_graph"
const val GENERALIZED_GATE4_ALGORITHM_VERSION = "1.0.0"
const val GENERALIZED_GATE4_TO_GATE5_SCHEMA = "org.framechanics.generalized_event_to_mechanics_handoff"
const val GENERALIZED_GATE4_TO_GATE5_VERSION = "1.0.0"

enum class EventWeightSemantics { RELATIVE_SCORE_NOT_PROBABILITY }
enum class GeneralizedGate4Status { BOUNDED_MIXTURE, NOT_IDENTIFIABLE, INSUFFICIENT_DATA, MODEL_INADEQUATE, INVALID_INPUT }
enum class EventIdentifiability { WEAKLY_IDENTIFIABLE, MODEL_DEPENDENT, NOT_IDENTIFIABLE, INSUFFICIENT_DATA }
enum class EventPresenceKind { NO_EVENT, EVENT_CANDIDATE, INSUFFICIENT_DATA, MODEL_INADEQUATE }
enum class EventCauseKind {
    NO_PHYSICAL_INTERACTION_SUPPORTED,
    BODY_BODY_INTERACTION_CANDIDATE,
    BODY_ENVIRONMENT_INTERACTION_CANDIDATE,
    MULTI_BODY_INTERACTION_CANDIDATE,
    SIMULTANEOUS_OR_OVERLAPPING_EVENTS,
    PROLONGED_INTERACTION_CANDIDATE,
    EXTERNAL_IMPULSE_OR_FORCE_CANDIDATE,
    SUPPORT_CONSTRAINT_CHANGE,
    SLIDING_OR_ROLLING_TRANSITION_CANDIDATE,
    DEFORMATION_INTERVAL_CANDIDATE,
    VISIBILITY_OR_OCCLUSION_ARTIFACT,
    TRACKING_OR_IDENTITY_ARTIFACT,
    CAMERA_MODEL_ARTIFACT,
    DEPTH_OR_PARALLAX_ARTIFACT,
    NUISANCE_MOTION_EXPLANATION,
    EVENT_ORDER_UNRESOLVED,
    CAUSE_NOT_IDENTIFIABLE,
    MODEL_INADEQUATE,
}
enum class EventEvidenceKind { NORMALIZED_MOTION_CHANGE, VISIBILITY_TRANSITION, PROJECTED_MERGE_OR_SPLIT, MODEL_INADEQUACY }
enum class EventDurationRegime { BRIEF_OR_IMPULSIVE_CANDIDATE, PROLONGED_CANDIDATE, SUSTAINED_CONSTRAINT_CANDIDATE, UNRESOLVED_DURATION, NOT_APPLICABLE }
enum class EventParticipantKind { BODY, ENVIRONMENT_OR_SUPPORT, UNOBSERVED_PARTICIPANT, UNRESOLVED_EXTERNAL, NONE }
enum class ParticipantCompleteness { COMPLETE_UNDER_WORLD_HYPOTHESIS, POSSIBLY_MISSING_PARTICIPANT, NOT_IDENTIFIABLE, NOT_APPLICABLE }
enum class EventOrdering { NOT_APPLICABLE, RESOLVED_SEPARATE_INTERVALS, SIMULTANEOUS_OR_OVERLAPPING, UNRESOLVED }
enum class RelativeMotionRelation { APPROACHING, SEPARATING, TANGENTIAL_OR_STATIONARY, NOT_IDENTIFIABLE }

data class GeneralizedEventConfiguration(
    val maximumEventHypotheses: Int,
    val maximumEventsPerWorldHypothesis: Int,
    val minimumObservedVelocityStates: Int,
    /** Predeclared squared Mahalanobis change threshold, not a raw pixel-speed threshold. */
    val changeSquaredMahalanobisLimit: Double,
    val simultaneityToleranceUs: Long,
    val maximumCandidateGapUs: Long,
    val prolongedMinimumDurationUs: Long,
    val maximumWorkingStates: Int,
)

data class EventTimeInterval(
    val earliestPlausibleOnsetUs: Long,
    val latestPlausibleOnsetUs: Long,
    val minimumDurationUs: Long,
    val maximumDurationUs: Long,
    val preObservationIds: List<String>,
    val postObservationIds: List<String>,
    val exposureDurationUs: Long?,
    val rollingShutterSkewUs: Long?,
    val timingSemantics: String,
    val missingObservationSupport: Boolean,
)

data class EventChangeEvidence(
    val evidenceId: String,
    val evidenceKind: EventEvidenceKind,
    val bodySegmentId: String?,
    val cameraHypothesisId: String,
    val preStatePresentationTimeUs: Long?,
    val postStatePresentationTimeUs: Long?,
    val deltaImageVelocityPxPerSecond: List<Double>?,
    val deltaVelocityCovariancePx2PerSecond2: List<List<Double>>?,
    val squaredMahalanobisChange: Double?,
    val relativeMotion: RelativeMotionRelation,
    val supportingObservationIds: List<String>,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
    val diagnostics: List<String>,
)

data class EventPresenceAlternative(
    val presence: EventPresenceKind,
    val relativeScore: Double,
    val weightSemantics: EventWeightSemantics,
    val evidenceIds: List<String>,
    val diagnostics: List<String>,
)

data class EventParticipantAlternative(
    val alternativeId: String,
    val participantIds: List<String>,
    val participantKinds: List<EventParticipantKind>,
    val completeness: ParticipantCompleteness,
    val relativeScore: Double,
    val weightSemantics: EventWeightSemantics,
    val evidenceIds: List<String>,
)

data class EventCauseAlternative(
    val cause: EventCauseKind,
    val relativeScore: Double,
    val weightSemantics: EventWeightSemantics,
    val evidenceIds: List<String>,
    val assumptions: List<String>,
)

data class WorldScopedEventHypothesis(
    val eventHypothesisId: String,
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val identityTopologyId: String,
    val timing: EventTimeInterval,
    val evidence: List<EventChangeEvidence>,
    val presenceAlternatives: List<EventPresenceAlternative>,
    val participantAlternatives: List<EventParticipantAlternative>,
    val causeAlternatives: List<EventCauseAlternative>,
    val durationRegime: EventDurationRegime,
    val ordering: EventOrdering,
    val identifiability: EventIdentifiability,
    val modelAdequacy: String,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
    val diagnostics: List<String>,
)

data class WorldEventMixture(
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val identityTopologyId: String,
    val bodyCount: Int,
    val bodySegmentIds: List<String>,
    val nuisanceSegmentIds: List<String>,
    val eventCountMinimum: Int,
    val eventCountMaximum: Int,
    val baselinePresenceAlternatives: List<EventPresenceAlternative>,
    val events: List<WorldScopedEventHypothesis>,
    val orderingAlternatives: List<EventOrderAlternative>,
    val identifiability: EventIdentifiability,
    val relativeScore: Double,
    val weightSemantics: EventWeightSemantics,
    val diagnostics: List<String>,
)

data class EventOrderAlternative(
    val firstEventHypothesisId: String,
    val secondEventHypothesisId: String,
    val ordering: EventOrdering,
    val relativeScore: Double,
    val weightSemantics: EventWeightSemantics,
    val diagnostics: List<String>,
)

data class EventPruningRecord(
    val hypothesisId: String,
    val deterministicRank: Int,
    val relativeScore: Double,
    val reason: String,
    val lineageNodeIds: List<String>,
)

data class GeneralizedGate4Performance(
    val inputWorldHypothesisCount: Int,
    val inputStateCount: Int,
    val generatedEventHypothesisCount: Int,
    val retainedEventHypothesisCount: Int,
    val prunedEventHypothesisCount: Int,
    val estimatedStateBytes: Long,
    val runtimeNanos: Long,
)

data class GeneralizedGate4Product(
    val status: GeneralizedGate4Status,
    val sourceWorldStateNodeId: String,
    val sourceWorldStateSha256: String,
    val worldMixtures: List<WorldEventMixture>,
    val pruningRecords: List<EventPruningRecord>,
    val diagnostics: List<String>,
    val performance: GeneralizedGate4Performance,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
    val schemaName: String = GENERALIZED_GATE4_SCHEMA,
    val schemaVersion: String = GENERALIZED_GATE4_VERSION,
    val algorithmId: String = GENERALIZED_GATE4_ALGORITHM_ID,
    val algorithmVersion: String = GENERALIZED_GATE4_ALGORITHM_VERSION,
    val validationStatus: String = "SYNTHETICALLY_VERIFIED",
)

data class MechanicsAdmissibilityRecord(
    val eventHypothesisId: String,
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val identityTopologyId: String,
    val participantCompleteness: ParticipantCompleteness,
    val eventIsolationStatus: String,
    val unresolvedAdditionalInteractions: Boolean,
    val supportInteractionStatus: String,
    val eventDurationRegime: EventDurationRegime,
    val prePostStateSupportStatus: String,
    val metricScaleStatus: String,
    val interactionGeometryStatus: String,
    val mechanicsAdmissible: Boolean,
    val refusalReasons: List<String>,
)
