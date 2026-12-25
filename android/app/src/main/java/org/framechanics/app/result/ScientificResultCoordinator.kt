package org.framechanics.app.result

import org.framechanics.app.gate8.material.Gate8TargetLineage
import org.framechanics.app.gate8.material.GeneralizedMassMaterialProduct
import org.framechanics.app.gate8.material.LineageBoundGeneralizedMassMaterialProduct
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONObject

const val SCIENTIFIC_RESULT_BUNDLE_SCHEMA = "org.framechanics.result.scientific_result_refusal_bundle"
const val SCIENTIFIC_RESULT_BUNDLE_VERSION = "1.0.0"
const val SCIENTIFIC_RESULT_COORDINATOR_ID = "org.framechanics.result.gate8_lineage_only_coordinator"
const val SCIENTIFIC_RESULT_COORDINATOR_VERSION = "1.0.0"

enum class ScientificResultEntryKind { SCALAR, RATIO, RELATIVE_COMPONENT, ORDERING, PROPERTY_MANIFOLD, REFUSAL }

data class ScientificResultEntry(
    val entryId: String, val kind: ScientificResultEntryKind, val quantity: String, val targetBodyIds: List<String>,
    val globalHypothesisId: String, val identityTopologyId: String, val resultClass: String, val value: Double?,
    val unit: String?, val standardDeviation: Double?, val interval95: ClosedFloatingPointRange<Double>?,
    val relativeValues: Map<String, Double>, val equation: String?, val ordering: String?, val identifiability: String,
    val assumptions: List<String>, val warningsOrRefusalReasons: List<String>, val sourceGate8ResultNodeId: String?,
    val sourceGate8RootSha256: String, val target: ProductScientificTarget, val strength: ScientificResultStrength,
    val availability: ScientificTargetAvailability, val conditionSet: ScientificConditionSet,
    val uncertainty: ScientificUncertaintyPresentation, val gauges: List<String>, val dependencyNodeIds: List<String>,
    val sourceScientificNodeIds: List<String>, val validationStatus: String, val sourceAlgorithmId: String,
    val sourceAlgorithmVersion: String, val derivationSha256: String, val exhaustiveHypothesisCoverage: Boolean = true,
)

data class ScientificResultBundle(
    val sourceGate8RootNodeId: String, val sourceGate8RootSha256: String, val entries: List<ScientificResultEntry>,
    val status: String, val diagnostics: List<String>, val runtimeNanos: Long,
    val deterministicSummary: List<String> = emptyList(),
    val targetAvailability: Map<ProductScientificTarget, ScientificTargetAvailability> = emptyMap(),
    val auditDiagnostics: List<String> = emptyList(), val executionTrace: ScientificExecutionTrace? = null,
    val schemaName: String = SCIENTIFIC_RESULT_BUNDLE_SCHEMA, val schemaVersion: String = SCIENTIFIC_RESULT_BUNDLE_VERSION,
    val coordinatorId: String = SCIENTIFIC_RESULT_COORDINATOR_ID, val coordinatorVersion: String = SCIENTIFIC_RESULT_COORDINATOR_VERSION,
)

