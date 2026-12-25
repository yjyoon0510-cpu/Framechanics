package org.framechanics.app.gate6.association

import java.io.File
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.json.JSONArray
import org.json.JSONObject

internal object GeneralizedAudiovisualLineageExecutor {
    fun execute(input: AdmittedAudiovisualAssociationEvidence, config: AudiovisualAssociationConfiguration): LineageBoundAudiovisualAssociationProduct {
        require(ScientificLineageDigests.sha256(File(input.clock.canonicalPath).readBytes()) == input.clock.artifactSha256) { "AUDIOVISUAL_CLOCK_EVIDENCE_CHANGED" }
        require(ScientificLineageDigests.sha256(File(input.propagation.canonicalPath).readBytes()) == input.propagation.artifactSha256) { "AUDIOVISUAL_PROPAGATION_EVIDENCE_CHANGED" }
        val acousticRoot = input.context.graph.nodes.singleOrNull { it.nodeId == input.boundary.sourceAcousticNodeId }
            ?: throw IllegalArgumentException("AUDIOVISUAL_ACOUSTIC_ROOT_NOT_ADMITTED")
        require(acousticRoot.nodeKind == LineageNodeKind.GENERALIZED_ACOUSTIC_MIXTURE && acousticRoot.payloadSha256 == input.boundary.sourceAcousticSha256) {
            "AUDIOVISUAL_ACOUSTIC_ROOT_INTEGRITY_FAILURE"
        }
        val clockNode = requireNotNull(input.context.graph.nodes.singleOrNull { it.nodeId == input.clock.evidenceId && it.nodeKind == LineageNodeKind.AUDIOVISUAL_CLOCK_RELATION_EVIDENCE })
        val propagationNode = requireNotNull(input.context.graph.nodes.singleOrNull { it.nodeId == input.propagation.evidenceId && it.nodeKind == LineageNodeKind.ACOUSTIC_PROPAGATION_EVIDENCE })
        val product = GeneralizedAudiovisualAssociationInference.infer(input, config)
        val eventNodes = input.context.graph.nodes.filter { it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS }.associateBy { it.eventIds.singleOrNull() }
        val transientNodes = input.context.graph.nodes.filter { it.nodeKind == LineageNodeKind.ACOUSTIC_TRANSIENT_HYPOTHESIS }.mapNotNull { node ->
            runCatching { JSONObject(node.payloadJson).getString("transient_id") to node }.getOrNull()
        }.toMap()
        val visualRoot = input.context.graph.nodes.singleOrNull { it.nodeId == product.sourceVisualEventMixtureNodeId && it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_MIXTURE }
            ?: throw IllegalArgumentException("AUDIOVISUAL_VISUAL_MIXTURE_ROOT_NOT_ADMITTED")
        require(visualRoot.payloadSha256 == product.sourceVisualEventMixtureSha256) { "AUDIOVISUAL_VISUAL_MIXTURE_ROOT_INTEGRITY_FAILURE" }
        val derivedNodes = mutableListOf<org.framechanics.app.lineage.ScientificLineageNode>()
        val derivedEdges = mutableListOf<ScientificLineageEdge>()
        val edgeNodeIds = product.edges.associate { edge ->
            val payload = edge.toJson().toString(); val id = ScientificLineageFactory.semanticId("audiovisual_edge", payload)
            val sources = (edge.visualEventIds.mapNotNull(eventNodes::get).map { it.nodeId } + edge.acousticTransientIds.mapNotNull(transientNodes::get).map { it.nodeId } +
                listOf(clockNode.nodeId, propagationNode.nodeId)).distinct()
            require(sources.size >= 4) { "AUDIOVISUAL_EDGE_EXACT_EVENT_TRANSIENT_LINEAGE_MISSING" }
            val node = ScientificLineageFactory.node(id, LineageNodeKind.AUDIOVISUAL_ASSOCIATION_HYPOTHESIS, LineageGate.GATE6,
                GENERALIZED_AV_ALGORITHM_ID, GENERALIZED_AV_ALGORITHM_VERSION, sources, emptyList(), edge.visualEventIds, "second",
                "audiovisual_timing", input.clock.audioClockDomainId, listOf(clockNode.nodeId, propagationNode.nodeId), edge.dependencyGroupIds,
                edge.identifiability.toGate3(), listOf("COMPATIBILITY_NOT_BODY_MODE_OR_CONTACT", "RELATIVE_SCORE_NOT_PROBABILITY"),
                product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload)
            derivedNodes += node
            derivedEdges += sources.map { ScientificLineageEdge(it, id, if (it in listOf(clockNode.nodeId, propagationNode.nodeId)) LineageEdgeKind.CONDITIONAL_ON else LineageEdgeKind.DERIVED_FROM) }
            edge.edgeId to id
        }
        val payload = product.toJson(config).toString()
        val rootId = ScientificLineageFactory.semanticId("generalized_audiovisual", payload)
        val sources = (listOf(visualRoot.nodeId, acousticRoot.nodeId, clockNode.nodeId, propagationNode.nodeId) +
            eventNodes.values.map { it.nodeId } + transientNodes.values.map { it.nodeId } + edgeNodeIds.values).distinct()
        val root = ScientificLineageFactory.node(rootId, LineageNodeKind.GENERALIZED_AUDIOVISUAL_ASSOCIATION_MIXTURE, LineageGate.GATE6,
            GENERALIZED_AV_ALGORITHM_ID, GENERALIZED_AV_ALGORITHM_VERSION, sources, emptyList(), product.edges.flatMap { it.visualEventIds }.distinct(),
            "second", "audiovisual_timing", input.clock.audioClockDomainId, listOf(clockNode.nodeId, propagationNode.nodeId), product.dependencyGroupIds,
            product.identifiability.toGate3(), listOf("NULL_TOPOLOGIES_FIRST_CLASS", "NO_NEAREST_MATCH", "NO_BODY_MODE_MATERIAL_MASS_OR_MECHANICS_OVERRIDE"),
            product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload)
        derivedNodes += root
        derivedEdges += sources.map { ScientificLineageEdge(it, rootId, if (it in listOf(clockNode.nodeId, propagationNode.nodeId)) LineageEdgeKind.CONDITIONAL_ON else LineageEdgeKind.DERIVED_FROM) }
        val context = input.context.appendAll(derivedNodes, derivedEdges, listOf(
            org.framechanics.app.lineage.ScientificExecutionRecordFactory.create(rootId, product.performance.runtimeNanos)))
        return LineageBoundAudiovisualAssociationProduct.verified(root.payloadJson, rootId, product, input, context)
    }
}

