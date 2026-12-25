package org.framechanics.app.gate7.global

import java.io.File
import org.framechanics.app.gate6.modal.GENERALIZED_MODAL_TO_GLOBAL_SCHEMA
import org.framechanics.app.gate6.modal.GENERALIZED_MODAL_VERSION
import org.framechanics.app.gate6.modal.GeneralizedModalToGlobalHandoff
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.TypedEvidenceAdmission
import org.json.JSONObject

const val GENERALIZED_SHARED_LATENT_INPUT_SCHEMA = "org.framechanics.generalized_shared_latent_input"
const val GENERALIZED_SHARED_LATENT_INPUT_VERSION = "1.0.0"

enum class GeneralizedSharedLatentAdmissionStatus {
    NO_ADMISSIBLE_GLOBAL_COMBINATION_WITHOUT_COMPLETE_FACTOR_DEPENDENCY_GRAPH,
}

/**
 * Strict start of dependency-aware global shared-latent inference. It verifies the
 * complete ancestor graph and retains modal alternatives, but appends no factor,
 * posterior, material-property, or mass result.
 */
class GeneralizedSharedLatentInput private constructor(
    val sourceModalNodeId: String,
    val sourceModalSha256: String,
    val structuralConstraintMixtureJson: String,
    val status: GeneralizedSharedLatentAdmissionStatus,
    val diagnostics: List<String>,
    internal val lineageContext: ScientificLineageContext,
    val schemaName: String = GENERALIZED_SHARED_LATENT_INPUT_SCHEMA,
    val schemaVersion: String = GENERALIZED_SHARED_LATENT_INPUT_VERSION,
) {
    companion object {
        internal fun verified(handoff: GeneralizedModalToGlobalHandoff, canonical: String, context: ScientificLineageContext = handoff.lineageContext) = GeneralizedSharedLatentInput(
            handoff.sourceModalNodeId, handoff.sourceModalSha256, canonical,
            GeneralizedSharedLatentAdmissionStatus.NO_ADMISSIBLE_GLOBAL_COMBINATION_WITHOUT_COMPLETE_FACTOR_DEPENDENCY_GRAPH,
            handoff.diagnostics + listOf(
                "GLOBAL_SHARED_LATENT_BOUNDARY_BEGUN",
                "WORLD_EVENT_MECHANICS_ACOUSTIC_ASSOCIATION_MODAL_ALTERNATIVES_NOT_YET_COORDINATED",
                "FACTOR_SCOPE_AND_DUPLICATE_DEPENDENCY_AUDIT_REQUIRED",
                "NO_POSTERIOR_MATERIAL_PROPERTY_OR_ABSOLUTE_MASS_RESULT",
            ), context,
        )
    }
}

object GeneralizedSharedLatentInputAdmission {
    fun admit(handoff: GeneralizedModalToGlobalHandoff): GeneralizedSharedLatentInput = admitVerified(handoff, handoff.lineageContext)

    fun admitAnchors(handoff: GeneralizedModalToGlobalHandoff, anchorFiles: List<File>, purpose: LineageAdmissionPurpose): GeneralizedSharedLatentInput {
        require(anchorFiles.isNotEmpty()) { "GLOBAL_ANCHOR_FILE_LIST_EMPTY" }
        var context = handoff.lineageContext
        anchorFiles.forEach { file ->
            val admitted = TypedEvidenceAdmission.admit(file, context.graph.sessionId, purpose)
            require(admitted.artifact.kind in setOf(EvidenceArtifactKind.ABSOLUTE_MASS_ANCHOR, EvidenceArtifactKind.METRIC_SCALE)) {
                "UNSUPPORTED_GLOBAL_ANCHOR_KIND"
            }
            require(admitted.artifact.dependencyGroupIds.isNotEmpty() && admitted.artifact.sourceIds.isNotEmpty()) {
                "GLOBAL_ANCHOR_DEPENDENCY_OR_LINEAGE_MISSING"
            }
            context = context.withEvidence(admitted)
        }
        return admitVerified(handoff, context)
    }

    private fun admitVerified(handoff: GeneralizedModalToGlobalHandoff, context: ScientificLineageContext): GeneralizedSharedLatentInput {
        require(handoff.schemaName == GENERALIZED_MODAL_TO_GLOBAL_SCHEMA && handoff.schemaVersion == GENERALIZED_MODAL_VERSION) {
            "UNSUPPORTED_GENERALIZED_MODAL_TO_GLOBAL_HANDOFF"
        }
        val root = handoff.lineageContext.graph.nodes.singleOrNull { it.nodeId == handoff.sourceModalNodeId }
            ?: throw IllegalArgumentException("GENERALIZED_MODAL_ROOT_NOT_ADMITTED_FOR_GLOBAL")
        require(root.nodeKind == LineageNodeKind.GENERALIZED_MODAL_VIBRATION_MIXTURE && root.payloadSha256 == handoff.sourceModalSha256 &&
            root.payloadSha256 == ScientificLineageDigests.sha256(root.payloadJson.toByteArray())) { "GENERALIZED_MODAL_ROOT_INTEGRITY_FAILURE" }
        val requiredAncestors = setOf(LineageNodeKind.GENERALIZED_EVENT_MIXTURE, LineageNodeKind.GENERALIZED_MECHANICS_MIXTURE,
            LineageNodeKind.GENERALIZED_ACOUSTIC_MIXTURE, LineageNodeKind.GENERALIZED_AUDIOVISUAL_ASSOCIATION_MIXTURE,
            LineageNodeKind.VISUAL_VIBRATION_EVIDENCE, LineageNodeKind.STRUCTURAL_GEOMETRY_EVIDENCE, LineageNodeKind.STRUCTURAL_BOUNDARY_EVIDENCE)
        val ancestorKinds = ancestors(handoff.lineageContext, root.nodeId).mapNotNull { id ->
            handoff.lineageContext.graph.nodes.singleOrNull { it.nodeId == id }?.nodeKind
        }.toSet()
        require(ancestorKinds.containsAll(requiredAncestors)) { "GLOBAL_SHARED_LATENT_ANCESTRY_INCOMPLETE" }
        val payload = JSONObject(handoff.structuralConstraintMixtureJson)
        require(payload.getString("source_modal_node_id") == root.nodeId && payload.getJSONArray("body_structural_constraint_alternatives").length() > 0 &&
            payload.getJSONArray("count_alternatives").length() > 0 && payload.getString("weight_semantics") == "RELATIVE_SCORE_NOT_PROBABILITY") {
            "GLOBAL_SHARED_LATENT_MODAL_SCOPE_INCOMPLETE"
        }
        require(payload.getString("material_property_estimates") == "ABSENT_REQUIRES_LATER_GLOBAL_INFERENCE" &&
            payload.getString("absolute_mass_estimates") == "ABSENT_REQUIRES_LATER_GLOBAL_INFERENCE") {
            "PREMATURE_MODAL_MATERIAL_OR_MASS_RESULT"
        }
        // No lineage node is appended until factors, duplicate-dependency policy, and
        // the complete discrete joint scope are admitted in the next implementation slice.
        return GeneralizedSharedLatentInput.verified(handoff, payload.toString(), context)
    }

    private fun ancestors(context: ScientificLineageContext, descendant: String): Set<String> {
        val incoming = context.graph.edges.groupBy { it.toNodeId }
        val pending = ArrayDeque<String>().apply { add(descendant) }
        val visited = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            incoming[current].orEmpty().forEach { edge -> if (visited.add(edge.fromNodeId)) pending.add(edge.fromNodeId) }
        }
        return visited
    }
}
