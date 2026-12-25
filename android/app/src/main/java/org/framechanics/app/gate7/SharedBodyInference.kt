package org.framechanics.app.gate7

import kotlin.math.abs
import kotlin.math.sqrt

enum class GlobalInferenceStatus { IDENTIFIABLE, NOT_IDENTIFIABLE, INSUFFICIENT_DATA, MODEL_DISCREPANCY }
enum class HeldOutPredictionStatus { NOT_REQUESTED, PREDICTED, NOT_IDENTIFIABLE, MODEL_DISCREPANCY }

data class RatioObservation(
    val eventId: String,
    val identityTopologyId: String?,
    val value: Double,
    val standardDeviation: Double,
    /** Distinct nonblank IDs are an explicit declaration of independent evidence groups. */
    val dependencyGroupId: String? = null,
)
data class SharedTopologyAlternative(
    val identityTopologyId: String,
    val value: Double?,
    val standardDeviation: Double?,
    val status: GlobalInferenceStatus,
)
data class SharedRatioResult(
    val value: Double?,
    val standardDeviation: Double?,
    val status: GlobalInferenceStatus,
    val heldOutResidual: Double?,
    val heldOutPredictionStatus: HeldOutPredictionStatus,
    val topologyAlternatives: List<SharedTopologyAlternative>,
    val diagnostics: List<String>,
)

/**
 * Pools only observations that assert the same anonymous-identity topology.  It never selects a
 * topology merely to obtain one convenient global body parameter.
 */
class SharedBodyInference {
    fun combine(observations: List<RatioObservation>, heldOut: RatioObservation? = null): SharedRatioResult {
        if (observations.isEmpty()) return result(
            status = GlobalInferenceStatus.INSUFFICIENT_DATA,
            heldOutStatus = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            diagnostics = listOf("NO_SHARED_EVIDENCE"),
        )
        if (observations.any { !it.value.isFinite() || !it.standardDeviation.isFinite() || it.standardDeviation <= 0.0 }) return result(
            status = GlobalInferenceStatus.INSUFFICIENT_DATA,
            heldOutStatus = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            diagnostics = listOf("INVALID_OR_NONPOSITIVE_OBSERVATION_UNCERTAINTY"),
        )
        if (observations.any { it.eventId.isBlank() } || observations.map { it.eventId }.distinct().size != observations.size) return result(
            status = GlobalInferenceStatus.NOT_IDENTIFIABLE,
            heldOutStatus = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            diagnostics = listOf("DUPLICATE_OR_INVALID_SHARED_EVENT_ID"),
        )
        if (observations.any { it.dependencyGroupId.isNullOrBlank() }) return result(
            status = GlobalInferenceStatus.NOT_IDENTIFIABLE,
            heldOutStatus = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            diagnostics = listOf("EVIDENCE_INDEPENDENCE_NOT_DECLARED"),
        )
        if (observations.map { requireNotNull(it.dependencyGroupId) }.distinct().size != observations.size) return result(
            status = GlobalInferenceStatus.NOT_IDENTIFIABLE,
            heldOutStatus = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            diagnostics = listOf("CORRELATED_REPEATED_EVIDENCE_REQUIRES_DEPENDENCY_AWARE_COMBINATION"),
        )
        if (observations.any { it.identityTopologyId == null }) return result(
            status = GlobalInferenceStatus.NOT_IDENTIFIABLE,
            heldOutStatus = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            diagnostics = listOf("IDENTITY_TOPOLOGY_UNRESOLVED"),
        )
        val byTopology = observations.groupBy { requireNotNull(it.identityTopologyId) }
        val alternatives = byTopology.toSortedMap().map { (topology, values) -> estimate(topology, values) }
        if (alternatives.size != 1) return result(
            status = GlobalInferenceStatus.NOT_IDENTIFIABLE,
            heldOutStatus = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            alternatives = alternatives,
            diagnostics = listOf("IDENTITY_TOPOLOGY_ALTERNATIVES_NOT_COLLAPSED"),
        )

        val estimate = alternatives.single()
        if (estimate.status != GlobalInferenceStatus.IDENTIFIABLE) return result(
            status = estimate.status,
            heldOutStatus = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            alternatives = alternatives,
            diagnostics = listOf("REPEATED_EVIDENCE_INCOMPATIBLE"),
        )
        if (heldOut == null) return result(
            value = estimate.value,
            standardDeviation = estimate.standardDeviation,
            status = GlobalInferenceStatus.IDENTIFIABLE,
            heldOutStatus = HeldOutPredictionStatus.NOT_REQUESTED,
            alternatives = alternatives,
            diagnostics = listOf("SHARED_IDENTITY_TOPOLOGY_${estimate.identityTopologyId}"),
        )
        if (heldOut.identityTopologyId != estimate.identityTopologyId || !heldOut.value.isFinite() || !heldOut.standardDeviation.isFinite() || heldOut.standardDeviation <= 0.0 || heldOut.dependencyGroupId.isNullOrBlank()) return result(
            value = estimate.value,
            standardDeviation = estimate.standardDeviation,
            status = GlobalInferenceStatus.IDENTIFIABLE,
            heldOutStatus = HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            alternatives = alternatives,
            diagnostics = listOf("HELD_OUT_IDENTITY_TOPOLOGY_OR_UNCERTAINTY_NOT_COMPARABLE"),
        )
        if (observations.any { it.dependencyGroupId == heldOut.dependencyGroupId }) return result(
            value = estimate.value,
            standardDeviation = estimate.standardDeviation,
            status = GlobalInferenceStatus.IDENTIFIABLE,
            heldOutStatus = HeldOutPredictionStatus.NOT_IDENTIFIABLE,
            alternatives = alternatives,
            diagnostics = listOf("HELD_OUT_DEPENDENCY_GROUP_LEAKS_TRAINING"),
        )
        val residual = (heldOut.value - requireNotNull(estimate.value)) / heldOut.standardDeviation
        val heldStatus = if (abs(residual) <= 4.0) HeldOutPredictionStatus.PREDICTED else HeldOutPredictionStatus.MODEL_DISCREPANCY
        return result(
            value = estimate.value,
            standardDeviation = estimate.standardDeviation,
            status = GlobalInferenceStatus.IDENTIFIABLE,
            heldOutResidual = residual,
            heldOutStatus = heldStatus,
            alternatives = alternatives,
            diagnostics = listOf("SHARED_IDENTITY_TOPOLOGY_${estimate.identityTopologyId}"),
        )
    }

