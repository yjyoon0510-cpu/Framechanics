package org.framechanics.app.p6

import kotlin.math.PI
import kotlin.math.sin
import org.framechanics.app.p12.P12BodyIdentityStatus
import org.framechanics.app.p12.P12BodySample
import org.framechanics.app.p12.P12BodyTrack
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P6VisualAcousticModalFusionTest {
    @Test fun `PTS oscillation and acoustic interval produce compatibility without source assignment or mass`() {
        val result = P6VisualAcousticModalFusion().analyze(listOf(oscillatingTrack()), listOf(audioMode()), true)

        assertTrue(result.visualObservations.single().frequencyHz in 4.4..5.6)
        assertTrue(result.compatibilities.single().diagnostics.contains("FREQUENCY_INTERVAL_COMPATIBILITY_NOT_SOURCE_ASSIGNMENT"))
        assertTrue(result.compatibilities.single().diagnostics.contains("MODAL_MASS_NOT_IDENTIFIABLE_WITHOUT_INDEPENDENT_STRUCTURAL_MODEL_AND_SCALE"))
        val measurements = result.asMeasurements()
        assertTrue(measurements.any { it.name.startsWith("visual_oscillation_frequency_") && it.value != null })
        assertTrue(measurements.any { it.name.startsWith("audio_visual_modal_frequency_") && it.value != null })
        assertFalse(measurements.any { it.name.contains("mass") && it.value != null })
    }

    @Test fun `cross modal compatibility requires a comparable clock and PTS interval overlap`() {
        val fusion = P6VisualAcousticModalFusion()
        val nonOverlapping = fusion.analyze(listOf(oscillatingTrack()), listOf(audioMode().copy(lowerTimeUs = 3_000_000L, upperTimeUs = 5_000_000L)), true)
        assertTrue(nonOverlapping.visualObservations.isNotEmpty())
        assertTrue(nonOverlapping.compatibilities.isEmpty())
        assertTrue(nonOverlapping.diagnostics.contains("NO_AUDIO_VISUAL_MODAL_TIME_INTERVAL_OVERLAP"))

        val result = fusion.analyze(listOf(oscillatingTrack()), listOf(audioMode()), false)

        assertTrue(result.visualObservations.isNotEmpty())
        assertTrue(result.compatibilities.isEmpty())
        assertTrue(result.diagnostics.contains("AUDIO_VIDEO_CLOCK_UNRESOLVED_MODAL_SOURCE_ASSOCIATION_WITHHELD"))
    }

    @Test fun `linear motion does not invent a visual vibration mode`() {
        val track = oscillatingTrack().copy(samples = oscillatingTrack().samples.map { sample ->
            sample.copy(centerXPx = sample.presentationTimeUs / 1_000_000.0 * 3.0)
        })
        val result = P6VisualAcousticModalFusion().analyze(listOf(track), listOf(audioMode()), true)

        assertTrue(result.visualObservations.isEmpty())
        assertTrue(result.compatibilities.isEmpty())
        assertTrue(result.diagnostics.contains("NO_VISUAL_OSCILLATION_WITH_SUFFICIENT_PTS_SUPPORT"))
    }

    private fun oscillatingTrack(): P12BodyTrack = P12BodyTrack(
        "body_candidate_0",
        (0 until 60).map { index ->
            val timeSeconds = index / 30.0
            P12BodySample(
                presentationTimeUs = (timeSeconds * 1_000_000.0).toLong(),
                centerXPx = 20.0 + 2.0 * timeSeconds + 6.0 * sin(2.0 * PI * 5.0 * timeSeconds),
                centerYPx = 50.0,
                widthPx = 10,
                heightPx = 10,
                activePixelCount = 80,
                localizationRadiusPx = 1.0,
            )
        },
        P12BodyIdentityStatus.CONTINUOUS,
        emptyList(),
    )

    private fun audioMode() = P6ModalObservation(
        "audio_mode_5hz", 0L, 2_000_000L, 5.0, 4.6, 5.4, 1.0, 0.2, 12,
        listOf("PERSISTENT_SPECTRAL_COMPONENT_SOURCE_UNRESOLVED"),
    )
}
