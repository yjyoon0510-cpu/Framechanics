package org.framechanics.app.gate6.modal

import java.io.File
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.json.JSONObject

internal object GeneralizedModalLineageExecutor {
    fun execute(input: AdmittedModalVibrationEvidence, config: GeneralizedModalConfiguration): LineageBoundGeneralizedModalProduct {
        require(ScientificLineageDigests.sha256(File(input.visual.canonicalPath).readBytes()) == input.visual.artifactSha256) { "VISUAL_VIBRATION_EVIDENCE_CHANGED" }
        require(ScientificLineageDigests.sha256(File(input.geometry.canonicalPath).readBytes()) == input.geometry.artifactSha256) { "STRUCTURAL_GEOMETRY_EVIDENCE_CHANGED" }
        require(ScientificLineageDigests.sha256(File(input.structuralBoundary.canonicalPath).readBytes()) == input.structuralBoundary.artifactSha256) { "STRUCTURAL_BOUNDARY_EVIDENCE_CHANGED" }
        val association = input.context.graph.nodes.singleOrNull { it.nodeId == input.boundary.sourceAssociationNodeId }
            ?: throw IllegalArgumentException("MODAL_ASSOCIATION_ROOT_NOT_ADMITTED")
        require(association.nodeKind == LineageNodeKind.GENERALIZED_AUDIOVISUAL_ASSOCIATION_MIXTURE &&
            association.payloadSha256 == input.boundary.sourceAssociationSha256 &&
            association.payloadSha256 == ScientificLineageDigests.sha256(association.payloadJson.toByteArray())) {
            "MODAL_ASSOCIATION_ROOT_INTEGRITY_FAILURE"
        }
        val visualNode = requireNotNull(input.context.graph.nodes.singleOrNull { it.nodeId == input.visual.evidenceId && it.nodeKind == LineageNodeKind.VISUAL_VIBRATION_EVIDENCE })
        val geometryNode = requireNotNull(input.context.graph.nodes.singleOrNull { it.nodeId == input.geometry.evidenceId && it.nodeKind == LineageNodeKind.STRUCTURAL_GEOMETRY_EVIDENCE })
        val boundaryNode = requireNotNull(input.context.graph.nodes.singleOrNull { it.nodeId == input.structuralBoundary.evidenceId && it.nodeKind == LineageNodeKind.STRUCTURAL_BOUNDARY_EVIDENCE })
        val product = GeneralizedModalVibrationInference.infer(input, config)
        val derivedNodes = mutableListOf<org.framechanics.app.lineage.ScientificLineageNode>()
        val derivedEdges = mutableListOf<ScientificLineageEdge>()
        val candidateNodes = product.candidates.associate { candidate ->
            val payload = candidate.toJson().toString()
            val id = ScientificLineageFactory.semanticId("structural_mode", payload)
            val sources = listOf(association.nodeId, visualNode.nodeId, geometryNode.nodeId, boundaryNode.nodeId)
            val node = ScientificLineageFactory.node(id, LineageNodeKind.STRUCTURAL_MODE_HYPOTHESIS, LineageGate.GATE6,
                GENERALIZED_MODAL_ALGORITHM_ID, GENERALIZED_MODAL_ALGORITHM_VERSION, sources, candidate.candidateBodyIds,
                candidate.eventHypothesisIds, "hertz_and_model_conditioned_combinations", input.visual.coordinateFrameId,
                input.visual.clockDomainId, listOf(visualNode.nodeId, geometryNode.nodeId, boundaryNode.nodeId), candidate.dependencyGroupIds,
                candidate.identifiability.toGate3(), listOf("CANDIDATE_NOT_CONFIRMED_NORMAL_MODE", "OWNER_FAMILY_BOUNDARY_INDEX_AND_RESPONSE_CONDITIONAL",
                    "NO_MATERIAL_OR_ABSOLUTE_MASS_INFERENCE"), product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload)
            derivedNodes += node
            derivedEdges += sources.map { ScientificLineageEdge(it, id, if (it == association.nodeId) LineageEdgeKind.DERIVED_FROM else LineageEdgeKind.CONDITIONAL_ON) }
            candidate.modeHypothesisId to id
        }
        val payload = product.toJson(config).toString()
        val rootId = ScientificLineageFactory.semanticId("generalized_modal", payload)
        val rootSources = (listOf(association.nodeId, visualNode.nodeId, geometryNode.nodeId, boundaryNode.nodeId) + candidateNodes.values).distinct()
        val root = ScientificLineageFactory.node(rootId, LineageNodeKind.GENERALIZED_MODAL_VIBRATION_MIXTURE, LineageGate.GATE6,
            GENERALIZED_MODAL_ALGORITHM_ID, GENERALIZED_MODAL_ALGORITHM_VERSION, rootSources,
            product.candidates.flatMap { it.candidateBodyIds }.distinct(), product.candidates.flatMap { it.eventHypothesisIds }.distinct(),
            "mixed_hertz_and_model_conditioned_structural_constraints", input.visual.coordinateFrameId, input.visual.clockDomainId,
            listOf(visualNode.nodeId, geometryNode.nodeId, boundaryNode.nodeId), product.dependencyGroupIds, product.identifiability.toGate3(),
            listOf("NULL_BODY_SUPPORT_ROOM_HIDDEN_AND_NO_MODE_BRANCHES_FIRST_CLASS", "DISCRETE_ALTERNATIVES_NOT_COMPRESSED_TO_COVARIANCE",
                "NO_MATERIAL_DENSITY_MODULUS_STIFFNESS_OR_MASS_POINT_ESTIMATE"), product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload)
        derivedNodes += root
        derivedEdges += rootSources.map { ScientificLineageEdge(it, rootId,
            if (it in listOf(association.nodeId) || it in candidateNodes.values) LineageEdgeKind.DERIVED_FROM else LineageEdgeKind.CONDITIONAL_ON) }
        val context = input.context.appendAll(derivedNodes, derivedEdges, listOf(
            org.framechanics.app.lineage.ScientificExecutionRecordFactory.create(rootId, product.performance.runtimeNanos)))
        return LineageBoundGeneralizedModalProduct.verified(root.payloadJson, rootId, product, input, context)
    }
}