    private fun estimate(topology: String, observations: List<RatioObservation>): SharedTopologyAlternative {
        val weights = observations.map { 1.0 / (it.standardDeviation * it.standardDeviation) }
        val mean = observations.zip(weights).sumOf { it.first.value * it.second } / weights.sum()
        val sigma = sqrt(1.0 / weights.sum())
        val residual = observations.maxOf { abs(it.value - mean) / it.standardDeviation }
        return if (residual > 4.0) SharedTopologyAlternative(topology, null, null, GlobalInferenceStatus.MODEL_DISCREPANCY)
        else SharedTopologyAlternative(topology, mean, sigma, GlobalInferenceStatus.IDENTIFIABLE)
    }

    private fun result(
        value: Double? = null,
        standardDeviation: Double? = null,
        status: GlobalInferenceStatus,
        heldOutResidual: Double? = null,
        heldOutStatus: HeldOutPredictionStatus,
        alternatives: List<SharedTopologyAlternative> = emptyList(),
        diagnostics: List<String>,
    ) = SharedRatioResult(value, standardDeviation, status, heldOutResidual, heldOutStatus, alternatives, diagnostics)

    /**
     * A general scalar shared-combination layer.  Dependency groups explicitly prevent repeated
     * views of the same event/calibration from being treated as independent measurements.
     */
    fun combineDependencyAware(observations: List<SharedCombinationObservation>, heldOut: SharedCombinationObservation? = null): SharedCombinationResult {
        if (observations.isEmpty()) return combinationResult(GlobalInferenceStatus.INSUFFICIENT_DATA, heldOutStatus(heldOut), diagnostics = listOf("NO_SHARED_COMBINATION_EVIDENCE"))
        if (observations.any { it.identityTopologyId == null || it.parameterId.isBlank() || it.dependencyGroupId.isBlank() || !it.value.isFinite() || !it.standardDeviation.isFinite() || it.standardDeviation <= 0.0 }) {
            return combinationResult(GlobalInferenceStatus.NOT_IDENTIFIABLE, heldOutStatus(heldOut), diagnostics = listOf("IDENTITY_PARAMETER_OR_DEPENDENCY_GROUP_UNRESOLVED"))
        }
        val alternatives = observations.groupBy { requireNotNull(it.identityTopologyId) to it.parameterId }.toSortedMap(compareBy<Pair<String, String>> { it.first }.thenBy { it.second }).map { (key, values) ->
            estimateCombination(key.first, key.second, values)
        }
        if (alternatives.size != 1) return combinationResult(GlobalInferenceStatus.NOT_IDENTIFIABLE, heldOutStatus(heldOut), alternatives = alternatives, diagnostics = listOf("TOPOLOGY_OR_PARAMETER_ALTERNATIVES_NOT_COLLAPSED"))
        val estimate = alternatives.single()
        if (estimate.status != GlobalInferenceStatus.IDENTIFIABLE) return combinationResult(estimate.status, heldOutStatus(heldOut), alternatives = alternatives, diagnostics = listOf("DEPENDENCY_GROUP_EVIDENCE_INCOMPATIBLE"))
        if (heldOut == null) return combinationResult(estimate.status, HeldOutPredictionStatus.NOT_REQUESTED, estimate.value, estimate.standardDeviation, alternatives = alternatives, diagnostics = listOf("INDEPENDENT_DEPENDENCY_GROUPS_${estimate.independentDependencyGroupCount}"))
        if (heldOut.identityTopologyId != estimate.identityTopologyId || heldOut.parameterId != estimate.parameterId || heldOut.dependencyGroupId.isBlank() || !heldOut.value.isFinite() || !heldOut.standardDeviation.isFinite() || heldOut.standardDeviation <= 0.0) {
            return combinationResult(estimate.status, HeldOutPredictionStatus.NOT_IDENTIFIABLE, estimate.value, estimate.standardDeviation, alternatives = alternatives, diagnostics = listOf("HELD_OUT_TOPOLOGY_PARAMETER_OR_UNCERTAINTY_NOT_COMPARABLE"))
        }
        if (observations.any { it.dependencyGroupId == heldOut.dependencyGroupId }) {
            return combinationResult(estimate.status, HeldOutPredictionStatus.NOT_IDENTIFIABLE, estimate.value, estimate.standardDeviation, alternatives = alternatives, diagnostics = listOf("HELD_OUT_DEPENDENCY_GROUP_LEAKS_TRAINING"))
        }
        val residual = (heldOut.value - requireNotNull(estimate.value)) / heldOut.standardDeviation
        val status = if (abs(residual) <= 4.0) HeldOutPredictionStatus.PREDICTED else HeldOutPredictionStatus.MODEL_DISCREPANCY
        return combinationResult(estimate.status, status, estimate.value, estimate.standardDeviation, residual, alternatives, listOf("INDEPENDENT_DEPENDENCY_GROUPS_${estimate.independentDependencyGroupCount}"))
    }

