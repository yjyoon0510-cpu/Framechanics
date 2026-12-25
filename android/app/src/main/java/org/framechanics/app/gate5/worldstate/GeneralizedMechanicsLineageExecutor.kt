package org.framechanics.app.gate5.worldstate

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
import org.framechanics.app.lineage.ScientificLineageValidator
import org.json.JSONArray
import org.json.JSONObject

class LineageBoundGeneralizedMechanicsProduct private constructor(
    val productJson: String,
    val resultNodeId: String,
    val context: ScientificLineageContext,
    val status: GeneralizedMechanicsStatus,
    val diagnostics: List<String>,
    internal val product: GeneralizedMechanicsProduct,
) {
    companion object {
        internal fun verified(json: String, nodeId: String, context: ScientificLineageContext, product: GeneralizedMechanicsProduct) =
            LineageBoundGeneralizedMechanicsProduct(json, nodeId, context, product.status, product.diagnostics, product)
    }
}

object GeneralizedMechanicsLineageExecutor {
    fun execute(input: GeneralizedMechanicsInput, configuration: GeneralizedMechanicsConfiguration): LineageBoundGeneralizedMechanicsProduct {
        var context = input.lineageContext
        val gate4Root = context.graph.nodes.singleOrNull { it.nodeId == input.sourceGeneralizedGate4NodeId }
            ?: throw IllegalArgumentException("GENERALIZED_GATE4_ROOT_NOT_ADMITTED")
        require(gate4Root.nodeKind == LineageNodeKind.GENERALIZED_EVENT_MIXTURE && gate4Root.payloadSha256 == input.sourceGeneralizedGate4Sha256 &&
            gate4Root.payloadJson == input.canonicalEventProductJson) { "GENERALIZED_GATE4_ROOT_INTEGRITY_FAILURE" }
        input.mechanicsEvidence.forEach { evidence ->
            val node = context.graph.nodes.singleOrNull { it.nodeId == evidence.evidenceId }
                ?: throw IllegalArgumentException("GENERALIZED_MECHANICS_EVIDENCE_NODE_NOT_ADMITTED")
            require(node.nodeKind == LineageNodeKind.GENERALIZED_MECHANICS_EVIDENCE && node.payloadSha256 ==
                ScientificLineageDigests.sha256(JSONObject(node.payloadJson).toString().toByteArray())) { "GENERALIZED_MECHANICS_EVIDENCE_INTEGRITY_FAILURE" }
            val file = File(evidence.artifactCanonicalPath)
            require(file.isFile && ScientificLineageDigests.sha256(file.readBytes()) == evidence.artifactSha256) { "GENERALIZED_MECHANICS_EVIDENCE_FILE_CHANGED" }
        }
        val product = GeneralizedMechanicsInference.infer(input, configuration)
        val hypothesisNodes = mutableMapOf<String, String>()
        product.eventMixtures.flatMap { it.hypotheses }.forEach { hypothesis ->
            val eventNode = context.graph.nodes.singleOrNull { it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS && hypothesis.sourceEventHypothesisId in it.eventIds }
                ?: throw IllegalArgumentException("MECHANICS_SOURCE_EVENT_LINEAGE_MISSING")
            val evidenceNodes = input.mechanicsEvidence.filter { it.eventHypothesisId == hypothesis.sourceEventHypothesisId }.map { it.evidenceId }
            val sources = (listOf(gate4Root.nodeId, eventNode.nodeId) + evidenceNodes).distinct()
            val payload = hypothesis.toJson().toString()
            val nodeId = ScientificLineageFactory.semanticId("generalized_mechanics", payload)
            val node = ScientificLineageFactory.node(
                nodeId, LineageNodeKind.GENERALIZED_MECHANICS_HYPOTHESIS, LineageGate.GATE5, GENERALIZED_MECHANICS_ALGORITHM_ID,
                GENERALIZED_MECHANICS_ALGORITHM_VERSION, sources, hypothesis.participantIds, listOf(hypothesis.sourceEventHypothesisId),
                "SI_TYPED_OR_DIMENSIONLESS", "conditional_metric_world", "inherited_event_clock", emptyList(), hypothesis.dependencyGroupIds,
                hypothesis.identifiability.toGate3(), hypothesis.assumptions,
                "ANALYTICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION, payload,
            )
            context = context.append(node, sources.map { source -> ScientificLineageEdge(source, nodeId,
                if (source == eventNode.nodeId) LineageEdgeKind.APPLIES_TO_EVENT else if (source in evidenceNodes) LineageEdgeKind.SUPPORTED_BY else LineageEdgeKind.DERIVED_FROM) })
            hypothesisNodes[hypothesis.mechanicsHypothesisId] = nodeId
        }
        val payload = product.toJson(configuration).toString()
        val rootId = ScientificLineageFactory.semanticId("generalized_gate5", payload)
        val sources = hypothesisNodes.values.toList().ifEmpty { listOf(gate4Root.nodeId) }
        val bodies = product.eventMixtures.flatMap { it.hypotheses }.flatMap { it.participantIds }.distinct()
        val root = ScientificLineageFactory.node(
            rootId, LineageNodeKind.GENERALIZED_MECHANICS_MIXTURE, LineageGate.GATE5, GENERALIZED_MECHANICS_ALGORITHM_ID,
            GENERALIZED_MECHANICS_ALGORITHM_VERSION, sources, bodies, product.eventMixtures.map { it.sourceEventHypothesisId }.distinct(),
            "SI_TYPED_OR_DIMENSIONLESS", "conditional_metric_world", "inherited_event_clock", emptyList(), product.dependencyGroupIds,
            if (product.status == GeneralizedMechanicsStatus.NO_ADMISSIBLE_MECHANICS_MODEL) Gate3Identifiability.INSUFFICIENT_DATA else Gate3Identifiability.NOT_IDENTIFIABLE,
            listOf("MECHANICS_CONDITIONAL_ON_GATE4_MIXTURE", "NO_EVENT_AND_NO_MECHANICS_BRANCHES_RETAINED", "RELATIVE_SCORES_NOT_PROBABILITIES"),
            product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload,
        )
        context = context.append(root, sources.map { ScientificLineageEdge(it, rootId, LineageEdgeKind.DERIVED_FROM) },
            org.framechanics.app.lineage.ScientificExecutionRecordFactory.create(rootId, product.performance.runtimeNanos))
        ScientificLineageValidator.requireValid(context.graph)
        return LineageBoundGeneralizedMechanicsProduct.verified(payload, rootId, context, product)
    }
}

