package org.framechanics.app.gate4.worldstate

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
import org.json.JSONArray
import org.json.JSONObject

class LineageBoundGeneralizedGate4Product private constructor(
    val productJson: String,
    val resultNodeId: String,
    val context: ScientificLineageContext,
    val status: GeneralizedGate4Status,
    val diagnostics: List<String>,
    internal val product: GeneralizedGate4Product,
) {
    companion object {
        internal fun verified(json: String, nodeId: String, context: ScientificLineageContext, product: GeneralizedGate4Product) =
            LineageBoundGeneralizedGate4Product(json, nodeId, context, product.status, product.diagnostics, product)
    }
}

object GeneralizedEventLineageExecutor {
    fun execute(input: WorldStateEventInput, configuration: GeneralizedEventConfiguration): LineageBoundGeneralizedGate4Product {
        var context = input.lineageContext
        val worldNode = context.graph.nodes.singleOrNull { it.nodeId == input.sourceWorldStateNodeId }
            ?: throw IllegalArgumentException("WORLD_STATE_EVENT_SOURCE_NOT_ADMITTED")
        require(worldNode.nodeKind == LineageNodeKind.WORLD_STATE_HYPOTHESIS && worldNode.payloadJson == input.canonicalWorldStatePayloadJson &&
            worldNode.payloadSha256 == input.sourceWorldStateSha256) { "WORLD_STATE_EVENT_SOURCE_INTEGRITY_FAILURE" }
        val product = GeneralizedEventInference.infer(input, configuration)
        val topologyNodes = context.graph.nodes.filter { it.nodeKind == LineageNodeKind.WORLD_IDENTITY_TOPOLOGY }.associateBy { node ->
            JSONObject(node.payloadJson).optString("topology_id")
        }
        val evidenceNodeIds = mutableMapOf<String, String>()
        product.worldMixtures.flatMap { it.events }.flatMap { it.evidence }.distinctBy(EventChangeEvidence::evidenceId).forEach { evidence ->
            val nodeId = "event_evidence:${ScientificLineageDigests.sha256(evidence.evidenceId.toByteArray()).take(24)}"
            val node = ScientificLineageFactory.node(
                nodeId, LineageNodeKind.EVENT_CHANGE_EVIDENCE, LineageGate.GATE4, GENERALIZED_GATE4_ALGORITHM_ID, GENERALIZED_GATE4_ALGORITHM_VERSION,
                listOf(worldNode.nodeId), evidence.bodySegmentId?.let(::listOf) ?: emptyList(), emptyList(), "pixel_per_second", "camera_conditioned_image",
                "gate2_mp4_pts_us", worldNode.calibrationNodeIds, evidence.dependencyGroupIds, evidenceIdentifiability(evidence),
                listOf("CHANGE_EVIDENCE_NOT_EVENT", "NO_PHYSICAL_CAUSE_ESTABLISHED", "CAMERA_WORLD_TOPOLOGY_CONDITIONAL"), "SYNTHETICALLY_VERIFIED",
                EvidenceClass.DERIVED_OBSERVATION, evidence.toJson().toString(),
            )
            context = context.append(node, listOf(ScientificLineageEdge(worldNode.nodeId, nodeId, LineageEdgeKind.DERIVED_FROM)))
            evidenceNodeIds[evidence.evidenceId] = nodeId
        }
        val eventNodeIds = mutableMapOf<String, String>()
        product.worldMixtures.flatMap { it.events }.forEach { event ->
            val nodeId = "generalized_event:${ScientificLineageDigests.sha256(event.eventHypothesisId.toByteArray()).take(24)}"
            val sources = (event.evidence.mapNotNull { evidenceNodeIds[it.evidenceId] } + topologyNodes[event.identityTopologyId]?.nodeId + worldNode.nodeId).filterNotNull().distinct()
            val bodies = event.participantAlternatives.flatMap { alternative -> alternative.participantIds.zip(alternative.participantKinds).filter { it.second == EventParticipantKind.BODY }.map { it.first } }.distinct()
            val node = ScientificLineageFactory.node(
                nodeId, LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS, LineageGate.GATE4, GENERALIZED_GATE4_ALGORITHM_ID, GENERALIZED_GATE4_ALGORITHM_VERSION,
                sources, bodies, listOf(event.eventHypothesisId), "microsecond", "camera_conditioned_world_state", "gate2_mp4_pts_us", worldNode.calibrationNodeIds,
                event.dependencyGroupIds, event.identifiability.toGate3(), listOf("EVENT_TIME_IS_INTERVAL", "NO_EVENT_RETAINED", "PHYSICAL_INTERACTION_NOT_ESTABLISHED"),
                "SYNTHETICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION, event.toJson().toString(),
            )
            context = context.append(node, sources.map { source -> ScientificLineageEdge(source, nodeId,
                if (source == topologyNodes[event.identityTopologyId]?.nodeId) LineageEdgeKind.APPLIES_TO_TOPOLOGY else LineageEdgeKind.DERIVED_FROM) })
            eventNodeIds[event.eventHypothesisId] = nodeId
        }
        val payload = product.toJson(configuration).toString()
        val rootId = ScientificLineageFactory.semanticId("generalized_gate4", payload)
        val sources = eventNodeIds.values.toList().ifEmpty { listOf(worldNode.nodeId) }
        val topologyScopedBodyIds = product.worldMixtures.flatMap { mixture ->
            mixture.events.flatMap { event ->
                event.participantAlternatives.flatMap { alternative ->
                    alternative.participantIds.zip(alternative.participantKinds)
                        .filter { it.second == EventParticipantKind.BODY }
                        .map { it.first }
                }
            }
        }.distinct()
        val root = ScientificLineageFactory.node(
            rootId, LineageNodeKind.GENERALIZED_EVENT_MIXTURE, LineageGate.GATE4, GENERALIZED_GATE4_ALGORITHM_ID, GENERALIZED_GATE4_ALGORITHM_VERSION,
            sources, topologyScopedBodyIds, eventNodeIds.keys.toList(), null,
            "camera_conditioned_world_state", "gate2_mp4_pts_us", worldNode.calibrationNodeIds, product.dependencyGroupIds,
            if (product.status in setOf(GeneralizedGate4Status.NOT_IDENTIFIABLE, GeneralizedGate4Status.MODEL_INADEQUATE)) Gate3Identifiability.NOT_IDENTIFIABLE else Gate3Identifiability.WEAKLY_IDENTIFIABLE,
            listOf("WORLD_MIXTURE_NOT_FLATTENED", "RELATIVE_SCORES_NOT_PROBABILITIES", "NO_GATE5_MECHANICS"), product.validationStatus,
            EvidenceClass.DERIVED_OBSERVATION, payload,
        )
        context = context.append(root, sources.map { ScientificLineageEdge(it, rootId, LineageEdgeKind.DERIVED_FROM) },
            org.framechanics.app.lineage.ScientificExecutionRecordFactory.create(rootId, product.performance.runtimeNanos))
        ScientificLineageValidator.requireValid(context.graph)
        return LineageBoundGeneralizedGate4Product.verified(payload, rootId, context, product)
    }
}

