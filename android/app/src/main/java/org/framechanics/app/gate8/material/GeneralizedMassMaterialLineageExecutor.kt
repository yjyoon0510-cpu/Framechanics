package org.framechanics.app.gate8.material

import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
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

class LineageBoundGeneralizedMassMaterialProduct private constructor(
    val productJson: String,
    val resultNodeId: String,
    val resultSha256: String,
    val status: Gate8Outcome,
    val diagnostics: List<String>,
    internal val product: GeneralizedMassMaterialProduct,
    internal val context: ScientificLineageContext,
) {
    companion object {
        internal fun verified(json: String, node: String, digest: String, product: GeneralizedMassMaterialProduct, context: ScientificLineageContext) =
            LineageBoundGeneralizedMassMaterialProduct(json, node, digest, product.status, product.diagnostics, product, context)
    }
}

object GeneralizedMassMaterialLineageExecutor {
    fun execute(
        input: GeneralizedMassMaterialInput,
        massTargets: List<GeneralizedMassTargetRequest>? = null,
        materialTargets: List<GeneralizedMaterialTargetRequest>? = null,
        configuration: GeneralizedMassMaterialConfiguration = GeneralizedMassMaterialConfiguration(),
    ): LineageBoundGeneralizedMassMaterialProduct {
        val source = input.lineageContext.graph.nodes.singleOrNull { it.nodeId == input.sourceGlobalNodeId }
            ?: throw IllegalArgumentException("GATE8_FROZEN_GLOBAL_ROOT_MISSING")
        require(source.nodeKind == LineageNodeKind.GENERALIZED_GLOBAL_SHARED_LATENT_MIXTURE &&
            source.payloadSha256 == input.sourceGlobalSha256 && source.payloadJson == input.canonicalGlobalProductJson &&
            source.payloadSha256 == ScientificLineageDigests.sha256(source.payloadJson.toByteArray())) {
            "GATE8_FROZEN_GLOBAL_ROOT_INTEGRITY_FAILURE"
        }
        val product = GeneralizedMassMaterialInference.infer(input, massTargets, materialTargets, configuration)
        val snapshots = FrozenGate7SnapshotParser.parse(input).associateBy { it.id }
        val nodes = mutableListOf<org.framechanics.app.lineage.ScientificLineageNode>()
        val edges = mutableListOf<ScientificLineageEdge>()
        val resultIds = mutableListOf<String>()

        product.massResults.forEach { result ->
            val hypothesis = snapshots.getValue(result.request.globalHypothesisId)
            val requestPayload = result.request.toJson().put("source_global_sha256", input.sourceGlobalSha256).toString()
            val boundaryId = ScientificLineageFactory.semanticId("gate8_target", requestPayload)
            nodes += ScientificLineageFactory.node(boundaryId, LineageNodeKind.MASS_MATERIAL_INFERENCE_BOUNDARY, LineageGate.GATE8,
                GENERALIZED_MASS_MATERIAL_ALGORITHM_ID, GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION, listOf(source.nodeId),
                listOf(result.request.targetBodyId) + listOfNotNull(result.request.relatedBodyId), hypothesis.eventIds,
                result.request.unit, "global_parameter_coordinates", "inherited", emptyList(), result.lineage.dependencyGroupIds,
                Gate3Identifiability.NOT_IDENTIFIABLE, listOf("TARGET_REQUEST_CONTAINS_NO_CALLER_NUMERICAL_EVIDENCE", "FROZEN_GATE7_ROOT_ONLY"),
                product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, requestPayload)
            edges += ScientificLineageEdge(source.nodeId, boundaryId, LineageEdgeKind.DERIVED_FROM)
            val resultPayload = result.toJson().toString()
            val resultId = ScientificLineageFactory.semanticId("gate8_mass_result", resultPayload)
            val calibrationNodes = hypothesis.factors.filter { it.id in result.anchorsUsed }.flatMap { it.calibrations }.distinct()
                .filter { id -> input.lineageContext.graph.nodes.any { it.nodeId == id } }
            nodes += ScientificLineageFactory.node(resultId, LineageNodeKind.MASS_MATERIAL_RESULT, LineageGate.GATE8,
                GENERALIZED_MASS_MATERIAL_ALGORITHM_ID, GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION, listOf(boundaryId),
                listOf(result.request.targetBodyId) + listOfNotNull(result.request.relatedBodyId), hypothesis.eventIds,
                result.estimate?.unit ?: result.request.unit, "physical_target_coordinates", "inherited", calibrationNodes,
                result.lineage.dependencyGroupIds, result.identifiability.toGate3(), result.assumptions + result.diagnostics,
                product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, resultPayload)
            edges += ScientificLineageEdge(boundaryId, resultId, LineageEdgeKind.DERIVED_FROM)
            calibrationNodes.forEach { edges += ScientificLineageEdge(it, resultId, LineageEdgeKind.CALIBRATED_BY) }
            resultIds += resultId
        }

        product.materialResults.forEach { result ->
            val hypothesis = snapshots.getValue(result.request.globalHypothesisId)
            val requestPayload = result.request.toJson().put("source_global_sha256", input.sourceGlobalSha256).toString()
            val boundaryId = ScientificLineageFactory.semanticId("gate8_target", requestPayload)
            nodes += ScientificLineageFactory.node(boundaryId, LineageNodeKind.MASS_MATERIAL_INFERENCE_BOUNDARY, LineageGate.GATE8,
                GENERALIZED_MASS_MATERIAL_ALGORITHM_ID, GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION, listOf(source.nodeId),
                listOf(result.request.targetBodyId), hypothesis.eventIds, result.request.unit, "global_parameter_coordinates", "inherited",
                emptyList(), result.lineage.dependencyGroupIds, Gate3Identifiability.NOT_IDENTIFIABLE,
                listOf("TARGET_REQUEST_CONTAINS_NO_CALLER_NUMERICAL_EVIDENCE", "FROZEN_GATE7_ROOT_ONLY"),
                product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, requestPayload)
            edges += ScientificLineageEdge(source.nodeId, boundaryId, LineageEdgeKind.DERIVED_FROM)
            val resultPayload = result.toJson().toString()
            val resultId = ScientificLineageFactory.semanticId("gate8_material_result", resultPayload)
            nodes += ScientificLineageFactory.node(resultId, LineageNodeKind.MASS_MATERIAL_RESULT, LineageGate.GATE8,
                GENERALIZED_MASS_MATERIAL_ALGORITHM_ID, GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION, listOf(boundaryId),
                listOf(result.request.targetBodyId), hypothesis.eventIds, result.estimate?.unit ?: result.request.unit,
                "physical_target_coordinates", "inherited", emptyList(), result.lineage.dependencyGroupIds,
                result.identifiability.toGate3(), result.assumptions + result.diagnostics, product.validationStatus,
                EvidenceClass.DERIVED_OBSERVATION, resultPayload)
            edges += ScientificLineageEdge(boundaryId, resultId, LineageEdgeKind.DERIVED_FROM)
            resultIds += resultId
        }

        val payload = product.toJson(configuration).toString()
        val rootId = ScientificLineageFactory.semanticId("generalized_mass_material", payload)
        val rootSources = resultIds.ifEmpty { listOf(source.nodeId) }
        val bodies = (product.massResults.flatMap { listOf(it.request.targetBodyId) + listOfNotNull(it.request.relatedBodyId) } +
            product.materialResults.map { it.request.targetBodyId }).distinct()
        val events = snapshots.values.flatMap { it.eventIds }.distinct()
        val rootKind = if (bodies.isNotEmpty() && events.isNotEmpty()) LineageNodeKind.MASS_MATERIAL_RESULT else LineageNodeKind.MASS_MATERIAL_INFERENCE_BOUNDARY
        val root = ScientificLineageFactory.node(rootId, rootKind, LineageGate.GATE8, GENERALIZED_MASS_MATERIAL_ALGORITHM_ID,
            GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION, rootSources, bodies, events, "mixed_target_units", "physical_target_coordinates", "inherited",
            emptyList(), (product.massResults.flatMap { it.lineage.dependencyGroupIds } + product.materialResults.flatMap { it.lineage.dependencyGroupIds }).distinct(),
            product.status.toGate3(), listOf("DISCRETE_HYPOTHESES_NOT_COLLAPSED", "MISSING_QUANTITIES_ABSENT_OR_REFUSED",
                "SEMANTIC_MATERIAL_INTERPRETATION_ABSENT"), product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload)
        nodes += root
        edges += rootSources.map { ScientificLineageEdge(it, rootId, LineageEdgeKind.DERIVED_FROM) }
        val context = input.lineageContext.appendAll(nodes, edges, listOf(
            org.framechanics.app.lineage.ScientificExecutionRecordFactory.create(rootId, product.performance.runtimeNanos)))
        ScientificLineageValidator.requireValid(context.graph)
        return LineageBoundGeneralizedMassMaterialProduct.verified(payload, rootId, root.payloadSha256, product, context)
    }
}