internal object GeneralizedModalHandoffFactory {
    fun toGlobal(value: LineageBoundGeneralizedModalProduct): GeneralizedModalToGlobalHandoff {
        val root = value.context.graph.nodes.singleOrNull { it.nodeId == value.resultNodeId }
            ?: throw IllegalArgumentException("GENERALIZED_MODAL_RESULT_NOT_ADMITTED")
        require(root.nodeKind == LineageNodeKind.GENERALIZED_MODAL_VIBRATION_MIXTURE && root.payloadJson == value.productJson &&
            root.payloadSha256 == ScientificLineageDigests.sha256(value.productJson.toByteArray())) { "GENERALIZED_MODAL_RESULT_INTEGRITY_FAILURE" }
        val payload = JSONObject().put("source_modal_node_id", root.nodeId).put("body_structural_constraint_alternatives",
            value.product.candidates.map { candidate -> JSONObject().put("mode_hypothesis_id", candidate.modeHypothesisId)
                .put("owner_kind", candidate.ownerKind.name).put("candidate_body_ids", candidate.candidateBodyIds)
                .put("support_candidate_ids", candidate.supportCandidateIds).put("event_hypothesis_ids", candidate.eventHypothesisIds)
                .put("identity_topology_ids", candidate.identityTopologyIds).put("camera_hypothesis_ids", candidate.cameraHypothesisIds)
                .put("structural_model_family", candidate.structuralModelFamily.name).put("boundary_hypothesis_id", candidate.boundaryHypothesisId ?: JSONObject.NULL)
                .put("mode_index_alternatives", candidate.modeIndexAlternatives.map(ModeIndexAlternative::toJson))
                .put("constraints", candidate.constraints.map(StructuralIdentifiabilityConstraint::toJson))
                .put("gauges", candidate.gauges.map(StructuralGauge::toJson)).put("dependency_group_ids", candidate.dependencyGroupIds)
                .put("identifiability", candidate.identifiability.name).put("model_adequacy", candidate.modelAdequacy) })
            .put("count_alternatives", value.product.countAlternatives.map(ModalCountAlternative::toJson))
            .put("weight_semantics", ModalWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY.name)
            .put("material_property_estimates", "ABSENT_REQUIRES_LATER_GLOBAL_INFERENCE")
            .put("absolute_mass_estimates", "ABSENT_REQUIRES_LATER_GLOBAL_INFERENCE")
        return GeneralizedModalToGlobalHandoff.verified(root.nodeId, root.payloadSha256, payload.toString(), listOf(
            "DEPENDENCY_AUDIT_REQUIRED_BEFORE_GLOBAL_COMBINATION", "BODY_EVENT_SOURCE_BOUNDARY_MODEL_ALTERNATIVES_RETAINED",
            "NO_MATERIAL_OR_ABSOLUTE_MASS_SOLVED_IN_MODAL_LAYER"), value.context)
    }
}

private fun GeneralizedModalVibrationProduct.toJson(config: GeneralizedModalConfiguration) = JSONObject()
    .put("schema_name", schemaName).put("schema_version", schemaVersion).put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion)
    .put("validation_status", validationStatus).put("source_association_node_id", sourceAssociationNodeId).put("source_association_sha256", sourceAssociationSha256)
    .put("visual_evidence_id", visualEvidenceId).put("geometry_evidence_id", geometryEvidenceId).put("boundary_evidence_id", boundaryEvidenceId)
    .put("status", status.name).put("configuration", JSONObject().put("maximum_candidates", config.maximumCandidates)
        .put("maximum_working_hypotheses", config.maximumWorkingHypotheses).put("maximum_model_families_per_evidence_pair", config.maximumModelFamiliesPerEvidencePair)
        .put("maximum_mode_indices_per_candidate", config.maximumModeIndicesPerCandidate)
        .put("retained_harmonic_orders", listOf(config.retainedHarmonicOrders.first, config.retainedHarmonicOrders.last)))
    .put("candidates", candidates.map(StructuralModeCandidate::toJson)).put("count_alternatives", countAlternatives.map(ModalCountAlternative::toJson))
    .put("pruning_records", pruningRecords.map { JSONObject().put("hypothesis_id", it.hypothesisId).put("deterministic_rank", it.deterministicRank)
        .put("relative_score", it.relativeScore).put("reason", it.reason) })
    .put("identifiability", identifiability.name).put("model_adequacy", modelAdequacy).put("dependency_group_ids", dependencyGroupIds)
    .put("diagnostics", diagnostics).put("performance", performance.toJson())
    .put("material_property_estimates", "ABSENT_FORBIDDEN_IN_MODAL_LAYER").put("absolute_mass_estimates", "ABSENT_FORBIDDEN_IN_MODAL_LAYER")

