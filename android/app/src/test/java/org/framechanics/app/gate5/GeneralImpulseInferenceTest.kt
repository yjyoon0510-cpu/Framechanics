package org.framechanics.app.gate5

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GeneralImpulseInferenceTest {
    private val inference = GeneralImpulseInference()
    @Test fun `isolated pair returns mass ratio but refuses absolute masses`() {
        val result = inference.infer(observation(-2.0, 1.0))
        assertEquals(0.5, result.massRatioFirstOverSecond!!, 1e-12)
        assertEquals("a", result.massRatioNumeratorBodyId)
        assertEquals("b", result.massRatioDenominatorBodyId)
        assertEquals(MechanicsIdentifiability.NOT_IDENTIFIABLE, result.absoluteMassIdentifiability)
        assertTrue(result.diagnostics.contains("LINEARIZED_COMMON_MASS_SCALE_NULL_SPACE_VERIFIED"))
    }
    @Test fun `external impulse blocks mass-ratio claim`() {
        val result = inference.infer(observation(-2.0, 1.0, external = true))
        assertNull(result.massRatioFirstOverSecond)
        assertTrue(result.selectedModels.contains(MechanicsModel.EXTERNAL_IMPULSE))
    }
    @Test fun `single body exposes impulse per mass only`() {
        val result = inference.infer(MechanicsObservation(listOf(change("a", 1.0, 3.0)), 0.1, true, false, false))
        assertEquals(2.0, result.impulsePerMassMetresPerSecond["a"]!!, 0.0)
        assertNull(result.massRatioFirstOverSecond)
    }
    @Test fun `missing metric scale refuses mechanics`() {
        val result = inference.infer(MechanicsObservation(listOf(change("a", 1.0, 3.0)), 0.1, false, false, false))
        assertEquals(MechanicsIdentifiability.INSUFFICIENT_DATA, result.absoluteMassIdentifiability)
    }
    @Test fun `unobserved rotation remains non-identifiable`() {
        assertEquals(MechanicsIdentifiability.NOT_IDENTIFIABLE, inference.infer(observation(-2.0, 1.0)).rotationalIdentifiability)
    }
    @Test fun `near-zero or same-direction changes refuse isolated pair ratio`() {
        val result = inference.infer(observation(0.0, 1.0))
        assertNull(result.massRatioFirstOverSecond)
        assertTrue(result.selectedModels.contains(MechanicsModel.UNRESOLVED))
    }
    @Test fun `simultaneous multi-body change does not invent pairwise contacts`() {
        val result = inference.infer(MechanicsObservation(
            listOf(change("a", 0.0, -2.0), change("b", 0.0, 1.0), change("c", 0.0, 1.0)),
            0.1, true, false, false, simultaneousParticipants = true,
        ))
        assertEquals(listOf(MechanicsModel.JOINT_MULTICONTACT, MechanicsModel.EXTERNAL_IMPULSE), result.selectedModels)
        assertNull(result.massRatioFirstOverSecond)
    }
    @Test fun `seeded isolated exchanges preserve analytic mass-ratio scale symmetry`() {
        val random = Random(5_001)
        repeat(64) {
            val deltaA = -random.nextDouble(.1, 5.0)
            val expectedRatio = random.nextDouble(.2, 5.0)
            val deltaB = -expectedRatio * deltaA
            val result = inference.infer(observation(deltaA, deltaB))
            assertEquals(expectedRatio, result.massRatioFirstOverSecond!!, 1e-12)
            assertEquals(MechanicsIdentifiability.NOT_IDENTIFIABLE, result.absoluteMassIdentifiability)
        }
    }
    @Test fun `declared velocity uncertainty propagates to ratio with deterministic noisy coverage`() {
        val random = Random(5_201)
        var covered = 0
        repeat(512) {
            val aBefore = gaussian(random) * .02
            val aAfter = 1.0 + gaussian(random) * .02
            val bBefore = gaussian(random) * .02
            val bAfter = -2.0 + gaussian(random) * .02
            val result = inference.infer(MechanicsObservation(listOf(
                BodyVelocityChange("a", MetricVelocity(aBefore, .02), MetricVelocity(aAfter, .02)),
                BodyVelocityChange("b", MetricVelocity(bBefore, .02), MetricVelocity(bAfter, .02)),
            ), .1, true, false, false))
            val sigma = result.massRatioStandardDeviation!!
            if (kotlin.math.abs(result.massRatioFirstOverSecond!! - 2.0) <= 1.96 * sigma) covered++
            assertEquals(MechanicsIdentifiability.NOT_IDENTIFIABLE, result.absoluteMassIdentifiability)
        }
        val coverage = covered / 512.0
        assertTrue("coverage=$coverage", coverage >= .90 && coverage <= .99)
    }
    @Test fun `shared pre post uncertainty group does not become independent ratio precision`() {
        val result = inference.infer(MechanicsObservation(listOf(
            BodyVelocityChange("a", MetricVelocity(0.0, .02, "camera_calibration"), MetricVelocity(1.0, .02, "camera_calibration")),
            BodyVelocityChange("b", MetricVelocity(0.0, .02, "camera_calibration_b"), MetricVelocity(-2.0, .02, "camera_calibration_b")),
        ), .1, true, false, false))
        assertEquals(null, result.massRatioStandardDeviation)
        assertTrue(result.diagnostics.contains("MASS_RATIO_UNCERTAINTY_DEPENDENCY_UNRESOLVED"))
    }
    @Test fun `shared cross body uncertainty group does not become independent ratio precision`() {
        val result = inference.infer(MechanicsObservation(listOf(
            BodyVelocityChange("a", MetricVelocity(0.0, .02, "a_before"), MetricVelocity(1.0, .02, "shared_camera")),
            BodyVelocityChange("b", MetricVelocity(0.0, .02, "b_before"), MetricVelocity(-2.0, .02, "shared_camera")),
        ), .1, true, false, false))
        assertEquals(null, result.massRatioStandardDeviation)
        assertTrue(result.diagnostics.contains("MASS_RATIO_UNCERTAINTY_DEPENDENCY_UNRESOLVED"))
    }
    @Test fun `vector isolated anti-parallel exchange recovers ratio and vector impulse per mass`() {
        val result = inference.inferVector(vectorObservation(
            vectorChange("a", v(0.0, 0.0), v(-2.0, -1.0)),
            vectorChange("b", v(0.0, 0.0), v(1.0, .5)),
        ))
        assertEquals(.5, result.massRatioFirstOverSecond!!, 1e-12)
        assertEquals("a", result.massRatioNumeratorBodyId)
        assertEquals("b", result.massRatioDenominatorBodyId)
        assertEquals(v(-2.0, -1.0), result.linearImpulsePerMassMetresPerSecond["a"])
        assertEquals(MechanicsIdentifiability.NOT_IDENTIFIABLE, result.absoluteMassIdentifiability)
        assertTrue(result.diagnostics.contains("LINEARIZED_COMMON_MASS_SCALE_NULL_SPACE_VERIFIED"))
    }
    @Test fun `non-collinear vector exchange refuses scalar mass ratio`() {
        val result = inference.inferVector(vectorObservation(
            vectorChange("a", v(0.0, 0.0), v(-2.0, 0.0)),
            vectorChange("b", v(0.0, 0.0), v(1.0, 1.0)),
        ))
        assertNull(result.massRatioFirstOverSecond)
        assertTrue(result.selectedModels.contains(MechanicsModel.UNRESOLVED))
    }
    @Test fun `missing vector participant state refuses rather than becoming a one-body event`() {
        val result = inference.inferVector(VectorMechanicsObservation(
            listOf(vectorChange("a", v(0.0, 0.0), v(-2.0, 0.0)), VectorBodyVelocityChange("b", null, v(1.0, 0.0))),
            timeIntervalSeconds = .1, metricScaleEstablished = true, externalImpulsePossible = false,
        ))
        assertEquals(MechanicsIdentifiability.INSUFFICIENT_DATA, result.absoluteMassIdentifiability)
        assertTrue(result.diagnostics.contains("MISSING_OR_NONFINITE_VECTOR_PARTICIPANT_STATE"))
    }
    @Test fun `missing scalar participant state cannot collapse a three-body event into a pair ratio`() {
        val result = inference.infer(MechanicsObservation(
            listOf(change("a", 0.0, -2.0), change("b", 0.0, 1.0), BodyVelocityChange("c", null, MetricVelocity(1.0))),
            .1, true, false, false,
        ))
        assertNull(result.massRatioFirstOverSecond)
        assertEquals(MechanicsIdentifiability.INSUFFICIENT_DATA, result.absoluteMassIdentifiability)
        assertTrue(result.diagnostics.contains("MISSING_OR_NONFINITE_SCALAR_PARTICIPANT_STATE"))
    }
    @Test fun `nonfinite scalar participant state is refused`() {
        val result = inference.infer(MechanicsObservation(
            listOf(change("a", 0.0, -2.0), BodyVelocityChange("b", MetricVelocity(0.0), MetricVelocity(Double.NaN))),
            .1, true, false, false,
        ))
        assertNull(result.massRatioFirstOverSecond)
        assertTrue(result.diagnostics.contains("MISSING_OR_NONFINITE_SCALAR_PARTICIPANT_STATE"))
    }
    @Test fun `observed angular change is reported only as impulse per inertia`() {
        val result = inference.inferVector(vectorObservation(
            vectorChange("a", v(0.0, 0.0), v(-2.0, 0.0)), vectorChange("b", v(0.0, 0.0), v(1.0, 0.0)),
            angular = listOf(BodyAngularVelocityChange("a", omega(0.0, 0.0, 1.0), omega(0.0, 0.0, 3.0))),
        ))
        assertEquals(AngularVelocityVector(0.0, 0.0, 2.0), result.angularImpulsePerInertiaRadiansPerSecond["a"])
        assertEquals(MechanicsIdentifiability.IDENTIFIABLE, result.rotationalIdentifiability)
        assertTrue(result.diagnostics.contains("ANGULAR_VELOCITY_CHANGE_EQUALS_NET_ANGULAR_IMPULSE_PER_INERTIA"))
    }
    @Test fun `duplicate angular body identity refuses instead of overwriting rotation evidence`() {
        val first = BodyAngularVelocityChange("a", omega(0.0, 0.0, 1.0), omega(0.0, 0.0, 3.0))
        val second = BodyAngularVelocityChange("a", omega(0.0, 0.0, 4.0), omega(0.0, 0.0, 9.0))
        val result = inference.inferVector(vectorObservation(
            vectorChange("a", v(0.0, 0.0), v(1.0, 0.0)),
            angular = listOf(first, second),
        ))
        assertTrue(result.diagnostics.contains("INVALID_OR_DUPLICATE_BODY_IDENTITY_IN_ANGULAR_OBSERVATION"))
        assertTrue(result.angularImpulsePerInertiaRadiansPerSecond.isEmpty())
    }
    @Test fun `normal restitution is conditional on resolved geometry and regime`() {
        val result = inference.inferVector(vectorObservation(
            vectorChange("a", v(1.0, 0.0), v(-1.0, 0.0)), vectorChange("b", v(-1.0, 0.0), v(1.0, 0.0)),
            normal = v(1.0, 0.0), resolved = true, regime = true, contactBefore = -2.0, contactAfter = 2.0,
        ))
        assertEquals(2.0, result.normalApproachSpeedMetresPerSecond!!, 1e-12)
        assertEquals(2.0, result.normalSeparationSpeedMetresPerSecond!!, 1e-12)
        assertEquals(1.0, result.normalRestitution!!, 1e-12)
        assertEquals(MechanicsIdentifiability.MODEL_DEPENDENT, result.restitutionIdentifiability)
    }
    @Test fun `near-zero normal approach remains non-identifiable even with claimed normal`() {
        val result = inference.inferVector(vectorObservation(
            vectorChange("a", v(0.0, 0.0), v(-1.0, 0.0)), vectorChange("b", v(0.0, 0.0), v(1.0, 0.0)),
            normal = v(1.0, 0.0), resolved = true, regime = true, contactBefore = 0.0, contactAfter = 2.0,
        ))
        assertNull(result.normalRestitution)
        assertEquals(MechanicsIdentifiability.NOT_IDENTIFIABLE, result.restitutionIdentifiability)
    }
    @Test fun `resolved-regime flag cannot substitute for contact-point velocity with rotation`() {
        val result = inference.inferVector(vectorObservation(
            vectorChange("a", v(1.0, 0.0), v(-1.0, 0.0)), vectorChange("b", v(-1.0, 0.0), v(1.0, 0.0)),
            angular = listOf(BodyAngularVelocityChange("a", omega(0.0, 0.0, 5.0), omega(0.0, 0.0, -5.0))),
            normal = v(1.0, 0.0), resolved = true, regime = true,
        ))
        assertNull(result.normalRestitution)
        assertTrue(result.diagnostics.contains("RESTITUTION_NOT_IDENTIFIABLE_CONTACT_POINT_NORMAL_VELOCITY_UNRESOLVED"))
    }
    @Test fun `seeded vector anti-parallel exchanges preserve analytic ratio`() {
        val random = Random(5_101)
        repeat(32) {
            val delta = v(-random.nextDouble(.1, 5.0), random.nextDouble(-3.0, 3.0))
            val ratio = random.nextDouble(.2, 5.0)
            val opposite = MetricVector3(-ratio * delta.xMetresPerSecond, -ratio * delta.yMetresPerSecond, 0.0)
            val result = inference.inferVector(vectorObservation(vectorChange("a", v(0.0, 0.0), delta), vectorChange("b", v(0.0, 0.0), opposite)))
            assertEquals(ratio, result.massRatioFirstOverSecond!!, 1e-12)
        }
    }
    private fun observation(a: Double, b: Double, external: Boolean = false) = MechanicsObservation(listOf(change("a", 0.0, a), change("b", 0.0, b)), 0.1, true, external, false)
    private fun gaussian(random: Random): Double = kotlin.math.sqrt(-2.0 * kotlin.math.ln(random.nextDouble())) * kotlin.math.cos(2.0 * kotlin.math.PI * random.nextDouble())
    private fun change(id: String, before: Double, after: Double) = BodyVelocityChange(id, MetricVelocity(before), MetricVelocity(after))
    private fun v(x: Double, y: Double) = MetricVector3(x, y, 0.0)
    private fun omega(x: Double, y: Double, z: Double) = AngularVelocityVector(x, y, z)
    private fun vectorChange(id: String, before: MetricVector3, after: MetricVector3) = VectorBodyVelocityChange(id, before, after)
    private fun vectorObservation(vararg changes: VectorBodyVelocityChange, angular: List<BodyAngularVelocityChange> = emptyList(), normal: MetricVector3? = null, resolved: Boolean = false, regime: Boolean = false, contactBefore: Double? = null, contactAfter: Double? = null) =
        VectorMechanicsObservation(changes.toList(), angular, .1, true, false, false, normal, resolved, regime, contactBefore, contactAfter)
}
