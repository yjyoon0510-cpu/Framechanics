package org.framechanics.app.gate6.mechanics

import org.framechanics.app.gate5.worldstate.GENERALIZED_MECHANICS_HANDOFF_VERSION
import org.framechanics.app.gate5.worldstate.GENERALIZED_MECHANICS_TO_GATE6_SCHEMA
import org.framechanics.app.gate5.worldstate.GeneralizedMechanicsToGate6Handoff
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONArray
import org.json.JSONObject

enum class GeneralizedAcousticEventAdmissionStatus { NO_TYPED_ACOUSTIC_OBSERVATION }

/**
 * Strict beginning of generalized Gate 6.  This boundary carries conditional timing/event
 * alternatives only; it deliberately performs no acoustic extraction or source association.
 */
class GeneralizedAcousticEventInput private constructor(
    val sourceMechanicsNodeId: String,
    val sourceMechanicsSha256: String,
    val canonicalMechanicsProductJson: String,
    val eventTimingHypothesesJson: String,
    val status: GeneralizedAcousticEventAdmissionStatus,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(handoff: GeneralizedMechanicsToGate6Handoff) = GeneralizedAcousticEventInput(
            handoff.sourceMechanicsNodeId, handoff.sourceMechanicsSha256,
            JSONObject(handoff.canonicalMechanicsProductJson).toString(), JSONArray(handoff.eventTimingHypothesesJson).toString(),
            GeneralizedAcousticEventAdmissionStatus.NO_TYPED_ACOUSTIC_OBSERVATION,
            handoff.diagnostics + listOf("GATE6_GENERALIZED_BOUNDARY_BEGUN", "NO_AUDIO_SAMPLES_OR_SPECTRAL_COMPONENTS_ADMITTED", "NO_AUDIOVISUAL_ASSOCIATION"),
            handoff.lineageContext,
        )
    }
}

object GeneralizedAcousticEventInputAdmission {
    fun admit(handoff: GeneralizedMechanicsToGate6Handoff): GeneralizedAcousticEventInput {
        require(handoff.schemaName == GENERALIZED_MECHANICS_TO_GATE6_SCHEMA && handoff.schemaVersion == GENERALIZED_MECHANICS_HANDOFF_VERSION) {
            "UNSUPPORTED_GENERALIZED_MECHANICS_TO_GATE6_HANDOFF"
        }
        val canonical = JSONObject(handoff.canonicalMechanicsProductJson).toString()
        val node = handoff.lineageContext.graph.nodes.singleOrNull { it.nodeId == handoff.sourceMechanicsNodeId }
            ?: throw IllegalArgumentException("GENERALIZED_MECHANICS_SOURCE_NOT_ADMITTED_FOR_GATE6")
        require(node.nodeKind == LineageNodeKind.GENERALIZED_MECHANICS_MIXTURE && node.payloadJson == canonical) {
            "GENERALIZED_MECHANICS_GATE6_SOURCE_PAYLOAD_MISMATCH"
        }
        require(node.payloadSha256 == handoff.sourceMechanicsSha256 && node.payloadSha256 == ScientificLineageDigests.sha256(canonical.toByteArray())) {
            "GENERALIZED_MECHANICS_GATE6_SOURCE_DIGEST_MISMATCH"
        }
        val product = JSONObject(canonical)
        val eventIds = product.getJSONArray("event_mixtures").let { values -> (0 until values.length()).map {
            values.getJSONObject(it).getString("source_event_hypothesis_id")
        }.toSet() }
        val timings = JSONArray(handoff.eventTimingHypothesesJson)
        for (index in 0 until timings.length()) {
            val timing = timings.getJSONObject(index)
            require(timing.getString("event_hypothesis_id") in eventIds && timing.has("timing") &&
                timing.has("presence_alternatives") && timing.has("cause_alternatives")) {
                "GENERALIZED_GATE6_EVENT_TIMING_SCOPE_MISMATCH"
            }
        }
        return GeneralizedAcousticEventInput.verified(handoff)
    }
}
