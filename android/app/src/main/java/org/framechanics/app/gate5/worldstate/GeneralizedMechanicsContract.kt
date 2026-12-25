package org.framechanics.app.gate5.worldstate

import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.uncertainty.PropagationMethod

const val GENERALIZED_MECHANICS_EVIDENCE_SCHEMA = "org.framechanics.generalized_mechanics_evidence"
const val GENERALIZED_MECHANICS_EVIDENCE_VERSION = "1.0.0"
const val GENERALIZED_MECHANICS_SCHEMA = "org.framechanics.generalized_conditional_mechanics_mixture"
const val GENERALIZED_MECHANICS_VERSION = "1.0.0"
const val GENERALIZED_MECHANICS_ALGORITHM_ID = "org.framechanics.gate5.conditional_rigid_multicontact_inverse"
const val GENERALIZED_MECHANICS_ALGORITHM_VERSION = "1.0.0"
const val GENERALIZED_MECHANICS_TO_GATE6_SCHEMA = "org.framechanics.mechanics_to_acoustic_event_handoff"
const val GENERALIZED_MECHANICS_TO_GATE7_SCHEMA = "org.framechanics.mechanics_to_global_inference_handoff"
const val GENERALIZED_MECHANICS_HANDOFF_VERSION = "1.0.0"

enum class MechanicsWeightSemantics { RELATIVE_SCORE_NOT_PROBABILITY }
enum class GeneralizedMechanicsStatus { CONDITIONAL_MIXTURE, NO_ADMISSIBLE_MECHANICS_MODEL, NOT_IDENTIFIABLE, MODEL_INADEQUATE, INVALID_INPUT }
enum class ConditionalMechanicsModel {
    NO_ADMISSIBLE_MECHANICS_MODEL,
    ISOLATED_IMPULSIVE_PAIR,
    IMPULSIVE_WITH_EXTERNAL_IMPULSE,
    BODY_ENVIRONMENT_IMPULSE,
    MULTI_BODY_IMPULSE,
    SIMULTANEOUS_MULTI_CONTACT,
    PROLONGED_CONTACT,
    SLIDING_CONTACT,
    STICKING_CONTACT,
    ROLLING_CONSTRAINT,
    SUPPORT_CONSTRAINED,
    DEFORMATION_SIGNIFICANT,
    CONTACT_GEOMETRY_UNRESOLVED,
    PARTICIPANTS_INCOMPLETE,
    MODEL_INADEQUATE,
}
enum class MechanicsDurationRegime { BRIEF_IMPULSIVE, PROLONGED, SUSTAINED_CONSTRAINT, UNRESOLVED }
enum class MechanicsContactRegime { FRICTIONLESS, SLIDING, STICKING, ROLLING, UNRESOLVED }
enum class MechanicsIsolationStatus { ESTABLISHED_CONDITIONALLY, EXTERNAL_OR_SUPPORT_REMAINS, NOT_ESTABLISHED }
enum class MechanicsCompleteness { COMPLETE_CONDITIONALLY, POSSIBLY_MISSING, NOT_IDENTIFIABLE }
enum class MechanicsModelAdequacy { ADEQUATE_CONDITIONALLY, INADEQUATE, NOT_EVALUATED }
enum class MechanicsEvidenceClass { PHYSICAL_MEASUREMENT, SYNTHETIC_TEST }

data class LengthVectorMetres(val x: Double, val y: Double, val z: Double)
data class LinearVelocityMetresPerSecond(val x: Double, val y: Double, val z: Double)
data class AngularVelocityRadiansPerSecond(val x: Double, val y: Double, val z: Double)
data class ImpulseNewtonSeconds(val x: Double, val y: Double, val z: Double)
data class AngularImpulseNewtonMetreSeconds(val x: Double, val y: Double, val z: Double)
data class InertiaDiagonalKilogramMetresSquared(val xx: Double, val yy: Double, val zz: Double)

data class MechanicsBodyState(
    val bodyId: String,
    val positionBeforeMetres: LengthVectorMetres?,
    val positionAfterMetres: LengthVectorMetres?,
    val linearVelocityBefore: LinearVelocityMetresPerSecond?,
    val linearVelocityAfter: LinearVelocityMetresPerSecond?,
    val angularVelocityBefore: AngularVelocityRadiansPerSecond?,
    val angularVelocityAfter: AngularVelocityRadiansPerSecond?,
    val orientationBeforeQuaternionWxyz: List<Double>?,
    val orientationAfterQuaternionWxyz: List<Double>?,
    val massKilograms: Double?,
    val inertiaDiagonal: InertiaDiagonalKilogramMetresSquared?,
    val centreOfMassStatus: String,
)

data class MechanicsContactGeometry(
    val contactId: String,
    val participantAId: String,
    val participantBId: String,
    val participantBIsEnvironment: Boolean,
    val pointFromComAMetres: LengthVectorMetres?,
    val pointFromComBMetres: LengthVectorMetres?,
    /** Unit normal directed from participant A toward participant B. */
    val normalAtoB: List<Double>?,
    val tangentBasis: List<List<Double>>,
    val possibleContactLocationCount: Int,
    val regimes: List<MechanicsContactRegime>,
    val normalStandardDeviationRadians: Double?,
    val pointStandardDeviationMetres: Double?,
)

