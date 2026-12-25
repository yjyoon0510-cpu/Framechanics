package org.framechanics.app.gate3

import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.TrackletTerminationReason
import org.framechanics.app.gate3.visual.SparseFeatureTracker
import org.framechanics.app.gate3.visual.blurScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Gate3AdversarialBehaviorTest {
    private val configuration = Gate3AnonymousBodyAnalyzer.defaultConfiguration().copy(
        maximumAnalysisWidthPx = 160,
        maximumAnalysisHeightPx = 120,
        maximumFeatureCount = 40,
    )

    @Test
    fun `zero contrast yields insufficient observations rather than fabricated bodies`() {
        val frames = (0 until 4).asSequence().map { texturedFrame(it, contrast = 0.0) }

        val result = SparseFeatureTracker(configuration).track(frames)

        assertTrue(result.featureObservations.isEmpty())
        assertTrue(result.tracklets.isEmpty())
    }

    @Test
    fun `missing decoded frame terminates old tracklets explicitly`() {
        val frames = sequenceOf(texturedFrame(0), texturedFrame(1, globalX = 1), texturedFrame(3, globalX = 3))

        val result = SparseFeatureTracker(configuration).track(frames)

        assertTrue(result.tracklets.any { it.terminationReason == TrackletTerminationReason.FRAME_GAP })
    }

    @Test
    fun `quality remains separated and finite across degradation matrix`() {
        val degradations = listOf(
            mapOf("contrast" to 0.20, "noise" to 0.0, "quantization" to 1.0, "blur" to 0.0),
            mapOf("contrast" to 1.00, "noise" to 30.0, "quantization" to 1.0, "blur" to 0.0),
            mapOf("contrast" to 1.00, "noise" to 0.0, "quantization" to 32.0, "blur" to 0.0),
            mapOf("contrast" to 1.00, "noise" to 0.0, "quantization" to 1.0, "blur" to 2.0),
            mapOf("contrast" to 0.45, "noise" to 15.0, "quantization" to 16.0, "blur" to 1.0),
        )
        degradations.forEach { degradation ->
            val frames = (0 until 5).asSequence().map { index ->
                texturedFrame(
                    index,
                    globalX = index,
                    illuminationOffset = if (index % 2 == 0) 25 else -25,
                    contrast = requireNotNull(degradation["contrast"]),
                    noiseAmplitude = requireNotNull(degradation["noise"]).toInt(),
                    quantizationStep = requireNotNull(degradation["quantization"]).toInt(),
                    blurRadius = requireNotNull(degradation["blur"]).toInt(),
                )
            }
            val result = SparseFeatureTracker(configuration).track(frames)

            assertTrue(result.tracklets.all { it.trackletQualityScore.isFinite() && it.trackletQualityScore in 0.0..1.0 })
            assertTrue(result.tracklets.all { it.weightSemantics == Gate3WeightSemantics.RELATIVE_SCORE })
            assertTrue(result.featureObservations.all { it.localizationIntervalRadiusPx >= 0.5 })
        }
    }

    @Test
    fun `blur evidence degrades monotonically for controlled box blur`() {
        val clear = texturedFrame(0).gray
        val blurred = texturedFrame(0, blurRadius = 3).gray

        assertTrue(blurScore(blurred) < blurScore(clear))
    }

    @Test
    fun `variable frame intervals determine velocity instead of nominal fps`() {
        val raw = listOf(
            texturedFrame(0),
            texturedFrame(1, globalX = 2),
            texturedFrame(2, globalX = 4),
        )
        val times = listOf(0L, 100_000L, 300_000L)
        val frames = raw.mapIndexed { index, input ->
            input.copy(observation = input.observation.copy(decoderPresentationTimeUs = times[index]))
        }

        val result = SparseFeatureTracker(configuration).track(frames.asSequence())
        val longTrack = result.tracklets.first { it.observedFrameCount == 3 }

        assertEquals(15.0, longTrack.medianVelocityXPxPerSecond!!, 0.001)
    }

    @Test
    fun `feature budget remains open to quality degradation without changing score semantics`() {
        val sparseConfiguration = configuration.copy(maximumFeatureCount = 8)
        val frames = (0 until 6).map { texturedFrame(it, globalX = it * 2) }
        val sparse = SparseFeatureTracker(sparseConfiguration).track(frames.asSequence())
        val dense = SparseFeatureTracker(configuration).track(frames.asSequence())

        assertTrue(sparse.featureObservations.size <= dense.featureObservations.size)
        assertTrue(sparse.tracklets.all { it.trackletQualitySemantics.contains("UNCALIBRATED") })
    }
}
