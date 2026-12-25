package org.framechanics.app.gate8.material

import org.framechanics.app.gate7.global.GENERALIZED_GLOBAL_TO_GATE8_SCHEMA
import org.framechanics.app.gate7.global.GENERALIZED_GLOBAL_VERSION
import org.framechanics.app.gate7.global.GeneralizedGlobalToMassMaterialHandoff
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONObject

const val GENERALIZED_MASS_MATERIAL_INPUT_SCHEMA = "org.framechanics.gate8.generalized_mass_material_input"
const val GENERALIZED_MASS_MATERIAL_INPUT_VERSION = "1.0.0"

enum class GeneralizedMassMaterialAdmissionStatus {
    NO_PRODUCT_LEVEL_INFERENCE_BEFORE_TARGET_IDENTIFIABILITY_AND_PROPERTY_MODEL_SPECIFICATION,
}

/** Strict start only: verifies the frozen Gate 7 product and performs no upstream re-fusion. */
class GeneralizedMassMaterialInput private constructor(
    val sourceGlobalNodeId: String,
    val sourceGlobalSha256: String,
    val canonicalGlobalProductJson: String,
    val sharedLatentFactorGraphJson: String,
    val status: GeneralizedMassMaterialAdmissionStatus,
    val diagnostics: List<String>,
    val schemaName: String = GENERALIZED_MASS_MATERIAL_INPUT_SCHEMA,
    val schemaVersion: String = GENERALIZED_MASS_MATERIAL_INPUT_VERSION,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(value: GeneralizedGlobalToMassMaterialHandoff) = GeneralizedMassMaterialInput(value.sourceGlobalNodeId,
            value.sourceGlobalSha256, value.canonicalGlobalProductJson, value.sharedLatentFactorGraphJson,
            GeneralizedMassMaterialAdmissionStatus.NO_PRODUCT_LEVEL_INFERENCE_BEFORE_TARGET_IDENTIFIABILITY_AND_PROPERTY_MODEL_SPECIFICATION,
            value.diagnostics + listOf("MASS_MATERIAL_DEVELOPMENT_BEGUN_AT_STRICT_GATE7_ONLY_BOUNDARY",
                "ABSOLUTE_AND_RELATIVE_MASS_TARGETS_MUST_BE_AUDITED_BEFORE_REPORTING", "NO_UPSTREAM_EVIDENCE_REFUSION"),
            lineageContext = value.lineageContext)
    }
}

object GeneralizedMassMaterialInputAdmission {
    fun admit(value: GeneralizedGlobalToMassMaterialHandoff): GeneralizedMassMaterialInput {
        require(value.schemaName == GENERALIZED_GLOBAL_TO_GATE8_SCHEMA && value.schemaVersion == GENERALIZED_GLOBAL_VERSION) {
            "UNSUPPORTED_GLOBAL_TO_MASS_MATERIAL_HANDOFF"
        }
        val root = value.lineageContext.graph.nodes.singleOrNull { it.nodeId == value.sourceGlobalNodeId }
            ?: throw IllegalArgumentException("GLOBAL_ROOT_NOT_ADMITTED_FOR_MASS_MATERIAL")
        require(root.nodeKind == LineageNodeKind.GENERALIZED_GLOBAL_SHARED_LATENT_MIXTURE && root.payloadSha256 == value.sourceGlobalSha256 &&
            root.payloadJson == value.canonicalGlobalProductJson && root.payloadSha256 == ScientificLineageDigests.sha256(root.payloadJson.toByteArray())) {
            "GLOBAL_ROOT_INTEGRITY_FAILURE_FOR_MASS_MATERIAL"
        }
        val graph = JSONObject(value.sharedLatentFactorGraphJson)
        require(graph.getJSONArray("hypotheses").length() > 0 || JSONObject(root.payloadJson).getString("status") == "INSUFFICIENT_DATA") {
            "GLOBAL_SHARED_LATENT_FACTOR_GRAPH_INCOMPLETE"
        }
        require(!value.sharedLatentFactorGraphJson.contains("final_mass_kg") && !value.sharedLatentFactorGraphJson.contains("semantic_material_label")) {
            "PREMATURE_PRODUCT_LEVEL_MASS_OR_MATERIAL_RESULT"
        }
        require(JSONObject(value.canonicalGlobalProductJson).getString("schema_name") == "org.framechanics.gate7.generalized_global_shared_latent_mixture") {
            "CANONICAL_GLOBAL_PRODUCT_SCHEMA_MISMATCH"
        }
        return GeneralizedMassMaterialInput.verified(value)
    }
}
