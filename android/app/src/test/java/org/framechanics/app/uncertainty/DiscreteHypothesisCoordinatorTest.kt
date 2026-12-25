package org.framechanics.app.uncertainty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscreteHypothesisCoordinatorTest {
    @Test fun `relative score top1 remains not identifiable and distributions remain separate`() {
        val set = setOf(DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, listOf(alternative("static", 10.0), alternative("rotation", 1.0)))
        val result = DiscreteHypothesisCoordinator.coordinate(set)
        assertEquals(HypothesisResolutionStatus.RELATIVE_EVIDENCE_ONLY_NOT_IDENTIFIABLE, result.status)
        assertNull(result.resolvedHypothesisId)
        assertEquals(2, result.retainedAlternatives.mapNotNull { it.continuousDistribution }.size)
        assertTrue(result.diagnostics.contains("TOP1_RELATIVE_SCORE_DOES_NOT_RESOLVE_HYPOTHESIS"))
    }

    @Test fun `multiple calibrated alternatives remain ambiguous even with a clear maximum`() {
        val set = setOf(DiscreteWeightSemantics.CALIBRATED_PROBABILITY, listOf(alternative("static", 0.99), alternative("rotation", 0.01)), calibration = "calibration:camera_models")
        val result = DiscreteHypothesisCoordinator.coordinate(set)
        assertEquals(HypothesisResolutionStatus.AMBIGUOUS_NOT_IDENTIFIABLE, result.status)
        assertNull(result.resolvedHypothesisId)
    }

    @Test fun `only degenerate exhaustive calibrated distribution resolves`() {
        val set = setOf(DiscreteWeightSemantics.CALIBRATED_PROBABILITY, listOf(alternative("static", 1.0), alternative("rotation", 0.0)), calibration = "calibration:camera_models")
        val result = DiscreteHypothesisCoordinator.coordinate(set)
        assertEquals(HypothesisResolutionStatus.RESOLVED_CALIBRATED_DEGENERATE_DISTRIBUTION, result.status)
        assertEquals("static", result.resolvedHypothesisId)
    }

    @Test fun `positive pruned mass and missing pruning provenance cannot be hidden`() {
        val invalid = setOf(DiscreteWeightSemantics.CALIBRATED_PROBABILITY, listOf(alternative("static", 0.8), alternative("rotation", 0.2, retained = false, pruning = emptyList())), calibration = "calibration")
        assertEquals(HypothesisResolutionStatus.INVALID, DiscreteHypothesisCoordinator.coordinate(invalid).status)
        val retainedPruning = invalid.copy(alternatives = invalid.alternatives.map { if (it.hypothesisId == "rotation") it.copy(pruningProvenance = listOf("beam_limit")) else it })
        val result = DiscreteHypothesisCoordinator.coordinate(retainedPruning)
        assertEquals(HypothesisResolutionStatus.AMBIGUOUS_NOT_IDENTIFIABLE, result.status)
        assertTrue(result.diagnostics.contains("POSITIVE_CALIBRATED_MASS_WAS_PRUNED"))
    }

    @Test fun `shared dependencies are reported rather than treated as independent`() {
        val set = setOf(DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, listOf(alternative("static", 2.0), alternative("rotation", 1.0)))
        assertEquals(listOf("dependency:shared_features"), DiscreteHypothesisCoordinator.coordinate(set).sharedDependencyGroupIds)
    }

    @Test fun `lossy predictive moments require authorization and retain between hypothesis variance`() {
        val set = setOf(DiscreteWeightSemantics.CALIBRATED_PROBABILITY, listOf(alternative("left", 0.5, mean = -1.0), alternative("right", 0.5, mean = 1.0)), calibration = "calibration")
        assertNull(DiscreteHypothesisCoordinator.explicitlyLossyMomentSummary(set, null).summary)
        val result = DiscreteHypothesisCoordinator.explicitlyLossyMomentSummary(set, LossyMixtureMomentAuthorization("render predictive occupancy", "consumer requires first two moments while retaining modes"))
        assertEquals(0.0, requireNotNull(result.summary).components.single().mean, 0.0)
        assertEquals(1.25, result.summary.covariance.single().single(), 1e-12)
        assertTrue(result.diagnostics.contains("SUMMARY_IS_NOT_A_RESOLVED_HYPOTHESIS"))
        assertEquals(2, result.originalCoordination.retainedAlternatives.size)
    }

    private fun setOf(semantics: DiscreteWeightSemantics, alternatives: List<ScientificHypothesisAlternative>, calibration: String? = null) =
        ScientificHypothesisSet("camera_set", alternatives, semantics, true, calibration)

    private fun alternative(id: String, weight: Double, retained: Boolean = true, pruning: List<String> = emptyList(), mean: Double = if (id == "static") 0.0 else 1.0): ScientificHypothesisAlternative {
        val scope = UncertaintyScope("synthetic", emptyList(), emptyList(), "image", "pts")
        val block = CorrelatedUncertaintyBlock("block:$id", listOf(UncertainComponent("camera_dx", mean, "pixel", 1.0, scope)), listOf(listOf(0.25)), listOf("dependency:shared_features"), listOf("evidence:features"))
        return ScientificHypothesisAlternative(id, "model:$id", "topology:$id", weight, block, listOf("dependency:shared_features"), listOf("evidence:features"), pruning, retained)
    }
}