data class MechanicsModelScopeEvidence(
    val participantCompleteness: MechanicsCompleteness,
    val isolationStatus: MechanicsIsolationStatus,
    val unresolvedAdditionalContacts: Boolean,
    val supportInteractionStatus: String,
    val externalImpulseStatus: String,
    val durationRegime: MechanicsDurationRegime,
    val deformationStatus: String,
    val eventOrderingStatus: String,
    val metricScaleStatus: String,
)

data class MechanicsCovarianceBlock(
    val componentIds: List<String>,
    val covariance: List<List<Double>>,
    val unitSemantics: String,
)

data class GeneralizedMechanicsEvidence(
    val evidenceId: String,
    val sessionId: String,
    val sourceGeneralizedGate4NodeId: String,
    val sourceEventNodeId: String,
    val eventHypothesisId: String,
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val identityTopologyId: String,
    val coordinateFrameId: String,
    val clockDomainId: String,
    val bodies: List<MechanicsBodyState>,
    val contacts: List<MechanicsContactGeometry>,
    val modelScope: MechanicsModelScopeEvidence,
    val stateCovariance: MechanicsCovarianceBlock,
    val sourceEvidenceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val assumptions: List<String>,
    val evidenceClass: MechanicsEvidenceClass,
    val validationStatus: String,
    val artifactSha256: String,
    internal val artifactCanonicalPath: String,
)

data class MechanicsQuantity(
    val quantityId: String,
    val bodyIds: List<String>,
    val contactId: String?,
    val scalarValue: Double?,
    val vectorValue: List<Double>?,
    val lowerBound: Double?,
    val upperBound: Double?,
    val standardDeviation: Double?,
    val unit: String,
    val identifiability: ScientificIdentifiabilityStatus,
    val uncertaintyMethod: PropagationMethod?,
    val dependencyGroupIds: List<String>,
    val assumptions: List<String>,
    val diagnostics: List<String>,
)

data class MechanicsGauge(
    val gaugeId: String,
    val parameterIds: List<String>,
    val dimensionlessDirection: List<Double>,
    val status: ScientificIdentifiabilityStatus,
    val diagnostics: List<String>,
)

data class MechanicsResidualDiagnostic(
    val residualId: String,
    val normalizedMagnitude: Double?,
    val interpretationAlternatives: List<String>,
    val status: MechanicsModelAdequacy,
)

data class ConditionalMechanicsHypothesis(
    val mechanicsHypothesisId: String,
    val sourceEventHypothesisId: String,
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val identityTopologyId: String,
    val model: ConditionalMechanicsModel,
    val participantIds: List<String>,
    val contactIds: List<String>,
    val quantities: List<MechanicsQuantity>,
    val gauges: List<MechanicsGauge>,
    val residuals: List<MechanicsResidualDiagnostic>,
    val identifiability: ScientificIdentifiabilityStatus,
    val modelAdequacy: MechanicsModelAdequacy,
    val relativeScore: Double,
    val weightSemantics: MechanicsWeightSemantics,
    val dependencyGroupIds: List<String>,
    val assumptions: List<String>,
    val diagnostics: List<String>,
)

data class EventConditionalMechanicsMixture(
    val sourceEventHypothesisId: String,
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val identityTopologyId: String,
    val hypotheses: List<ConditionalMechanicsHypothesis>,
    val identifiability: ScientificIdentifiabilityStatus,
    val diagnostics: List<String>,
)

data class GeneralizedMechanicsPerformance(
    val eventCount: Int,
    val evidenceCount: Int,
    val generatedHypothesisCount: Int,
    val retainedHypothesisCount: Int,
    val prunedHypothesisCount: Int,
    val estimatedStateBytes: Long,
    val runtimeNanos: Long,
)

data class GeneralizedMechanicsProduct(
    val sourceGeneralizedGate4NodeId: String,
    val sourceGeneralizedGate4Sha256: String,
    val status: GeneralizedMechanicsStatus,
    val eventMixtures: List<EventConditionalMechanicsMixture>,
    val performance: GeneralizedMechanicsPerformance,
    val diagnostics: List<String>,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
    val schemaName: String = GENERALIZED_MECHANICS_SCHEMA,
    val schemaVersion: String = GENERALIZED_MECHANICS_VERSION,
    val algorithmId: String = GENERALIZED_MECHANICS_ALGORITHM_ID,
    val algorithmVersion: String = GENERALIZED_MECHANICS_ALGORITHM_VERSION,
    val validationStatus: String = "ANALYTICALLY_VERIFIED",
)

data class GeneralizedMechanicsConfiguration(
    val maximumHypothesesPerEvent: Int,
    val maximumTotalHypotheses: Int,
    val maximumWorkingBodies: Int,
    val maximumWorkingContacts: Int,
    /** Dimensionless residual threshold declared for the analytic/synthetic envelope. */
    val maximumNormalizedBalanceResidual: Double,
    /** Dimensionless signal-to-uncertainty requirement for a restitution denominator. */
    val minimumApproachSignalToNoise: Double,
    val maximumNormalizedLinearityRemainder: Double,
    val maximumNormalizedSlopeAsymmetry: Double,
)