    private fun estimateCombination(topology: String, parameter: String, observations: List<SharedCombinationObservation>): SharedCombinationAlternative {
        val grouped = observations.groupBy { it.dependencyGroupId }.toSortedMap()
        val independent = grouped.mapNotNull { (_, group) ->
            val mean = group.map { it.value }.average()
            val compatible = group.all { abs(it.value - mean) / it.standardDeviation <= 4.0 }
            if (!compatible) null else mean to group.maxOf { it.standardDeviation }
        }
        if (independent.size != grouped.size) return SharedCombinationAlternative(topology, parameter, null, null, GlobalInferenceStatus.MODEL_DISCREPANCY, grouped.size)
        val weights = independent.map { 1.0 / (it.second * it.second) }
        val mean = independent.zip(weights).sumOf { it.first.first * it.second } / weights.sum()
        return SharedCombinationAlternative(topology, parameter, mean, sqrt(1.0 / weights.sum()), GlobalInferenceStatus.IDENTIFIABLE, grouped.size)
    }

    private fun heldOutStatus(heldOut: SharedCombinationObservation?) = if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE

    private fun combinationResult(
        status: GlobalInferenceStatus,
        heldOutStatus: HeldOutPredictionStatus,
        value: Double? = null,
        standardDeviation: Double? = null,
        heldOutResidual: Double? = null,
        alternatives: List<SharedCombinationAlternative> = emptyList(),
        diagnostics: List<String>,
    ) = SharedCombinationResult(value, standardDeviation, status, heldOutResidual, heldOutStatus, alternatives, diagnostics)
}