class GeneralizedMechanicsToGate6Handoff private constructor(
    val schemaName: String,
    val schemaVersion: String,
    val sourceMechanicsNodeId: String,
    val sourceMechanicsSha256: String,
    val canonicalMechanicsProductJson: String,
    val eventTimingHypothesesJson: String,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(node: String, digest: String, product: String, timings: String, diagnostics: List<String>, context: ScientificLineageContext) =
            GeneralizedMechanicsToGate6Handoff(GENERALIZED_MECHANICS_TO_GATE6_SCHEMA, GENERALIZED_MECHANICS_HANDOFF_VERSION, node, digest, product, timings, diagnostics, context)
    }
}

class GeneralizedMechanicsToGate7Handoff private constructor(
    val schemaName: String,
    val schemaVersion: String,
    val sourceMechanicsNodeId: String,
    val sourceMechanicsSha256: String,
    val canonicalMechanicsProductJson: String,
    val ratioAndGaugePayloadJson: String,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(node: String, digest: String, product: String, ratios: String, diagnostics: List<String>, context: ScientificLineageContext) =
            GeneralizedMechanicsToGate7Handoff(GENERALIZED_MECHANICS_TO_GATE7_SCHEMA, GENERALIZED_MECHANICS_HANDOFF_VERSION, node, digest, product, ratios, diagnostics, context)
    }
}