object GeneralizedAudiovisualHandoffFactory {
    internal fun toModal(value: LineageBoundAudiovisualAssociationProduct): GeneralizedAudiovisualToModalHandoff {
        val root = value.context.graph.nodes.singleOrNull { it.nodeId == value.resultNodeId }
            ?: throw IllegalArgumentException("AUDIOVISUAL_RESULT_NOT_ADMITTED")
        require(root.nodeKind == LineageNodeKind.GENERALIZED_AUDIOVISUAL_ASSOCIATION_MIXTURE && root.payloadJson == value.productJson &&
            root.payloadSha256 == ScientificLineageDigests.sha256(value.productJson.toByteArray())) { "AUDIOVISUAL_RESULT_INTEGRITY_FAILURE" }
        val acousticRoot = value.context.graph.nodes.singleOrNull { it.nodeId == value.product.sourceAcousticNodeId }
            ?: throw IllegalArgumentException("AUDIOVISUAL_SOURCE_ACOUSTIC_RESULT_NOT_ADMITTED")
        require(acousticRoot.nodeKind == LineageNodeKind.GENERALIZED_ACOUSTIC_MIXTURE &&
            acousticRoot.payloadSha256 == value.product.sourceAcousticSha256 &&
            acousticRoot.payloadSha256 == ScientificLineageDigests.sha256(acousticRoot.payloadJson.toByteArray())) {
            "AUDIOVISUAL_SOURCE_ACOUSTIC_RESULT_INTEGRITY_FAILURE"
        }
        val acousticPayload = JSONObject(acousticRoot.payloadJson)
        val payload = JSONObject().put("association_topologies", value.product.topologies.map(AudiovisualAssociationTopology::toJson))
            .put("association_edges", value.product.edges.map(AudiovisualAssociationEdge::toJson))
            .put("visual_event_hypotheses", JSONArray(value.admitted.visualEventEvidenceJson))
            // Modal admission needs the exact admitted component observations rather than the
            // reduced temporal-support view used by association inference. Re-read them from
            // the integrity-verified acoustic root so frequency/damping/count/source evidence
            // cannot be caller-attached after the audiovisual computation.
            .put("acoustic_component_candidates", acousticPayload.getJSONArray("components"))
            .put("acoustic_component_count_alternatives", acousticPayload.getJSONArray("component_count_alternatives"))
            .put("acoustic_source_alternatives", acousticPayload.getJSONArray("source_alternatives"))
            .put("acoustic_processing_diagnostics", acousticPayload.getJSONObject("processing_diagnostics"))
            .put("component_to_body_assignment", "ABSENT_REQUIRES_LATER_MODAL_BODY_ASSOCIATION")
            .put("source_roles_remain_alternatives", true).put("support_alternatives_remain", true).toString()
        return GeneralizedAudiovisualToModalHandoff.verified(root.nodeId, root.payloadSha256, payload,
            listOf("NO_COMPONENT_TO_BODY_ASSIGNMENT", "NO_MATERIAL_MASS_STIFFNESS_OR_DENSITY", "NO_CONFIRMED_IMPACT_CAUSE", "PARTICIPANTS_ARE_NOT_ACOUSTIC_SOURCES"), value.context)
    }
}