data class SharedCombinationObservation(
    val eventId: String,
    val identityTopologyId: String?,
    val parameterId: String,
    val value: Double,
    val standardDeviation: Double,
    /** Same group means potentially fully correlated; it contributes at most one independent constraint. */
    val dependencyGroupId: String,
)
data class SharedCombinationAlternative(
    val identityTopologyId: String,
    val parameterId: String,
    val value: Double?,
    val standardDeviation: Double?,
    val status: GlobalInferenceStatus,
    val independentDependencyGroupCount: Int,
)
data class SharedCombinationResult(
    val value: Double?,
    val standardDeviation: Double?,
    val status: GlobalInferenceStatus,
    val heldOutResidual: Double?,
    val heldOutPredictionStatus: HeldOutPredictionStatus,
    val alternatives: List<SharedCombinationAlternative>,
    val diagnostics: List<String>,
)

/**
 * Explicit, validation-facing topology/parameter graph.  It binds each scalar observation to a
 * declared anonymous-body topology before the existing dependency-aware combiner sees it.
 */
data class SharedIdentityTopology(val identityTopologyId: String, val anonymousBodyIds: Set<String>)
data class SharedParameterNode(val parameterId: String, val anonymousBodyIds: Set<String>)
data class SharedEvidenceEdge(
    val eventId: String,
    val identityTopologyId: String,
    val parameterId: String,
    val value: Double,
    val standardDeviation: Double,
    val dependencyGroupId: String,
)
data class SharedEvidenceGraph(
    val topologyNodes: List<SharedIdentityTopology>,
    val parameterNodes: List<SharedParameterNode>,
    val evidenceEdges: List<SharedEvidenceEdge>,
)

class SharedEvidenceGraphInference(private val combiner: SharedBodyInference = SharedBodyInference()) {
    fun combine(graph: SharedEvidenceGraph, heldOut: SharedEvidenceEdge? = null): SharedCombinationResult {
        val diagnostics = validate(graph, heldOut)
        if (diagnostics.isNotEmpty()) return SharedCombinationResult(null, null, GlobalInferenceStatus.NOT_IDENTIFIABLE, null,
            if (heldOut == null) HeldOutPredictionStatus.NOT_REQUESTED else HeldOutPredictionStatus.NOT_IDENTIFIABLE, emptyList(), diagnostics)
        return combiner.combineDependencyAware(graph.evidenceEdges.map { it.toObservation() }, heldOut?.toObservation())
    }

    private fun validate(graph: SharedEvidenceGraph, heldOut: SharedEvidenceEdge?): List<String> {
        val topologyById = graph.topologyNodes.associateBy { it.identityTopologyId }
        val parameterById = graph.parameterNodes.associateBy { it.parameterId }
        if (topologyById.size != graph.topologyNodes.size || parameterById.size != graph.parameterNodes.size) return listOf("DUPLICATE_GRAPH_NODE_ID")
        if (graph.topologyNodes.any { it.identityTopologyId.isBlank() || it.anonymousBodyIds.isEmpty() } || graph.parameterNodes.any { it.parameterId.isBlank() || it.anonymousBodyIds.isEmpty() }) return listOf("INVALID_GRAPH_NODE")
        return (graph.evidenceEdges + listOfNotNull(heldOut)).flatMap { edge ->
            val topology = topologyById[edge.identityTopologyId]
            val parameter = parameterById[edge.parameterId]
            when {
                topology == null -> listOf("EDGE_REFERENCES_UNKNOWN_TOPOLOGY_${edge.eventId}")
                parameter == null -> listOf("EDGE_REFERENCES_UNKNOWN_PARAMETER_${edge.eventId}")
                !topology.anonymousBodyIds.containsAll(parameter.anonymousBodyIds) -> listOf("EDGE_PARAMETER_BODIES_NOT_IN_TOPOLOGY_${edge.eventId}")
                else -> emptyList()
            }
        }.distinct().sorted()
    }

    private fun SharedEvidenceEdge.toObservation() = SharedCombinationObservation(eventId, identityTopologyId, parameterId, value, standardDeviation, dependencyGroupId)
}
