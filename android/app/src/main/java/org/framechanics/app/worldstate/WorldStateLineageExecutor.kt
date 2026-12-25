package org.framechanics.app.worldstate

import org.framechanics.app.camera.CameraPerceptionHandoff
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

class LineageBoundWorldStateProduct private constructor(
    val productJson: String,
    val resultNodeId: String,
    val context: ScientificLineageContext,
    val status: WorldStateStatus,
    val diagnostics: List<String>,
) {
    companion object {
        internal fun verified(json: String, nodeId: String, context: ScientificLineageContext, status: WorldStateStatus, diagnostics: List<String>) =
            LineageBoundWorldStateProduct(json, nodeId, context, status, diagnostics)
    }
}

object WorldStateLineageExecutor {
    fun execute(handoff: CameraPerceptionHandoff, configuration: WorldStateConfiguration): LineageBoundWorldStateProduct {
        var context = handoff.lineageContext
        val cameraNode = context.graph.nodes.singleOrNull { it.nodeId == handoff.sourceCameraProductNodeId }
            ?: throw IllegalArgumentException("CAMERA_HANDOFF_RESULT_NODE_NOT_ADMITTED")
        require(cameraNode.payloadSha256 == handoff.sourceCameraProductSha256) { "CAMERA_HANDOFF_DIGEST_MISMATCH" }
        require(cameraNode.nodeKind == LineageNodeKind.CAMERA_STATE_HYPOTHESIS) { "WORLD_STATE_SOURCE_NOT_CAMERA_HYPOTHESIS" }
        val result = WorldStateInference.infer(handoff, configuration)
        val knownIds = context.graph.nodes.map { it.nodeId }.toSet()
        val observationNodeIds = result.observations.map { observation ->
            val id = "world_observation:${observation.observationId}:${handoff.sourceCameraProductSha256.take(12)}"
            val sources = (listOf(cameraNode.nodeId) + observation.lineageNodeIds.filter(knownIds::contains)).distinct()
            val node = ScientificLineageFactory.node(
                id, LineageNodeKind.LOCAL_VISUAL_OBSERVATION, LineageGate.GATE3, WORLD_STATE_ALGORITHM_ID, WORLD_STATE_ALGORITHM_VERSION,
                sources, emptyList(), emptyList(), "pixel", "camera_sensor_pixel", null, cameraNode.calibrationNodeIds,
                observation.dependencyGroupIds, Gate3Identifiability.WEAKLY_IDENTIFIABLE,
                listOf("IMAGE_OBSERVATION_NOT_PHYSICAL_BODY", "CAMERA_HYPOTHESIS_CONDITIONAL"), "SYNTHETICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION,
                JSONObject().put("observation_id", observation.observationId).put("track_fragment_id", observation.trackFragmentId)
                    .put("from_pts_us", observation.fromPresentationTimeUs).put("to_pts_us", observation.toPresentationTimeUs)
                    .put("covariance_component_indices", observation.covarianceComponentIndices).put("quality", observation.quality.name).toString())
            context = context.append(node, sources.map { ScientificLineageEdge(it, id, LineageEdgeKind.DERIVED_FROM) })
            observation.observationId to id
        }.toMap()
        val trackNodeIds = result.trackFragments.associate { fragment ->
            val id = "world_track:${fragment.trackFragmentId}:${handoff.sourceCameraProductSha256.take(12)}"
            val sources = fragment.orderedObservationIds.mapNotNull(observationNodeIds::get)
            val node = ScientificLineageFactory.node(id, LineageNodeKind.LOCAL_TRACK_FRAGMENT, LineageGate.GATE3, WORLD_STATE_ALGORITHM_ID, WORLD_STATE_ALGORITHM_VERSION,
                sources, emptyList(), emptyList(), "pixel", "camera_sensor_pixel", null, cameraNode.calibrationNodeIds, fragment.dependencyGroupIds,
                Gate3Identifiability.WEAKLY_IDENTIFIABLE, listOf("TRACK_FRAGMENT_IS_EVIDENCE_NOT_BODY", "TRACK_LOSS_NOT_BODY_DEATH"),
                "SYNTHETICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION,
                JSONObject().put("track_fragment_id", fragment.trackFragmentId).put("observation_ids", fragment.orderedObservationIds)
                    .put("termination_alternatives", fragment.terminationAlternatives.map { it.name }).toString())
            context = context.append(node, sources.map { ScientificLineageEdge(it, id, LineageEdgeKind.DERIVED_FROM) })
            fragment.trackFragmentId to id
        }
        val bodyNodeIds = result.bodyHypotheses.associate { body ->
            val id = "world_body:${body.bodySegmentId}:${handoff.sourceCameraProductSha256.take(12)}"
            val sources = body.supportingTrackFragmentIds.mapNotNull(trackNodeIds::get)
            val node = ScientificLineageFactory.node(id, LineageNodeKind.ANONYMOUS_BODY_HYPOTHESIS, LineageGate.GATE3, WORLD_STATE_ALGORITHM_ID, WORLD_STATE_ALGORITHM_VERSION,
                sources, listOf(body.bodySegmentId), emptyList(), "pixel", "camera_sensor_pixel", null, cameraNode.calibrationNodeIds, body.dependencyGroupIds,
                body.bodyExistenceIdentifiability.toGate3(), listOf("ANONYMOUS_BODY_ROLE_ALTERNATIVE", "NO_SEMANTIC_CLASS", "NO_CONTACT_OR_PHYSICS"),
                "SYNTHETICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION,
                JSONObject().put("body_segment_id", body.bodySegmentId).put("role_alternatives", body.roleAlternatives.map { it.role.name })
                    .put("birth_alternatives", body.birthAlternatives.map { it.name }).put("termination_alternatives", body.terminationAlternatives.map { it.name })
                    .put("existence_identifiability", body.bodyExistenceIdentifiability.name).toString())
            context = context.append(node, sources.map { ScientificLineageEdge(it, id, LineageEdgeKind.DERIVED_FROM) })
            body.bodySegmentId to id
        }
        val topologyNodeIds = result.identityTopologies.associate { topology ->
            val id = "world_topology:${ScientificLineageDigests.sha256(topology.topologyId.toByteArray()).take(20)}"
            val sources = (topology.segmentToAnonymousBodyId.keys.mapNotNull(bodyNodeIds::get) + cameraNode.nodeId).distinct()
            val node = ScientificLineageFactory.node(id, LineageNodeKind.WORLD_IDENTITY_TOPOLOGY, LineageGate.GATE3, WORLD_STATE_ALGORITHM_ID, WORLD_STATE_ALGORITHM_VERSION,
                sources, topology.segmentToAnonymousBodyId.values.distinct(), emptyList(), null, "camera_conditioned_world_state", null, cameraNode.calibrationNodeIds,
                topology.dependencyGroupIds, topology.identifiability.toGate3(), listOf("IDENTITY_IS_GLOBAL_DISCRETE_HYPOTHESIS", "PERMUTATION_SYMMETRY_NOT_BROKEN_BY_ID_ORDER"),
                "SYNTHETICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION,
                JSONObject().put("topology_id", topology.topologyId).put("camera_hypothesis_id", topology.cameraHypothesisId)
                    .put("segment_to_body", JSONObject(topology.segmentToAnonymousBodyId)).put("selected_links", topology.selectedIdentityLinkIds)
                    .put("relative_score", topology.relativeScore).put("weight_semantics", topology.weightSemantics.name)
                    .put("permutation_symmetry_group_id", topology.permutationSymmetryGroupId ?: JSONObject.NULL).toString())
            context = context.append(node, sources.map { ScientificLineageEdge(it, id, LineageEdgeKind.CONDITIONAL_ON) })
            topology.topologyId to id
        }
        val product = result.toJson(configuration)
        val productText = product.toString()
        val rootId = ScientificLineageFactory.semanticId("world_state", product)
        val rootSources = topologyNodeIds.values.toList().ifEmpty { listOf(cameraNode.nodeId) }
        val root = ScientificLineageFactory.node(rootId, LineageNodeKind.WORLD_STATE_HYPOTHESIS, LineageGate.GATE3, WORLD_STATE_ALGORITHM_ID, WORLD_STATE_ALGORITHM_VERSION,
            rootSources, result.identityTopologies.flatMap { it.segmentToAnonymousBodyId.values }.distinct(), emptyList(), "pixel_and_relative_depth",
            "camera_conditioned_world_state", null, cameraNode.calibrationNodeIds, result.dependencyGroupIds, result.bodyCountIdentifiability.toGate3(),
            listOf("OPEN_BODY_COUNT", "RELATIVE_SCORES_NOT_PROBABILITIES", "PROJECTED_OVERLAP_NOT_CONTACT", "NO_METRIC_TRAJECTORY_WITHOUT_METRIC_EVIDENCE"),
            result.validationStatus, EvidenceClass.DERIVED_OBSERVATION, productText,
            materializeCanonicalScientificPayload = false)
        context = context.append(root, rootSources.map { ScientificLineageEdge(it, rootId, LineageEdgeKind.DERIVED_FROM) },
            org.framechanics.app.lineage.ScientificExecutionRecordFactory.create(rootId, result.performance.runtimeNanos))
        ScientificLineageValidator.requireValid(context.graph)
        return LineageBoundWorldStateProduct.verified(productText, rootId, context, result.status, result.diagnostics)
    }
}

