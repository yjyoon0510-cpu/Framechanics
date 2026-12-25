package org.framechanics.app.gate7.global

import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.framechanics.app.lineage.ScientificLineageValidator
import org.json.JSONObject

class LineageBoundGeneralizedGlobalProduct private constructor(
    val productJson: String,
    val resultNodeId: String,
    val resultSha256: String,
    val status: GlobalOutcome,
    val diagnostics: List<String>,
    internal val product: GeneralizedGlobalProduct,
    internal val context: ScientificLineageContext,
) {
    companion object {
        internal fun verified(json: String, node: String, digest: String, product: GeneralizedGlobalProduct, context: ScientificLineageContext) =
            LineageBoundGeneralizedGlobalProduct(json, node, digest, product.status, product.diagnostics, product, context)
    }
}

object GeneralizedGlobalLineageExecutor {
    fun execute(input: GeneralizedSharedLatentInput, configuration: GeneralizedGlobalConfiguration = GeneralizedGlobalConfiguration()): LineageBoundGeneralizedGlobalProduct {
        val source = input.lineageContext.graph.nodes.singleOrNull { it.nodeId == input.sourceModalNodeId }
            ?: throw IllegalArgumentException("GENERALIZED_GLOBAL_MODAL_SOURCE_MISSING")
        require(source.nodeKind == LineageNodeKind.GENERALIZED_MODAL_VIBRATION_MIXTURE && source.payloadSha256 == input.sourceModalSha256 &&
            source.payloadSha256 == ScientificLineageDigests.sha256(source.payloadJson.toByteArray())) { "GENERALIZED_GLOBAL_MODAL_SOURCE_INTEGRITY_FAILURE" }
        val product = GeneralizedGlobalInference.infer(input, configuration)
        val derivedNodes = mutableListOf<org.framechanics.app.lineage.ScientificLineageNode>()
        val derivedEdges = mutableListOf<ScientificLineageEdge>()
        val hypothesisNodeIds = mutableListOf<String>()
        product.hypotheses.forEach { hypothesis ->
            val latentPayload = JSONObject().put("schema_name", "org.framechanics.gate7.global_latent_registry").put("schema_version", GENERALIZED_GLOBAL_VERSION)
                .put("global_hypothesis_id", hypothesis.globalHypothesisId).put("latents", hypothesis.latentVariables.map(GlobalLatentVariable::toJson)).toString()
            val latentId = ScientificLineageFactory.semanticId("global_latents", latentPayload)
            val latentSources = hypothesis.latentVariables.flatMap { it.provenanceNodeIds }.distinct().ifEmpty { listOf(source.nodeId) }
            val latentNode = ScientificLineageFactory.node(latentId, LineageNodeKind.GLOBAL_LATENT_REGISTRY, LineageGate.GATE7,
                GENERALIZED_GLOBAL_ALGORITHM_ID, GENERALIZED_GLOBAL_ALGORITHM_VERSION, latentSources,
                hypothesis.latentVariables.flatMap { it.ownerIds }.distinct(), hypothesis.scope.eventHypothesisIds,
                "typed_parameter_coordinates", "topology_conditional", "inherited", hypothesis.latentVariables.flatMap { it.calibrationNodeIds }.distinct(),
                hypothesis.latentVariables.flatMap { it.dependencyGroupIds }.distinct(), Gate3Identifiability.NOT_IDENTIFIABLE,
                listOf("ONE_LATENT_PER_QUANTITY_OWNER_AND_IDENTITY_TOPOLOGY", "LATENT_REGISTRY_IS_NOT_A_POINT_ESTIMATE"),
                product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, latentPayload)
            derivedNodes += latentNode
            derivedEdges += latentSources.map { ScientificLineageEdge(it, latentId, LineageEdgeKind.DERIVED_FROM) }

            val factorNodeIds = hypothesis.factors.map { factor ->
                val payload = factor.toJson().toString()
                val factorId = ScientificLineageFactory.semanticId("global_factor", payload)
                val sources = (factor.sourceNodeIds + latentId + factor.calibrationNodeIds).distinct()
                val node = ScientificLineageFactory.node(factorId, LineageNodeKind.GLOBAL_FACTOR, LineageGate.GATE7,
                    GENERALIZED_GLOBAL_ALGORITHM_ID, GENERALIZED_GLOBAL_ALGORITHM_VERSION, sources,
                    factor.latentIds.flatMap { latent -> hypothesis.latentVariables.single { it.latentId == latent }.ownerIds }.distinct(),
                    factor.scope.eventHypothesisIds, factor.unit, "topology_conditional_parameter_space", "inherited", factor.calibrationNodeIds,
                    factor.dependencyGroupIds, factor.identifiability.toGate3(), factor.assumptions + listOf("FACTOR_EMITTED_ONLY_BY_VERIFIED_UPSTREAM_ADAPTER"),
                    product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload)
                derivedNodes += node
                derivedEdges += sources.map { ScientificLineageEdge(it, factorId,
                    if (it in factor.calibrationNodeIds) LineageEdgeKind.CALIBRATED_BY else if (it == latentId) LineageEdgeKind.CONDITIONAL_ON else LineageEdgeKind.DERIVED_FROM) }
                factor.factorId to factorId
            }.toMap()

            val dependencyPayload = JSONObject().put("global_hypothesis_id", hypothesis.globalHypothesisId)
                .put("scope", hypothesis.scope.toJson()).put("graph", hypothesis.dependencyGraph.toJson()).toString()
            val dependencyId = ScientificLineageFactory.semanticId("global_dependencies", dependencyPayload)
            val dependencySources = (factorNodeIds.values + latentId).distinct()
            val dependencyNode = ScientificLineageFactory.node(dependencyId, LineageNodeKind.GLOBAL_DEPENDENCY_GRAPH, LineageGate.GATE7,
                GENERALIZED_GLOBAL_ALGORITHM_ID, GENERALIZED_GLOBAL_ALGORITHM_VERSION, dependencySources,
                hypothesis.latentVariables.flatMap { it.ownerIds }.distinct(), hypothesis.scope.eventHypothesisIds, null,
                "factor_dependency_graph", "inherited", emptyList(), hypothesis.factors.flatMap { it.dependencyGroupIds }.distinct(),
                Gate3Identifiability.NOT_IDENTIFIABLE, listOf("COMPLETE_RAW_EVIDENCE_OVERLAP_GRAPH", "UNKNOWN_CROSS_COVARIANCE_NOT_DIAGONALIZED"),
                product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, dependencyPayload)
            derivedNodes += dependencyNode
            derivedEdges += dependencySources.map { ScientificLineageEdge(it, dependencyId, LineageEdgeKind.DERIVED_FROM) }

            val hypothesisPayload = hypothesis.toJson().toString()
            val hypothesisId = ScientificLineageFactory.semanticId("global_hypothesis", hypothesisPayload)
            val hypothesisSources = listOf(dependencyId, latentId) + factorNodeIds.values
            val hypothesisNode = ScientificLineageFactory.node(hypothesisId, LineageNodeKind.GLOBAL_SHARED_LATENT_HYPOTHESIS, LineageGate.GATE7,
                GENERALIZED_GLOBAL_ALGORITHM_ID, GENERALIZED_GLOBAL_ALGORITHM_VERSION, hypothesisSources.distinct(),
                hypothesis.latentVariables.flatMap { it.ownerIds }.distinct(), hypothesis.scope.eventHypothesisIds,
                "conditional_identifiable_combinations", "topology_conditional", "inherited", hypothesis.factors.flatMap { it.calibrationNodeIds }.distinct(),
                hypothesis.factors.flatMap { it.dependencyGroupIds }.distinct(), hypothesis.outcome.toGate3(),
                listOf("DISCRETE_HYPOTHESIS_NOT_COLLAPSED_TO_COVARIANCE", "NO_PRODUCT_LEVEL_MASS_OR_MATERIAL_RESULT"),
                product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, hypothesisPayload)
            derivedNodes += hypothesisNode
            derivedEdges += hypothesisSources.distinct().map { ScientificLineageEdge(it, hypothesisId, LineageEdgeKind.DERIVED_FROM) }
            hypothesisNodeIds += hypothesisId
        }
        val payload = product.toJson(configuration).toString()
        val rootId = ScientificLineageFactory.semanticId("generalized_global", payload)
        val rootSources = hypothesisNodeIds.ifEmpty { listOf(source.nodeId) }
        val root = ScientificLineageFactory.node(rootId, LineageNodeKind.GENERALIZED_GLOBAL_SHARED_LATENT_MIXTURE, LineageGate.GATE7,
            GENERALIZED_GLOBAL_ALGORITHM_ID, GENERALIZED_GLOBAL_ALGORITHM_VERSION, rootSources,
            product.hypotheses.flatMap { it.latentVariables }.flatMap { it.ownerIds }.distinct(),
            product.hypotheses.flatMap { it.scope.eventHypothesisIds }.distinct(), "conditional_factor_mixture", "topology_conditional", "inherited",
            product.hypotheses.flatMap { it.factors }.flatMap { it.calibrationNodeIds }.distinct(),
            product.hypotheses.flatMap { it.factors }.flatMap { it.dependencyGroupIds }.distinct(), product.status.toGate3(),
            listOf("NULL_AMBIGUOUS_AND_INADEQUATE_BRANCHES_RETAINED", "RELATIVE_SCORE_VECTORS_NOT_PROBABILITIES",
                "MASS_MATERIAL_PRODUCT_FIELDS_ABSENT_BY_CONTRACT"), product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload)
        derivedNodes += root
        derivedEdges += rootSources.map { ScientificLineageEdge(it, rootId, LineageEdgeKind.DERIVED_FROM) }
        val context = input.lineageContext.appendAll(derivedNodes, derivedEdges, listOf(
            org.framechanics.app.lineage.ScientificExecutionRecordFactory.create(rootId, product.performance.runtimeNanos)))
        ScientificLineageValidator.requireValid(context.graph)
        return LineageBoundGeneralizedGlobalProduct.verified(payload, rootId, root.payloadSha256, product, context)
    }
}

