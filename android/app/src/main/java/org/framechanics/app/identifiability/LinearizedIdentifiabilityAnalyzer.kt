package org.framechanics.app.identifiability

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/** Scientific status vocabulary for a parameter or explicitly named combination. */
enum class ScientificIdentifiabilityStatus {
    DIRECTLY_OBSERVED,
    IDENTIFIABLE,
    WEAKLY_IDENTIFIABLE,
    MODEL_DEPENDENT,
    AUXILIARY_INFERENCE,
    NOT_IDENTIFIABLE,
    INSUFFICIENT_DATA,
}

enum class IdentifiabilityAnalysisStatus { VALID, INVALID_INPUT, NUMERICAL_FAILURE }

/** A local parameter scale makes the sensitivity problem dimensionless. */
data class LinearizedParameter(val parameterId: String, val localScale: Double)

/** Derivatives are in observation units per physical parameter unit. */
data class SensitivityObservation(
    val observationId: String,
    val standardDeviation: Double,
    val derivatives: List<Double>,
)

/** Components are in the dimensionless local parameter coordinates. */
data class DeclaredGaugeDirection(val gaugeId: String, val dimensionlessComponents: List<Double>)

/**
 * Coefficients define a local scalar target `sum(coefficients[i] * parameter[i])`.
 * [targetScale] expresses a scientifically meaningful change in target units.
 */
data class LinearizedTarget(
    val targetId: String,
    val coefficients: List<Double>,
    val targetScale: Double,
    /** Required to promote structural identifiability above WEAKLY_IDENTIFIABLE. */
    val maximumNormalizedStandardDeviation: Double? = null,
)

data class GaugeDiagnostic(
    val gaugeId: String,
    val normalizedPredictionResidual: Double,
    val supportedBySensitivityModel: Boolean,
)

data class NullDirection(
    val directionId: String,
    val dimensionlessComponents: List<Double>,
)

data class TargetIdentifiabilityResult(
    val targetId: String,
    val status: ScientificIdentifiabilityStatus,
    val normalizedNullProjection: Double,
    val normalizedStandardDeviation: Double?,
    val diagnostics: List<String>,
)

data class LinearizedIdentifiabilityResult(
    val analysisStatus: IdentifiabilityAnalysisStatus,
    val rank: Int,
    val nullity: Int,
    val singularValues: List<Double>,
    val numericalRankTolerance: Double?,
    val constrainedConditionNumber: Double?,
    val nullDirections: List<NullDirection>,
    val declaredGaugeDiagnostics: List<GaugeDiagnostic>,
    val undeclaredNullity: Int,
    val targets: List<TargetIdentifiabilityResult>,
    val diagnostics: List<String>,
    val methodId: String = METHOD_ID,
    val methodVersion: String = METHOD_VERSION,
) {
    companion object {
        const val METHOD_ID = "org.framechanics.identifiability.linearized_whitened_svd"
        const val METHOD_VERSION = "1.0.0"
    }
}

/**
 * Local continuous identifiability audit for small staged inverse problems.
 *
 * The analyzer whitens observations by declared standard deviations and scales parameter
 * increments before a dependency-free one-sided Jacobi SVD. It detects local continuous
 * null directions and whether requested linear combinations are invariant to them. It does
 * not establish global nonlinear identifiability or resolve discrete topology alternatives.
 */
