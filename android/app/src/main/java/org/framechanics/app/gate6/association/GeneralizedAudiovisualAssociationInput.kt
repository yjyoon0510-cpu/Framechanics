package org.framechanics.app.gate6.association

import org.framechanics.app.gate6.generalized.GENERALIZED_ACOUSTIC_HANDOFF_VERSION
import org.framechanics.app.gate6.generalized.GENERALIZED_ACOUSTIC_TO_AV_SCHEMA
import org.framechanics.app.gate6.generalized.GeneralizedAcousticToAudiovisualHandoff
import org.framechanics.app.gate6.mechanics.GeneralizedAcousticEventInput
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONArray

const val GENERALIZED_AUDIOVISUAL_ASSOCIATION_INPUT_SCHEMA = "org.framechanics.generalized_audiovisual_association_input"
const val GENERALIZED_AUDIOVISUAL_ASSOCIATION_INPUT_VERSION = "1.0.0"

enum class GeneralizedAudiovisualAssociationAdmissionStatus {
    NO_ADMISSIBLE_ASSOCIATION_WITHOUT_CLOCK_AND_PROPAGATION_EVIDENCE,
}

/**
 * Admission boundary for the future audiovisual hypothesis layer. It retains all visual and
 * acoustic alternatives, but deliberately creates no event/transient pairing.
 */
class GeneralizedAudiovisualAssociationInput private constructor(
    val sourceAcousticNodeId: String,
    val sourceAcousticSha256: String,
    val acousticTransientEvidenceJson: String,
    val acousticComponentTemporalSupportJson: String,
    val visualEventTimingAlternativesJson: String,
    val audioClockDomainId: String,
    val status: GeneralizedAudiovisualAssociationAdmissionStatus,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
    val schemaName: String = GENERALIZED_AUDIOVISUAL_ASSOCIATION_INPUT_SCHEMA,
    val schemaVersion: String = GENERALIZED_AUDIOVISUAL_ASSOCIATION_INPUT_VERSION,
) {
    companion object {
        internal fun verified(
            acoustic: GeneralizedAcousticToAudiovisualHandoff,
            visual: GeneralizedAcousticEventInput,
        ) = GeneralizedAudiovisualAssociationInput(
            acoustic.sourceAcousticNodeId,
            acoustic.sourceAcousticSha256,
            JSONArray(acoustic.transientEvidenceJson).toString(),
            JSONArray(acoustic.componentTemporalSupportJson).toString(),
            JSONArray(visual.eventTimingHypothesesJson).toString(),
            acoustic.audioClockDomainId,
            GeneralizedAudiovisualAssociationAdmissionStatus.NO_ADMISSIBLE_ASSOCIATION_WITHOUT_CLOCK_AND_PROPAGATION_EVIDENCE,
            listOf(
                "ALL_VISUAL_EVENT_ALTERNATIVES_RETAINED",
                "ALL_ACOUSTIC_SOURCE_ALTERNATIVES_RETAINED",
                "NO_SELECTED_EVENT_TRANSIENT_PAIR",
                "NO_NEAREST_EVENT_MATCHING",
                "TYPED_AUDIO_VISUAL_CLOCK_RELATION_REQUIRED",
                "PROPAGATION_DELAY_MODEL_AND_UNCERTAINTY_REQUIRED",
                "AUDIOVISUAL_ASSOCIATION_NOT_YET_INFERRED",
            ),
            acoustic.lineageContext,
        )
    }
}

object GeneralizedAudiovisualAssociationAdmission {
    fun admit(
        acoustic: GeneralizedAcousticToAudiovisualHandoff,
        visual: GeneralizedAcousticEventInput,
    ): GeneralizedAudiovisualAssociationInput {
        require(acoustic.schemaName == GENERALIZED_ACOUSTIC_TO_AV_SCHEMA && acoustic.schemaVersion == GENERALIZED_ACOUSTIC_HANDOFF_VERSION) {
            "UNSUPPORTED_GENERALIZED_ACOUSTIC_TO_AUDIOVISUAL_HANDOFF"
        }
        require(acoustic.audioClockDomainId.isNotBlank()) { "AUDIO_CLOCK_DOMAIN_MISSING" }
        val acousticContext = acoustic.lineageContext
        require(acousticContext.graph.sessionId == visual.lineageContext.graph.sessionId) { "AUDIOVISUAL_SESSION_MISMATCH" }
        val root = acousticContext.graph.nodes.singleOrNull { it.nodeId == acoustic.sourceAcousticNodeId }
            ?: throw IllegalArgumentException("GENERALIZED_ACOUSTIC_ROOT_NOT_ADMITTED")
        require(root.nodeKind == LineageNodeKind.GENERALIZED_ACOUSTIC_MIXTURE &&
            root.payloadSha256 == acoustic.sourceAcousticSha256 &&
            root.payloadSha256 == ScientificLineageDigests.sha256(root.payloadJson.toByteArray())) {
            "GENERALIZED_ACOUSTIC_ROOT_INTEGRITY_FAILURE"
        }
        val mechanics = acousticContext.graph.nodes.singleOrNull { it.nodeId == visual.sourceMechanicsNodeId }
            ?: throw IllegalArgumentException("AUDIOVISUAL_MECHANICS_ROOT_NOT_ADMITTED")
        require(mechanics.nodeKind == LineageNodeKind.GENERALIZED_MECHANICS_MIXTURE &&
            mechanics.payloadSha256 == visual.sourceMechanicsSha256) { "AUDIOVISUAL_MECHANICS_ROOT_INTEGRITY_FAILURE" }
        require(isAncestor(acousticContext, mechanics.nodeId, root.nodeId)) { "ACOUSTIC_RESULT_NOT_DERIVED_FROM_VISUAL_SCOPE" }
        JSONArray(acoustic.transientEvidenceJson)
        JSONArray(acoustic.componentTemporalSupportJson)
        val events = JSONArray(visual.eventTimingHypothesesJson)
        // A complete Gate 4 mixture may legitimately contain zero supported event
        // hypotheses. That is required for the acoustic-with-no-visual-source branch.
        // No association node is appended here. Clock and propagation evidence are mandatory inputs
        // to a later hypothesis executor, not values guessed by this boundary.
        return GeneralizedAudiovisualAssociationInput.verified(acoustic, visual)
    }

    private fun isAncestor(context: ScientificLineageContext, ancestor: String, descendant: String): Boolean {
        val incoming = context.graph.edges.groupBy { it.toNodeId }
        val pending = ArrayDeque<String>().apply { add(descendant) }
        val visited = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            if (!visited.add(current)) continue
            if (current == ancestor) return true
            incoming[current].orEmpty().forEach { pending.add(it.fromNodeId) }
        }
        return false
    }
}
