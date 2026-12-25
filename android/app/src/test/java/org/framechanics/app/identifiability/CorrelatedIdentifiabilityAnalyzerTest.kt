package org.framechanics.app.identifiability

import kotlin.math.sqrt
import org.framechanics.app.uncertainty.UncertaintyScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrelatedIdentifiabilityAnalyzerTest {
    private val analyzer = CorrelatedIdentifiabilityAnalyzer()
    private val parameters = listOf(LinearizedParameter("p1", 1.0), LinearizedParameter("p2", 1.0))
    private val targets = listOf(
        LinearizedTarget("p1", listOf(1.0, 0.0), 1.0),
        LinearizedTarget("p2", listOf(0.0, 1.0), 1.0),
    )

    @Test fun `positive definite correlated whitening agrees with an equivalent explicit whitening`() {
        val correlated = analyzer.analyze(parameters, block(listOf(listOf(1.0, 0.0), listOf(0.0, 1.0)), listOf(listOf(4.0, 1.0), listOf(1.0, 1.0))), targets)
        val explicitlyWhitened = LinearizedIdentifiabilityAnalyzer().analyze(
            parameters,
            listOf(
                SensitivityObservation("w1", 1.0, listOf(0.5, 0.0)),
                SensitivityObservation("w2", 1.0, listOf(-1.0 / (2.0 * sqrt(3.0)), 2.0 / sqrt(3.0))),
            ),
            targets,
        )
        assertEquals(CovarianceWhiteningStatus.POSITIVE_DEFINITE, correlated.whiteningStatus)
        assertEquals(explicitlyWhitened.rank, correlated.analysis.rank)
        assertEquals(explicitlyWhitened.nullity, correlated.analysis.nullity)
        correlated.analysis.singularValues.zip(explicitlyWhitened.singularValues).forEach { (actual, expected) -> assertEquals(expected, actual, 1e-12) }
        assertEquals(listOf("evidence:features"), correlated.provenanceNodeIds)
    }

    @Test fun `invertible observation reparameterization preserves correlated rank null space and spectrum`() {
        val original = analyzer.analyze(parameters, block(listOf(listOf(1.0, 0.0), listOf(0.0, 1.0)), listOf(listOf(2.0, 0.5), listOf(0.5, 1.0))), targets)
        val transformed = analyzer.analyze(parameters, block(listOf(listOf(1.0, 1.0), listOf(0.0, 1.0)), listOf(listOf(4.0, 1.5), listOf(1.5, 1.0))), targets)
        assertEquals(original.analysis.rank, transformed.analysis.rank)
        assertEquals(original.analysis.nullity, transformed.analysis.nullity)
        original.analysis.singularValues.zip(transformed.analysis.singularValues).forEach { (left, right) -> assertEquals(left, right, 1e-11) }
        assertEquals(original.analysis.targets.map { it.status }, transformed.analysis.targets.map { it.status })
    }

    @Test fun `semidefinite covariance retains informative zero variance combination as exact constraint without jitter`() {
        val result = analyzer.analyze(
            parameters,
            block(listOf(listOf(1.0, 0.0), listOf(1.0, 1.0)), listOf(listOf(1.0, 1.0), listOf(1.0, 1.0))),
            targets,
        )
        assertEquals(CovarianceWhiteningStatus.SEMIDEFINITE_WITH_EXACT_SUBSPACE, result.whiteningStatus)
        assertEquals(1, result.noisyObservedSubspaceDimension)
        assertEquals(1, result.exactCovarianceNullSubspaceDimension)
        assertEquals(1, result.exactConstraintRankContribution)
        assertEquals(2, result.analysis.rank)
        assertTrue(result.diagnostics.contains("NO_ARBITRARY_JITTER_OR_DIAGONALIZATION"))
        assertTrue(result.analysis.targets.all { it.status == ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE })
        assertTrue(result.analysis.targets.all { it.normalizedStandardDeviation == null })
    }

    @Test fun `uninformative covariance null direction does not manufacture rank`() {
        val result = analyzer.analyze(
            parameters,
            block(listOf(listOf(1.0, 0.0), listOf(1.0, 0.0)), listOf(listOf(1.0, 1.0), listOf(1.0, 1.0))),
            targets,
        )
        assertEquals(1, result.analysis.rank)
        assertEquals(0, result.exactConstraintRankContribution)
        assertEquals(ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, result.analysis.targets.single { it.targetId == "p2" }.status)
        assertTrue(result.diagnostics.contains("COVARIANCE_NULL_DIRECTIONS_WITH_ZERO_MODEL_SENSITIVITY_RETAINED_AS_DIAGNOSTIC_ONLY"))
    }

    @Test fun `indefinite covariance is refused rather than regularized`() {
        val result = analyzer.analyze(parameters, block(listOf(listOf(1.0, 0.0), listOf(0.0, 1.0)), listOf(listOf(1.0, 2.0), listOf(2.0, 1.0))), targets)
        assertEquals(CovarianceWhiteningStatus.INVALID_COVARIANCE, result.whiteningStatus)
        assertEquals(IdentifiabilityAnalysisStatus.INVALID_INPUT, result.analysis.analysisStatus)
        assertTrue(result.analysis.diagnostics.contains("COVARIANCE_NOT_POSITIVE_SEMIDEFINITE"))
        assertNull(result.positiveSubspaceConditionNumber)
    }

    private fun block(derivatives: List<List<Double>>, covariance: List<List<Double>>) = CorrelatedSensitivityBlock(
        "features", listOf("u", "v"), listOf("pixel", "pixel"), listOf(1.0, 1.0), derivatives, covariance,
        UncertaintyScope("synthetic", listOf("body"), listOf("event"), "image", "pts"),
        listOf("dependency:frame"), listOf("evidence:features"),
    )
}