object GeneralizedMechanicsHandoffFactory {
    fun toGate6(value: LineageBoundGeneralizedMechanicsProduct): GeneralizedMechanicsToGate6Handoff {
        val node = exactRoot(value)
        val gate4 = value.context.graph.nodes.single { it.nodeId == value.product.sourceGeneralizedGate4NodeId }
        val eventProduct = JSONObject(gate4.payloadJson)
        val timings = JSONArray()
        val worlds = eventProduct.getJSONArray("world_mixtures")
        for (worldIndex in 0 until worlds.length()) {
            val events = worlds.getJSONObject(worldIndex).getJSONArray("events")
            for (eventIndex in 0 until events.length()) {
                val event = events.getJSONObject(eventIndex)
                timings.put(JSONObject().put("event_hypothesis_id", event.getString("event_hypothesis_id"))
                    .put("world_hypothesis_id", event.getString("world_hypothesis_id")).put("camera_hypothesis_id", event.getString("camera_hypothesis_id"))
                    .put("identity_topology_id", event.getString("identity_topology_id")).put("timing", event.getJSONObject("timing"))
                    .put("presence_alternatives", event.getJSONArray("presence_alternatives")).put("cause_alternatives", event.getJSONArray("cause_alternatives")))
            }
        }
        return GeneralizedMechanicsToGate6Handoff.verified(node.nodeId, node.payloadSha256, value.productJson, timings.toString(),
            listOf("EVENT_TIMING_AND_CAUSE_ALTERNATIVES_NOT_ACOUSTIC_CONTACT_TRUTH", "NO_ACOUSTIC_SOURCE_ASSOCIATION"), value.context)
    }

    fun toGate7(value: LineageBoundGeneralizedMechanicsProduct): GeneralizedMechanicsToGate7Handoff {
        val node = exactRoot(value)
        val payload = JSONArray(value.product.eventMixtures.flatMap { it.hypotheses }.map { hypothesis -> JSONObject()
            .put("mechanics_hypothesis_id", hypothesis.mechanicsHypothesisId).put("event_hypothesis_id", hypothesis.sourceEventHypothesisId)
            .put("world_hypothesis_id", hypothesis.worldHypothesisId).put("camera_hypothesis_id", hypothesis.cameraHypothesisId)
            .put("identity_topology_id", hypothesis.identityTopologyId)
            .put("ratio_quantities", hypothesis.quantities.filter { it.quantityId.startsWith("mass_ratio:") }.map { it.toJson() })
            .put("gauges", hypothesis.gauges.map { it.toJson() }).put("dependency_group_ids", hypothesis.dependencyGroupIds)
            .put("identifiability", hypothesis.identifiability.name).put("assumptions", hypothesis.assumptions)
        })
        return GeneralizedMechanicsToGate7Handoff.verified(node.nodeId, node.payloadSha256, value.productJson, payload.toString(),
            listOf("NO_GLOBAL_POOLING", "TOPOLOGY_AND_EVENT_MODEL_CONDITIONAL", "GAUGES_AND_DEPENDENCIES_RETAINED"), value.context)
    }

    private fun exactRoot(value: LineageBoundGeneralizedMechanicsProduct) = value.context.graph.nodes.singleOrNull { it.nodeId == value.resultNodeId }
        ?.also { node -> require(node.nodeKind == LineageNodeKind.GENERALIZED_MECHANICS_MIXTURE && node.payloadJson == value.productJson &&
            node.payloadSha256 == ScientificLineageDigests.sha256(value.productJson.toByteArray())) { "GENERALIZED_MECHANICS_RESULT_INTEGRITY_FAILURE" } }
        ?: throw IllegalArgumentException("GENERALIZED_MECHANICS_RESULT_NOT_ADMITTED")
}

