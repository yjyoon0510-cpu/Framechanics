package org.framechanics.app.identifiability

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileIdentifiabilityAnalyzerTest {
    private val analyzer = ProfileIdentifiabilityAnalyzer()

    @Test fun `flat gauge profile is unbounded within grid and bounds confer no identifiability`() {
        val result = analyzer.analyze(configuration((-4..4).map(Int::toDouble), 0.0)) { ProfileEvaluation(0.0, "smooth") }
        assertEquals(ProfileIdentifiabilityStatus.UNBOUNDED_WITHIN_PROFILE_GRID, result.status)
        assertEquals(listOf(ProfileInterval(-4.0, 4.0)), result.acceptedIntervals)
        assertTrue(result.diagnostics.contains("PARAMETER_BOUNDS_AND_OPTIMIZER_STATUS_ARE_NOT_IDENTIFIABILITY_EVIDENCE"))
    }

    @Test fun `quadratic profile can only be bounded within declared grid`() {
        val result = analyzer.analyze(configuration((-5..5).map(Int::toDouble), 1.0)) { target -> ProfileEvaluation(target * target, "smooth") }
        assertEquals(ProfileIdentifiabilityStatus.BOUNDED_WITHIN_PROFILE_GRID_ONLY, result.status)
        assertEquals(listOf(ProfileInterval(-1.0, 1.0)), result.acceptedIntervals)
        assertTrue(result.diagnostics.contains("FINITE_GRID_CANNOT_PROVE_GLOBAL_IDENTIFIABILITY"))
    }

    @Test fun `bimodal profile retains disconnected accepted intervals`() {
        val grid = (-30..30).map { it / 10.0 }
        val result = analyzer.analyze(configuration(grid, 0.05)) { target ->
            val left = (target + 2.0) * (target + 2.0)
            val right = (target - 2.0) * (target - 2.0)
            ProfileEvaluation(minOf(left, right), "smooth")
        }
        assertEquals(ProfileIdentifiabilityStatus.DISCONNECTED_OR_MULTIMODAL_ACCEPTED_SET, result.status)
        assertEquals(2, result.acceptedIntervals.size)
    }

    @Test fun `accepted regime change is nonsmooth model dependence`() {
        val result = analyzer.analyze(configuration((-4..4).map(Int::toDouble), 2.0)) { target ->
            ProfileEvaluation(target * target, if (target < 0.0) "slip" else "stick")
        }
        assertEquals(ProfileIdentifiabilityStatus.NONSMOOTH_OR_MODE_DEPENDENT, result.status)
        assertTrue(result.diagnostics.contains("ACCEPTED_PROFILE_SET_CROSSES_MODEL_REGIMES"))
    }

    @Test fun `domain boundary with accepted edge remains unbounded within grid`() {
        val result = analyzer.analyze(configuration(listOf(0.0, 0.5, 1.0, 1.5), 0.25)) { target ->
            if (target <= 0.0) ProfileEvaluation(null, "positive", "BOUNDARY") else ProfileEvaluation((target - 0.5) * (target - 0.5), "positive")
        }
        assertEquals(ProfileIdentifiabilityStatus.UNBOUNDED_WITHIN_PROFILE_GRID, result.status)
        assertTrue(result.refusedTargetValues.contains(0.0))
    }

    private fun configuration(grid: List<Double>, increase: Double) = ProfileIdentifiabilityConfiguration(grid, increase, "topology_synthetic")
}
