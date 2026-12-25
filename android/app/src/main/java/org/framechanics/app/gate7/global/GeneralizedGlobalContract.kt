package org.framechanics.app.gate7.global

import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus

const val GENERALIZED_GLOBAL_SCHEMA = "org.framechanics.gate7.generalized_global_shared_latent_mixture"
const val GENERALIZED_GLOBAL_VERSION = "1.1.0"
const val GENERALIZED_GLOBAL_ALGORITHM_ID = "org.framechanics.gate7.lineage_bound_factor_hypothesis_inference"
const val GENERALIZED_GLOBAL_ALGORITHM_VERSION = "1.1.0"
const val GENERALIZED_GLOBAL_TO_GATE8_SCHEMA = "org.framechanics.gate7.global_to_mass_material_handoff"

enum class GlobalLatentKind {
    MASS, GENERALIZED_INERTIA, GENERALIZED_STIFFNESS, DENSITY, ELASTIC_MODULUS,
    SHEAR_MODULUS, BULK_MODULUS, POISSON_RATIO, LOSS_PARAMETER, EFFECTIVE_STIFFNESS,
    ANISOTROPY_PARAMETER, GEOMETRY_LENGTH, GEOMETRY_VOLUME, GEOMETRY_THICKNESS,
    BOUNDARY_STIFFNESS, CLOCK_OFFSET, NUISANCE,
}

enum class GlobalParameterization { LOG_POSITIVE, LINEAR, ANGLE, DISCRETE_CONDITIONAL }
enum class GlobalAnchorStatus { UNANCHORED, MEASUREMENT_ANCHORED, CALIBRATION_ANCHORED, PRIOR_ONLY, BOUND_ONLY }
enum class GlobalFactorKind {
    MASS_RATIO, MECHANICS_BALANCE, MODAL_STIFFNESS_TO_INERTIA, GEOMETRY, BOUNDARY,
    PROPERTY_RELATION, CALIBRATION_ANCHOR,
}
enum class GlobalFactorRole { MEASUREMENT, DERIVED_MEASUREMENT, CALIBRATION_ANCHOR, PRIOR, BOUND, REGULARIZATION }
enum class GlobalOutcome {
    COMBINATION_IDENTIFIED, RELATIVE_ONLY, ANCHORED_IDENTIFIED, MULTIPLE_HYPOTHESES,
    DISCONNECTED_SCALE_COMPONENTS, NOT_IDENTIFIABLE, FACTOR_CONFLICT, MODEL_INADEQUATE,
    INSUFFICIENT_DATA, RESOURCE_LIMITED, REFUSED,
}

enum class GlobalHypothesisCoverageStatus { COMPLETE, INCOMPLETE_HYPOTHESIS_COVERAGE }

enum class GlobalSolverStatus {
    SOLVED_CONDITIONAL_SYSTEM, EXACT_CONSTRAINT_SYSTEM, CORRELATED_SYSTEM,
    MISSING_CROSS_COVARIANCE, FACTOR_CONFLICT, INSUFFICIENT_DATA, INVALID,
}

data class GlobalDiscreteScope(
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val identityTopologyId: String,
    val eventHypothesisIds: List<String>,
    val mechanicsHypothesisIds: List<String>,
    val audiovisualAssociationIds: List<String>,
    val modalHypothesisIds: List<String>,
    val geometryHypothesisIds: List<String>,
    val boundaryHypothesisIds: List<String>,
)