private fun GeneralizedMassMaterialProduct.toJson(config: GeneralizedMassMaterialConfiguration) = JSONObject()
    .put("schema_name", schemaName).put("schema_version", schemaVersion).put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion)
    .put("validation_status", validationStatus).put("source_global_node_id", sourceGlobalNodeId).put("source_global_sha256", sourceGlobalSha256)
    .put("status", status.name).put("mass_results", massResults.map { it.toJson() }).put("material_results", materialResults.map { it.toJson() })
    .put("diagnostics", diagnostics).put("configuration", JSONObject().put("maximum_global_hypotheses", config.maximumGlobalHypotheses)
        .put("maximum_target_results", config.maximumTargetResults).put("maximum_latents_per_hypothesis", config.maximumLatentsPerHypothesis)
        .put("maximum_factors_per_hypothesis", config.maximumFactorsPerHypothesis).put("maximum_target_factor_operations", config.maximumTargetFactorOperations))
    .put("performance", JSONObject().put("global_hypotheses_considered", performance.globalHypothesesConsidered)
        .put("mass_target_count", performance.massTargetCount).put("material_target_count", performance.materialTargetCount)
        .put("target_factor_operations", performance.targetFactorOperations).put("estimated_state_bytes", performance.estimatedStateBytes)
        )
    .put("semantic_material_interpretation", JSONObject.NULL)