class LinearizedIdentifiabilityAnalyzer {
    fun analyze(
        parameters: List<LinearizedParameter>,
        observations: List<SensitivityObservation>,
        targets: List<LinearizedTarget>,
        declaredGauges: List<DeclaredGaugeDirection> = emptyList(),
    ): LinearizedIdentifiabilityResult {
        val invalid = validate(parameters, observations, targets, declaredGauges)
        if (invalid.isNotEmpty()) return invalidResult(invalid)

        val parameterCount = parameters.size
        val whitened = Array(observations.size) { row ->
            DoubleArray(parameterCount) { column ->
                observations[row].derivatives[column] * parameters[column].localScale /
                    observations[row].standardDeviation
            }
        }
        val decomposition = oneSidedJacobi(whitened)
        if (!decomposition.converged || decomposition.singularValues.any { !it.isFinite() }) {
            return invalidResult(listOf("SVD_DID_NOT_CONVERGE_OR_RETURNED_NONFINITE_VALUES"), IdentifiabilityAnalysisStatus.NUMERICAL_FAILURE)
        }

        val singularValues = decomposition.singularValues
        val largest = singularValues.firstOrNull() ?: 0.0
        val rankTolerance = max(observations.size, parameterCount) * Math.ulp(1.0) * largest
        val rank = singularValues.count { it > rankTolerance }
        val nullity = parameterCount - rank
        val rightVectors = decomposition.rightSingularVectors
        val nullDirections = (rank until parameterCount).map { index ->
            NullDirection("null_${index - rank + 1}", canonicalDirection(column(rightVectors, index)).toList())
        }
        val smallestConstrained = singularValues.take(rank).lastOrNull()
        val condition = if (largest > 0.0 && smallestConstrained != null && smallestConstrained > 0.0) largest / smallestConstrained else null
        val relativeRankTolerance = if (largest > 0.0) rankTolerance / largest else 0.0

        val gaugeDiagnostics = declaredGauges.map { gauge ->
            val normalized = normalized(gauge.dimensionlessComponents.toDoubleArray())
            val predictionResidual = norm(multiply(whitened, normalized))
            val relativeResidual = if (largest > 0.0) predictionResidual / largest else predictionResidual
            GaugeDiagnostic(gauge.gaugeId, relativeResidual, relativeResidual <= relativeRankTolerance)
        }
        val supportedGaugeRank = independentDirectionCount(
            declaredGauges.zip(gaugeDiagnostics)
                .filter { it.second.supportedBySensitivityModel }
                .map { normalized(it.first.dimensionlessComponents.toDoubleArray()) },
        )
        val undeclaredNullity = (nullity - supportedGaugeRank).coerceAtLeast(0)
        val orthogonalityTolerance = sqrt(max(observations.size, parameterCount) * Math.ulp(1.0))
        val targetResults = targets.map { target ->
            analyzeTarget(target, parameters, singularValues, rightVectors, rank, orthogonalityTolerance)
        }
        val diagnostics = buildList {
            add("OBSERVATIONS_WHITENED_BY_DECLARED_STANDARD_DEVIATION")
            add("PARAMETERS_NONDIMENSIONALIZED_BY_DECLARED_LOCAL_SCALE")
            add("NUMERICAL_RANK_TOLERANCE_MAX_DIMENSION_TIMES_MACHINE_EPSILON_TIMES_LARGEST_SINGULAR_VALUE")
            add("LOCAL_LINEARIZED_CONTINUOUS_IDENTIFIABILITY_ONLY")
            if (nullity > 0) add("CONTINUOUS_NULL_SPACE_PRESENT")
            if (undeclaredNullity > 0) add("UNDECLARED_NULL_DIRECTIONS_PRESENT")
            if (gaugeDiagnostics.any { !it.supportedBySensitivityModel }) add("DECLARED_GAUGE_NOT_SUPPORTED_BY_SENSITIVITY_MODEL")
        }
        return LinearizedIdentifiabilityResult(
            IdentifiabilityAnalysisStatus.VALID,
            rank,
            nullity,
            singularValues.toList(),
            rankTolerance,
            condition,
            nullDirections,
            gaugeDiagnostics,
            undeclaredNullity,
            targetResults,
            diagnostics,
        )
    }