class GlobalLatentVariable private constructor(
    val latentId: String,
    val kind: GlobalLatentKind,
    val physicalMeaning: String,
    val ownerIds: List<String>,
    val identityTopologyId: String,
    val eventOrSupportScopeIds: List<String>,
    val unit: String,
    val coordinateFrameId: String?,
    val validDomain: String,
    val parameterization: GlobalParameterization,
    val provenanceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val calibrationNodeIds: List<String>,
    val anchorStatus: GlobalAnchorStatus,
    val identifiability: ScientificIdentifiabilityStatus,
) {
    companion object {
        internal fun verified(
            id: String, kind: GlobalLatentKind, meaning: String, owners: List<String>, topology: String,
            scopes: List<String>, unit: String, frame: String?, domain: String, parameterization: GlobalParameterization,
            provenance: List<String>, dependencies: List<String>, calibrations: List<String> = emptyList(),
            anchor: GlobalAnchorStatus = GlobalAnchorStatus.UNANCHORED,
            identifiability: ScientificIdentifiabilityStatus = ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
        ) = GlobalLatentVariable(id, kind, meaning, owners.distinct(), topology, scopes.distinct(), unit, frame, domain,
            parameterization, provenance.distinct(), dependencies.distinct(), calibrations.distinct(), anchor, identifiability)

        internal fun anchored(value: GlobalLatentVariable, calibrationNodeId: String) = GlobalLatentVariable(
            value.latentId, value.kind, value.physicalMeaning, value.ownerIds, value.identityTopologyId,
            value.eventOrSupportScopeIds, value.unit, value.coordinateFrameId, value.validDomain, value.parameterization,
            (value.provenanceNodeIds + calibrationNodeId).distinct(), value.dependencyGroupIds,
            (value.calibrationNodeIds + calibrationNodeId).distinct(), GlobalAnchorStatus.MEASUREMENT_ANCHORED,
            ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
        )
    }
}

/** A scalar factor in declared parameter coordinates. Construction is restricted to verified adapters. */
class GlobalFactor private constructor(
    val factorId: String,
    val kind: GlobalFactorKind,
    val role: GlobalFactorRole,
    val modelId: String,
    val latentIds: List<String>,
    val coefficients: List<Double>,
    val observedValue: Double,
    val unit: String,
    val variance: Double,
    val exactConstraint: Boolean,
    val covarianceBlockId: String?,
    val covarianceWithFactorIds: Map<String, Double>,
    val sourceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val calibrationNodeIds: List<String>,
    val scope: GlobalDiscreteScope,
    val assumptions: List<String>,
    val identifiability: ScientificIdentifiabilityStatus,
) {
    companion object {
        internal fun verified(
            id: String, kind: GlobalFactorKind, role: GlobalFactorRole, model: String, latents: List<String>,
            coefficients: List<Double>, observed: Double, unit: String, variance: Double, exact: Boolean,
            covarianceBlock: String?, covarianceWith: Map<String, Double>, sources: List<String>, dependencies: List<String>,
            calibrations: List<String>, scope: GlobalDiscreteScope, assumptions: List<String>,
            identifiability: ScientificIdentifiabilityStatus,
        ): GlobalFactor {
            require(id.isNotBlank() && model.isNotBlank() && latents.isNotEmpty() && latents.size == coefficients.size)
            require(latents.distinct().size == latents.size && coefficients.all(Double::isFinite) && coefficients.any { it != 0.0 })
            require(observed.isFinite() && variance.isFinite() && variance >= 0.0 && exact == (variance == 0.0))
            require(sources.isNotEmpty() && dependencies.isNotEmpty())
            require(role !in setOf(GlobalFactorRole.PRIOR, GlobalFactorRole.BOUND, GlobalFactorRole.REGULARIZATION) || !exact) {
                "NON_MEASUREMENT_ROLE_CANNOT_CREATE_EXACT_CONSTRAINT"
            }
            return GlobalFactor(id, kind, role, model, latents, coefficients, observed, unit, variance, exact,
                covarianceBlock, covarianceWith, sources.distinct(), dependencies.distinct(), calibrations.distinct(), scope,
                assumptions.distinct(), identifiability)
        }
    }
}

data class GlobalDependencyEdge(
    val dependencyGroupId: String,
    val factorIds: List<String>,
    val sourceNodeIds: List<String>,
    val rawEvidenceOverlap: Boolean,
    val crossCovarianceKnown: Boolean,
    val treatment: String,
)

data class GlobalDependencyGraph(
    val latentIds: List<String>,
    val factorIds: List<String>,
    val incidence: Map<String, List<String>>,
    val dependencyEdges: List<GlobalDependencyEdge>,
    val duplicateFactorIds: List<String>,
    val complete: Boolean,
    val diagnostics: List<String>,
)