private fun GeneralizedAudiovisualAssociationProduct.toJson(config: AudiovisualAssociationConfiguration) = JSONObject()
    .put("schema_name", schemaName).put("schema_version", schemaVersion).put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion)
    .put("validation_status", validationStatus).put("source_visual_event_mixture_node_id", sourceVisualEventMixtureNodeId)
    .put("source_visual_event_mixture_sha256", sourceVisualEventMixtureSha256)
    .put("source_acoustic_node_id", sourceAcousticNodeId).put("source_acoustic_sha256", sourceAcousticSha256)
    .put("clock_evidence_id", clockEvidenceId).put("propagation_evidence_id", propagationEvidenceId).put("status", status.name)
    .put("clock_hypotheses", clockHypotheses.map { it.toJson() })
    .put("propagation_hypotheses", propagationHypotheses.map { it.toJson() })
    .put("emission_hypotheses", emissionHypotheses.map { it.toJson() })
    .put("configuration", JSONObject().put("maximum_candidate_edges", config.maximumCandidateEdges).put("maximum_topologies", config.maximumTopologies)
        .put("maximum_edges_per_topology", config.maximumEdgesPerTopology).put("maximum_working_hypotheses", config.maximumWorkingHypotheses)
        .put("null_branch_relative_score", config.nullBranchRelativeScore))
    .put("edges", edges.map(AudiovisualAssociationEdge::toJson)).put("topologies", topologies.map(AudiovisualAssociationTopology::toJson))
    .put("timing_gauges", timingGauges.map { it.toJson() }).put("pruning_records", pruningRecords.map { JSONObject()
        .put("hypothesis_id", it.hypothesisId).put("deterministic_rank", it.deterministicRank).put("relative_score", it.relativeScore).put("reason", it.reason) })
    .put("identifiability", identifiability.name).put("model_adequacy", modelAdequacy).put("performance", performance.toJson())
    .put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)

