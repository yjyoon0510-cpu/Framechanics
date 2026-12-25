package org.framechanics.app.gate4.worldstate

import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.worldstate.WORLD_STATE_SCHEMA
import org.framechanics.app.worldstate.WORLD_STATE_TO_GATE4_HANDOFF_SCHEMA
import org.framechanics.app.worldstate.WORLD_STATE_TO_GATE4_HANDOFF_VERSION
import org.framechanics.app.worldstate.WORLD_STATE_VERSION
import org.framechanics.app.worldstate.WorldStateToGate4Handoff
import org.framechanics.app.lineage.ScientificLineageContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Gate 4's uncertainty-preserving input. This is deliberately not an exact list of bodies or
 * trajectories and contains no inferred event/contact state.
 */
data class GeneralizedEventWorldAlternative(
    val worldHypothesisId: String,
    val cameraHypothesisId: String,
    val identityTopologyId: String,
    val bodyCount: Int,
    val bodySegmentIds: List<String>,
    val nuisanceSegmentIds: List<String>,
    val relativeScore: Double,
    val weightSemantics: String,
    val identifiability: String,
    val modelAdequacy: String,
)

data class GeneralizedEventTopology(
    val topologyId: String,
    val cameraHypothesisId: String,
    val segmentToAnonymousBodyId: Map<String, String>,
    val identifiability: String,
    val permutationSymmetryGroupId: String?,
)

data class EventInputObservation(
    val observationId: String,
    val fromPresentationTimeUs: Long,
    val toPresentationTimeUs: Long,
    val covarianceComponentIndices: List<Int>,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
)

data class EventInputConditionalState(
    val bodySegmentId: String,
    val cameraHypothesisId: String,
    val presentationTimeUs: Long,
    val visibility: String,
    val locationObserved: Boolean,
    val centerSensorPixel: List<Double>?,
    val locationCovariancePx2: List<List<Double>>?,
    val residualImageVelocityPxPerSecond: List<Double>?,
    val stateSemantics: String,
    val depthState: String,
    val relativeInverseDepth: Double?,
    val supportingObservationIds: List<String>,
    val diagnostics: List<String>,
)

data class EventInputBody(
    val bodySegmentId: String,
    val roleAlternatives: List<String>,
    val deformationState: String,
    val states: List<EventInputConditionalState>,
)

data class EventInputTiming(
    val timingReferencePayloadJson: String,
    val rollingShutterState: String,
    val exposureBlurState: String,
    val exposureDurationUs: Long?,
    val rollingShutterSkewUs: Long?,
)

/** Gate 3 bounded-world coverage is propagated, never silently treated as exhaustive. */
data class EventInputWorldCoverage(
    val resourceCap: Int,
    val coverageComplete: Boolean,
    val retainedSemanticClasses: List<String>,
    val prunedSemanticClasses: List<String>,
)

class WorldStateEventInput private constructor(
    val sourceWorldStateNodeId: String,
    val sourceWorldStateSha256: String,
    val canonicalWorldStatePayloadJson: String,
    val worldAlternatives: List<GeneralizedEventWorldAlternative>,
    val identityTopologies: List<GeneralizedEventTopology>,
    val observations: List<EventInputObservation>,
    val bodies: List<EventInputBody>,
    val jointLocalizationCovariancePx2: List<List<Double>>,
    val timing: EventInputTiming,
    val bodyCountMinimum: Int,
    val bodyCountMaximum: Int,
    val worldStateStatus: String,
    val worldCoverage: EventInputWorldCoverage,
    val diagnostics: List<String>,
    val dependencyGroupIds: List<String>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(
            nodeId: String, digest: String, payload: String, alternatives: List<GeneralizedEventWorldAlternative>,
            topologies: List<GeneralizedEventTopology>, observations: List<EventInputObservation>, bodies: List<EventInputBody>, covariance: List<List<Double>>,
            timing: EventInputTiming, minimum: Int, maximum: Int, status: String, coverage: EventInputWorldCoverage,
            diagnostics: List<String>, dependencies: List<String>, context: ScientificLineageContext,
        ) = WorldStateEventInput(nodeId, digest, payload, alternatives, topologies, observations, bodies, covariance, timing, minimum, maximum, status, coverage, diagnostics, dependencies, context)
    }
}