class GeneralizedGlobalToMassMaterialHandoff private constructor(
    val schemaName: String,
    val schemaVersion: String,
    val sourceGlobalNodeId: String,
    val sourceGlobalSha256: String,
    val canonicalGlobalProductJson: String,
    val sharedLatentFactorGraphJson: String,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(value: LineageBoundGeneralizedGlobalProduct) = GeneralizedGlobalToMassMaterialHandoff(
            GENERALIZED_GLOBAL_TO_GATE8_SCHEMA, GENERALIZED_GLOBAL_VERSION, value.resultNodeId, value.resultSha256, value.productJson,
            JSONObject().put("hypotheses", value.product.hypotheses.map { hypothesis -> JSONObject()
                .put("global_hypothesis_id", hypothesis.globalHypothesisId).put("latents", hypothesis.latentVariables.map(GlobalLatentVariable::toJson))
                .put("factors", hypothesis.factors.map(GlobalFactor::toJson)).put("dependency_graph", hypothesis.dependencyGraph.toJson())
                .put("identifiability_audit", hypothesis.identifiabilityAudit.toJson()).put("conflicts", hypothesis.conflicts.map(GlobalFactorConflict::toJson))
                .put("scope", hypothesis.scope.toJson()) }).toString(),
            value.diagnostics + listOf("SOLE_ADMISSIBLE_INPUT_TO_MASS_MATERIAL_LAYER", "UPSTREAM_EVIDENCE_MUST_NOT_BE_REFUSED_IN_GATE8"), value.context)
    }
}