data class GlobalConnectedComponent(
    val componentId: String,
    val latentIds: List<String>,
    val factorIds: List<String>,
    val anchorFactorIds: List<String>,
    val hasUnresolvedScaleGauge: Boolean,
)

data class GlobalIdentifiedCombination(
    val combinationId: String,
    val latentIds: List<String>,
    val coefficients: List<Double>,
    val conditionalValue: Double?,
    val conditionalStandardDeviation: Double?,
    val parameterization: GlobalParameterization,
    val identifiability: ScientificIdentifiabilityStatus,
    val diagnostics: List<String>,
)

data class GlobalIdentifiabilityAudit(
    val rank: Int,
    val nullity: Int,
    val nullDirections: List<List<Double>>,
    val constrainedConditionNumber: Double?,
    val covarianceWhiteningStatus: String,
    val covarianceEigenvalues: List<Double>,
    val exactConstraintRankContribution: Int,
    val connectedComponents: List<GlobalConnectedComponent>,
    val identifiedCombinations: List<GlobalIdentifiedCombination>,
    val solverStatus: GlobalSolverStatus,
    val diagnostics: List<String>,
)

data class GlobalFactorConflict(
    val conflictId: String,
    val factorIds: List<String>,
    val kind: String,
    val normalizedResidual: Double?,
    val diagnostics: List<String>,
)

data class GeneralizedGlobalHypothesis(
    val globalHypothesisId: String,
    val scope: GlobalDiscreteScope,
    val latentVariables: List<GlobalLatentVariable>,
    val factors: List<GlobalFactor>,
    val dependencyGraph: GlobalDependencyGraph,
    val identifiabilityAudit: GlobalIdentifiabilityAudit,
    val conflicts: List<GlobalFactorConflict>,
    val outcome: GlobalOutcome,
    val upstreamRelativeScores: Map<String, Double>,
    val weightSemantics: String,
    val modelAdequacy: String,
    val diagnostics: List<String>,
    val semanticClasses: List<String>,
    val canonicalSemanticSignature: String,
)

data class GlobalPruningRecord(
    val hypothesisId: String,
    val deterministicRank: Int,
    val upstreamRelativeScoreVector: Map<String, Double>,
    val reason: String,
    val semanticClasses: List<String>,
    val canonicalSemanticSignature: String,
)

data class GlobalHypothesisCoverage(
    val status: GlobalHypothesisCoverageStatus,
    val generatedSemanticClasses: List<String>,
    val retainedSemanticClasses: List<String>,
    val prunedSemanticClasses: List<String>,
    val generatedCanonicalHypothesisCount: Int,
    val retainedCanonicalHypothesisCount: Int,
    val diagnostics: List<String>,
)

data class GeneralizedGlobalPerformance(
    val generatedHypothesisCount: Int,
    val retainedHypothesisCount: Int,
    val prunedHypothesisCount: Int,
    val maximumLatentCount: Int,
    val maximumFactorCount: Int,
    val estimatedStateBytes: Long,
    val runtimeNanos: Long,
)

data class GeneralizedGlobalProduct(
    val sourceModalNodeId: String,
    val sourceModalSha256: String,
    val hypotheses: List<GeneralizedGlobalHypothesis>,
    val pruningRecords: List<GlobalPruningRecord>,
    val hypothesisCoverage: GlobalHypothesisCoverage,
    val status: GlobalOutcome,
    val diagnostics: List<String>,
    val performance: GeneralizedGlobalPerformance,
    val validationStatus: String = "SYNTHETICALLY_VERIFIED",
    val schemaName: String = GENERALIZED_GLOBAL_SCHEMA,
    val schemaVersion: String = GENERALIZED_GLOBAL_VERSION,
    val algorithmId: String = GENERALIZED_GLOBAL_ALGORITHM_ID,
    val algorithmVersion: String = GENERALIZED_GLOBAL_ALGORITHM_VERSION,
)

data class GeneralizedGlobalConfiguration(
    val maximumGlobalHypotheses: Int = 128,
    val maximumLatentsPerHypothesis: Int = 128,
    val maximumFactorsPerHypothesis: Int = 256,
    val maximumWorkingCombinations: Int = 4096,
)
