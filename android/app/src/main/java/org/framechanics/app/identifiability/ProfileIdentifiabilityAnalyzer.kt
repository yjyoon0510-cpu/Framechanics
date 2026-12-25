package org.framechanics.app.identifiability

/** A profile evaluation conditional on one explicit discrete topology/model regime. */
data class ProfileEvaluation(
    val objectiveValue: Double?,
    val regimeId: String,
    val refusalReason: String? = null,
)

fun interface ScalarProfileObjective {
    fun evaluate(targetValue: Double): ProfileEvaluation
}

data class ProfileIdentifiabilityConfiguration(
    /** Ordered physical target values selected before observing the profile result. */
    val targetGrid: List<Double>,
    /** Explicit accepted increase from the finite profile minimum; interpretation is caller-declared. */
    val maximumObjectiveIncrease: Double,
    val discreteTopologyId: String,
)

enum class ProfileIdentifiabilityStatus {
    BOUNDED_WITHIN_PROFILE_GRID_ONLY,
    UNBOUNDED_WITHIN_PROFILE_GRID,
    DISCONNECTED_OR_MULTIMODAL_ACCEPTED_SET,
    NONSMOOTH_OR_MODE_DEPENDENT,
    INSUFFICIENT_PROFILE_SUPPORT,
    INVALID_INPUT,
}

data class ProfileInterval(val minimumTargetValue: Double, val maximumTargetValue: Double)

data class ProfileIdentifiabilityResult(
    val status: ProfileIdentifiabilityStatus,
    val conditionalTopologyId: String?,
    val minimumObjectiveValue: Double?,
    val acceptedIntervals: List<ProfileInterval>,
    val evaluatedTargetValues: List<Double>,
    val refusedTargetValues: List<Double>,
    val diagnostics: List<String>,
    val methodId: String = "org.framechanics.identifiability.scalar_profile_grid_audit",
    val methodVersion: String = "1.0.0",
)

/**
 * Conservative profile-grid audit for cases where local rank is not enough.
 * A finite grid boundary is never treated as evidence that the target is bounded globally.
 */
class ProfileIdentifiabilityAnalyzer {
    fun analyze(configuration: ProfileIdentifiabilityConfiguration, objective: ScalarProfileObjective): ProfileIdentifiabilityResult {
        val grid = configuration.targetGrid
        if (grid.size < 3 || grid.any { !it.isFinite() } || grid.zipWithNext().any { (left, right) -> right <= left } ||
            !configuration.maximumObjectiveIncrease.isFinite() || configuration.maximumObjectiveIncrease < 0.0 || configuration.discreteTopologyId.isBlank()
        ) return invalid("INVALID_PROFILE_GRID_REQUIREMENT_OR_TOPOLOGY")

        val evaluations = grid.map { target -> target to objective.evaluate(target) }
        val valid = evaluations.filter { (_, evaluation) -> evaluation.objectiveValue?.isFinite() == true && evaluation.refusalReason == null }
        if (valid.isEmpty()) return ProfileIdentifiabilityResult(
            ProfileIdentifiabilityStatus.INSUFFICIENT_PROFILE_SUPPORT, configuration.discreteTopologyId, null, emptyList(), emptyList(), grid,
            listOf("NO_FINITE_PROFILE_EVALUATIONS", "PARAMETER_BOUNDS_AND_OPTIMIZER_STATUS_ARE_NOT_IDENTIFIABILITY_EVIDENCE"),
        )
        val minimum = valid.minOf { requireNotNull(it.second.objectiveValue) }
        val acceptedIndices = evaluations.indices.filter { index ->
            evaluations[index].second.let { it.refusalReason == null && it.objectiveValue?.let { value -> value - minimum <= configuration.maximumObjectiveIncrease } == true }
        }
        if (acceptedIndices.isEmpty()) return ProfileIdentifiabilityResult(
            ProfileIdentifiabilityStatus.INSUFFICIENT_PROFILE_SUPPORT, configuration.discreteTopologyId, minimum, emptyList(), valid.map { it.first }, evaluations.filter { it !in valid }.map { it.first },
            listOf("NO_TARGET_VALUE_MEETS_DECLARED_PROFILE_REQUIREMENT", "PARAMETER_BOUNDS_AND_OPTIMIZER_STATUS_ARE_NOT_IDENTIFIABILITY_EVIDENCE"),
        )
        val components = contiguousComponents(acceptedIndices)
        val intervals = components.map { indices -> ProfileInterval(grid[indices.first()], grid[indices.last()]) }
        val acceptedRegimes = acceptedIndices.map { evaluations[it].second.regimeId }.distinct()
        val touchesGridBoundary = acceptedIndices.first() == 0 || acceptedIndices.last() == grid.lastIndex
        val touchesUnresolvedBoundary = acceptedIndices.any { index ->
            (index > 0 && evaluations[index - 1].second.refusalReason != null) ||
                (index < grid.lastIndex && evaluations[index + 1].second.refusalReason != null)
        }
        val status = when {
            acceptedRegimes.size > 1 -> ProfileIdentifiabilityStatus.NONSMOOTH_OR_MODE_DEPENDENT
            components.size > 1 -> ProfileIdentifiabilityStatus.DISCONNECTED_OR_MULTIMODAL_ACCEPTED_SET
            touchesGridBoundary || touchesUnresolvedBoundary -> ProfileIdentifiabilityStatus.UNBOUNDED_WITHIN_PROFILE_GRID
            else -> ProfileIdentifiabilityStatus.BOUNDED_WITHIN_PROFILE_GRID_ONLY
        }
        val diagnostics = buildList {
            add("PROFILE_CONDITIONAL_ON_DISCRETE_TOPOLOGY_${configuration.discreteTopologyId}")
            add("PARAMETER_BOUNDS_AND_OPTIMIZER_STATUS_ARE_NOT_IDENTIFIABILITY_EVIDENCE")
            add("FINITE_GRID_CANNOT_PROVE_GLOBAL_IDENTIFIABILITY")
            if (touchesGridBoundary) add("ACCEPTED_SET_REACHES_DECLARED_PROFILE_GRID_BOUNDARY")
            if (touchesUnresolvedBoundary) add("ACCEPTED_SET_REACHES_UNRESOLVED_DOMAIN_OR_SOLVER_BOUNDARY")
            if (components.size > 1) add("ACCEPTED_PROFILE_SET_HAS_DISCONNECTED_COMPONENTS")
            if (acceptedRegimes.size > 1) add("ACCEPTED_PROFILE_SET_CROSSES_MODEL_REGIMES")
            if (evaluations.size != valid.size) add("PROFILE_HAS_DOMAIN_OR_SOLVER_REFUSALS")
        }
        return ProfileIdentifiabilityResult(status, configuration.discreteTopologyId, minimum, intervals, valid.map { it.first }, evaluations.filter { it !in valid }.map { it.first }, diagnostics)
    }

    private fun contiguousComponents(indices: List<Int>): List<List<Int>> {
        val result = mutableListOf<MutableList<Int>>()
        indices.forEach { index ->
            if (result.isEmpty() || result.last().last() + 1 != index) result += mutableListOf(index) else result.last() += index
        }
        return result
    }

    private fun invalid(reason: String) = ProfileIdentifiabilityResult(ProfileIdentifiabilityStatus.INVALID_INPUT, null, null, emptyList(), emptyList(), emptyList(), listOf(reason))
}