private fun GeneralizedMechanicsProduct.toJson(configuration: GeneralizedMechanicsConfiguration) = JSONObject()
    .put("schema_name", schemaName).put("schema_version", schemaVersion).put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion)
    .put("validation_status", validationStatus).put("source_generalized_gate4_node_id", sourceGeneralizedGate4NodeId)
    .put("source_generalized_gate4_sha256", sourceGeneralizedGate4Sha256).put("status", status.name)
    .put("configuration", JSONObject().put("maximum_hypotheses_per_event", configuration.maximumHypothesesPerEvent)
        .put("maximum_total_hypotheses", configuration.maximumTotalHypotheses).put("maximum_working_bodies", configuration.maximumWorkingBodies)
        .put("maximum_working_contacts", configuration.maximumWorkingContacts).put("maximum_normalized_balance_residual", configuration.maximumNormalizedBalanceResidual)
        .put("minimum_approach_signal_to_noise", configuration.minimumApproachSignalToNoise)
        .put("maximum_normalized_linearity_remainder", configuration.maximumNormalizedLinearityRemainder)
        .put("maximum_normalized_slope_asymmetry", configuration.maximumNormalizedSlopeAsymmetry))
    .put("event_mixtures", eventMixtures.map { mixture -> JSONObject().put("source_event_hypothesis_id", mixture.sourceEventHypothesisId)
        .put("world_hypothesis_id", mixture.worldHypothesisId).put("camera_hypothesis_id", mixture.cameraHypothesisId)
        .put("identity_topology_id", mixture.identityTopologyId).put("hypotheses", mixture.hypotheses.map { it.toJson() })
        .put("identifiability", mixture.identifiability.name).put("diagnostics", mixture.diagnostics) })
    .put("performance", JSONObject().put("event_count", performance.eventCount).put("evidence_count", performance.evidenceCount)
        .put("generated_hypothesis_count", performance.generatedHypothesisCount).put("retained_hypothesis_count", performance.retainedHypothesisCount)
        .put("pruned_hypothesis_count", performance.prunedHypothesisCount).put("estimated_state_bytes", performance.estimatedStateBytes)
        ).put("diagnostics", diagnostics).put("dependency_group_ids", dependencyGroupIds)
    .put("lineage_node_ids", lineageNodeIds)

private fun ConditionalMechanicsHypothesis.toJson() = JSONObject().put("mechanics_hypothesis_id", mechanicsHypothesisId)
    .put("source_event_hypothesis_id", sourceEventHypothesisId).put("world_hypothesis_id", worldHypothesisId).put("camera_hypothesis_id", cameraHypothesisId)
    .put("identity_topology_id", identityTopologyId).put("model", model.name).put("participant_ids", participantIds).put("contact_ids", contactIds)
    .put("quantities", quantities.map { it.toJson() }).put("gauges", gauges.map { it.toJson() })
    .put("residuals", residuals.map { JSONObject().put("residual_id", it.residualId).put("normalized_magnitude", it.normalizedMagnitude ?: JSONObject.NULL)
        .put("interpretation_alternatives", it.interpretationAlternatives).put("status", it.status.name) })
    .put("identifiability", identifiability.name).put("model_adequacy", modelAdequacy.name).put("relative_score", relativeScore)
    .put("weight_semantics", weightSemantics.name).put("dependency_group_ids", dependencyGroupIds).put("assumptions", assumptions).put("diagnostics", diagnostics)

private fun MechanicsQuantity.toJson() = JSONObject().put("quantity_id", quantityId).put("body_ids", bodyIds).put("contact_id", contactId ?: JSONObject.NULL)
    .put("scalar_value", scalarValue ?: JSONObject.NULL).put("vector_value", vectorValue ?: JSONObject.NULL).put("lower_bound", lowerBound ?: JSONObject.NULL)
    .put("upper_bound", upperBound ?: JSONObject.NULL).put("standard_deviation", standardDeviation ?: JSONObject.NULL).put("unit", unit)
    .put("identifiability", identifiability.name).put("uncertainty_method", uncertaintyMethod?.name ?: JSONObject.NULL)
    .put("dependency_group_ids", dependencyGroupIds).put("assumptions", assumptions).put("diagnostics", diagnostics)

private fun MechanicsGauge.toJson() = JSONObject().put("gauge_id", gaugeId).put("parameter_ids", parameterIds)
    .put("dimensionless_direction", dimensionlessDirection).put("status", status.name).put("diagnostics", diagnostics)

private fun org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.toGate3() = when (this) {
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.IDENTIFIABLE,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.DIRECTLY_OBSERVED -> Gate3Identifiability.IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.AUXILIARY_INFERENCE -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA
}
