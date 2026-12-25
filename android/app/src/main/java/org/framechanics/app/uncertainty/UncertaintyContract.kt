package org.framechanics.app.uncertainty

import kotlin.math.abs
import kotlin.math.max

data class UncertaintyScope(
    val sessionId: String,
    val bodyIds: List<String>,
    val eventIds: List<String>,
    val coordinateFrameId: String?,
    val clockDomainId: String?,
)

data class UncertainComponent(
    val componentId: String,
    val mean: Double,
    val unit: String,
    /** Positive scale used only for dimensionless numerical diagnostics. */
    val numericalScale: Double,
    val scope: UncertaintyScope,
)

/**
 * One joint continuous block. Covariance `[i,j]` has units
 * `components[i].unit * components[j].unit`; it is never treated as independent rows.
 */
data class CorrelatedUncertaintyBlock(
    val blockId: String,
    val components: List<UncertainComponent>,
    val covariance: List<List<Double>>,
    val dependencyGroupIds: List<String>,
    val provenanceNodeIds: List<String>,
)

enum class DiscreteWeightSemantics { CALIBRATED_PROBABILITY, RELATIVE_SCORE_NOT_PROBABILITY }

data class DiscreteUncertaintyAlternative(
    val alternativeId: String,
    val weight: Double,
    val continuousBlock: CorrelatedUncertaintyBlock?,
    val assumptions: List<String>,
)

/** Discrete alternatives remain a mixture; no between-alternative covariance is fabricated. */
data class DiscreteUncertaintyMixture(
    val mixtureId: String,
    val alternatives: List<DiscreteUncertaintyAlternative>,
    val weightSemantics: DiscreteWeightSemantics,
)

enum class UncertaintyContractStatus { VALID, INVALID }

data class UncertaintyContractValidation(
    val status: UncertaintyContractStatus,
    val diagnostics: List<String>,
)

object UncertaintyContractValidator {
    fun validate(block: CorrelatedUncertaintyBlock): UncertaintyContractValidation {
        val diagnostics = mutableListOf<String>()
        val count = block.components.size
        if (block.blockId.isBlank()) diagnostics += "UNCERTAINTY_BLOCK_ID_MISSING"
        if (count == 0) diagnostics += "UNCERTAINTY_COMPONENTS_EMPTY"
        if (block.components.any { it.componentId.isBlank() } || block.components.map { it.componentId }.distinct().size != count) diagnostics += "INVALID_OR_DUPLICATE_UNCERTAINTY_COMPONENT_ID"
        if (block.components.any { !it.mean.isFinite() || it.unit.isBlank() || !it.numericalScale.isFinite() || it.numericalScale <= 0.0 }) diagnostics += "INVALID_UNCERTAIN_COMPONENT_VALUE_UNIT_OR_SCALE"
        if (block.components.any { it.scope.sessionId.isBlank() || it.scope.bodyIds.any(String::isBlank) || it.scope.eventIds.any(String::isBlank) }) diagnostics += "INVALID_UNCERTAINTY_SCOPE"
        if (block.components.map { it.scope.sessionId }.distinct().size > 1) diagnostics += "CROSS_SESSION_COVARIANCE_NOT_ADMISSIBLE"
        if (block.covariance.size != count || block.covariance.any { it.size != count }) diagnostics += "COVARIANCE_DIMENSION_MISMATCH"
        if (block.covariance.any { row -> row.any { !it.isFinite() } }) diagnostics += "COVARIANCE_NONFINITE"
        if (block.dependencyGroupIds.any(String::isBlank) || block.dependencyGroupIds.distinct().size != block.dependencyGroupIds.size) diagnostics += "INVALID_OR_DUPLICATE_DEPENDENCY_GROUP"
        if (block.provenanceNodeIds.isEmpty() || block.provenanceNodeIds.any(String::isBlank)) diagnostics += "COVARIANCE_PROVENANCE_MISSING"
        if (diagnostics.isEmpty()) {
            val matrix = block.covariance.map(List<Double>::toDoubleArray).toTypedArray()
            val scale = matrix.maxOfOrNull { row -> row.maxOfOrNull(::abs) ?: 0.0 } ?: 0.0
            val symmetryTolerance = max(1.0, scale) * max(1, count) * Math.ulp(1.0)
            if ((0 until count).any { row -> (0 until count).any { column -> abs(matrix[row][column] - matrix[column][row]) > symmetryTolerance } }) diagnostics += "COVARIANCE_NOT_SYMMETRIC"
            if ((0 until count).any { matrix[it][it] < -symmetryTolerance }) diagnostics += "COVARIANCE_NEGATIVE_VARIANCE"
            if (diagnostics.isEmpty() && symmetricEigen(matrix).values.any { it < -symmetryTolerance }) diagnostics += "COVARIANCE_NOT_POSITIVE_SEMIDEFINITE"
        }
        return UncertaintyContractValidation(if (diagnostics.isEmpty()) UncertaintyContractStatus.VALID else UncertaintyContractStatus.INVALID, diagnostics)
    }

