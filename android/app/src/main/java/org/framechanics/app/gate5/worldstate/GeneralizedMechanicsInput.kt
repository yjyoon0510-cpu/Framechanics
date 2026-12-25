package org.framechanics.app.gate5.worldstate

import org.framechanics.app.gate4.worldstate.GENERALIZED_GATE4_SCHEMA
import org.framechanics.app.gate4.worldstate.GENERALIZED_GATE4_TO_GATE5_SCHEMA
import org.framechanics.app.gate4.worldstate.GENERALIZED_GATE4_TO_GATE5_VERSION
import org.framechanics.app.gate4.worldstate.GENERALIZED_GATE4_VERSION
import org.framechanics.app.gate4.worldstate.GeneralizedGate4ToGate5Handoff
import org.framechanics.app.gate4.worldstate.MechanicsAdmissibilityRecord
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONObject

enum class GeneralizedMechanicsAdmissionStatus {
    ADMISSIBLE_EVENT_HYPOTHESES_RETAINED,
    NO_ADMISSIBLE_MECHANICS_HYPOTHESIS,
}

/**
 * The strict theory-first Gate 5 boundary. Admission validates and preserves the complete
 * generalized Gate 4 mixture; it does not select an event or infer a mechanics quantity.
 */
class GeneralizedMechanicsInput private constructor(
    val sourceGeneralizedGate4NodeId: String,
    val sourceGeneralizedGate4Sha256: String,
    val canonicalEventProductJson: String,
    val mechanicsAdmissibility: List<MechanicsAdmissibilityRecord>,
    val status: GeneralizedMechanicsAdmissionStatus,
    val diagnostics: List<String>,
    val mechanicsEvidence: List<GeneralizedMechanicsEvidence>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(
            nodeId: String,
            digest: String,
            productJson: String,
            records: List<MechanicsAdmissibilityRecord>,
            status: GeneralizedMechanicsAdmissionStatus,
            diagnostics: List<String>,
            evidence: List<GeneralizedMechanicsEvidence> = emptyList(),
            context: ScientificLineageContext,
        ) = GeneralizedMechanicsInput(nodeId, digest, productJson, records, status, diagnostics, evidence, context)
    }
}

object GeneralizedMechanicsInputAdmission {
    fun admit(handoff: GeneralizedGate4ToGate5Handoff): GeneralizedMechanicsInput {
        require(handoff.schemaName == GENERALIZED_GATE4_TO_GATE5_SCHEMA && handoff.schemaVersion == GENERALIZED_GATE4_TO_GATE5_VERSION) {
            "UNSUPPORTED_GENERALIZED_GATE4_TO_GATE5_HANDOFF"
        }
        val canonical = JSONObject(handoff.canonicalEventProductJson).toString()
        val product = JSONObject(canonical)
        require(product.getString("schema_name") == GENERALIZED_GATE4_SCHEMA && product.getString("schema_version") == GENERALIZED_GATE4_VERSION) {
            "UNSUPPORTED_GENERALIZED_GATE4_PRODUCT"
        }
        val node = handoff.lineageContext.graph.nodes.singleOrNull { it.nodeId == handoff.sourceGeneralizedGate4NodeId }
            ?: throw IllegalArgumentException("GENERALIZED_GATE4_SOURCE_NODE_NOT_ADMITTED")
        require(node.nodeKind == LineageNodeKind.GENERALIZED_EVENT_MIXTURE && node.payloadJson == canonical) {
            "GENERALIZED_GATE4_SOURCE_NOT_EXACT_LINEAGE_PAYLOAD"
        }
        require(node.payloadSha256 == handoff.sourceGeneralizedGate4Sha256 &&
            node.payloadSha256 == ScientificLineageDigests.sha256(canonical.toByteArray())) {
            "GENERALIZED_GATE4_SOURCE_DIGEST_MISMATCH"
        }
        val serializedEventScopes = product.getJSONArray("world_mixtures").let { worlds ->
            (0 until worlds.length()).flatMap { worldIndex ->
                val world = worlds.getJSONObject(worldIndex)
                val events = world.getJSONArray("events")
                (0 until events.length()).map { eventIndex ->
                    val event = events.getJSONObject(eventIndex)
                    EventScope(
                        event.getString("event_hypothesis_id"),
                        event.getString("world_hypothesis_id"),
                        event.getString("camera_hypothesis_id"),
                        event.getString("identity_topology_id"),
                    )
                }
            }
        }.toSet()
        val recordScopes = handoff.mechanicsAdmissibility.map {
            EventScope(it.eventHypothesisId, it.worldHypothesisId, it.cameraHypothesisId, it.identityTopologyId)
        }
        require(recordScopes.size == recordScopes.distinct().size && recordScopes.toSet() == serializedEventScopes) {
            "MECHANICS_ADMISSIBILITY_SCOPE_MISMATCH"
        }
        val admissible = handoff.mechanicsAdmissibility.filter(MechanicsAdmissibilityRecord::mechanicsAdmissible)
        val status = if (admissible.isEmpty()) GeneralizedMechanicsAdmissionStatus.NO_ADMISSIBLE_MECHANICS_HYPOTHESIS
        else GeneralizedMechanicsAdmissionStatus.ADMISSIBLE_EVENT_HYPOTHESES_RETAINED
        return GeneralizedMechanicsInput.verified(
            node.nodeId,
            node.payloadSha256,
            canonical,
            handoff.mechanicsAdmissibility,
            status,
            buildList {
                add("EVENT_MIXTURE_PRESERVED_WITHOUT_SELECTION")
                add("MECHANICS_CONDITIONAL_ON_WORLD_CAMERA_TOPOLOGY_AND_EVENT")
                if (admissible.isEmpty()) add("NO_MECHANICS_INFERENCE_AUTHORIZED")
            },
            emptyList(),
            handoff.lineageContext,
        )
    }

    private data class EventScope(
        val eventHypothesisId: String,
        val worldHypothesisId: String,
        val cameraHypothesisId: String,
        val identityTopologyId: String,
    )
}
