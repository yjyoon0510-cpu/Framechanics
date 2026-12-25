package org.framechanics.app.p22

import org.framechanics.app.p12.P12BodyIdentityStatus
import org.framechanics.app.p12.P12BodySample
import org.framechanics.app.p12.P12BodyTrack
import org.framechanics.app.p6.P7TemporalCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P22WallImpactEngineTest {
    @Test
    fun `single persistent rebound reports conditional restitution and withholds mass impulse`() {
        val result = P22WallImpactEngine().analyze(
            P22WallImpactInput(
                tracks = listOf(track("body_a", 10.0, -4.0)),
                temporalCandidates = listOf(P7TemporalCandidate("impact", 980_000L, 1_020_000L, "container_audio", 0.8)),
                stationaryCameraSupported = true,
                audioVideoClockComparable = true,
            ),
        )

        val restitution = result.measurements.firstOrNull { it.name == "effective_normal_restitution_body_a" }
        assertNotNull(restitution)
        assertEquals(0.4, requireNotNull(restitution?.value), 1e-7)
        assertEquals("MODEL_DEPENDENT", restitution?.status)
        assertTrue(requireNotNull(restitution?.lower) <= 0.4 && requireNotNull(restitution?.upper) >= 0.4)
        assertTrue(result.measurements.any { it.name == "wall_impact_delta_velocity_x_body_a" && it.value != null })
        assertTrue(result.measurements.any { it.name == "absolute_mass" && it.value == null && it.status == "NOT_IDENTIFIABLE" })
        assertTrue(result.measurements.any { it.name == "wall_impact_impulse" && it.value == null && it.status == "NOT_IDENTIFIABLE" })
    }

    @Test
    fun `extra or ambiguous bodies fail closed rather than selecting a convenient wall body`() {
        val result = P22WallImpactEngine().analyze(
            P22WallImpactInput(
                tracks = listOf(track("body_a", 10.0, -4.0), track("body_b", 7.0, -3.0)),
                temporalCandidates = listOf(P7TemporalCandidate("impact", 980_000L, 1_020_000L, null, 0.0)),
                stationaryCameraSupported = true,
                audioVideoClockComparable = false,
            ),
        )

        assertFalse(result.measurements.any { it.name.startsWith("effective_normal_restitution_") && it.value != null })
        assertTrue(result.diagnostics.contains("EXTRA_BODY_OR_AMBIGUOUS_MOTION_REGION_UNRESOLVED"))
    }

    private fun track(id: String, preVelocity: Double, postVelocity: Double): P12BodyTrack {
        val samples = listOf(700_000L, 800_000L, 900_000L, 1_100_000L, 1_200_000L, 1_300_000L).map { time ->
            val seconds = (time - 1_000_000L) / 1_000_000.0
            val x = if (time < 1_000_000L) preVelocity * seconds else postVelocity * seconds
            P12BodySample(time, x, 0.0, 8, 8, 64, 0.01)
        }
        return P12BodyTrack(id, samples, P12BodyIdentityStatus.CONTINUOUS, emptyList())
    }
}
