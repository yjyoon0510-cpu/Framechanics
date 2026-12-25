package org.framechanics.app.p6

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class P6AudioVisualFusionTest {
    @Test
    fun `visual temporal proximity retains a non-contact interaction candidate`() {
        val result = P6AudioVisualFusion(maximumOffsetUncertaintyUs = 100_000L).fuse(
            P6MediaProvenance.IMPORTED_MEDIA,
            quality(),
            listOf(candidate()),
            listOf(
                P6VisualMotionEvidence(
                    centerTimeUs = 1_030_000L,
                    supportWindowUs = 40_000L,
                    trackIds = listOf("body_001", "body_002"),
                    preVelocityPxPerSecond = mapOf("body_001" to (3.0 to 0.0)),
                    postVelocityPxPerSecond = mapOf("body_001" to (1.0 to 0.0)),
                    changeStrength = 0.7,
                    diagnostics = emptyList(),
                ),
            ),
        )

        val hypothesis = result.hypotheses.single()
        assertEquals("AUDIO_VISUAL_INTERACTION_CANDIDATE_NOT_CONFIRMED_CONTACT", hypothesis.sourceStatus)
        assertEquals(listOf("body_001", "body_002"), hypothesis.participantTrackIds)
        assertTrue("TEMPORAL_PROXIMITY_DOES_NOT_ESTABLISH_CONTACT" in hypothesis.diagnostics)
        assertTrue(result.withheld.contains("ABSOLUTE_MASS_NOT_IDENTIFIABLE"))
        assertTrue(result.measurements.single().value == null)
    }

    @Test
    fun `unmatched acoustic candidate remains source unresolved`() {
        val result = P6AudioVisualFusion().fuse(P6MediaProvenance.CAMERA2_CAPTURE, quality(), listOf(candidate()), emptyList())

        val hypothesis = result.hypotheses.single()
        assertEquals("ACOUSTIC_SOURCE_UNRESOLVED", hypothesis.sourceStatus)
        assertTrue("PARTICIPATING_BODIES_UNRESOLVED" in hypothesis.diagnostics)
        assertTrue("NO_SUFFICIENT_VISUAL_MOTION_CORROBORATION" in hypothesis.diagnostics)
    }

    private fun quality() = P6AcousticQuality(8_000, 1, 4_000, 0, 0.0, 0.01, emptyList())

    private fun candidate() = P6AcousticTransient(
        candidateId = "acoustic_1000000",
        centerTimeUs = 1_000_000L,
        lowerTimeUs = 950_000L,
        upperTimeUs = 1_050_000L,
        relativeSupport = 0.8,
        localSnrDb = 20.0,
        broadbandRise = 0.4,
        spectralFlux = 0.3,
        attackSharpness = 0.2,
        clipped = false,
        bandwidthHz = 1_000.0,
        diagnostics = listOf("SOURCE_UNRESOLVED_TRANSIENT_CANDIDATE"),
    )
}
