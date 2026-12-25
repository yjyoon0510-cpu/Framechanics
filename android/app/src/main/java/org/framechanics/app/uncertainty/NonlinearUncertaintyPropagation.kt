package org.framechanics.app.uncertainty

import java.util.Random
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

interface NonlinearForwardModel {
    val modelId: String
    val modelVersion: String
    val outputIds: List<String>
    val outputUnits: List<String>
    val outputScales: List<Double>
    fun evaluate(input: DoubleArray): DoubleArray
    fun analyticJacobian(input: DoubleArray): Array<DoubleArray>?
    fun domainStatus(input: DoubleArray): String?
}

data class LinearityAuditConfiguration(
    val maximumNormalizedRemainder: Double,
    val maximumNormalizedSlopeAsymmetry: Double,
)

enum class LinearityAuditStatus { ADEQUATE, INADEQUATE, INVALID_INPUT, NOT_EVALUATED }

data class LocalLinearityAudit(
    val status: LinearityAuditStatus,
    val maximumNormalizedRemainder: Double?,
    val maximumNormalizedSlopeAsymmetry: Double?,
    val halfToFullRemainderRatios: List<Double>,
    val diagnostics: List<String>,
)

enum class PropagationMethod { LINEAR_COVARIANCE, SPHERICAL_RADIAL_CUBATURE, SEEDED_MONTE_CARLO, REFUSED }

data class ContinuousPropagationResult(
    val method: PropagationMethod,
    val outputIds: List<String>,
    val outputUnits: List<String>,
    val mean: List<Double>?,
    val covariance: List<List<Double>>?,
    val quantiles: Map<Double, List<Double>>,
    val sampleCount: Int?,
    val seed: Long?,
    val diagnostics: List<String>,
)

object LocalLinearityAuditor {
    fun audit(block: CorrelatedUncertaintyBlock, model: NonlinearForwardModel, configuration: LinearityAuditConfiguration?): LocalLinearityAudit {
        val contract = UncertaintyContractValidator.validate(block)
        if (contract.status != UncertaintyContractStatus.VALID) return LocalLinearityAudit(LinearityAuditStatus.INVALID_INPUT, null, null, emptyList(), contract.diagnostics)
        if (configuration == null) return LocalLinearityAudit(LinearityAuditStatus.NOT_EVALUATED, null, null, emptyList(), listOf("LINEARITY_ACCEPTANCE_REQUIREMENT_NOT_DECLARED"))
        if (!configuration.maximumNormalizedRemainder.isFinite() || configuration.maximumNormalizedRemainder <= 0.0 ||
            !configuration.maximumNormalizedSlopeAsymmetry.isFinite() || configuration.maximumNormalizedSlopeAsymmetry <= 0.0) {
            return LocalLinearityAudit(LinearityAuditStatus.INVALID_INPUT, null, null, emptyList(), listOf("INVALID_LINEARITY_ACCEPTANCE_REQUIREMENT"))
        }
        val mean = block.components.map(UncertainComponent::mean).toDoubleArray()
        val base = safeEvaluate(model, mean) ?: return LocalLinearityAudit(LinearityAuditStatus.INVALID_INPUT, null, null, emptyList(), listOf("FORWARD_MODEL_INVALID_AT_MEAN"))
        if (base.size != model.outputIds.size || model.outputUnits.size != base.size || model.outputScales.size != base.size || model.outputScales.any { !it.isFinite() || it <= 0.0 }) {
            return LocalLinearityAudit(LinearityAuditStatus.INVALID_INPUT, null, null, emptyList(), listOf("INVALID_FORWARD_MODEL_OUTPUT_CONTRACT"))
        }
        val jacobian = model.analyticJacobian(mean) ?: return LocalLinearityAudit(LinearityAuditStatus.NOT_EVALUATED, null, null, emptyList(), listOf("ANALYTIC_JACOBIAN_REQUIRED_FOR_LINEARITY_AUDIT"))
        if (jacobian.size != base.size || jacobian.any { it.size != mean.size || it.any { value -> !value.isFinite() } }) return LocalLinearityAudit(LinearityAuditStatus.INVALID_INPUT, null, null, emptyList(), listOf("INVALID_ANALYTIC_JACOBIAN"))
        val directions = covarianceSquareRoot(block.covariance)
        val remainders = mutableListOf<Double>()
        val asymmetries = mutableListOf<Double>()
        val scaleRatios = mutableListOf<Double>()
        val diagnostics = mutableListOf<String>()
        directions.forEachIndexed { index, fullDirection ->
            if (norm(fullDirection) == 0.0) return@forEachIndexed
            val full = auditDirection(model, mean, base, jacobian, fullDirection)
            val half = auditDirection(model, mean, base, jacobian, DoubleArray(fullDirection.size) { fullDirection[it] * 0.5 })
            if (full.domainFailure || half.domainFailure) { diagnostics += "BOUNDARY_OR_DOMAIN_CROSSED_DIRECTION_$index"; return@forEachIndexed }
            if (full.invalid || half.invalid) { diagnostics += "NONFINITE_FORWARD_MODEL_PERTURBATION_DIRECTION_$index"; return@forEachIndexed }
            remainders += full.remainder
            asymmetries += full.slopeAsymmetry
            if (full.remainder > 0.0) scaleRatios += half.remainder / full.remainder
        }
        if (diagnostics.isNotEmpty()) return LocalLinearityAudit(LinearityAuditStatus.INADEQUATE, remainders.maxOrNull(), asymmetries.maxOrNull(), scaleRatios, diagnostics + "BOUNDED_OR_PROFILE_METHOD_REQUIRED")
        val maximumRemainder = remainders.maxOrNull() ?: 0.0
        val maximumAsymmetry = asymmetries.maxOrNull() ?: 0.0
        val adequate = maximumRemainder <= configuration.maximumNormalizedRemainder && maximumAsymmetry <= configuration.maximumNormalizedSlopeAsymmetry
        return LocalLinearityAudit(
            if (adequate) LinearityAuditStatus.ADEQUATE else LinearityAuditStatus.INADEQUATE,
            maximumRemainder,
            maximumAsymmetry,
            scaleRatios,
            listOf("PERTURBATIONS_FOLLOW_COVARIANCE_PRINCIPAL_DIRECTIONS", "FULL_AND_HALF_STANDARD_DEVIATION_SCALES_AUDITED") +
                if (adequate) listOf("LINEARIZATION_WITHIN_DECLARED_REQUIREMENT") else listOf("LINEARIZATION_EXCEEDS_DECLARED_REQUIREMENT"),
        )
    }

