package org.framechanics.app.identifiability

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import org.framechanics.app.uncertainty.CorrelatedUncertaintyBlock
import org.framechanics.app.uncertainty.UncertainComponent
import org.framechanics.app.uncertainty.UncertaintyContractStatus
import org.framechanics.app.uncertainty.UncertaintyContractValidator
import org.framechanics.app.uncertainty.UncertaintyScope
import org.framechanics.app.uncertainty.symmetricEigen

data class CorrelatedSensitivityBlock(
    val blockId: String,
    val observationIds: List<String>,
    val observationUnits: List<String>,
    /** Positive scales used to nondimensionalize heterogeneous observation rows. */
    val observationScales: List<Double>,
    /** Rows are observations; columns follow the declared parameter ordering. */
    val derivatives: List<List<Double>>,
    val covariance: List<List<Double>>,
    val scope: UncertaintyScope,
    val dependencyGroupIds: List<String>,
    val provenanceNodeIds: List<String>,
)

enum class CovarianceWhiteningStatus {
    POSITIVE_DEFINITE,
    SEMIDEFINITE_WITH_EXACT_SUBSPACE,
    INVALID_COVARIANCE,
    NUMERICAL_FAILURE,
}

data class CorrelatedIdentifiabilityResult(
    val analysis: LinearizedIdentifiabilityResult,
    val whiteningStatus: CovarianceWhiteningStatus,
    val covarianceEigenvaluesDimensionless: List<Double>,
    val noisyObservedSubspaceDimension: Int,
    val exactCovarianceNullSubspaceDimension: Int,
    val exactConstraintRankContribution: Int,
    val positiveSubspaceConditionNumber: Double?,
    val covarianceNullDirectionsInScaledObservationCoordinates: List<List<Double>>,
    val scope: UncertaintyScope?,
    val dependencyGroupIds: List<String>,
    val provenanceNodeIds: List<String>,
    val diagnostics: List<String>,
    val methodId: String = "org.framechanics.identifiability.correlated_covariance_whitened_svd",
    val methodVersion: String = "1.0.0",
)

/**
 * Covariance-aware local continuous audit. Singular covariance combinations are exact
 * constraints for structural rank; they are never discarded and never regularized by jitter.
 */
class CorrelatedIdentifiabilityAnalyzer {
    fun analyze(
        parameters: List<LinearizedParameter>,
        observations: CorrelatedSensitivityBlock,
        targets: List<LinearizedTarget>,
        declaredGauges: List<DeclaredGaugeDirection> = emptyList(),
    ): CorrelatedIdentifiabilityResult {
        val count = observations.observationIds.size
        val shapeInvalid = count == 0 || observations.observationUnits.size != count || observations.observationScales.size != count ||
            observations.derivatives.size != count || observations.derivatives.any { it.size != parameters.size || it.any { value -> !value.isFinite() } } ||
            observations.observationIds.any(String::isBlank) || observations.observationIds.distinct().size != count ||
            observations.observationUnits.any(String::isBlank) || observations.observationScales.any { !it.isFinite() || it <= 0.0 }
        if (shapeInvalid) return invalid(observations, "INVALID_CORRELATED_SENSITIVITY_SHAPE_UNIT_OR_SCALE")

        val contract = CorrelatedUncertaintyBlock(
            observations.blockId,
            observations.observationIds.indices.map { index ->
                UncertainComponent(observations.observationIds[index], 0.0, observations.observationUnits[index], observations.observationScales[index], observations.scope)
            },
            observations.covariance,
            observations.dependencyGroupIds,
            observations.provenanceNodeIds,
        )
        val validation = UncertaintyContractValidator.validate(contract)
        if (validation.status != UncertaintyContractStatus.VALID) return invalid(observations, validation.diagnostics)

        val scaledCovariance = Array(count) { row -> DoubleArray(count) { column ->
            observations.covariance[row][column] / (observations.observationScales[row] * observations.observationScales[column])
        } }
        val scaledSensitivity = Array(count) { row -> DoubleArray(parameters.size) { column ->
            observations.derivatives[row][column] / observations.observationScales[row]
        } }
        val eigen = symmetricEigen(scaledCovariance)
        if (!eigen.converged || eigen.values.any { !it.isFinite() }) return numericalFailure(observations, eigen.values.toList(), "COVARIANCE_EIGEN_DECOMPOSITION_FAILED")
        val largest = eigen.values.maxOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val tolerance = max(1, count) * Math.ulp(1.0) * largest
        val negative = eigen.values.any { it < -max(tolerance, Math.ulp(1.0)) }
        if (negative) return invalid(observations, "COVARIANCE_NOT_POSITIVE_SEMIDEFINITE")
        val positiveIndices = eigen.values.indices.filter { eigen.values[it] > tolerance }
        val nullIndices = eigen.values.indices.filterNot(positiveIndices::contains)
        val transformedRows = mutableListOf<SensitivityObservation>()
        positiveIndices.forEach { eigenIndex ->
            val projected = projectRow(eigen.vectors, eigenIndex, scaledSensitivity)
            val deviation = sqrt(eigen.values[eigenIndex])
            transformedRows += SensitivityObservation("${observations.blockId}:covariance_mode_$eigenIndex", 1.0, projected.map { it / deviation })
        }
        val exactRows = nullIndices.map { eigenIndex -> projectRow(eigen.vectors, eigenIndex, scaledSensitivity) }
        val exactInformativeRows = exactRows.filter { row -> rowNorm(row) > structuralRowTolerance(row) }
        exactInformativeRows.forEachIndexed { index, row ->
            val length = rowNorm(row)
            transformedRows += SensitivityObservation("${observations.blockId}:exact_covariance_null_constraint_$index", 1.0, row.map { it / length })
        }
        if (transformedRows.isEmpty()) return invalid(observations, "NO_PARAMETER_SENSITIVITY_IN_NOISY_OR_EXACT_OBSERVED_SUBSPACE")

        val raw = LinearizedIdentifiabilityAnalyzer().analyze(parameters, transformedRows, targets, declaredGauges)
        val semidefinite = nullIndices.isNotEmpty()
        val adjusted = if (!semidefinite) raw else raw.copy(
            targets = raw.targets.map { target ->
                if (target.status == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE) target
                else target.copy(
                    status = ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
                    normalizedStandardDeviation = null,
                    diagnostics = (target.diagnostics.filterNot { it.contains("PRACTICAL") } +
                        listOf("STRUCTURAL_STATUS_INCLUDES_EXACT_COVARIANCE_CONSTRAINT", "PRACTICAL_UNCERTAINTY_UNSUPPORTED_FOR_SEMIDEFINITE_COVARIANCE")).distinct(),
                )
            },
            diagnostics = raw.diagnostics + listOf("SEMIDEFINITE_COVARIANCE_EXACT_SUBSPACE_RETAINED", "NO_COVARIANCE_JITTER_ADDED"),
        )
        val positiveCondition = positiveIndices.map { eigen.values[it] }.let { values ->
            if (values.isEmpty()) null else values.maxOrNull()!! / values.minOrNull()!!
        }
        val nullDirections = nullIndices.map { eigenIndex -> List(count) { row -> canonicalComponent(eigen.vectors[row][eigenIndex]) } }
        val exactContribution = (adjusted.rank - rankOfPositiveRows(parameters, transformedRows.take(positiveIndices.size), targets, declaredGauges)).coerceAtLeast(0)
        return CorrelatedIdentifiabilityResult(
            adjusted,
            if (semidefinite) CovarianceWhiteningStatus.SEMIDEFINITE_WITH_EXACT_SUBSPACE else CovarianceWhiteningStatus.POSITIVE_DEFINITE,
            eigen.values.toList(), positiveIndices.size, nullIndices.size, exactContribution, positiveCondition, nullDirections,
            observations.scope, observations.dependencyGroupIds, observations.provenanceNodeIds,
            buildList {
                add("OBSERVATIONS_NONDIMENSIONALIZED_BEFORE_COVARIANCE_EIGEN_WHITENING")
                add("CORRELATED_POSITIVE_COVARIANCE_SUBSPACE_WHITENED")
                if (semidefinite) add("ZERO_VARIANCE_COMBINATIONS_RETAINED_AS_EXACT_STRUCTURAL_CONSTRAINTS")
                if (exactRows.size != exactInformativeRows.size) add("COVARIANCE_NULL_DIRECTIONS_WITH_ZERO_MODEL_SENSITIVITY_RETAINED_AS_DIAGNOSTIC_ONLY")
                add("NO_ARBITRARY_JITTER_OR_DIAGONALIZATION")
            },
        )
    }

