package org.framechanics.app.uncertainty

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UncertaintyReferenceProductionParityTest {
    @Test fun `analytic reference fixtures agree with production uncertainty contracts and propagation`() {
        val cases = JSONObject(referenceFile().readText()).getJSONArray("cases")
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val means = case.getJSONArray("mean").doubles()
            val covariance = case.getJSONArray("covariance").matrix()
            val block = block(case.getString("case_id"), means, covariance)
            when (case.getString("kind")) {
                "AFFINE_GAUSSIAN" -> {
                    val coefficients = case.getJSONArray("coefficients").doubles().toDoubleArray()
                    val model = affine(coefficients)
                    val audit = LocalLinearityAuditor.audit(block, model, LinearityAuditConfiguration(1e-10, 1e-10))
                    val result = NonlinearUncertaintyPropagator.linear(block, model, audit)
                    assertEquals(case.getDouble("expected_mean"), requireNotNull(result.mean).single(), 1e-12)
                    assertEquals(case.getDouble("expected_variance"), requireNotNull(result.covariance).single().single(), 1e-12)
                }
                "SCALAR_SQUARE_GAUSSIAN" -> {
                    val model = square()
                    val result = NonlinearUncertaintyPropagator.seededMonteCarlo(block, model, 100_000, 348921L)
                    assertEquals(case.getDouble("expected_mean"), requireNotNull(result.mean).single(), 0.025)
                    assertEquals(case.getDouble("expected_variance"), requireNotNull(result.covariance).single().single(), 0.08)
                }
                "COVARIANCE_VALIDITY" -> assertEquals(case.getBoolean("expected_valid"), UncertaintyContractValidator.validate(block).status == UncertaintyContractStatus.VALID)
                "DOMAIN_BOUNDARY" -> {
                    val model = positiveLog()
                    val audit = LocalLinearityAuditor.audit(block, model, LinearityAuditConfiguration(1e-10, 1e-10))
                    assertEquals(case.getString("expected_gaussian_propagation"), NonlinearUncertaintyPropagator.automatic(block, model, audit).method.name)
                }
            }
        }
    }

    private fun block(id: String, means: List<Double>, covariance: List<List<Double>>) = CorrelatedUncertaintyBlock(
        id,
        means.mapIndexed { index, mean -> UncertainComponent("x_$index", mean, "unit", 1.0, UncertaintyScope("reference", emptyList(), emptyList(), "world", "clock")) },
        covariance,
        listOf("dependency_$id"),
        listOf("fixture:$id"),
    )

    private fun affine(coefficients: DoubleArray) = object : NonlinearForwardModel {
        override val modelId = "reference.affine"
        override val modelVersion = "1"
        override val outputIds = listOf("y")
        override val outputUnits = listOf("unit")
        override val outputScales = listOf(1.0)
        override fun evaluate(input: DoubleArray) = doubleArrayOf(input.indices.sumOf { coefficients[it] * input[it] })
        override fun analyticJacobian(input: DoubleArray) = arrayOf(coefficients.copyOf())
        override fun domainStatus(input: DoubleArray): String? = null
    }

    private fun square() = object : NonlinearForwardModel {
        override val modelId = "reference.square"
        override val modelVersion = "1"
        override val outputIds = listOf("square")
        override val outputUnits = listOf("unit_squared")
        override val outputScales = listOf(1.0)
        override fun evaluate(input: DoubleArray) = doubleArrayOf(input[0] * input[0])
        override fun analyticJacobian(input: DoubleArray) = arrayOf(doubleArrayOf(2.0 * input[0]))
        override fun domainStatus(input: DoubleArray): String? = null
    }

    private fun positiveLog() = object : NonlinearForwardModel {
        override val modelId = "reference.log"
        override val modelVersion = "1"
        override val outputIds = listOf("log")
        override val outputUnits = listOf("dimensionless")
        override val outputScales = listOf(1.0)
        override fun evaluate(input: DoubleArray) = doubleArrayOf(kotlin.math.ln(input[0]))
        override fun analyticJacobian(input: DoubleArray) = arrayOf(doubleArrayOf(1.0 / input[0]))
        override fun domainStatus(input: DoubleArray) = if (input[0] <= 0.0) "POSITIVE_DOMAIN_REQUIRED" else null
    }

    private fun referenceFile(): File = listOf(
        File("testdata/uncertainty/reference_cases_v1.json"),
        File("../testdata/uncertainty/reference_cases_v1.json"),
        File("../../testdata/uncertainty/reference_cases_v1.json"),
    ).firstOrNull(File::isFile) ?: error("uncertainty reference fixture not found from ${File(".").canonicalPath}")
}

private fun org.json.JSONArray.doubles() = (0 until length()).map(::getDouble)
private fun org.json.JSONArray.matrix() = (0 until length()).map { getJSONArray(it).doubles() }