private fun AudiovisualAssociationEdge.toJson() = JSONObject().put("edge_id", edgeId).put("visual_event_ids", visualEventIds)
    .put("acoustic_transient_ids", acousticTransientIds).put("clock_hypothesis_id", clockHypothesisId)
    .put("propagation_hypothesis_id", propagationHypothesisId).put("emission_hypothesis_id", emissionHypothesisId)
    .put("predicted_audio_onset_seconds", predictedAudioOnsetSeconds.toJson()).put("observed_audio_onset_seconds", observedAudioOnsetSeconds.toJson())
    .put("combined_standard_uncertainty_seconds", combinedStandardUncertaintySeconds ?: JSONObject.NULL).put("temporally_compatible", temporallyCompatible)
    .put("source_roles", sourceRoles.map(Enum<*>::name)).put("relative_score", relativeScore).put("weight_semantics", AudiovisualWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY.name)
    .put("identifiability", identifiability.name).put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)

private fun AudiovisualAssociationTopology.toJson() = JSONObject().put("topology_id", topologyId).put("edge_ids", edgeIds)
    .put("unmatched_visual_event_ids", unmatchedVisualEventIds).put("unmatched_acoustic_transient_ids", unmatchedAcousticTransientIds)
    .put("unrelated_acoustic_transient_ids", unrelatedAcousticTransientIds).put("clock_hypothesis_id", clockHypothesisId ?: JSONObject.NULL)
    .put("status", status.name).put("relative_score", relativeScore).put("weight_semantics", weightSemantics.name)
    .put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)

private fun AudiovisualTimingGauge.toJson() = JSONObject().put("parameter_ids", parameterIds).put("dimensionless_null_directions", dimensionlessNullDirections)
    .put("identifiable_combination", identifiableCombination).put("individual_status", individualStatus.name).put("diagnostics", diagnostics)
private fun AudiovisualAssociationPerformance.toJson() = JSONObject().put("visual_event_count", visualEventCount).put("acoustic_transient_count", acousticTransientCount)
    .put("clock_hypothesis_count", clockHypothesisCount).put("generated_edge_count", generatedEdgeCount).put("retained_edge_count", retainedEdgeCount)
    .put("generated_topology_count", generatedTopologyCount).put("retained_topology_count", retainedTopologyCount).put("pruned_topology_count", prunedTopologyCount)
    .put("estimated_state_bytes", estimatedStateBytes)
private fun AudiovisualClockHypothesis.toJson() = JSONObject().put("hypothesis_id", hypothesisId).put("kind", kind.name)
    .put("offset_seconds", offsetSeconds ?: JSONObject.NULL).put("drift_fraction", driftFraction ?: JSONObject.NULL)
    .put("offset_standard_deviation_seconds", offsetStandardDeviationSeconds ?: JSONObject.NULL)
    .put("drift_standard_deviation", driftStandardDeviation ?: JSONObject.NULL).put("valid_visual_time_seconds", validVisualTimeSeconds.toJson())
    .put("reset_state", resetState.name).put("independently_calibrated", independentlyCalibrated).put("relative_score", relativeScore)
    .put("weight_semantics", AudiovisualWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY.name).put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)
private fun AcousticPropagationHypothesis.toJson() = JSONObject().put("hypothesis_id", hypothesisId).put("delay_seconds", delaySeconds.toJson())
    .put("distance_metres", distanceMetres.toJson()).put("sound_speed_metres_per_second", soundSpeedMetresPerSecond.toJson())
    .put("microphone_location_state", microphoneLocationState).put("source_locations", sourceLocations).put("source_roles", sourceRoles.map(Enum<*>::name))
    .put("independently_calibrated", independentlyCalibrated).put("identifiability", identifiability.name).put("relative_score", relativeScore)
    .put("weight_semantics", AudiovisualWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY.name).put("dependency_group_ids", dependencyGroupIds)
    .put("assumptions", assumptions).put("diagnostics", diagnostics)
private fun AcousticEmissionHypothesis.toJson() = JSONObject().put("hypothesis_id", hypothesisId).put("kind", kind.name)
    .put("delay_seconds", delaySeconds.toJson()).put("independently_calibrated", independentlyCalibrated).put("relative_score", relativeScore)
    .put("weight_semantics", AudiovisualWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY.name).put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)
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