object GeneralizedGlobalHandoffFactory {
    fun toMassMaterial(value: LineageBoundGeneralizedGlobalProduct): GeneralizedGlobalToMassMaterialHandoff {
        val root = value.context.graph.nodes.singleOrNull { it.nodeId == value.resultNodeId }
            ?: throw IllegalArgumentException("GLOBAL_RESULT_ROOT_NOT_ADMITTED")
        require(root.nodeKind == LineageNodeKind.GENERALIZED_GLOBAL_SHARED_LATENT_MIXTURE && root.payloadJson == value.productJson &&
            root.payloadSha256 == value.resultSha256 && root.payloadSha256 == ScientificLineageDigests.sha256(value.productJson.toByteArray())) {
            "GLOBAL_RESULT_ROOT_INTEGRITY_FAILURE"
        }
        return GeneralizedGlobalToMassMaterialHandoff.verified(value)
    }
}

private fun GeneralizedGlobalProduct.toJson(config: GeneralizedGlobalConfiguration) = JSONObject()
    .put("schema_name", schemaName).put("schema_version", schemaVersion).put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion)
    .put("validation_status", validationStatus).put("source_modal_node_id", sourceModalNodeId).put("source_modal_sha256", sourceModalSha256)
    .put("status", status.name).put("configuration", JSONObject().put("maximum_global_hypotheses", config.maximumGlobalHypotheses)
        .put("maximum_latents_per_hypothesis", config.maximumLatentsPerHypothesis).put("maximum_factors_per_hypothesis", config.maximumFactorsPerHypothesis)
        .put("maximum_working_combinations", config.maximumWorkingCombinations))
    .put("hypotheses", hypotheses.map(GeneralizedGlobalHypothesis::toJson)).put("pruning_records", pruningRecords.map { JSONObject()
        .put("hypothesis_id", it.hypothesisId).put("deterministic_rank", it.deterministicRank).put("upstream_relative_score_vector", JSONObject(it.upstreamRelativeScoreVector))
        .put("reason", it.reason).put("semantic_classes", it.semanticClasses).put("canonical_semantic_signature", it.canonicalSemanticSignature) })
    .put("hypothesis_coverage", hypothesisCoverage.toJson()).put("diagnostics", diagnostics).put("performance", performance.toJson())
    .put("product_level_mass_results", "ABSENT_GATE8_ONLY").put("product_level_material_results", "ABSENT_GATE8_ONLY")