/** Presentation/refusal boundary only: performs no new inference or hypothesis selection. */
object ScientificResultCoordinator {
    fun coordinate(value: LineageBoundGeneralizedMassMaterialProduct): ScientificResultBundle {
        val started = System.nanoTime()
        val root = value.context.graph.nodes.singleOrNull { it.nodeId == value.resultNodeId }
            ?: throw IllegalArgumentException("COORDINATOR_GATE8_ROOT_MISSING")
        require(root.nodeKind in setOf(LineageNodeKind.MASS_MATERIAL_RESULT, LineageNodeKind.MASS_MATERIAL_INFERENCE_BOUNDARY) &&
            root.payloadSha256 == value.resultSha256 && root.payloadJson == value.productJson &&
            root.payloadSha256 == ScientificLineageDigests.sha256(root.payloadJson.toByteArray())) { "COORDINATOR_GATE8_ROOT_INTEGRITY_FAILURE" }
        val entries = entries(value.product, value)
        val status = when {
            entries.isEmpty() -> "INSUFFICIENT_DATA"
            entries.all { it.kind == ScientificResultEntryKind.REFUSAL } -> "REFUSED_OR_NOT_IDENTIFIABLE"
            entries.any { it.resultClass.contains("MULTIPLE") } -> "MULTIPLE_CONDITIONAL_RESULTS"
            entries.any { it.kind == ScientificResultEntryKind.REFUSAL } -> "CONDITIONAL_RESULTS_WITH_REFUSALS"
            else -> "CONDITIONAL_RESULTS"
        }
        val availability = ProductScientificTarget.entries.associateWith { target ->
            val matching = entries.filter { it.target == target }
            when {
                matching.any { it.availability == ScientificTargetAvailability.AVAILABLE } -> ScientificTargetAvailability.AVAILABLE
                matching.isNotEmpty() -> matching.first().availability
                else -> ScientificTargetAvailability.NOT_REQUESTED
            }
        }
        val initial = ScientificResultBundle(value.resultNodeId, value.resultSha256, entries, status,
            listOf("NO_NEW_SCIENTIFIC_INFERENCE", "ALL_GATE8_HYPOTHESES_RETAINED", "ONLY_IDENTIFIED_VALUES_OR_EXPLICIT_REFUSALS_EXPOSED",
                "NO_GENERIC_CONFIDENCE_OR_SEMANTIC_GUESS"), System.nanoTime() - started, targetAvailability = availability)
        val audit = ScientificCoordinatorAudit.audit(initial, value)
        require(audit.accepted) { "SCIENTIFIC_RESULT_AUDIT_FAILED:${audit.diagnostics.joinToString("|")}" }
        return initial.copy(auditDiagnostics = audit.diagnostics, deterministicSummary = ScientificResultSummarizer.summarize(initial))
    }

    private fun entries(product: GeneralizedMassMaterialProduct, source: LineageBoundGeneralizedMassMaterialProduct) = buildList {
        product.massResults.forEach { result ->
            val node = resultNode(source, result.request.requestId); val bodies = listOf(result.request.targetBodyId) + listOfNotNull(result.request.relatedBodyId)
            if (result.estimate != null) add(entry("mass:${result.request.requestId}", if (result.request.relatedBodyId == null) ScientificResultEntryKind.SCALAR else ScientificResultEntryKind.RATIO,
                result.request.targetType.name, bodies, result.request.globalHypothesisId, result.request.identityTopologyId, result.resultClass.name,
                result.estimate.value, result.estimate.unit, result.estimate.standardDeviation, result.estimate.interval95, emptyMap(), null, result.ordering,
                result.identifiability.name, result.assumptions, result.diagnostics + result.gaugesRemaining, node, source.resultSha256, result.lineage, product.validationStatus))
            if (result.relativeMasses.isNotEmpty()) add(entry("relative:${result.request.requestId}", ScientificResultEntryKind.RELATIVE_COMPONENT, "MASS_SCALE_COMPONENT", bodies,
                result.request.globalHypothesisId, result.request.identityTopologyId, result.resultClass.name, null, "dimensionless_arbitrary_common_scale", null, null,
                result.relativeMasses, null, null, result.identifiability.name, result.assumptions, result.diagnostics + result.gaugesRemaining, node, source.resultSha256,
                result.lineage, product.validationStatus))
            if (result.ordering != null && result.estimate == null) add(entry("ordering:${result.request.requestId}", ScientificResultEntryKind.ORDERING, "MASS_ORDERING", bodies,
                result.request.globalHypothesisId, result.request.identityTopologyId, result.resultClass.name, null, null, null, null, emptyMap(), null, result.ordering,
                result.identifiability.name, result.assumptions, result.diagnostics, node, source.resultSha256, result.lineage, product.validationStatus))
            if (result.estimate == null && result.relativeMasses.isEmpty() && result.ordering == null) add(entry("refusal:${result.request.requestId}", ScientificResultEntryKind.REFUSAL,
                result.request.targetType.name, bodies, result.request.globalHypothesisId, result.request.identityTopologyId, result.resultClass.name, null, null, null, null,
                emptyMap(), null, null, result.identifiability.name, result.assumptions, result.diagnostics + result.gaugesRemaining + result.conflicts, node, source.resultSha256,
                result.lineage, product.validationStatus))
        }
        product.materialResults.forEach { result ->
            val node = resultNode(source, result.request.requestId); val bodies = listOf(result.request.targetBodyId)
            if (result.estimate != null) add(entry("property:${result.request.requestId}", ScientificResultEntryKind.SCALAR, result.request.targetType.name, bodies,
                result.request.globalHypothesisId, result.request.identityTopologyId, result.resultClass.name, result.estimate.value, result.estimate.unit,
                result.estimate.standardDeviation, result.estimate.interval95, emptyMap(), null, null, result.identifiability.name, result.assumptions + result.conditions,
                result.diagnostics, node, source.resultSha256, result.lineage, product.validationStatus))
            result.manifolds.forEachIndexed { index, manifold -> add(entry("manifold:${result.request.requestId}:$index", ScientificResultEntryKind.PROPERTY_MANIFOLD,
                result.request.targetType.name, bodies, result.request.globalHypothesisId, result.request.identityTopologyId, result.resultClass.name, null,
                "model_parameter_coordinates", manifold.conditionalLogStandardDeviation, null, emptyMap(), manifold.equation, null, result.identifiability.name,
                result.assumptions + result.conditions + manifold.assumptions, result.diagnostics + manifold.gauges, node, source.resultSha256, result.lineage, product.validationStatus)) }
            if (result.estimate == null && result.manifolds.isEmpty()) add(entry("refusal:${result.request.requestId}", ScientificResultEntryKind.REFUSAL, result.request.targetType.name,
                bodies, result.request.globalHypothesisId, result.request.identityTopologyId, result.resultClass.name, null, null, null, null, emptyMap(), null, null,
                result.identifiability.name, result.assumptions + result.conditions, result.diagnostics + result.conflicts, node, source.resultSha256, result.lineage, product.validationStatus))
        }
    }