    private fun rankOfPositiveRows(
        parameters: List<LinearizedParameter>,
        rows: List<SensitivityObservation>,
        targets: List<LinearizedTarget>,
        gauges: List<DeclaredGaugeDirection>,
    ) = if (rows.isEmpty()) 0 else LinearizedIdentifiabilityAnalyzer().analyze(parameters, rows, targets, gauges).rank

    private fun invalid(observations: CorrelatedSensitivityBlock, reason: String) = invalid(observations, listOf(reason))
    private fun invalid(observations: CorrelatedSensitivityBlock, reasons: List<String>) = CorrelatedIdentifiabilityResult(
        LinearizedIdentifiabilityResult(IdentifiabilityAnalysisStatus.INVALID_INPUT, 0, 0, emptyList(), null, null, emptyList(), emptyList(), 0, emptyList(), reasons),
        CovarianceWhiteningStatus.INVALID_COVARIANCE, emptyList(), 0, 0, 0, null, emptyList(), observations.scope,
        observations.dependencyGroupIds, observations.provenanceNodeIds, reasons,
    )
    private fun numericalFailure(observations: CorrelatedSensitivityBlock, eigenvalues: List<Double>, reason: String) = CorrelatedIdentifiabilityResult(
        LinearizedIdentifiabilityResult(IdentifiabilityAnalysisStatus.NUMERICAL_FAILURE, 0, 0, emptyList(), null, null, emptyList(), emptyList(), 0, emptyList(), listOf(reason)),
        CovarianceWhiteningStatus.NUMERICAL_FAILURE, eigenvalues, 0, 0, 0, null, emptyList(), observations.scope,
        observations.dependencyGroupIds, observations.provenanceNodeIds, listOf(reason),
    )
}

private fun projectRow(vectors: Array<DoubleArray>, eigenIndex: Int, sensitivity: Array<DoubleArray>): List<Double> =
    sensitivity[0].indices.map { parameter -> sensitivity.indices.sumOf { observation -> vectors[observation][eigenIndex] * sensitivity[observation][parameter] } }

private fun rowNorm(row: List<Double>) = sqrt(row.sumOf { it * it })
private fun structuralRowTolerance(row: List<Double>) = max(1, row.size) * Math.ulp(1.0) * row.maxOfOrNull(::abs).orZero().coerceAtLeast(1.0)
private fun Double?.orZero() = this ?: 0.0
private fun canonicalComponent(value: Double) = if (abs(value) <= sqrt(Math.ulp(1.0))) 0.0 else value