class WorldStateToGate4Handoff private constructor(
    val schemaName: String,
    val schemaVersion: String,
    val sourceWorldStateNodeId: String,
    val sourceWorldStateSha256: String,
    val worldStatePayloadJson: String,
    val identityTopologyIds: List<String>,
    val cameraHypothesisIds: List<String>,
    val bodyCountMinimum: Int,
    val bodyCountMaximum: Int,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(nodeId: String, digest: String, payload: String, topologyIds: List<String>, cameraIds: List<String>, minimum: Int, maximum: Int,
                              diagnostics: List<String>, context: ScientificLineageContext) =
            WorldStateToGate4Handoff(WORLD_STATE_TO_GATE4_HANDOFF_SCHEMA, WORLD_STATE_TO_GATE4_HANDOFF_VERSION,
                nodeId, digest, payload, topologyIds, cameraIds, minimum, maximum, diagnostics, context)
    }
}

object WorldStateToGate4HandoffFactory {
    fun fromAcceptedProduct(product: LineageBoundWorldStateProduct): WorldStateToGate4Handoff {
        val node = product.context.graph.nodes.singleOrNull { it.nodeId == product.resultNodeId }
            ?: throw IllegalArgumentException("WORLD_STATE_NODE_NOT_ADMITTED")
        val canonical = JSONObject(product.productJson).toString()
        require(node.nodeKind == LineageNodeKind.WORLD_STATE_HYPOTHESIS && node.payloadJson == canonical && node.payloadSha256 == ScientificLineageDigests.sha256(canonical.toByteArray())) { "WORLD_STATE_PAYLOAD_NOT_EXACT_LINEAGE_RESULT" }
        val root = JSONObject(canonical)
        require(root.getString("schema_name") == WORLD_STATE_SCHEMA && root.getString("schema_version").substringBefore('.') == WORLD_STATE_VERSION.substringBefore('.'))
        val forbidden = setOf("contact", "collision", "mass", "material", "impulse", "restitution", "friction", "metric_trajectory")
        require(forbidden.none { root.has(it) }) { "LATER_GATE_PHYSICS_FORBIDDEN_IN_WORLD_STATE_HANDOFF" }
        val topologies = root.getJSONArray("identity_topologies").objects().map { it.getString("topology_id") }
        val cameras = root.getJSONArray("world_alternatives").objects().map { it.getString("camera_hypothesis_id") }.distinct()
        return WorldStateToGate4Handoff.verified(node.nodeId, node.payloadSha256, canonical, topologies, cameras,
            root.getInt("body_count_minimum"), root.getInt("body_count_maximum"), root.getJSONArray("diagnostics").strings(), product.context)
    }
}