    private fun resultNode(value: LineageBoundGeneralizedMassMaterialProduct, requestId: String): String? = value.context.graph.nodes.singleOrNull { node ->
        node.nodeKind == LineageNodeKind.MASS_MATERIAL_RESULT && runCatching {
            JSONObject(node.payloadJson).optJSONObject("request")?.optString("request_id") == requestId
        }.getOrDefault(false) }?.nodeId

    private fun entry(seed: String, kind: ScientificResultEntryKind, quantity: String, bodies: List<String>, hypothesis: String, topology: String,
        resultClass: String, value: Double?, unit: String?, sd: Double?, interval: ClosedFloatingPointRange<Double>?, relatives: Map<String, Double>,
        equation: String?, ordering: String?, identifiability: String, assumptions: List<String>, warnings: List<String>, node: String?, rootSha: String,
        lineage: Gate8TargetLineage, validationStatus: String): ScientificResultEntry {
        val id = "scientific_result:${ScientificLineageDigests.sha256((rootSha + "|" + seed).toByteArray()).take(24)}"
        val target = target(quantity); val strength = strength(kind, resultClass)
        val uncertaintyKinds = buildList {
            if (sd != null) add(ScientificUncertaintyKind.SCALAR_STANDARD_UNCERTAINTY)
            if (interval != null) add(ScientificUncertaintyKind.INTERVAL)
            if (kind == ScientificResultEntryKind.PROPERTY_MANIFOLD) add(ScientificUncertaintyKind.PROPERTY_MANIFOLD)
            if (resultClass.contains("MULTIPLE")) add(ScientificUncertaintyKind.DISCRETE_ALTERNATIVES)
            if (isEmpty()) add(ScientificUncertaintyKind.NONE)
        }
        val gauges = (lineage.structuralConditionIds + warnings).filter { it.contains("GAUGE", ignoreCase = true) }.distinct()
        return ScientificResultEntry(id, kind, quantity, bodies.distinct(), hypothesis, topology, resultClass, value, unit, sd, interval, relatives,
            equation, ordering, identifiability, assumptions.distinct(), warnings.distinct(), node, rootSha, target, strength,
            if (kind == ScientificResultEntryKind.REFUSAL) availability(identifiability, resultClass) else ScientificTargetAvailability.AVAILABLE,
            ScientificConditionSet(lineage.worldHypothesisId.ifBlank { null }, lineage.cameraHypothesisId.ifBlank { null }, topology,
                lineage.eventHypothesisIds, lineage.mechanicsHypothesisIds, lineage.audiovisualAssociationIds, lineage.modalHypothesisIds,
                lineage.geometryHypothesisIds, lineage.boundaryHypothesisIds, hypothesis),
            ScientificUncertaintyPresentation(uncertaintyKinds, sd, interval?.start, interval?.endInclusive, emptyList(),
                if (uncertaintyKinds == listOf(ScientificUncertaintyKind.NONE)) "No numeric uncertainty is claimed" else "Typed source uncertainty retained"),
            gauges, (lineage.factorIds + lineage.latentIds + lineage.anchorIds + lineage.dependencyGroupIds).distinct(),
            listOfNotNull(node, lineage.sourceGlobalNodeId).distinct(), validationStatus, lineage.algorithmId, lineage.algorithmVersion, lineage.derivationSha256)
    }