private fun GeneralizedMassTargetRequest.toJson() = JSONObject().put("request_id", requestId).put("target_body_id", targetBodyId)
    .put("related_body_id", relatedBodyId ?: JSONObject.NULL).put("identity_topology_id", identityTopologyId)
    .put("global_hypothesis_id", globalHypothesisId).put("connected_component_id", connectedComponentId ?: JSONObject.NULL)
    .put("target_type", targetType.name).put("unit", unit).put("source_global_node_id", sourceGlobalNodeId)
    .put("exact_latent_ids", exactLatentIds)

private fun GeneralizedMaterialTargetRequest.toJson() = JSONObject().put("request_id", requestId).put("target_body_id", targetBodyId)
    .put("identity_topology_id", identityTopologyId).put("global_hypothesis_id", globalHypothesisId)
    .put("connected_component_id", connectedComponentId ?: JSONObject.NULL).put("target_type", targetType.name).put("unit", unit)
    .put("source_global_node_id", sourceGlobalNodeId).put("exact_latent_ids", exactLatentIds)

private fun GeneralizedMassTargetResult.toJson() = JSONObject().put("request", request.toJson()).put("result_class", resultClass.name)
    .put("estimate", estimate?.toJson() ?: JSONObject.NULL).put("relative_masses", JSONObject(relativeMasses)).put("ordering", ordering ?: JSONObject.NULL)
    .put("anchors_used", anchorsUsed).put("gauges_removed", gaugesRemoved).put("gauges_remaining", gaugesRemaining)
    .put("factor_dependencies", factorDependencies).put("identifiability", identifiability.name)
    .put("prior_or_bound_dominance", priorOrBoundDominance).put("conflicts", conflicts).put("assumptions", assumptions)
    .put("diagnostics", diagnostics).put("lineage", lineage.toJson())

