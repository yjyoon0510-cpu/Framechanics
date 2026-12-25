package org.framechanics.app.uncertainty

import kotlin.math.abs
import kotlin.math.ln
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UncertaintyPropagationTest {
    @Test fun `correlated covariance is retained and false independence is rejected`() {
        val first = block("first", listOf(1.0, 2.0), listOf(listOf(1.0, 0.5), listOf(0.5, 4.0)), listOf("shared_systematic"), listOf("evidence_a"))
        val second = block("second", listOf(3.0), listOf(listOf(1.0)), listOf("shared_systematic"), listOf("evidence_b"), componentPrefix = "z")

        assertEquals(UncertaintyContractStatus.VALID, UncertaintyContractValidator.validate(first).status)
        val combination = UncertaintyContractValidator.auditIndependentCombination(listOf(first, second))
        assertEquals(UncertaintyContractStatus.INVALID, combination.status)
        assertTrue(combination.diagnostics.contains("SHARED_DEPENDENCY_PREVENTS_INDEPENDENT_COMBINATION"))

        val model = affineModel(doubleArrayOf(1.0, 2.0))
        val audit = LocalLinearityAuditor.audit(first, model, strictAudit())
        val propagated = NonlinearUncertaintyPropagator.linear(first, model, audit)
        assertEquals(LinearityAuditStatus.ADEQUATE, audit.status)
        assertEquals(PropagationMethod.LINEAR_COVARIANCE, propagated.method)
        assertEquals(19.0, requireNotNull(propagated.covariance)[0][0], 1e-10)
    }

    @Test fun `invalid and near singular covariance have conservative contract outcomes`() {
        val nearSingular = block("near", listOf(0.0, 0.0), listOf(listOf(1.0, 1.0 - 1e-12), listOf(1.0 - 1e-12, 1.0)))
        val indefinite = block("bad", listOf(0.0, 0.0), listOf(listOf(1.0, 2.0), listOf(2.0, 1.0)))

        assertEquals(UncertaintyContractStatus.VALID, UncertaintyContractValidator.validate(nearSingular).status)
        assertTrue(UncertaintyContractValidator.validate(indefinite).diagnostics.contains("COVARIANCE_NOT_POSITIVE_SEMIDEFINITE"))
    }

    @Test fun `discrete alternatives cannot be collapsed into a continuous covariance`() {
        val relative = DiscreteUncertaintyMixture(
            "identity_alternatives",
            listOf(
                DiscreteUncertaintyAlternative("topology_a", 10.0, block("a", listOf(1.0), listOf(listOf(0.1))), emptyList()),
                DiscreteUncertaintyAlternative("topology_b", 3.0, block("b", listOf(2.0), listOf(listOf(0.2))), emptyList()),
            ),
            DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
        )
        assertEquals(UncertaintyContractStatus.VALID, UncertaintyContractValidator.validate(relative).status)
        val result = NonlinearUncertaintyPropagator.preserveDiscreteMixture(relative, affineModel(doubleArrayOf(1.0)))
        assertEquals(PropagationMethod.REFUSED, result.method)
        assertTrue(result.diagnostics.contains("DISCRETE_ALTERNATIVES_MUST_BE_PROPAGATED_AND_REPORTED_SEPARATELY"))

        val invalidProbability = relative.copy(weightSemantics = DiscreteWeightSemantics.CALIBRATED_PROBABILITY)
        assertTrue(UncertaintyContractValidator.validate(invalidProbability).diagnostics.contains("CALIBRATED_PROBABILITIES_DO_NOT_SUM_TO_ONE"))
    }

    @Test fun `local linearity audit detects curvature and routes smooth nonlinearity to cubature`() {
        val input = block("square", listOf(2.0), listOf(listOf(0.25)))
        val model = object : NonlinearForwardModel {
            override val modelId = "test.square"
            override val modelVersion = "1"
            override val outputIds = listOf("square")
            override val outputUnits = listOf("unit_squared")
            override val outputScales = listOf(1.0)
            override fun evaluate(input: DoubleArray) = doubleArrayOf(input[0] * input[0])
            override fun analyticJacobian(input: DoubleArray) = arrayOf(doubleArrayOf(2.0 * input[0]))
            override fun domainStatus(input: DoubleArray): String? = null
        }
        val audit = LocalLinearityAuditor.audit(input, model, LinearityAuditConfiguration(0.05, 0.05))
        assertEquals(LinearityAuditStatus.INADEQUATE, audit.status)
        assertTrue(requireNotNull(audit.maximumNormalizedRemainder) > 0.05)
        assertTrue(audit.halfToFullRemainderRatios.single() < 1.0)

        val propagated = NonlinearUncertaintyPropagator.automatic(input, model, audit)
        assertEquals(PropagationMethod.SPHERICAL_RADIAL_CUBATURE, propagated.method)
        assertEquals(4.25, requireNotNull(propagated.mean).single(), 1e-12)
        assertEquals(4.0, requireNotNull(propagated.covariance).single().single(), 1e-12)
    }

    @Test fun `boundary crossing refuses Gaussian propagation instead of dropping samples`() {
        val input = block("log", listOf(0.5), listOf(listOf(1.0)))
        val model = object : NonlinearForwardModel {
            override val modelId = "test.log"
            override val modelVersion = "1"
            override val outputIds = listOf("log")
            override val outputUnits = listOf("dimensionless")
            override val outputScales = listOf(1.0)
            override fun evaluate(input: DoubleArray) = doubleArrayOf(ln(input[0]))
            override fun analyticJacobian(input: DoubleArray) = arrayOf(doubleArrayOf(1.0 / input[0]))
            override fun domainStatus(input: DoubleArray) = if (input[0] <= 0.0) "POSITIVE_DOMAIN_REQUIRED" else null
        }
        val audit = LocalLinearityAuditor.audit(input, model, strictAudit())
        val automatic = NonlinearUncertaintyPropagator.automatic(input, model, audit)
        val monteCarlo = NonlinearUncertaintyPropagator.seededMonteCarlo(input, model, 500, 7L)

        assertEquals(LinearityAuditStatus.INADEQUATE, audit.status)
        assertEquals(PropagationMethod.REFUSED, automatic.method)
        assertTrue(automatic.diagnostics.contains("BOUNDED_OR_PROFILE_METHOD_REQUIRED"))
        assertEquals(PropagationMethod.REFUSED, monteCarlo.method)
        assertTrue(monteCarlo.diagnostics.contains("BOUNDED_OR_TRUNCATED_MODEL_REQUIRED"))
        assertNull(monteCarlo.mean)
    }

    @Test fun `seeded Monte Carlo is reproducible and approaches analytic nonlinear moments`() {
        val input = block("square_mc", listOf(2.0), listOf(listOf(0.25)))
        val model = object : NonlinearForwardModel {
            override val modelId = "test.square"
            override val modelVersion = "1"
            override val outputIds = listOf("square")
            override val outputUnits = listOf("unit_squared")
            override val outputScales = listOf(1.0)
            override fun evaluate(input: DoubleArray) = doubleArrayOf(input[0] * input[0])
            override fun analyticJacobian(input: DoubleArray) = arrayOf(doubleArrayOf(2.0 * input[0]))
            override fun domainStatus(input: DoubleArray): String? = null
        }
        val first = NonlinearUncertaintyPropagator.seededMonteCarlo(input, model, 100_000, 348921L)
        val second = NonlinearUncertaintyPropagator.seededMonteCarlo(input, model, 100_000, 348921L)

        assertEquals(first, second)
        assertEquals(PropagationMethod.SEEDED_MONTE_CARLO, first.method)
        assertTrue(abs(requireNotNull(first.mean).single() - 4.25) < 0.025)
        assertTrue(abs(requireNotNull(first.covariance).single().single() - 4.125) < 0.08)
        assertNotNull(first.quantiles[0.5])
    }

    private fun strictAudit() = LinearityAuditConfiguration(1e-10, 1e-10)

    private fun affineModel(coefficients: DoubleArray) = object : NonlinearForwardModel {
        override val modelId = "test.affine"
        override val modelVersion = "1"
        override val outputIds = listOf("affine")
        override val outputUnits = listOf("unit")
        override val outputScales = listOf(1.0)
        override fun evaluate(input: DoubleArray) = doubleArrayOf(input.indices.sumOf { coefficients[it] * input[it] })
        override fun analyticJacobian(input: DoubleArray) = arrayOf(coefficients.copyOf())
        override fun domainStatus(input: DoubleArray): String? = null
    }

    private fun block(
        id: String,
        means: List<Double>,
        covariance: List<List<Double>>,
        dependencies: List<String> = listOf("dependency_$id"),
        provenance: List<String> = listOf("evidence_$id"),
        componentPrefix: String = "x",
    ) = CorrelatedUncertaintyBlock(
        id,
        means.mapIndexed { index, mean ->
            UncertainComponent("${componentPrefix}_$index", mean, "unit", 1.0, UncertaintyScope("synthetic_session", listOf("body_a"), listOf("event_a"), "world", "clock"))
        },
        covariance,
        dependencies,
        provenance,
    )
}
