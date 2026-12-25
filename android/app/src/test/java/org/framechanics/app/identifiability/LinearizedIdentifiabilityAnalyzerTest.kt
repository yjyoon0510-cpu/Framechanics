package org.framechanics.app.identifiability

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class LinearizedIdentifiabilityAnalyzerTest {
    private val analyzer = LinearizedIdentifiabilityAnalyzer()

    @Test fun `full rank whitened system identifies target when declared precision is met`() {
        val result = analyzer.analyze(
            parameters("x", "y"),
            observations(listOf(1.0, 0.0), listOf(0.0, 1.0)),
            listOf(target("x", listOf(1.0, 0.0), maximumSigma = 1.1)),
        )
        assertEquals(IdentifiabilityAnalysisStatus.VALID, result.analysisStatus)
        assertEquals(2, result.rank)
        assertEquals(0, result.nullity)
        assertEquals(ScientificIdentifiabilityStatus.IDENTIFIABLE, result.targets.single().status)
        assertEquals(1.0, result.targets.single().normalizedStandardDeviation!!, 1e-12)
    }

    @Test fun `common mass scale gauge refuses absolute log mass but preserves log ratio`() {
        val result = analyzer.analyze(
            parameters("log_mass_a", "log_mass_b"),
            observations(listOf(1.0, -1.0)),
            listOf(
                target("absolute_log_mass_a", listOf(1.0, 0.0), maximumSigma = 2.0),
                target("log_mass_ratio", listOf(1.0, -1.0), maximumSigma = 2.0),
            ),
            listOf(DeclaredGaugeDirection("common_mass_scale", listOf(1.0, 1.0))),
        )
        assertEquals(1, result.rank)
        assertEquals(1, result.nullity)
        assertEquals(0, result.undeclaredNullity)
        assertTrue(result.declaredGaugeDiagnostics.single().supportedBySensitivityModel)
        assertEquals(ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, result.targets[0].status)
        assertEquals(ScientificIdentifiabilityStatus.IDENTIFIABLE, result.targets[1].status)
    }

    @Test fun `disconnected interaction components retain two independent scale gauges`() {
        val result = analyzer.analyze(
            parameters("a", "b", "c", "d"),
            observations(listOf(1.0, -1.0, 0.0, 0.0), listOf(0.0, 0.0, 1.0, -1.0)),
            listOf(target("within_first_ratio", listOf(1.0, -1.0, 0.0, 0.0), maximumSigma = 2.0)),
            listOf(
                DeclaredGaugeDirection("first_component_scale", listOf(1.0, 1.0, 0.0, 0.0)),
                DeclaredGaugeDirection("second_component_scale", listOf(0.0, 0.0, 1.0, 1.0)),
            ),
        )
        assertEquals(2, result.rank)
        assertEquals(2, result.nullity)
        assertEquals(0, result.undeclaredNullity)
        assertEquals(ScientificIdentifiabilityStatus.IDENTIFIABLE, result.targets.single().status)
    }

    @Test fun `unit rescaling leaves dimensionless identifiability unchanged`() {
        val base = analyzer.analyze(
            listOf(LinearizedParameter("length", 1.0)),
            listOf(SensitivityObservation("position", .1, listOf(1.0))),
            listOf(LinearizedTarget("length", listOf(1.0), 1.0, .2)),
        )
        val millimetres = analyzer.analyze(
            listOf(LinearizedParameter("length_mm", 1000.0)),
            listOf(SensitivityObservation("position_mm", 100.0, listOf(1.0))),
            listOf(LinearizedTarget("length_mm", listOf(1.0), 1000.0, .2)),
        )
        assertEquals(base.rank, millimetres.rank)
        assertEquals(base.targets.single().status, millimetres.targets.single().status)
        assertEquals(base.targets.single().normalizedStandardDeviation!!, millimetres.targets.single().normalizedStandardDeviation!!, 1e-12)
    }

    @Test fun `near singular system is structurally but practically weak`() {
        val result = analyzer.analyze(
            parameters("x", "y"),
            observations(listOf(1.0, 1.0), listOf(1.0, 1.0 + 1e-8)),
            listOf(target("difference", listOf(1.0, -1.0), maximumSigma = 10.0)),
        )
        assertEquals(2, result.rank)
        assertTrue(result.constrainedConditionNumber!! > 1e7)
        assertEquals(ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE, result.targets.single().status)
        assertTrue(result.targets.single().normalizedStandardDeviation!! > 1e7)
    }

    @Test fun `missing practical requirement never upgrades a structural result`() {
        val result = analyzer.analyze(
            parameters("x"),
            observations(listOf(1.0)),
            listOf(target("x", listOf(1.0))),
        )
        assertEquals(ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE, result.targets.single().status)
        assertTrue(result.targets.single().diagnostics.contains("PRACTICAL_IDENTIFIABILITY_REQUIREMENT_NOT_DECLARED"))
    }

    @Test fun `unsupported declared gauge is diagnosed rather than deleting a constrained direction`() {
        val result = analyzer.analyze(
            parameters("x", "y"),
            observations(listOf(1.0, 0.0), listOf(0.0, 1.0)),
            listOf(target("x", listOf(1.0, 0.0), maximumSigma = 2.0)),
            listOf(DeclaredGaugeDirection("invented_gauge", listOf(1.0, 1.0))),
        )
        assertTrue(!result.declaredGaugeDiagnostics.single().supportedBySensitivityModel)
        assertTrue(result.diagnostics.contains("DECLARED_GAUGE_NOT_SUPPORTED_BY_SENSITIVITY_MODEL"))
    }

    @Test fun `invalid and nonfinite inputs return software failure diagnostics`() {
        val result = analyzer.analyze(
            parameters("x"),
            listOf(SensitivityObservation("bad", 0.0, listOf(Double.NaN))),
            listOf(target("x", listOf(1.0), maximumSigma = 1.0)),
        )
        assertEquals(IdentifiabilityAnalysisStatus.INVALID_INPUT, result.analysisStatus)
        assertTrue(result.targets.isEmpty())
        assertTrue(result.diagnostics.contains("INVALID_OBSERVATION_SENSITIVITY_OR_UNCERTAINTY"))
    }

    @Test fun `null directions are deterministic and actually preserve predictions`() {
        val result = analyzer.analyze(
            parameters("a", "b", "c"),
            observations(listOf(1.0, -1.0, 0.0)),
            listOf(target("ratio", listOf(1.0, -1.0, 0.0), maximumSigma = 2.0)),
        )
        assertEquals(2, result.nullity)
        result.nullDirections.forEach { direction ->
            assertTrue(abs(direction.dimensionlessComponents[0] - direction.dimensionlessComponents[1]) < 1e-10)
        }
    }

    @Test fun `seeded rotated gauge family preserves only the observed combination`() {
        val random = Random(17_081)
        repeat(64) {
            val angle = random.nextDouble(-kotlin.math.PI, kotlin.math.PI)
            val observed = listOf(cos(angle), sin(angle))
            val gauge = listOf(-sin(angle), cos(angle))
            val result = analyzer.analyze(
                parameters("p", "q"),
                observations(observed),
                listOf(
                    target("observed_combination", observed, maximumSigma = 1.1),
                    target("p_alone", listOf(1.0, 0.0), maximumSigma = 1.1),
                ),
                listOf(DeclaredGaugeDirection("rotated_null", gauge)),
            )
            assertEquals(1, result.rank)
            assertEquals(1, result.nullity)
            assertEquals(0, result.undeclaredNullity)
            assertEquals(ScientificIdentifiabilityStatus.IDENTIFIABLE, result.targets[0].status)
            assertEquals(ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, result.targets[1].status)
        }
    }

    private fun parameters(vararg ids: String) = ids.map { LinearizedParameter(it, 1.0) }
    private fun observations(vararg rows: List<Double>) = rows.mapIndexed { index, row -> SensitivityObservation("obs_$index", 1.0, row) }
    private fun target(id: String, coefficients: List<Double>, maximumSigma: Double? = null) = LinearizedTarget(id, coefficients, 1.0, maximumSigma)
}