private fun StructuralModeCandidate.toJson() = JSONObject().put("mode_hypothesis_id", modeHypothesisId).put("owner_kind", ownerKind.name)
    .put("candidate_body_ids", candidateBodyIds).put("support_candidate_ids", supportCandidateIds).put("acoustic_component_ids", acousticComponentIds)
    .put("visual_observation_ids", visualObservationIds).put("event_hypothesis_ids", eventHypothesisIds).put("identity_topology_ids", identityTopologyIds)
    .put("camera_hypothesis_ids", cameraHypothesisIds).put("structural_model_family", structuralModelFamily.name)
    .put("boundary_hypothesis_id", boundaryHypothesisId ?: JSONObject.NULL).put("response_alternatives", responseAlternatives.map(Enum<*>::name))
    .put("frequency_relation", frequencyRelation.name).put("frequency_interval_hz", frequencyIntervalHz.toJson()).put("damping_evidence", dampingEvidenceJson?.let(::JSONObject) ?: JSONObject.NULL)
    .put("mode_index_alternatives", modeIndexAlternatives.map(ModeIndexAlternative::toJson)).put("projected_mode_shape", projectedModeShape?.toJson() ?: JSONObject.NULL)
    .put("geometry_hypothesis_ids", geometryHypothesisIds).put("constraints", constraints.map(StructuralIdentifiabilityConstraint::toJson))
    .put("gauges", gauges.map(StructuralGauge::toJson)).put("relative_score", relativeScore).put("weight_semantics", weightSemantics.name)
    .put("identifiability", identifiability.name).put("model_adequacy", modelAdequacy).put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)

private fun ProjectedModeShapeEvidence.toJson() = JSONObject().put("visual_observation_id", visualObservationId).put("samples", samples.map { sample -> JSONObject()
    .put("feature_id", sample.featureId).put("image_x", sample.imageX).put("image_y", sample.imageY)
    .put("relative_displacement_real", sample.relativeDisplacementReal).put("relative_displacement_imaginary", sample.relativeDisplacementImaginary)
    .put("covariance", sample.covariance).put("observed", sample.observed) }).put("normalization_gauge", normalizationGauge)
    .put("phase_sign_gauge", phaseSignGauge).put("coverage_status", coverageStatus).put("identifiability", identifiability.name).put("diagnostics", diagnostics)
private fun ModeIndexAlternative.toJson() = JSONObject().put("mode_index", modeIndex ?: JSONObject.NULL).put("relative_score", relativeScore).put("diagnostics", diagnostics)
private fun StructuralIdentifiabilityConstraint.toJson() = JSONObject().put("constraint_id", constraintId).put("expression", expression).put("interval", interval.toJson())
    .put("unit", unit ?: JSONObject.NULL).put("status", status.name).put("dependency_group_ids", dependencyGroupIds).put("assumptions", assumptions).put("missing_evidence", missingEvidence)
private fun StructuralGauge.toJson() = JSONObject().put("gauge_id", gaugeId).put("parameter_ids", parameterIds)
    .put("dimensionless_null_directions", dimensionlessNullDirections).put("identifiable_combination", identifiableCombination).put("diagnostics", diagnostics)
private fun ModalCountAlternative.toJson() = JSONObject().put("alternative_id", alternativeId).put("count_interval", listOf(countInterval.first, countInterval.last))
    .put("relative_score", relativeScore).put("weight_semantics", ModalWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY.name).put("status", status.name).put("diagnostics", diagnostics)
private fun GeneralizedModalPerformance.toJson() = JSONObject().put("acoustic_component_count", acousticComponentCount).put("visual_observation_count", visualObservationCount)
    .put("generated_candidate_count", generatedCandidateCount).put("retained_candidate_count", retainedCandidateCount).put("pruned_candidate_count", prunedCandidateCount)
    .put("estimated_state_bytes", estimatedStateBytes)
private fun ClosedFloatingPointRange<Double>?.toJson(): Any = this?.let { listOf(it.start, it.endInclusive) } ?: JSONObject.NULL

private fun org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.toGate3() = when (this) {
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.DIRECTLY_OBSERVED,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.IDENTIFIABLE -> Gate3Identifiability.IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.AUXILIARY_INFERENCE -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA
}
