package org.framechanics.app.gate8.material

import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus

const val GENERALIZED_MASS_MATERIAL_SCHEMA = "org.framechanics.gate8.generalized_mass_material_mixture"
const val GENERALIZED_MASS_MATERIAL_VERSION = "1.0.0"
const val GENERALIZED_MASS_MATERIAL_ALGORITHM_ID = "org.framechanics.gate8.frozen_global_target_inference"
const val GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION = "1.0.0"

enum class MassTargetType { ABSOLUTE_MASS, RELATIVE_MASS, MASS_RATIO, MASS_INTERVAL, MASS_ORDERING, MASS_SCALE_COMPONENT }

enum class MassResultClass {
    ABSOLUTE_MASS_IDENTIFIED, ABSOLUTE_MASS_BOUNDED, RELATIVE_MASS_ONLY, MASS_RATIO_IDENTIFIED,
    MASS_ORDERING_ONLY, MULTIPLE_MASS_HYPOTHESES, ABSOLUTE_MASS_NOT_IDENTIFIABLE,
    MASS_TARGET_DISCONNECTED_FROM_ANCHOR, MASS_TARGET_TOPOLOGY_UNRESOLVED, INSUFFICIENT_DATA,
    FACTOR_CONFLICT, MODEL_INADEQUATE, REFUSED,
}

enum class MaterialTargetType {
    DENSITY, YOUNGS_MODULUS, SHEAR_MODULUS, BULK_MODULUS, POISSON_RATIO, LOSS_PARAMETER,
    EFFECTIVE_STIFFNESS, ANISOTROPY_PARAMETER, PROPERTY_VECTOR, PROPERTY_MANIFOLD,
}

enum class MaterialResultClass {
    PROPERTY_IDENTIFIED, PROPERTY_BOUNDED, PROPERTY_COMBINATION_ONLY, PROPERTY_MANIFOLD,
    MULTIPLE_PROPERTY_HYPOTHESES, BOUNDARY_CONDITIONAL_PROPERTY, MODE_INDEX_CONDITIONAL_PROPERTY,
    PROPERTY_NOT_IDENTIFIABLE, INSUFFICIENT_DATA, MODEL_INADEQUATE, FACTOR_CONFLICT, REFUSED,
}

enum class Gate8Outcome {
    IDENTIFIED, RELATIVE_OR_COMBINATION_ONLY, MULTIPLE_HYPOTHESES, NOT_IDENTIFIABLE,
    FACTOR_CONFLICT, MODEL_INADEQUATE, INSUFFICIENT_DATA, REFUSED,
}

data class Gate8ScalarEstimate(
    val value: Double,
    val unit: String,
    val standardDeviation: Double?,
    val interval95: ClosedFloatingPointRange<Double>?,
    val parameterization: String,
    val uncertaintyTreatment: String,
)

data class Gate8PropertyManifold(
    val equation: String,
    val parameterIds: List<String>,
    val coefficients: List<Double>,
    val conditionalLogValue: Double,
    val conditionalLogStandardDeviation: Double?,
    val allowedRegion: String,
    val gauges: List<String>,
    val assumptions: List<String>,
)

data class Gate8TargetLineage(
    val sourceGlobalNodeId: String,
    val sourceGlobalSha256: String,
    val globalHypothesisId: String,
    val latentIds: List<String>,
    val factorIds: List<String>,
    val anchorIds: List<String>,
    val connectedComponentId: String?,
    val identityTopologyId: String,
    val structuralConditionIds: List<String>,
    val dependencyGroupIds: List<String>,
    val worldHypothesisId: String = "",
    val cameraHypothesisId: String = "",
    val eventHypothesisIds: List<String> = emptyList(),
    val mechanicsHypothesisIds: List<String> = emptyList(),
    val audiovisualAssociationIds: List<String> = emptyList(),
    val modalHypothesisIds: List<String> = emptyList(),
    val geometryHypothesisIds: List<String> = emptyList(),
    val boundaryHypothesisIds: List<String> = emptyList(),
    val algorithmId: String = GENERALIZED_MASS_MATERIAL_ALGORITHM_ID,
    val algorithmVersion: String = GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION,
    val derivationSha256: String,
)