class GeneralizedGate4ToGate5Handoff private constructor(
    val schemaName: String,
    val schemaVersion: String,
    val sourceGeneralizedGate4NodeId: String,
    val sourceGeneralizedGate4Sha256: String,
    val canonicalEventProductJson: String,
    val mechanicsAdmissibility: List<MechanicsAdmissibilityRecord>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(nodeId: String, digest: String, json: String, records: List<MechanicsAdmissibilityRecord>, context: ScientificLineageContext) =
            GeneralizedGate4ToGate5Handoff(GENERALIZED_GATE4_TO_GATE5_SCHEMA, GENERALIZED_GATE4_TO_GATE5_VERSION, nodeId, digest, json, records, context)
    }
}

object GeneralizedGate4ToGate5HandoffFactory {
    fun fromAcceptedProduct(value: LineageBoundGeneralizedGate4Product): GeneralizedGate4ToGate5Handoff {
        val node = value.context.graph.nodes.singleOrNull { it.nodeId == value.resultNodeId }
            ?: throw IllegalArgumentException("GENERALIZED_GATE4_NODE_NOT_ADMITTED")
        val canonical = JSONObject(value.productJson).toString()
        require(node.nodeKind == LineageNodeKind.GENERALIZED_EVENT_MIXTURE && node.payloadJson == canonical &&
            node.payloadSha256 == ScientificLineageDigests.sha256(canonical.toByteArray())) { "GENERALIZED_GATE4_PAYLOAD_NOT_EXACT_LINEAGE_RESULT" }
        val records = value.product.worldMixtures.flatMap { mixture -> mixture.events.map { event ->
            val completenessAlternatives = event.participantAlternatives.map(EventParticipantAlternative::completeness).distinct()
            val conservativeCompleteness = when {
                completenessAlternatives.any { it == ParticipantCompleteness.NOT_IDENTIFIABLE } -> ParticipantCompleteness.NOT_IDENTIFIABLE
                completenessAlternatives.any { it == ParticipantCompleteness.POSSIBLY_MISSING_PARTICIPANT } || completenessAlternatives.size > 1 ->
                    ParticipantCompleteness.POSSIBLY_MISSING_PARTICIPANT
                else -> completenessAlternatives.singleOrNull() ?: ParticipantCompleteness.NOT_APPLICABLE
            }
            MechanicsAdmissibilityRecord(
                event.eventHypothesisId, event.worldHypothesisId, event.cameraHypothesisId, event.identityTopologyId, conservativeCompleteness,
                "NOT_ESTABLISHED", true,
                if (event.causeAlternatives.any { it.cause in setOf(EventCauseKind.BODY_ENVIRONMENT_INTERACTION_CANDIDATE, EventCauseKind.SUPPORT_CONSTRAINT_CHANGE) }) "UNRESOLVED_ALTERNATIVE" else "NOT_ESTABLISHED",
                event.durationRegime, if (event.timing.preObservationIds.isNotEmpty() && event.timing.postObservationIds.isNotEmpty()) "IMAGE_SPACE_ONLY" else "INSUFFICIENT",
                "NOT_ESTABLISHED", "NOT_ESTABLISHED", false,
                listOf("EVENT_VERSUS_NO_EVENT_NOT_RESOLVED", "PARTICIPANTS_OR_ADDITIONAL_INTERACTIONS_UNRESOLVED", "METRIC_SCALE_NOT_ADMITTED", "INTERACTION_GEOMETRY_NOT_ADMITTED"),
            )
        } }
        return GeneralizedGate4ToGate5Handoff.verified(node.nodeId, node.payloadSha256, canonical, records, value.context)
    }
}

