package org.framechanics.app.gate6.association

import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.ScientificLineageContext

const val GENERALIZED_AV_CLOCK_EVIDENCE_SCHEMA = "org.framechanics.generalized_audiovisual_clock_evidence"
const val GENERALIZED_AV_PROPAGATION_EVIDENCE_SCHEMA = "org.framechanics.generalized_acoustic_propagation_evidence"
const val GENERALIZED_AV_ASSOCIATION_SCHEMA = "org.framechanics.generalized_audiovisual_association_mixture"
const val GENERALIZED_AV_TO_MODAL_SCHEMA = "org.framechanics.generalized_audiovisual_to_modal_handoff"
const val GENERALIZED_AV_VERSION = "1.0.0"
const val GENERALIZED_AV_ALGORITHM_ID = "org.framechanics.gate6.generalized_audiovisual_association"
const val GENERALIZED_AV_ALGORITHM_VERSION = "1.0.0"

enum class AudiovisualClockRelationKind { IDENTICAL_DOMAIN, DOCUMENTED_COMPARABLE, AFFINE_MEASURED, UNSUPPORTED, NOT_IDENTIFIABLE }
enum class ClockResetState { NO_RESET_SUPPORTED, RESET_OR_DISCONTINUITY_POSSIBLE, RESET_ESTABLISHED }
enum class EmissionDelayKind { EFFECTIVELY_IMMEDIATE_INTERVAL, DELAYED_STRUCTURAL, SUPPORT_MEDIATED, NO_ACOUSTIC_EMISSION, NOT_IDENTIFIABLE }
enum class AudiovisualSourceRole { BODY_CANDIDATE, CONTACT_REGION_CANDIDATE, SUPPORT_OR_ENVIRONMENT, HIDDEN_OR_OFFSCREEN, UNRELATED_SOURCE, SOURCE_NOT_IDENTIFIABLE }
enum class AudiovisualAssociationStatus {
    BOUNDED_MIXTURE,
    MULTIPLE_ASSOCIATIONS,
    ASSOCIATION_NOT_IDENTIFIABLE,
    NO_ACOUSTIC_COUNTERPART_SUPPORTED,
    NO_VISUAL_SOURCE_SUPPORTED,
    CLOCK_RELATION_NOT_IDENTIFIABLE,
    INSUFFICIENT_DATA,
    MODEL_INADEQUATE,
}
enum class AudiovisualTopologyStatus { ASSOCIATED_CONDITIONALLY, MULTIPLE_ASSOCIATIONS, ALL_NULL, NOT_IDENTIFIABLE }
enum class AudiovisualWeightSemantics { RELATIVE_SCORE_NOT_PROBABILITY }