    private data class DirectionAudit(val remainder: Double, val slopeAsymmetry: Double, val domainFailure: Boolean, val invalid: Boolean)
    private fun auditDirection(model: NonlinearForwardModel, mean: DoubleArray, base: DoubleArray, jacobian: Array<DoubleArray>, direction: DoubleArray): DirectionAudit {
        val plus = DoubleArray(mean.size) { mean[it] + direction[it] }
        val minus = DoubleArray(mean.size) { mean[it] - direction[it] }
        if (model.domainStatus(plus) != null || model.domainStatus(minus) != null) return DirectionAudit(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, true, false)
        val forward = safeEvaluate(model, plus) ?: return DirectionAudit(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, false, true)
        val backward = safeEvaluate(model, minus) ?: return DirectionAudit(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, false, true)
        val linear = multiply(jacobian, direction)
        val forwardRemainder = normalizedNorm(DoubleArray(base.size) { forward[it] - base[it] - linear[it] }, model.outputScales)
        val backwardRemainder = normalizedNorm(DoubleArray(base.size) { backward[it] - base[it] + linear[it] }, model.outputScales)
        val reference = max(normalizedNorm(linear, model.outputScales), sqrt(Math.ulp(1.0)))
        val slopeAsymmetry = normalizedNorm(DoubleArray(base.size) { (forward[it] - base[it]) - (base[it] - backward[it]) }, model.outputScales) / reference
        return DirectionAudit(max(forwardRemainder, backwardRemainder) / reference, slopeAsymmetry, false, false)
    }
}

object NonlinearUncertaintyPropagator {
    fun automatic(block: CorrelatedUncertaintyBlock, model: NonlinearForwardModel, audit: LocalLinearityAudit): ContinuousPropagationResult = when (audit.status) {
        LinearityAuditStatus.ADEQUATE -> linear(block, model, audit)
        LinearityAuditStatus.INADEQUATE -> if (audit.diagnostics.any { it.startsWith("BOUNDARY_OR_DOMAIN_CROSSED") }) refusal(model, audit.diagnostics + "CUBATURE_NOT_USED_ACROSS_BOUNDARY") else cubature(block, model, audit)
        LinearityAuditStatus.NOT_EVALUATED -> refusal(model, audit.diagnostics + "PROPAGATION_METHOD_NOT_SELECTED_WITHOUT_LINEARITY_AUDIT")
        LinearityAuditStatus.INVALID_INPUT -> refusal(model, audit.diagnostics)
    }