object WorldStateEventInputAdmission {
    fun admit(handoff: WorldStateToGate4Handoff): WorldStateEventInput {
        require(handoff.schemaName == WORLD_STATE_TO_GATE4_HANDOFF_SCHEMA && handoff.schemaVersion == WORLD_STATE_TO_GATE4_HANDOFF_VERSION) {
            "UNSUPPORTED_WORLD_STATE_EVENT_HANDOFF"
        }
        val canonical = JSONObject(handoff.worldStatePayloadJson).toString()
        val root = JSONObject(canonical)
        require(root.getString("schema_name") == WORLD_STATE_SCHEMA && root.getString("schema_version") == WORLD_STATE_VERSION) {
            "UNSUPPORTED_WORLD_STATE_PRODUCT"
        }
        val node = handoff.lineageContext.graph.nodes.singleOrNull { it.nodeId == handoff.sourceWorldStateNodeId }
            ?: throw IllegalArgumentException("WORLD_STATE_SOURCE_NODE_NOT_ADMITTED")
        require(node.nodeKind == LineageNodeKind.WORLD_STATE_HYPOTHESIS && node.payloadJson == canonical) { "WORLD_STATE_SOURCE_NOT_EXACT_LINEAGE_PAYLOAD" }
        require(node.payloadSha256 == handoff.sourceWorldStateSha256 && node.payloadSha256 == ScientificLineageDigests.sha256(canonical.toByteArray())) {
            "WORLD_STATE_SOURCE_DIGEST_MISMATCH"
        }
        val alternatives = root.getJSONArray("world_alternatives").objects().map { value ->
            GeneralizedEventWorldAlternative(
                value.getString("world_hypothesis_id"), value.getString("camera_hypothesis_id"), value.getString("identity_topology_id"), value.getInt("body_count"),
                value.getJSONArray("body_segment_ids").strings(), value.getJSONArray("nuisance_segment_ids").strings(), value.getDouble("relative_score"),
                value.getString("weight_semantics"), value.getString("identifiability"), value.getString("model_adequacy"),
            )
        }
        val topologies = root.getJSONArray("identity_topologies").objects().map { value ->
            val mapping = value.getJSONObject("segment_to_anonymous_body_id")
            GeneralizedEventTopology(
                value.getString("topology_id"), value.getString("camera_hypothesis_id"), mapping.keys().asSequence().associateWith(mapping::getString),
                value.getString("identifiability"), if (value.isNull("permutation_symmetry_group_id")) null else value.getString("permutation_symmetry_group_id"),
            )
        }
        val observations = root.getJSONArray("observations").objects().map { value -> EventInputObservation(
            value.getString("observation_id"), value.getLong("from_pts_us"), value.getLong("to_pts_us"), value.getJSONArray("covariance_component_indices").ints(),
            value.getJSONArray("dependency_group_ids").strings(), value.getJSONArray("lineage_node_ids").strings(),
        ) }
        val bodies = root.getJSONArray("body_hypotheses").objects().map { body ->
            val bodyId = body.getString("body_segment_id")
            EventInputBody(bodyId, body.getJSONArray("role_alternatives").objects().map { it.getString("role") }, body.getString("deformation_state"),
                body.getJSONArray("conditional_states").objects().map { state -> EventInputConditionalState(
                    bodyId, state.getString("camera_hypothesis_id"), state.getLong("pts_us"), state.getString("visibility"), state.getBoolean("location_observed"),
                    if (state.isNull("center_pixel")) null else state.getJSONArray("center_pixel").doubles(),
                    if (state.isNull("location_covariance_px2")) null else state.getJSONArray("location_covariance_px2").matrix(),
                    if (state.isNull("residual_velocity_px_per_s")) null else state.getJSONArray("residual_velocity_px_per_s").doubles(),
                    state.getString("state_semantics"), state.getString("depth_state"), if (state.isNull("relative_inverse_depth")) null else state.getDouble("relative_inverse_depth"),
                    state.getJSONArray("supporting_observation_ids").strings(), state.getJSONArray("diagnostics").strings(),
                ) })
        }
        val covariance = root.getJSONArray("joint_localization_covariance_px2").matrix()
        val timingJson = root.getJSONObject("timing_reference")
        val timing = EventInputTiming(timingJson.toString(), root.getString("rolling_shutter_state"), root.getString("exposure_blur_state"),
            timingJson.optionalLong("exposure_duration_us"), timingJson.optionalLong("rolling_shutter_skew_us"))
        val coverageJson = root.getJSONObject("semantic_coverage")
        val coverage = EventInputWorldCoverage(coverageJson.getInt("resource_cap"), coverageJson.getBoolean("coverage_complete"),
            coverageJson.getJSONArray("retained_semantic_classes").strings(), coverageJson.getJSONArray("pruned_semantic_classes").strings())
        require(alternatives.isNotEmpty() && topologies.isNotEmpty()) { "WORLD_STATE_EVENT_INPUT_HAS_NO_RETAINED_ALTERNATIVES" }
        require(alternatives.all { alternative -> topologies.any { it.topologyId == alternative.identityTopologyId && it.cameraHypothesisId == alternative.cameraHypothesisId } }) {
            "WORLD_STATE_EVENT_ALTERNATIVE_SCOPE_MISMATCH"
        }
        require(alternatives.map { it.cameraHypothesisId }.toSet() == handoff.cameraHypothesisIds.toSet() &&
            topologies.map { it.topologyId }.toSet() == handoff.identityTopologyIds.toSet()) { "WORLD_STATE_EVENT_HANDOFF_DROPPED_ALTERNATIVES" }
        require(alternatives.all { it.weightSemantics == "RELATIVE_SCORE_NOT_PROBABILITY" }) { "WORLD_STATE_EVENT_INPUT_REQUIRES_RELATIVE_SCORE_SEMANTICS" }
        val dependencies = root.getJSONArray("dependency_group_ids").strings()
        require(observations.all { it.toPresentationTimeUs > it.fromPresentationTimeUs && it.dependencyGroupIds.isNotEmpty() && it.lineageNodeIds.isNotEmpty() }) { "WORLD_STATE_EVENT_OBSERVATION_LINEAGE_INVALID" }
        require(covariance.size == observations.size * 2 && covariance.all { it.size == observations.size * 2 }) { "WORLD_STATE_EVENT_COVARIANCE_SHAPE_MISMATCH" }
        return WorldStateEventInput.verified(node.nodeId, node.payloadSha256, canonical, alternatives, topologies, observations, bodies, covariance, timing,
            root.getInt("body_count_minimum"), root.getInt("body_count_maximum"), root.getString("status"), coverage,
            root.getJSONArray("diagnostics").strings(), dependencies, handoff.lineageContext)
    }
}

private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
private fun JSONArray.strings() = (0 until length()).map(::getString)
private fun JSONArray.ints() = (0 until length()).map(::getInt)
private fun JSONArray.doubles() = (0 until length()).map(::getDouble)
private fun JSONArray.matrix() = (0 until length()).map { getJSONArray(it).doubles() }
private fun JSONObject.optionalLong(name: String): Long? = if (has(name) && !isNull(name)) getLong(name) else null