private fun GeneralizedMaterialTargetResult.toJson() = JSONObject().put("request", request.toJson()).put("result_class", resultClass.name)
    .put("estimate", estimate?.toJson() ?: JSONObject.NULL).put("property_manifolds", manifolds.map { manifold -> JSONObject()
        .put("equation", manifold.equation).put("parameter_ids", manifold.parameterIds).put("coefficients", manifold.coefficients)
        .put("conditional_log_value", manifold.conditionalLogValue).put("conditional_log_standard_deviation", manifold.conditionalLogStandardDeviation ?: JSONObject.NULL)
        .put("allowed_region", manifold.allowedRegion).put("gauges", manifold.gauges).put("assumptions", manifold.assumptions) })
    .put("conditions", conditions).put("identifiability", identifiability.name).put("conflicts", conflicts)
    .put("assumptions", assumptions).put("diagnostics", diagnostics).put("lineage", lineage.toJson())

private fun Gate8ScalarEstimate.toJson() = JSONObject().put("value", value).put("unit", unit)
    .put("standard_deviation", standardDeviation ?: JSONObject.NULL)
    .put("interval95", interval95?.let { JSONObject().put("lower", it.start).put("upper", it.endInclusive) } ?: JSONObject.NULL)
    .put("parameterization", parameterization).put("uncertainty_treatment", uncertaintyTreatment)

private fun Gate8TargetLineage.toJson() = JSONObject().put("source_global_node_id", sourceGlobalNodeId).put("source_global_sha256", sourceGlobalSha256)
    .put("global_hypothesis_id", globalHypothesisId).put("latent_ids", latentIds).put("factor_ids", factorIds).put("anchor_ids", anchorIds)
    .put("connected_component_id", connectedComponentId ?: JSONObject.NULL).put("identity_topology_id", identityTopologyId)
    .put("structural_condition_ids", structuralConditionIds).put("dependency_group_ids", dependencyGroupIds)
    .put("world_hypothesis_id", worldHypothesisId).put("camera_hypothesis_id", cameraHypothesisId)
    .put("event_hypothesis_ids", eventHypothesisIds).put("mechanics_hypothesis_ids", mechanicsHypothesisIds)
    .put("audiovisual_association_ids", audiovisualAssociationIds).put("modal_hypothesis_ids", modalHypothesisIds)
    .put("geometry_hypothesis_ids", geometryHypothesisIds).put("boundary_hypothesis_ids", boundaryHypothesisIds)
    .put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion).put("derivation_sha256", derivationSha256)

private fun ScientificIdentifiabilityStatus.toGate3() = when (this) {
    ScientificIdentifiabilityStatus.DIRECTLY_OBSERVED, ScientificIdentifiabilityStatus.IDENTIFIABLE -> Gate3Identifiability.IDENTIFIABLE
    ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE, ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
    ScientificIdentifiabilityStatus.AUXILIARY_INFERENCE -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    ScientificIdentifiabilityStatus.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA
}

private fun Gate8Outcome.toGate3() = when (this) {
    Gate8Outcome.IDENTIFIED -> Gate3Identifiability.IDENTIFIABLE
    Gate8Outcome.RELATIVE_OR_COMBINATION_ONLY -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    Gate8Outcome.MULTIPLE_HYPOTHESES, Gate8Outcome.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    else -> Gate3Identifiability.INSUFFICIENT_DATA
}