    private fun target(quantity: String) = when (quantity) {
        "ABSOLUTE_MASS" -> ProductScientificTarget.ABSOLUTE_MASS; "RELATIVE_MASS", "MASS_SCALE_COMPONENT" -> ProductScientificTarget.RELATIVE_MASS
        "MASS_RATIO" -> ProductScientificTarget.MASS_RATIO; "MASS_ORDERING" -> ProductScientificTarget.MASS_ORDERING; "DENSITY" -> ProductScientificTarget.DENSITY
        "YOUNGS_MODULUS" -> ProductScientificTarget.YOUNGS_MODULUS; "SHEAR_MODULUS" -> ProductScientificTarget.SHEAR_MODULUS
        "BULK_MODULUS" -> ProductScientificTarget.BULK_MODULUS; "POISSON_RATIO" -> ProductScientificTarget.POISSON_RATIO
        "LOSS_PARAMETER" -> ProductScientificTarget.LOSS_PARAMETER; "EFFECTIVE_STIFFNESS" -> ProductScientificTarget.EFFECTIVE_STIFFNESS
        "ANISOTROPY_PARAMETER" -> ProductScientificTarget.ANISOTROPY_PARAMETER; "PROPERTY_MANIFOLD", "PROPERTY_VECTOR" -> ProductScientificTarget.PROPERTY_MANIFOLD
        else -> ProductScientificTarget.PROPERTY_COMBINATION
    }

    private fun strength(kind: ScientificResultEntryKind, resultClass: String) = when {
        kind == ScientificResultEntryKind.REFUSAL -> ScientificResultStrength.NOT_IDENTIFIABLE_OR_INSUFFICIENT_OR_INADEQUATE
        resultClass.contains("MULTIPLE") -> ScientificResultStrength.MULTIPLE_CONDITIONAL_HYPOTHESES
        kind == ScientificResultEntryKind.PROPERTY_MANIFOLD -> ScientificResultStrength.PROPERTY_MANIFOLD
        kind in setOf(ScientificResultEntryKind.RELATIVE_COMPONENT, ScientificResultEntryKind.RATIO) -> ScientificResultStrength.IDENTIFIED_RELATIVE_VALUE
        kind == ScientificResultEntryKind.ORDERING -> ScientificResultStrength.IDENTIFIED_ORDERING
        resultClass.contains("BOUNDED") -> ScientificResultStrength.BOUNDED_VALUE
        else -> ScientificResultStrength.IDENTIFIED_ABSOLUTE_VALUE
    }

    private fun availability(identifiability: String, resultClass: String) = when {
        resultClass.contains("MODEL_INADEQUATE") -> ScientificTargetAvailability.MODEL_INADEQUATE
        resultClass.contains("INSUFFICIENT") -> ScientificTargetAvailability.NO_EVIDENCE
        identifiability.contains("NOT_IDENTIFIABLE") || resultClass.contains("NOT_IDENTIFIABLE") -> ScientificTargetAvailability.NOT_IDENTIFIABLE
        else -> ScientificTargetAvailability.REFUSED
    }
}