    fun validate(mixture: DiscreteUncertaintyMixture): UncertaintyContractValidation {
        val diagnostics = mutableListOf<String>()
        if (mixture.mixtureId.isBlank() || mixture.alternatives.isEmpty()) diagnostics += "INVALID_OR_EMPTY_DISCRETE_MIXTURE"
        if (mixture.alternatives.any { it.alternativeId.isBlank() } || mixture.alternatives.map { it.alternativeId }.distinct().size != mixture.alternatives.size) diagnostics += "INVALID_OR_DUPLICATE_DISCRETE_ALTERNATIVE"
        if (mixture.alternatives.any { !it.weight.isFinite() || it.weight < 0.0 }) diagnostics += "INVALID_DISCRETE_WEIGHT"
        if (mixture.weightSemantics == DiscreteWeightSemantics.CALIBRATED_PROBABILITY) {
            val sum = mixture.alternatives.sumOf { it.weight }
            if (abs(sum - 1.0) > mixture.alternatives.size * Math.ulp(1.0) * 8.0) diagnostics += "CALIBRATED_PROBABILITIES_DO_NOT_SUM_TO_ONE"
        }
        mixture.alternatives.mapNotNull { it.continuousBlock }.forEach { block -> diagnostics += validate(block).diagnostics }
        return UncertaintyContractValidation(if (diagnostics.isEmpty()) UncertaintyContractStatus.VALID else UncertaintyContractStatus.INVALID, diagnostics.distinct())
    }

    /** Combining blocks as independent is forbidden when scope or dependency evidence overlaps. */
    fun auditIndependentCombination(blocks: List<CorrelatedUncertaintyBlock>): UncertaintyContractValidation {
        val diagnostics = blocks.flatMap { validate(it).diagnostics }.toMutableList()
        val componentIds = blocks.flatMap { it.components.map(UncertainComponent::componentId) }
        if (componentIds.distinct().size != componentIds.size) diagnostics += "DUPLICATE_COMPONENT_WOULD_DOUBLE_COUNT_EVIDENCE"
        for (left in blocks.indices) for (right in left + 1 until blocks.size) {
            if (blocks[left].dependencyGroupIds.intersect(blocks[right].dependencyGroupIds.toSet()).isNotEmpty()) diagnostics += "SHARED_DEPENDENCY_PREVENTS_INDEPENDENT_COMBINATION"
            if (blocks[left].provenanceNodeIds.intersect(blocks[right].provenanceNodeIds.toSet()).isNotEmpty()) diagnostics += "SHARED_PROVENANCE_PREVENTS_INDEPENDENT_COMBINATION"
        }
        return UncertaintyContractValidation(if (diagnostics.isEmpty()) UncertaintyContractStatus.VALID else UncertaintyContractStatus.INVALID, diagnostics.distinct())
    }
}

internal data class SymmetricEigen(val values: DoubleArray, val vectors: Array<DoubleArray>, val converged: Boolean)

/** Symmetric Jacobi decomposition for small covariance blocks. */
internal fun symmetricEigen(input: Array<DoubleArray>): SymmetricEigen {
    val size = input.size
    if (size == 0) return SymmetricEigen(DoubleArray(0), emptyArray(), true)
    val matrix = Array(size) { input[it].copyOf() }
    val vectors = Array(size) { row -> DoubleArray(size) { column -> if (row == column) 1.0 else 0.0 } }
    val scale = matrix.maxOf { row -> row.maxOf(::abs) }.coerceAtLeast(1.0)
    val tolerance = size * Math.ulp(1.0) * scale
    val maximumRotations = max(16, 16 * size * size * size)
    var converged = false
    for (rotation in 0 until maximumRotations) {
        var p = 0
        var q = 0
        var largest = 0.0
        for (row in 0 until size - 1) for (column in row + 1 until size) {
            if (abs(matrix[row][column]) > largest) { largest = abs(matrix[row][column]); p = row; q = column }
        }
        if (largest <= tolerance) {
            converged = true
            break
        }
        val angle = 0.5 * kotlin.math.atan2(2.0 * matrix[p][q], matrix[q][q] - matrix[p][p])
        val cosine = kotlin.math.cos(angle)
        val sine = kotlin.math.sin(angle)
        for (index in 0 until size) if (index != p && index != q) {
            val left = matrix[index][p]
            val right = matrix[index][q]
            matrix[index][p] = cosine * left - sine * right
            matrix[p][index] = matrix[index][p]
            matrix[index][q] = sine * left + cosine * right
            matrix[q][index] = matrix[index][q]
        }
        val pp = matrix[p][p]
        val qq = matrix[q][q]
        val pq = matrix[p][q]
        matrix[p][p] = cosine * cosine * pp - 2.0 * sine * cosine * pq + sine * sine * qq
        matrix[q][q] = sine * sine * pp + 2.0 * sine * cosine * pq + cosine * cosine * qq
        matrix[p][q] = 0.0
        matrix[q][p] = 0.0
        for (index in 0 until size) {
            val left = vectors[index][p]
            val right = vectors[index][q]
            vectors[index][p] = cosine * left - sine * right
            vectors[index][q] = sine * left + cosine * right
        }
    }
    val order = (0 until size).sortedByDescending { matrix[it][it] }
    return SymmetricEigen(DoubleArray(size) { matrix[order[it]][order[it]] }, Array(size) { row -> DoubleArray(size) { column -> vectors[row][order[column]] } }, converged)
}