private fun GeneralizedGlobalHypothesis.toJson() = JSONObject().put("global_hypothesis_id", globalHypothesisId).put("scope", scope.toJson())
    .put("latent_variables", latentVariables.map(GlobalLatentVariable::toJson)).put("factors", factors.map(GlobalFactor::toJson))
    .put("dependency_graph", dependencyGraph.toJson()).put("identifiability_audit", identifiabilityAudit.toJson())
    .put("conflicts", conflicts.map(GlobalFactorConflict::toJson)).put("outcome", outcome.name)
    .put("upstream_relative_scores", JSONObject(upstreamRelativeScores)).put("weight_semantics", weightSemantics)
    .put("model_adequacy", modelAdequacy).put("diagnostics", diagnostics).put("semantic_classes", semanticClasses)
    .put("canonical_semantic_signature", canonicalSemanticSignature)

private fun GlobalHypothesisCoverage.toJson() = JSONObject().put("status", status.name)
    .put("generated_semantic_classes", generatedSemanticClasses).put("retained_semantic_classes", retainedSemanticClasses)
    .put("pruned_semantic_classes", prunedSemanticClasses).put("generated_canonical_hypothesis_count", generatedCanonicalHypothesisCount)
    .put("retained_canonical_hypothesis_count", retainedCanonicalHypothesisCount).put("diagnostics", diagnostics)

private fun GlobalLatentVariable.toJson() = JSONObject().put("latent_id", latentId).put("kind", kind.name).put("physical_meaning", physicalMeaning)
    .put("owner_ids", ownerIds).put("identity_topology_id", identityTopologyId).put("event_or_support_scope_ids", eventOrSupportScopeIds)
    .put("unit", unit).put("coordinate_frame_id", coordinateFrameId ?: JSONObject.NULL).put("valid_domain", validDomain)
    .put("parameterization", parameterization.name).put("provenance_node_ids", provenanceNodeIds).put("dependency_group_ids", dependencyGroupIds)
    .put("calibration_node_ids", calibrationNodeIds).put("anchor_status", anchorStatus.name).put("identifiability", identifiability.name)

private fun GlobalFactor.toJson() = JSONObject().put("factor_id", factorId).put("kind", kind.name).put("role", role.name).put("model_id", modelId)
    .put("latent_ids", latentIds).put("coefficients", coefficients).put("observed_value", observedValue).put("unit", unit).put("variance", variance)
    .put("exact_constraint", exactConstraint).put("covariance_block_id", covarianceBlockId ?: JSONObject.NULL)
    .put("covariance_with_factor_ids", JSONObject(covarianceWithFactorIds)).put("source_node_ids", sourceNodeIds)
    .put("dependency_group_ids", dependencyGroupIds).put("calibration_node_ids", calibrationNodeIds).put("scope", scope.toJson())
    .put("assumptions", assumptions).put("identifiability", identifiability.name)