    fun linear(block: CorrelatedUncertaintyBlock, model: NonlinearForwardModel, audit: LocalLinearityAudit): ContinuousPropagationResult {
        if (audit.status != LinearityAuditStatus.ADEQUATE) return refusal(model, listOf("LINEAR_PROPAGATION_REFUSED_AUDIT_NOT_ADEQUATE"))
        val mean = block.components.map(UncertainComponent::mean).toDoubleArray()
        val output = safeEvaluate(model, mean) ?: return refusal(model, listOf("FORWARD_MODEL_INVALID_AT_MEAN"))
        val jacobian = model.analyticJacobian(mean) ?: return refusal(model, listOf("LINEAR_PROPAGATION_REQUIRES_ANALYTIC_JACOBIAN"))
        val covariance = multiply(jacobian, block.covariance.map(List<Double>::toDoubleArray).toTypedArray(), transpose(jacobian))
        return result(PropagationMethod.LINEAR_COVARIANCE, model, output, covariance, diagnostics = audit.diagnostics + "FIRST_ORDER_COVARIANCE_PROPAGATION")
    }

    fun cubature(block: CorrelatedUncertaintyBlock, model: NonlinearForwardModel, audit: LocalLinearityAudit): ContinuousPropagationResult {
        if (audit.status != LinearityAuditStatus.INADEQUATE) return refusal(model, listOf("CUBATURE_RESERVED_FOR_SMOOTH_NONLINEAR_AUDIT_FAILURE"))
        val mean = block.components.map(UncertainComponent::mean).toDoubleArray()
        val directions = covarianceSquareRoot(block.covariance)
        val dimension = mean.size
        val points = mutableListOf<DoubleArray>()
        directions.forEach { direction ->
            points += DoubleArray(dimension) { mean[it] + sqrt(dimension.toDouble()) * direction[it] }
            points += DoubleArray(dimension) { mean[it] - sqrt(dimension.toDouble()) * direction[it] }
        }
        if (points.any { model.domainStatus(it) != null }) return refusal(model, audit.diagnostics + "CUBATURE_POINT_CROSSES_MODEL_BOUNDARY")
        val outputs = points.map { safeEvaluate(model, it) ?: return refusal(model, audit.diagnostics + "CUBATURE_FORWARD_MODEL_INVALID") }
        val outputMean = DoubleArray(model.outputIds.size) { column -> outputs.sumOf { it[column] } / outputs.size }
        val covariance = sampleCovariance(outputs, outputMean, population = true)
        return result(PropagationMethod.SPHERICAL_RADIAL_CUBATURE, model, outputMean, covariance, diagnostics = audit.diagnostics + "EQUAL_WEIGHT_SPHERICAL_RADIAL_CUBATURE")
    }

    fun seededMonteCarlo(
        block: CorrelatedUncertaintyBlock,
        model: NonlinearForwardModel,
        sampleCount: Int,
        seed: Long,
        quantileProbabilities: List<Double> = listOf(0.025, 0.5, 0.975),
    ): ContinuousPropagationResult {
        val contract = UncertaintyContractValidator.validate(block)
        if (contract.status != UncertaintyContractStatus.VALID || sampleCount < 2 || quantileProbabilities.any { !it.isFinite() || it < 0.0 || it > 1.0 }) return refusal(model, contract.diagnostics + "INVALID_MONTE_CARLO_CONFIGURATION")
        val mean = block.components.map(UncertainComponent::mean).toDoubleArray()
        val directions = covarianceSquareRoot(block.covariance)
        val random = Random(seed)
        val outputs = ArrayList<DoubleArray>(sampleCount)
        var rejected = 0
        repeat(sampleCount) {
            val standard = gaussianVector(mean.size, random)
            val input = mean.copyOf()
            directions.forEachIndexed { column, direction -> input.indices.forEach { row -> input[row] += direction[row] * standard[column] } }
            if (model.domainStatus(input) != null) rejected++ else safeEvaluate(model, input)?.let(outputs::add) ?: run { rejected++ }
        }
        if (outputs.size < 2 || rejected > 0) return refusal(model, listOf("MONTE_CARLO_DOMAIN_OR_NONFINITE_REJECTIONS_$rejected", "BOUNDED_OR_TRUNCATED_MODEL_REQUIRED"))
        val outputMean = DoubleArray(model.outputIds.size) { column -> outputs.sumOf { it[column] } / outputs.size }
        val covariance = sampleCovariance(outputs, outputMean, population = false)
        val quantiles = quantileProbabilities.associateWith { probability ->
            (model.outputIds.indices).map { column -> empiricalQuantile(outputs.map { it[column] }.sorted(), probability) }
        }
        return ContinuousPropagationResult(PropagationMethod.SEEDED_MONTE_CARLO, model.outputIds, model.outputUnits, outputMean.toList(), covariance.map(DoubleArray::toList), quantiles, sampleCount, seed,
            listOf("SEEDED_GAUSSIAN_MONTE_CARLO", "EMPIRICAL_QUANTILES_NOT_COVERAGE_CLAIM"))
    }