    private fun analyzeTarget(
        target: LinearizedTarget,
        parameters: List<LinearizedParameter>,
        singularValues: DoubleArray,
        rightVectors: Array<DoubleArray>,
        rank: Int,
        orthogonalityTolerance: Double,
    ): TargetIdentifiabilityResult {
        val gradient = DoubleArray(parameters.size) { index ->
            target.coefficients[index] * parameters[index].localScale / target.targetScale
        }
        val gradientNorm = norm(gradient)
        val nullProjectionSquared = (rank until parameters.size).sumOf { index ->
            val projection = dot(gradient, column(rightVectors, index))
            projection * projection
        }
        val normalizedNullProjection = sqrt(nullProjectionSquared) / gradientNorm
        if (normalizedNullProjection > orthogonalityTolerance) {
            return TargetIdentifiabilityResult(
                target.targetId,
                ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
                normalizedNullProjection,
                null,
                listOf("TARGET_CHANGES_ALONG_UNRESOLVED_CONTINUOUS_NULL_DIRECTION"),
            )
        }
        val variance = (0 until rank).sumOf { index ->
            val projection = dot(gradient, column(rightVectors, index))
            val singular = singularValues[index]
            (projection / singular) * (projection / singular)
        }
        val normalizedStandardDeviation = sqrt(variance)
        val maximum = target.maximumNormalizedStandardDeviation
        return when {
            maximum == null -> TargetIdentifiabilityResult(
                target.targetId,
                ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
                normalizedNullProjection,
                normalizedStandardDeviation,
                listOf("STRUCTURALLY_IDENTIFIABLE", "PRACTICAL_IDENTIFIABILITY_REQUIREMENT_NOT_DECLARED"),
            )
            normalizedStandardDeviation <= maximum -> TargetIdentifiabilityResult(
                target.targetId,
                ScientificIdentifiabilityStatus.IDENTIFIABLE,
                normalizedNullProjection,
                normalizedStandardDeviation,
                listOf("STRUCTURALLY_AND_PRACTICALLY_IDENTIFIABLE_WITHIN_DECLARED_REQUIREMENT"),
            )
            else -> TargetIdentifiabilityResult(
                target.targetId,
                ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
                normalizedNullProjection,
                normalizedStandardDeviation,
                listOf("STRUCTURALLY_IDENTIFIABLE", "DECLARED_PRACTICAL_UNCERTAINTY_REQUIREMENT_NOT_MET"),
            )
        }
    }

    private fun validate(
        parameters: List<LinearizedParameter>,
        observations: List<SensitivityObservation>,
        targets: List<LinearizedTarget>,
        gauges: List<DeclaredGaugeDirection>,
    ): List<String> = buildList {
        if (parameters.isEmpty()) add("NO_PARAMETERS")
        if (observations.isEmpty()) add("NO_OBSERVATIONS")
        if (targets.isEmpty()) add("NO_TARGETS")
        if (parameters.any { it.parameterId.isBlank() } || parameters.map { it.parameterId }.distinct().size != parameters.size) add("INVALID_OR_DUPLICATE_PARAMETER_ID")
        if (observations.any { it.observationId.isBlank() } || observations.map { it.observationId }.distinct().size != observations.size) add("INVALID_OR_DUPLICATE_OBSERVATION_ID")
        if (targets.any { it.targetId.isBlank() } || targets.map { it.targetId }.distinct().size != targets.size) add("INVALID_OR_DUPLICATE_TARGET_ID")
        if (gauges.any { it.gaugeId.isBlank() } || gauges.map { it.gaugeId }.distinct().size != gauges.size) add("INVALID_OR_DUPLICATE_GAUGE_ID")
        if (parameters.any { !it.localScale.isFinite() || it.localScale <= 0.0 }) add("INVALID_PARAMETER_SCALE")
        if (observations.any { !it.standardDeviation.isFinite() || it.standardDeviation <= 0.0 || it.derivatives.size != parameters.size || it.derivatives.any { value -> !value.isFinite() } }) add("INVALID_OBSERVATION_SENSITIVITY_OR_UNCERTAINTY")
        if (targets.any { !it.targetScale.isFinite() || it.targetScale <= 0.0 || it.coefficients.size != parameters.size || it.coefficients.any { value -> !value.isFinite() } || norm(it.coefficients.toDoubleArray()) == 0.0 }) add("INVALID_TARGET_DEFINITION")
        if (targets.any { it.maximumNormalizedStandardDeviation?.let { value -> !value.isFinite() || value <= 0.0 } == true }) add("INVALID_PRACTICAL_IDENTIFIABILITY_REQUIREMENT")
        if (gauges.any { it.dimensionlessComponents.size != parameters.size || it.dimensionlessComponents.any { value -> !value.isFinite() } || norm(it.dimensionlessComponents.toDoubleArray()) == 0.0 }) add("INVALID_GAUGE_DIRECTION")
    }

    private fun invalidResult(diagnostics: List<String>, status: IdentifiabilityAnalysisStatus = IdentifiabilityAnalysisStatus.INVALID_INPUT) =
        LinearizedIdentifiabilityResult(status, 0, 0, emptyList(), null, null, emptyList(), emptyList(), 0, emptyList(), diagnostics)
}