private fun GeneralizedGate4Product.toJson(configuration: GeneralizedEventConfiguration) = JSONObject()
    .put("schema_name", schemaName).put("schema_version", schemaVersion).put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion)
    .put("validation_status", validationStatus).put("status", status.name).put("source_world_state_node_id", sourceWorldStateNodeId)
    .put("source_world_state_sha256", sourceWorldStateSha256).put("configuration", JSONObject()
        .put("maximum_event_hypotheses", configuration.maximumEventHypotheses).put("maximum_events_per_world_hypothesis", configuration.maximumEventsPerWorldHypothesis)
        .put("minimum_observed_velocity_states", configuration.minimumObservedVelocityStates).put("change_squared_mahalanobis_limit", configuration.changeSquaredMahalanobisLimit)
        .put("simultaneity_tolerance_us", configuration.simultaneityToleranceUs).put("maximum_candidate_gap_us", configuration.maximumCandidateGapUs)
        .put("prolonged_minimum_duration_us", configuration.prolongedMinimumDurationUs).put("maximum_working_states", configuration.maximumWorkingStates))
    .put("world_mixtures", worldMixtures.map { it.toJson() }).put("pruning_records", pruningRecords.map { record -> JSONObject()
        .put("hypothesis_id", record.hypothesisId).put("deterministic_rank", record.deterministicRank).put("relative_score", record.relativeScore)
        .put("reason", record.reason).put("lineage_node_ids", record.lineageNodeIds) })
    .put("diagnostics", diagnostics).put("performance", JSONObject().put("input_world_hypothesis_count", performance.inputWorldHypothesisCount)
        .put("input_state_count", performance.inputStateCount).put("generated_event_hypothesis_count", performance.generatedEventHypothesisCount)
        .put("retained_event_hypothesis_count", performance.retainedEventHypothesisCount).put("pruned_event_hypothesis_count", performance.prunedEventHypothesisCount)
        .put("estimated_state_bytes", performance.estimatedStateBytes))
    .put("dependency_group_ids", dependencyGroupIds).put("lineage_node_ids", lineageNodeIds)

private fun WorldEventMixture.toJson() = JSONObject().put("world_hypothesis_id", worldHypothesisId).put("camera_hypothesis_id", cameraHypothesisId)
    .put("identity_topology_id", identityTopologyId).put("body_count", bodyCount).put("body_segment_ids", bodySegmentIds).put("nuisance_segment_ids", nuisanceSegmentIds)
    .put("event_count_minimum", eventCountMinimum).put("event_count_maximum", eventCountMaximum)
    .put("baseline_presence_alternatives", baselinePresenceAlternatives.map { it.toJson() }).put("events", events.map { it.toJson() })
    .put("ordering_alternatives", orderingAlternatives.map { value -> JSONObject()
        .put("first_event_hypothesis_id", value.firstEventHypothesisId).put("second_event_hypothesis_id", value.secondEventHypothesisId)
        .put("ordering", value.ordering.name).put("relative_score", value.relativeScore).put("weight_semantics", value.weightSemantics.name)
        .put("diagnostics", value.diagnostics) })
    .put("identifiability", identifiability.name).put("relative_score", relativeScore).put("weight_semantics", weightSemantics.name).put("diagnostics", diagnostics)