    fun preserveDiscreteMixture(mixture: DiscreteUncertaintyMixture, model: NonlinearForwardModel): ContinuousPropagationResult {
        val validation = UncertaintyContractValidator.validate(mixture)
        return refusal(model, validation.diagnostics + if (validation.status == UncertaintyContractStatus.VALID) listOf("DISCRETE_ALTERNATIVES_MUST_BE_PROPAGATED_AND_REPORTED_SEPARATELY") else emptyList())
    }

    private fun result(method: PropagationMethod, model: NonlinearForwardModel, mean: DoubleArray, covariance: Array<DoubleArray>, diagnostics: List<String>) =
        ContinuousPropagationResult(method, model.outputIds, model.outputUnits, mean.toList(), covariance.map(DoubleArray::toList), emptyMap(), null, null, diagnostics)
    private fun refusal(model: NonlinearForwardModel, diagnostics: List<String>) = ContinuousPropagationResult(PropagationMethod.REFUSED, model.outputIds, model.outputUnits, null, null, emptyMap(), null, null, diagnostics)
}

private fun safeEvaluate(model: NonlinearForwardModel, input: DoubleArray): DoubleArray? = try {
    if (model.domainStatus(input) != null) null else model.evaluate(input).takeIf { output -> output.size == model.outputIds.size && output.all(Double::isFinite) }
} catch (_: RuntimeException) { null }

private fun covarianceSquareRoot(covariance: List<List<Double>>): List<DoubleArray> {
    val eigen = symmetricEigen(covariance.map(List<Double>::toDoubleArray).toTypedArray())
    require(eigen.converged) { "COVARIANCE_EIGEN_DECOMPOSITION_DID_NOT_CONVERGE" }
    return eigen.values.indices.map { column ->
        val scale = sqrt(eigen.values[column].coerceAtLeast(0.0))
        DoubleArray(eigen.vectors.size) { row -> eigen.vectors[row][column] * scale }
    }
}

private fun multiply(matrix: Array<DoubleArray>, vector: DoubleArray) = DoubleArray(matrix.size) { row -> matrix[row].indices.sumOf { column -> matrix[row][column] * vector[column] } }
private fun multiply(left: Array<DoubleArray>, middle: Array<DoubleArray>, right: Array<DoubleArray>): Array<DoubleArray> {
    val first = Array(left.size) { row -> DoubleArray(middle[0].size) { column -> middle.indices.sumOf { index -> left[row][index] * middle[index][column] } } }
    return Array(first.size) { row -> DoubleArray(right[0].size) { column -> right.indices.sumOf { index -> first[row][index] * right[index][column] } } }
}
private fun transpose(matrix: Array<DoubleArray>) = Array(matrix[0].size) { row -> DoubleArray(matrix.size) { column -> matrix[column][row] } }
private fun norm(vector: DoubleArray) = sqrt(vector.sumOf { it * it })
private fun normalizedNorm(vector: DoubleArray, scales: List<Double>) = sqrt(vector.indices.sumOf { (vector[it] / scales[it]) * (vector[it] / scales[it]) })
private fun sampleCovariance(outputs: List<DoubleArray>, mean: DoubleArray, population: Boolean): Array<DoubleArray> {
    val denominator = if (population) outputs.size.toDouble() else (outputs.size - 1).toDouble()
    return Array(mean.size) { row -> DoubleArray(mean.size) { column -> outputs.sumOf { (it[row] - mean[row]) * (it[column] - mean[column]) } / denominator } }
}
private fun gaussianVector(size: Int, random: Random): DoubleArray {
    val result = DoubleArray(size)
    var index = 0
    while (index < size) {
        val radius = sqrt(-2.0 * ln(random.nextDouble().coerceAtLeast(Double.MIN_VALUE)))
        val angle = 2.0 * Math.PI * random.nextDouble()
        result[index++] = radius * kotlin.math.cos(angle)
        if (index < size) result[index++] = radius * kotlin.math.sin(angle)
    }
    return result
}
private fun empiricalQuantile(sorted: List<Double>, probability: Double): Double {
    if (sorted.size == 1) return sorted[0]
    val position = probability * (sorted.size - 1)
    val lower = position.toInt()
    val upper = kotlin.math.ceil(position).toInt()
    val fraction = position - lower
    return sorted[lower] * (1.0 - fraction) + sorted[upper] * fraction
}
