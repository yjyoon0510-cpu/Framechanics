package org.framechanics.app.gate4.contract

import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.contract.Gate3ValidationStatus
import org.framechanics.app.gate3.contract.Gate3WeightSemantics

const val GATE4_PRODUCT_SCHEMA_NAME = "org.framechanics.event_contact_graph"
const val GATE4_PRODUCT_SCHEMA_VERSION = "2.0.0"
const val GATE4_ALGORITHM_ID = "org.framechanics.gate4.candidate_event_hypergraph"
const val GATE4_ALGORITHM_VERSION = "1.1.0"

enum class Gate4ValidationStatus {
    IMPLEMENTED_PENDING_PHYSICAL_VALIDATION,
    ANALYTICALLY_VERIFIED,
    SYNTHETICALLY_VERIFIED,
    REFERENCE_VERIFIED,
    PHYSICALLY_VERIFIED,
    EXPERIMENTALLY_VALIDATED,
    UNVERIFIED,
    KNOWN_INVALID,
}

enum class EventCause {
    NO_PHYSICAL_CONTACT_SUPPORTED,
    BODY_ENVIRONMENT_CONTACT_CANDIDATE,
    BODY_BODY_CONTACT_CANDIDATE,
    JOINT_MULTIBODY_CONTACT_CANDIDATE,
    OCCLUSION_OR_TRACKING_ARTIFACT,
    CAMERA_MODEL_ERROR,
    EXTERNAL_OR_COMMON_CAUSE,
    UNRESOLVED,
}

enum class EventParticipantKind { BODY, ENVIRONMENT, UNRESOLVED_EXTERNAL }

enum class EventOrderingStatus { NOT_APPLICABLE, ORDER_RESOLVED, UNRESOLVED_SIMULTANEOUS_OR_ORDER }

data class Gate4AnalysisConfiguration(
    val minimumVelocityChangePxPerSecond: Double = 50.0,
    val temporalClusteringUs: Long = 100_000L,
    val orderingResolutionUs: Long = 100_000L,
    val nearPassDistanceMultiplier: Double = 1.25,
    val deterministicSeed: Long = 0L,
)

data class Gate4SourceRef(
    val sessionId: String,
    val gate1ManifestSha256: String,
    val gate2ObservationIndexSha256: String,
    val gate3SchemaName: String,
    val gate3SchemaVersion: String,
    val gate3AlgorithmId: String,
    val gate3AlgorithmVersion: String,
    val gate3ValidationStatus: Gate3ValidationStatus,
)

data class EventParticipantHypothesis(
    val participantId: String,
    val kind: EventParticipantKind,
    val role: String,
)

data class Gate4IdentityTopology(
    val topologyId: String,
    val bodyIdentityMapping: Map<String, String>,
    val selectedIdentityLinkIds: List<String>,
    val unassignedBodyHypothesisIds: List<String>,
    val supportingObservationIds: List<String>,
    val relativeWeight: Double,
    val weightSemantics: Gate3WeightSemantics,
    val identifiability: Gate3Identifiability,
    val pruningProvenance: List<String>,
    val dependencyGroupIds: List<String>,
)

data class TopologyParticipantAlternative(
    val topologyId: String,
    val participants: List<EventParticipantHypothesis>,
)

data class EventCauseHypothesis(
    val cause: EventCause,
    val relativeScore: Double,
    val evidence: List<String>,
)

data class CandidateContactHyperedge(
    val contactHypothesisId: String,
    val participantIds: List<String>,
    val candidateLaw: String,
    val isPhysicalContactEstablished: Boolean,
    val absenceReason: String,
)

data class EventHypothesis(
    val eventHypothesisId: String,
    val startPresentationTimeUs: Long,
    val endPresentationTimeUs: Long,
    val supportingBodyStateRefs: List<String>,
    val participantAlternatives: List<List<EventParticipantHypothesis>>,
    val causeHypotheses: List<EventCauseHypothesis>,
    val contactHyperedges: List<CandidateContactHyperedge>,
    val orderingStatus: EventOrderingStatus,
    val identifiability: Gate3Identifiability,
    val weightSemantics: Gate3WeightSemantics,
    val diagnostics: List<String>,
    val supportingIdentityTopologyIds: List<String> = emptyList(),
    val topologyParticipantAlternatives: List<TopologyParticipantAlternative> = emptyList(),
)

data class EventContactGraphProduct(
    val schemaName: String = GATE4_PRODUCT_SCHEMA_NAME,
    val schemaVersion: String = GATE4_PRODUCT_SCHEMA_VERSION,
    val algorithmId: String = GATE4_ALGORITHM_ID,
    val algorithmVersion: String = GATE4_ALGORITHM_VERSION,
    val source: Gate4SourceRef,
    val configuration: Gate4AnalysisConfiguration,
    val events: List<EventHypothesis>,
    val identityTopologies: List<Gate4IdentityTopology> = emptyList(),
    val diagnostics: List<String>,
    val validationStatus: Gate4ValidationStatus,
)