private fun WorldScopedEventHypothesis.toJson() = JSONObject().put("event_hypothesis_id", eventHypothesisId).put("world_hypothesis_id", worldHypothesisId)
    .put("camera_hypothesis_id", cameraHypothesisId).put("identity_topology_id", identityTopologyId).put("timing", timing.toJson())
    .put("evidence", evidence.map { it.toJson() }).put("presence_alternatives", presenceAlternatives.map { it.toJson() })
    .put("participant_alternatives", participantAlternatives.map { value -> JSONObject().put("alternative_id", value.alternativeId).put("participant_ids", value.participantIds)
        .put("participant_kinds", value.participantKinds.map { it.name }).put("completeness", value.completeness.name).put("relative_score", value.relativeScore)
        .put("weight_semantics", value.weightSemantics.name).put("evidence_ids", value.evidenceIds) })
    .put("cause_alternatives", causeAlternatives.map { value -> JSONObject().put("cause", value.cause.name).put("relative_score", value.relativeScore)
        .put("weight_semantics", value.weightSemantics.name).put("evidence_ids", value.evidenceIds).put("assumptions", value.assumptions) })
    .put("duration_regime", durationRegime.name).put("ordering", ordering.name).put("identifiability", identifiability.name).put("model_adequacy", modelAdequacy)
    .put("dependency_group_ids", dependencyGroupIds).put("lineage_node_ids", lineageNodeIds).put("diagnostics", diagnostics)

private fun EventChangeEvidence.toJson() = JSONObject().put("evidence_id", evidenceId).put("evidence_kind", evidenceKind.name)
    .put("body_segment_id", bodySegmentId ?: JSONObject.NULL).put("camera_hypothesis_id", cameraHypothesisId)
    .put("pre_state_pts_us", preStatePresentationTimeUs ?: JSONObject.NULL).put("post_state_pts_us", postStatePresentationTimeUs ?: JSONObject.NULL)
    .put("delta_image_velocity_px_per_s", deltaImageVelocityPxPerSecond ?: JSONObject.NULL)
    .put("delta_velocity_covariance_px2_per_s2", deltaVelocityCovariancePx2PerSecond2 ?: JSONObject.NULL)
    .put("squared_mahalanobis_change", squaredMahalanobisChange ?: JSONObject.NULL).put("relative_motion", relativeMotion.name)
    .put("supporting_observation_ids", supportingObservationIds).put("dependency_group_ids", dependencyGroupIds)
    .put("lineage_node_ids", lineageNodeIds).put("diagnostics", diagnostics)

private fun EventPresenceAlternative.toJson() = JSONObject().put("presence", presence.name).put("relative_score", relativeScore)
    .put("weight_semantics", weightSemantics.name).put("evidence_ids", evidenceIds).put("diagnostics", diagnostics)

private fun EventTimeInterval.toJson() = JSONObject().put("earliest_plausible_onset_us", earliestPlausibleOnsetUs)
    .put("latest_plausible_onset_us", latestPlausibleOnsetUs).put("minimum_duration_us", minimumDurationUs).put("maximum_duration_us", maximumDurationUs)
    .put("pre_observation_ids", preObservationIds).put("post_observation_ids", postObservationIds)
    .put("exposure_duration_us", exposureDurationUs ?: JSONObject.NULL).put("rolling_shutter_skew_us", rollingShutterSkewUs ?: JSONObject.NULL)
    .put("timing_semantics", timingSemantics).put("missing_observation_support", missingObservationSupport)

private fun EventIdentifiability.toGate3() = when (this) {
    EventIdentifiability.WEAKLY_IDENTIFIABLE, EventIdentifiability.MODEL_DEPENDENT -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    EventIdentifiability.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    EventIdentifiability.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA
}
private fun evidenceIdentifiability(value: EventChangeEvidence) = if (value.squaredMahalanobisChange != null) Gate3Identifiability.WEAKLY_IDENTIFIABLE else Gate3Identifiability.NOT_IDENTIFIABLE