private fun CameraConditionedWorldState.toJson(configuration: WorldStateConfiguration): JSONObject = JSONObject()
    .put("schema_name", schemaName).put("schema_version", schemaVersion).put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion)
    .put("validation_status", validationStatus).put("status", status.name).put("configuration", JSONObject()
        .put("maximum_world_hypotheses", configuration.maximumWorldHypotheses).put("maximum_identity_topologies_per_camera", configuration.maximumIdentityTopologiesPerCamera)
        .put("minimum_observations_per_track_fragment", configuration.minimumObservationsPerTrackFragment).put("maximum_reconnection_gap_us", configuration.maximumReconnectionGapUs)
        .put("association_squared_mahalanobis_limit", configuration.associationSquaredMahalanobisLimit).put("maximum_working_observations", configuration.maximumWorkingObservations))
    .put("timing_reference", JSONObject(timingReferencePayloadJson)).put("rolling_shutter_state", rollingShutterState).put("exposure_blur_state", exposureBlurState)
    .put("body_count_minimum", bodyCountMinimum).put("body_count_maximum", bodyCountMaximum).put("body_count_identifiability", bodyCountIdentifiability.name)
    .put("observations", observations.map { value -> JSONObject().put("observation_id", value.observationId).put("track_fragment_id", value.trackFragmentId)
        .put("from_pts_us", value.fromPresentationTimeUs).put("to_pts_us", value.toPresentationTimeUs).put("from_pixel", listOf(value.fromSensorPixel.x, value.fromSensorPixel.y))
        .put("to_pixel", listOf(value.toSensorPixel.x, value.toSensorPixel.y)).put("covariance_component_indices", value.covarianceComponentIndices)
        .put("quality", value.quality.name).put("relative_inverse_depth", value.relativeInverseDepth ?: JSONObject.NULL).put("dependency_group_ids", value.dependencyGroupIds).put("lineage_node_ids", value.lineageNodeIds) })
    .put("joint_localization_covariance_px2", jointLocalizationCovariancePx2)
    .put("track_fragments", trackFragments.map { value -> JSONObject().put("track_fragment_id", value.trackFragmentId).put("observation_ids", value.orderedObservationIds)
        .put("first_pts_us", value.firstPresentationTimeUs).put("last_pts_us", value.lastPresentationTimeUs).put("termination_alternatives", value.terminationAlternatives.map { it.name }) })
    .put("body_hypotheses", bodyHypotheses.map { body -> JSONObject().put("body_segment_id", body.bodySegmentId).put("supporting_track_fragment_ids", body.supportingTrackFragmentIds)
        .put("role_alternatives", body.roleAlternatives.map { JSONObject().put("role", it.role.name).put("relative_score", it.relativeScore).put("evidence", it.evidence) })
        .put("birth_alternatives", body.birthAlternatives.map { it.name }).put("termination_alternatives", body.terminationAlternatives.map { it.name })
        .put("deformation_state", body.deformationState.name).put("existence_identifiability", body.bodyExistenceIdentifiability.name)
        .put("conditional_states", body.conditionalStates.map { state -> JSONObject().put("camera_hypothesis_id", state.cameraHypothesisId).put("pts_us", state.presentationTimeUs)
            .put("existence", state.existence.name).put("visibility", state.visibility.name).put("location_observed", state.locationObserved)
            .put("center_pixel", state.centerSensorPixel?.let { listOf(it.x, it.y) } ?: JSONObject.NULL).put("location_covariance_px2", state.locationCovariancePx2 ?: JSONObject.NULL)
            .put("residual_velocity_px_per_s", state.residualImageVelocityPxPerSecond?.let { listOf(it.x, it.y) } ?: JSONObject.NULL)
            .put("state_semantics", state.stateEvidenceSemantics.name).put("depth_state", state.depthState.name).put("relative_inverse_depth", state.relativeInverseDepth ?: JSONObject.NULL)
            .put("supporting_observation_ids", state.supportingObservationIds).put("diagnostics", state.diagnostics) }) })
    .put("identity_links", identityLinks.map { value -> JSONObject().put("link_id", value.linkId).put("predecessor_segment_id", value.predecessorSegmentId)
        .put("successor_segment_id", value.successorSegmentId).put("gap_us", value.gapUs).put("squared_mahalanobis_residual", value.squaredMahalanobisResidual ?: JSONObject.NULL)
        .put("relative_score", value.relativeScore).put("evidence", value.evidence) })
    .put("identity_topologies", identityTopologies.map { value -> JSONObject().put("topology_id", value.topologyId).put("camera_hypothesis_id", value.cameraHypothesisId)
        .put("segment_to_anonymous_body_id", JSONObject(value.segmentToAnonymousBodyId)).put("selected_identity_link_ids", value.selectedIdentityLinkIds)
        .put("count", value.count).put("relative_score", value.relativeScore).put("weight_semantics", value.weightSemantics.name).put("identifiability", value.identifiability.name)
        .put("permutation_symmetry_group_id", value.permutationSymmetryGroupId ?: JSONObject.NULL).put("visibility_cause_alternatives", value.visibilityCauseAlternatives)
        .put("dependency_group_ids", value.dependencyGroupIds).put("lineage_node_ids", value.lineageNodeIds) })
    .put("body_count_alternatives", bodyCountAlternatives.map { value -> JSONObject().put("count", value.count).put("camera_hypothesis_id", value.cameraHypothesisId)
        .put("topology_ids", value.topologyIds).put("relative_score", value.relativeScore).put("weight_semantics", value.weightSemantics.name).put("identifiability", value.identifiability.name) })
    .put("world_alternatives", worldAlternatives.map { value -> JSONObject().put("world_hypothesis_id", value.worldHypothesisId).put("camera_hypothesis_id", value.cameraHypothesisId)
        .put("camera_model_kind", value.cameraModelKind.name).put("identity_topology_id", value.identityTopologyId).put("body_count", value.bodyCount)
        .put("body_segment_ids", value.bodySegmentIdsTreatedAsBodies).put("nuisance_segment_ids", value.bodySegmentIdsTreatedAsNuisance)
        .put("relative_score", value.relativeScore).put("weight_semantics", value.weightSemantics.name).put("identifiability", value.identifiability.name)
        .put("model_adequacy", value.modelAdequacy).put("dependency_group_ids", value.dependencyGroupIds).put("lineage_node_ids", value.lineageNodeIds) })
    .put("pruning_records", pruningRecords.map { value -> JSONObject().put("hypothesis_id", value.hypothesisId).put("rank", value.deterministicRank)
        .put("relative_score", value.relativeScore).put("score_semantics", value.scoreSemantics.name).put("reason", value.reason).put("lineage_node_ids", value.lineageNodeIds)
        .put("semantic_signature", value.semanticSignature).put("semantic_classes", value.semanticClasses).put("stage", value.stage)
        .put("represented_candidate_count", value.representedCandidateCount) })
    .put("semantic_coverage", JSONObject().put("resource_cap", semanticCoverage.resourceCap)
        .put("generated_semantic_classes", semanticCoverage.generatedSemanticClasses).put("retained_semantic_classes", semanticCoverage.retainedSemanticClasses)
        .put("pruned_semantic_classes", semanticCoverage.prunedSemanticClasses).put("duplicate_collapsed_semantic_classes", semanticCoverage.duplicateCollapsedSemanticClasses)
        .put("coverage_complete", semanticCoverage.coverageComplete))
    .put("performance", JSONObject().put("input_observation_count", performance.inputObservationCount).put("track_fragment_count", performance.trackFragmentCount)
        .put("body_segment_count", performance.bodySegmentCount).put("generated_hypothesis_count", performance.generatedHypothesisCount)
        .put("retained_hypothesis_count", performance.retainedHypothesisCount).put("pruned_hypothesis_count", performance.prunedHypothesisCount)
        .put("estimated_state_bytes", performance.estimatedStateBytes))
    .put("dependency_group_ids", dependencyGroupIds).put("lineage_node_ids", lineageNodeIds).put("diagnostics", diagnostics)

private fun WorldIdentifiability.toGate3() = when (this) {
    WorldIdentifiability.IDENTIFIABLE -> Gate3Identifiability.IDENTIFIABLE
    WorldIdentifiability.WEAKLY_IDENTIFIABLE, WorldIdentifiability.MODEL_DEPENDENT -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    WorldIdentifiability.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    WorldIdentifiability.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA
}
private fun org.json.JSONArray.objects() = (0 until length()).map(::getJSONObject)
private fun org.json.JSONArray.strings() = (0 until length()).map(::getString)