private fun GlobalDiscreteScope.toJson() = JSONObject().put("world_hypothesis_id", worldHypothesisId).put("camera_hypothesis_id", cameraHypothesisId)
    .put("identity_topology_id", identityTopologyId).put("event_hypothesis_ids", eventHypothesisIds).put("mechanics_hypothesis_ids", mechanicsHypothesisIds)
    .put("audiovisual_association_ids", audiovisualAssociationIds).put("modal_hypothesis_ids", modalHypothesisIds)
    .put("geometry_hypothesis_ids", geometryHypothesisIds).put("boundary_hypothesis_ids", boundaryHypothesisIds)

private fun GlobalDependencyGraph.toJson() = JSONObject().put("latent_ids", latentIds).put("factor_ids", factorIds).put("incidence", JSONObject(incidence))
    .put("dependency_edges", dependencyEdges.map { JSONObject().put("dependency_group_id", it.dependencyGroupId).put("factor_ids", it.factorIds)
        .put("source_node_ids", it.sourceNodeIds).put("raw_evidence_overlap", it.rawEvidenceOverlap).put("cross_covariance_known", it.crossCovarianceKnown)
        .put("treatment", it.treatment) }).put("duplicate_factor_ids", duplicateFactorIds).put("complete", complete).put("diagnostics", diagnostics)

private fun GlobalIdentifiabilityAudit.toJson() = JSONObject().put("rank", rank).put("nullity", nullity).put("null_directions", nullDirections)
    .put("constrained_condition_number", constrainedConditionNumber ?: JSONObject.NULL).put("covariance_whitening_status", covarianceWhiteningStatus)
    .put("covariance_eigenvalues", covarianceEigenvalues).put("exact_constraint_rank_contribution", exactConstraintRankContribution)
    .put("connected_components", connectedComponents.map { JSONObject().put("component_id", it.componentId).put("latent_ids", it.latentIds)
        .put("factor_ids", it.factorIds).put("anchor_factor_ids", it.anchorFactorIds).put("has_unresolved_scale_gauge", it.hasUnresolvedScaleGauge) })
    .put("identified_combinations", identifiedCombinations.map { JSONObject().put("combination_id", it.combinationId).put("latent_ids", it.latentIds)
        .put("coefficients", it.coefficients).put("conditional_value", it.conditionalValue ?: JSONObject.NULL)
        .put("conditional_standard_deviation", it.conditionalStandardDeviation ?: JSONObject.NULL).put("parameterization", it.parameterization.name)
        .put("identifiability", it.identifiability.name).put("diagnostics", it.diagnostics) })
    .put("solver_status", solverStatus.name).put("diagnostics", diagnostics)

private fun GlobalFactorConflict.toJson() = JSONObject().put("conflict_id", conflictId).put("factor_ids", factorIds).put("kind", kind)
    .put("normalized_residual", normalizedResidual ?: JSONObject.NULL).put("diagnostics", diagnostics)

private fun GeneralizedGlobalPerformance.toJson() = JSONObject().put("generated_hypothesis_count", generatedHypothesisCount)
    .put("retained_hypothesis_count", retainedHypothesisCount).put("pruned_hypothesis_count", prunedHypothesisCount)
    .put("maximum_latent_count", maximumLatentCount).put("maximum_factor_count", maximumFactorCount)
    .put("estimated_state_bytes", estimatedStateBytes)

private fun org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.toGate3() = when (this) {
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.DIRECTLY_OBSERVED,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.IDENTIFIABLE -> Gate3Identifiability.IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.AUXILIARY_INFERENCE -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA
}

private fun GlobalOutcome.toGate3() = when (this) {
    GlobalOutcome.ANCHORED_IDENTIFIED, GlobalOutcome.COMBINATION_IDENTIFIED -> Gate3Identifiability.IDENTIFIABLE
    GlobalOutcome.RELATIVE_ONLY -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    GlobalOutcome.NOT_IDENTIFIABLE, GlobalOutcome.DISCONNECTED_SCALE_COMPONENTS, GlobalOutcome.MULTIPLE_HYPOTHESES, GlobalOutcome.RESOURCE_LIMITED -> Gate3Identifiability.NOT_IDENTIFIABLE
    else -> Gate3Identifiability.INSUFFICIENT_DATA
}
