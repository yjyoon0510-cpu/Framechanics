package org.framechanics.app.p6

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedAcousticAnalyzerTest {
    @Test
    fun `isolated impulsive audio becomes a bounded source-unresolved candidate`() {
        val rate = 8_000
        val impulseAtFrame = 16_000
        val (quality, candidates) = BoundedAcousticAnalyzer().analyze(
            sequenceOf(chunk(rate, 0, 32_000) { frame ->
                when {
                    frame in impulseAtFrame until impulseAtFrame + 24 -> (30_000.0 * (1.0 - (frame - impulseAtFrame) / 24.0)).toInt().toShort()
                    else -> quietTone(frame, rate)
                }
            }),
        )

        assertEquals(32_000, quality.analyzedFrameCount)
        assertTrue(candidates.isNotEmpty())
        assertTrue(candidates.any { it.lowerTimeUs <= 2_000_000L && it.upperTimeUs >= 2_000_000L })
        assertTrue(candidates.all { "SOURCE_UNRESOLVED_TRANSIENT_CANDIDATE" in it.diagnostics })
        assertFalse(candidates.any { it.diagnostics.any { diagnostic -> diagnostic.contains("COLLISION") } })
    }

    @Test
    fun `timestamp discontinuity is explicit rather than silently joined`() {
        val rate = 8_000
        val first = chunk(rate, 0, 4_000) { quietTone(it, rate) }
        val second = chunk(rate, 1_100_000, 4_000) { quietTone(it, rate) }

        val (quality, _) = BoundedAcousticAnalyzer().analyze(sequenceOf(first, second))

        assertEquals(1, quality.discontinuityCount)
        assertTrue("AUDIO_TIMESTAMP_DISCONTINUITY_OBSERVED" in quality.diagnostics)
    }

    @Test
    fun `candidate retention is capped for a bursty signal`() {
        val rate = 8_000
        val (_, candidates) = BoundedAcousticAnalyzer(maximumCandidates = 3).analyze(
            sequenceOf(chunk(rate, 0, 48_000) { frame ->
                val inBurst = (1..10).any { burst -> frame in (burst * 3_500) until (burst * 3_500 + 18) }
                if (inBurst) 30_000 else quietTone(frame, rate)
            }),
        )

        assertTrue(candidates.size <= 3)
    }

    @Test
    fun `retention preserves an isolated transient when dense louder alternatives exceed the cap`() {
        val rate = 8_000
        val (_, candidates) = BoundedAcousticAnalyzer(maximumCandidates = 3).analyze(
            sequenceOf(chunk(rate, 0, 24_000) { frame ->
                val dense = listOf(3_200, 4_000, 4_800, 5_600, 6_400).any { start -> frame in start until start + 24 }
                when {
                    dense -> 30_000
                    frame in 16_000 until 16_024 -> 14_000
                    else -> quietTone(frame, rate)
                }
            }),
        )

        assertTrue(candidates.size <= 3)
        assertTrue("an isolated observed transient must not be globally evicted by a dense cluster", candidates.any {
            it.lowerTimeUs <= 2_000_000L && it.upperTimeUs >= 2_000_000L
        })
    }

    @Test
    fun `sample local onset is retained with its coarse window and bounded uncertainty`() {
        val rate = 8_000
        val (_, candidates) = BoundedAcousticAnalyzer().analyze(
            sequenceOf(chunk(rate, 0, 16_000) { frame -> if (frame in 8_000 until 8_024) 24_000 else quietTone(frame, rate) }),
        )
        val candidate = candidates.minBy { kotlin.math.abs(it.centerTimeUs - 1_000_000L) }

        assertEquals(candidate.centerTimeUs, candidate.refinedOnsetTimeUs)
        assertTrue(candidate.coarseCenterTimeUs != candidate.centerTimeUs)
        assertTrue(requireNotNull(candidate.refinementUncertaintyUs) >= kotlin.math.abs(candidate.coarseCenterTimeUs - candidate.centerTimeUs))
        assertTrue("PCM_LOCAL_DERIVATIVE_ONSET_REFINEMENT" in candidate.diagnostics)
    }

    @Test
    fun `clipping is diagnosed and never used as a quantitative amplitude`() {
        val rate = 8_000
        val (quality, candidates) = BoundedAcousticAnalyzer().analyze(
            sequenceOf(chunk(rate, 0, 16_000) { frame -> if (frame in 8_000 until 8_040) Short.MAX_VALUE else quietTone(frame, rate) }),
        )

        assertTrue("CLIPPING_OR_LIMITING_POSSIBLE" in quality.diagnostics)
        assertTrue(candidates.any { it.clipped })
        assertTrue(candidates.filter { it.clipped }.all { "CLIPPED_AMPLITUDE_NOT_QUANTITATIVE" in it.diagnostics })
    }

    @Test
    fun `non clipping gain does not materially move an impulsive onset`() {
        val low = BoundedAcousticAnalyzer().analyze(P7SyntheticAudiovisualOracle.pcmWithImpulses(listOf(8_000), amplitude = 0.35)).second
        val high = BoundedAcousticAnalyzer().analyze(P7SyntheticAudiovisualOracle.pcmWithImpulses(listOf(8_000), amplitude = 0.75)).second

        val lowTime = requireNotNull(low.minByOrNull { kotlin.math.abs(it.centerTimeUs - 1_000_000L) }).centerTimeUs
        val highTime = requireNotNull(high.minByOrNull { kotlin.math.abs(it.centerTimeUs - 1_000_000L) }).centerTimeUs
        assertTrue(kotlin.math.abs(lowTime - highTime) <= 32_000L)
    }

    @Test
    fun `multiple acoustic impulses remain alternatives rather than one asserted contact`() {
        val (_, candidates) = BoundedAcousticAnalyzer().analyze(
            P7SyntheticAudiovisualOracle.pcmWithImpulses(listOf(6_400, 12_800), amplitude = 0.7),
        )

        assertTrue(candidates.size >= 2)
        assertTrue(candidates.all { "SOURCE_UNRESOLVED_TRANSIENT_CANDIDATE" in it.diagnostics })
    }

    @Test
    fun `higher local background noise reduces timing support instead of creating calibrated confidence`() {
        val clean = BoundedAcousticAnalyzer().analyze(
            P7SyntheticAudiovisualOracle.pcmWithImpulses(listOf(8_000), amplitude = 0.70, noiseAmplitude = 0.002),
        ).second.minBy { kotlin.math.abs(it.centerTimeUs - 1_000_000L) }
        val noisy = BoundedAcousticAnalyzer().analyze(
            P7SyntheticAudiovisualOracle.pcmWithImpulses(listOf(8_000), amplitude = 0.70, noiseAmplitude = 0.08),
        ).second.minBy { kotlin.math.abs(it.centerTimeUs - 1_000_000L) }

        assertTrue(noisy.localSnrDb <= clean.localSnrDb)
        assertTrue(noisy.upperTimeUs - noisy.lowerTimeUs >= clean.upperTimeUs - clean.lowerTimeUs)
    }

    private fun chunk(rate: Int, startUs: Long, frames: Int, sample: (Int) -> Short): P6PcmChunk =
        P6PcmChunk(startUs, rate, 1, ShortArray(frames) { sample(it) })

    private fun quietTone(frame: Int, rate: Int): Short =
        (100.0 * sin(2.0 * PI * 190.0 * frame / rate)).toInt().toShort()
}
