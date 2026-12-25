package org.framechanics.app.gate8

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MassMaterialIdentifiabilityTest {
    private val inference = MassMaterialIdentifiability()
    private val ratio = MassRatioEvidence("a", "b", 2.0, .1, "dynamic_ratio")
    @Test fun `ratio without anchor refuses absolute mass`() {
        val r = inference.infer(ratio, null, emptyList())
        assertEquals(MassStatus.ABSOLUTE_MASS_NOT_IDENTIFIABLE, r.status); assertNull(r.absoluteMassKg)
    }
    @Test fun `calibrated compatible anchor permits conditional absolute mass`() {
        val r = inference.infer(ratio, anchor("a", 1.0, .1), listOf(ChannelConstraint("geometry", "a", 1.05, .1, "calibrated volume density")))
        assertEquals(MassStatus.ABSOLUTE_MASS_IDENTIFIABLE, r.status); assertEquals(1.0, r.absoluteMassKg!!, 0.0)
        assertEquals("a", r.absoluteMassBodyId)
        assertEquals(.5, r.absoluteMassesKg["b"]!!, 1e-12)
        assertEquals(.1, r.absoluteMassStandardDeviationKg!!, 0.0)
        assertEquals(kotlin.math.hypot(.1 / 2.0, 1.0 * .1 / 4.0), r.absoluteMassStandardDeviationsKg["b"]!!, 1e-12)
    }
    @Test fun `incompatible channels are not averaged`() {
        val r = inference.infer(ratio, anchor("a", 1.0, .01), listOf(ChannelConstraint("acoustic", "a", 2.0, .01, "modal model")))
        assertEquals(MassStatus.CHANNELS_INCOMPATIBLE, r.status); assertNull(r.absoluteMassKg)
    }
    @Test fun `unresolved physical symmetries refuse absolute mass despite anchor`() {
        val r = inference.infer(
            ratio, anchor("a", 1.0, .1), emptyList(),
            blockers = setOf(AbsoluteMassBlocker.UNKNOWN_EXTERNAL_IMPULSE, AbsoluteMassBlocker.METRIC_SCALE_UNKNOWN),
        )
        assertEquals(MassStatus.ABSOLUTE_MASS_NOT_IDENTIFIABLE, r.status)
        assertNull(r.absoluteMassKg)
        assertEquals(listOf("ABSOLUTE_MASS_BLOCKED_METRIC_SCALE_UNKNOWN", "ABSOLUTE_MASS_BLOCKED_UNKNOWN_EXTERNAL_IMPULSE"), r.diagnostics)
    }
    @Test fun `invalid ratio or anchor cannot produce a mass`() {
        val invalidRatio = MassRatioEvidence("a", "b", -1.0, .1, "dynamic_ratio")
        val r = inference.infer(invalidRatio, anchor("a", 1.0, .1), emptyList())
        assertEquals(MassStatus.INSUFFICIENT_DATA, r.status)
    }
    @Test fun `seeded compatible anchors propagate linked ratio without averaging channels`() {
        val random = Random(8_001)
        repeat(32) {
            val ratioValue = random.nextDouble(.2, 5.0)
            val massA = random.nextDouble(.1, 10.0)
            val evidence = MassRatioEvidence("a", "b", ratioValue, .1, "dynamic_ratio")
            val result = inference.infer(evidence, anchor("a", massA, .1), emptyList())
            assertEquals(MassStatus.ABSOLUTE_MASS_IDENTIFIABLE, result.status)
            assertEquals(massA / ratioValue, result.absoluteMassesKg["b"]!!, 1e-12)
        }
    }
    @Test fun `channel assessments retain residuals without producing an averaged mass`() {
        val result = inference.infer(ratio, anchor("a", 1.0, .1), listOf(ChannelConstraint("geometry", "a", 1.1, .1, "volume")))
        val assessment = result.channelAssessments.single()
        assertEquals(ChannelCompatibilityStatus.COMPATIBLE, assessment.status)
        assertEquals(1.0 / kotlin.math.sqrt(2.0), assessment.standardizedResidualAgainstAnchor!!, 1e-12)
        assertEquals(1.0, result.absoluteMassKg!!, 0.0)
    }
    @Test fun `same channel dependency group is not independent confirmation`() {
        val result = inference.infer(ratio, anchor("a", 1.0, .1), listOf(
            ChannelConstraint("geometry_volume", "a", 1.02, .1, "volume", "geometry_calibration"),
            ChannelConstraint("geometry_density", "a", .98, .1, "density", "geometry_calibration"),
        ))
        assertEquals(MassStatus.ABSOLUTE_MASS_IDENTIFIABLE, result.status)
        assertTrue(result.diagnostics.contains("CHANNEL_DEPENDENCY_GROUPS_NOT_TREATED_AS_INDEPENDENT_CONFIRMATION"))
    }
    @Test fun `other body channel is retained but not compared to anchor`() {
        val assessment = inference.assessChannels(anchor("a", 1.0, .1), listOf(ChannelConstraint("other", "b", 1.0, .1, "other body"))).single()
        assertEquals(ChannelCompatibilityStatus.NOT_COMPARABLE, assessment.status)
        assertEquals(null, assessment.standardizedResidualAgainstAnchor)
    }
    @Test fun `duplicate channel identifiers are invalid rather than overwritten`() {
        val result = inference.infer(ratio, anchor("a", 1.0, .1), listOf(
            ChannelConstraint("same", "a", 1.0, .1, "first"), ChannelConstraint("same", "a", 1.0, .1, "second"),
        ))
        assertEquals(MassStatus.INSUFFICIENT_DATA, result.status)
    }
    @Test fun `typed continuous material constraint retains units without changing mass identifiability`() {
        val constraint = ContinuousMaterialConstraint("a", "youngs_modulus", 2.1e9, "Pa", ContinuousMaterialConstraintStatus.MODEL_DEPENDENT, "geometry_and_mode", listOf("DEPENDENT_ON_THICKNESS"))
        val result = inference.infer(ratio, null, emptyList(), materialConstraintRecords = listOf(constraint))
        assertEquals(MassStatus.ABSOLUTE_MASS_NOT_IDENTIFIABLE, result.status)
        assertEquals(constraint, result.materialConstraintRecords.single())
    }
    @Test fun `invalid typed material constraint is retained as invalid rather than converted to a property`() {
        val result = inference.infer(null, null, emptyList(), materialConstraintRecords = listOf(ContinuousMaterialConstraint("a", "density", 1.0, null, ContinuousMaterialConstraintStatus.IDENTIFIABLE)))
        assertEquals(ContinuousMaterialConstraintStatus.INVALID, result.materialConstraintRecords.single().status)
        assertTrue(result.materialConstraintRecords.single().diagnostics.contains("MATERIAL_CONSTRAINT_VALUE_UNIT_OR_PARAMETER_INVALID"))
    }
    @Test fun `declared anchor and ratio uncertainty have deterministic linked-mass coverage`() {
        val random = Random(8_101)
        var covered = 0
        repeat(512) {
            val observedAnchor = 1.0 + gaussian(random) * .1
            val observedRatio = 2.0 + gaussian(random) * .1
            val result = inference.infer(MassRatioEvidence("a", "b", observedRatio, .1, "dynamic_ratio"), anchor("a", observedAnchor, .1), emptyList())
            val estimate = result.absoluteMassesKg["b"]!!
            val sigma = result.absoluteMassStandardDeviationsKg["b"]!!
            if (kotlin.math.abs(estimate - .5) <= 1.96 * sigma) covered++
            assertEquals(MassStatus.ABSOLUTE_MASS_IDENTIFIABLE, result.status)
        }
        val coverage = covered / 512.0
        assertTrue("coverage=$coverage", coverage >= .90 && coverage <= .99)
    }
    @Test fun `same-body mass ratio is physically invalid and cannot overwrite its anchor`() {
        val result = inference.infer(MassRatioEvidence("a", "a", 2.0, .1, "dynamic_ratio"), anchor("a", 1.0, .1), emptyList())
        assertEquals(MassStatus.INSUFFICIENT_DATA, result.status)
        assertTrue(result.absoluteMassesKg.isEmpty())
        assertTrue(result.diagnostics.contains("INVALID_MASS_RATIO_EVIDENCE"))
    }
    @Test fun `undeclared anchor-ratio dependency cannot emit a precision-bearing linked mass`() {
        val result = inference.infer(MassRatioEvidence("a", "b", 2.0, .1), AbsoluteMassAnchor("a", 1.0, .1, true), emptyList())
        assertEquals(mapOf("a" to 1.0), result.absoluteMassesKg)
        assertTrue("b" !in result.absoluteMassStandardDeviationsKg)
        assertTrue(result.diagnostics.contains("LINKED_MASS_UNCERTAINTY_DEPENDENCY_UNRESOLVED_NOT_PROPAGATED"))
    }
    @Test fun `nonpositive physical mass channel is invalid`() {
        val result = inference.infer(ratio, anchor("a", 1.0, .1), listOf(ChannelConstraint("bad", "a", -1.0, 10.0, "impossible mass")))
        assertEquals(MassStatus.INSUFFICIENT_DATA, result.status)
    }
    private fun anchor(body: String, kg: Double, sigma: Double) = AbsoluteMassAnchor(body, kg, sigma, true, "calibrated_anchor")
    private fun gaussian(random: Random): Double = kotlin.math.sqrt(-2.0 * kotlin.math.ln(random.nextDouble())) * kotlin.math.cos(2.0 * kotlin.math.PI * random.nextDouble())
}