private data class JacobiSvd(val singularValues: DoubleArray, val rightSingularVectors: Array<DoubleArray>, val converged: Boolean)

/** Deterministic one-sided Jacobi SVD; intended for small parameter blocks. */
private fun oneSidedJacobi(input: Array<DoubleArray>): JacobiSvd {
    val rows = input.size
    val columns = input.first().size
    val matrix = Array(rows) { input[it].copyOf() }
    val right = Array(columns) { row -> DoubleArray(columns) { column -> if (row == column) 1.0 else 0.0 } }
    val relativeTolerance = max(rows, columns) * Math.ulp(1.0)
    val maximumSweeps = max(12, 8 * columns * columns)
    var converged = false
    repeat(maximumSweeps) {
        var changed = false
        for (p in 0 until columns - 1) for (q in p + 1 until columns) {
            var alpha = 0.0
            var beta = 0.0
            var gamma = 0.0
            for (row in 0 until rows) {
                alpha += matrix[row][p] * matrix[row][p]
                beta += matrix[row][q] * matrix[row][q]
                gamma += matrix[row][p] * matrix[row][q]
            }
            if (alpha == 0.0 || beta == 0.0 || abs(gamma) <= relativeTolerance * sqrt(alpha * beta)) continue
            val tau = (beta - alpha) / (2.0 * gamma)
            val tangent = if (tau >= 0.0) 1.0 / (tau + hypot(1.0, tau)) else -1.0 / (-tau + hypot(1.0, tau))
            val cosine = 1.0 / sqrt(1.0 + tangent * tangent)
            val sine = cosine * tangent
            for (row in 0 until rows) {
                val left = matrix[row][p]
                val rightValue = matrix[row][q]
                matrix[row][p] = cosine * left - sine * rightValue
                matrix[row][q] = sine * left + cosine * rightValue
            }
            for (row in 0 until columns) {
                val left = right[row][p]
                val rightValue = right[row][q]
                right[row][p] = cosine * left - sine * rightValue
                right[row][q] = sine * left + cosine * rightValue
            }
            changed = true
        }
        if (!changed) {
            converged = true
            return@repeat
        }
    }
    val unsorted = DoubleArray(columns) { column -> sqrt((0 until rows).sumOf { row -> matrix[row][column] * matrix[row][column] }) }
    val order = unsorted.indices.sortedByDescending { unsorted[it] }
    val singularValues = DoubleArray(columns) { unsorted[order[it]] }
    val sortedRight = Array(columns) { row -> DoubleArray(columns) { column -> right[row][order[column]] } }
    return JacobiSvd(singularValues, sortedRight, converged)
}

private fun multiply(matrix: Array<DoubleArray>, vector: DoubleArray) = DoubleArray(matrix.size) { row -> dot(matrix[row], vector) }
private fun column(matrix: Array<DoubleArray>, column: Int) = DoubleArray(matrix.size) { row -> matrix[row][column] }
private fun dot(left: DoubleArray, right: DoubleArray) = left.indices.sumOf { left[it] * right[it] }
private fun norm(vector: DoubleArray) = sqrt(dot(vector, vector))
private fun normalized(vector: DoubleArray): DoubleArray { val length = norm(vector); return DoubleArray(vector.size) { vector[it] / length } }
private fun canonicalDirection(vector: DoubleArray): DoubleArray {
    val first = vector.firstOrNull { abs(it) > sqrt(Math.ulp(1.0)) } ?: return vector
    return if (first < 0.0) DoubleArray(vector.size) { -vector[it] } else vector
}
private fun independentDirectionCount(vectors: List<DoubleArray>): Int {
    val basis = mutableListOf<DoubleArray>()
    val tolerance = sqrt(Math.ulp(1.0))
    vectors.forEach { candidate ->
        val residual = candidate.copyOf()
        basis.forEach { existing ->
            val projection = dot(residual, existing)
            residual.indices.forEach { index -> residual[index] -= projection * existing[index] }
        }
        val length = norm(residual)
        if (length > tolerance) basis += DoubleArray(residual.size) { residual[it] / length }
    }
    return basis.size
}
