package org.framechanics.app.gate6.modal

import org.framechanics.app.gate6.association.GENERALIZED_AV_TO_MODAL_SCHEMA
import org.framechanics.app.gate6.association.GENERALIZED_AV_VERSION
import org.framechanics.app.gate6.association.GeneralizedAudiovisualToModalHandoff
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONObject

const val GENERALIZED_MODAL_VIBRATION_INPUT_SCHEMA = "org.framechanics.generalized_modal_vibration_input"
const val GENERALIZED_MODAL_VIBRATION_INPUT_VERSION = "1.0.0"

enum class GeneralizedModalVibrationAdmissionStatus {
    NO_ADMISSIBLE_BODY_MODE_ASSOCIATION_WITHOUT_VISUAL_VIBRATION_OR_STRUCTURAL_MODEL,
}

/**
 * Strict beginning of modal/vibration development. This is an admission/refusal
 * boundary, not a mode estimator and not a component-to-body assignment.
 */
class GeneralizedModalVibrationInput private constructor(
    val sourceAssociationNodeId: String,
    val sourceAssociationSha256: String,
    val eventAcousticCandidateJson: String,
    val status: GeneralizedModalVibrationAdmissionStatus,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
    val schemaName: String = GENERALIZED_MODAL_VIBRATION_INPUT_SCHEMA,
    val schemaVersion: String = GENERALIZED_MODAL_VIBRATION_INPUT_VERSION,
) {
    companion object {
        internal fun verified(handoff: GeneralizedAudiovisualToModalHandoff, canonicalCandidates: String) =
            GeneralizedModalVibrationInput(
                handoff.sourceAssociationNodeId,
                handoff.sourceAssociationSha256,
                canonicalCandidates,
                GeneralizedModalVibrationAdmissionStatus.NO_ADMISSIBLE_BODY_MODE_ASSOCIATION_WITHOUT_VISUAL_VIBRATION_OR_STRUCTURAL_MODEL,
                handoff.diagnostics + listOf(
                    "GENERALIZED_MODAL_VIBRATION_BOUNDARY_BEGUN",
                    "EVENT_ACOUSTIC_COMPATIBILITY_NOT_COMPONENT_BODY_ASSOCIATION",
                    "VISUAL_VIBRATION_EVIDENCE_NOT_ADMITTED",
                    "BOUNDARY_CONDITION_AND_STRUCTURAL_MODEL_NOT_ADMITTED",
                    "SUPPORT_BODY_HIDDEN_AND_ENVIRONMENT_SOURCE_ALTERNATIVES_RETAINED",
                    "NO_MODE_MATERIAL_MASS_STIFFNESS_OR_DENSITY_INFERENCE",
                ),
                handoff.lineageContext,
            )
    }
}

object GeneralizedModalVibrationInputAdmission {
    fun admit(handoff: GeneralizedAudiovisualToModalHandoff): GeneralizedModalVibrationInput {
        require(handoff.schemaName == GENERALIZED_AV_TO_MODAL_SCHEMA && handoff.schemaVersion == GENERALIZED_AV_VERSION) {
            "UNSUPPORTED_GENERALIZED_AUDIOVISUAL_TO_MODAL_HANDOFF"
        }
        val root = handoff.lineageContext.graph.nodes.singleOrNull { it.nodeId == handoff.sourceAssociationNodeId }
            ?: throw IllegalArgumentException("GENERALIZED_AUDIOVISUAL_ASSOCIATION_ROOT_NOT_ADMITTED_FOR_MODAL")
        require(root.nodeKind == LineageNodeKind.GENERALIZED_AUDIOVISUAL_ASSOCIATION_MIXTURE &&
            root.payloadSha256 == handoff.sourceAssociationSha256 &&
            root.payloadSha256 == ScientificLineageDigests.sha256(root.payloadJson.toByteArray())) {
            "GENERALIZED_AUDIOVISUAL_ASSOCIATION_ROOT_INTEGRITY_FAILURE"
        }
        val payload = JSONObject(handoff.eventAcousticCandidateJson)
        require(payload.getJSONArray("association_topologies").length() > 0 && payload.has("association_edges") &&
            payload.has("visual_event_hypotheses") && payload.has("acoustic_component_candidates") &&
            payload.has("acoustic_component_count_alternatives") && payload.has("acoustic_source_alternatives") &&
            payload.has("acoustic_processing_diagnostics")) {
            "MODAL_CANDIDATE_SCOPE_INCOMPLETE"
        }
        require(payload.getString("component_to_body_assignment") == "ABSENT_REQUIRES_LATER_MODAL_BODY_ASSOCIATION" &&
            payload.getBoolean("source_roles_remain_alternatives") && payload.getBoolean("support_alternatives_remain")) {
            "PREMATURE_COMPONENT_BODY_OR_SOURCE_COLLAPSE"
        }
        // No lineage node is appended: no modal/body association has been inferred.
        return GeneralizedModalVibrationInput.verified(handoff, payload.toString())
    }
}