data class AudiovisualClockHypothesis(
    val hypothesisId: String,
    val kind: AudiovisualClockRelationKind,
    val offsetSeconds: Double?,
    val driftFraction: Double?,
    val offsetStandardDeviationSeconds: Double?,
    val driftStandardDeviation: Double?,
    val validVisualTimeSeconds: ClosedFloatingPointRange<Double>?,
    val resetState: ClockResetState,
    val independentlyCalibrated: Boolean,
    val relativeScore: Double,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class AudiovisualClockEvidence(
    val evidenceId: String,
    val sessionId: String,
    val sourceAcousticNodeId: String,
    val visualClockDomainId: String,
    val audioClockDomainId: String,
    val hypotheses: List<AudiovisualClockHypothesis>,
    val sourceEvidenceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val evidenceClass: EvidenceClass,
    val validationStatus: String,
    internal val canonicalPath: String,
    internal val artifactSha256: String,
)

data class AcousticPropagationHypothesis(
    val hypothesisId: String,
    val delaySeconds: ClosedFloatingPointRange<Double>?,
    val distanceMetres: ClosedFloatingPointRange<Double>?,
    val soundSpeedMetresPerSecond: ClosedFloatingPointRange<Double>?,
    val microphoneLocationState: String,
    val sourceLocations: List<String>,
    val sourceRoles: List<AudiovisualSourceRole>,
    val independentlyCalibrated: Boolean,
    val identifiability: ScientificIdentifiabilityStatus,
    val relativeScore: Double,
    val dependencyGroupIds: List<String>,
    val assumptions: List<String>,
    val diagnostics: List<String>,
)

data class AcousticEmissionHypothesis(
    val hypothesisId: String,
    val kind: EmissionDelayKind,
    val delaySeconds: ClosedFloatingPointRange<Double>?,
    val independentlyCalibrated: Boolean,
    val relativeScore: Double,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class AcousticPropagationEvidence(
    val evidenceId: String,
    val sessionId: String,
    val sourceAcousticNodeId: String,
    val propagationHypotheses: List<AcousticPropagationHypothesis>,
    val emissionHypotheses: List<AcousticEmissionHypothesis>,
    val sourceEvidenceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val evidenceClass: EvidenceClass,
    val validationStatus: String,
    internal val canonicalPath: String,
    internal val artifactSha256: String,
)

internal class AdmittedAudiovisualAssociationEvidence private constructor(
    val boundary: GeneralizedAudiovisualAssociationInput,
    val clock: AudiovisualClockEvidence,
    val propagation: AcousticPropagationEvidence,
    val visualEventEvidenceJson: String,
    val context: ScientificLineageContext,
) {
    companion object { internal fun verified(boundary: GeneralizedAudiovisualAssociationInput, clock: AudiovisualClockEvidence,
        propagation: AcousticPropagationEvidence, visual: String, context: ScientificLineageContext) =
        AdmittedAudiovisualAssociationEvidence(boundary, clock, propagation, visual, context) }
}

data class AudiovisualTimingGauge(
    val parameterIds: List<String>,
    val dimensionlessNullDirections: List<List<Double>>,
    val identifiableCombination: String,
    val individualStatus: ScientificIdentifiabilityStatus,
    val diagnostics: List<String>,
)

data class AudiovisualAssociationEdge(
    val edgeId: String,
    val visualEventIds: List<String>,
    val acousticTransientIds: List<String>,
    val clockHypothesisId: String,
    val propagationHypothesisId: String,
    val emissionHypothesisId: String,
    val predictedAudioOnsetSeconds: ClosedFloatingPointRange<Double>?,
    val observedAudioOnsetSeconds: ClosedFloatingPointRange<Double>?,
    val combinedStandardUncertaintySeconds: Double?,
    val temporallyCompatible: Boolean,
    val sourceRoles: List<AudiovisualSourceRole>,
    val relativeScore: Double,
    val identifiability: ScientificIdentifiabilityStatus,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class AudiovisualAssociationTopology(
    val topologyId: String,
    val edgeIds: List<String>,
    val unmatchedVisualEventIds: List<String>,
    val unmatchedAcousticTransientIds: List<String>,
    val unrelatedAcousticTransientIds: List<String>,
    val clockHypothesisId: String?,
    val status: AudiovisualTopologyStatus,
    val relativeScore: Double,
    val weightSemantics: AudiovisualWeightSemantics,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class AudiovisualPruningRecord(val hypothesisId: String, val deterministicRank: Int, val relativeScore: Double, val reason: String)
data class AudiovisualAssociationPerformance(
    val visualEventCount: Int, val acousticTransientCount: Int, val clockHypothesisCount: Int,
    val generatedEdgeCount: Int, val retainedEdgeCount: Int, val generatedTopologyCount: Int,
    val retainedTopologyCount: Int, val prunedTopologyCount: Int, val estimatedStateBytes: Long, val runtimeNanos: Long,
)

data class GeneralizedAudiovisualAssociationProduct(
    val sourceVisualEventMixtureNodeId: String,
    val sourceVisualEventMixtureSha256: String,
    val sourceAcousticNodeId: String,
    val sourceAcousticSha256: String,
    val clockEvidenceId: String,
    val propagationEvidenceId: String,
    val clockHypotheses: List<AudiovisualClockHypothesis>,
    val propagationHypotheses: List<AcousticPropagationHypothesis>,
    val emissionHypotheses: List<AcousticEmissionHypothesis>,
    val status: AudiovisualAssociationStatus,
    val edges: List<AudiovisualAssociationEdge>,
    val topologies: List<AudiovisualAssociationTopology>,
    val timingGauges: List<AudiovisualTimingGauge>,
    val pruningRecords: List<AudiovisualPruningRecord>,
    val identifiability: ScientificIdentifiabilityStatus,
    val modelAdequacy: String,
    val performance: AudiovisualAssociationPerformance,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
    val schemaName: String = GENERALIZED_AV_ASSOCIATION_SCHEMA,
    val schemaVersion: String = GENERALIZED_AV_VERSION,
    val algorithmId: String = GENERALIZED_AV_ALGORITHM_ID,
    val algorithmVersion: String = GENERALIZED_AV_ALGORITHM_VERSION,
    val validationStatus: String = "SYNTHETICALLY_VERIFIED",
)

data class AudiovisualAssociationConfiguration(
    val maximumCandidateEdges: Int,
    val maximumTopologies: Int,
    val maximumEdgesPerTopology: Int,
    val maximumWorkingHypotheses: Int,
    val nullBranchRelativeScore: Double,
)

internal class LineageBoundAudiovisualAssociationProduct private constructor(
    val productJson: String, val resultNodeId: String, val product: GeneralizedAudiovisualAssociationProduct,
    val admitted: AdmittedAudiovisualAssociationEvidence, val context: ScientificLineageContext,
) {
    companion object { internal fun verified(json: String, node: String, product: GeneralizedAudiovisualAssociationProduct,
        admitted: AdmittedAudiovisualAssociationEvidence, context: ScientificLineageContext) =
        LineageBoundAudiovisualAssociationProduct(json, node, product, admitted, context) }
}

class GeneralizedAudiovisualToModalHandoff private constructor(
    val schemaName: String, val schemaVersion: String, val sourceAssociationNodeId: String, val sourceAssociationSha256: String,
    val eventAcousticCandidateJson: String, val diagnostics: List<String>, internal val lineageContext: ScientificLineageContext,
) {
    companion object { internal fun verified(node: String, digest: String, payload: String, diagnostics: List<String>, context: ScientificLineageContext) =
        GeneralizedAudiovisualToModalHandoff(GENERALIZED_AV_TO_MODAL_SCHEMA, GENERALIZED_AV_VERSION, node, digest, payload, diagnostics, context) }
}