class GeneralizedMassTargetRequest private constructor(
    val requestId: String,
    val targetBodyId: String,
    val relatedBodyId: String?,
    val identityTopologyId: String,
    val globalHypothesisId: String,
    val connectedComponentId: String?,
    val targetType: MassTargetType,
    val unit: String,
    val sourceGlobalNodeId: String,
    val sourceGlobalSha256: String,
    val exactLatentIds: List<String>,
) {
    companion object {
        internal fun verified(
            requestId: String, body: String, relatedBody: String?, topology: String, hypothesis: String,
            component: String?, type: MassTargetType, sourceNode: String, sourceSha: String, latents: List<String>,
        ) = GeneralizedMassTargetRequest(requestId, body, relatedBody, topology, hypothesis, component, type,
            if (type in setOf(MassTargetType.MASS_RATIO, MassTargetType.RELATIVE_MASS, MassTargetType.MASS_ORDERING, MassTargetType.MASS_SCALE_COMPONENT))
                "dimensionless" else "kilogram", sourceNode, sourceSha, latents)
    }
}

class GeneralizedMaterialTargetRequest private constructor(
    val requestId: String,
    val targetBodyId: String,
    val identityTopologyId: String,
    val globalHypothesisId: String,
    val connectedComponentId: String?,
    val targetType: MaterialTargetType,
    val unit: String,
    val sourceGlobalNodeId: String,
    val sourceGlobalSha256: String,
    val exactLatentIds: List<String>,
) {
    companion object {
        internal fun verified(
            requestId: String, body: String, topology: String, hypothesis: String, component: String?,
            type: MaterialTargetType, unit: String, sourceNode: String, sourceSha: String, latents: List<String>,
        ) = GeneralizedMaterialTargetRequest(requestId, body, topology, hypothesis, component, type, unit,
            sourceNode, sourceSha, latents)
    }
}

data class GeneralizedMassTargetResult(
    val request: GeneralizedMassTargetRequest,
    val resultClass: MassResultClass,
    val estimate: Gate8ScalarEstimate?,
    val relativeMasses: Map<String, Double>,
    val ordering: String?,
    val anchorsUsed: List<String>,
    val gaugesRemoved: List<String>,
    val gaugesRemaining: List<String>,
    val factorDependencies: List<String>,
    val identifiability: ScientificIdentifiabilityStatus,
    val priorOrBoundDominance: String,
    val conflicts: List<String>,
    val assumptions: List<String>,
    val diagnostics: List<String>,
    val lineage: Gate8TargetLineage,
)

data class GeneralizedMaterialTargetResult(
    val request: GeneralizedMaterialTargetRequest,
    val resultClass: MaterialResultClass,
    val estimate: Gate8ScalarEstimate?,
    val manifolds: List<Gate8PropertyManifold>,
    val conditions: List<String>,
    val identifiability: ScientificIdentifiabilityStatus,
    val conflicts: List<String>,
    val assumptions: List<String>,
    val diagnostics: List<String>,
    val lineage: Gate8TargetLineage,
)

data class GeneralizedMassMaterialPerformance(
    val globalHypothesesConsidered: Int,
    val massTargetCount: Int,
    val materialTargetCount: Int,
    val targetFactorOperations: Int,
    val estimatedStateBytes: Long,
    val runtimeNanos: Long,
)

data class GeneralizedMassMaterialProduct(
    val sourceGlobalNodeId: String,
    val sourceGlobalSha256: String,
    val massResults: List<GeneralizedMassTargetResult>,
    val materialResults: List<GeneralizedMaterialTargetResult>,
    val status: Gate8Outcome,
    val diagnostics: List<String>,
    val performance: GeneralizedMassMaterialPerformance,
    val validationStatus: String = "SYNTHETICALLY_VERIFIED",
    val schemaName: String = GENERALIZED_MASS_MATERIAL_SCHEMA,
    val schemaVersion: String = GENERALIZED_MASS_MATERIAL_VERSION,
    val algorithmId: String = GENERALIZED_MASS_MATERIAL_ALGORITHM_ID,
    val algorithmVersion: String = GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION,
)

data class GeneralizedMassMaterialConfiguration(
    val maximumGlobalHypotheses: Int = 128,
    val maximumTargetResults: Int = 256,
    val maximumLatentsPerHypothesis: Int = 128,
    val maximumFactorsPerHypothesis: Int = 256,
    val maximumTargetFactorOperations: Int = 4096,
)
