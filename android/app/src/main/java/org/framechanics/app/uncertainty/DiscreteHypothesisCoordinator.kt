package org.framechanics.app.uncertainty

import kotlin.math.abs

data class ScientificHypothesisAlternative(
    val hypothesisId: String,
    val modelId: String,
    val topologyId: String?,
    val weight: Double,
    val continuousDistribution: CorrelatedUncertaintyBlock?,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
    /** Required for removed alternatives; retained alternatives may describe earlier pruning too. */
    val pruningProvenance: List<String>,
    val retained: Boolean,
)

data class ScientificHypothesisSet(
    val hypothesisSetId: String,
    val alternatives: List<ScientificHypothesisAlternative>,
    val weightSemantics: DiscreteWeightSemantics,
    val alternativesExhaustive: Boolean,
    val calibrationProvenanceNodeId: String?,
)

enum class HypothesisResolutionStatus {
    RESOLVED_CALIBRATED_DEGENERATE_DISTRIBUTION,
    AMBIGUOUS_NOT_IDENTIFIABLE,
    RELATIVE_EVIDENCE_ONLY_NOT_IDENTIFIABLE,
    INVALID,
}

data class HypothesisCoordinationResult(
    val status: HypothesisResolutionStatus,
    val retainedAlternatives: List<ScientificHypothesisAlternative>,
    val prunedAlternatives: List<ScientificHypothesisAlternative>,
    val resolvedHypothesisId: String?,
    val sharedDependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class LossyMixtureMomentAuthorization(
    val predictiveConsumerPurpose: String,
    val scientificJustification: String,
)

data class LossyMixtureMomentResult(
    val summary: CorrelatedUncertaintyBlock?,
    val originalCoordination: HypothesisCoordinationResult,
    val diagnostics: List<String>,
)

/** Coordinates discrete alternatives without interpreting relative scores as probabilities. */
object DiscreteHypothesisCoordinator {
    fun coordinate(set: ScientificHypothesisSet): HypothesisCoordinationResult {
        val diagnostics = mutableListOf<String>()
        if (set.hypothesisSetId.isBlank() || set.alternatives.isEmpty()) diagnostics += "INVALID_OR_EMPTY_HYPOTHESIS_SET"
        if (set.alternatives.any { it.hypothesisId.isBlank() || it.modelId.isBlank() } || set.alternatives.map { it.hypothesisId }.distinct().size != set.alternatives.size) diagnostics += "INVALID_OR_DUPLICATE_HYPOTHESIS_ID"
        if (set.alternatives.any { !it.weight.isFinite() || it.weight < 0.0 }) diagnostics += "INVALID_HYPOTHESIS_WEIGHT"
        if (set.alternatives.any { it.dependencyGroupIds.any(String::isBlank) || it.lineageNodeIds.isEmpty() || it.lineageNodeIds.any(String::isBlank) }) diagnostics += "HYPOTHESIS_DEPENDENCY_OR_LINEAGE_MISSING"
        if (set.alternatives.any { !it.retained && it.pruningProvenance.isEmpty() }) diagnostics += "PRUNED_HYPOTHESIS_PROVENANCE_MISSING"
        set.alternatives.mapNotNull { it.continuousDistribution }.forEach { distribution ->
            diagnostics += UncertaintyContractValidator.validate(distribution).diagnostics
            val owner = set.alternatives.single { it.continuousDistribution === distribution }
            if (!owner.dependencyGroupIds.containsAll(distribution.dependencyGroupIds) || !owner.lineageNodeIds.containsAll(distribution.provenanceNodeIds)) diagnostics += "HYPOTHESIS_CONTINUOUS_DISTRIBUTION_NOT_LINEAGE_BOUND"
        }
        if (set.weightSemantics == DiscreteWeightSemantics.CALIBRATED_PROBABILITY) {
            val sum = set.alternatives.sumOf { it.weight }
            if (abs(sum - 1.0) > set.alternatives.size * Math.ulp(1.0) * 8.0) diagnostics += "CALIBRATED_HYPOTHESIS_PROBABILITIES_DO_NOT_SUM_TO_ONE"
            if (set.calibrationProvenanceNodeId.isNullOrBlank()) diagnostics += "CALIBRATED_PROBABILITY_PROVENANCE_MISSING"
        } else if (set.calibrationProvenanceNodeId != null) diagnostics += "RELATIVE_SCORE_CANNOT_CARRY_PROBABILITY_CALIBRATION_PROVENANCE"
        if (diagnostics.isNotEmpty()) return HypothesisCoordinationResult(HypothesisResolutionStatus.INVALID, emptyList(), emptyList(), null, emptyList(), diagnostics.distinct())

        val retained = set.alternatives.filter(ScientificHypothesisAlternative::retained)
        val pruned = set.alternatives.filterNot(ScientificHypothesisAlternative::retained)
        val sharedDependencies = set.alternatives.flatMap { it.dependencyGroupIds }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.sorted()
        if (set.weightSemantics == DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY) return HypothesisCoordinationResult(
            HypothesisResolutionStatus.RELATIVE_EVIDENCE_ONLY_NOT_IDENTIFIABLE, retained, pruned, null, sharedDependencies,
            listOf("RELATIVE_SCORES_ARE_NOT_PROBABILITIES", "TOP1_RELATIVE_SCORE_DOES_NOT_RESOLVE_HYPOTHESIS", "CONTINUOUS_DISTRIBUTIONS_REMAIN_HYPOTHESIS_CONDITIONAL"),
        )
        val positiveRetained = retained.filter { it.weight > 0.0 }
        val positivePruned = pruned.filter { it.weight > 0.0 }
        val resolved = set.alternativesExhaustive && positivePruned.isEmpty() && positiveRetained.size == 1
        return HypothesisCoordinationResult(
            if (resolved) HypothesisResolutionStatus.RESOLVED_CALIBRATED_DEGENERATE_DISTRIBUTION else HypothesisResolutionStatus.AMBIGUOUS_NOT_IDENTIFIABLE,
            retained, pruned, positiveRetained.singleOrNull()?.hypothesisId?.takeIf { resolved }, sharedDependencies,
            buildList {
                add("CALIBRATED_PROBABILITIES_RETAINED_WITH_HYPOTHESIS_IDS")
                add("CONTINUOUS_DISTRIBUTIONS_REMAIN_HYPOTHESIS_CONDITIONAL")
                if (!set.alternativesExhaustive) add("HYPOTHESIS_SET_NOT_EXHAUSTIVE")
                if (positivePruned.isNotEmpty()) add("POSITIVE_CALIBRATED_MASS_WAS_PRUNED")
                if (positiveRetained.size > 1) add("MULTIPLE_POSITIVE_PROBABILITY_HYPOTHESES_REMAIN")
                if (resolved) add("ONLY_ONE_POSITIVE_CALIBRATED_EXHAUSTIVE_HYPOTHESIS_REMAINS")
            },
        )
    }

    /**
     * Optional predictive moment summary. It is never a resolved scientific hypothesis and
     * requires an explicit purpose/justification plus calibrated exhaustive alternatives.
     */
    fun explicitlyLossyMomentSummary(set: ScientificHypothesisSet, authorization: LossyMixtureMomentAuthorization?): LossyMixtureMomentResult {
        val coordination = coordinate(set)
        val refusal = mutableListOf<String>()
        if (authorization == null || authorization.predictiveConsumerPurpose.isBlank() || authorization.scientificJustification.isBlank()) refusal += "EXPLICIT_LOSSY_SUMMARY_AUTHORIZATION_MISSING"
        if (set.weightSemantics != DiscreteWeightSemantics.CALIBRATED_PROBABILITY || !set.alternativesExhaustive) refusal += "LOSSY_MOMENT_SUMMARY_REQUIRES_CALIBRATED_EXHAUSTIVE_PROBABILITIES"
        if (coordination.status == HypothesisResolutionStatus.INVALID || coordination.prunedAlternatives.any { it.weight > 0.0 }) refusal += "INVALID_OR_PRUNED_PROBABILITY_MASS_PREVENTS_MOMENT_SUMMARY"
        val alternatives = coordination.retainedAlternatives.filter { it.weight > 0.0 }
        val blocks = alternatives.mapNotNull { it.continuousDistribution }
        if (blocks.size != alternatives.size || blocks.isEmpty()) refusal += "EVERY_POSITIVE_HYPOTHESIS_REQUIRES_CONTINUOUS_DISTRIBUTION"
        if (refusal.isNotEmpty()) return LossyMixtureMomentResult(null, coordination, refusal.distinct() + "DISCRETE_ALTERNATIVES_NOT_COLLAPSED")
        val first = blocks.first()
        val compatible = blocks.all { block ->
            block.components.map { it.componentId } == first.components.map { it.componentId } &&
                block.components.map { it.unit } == first.components.map { it.unit } &&
                block.components.map { it.scope } == first.components.map { it.scope }
        }
        if (!compatible) return LossyMixtureMomentResult(null, coordination, listOf("HYPOTHESIS_PARAMETERIZATIONS_OR_SCOPES_DIFFER", "DISCRETE_ALTERNATIVES_NOT_COLLAPSED"))
        val dimension = first.components.size
        val mean = DoubleArray(dimension) { index -> alternatives.indices.sumOf { alternatives[it].weight * blocks[it].components[index].mean } }
        val covariance = List(dimension) { row -> List(dimension) { column ->
            alternatives.indices.sumOf { index ->
                val deltaRow = blocks[index].components[row].mean - mean[row]
                val deltaColumn = blocks[index].components[column].mean - mean[column]
                alternatives[index].weight * (blocks[index].covariance[row][column] + deltaRow * deltaColumn)
            }
        } }
        val summary = CorrelatedUncertaintyBlock(
            "lossy_mixture_moments:${set.hypothesisSetId}",
            first.components.mapIndexed { index, component -> component.copy(mean = mean[index]) },
            covariance,
            blocks.flatMap { it.dependencyGroupIds }.distinct(),
            blocks.flatMap { it.provenanceNodeIds }.distinct(),
        )
        return LossyMixtureMomentResult(
            summary, coordination,
            listOf("EXPLICITLY_LOSSY_PREDICTIVE_MOMENT_SUMMARY", "SUMMARY_IS_NOT_A_RESOLVED_HYPOTHESIS", "BETWEEN_HYPOTHESIS_VARIANCE_INCLUDED", "ORIGINAL_HYPOTHESES_MUST_BE_RETAINED"),
        )
    }
}
