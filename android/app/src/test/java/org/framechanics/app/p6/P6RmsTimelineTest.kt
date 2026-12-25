package org.framechanics.app.p6

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class P6RmsTimelineTest {
    @Test fun binsCrossChunkBoundariesAndRetainNonzeroPresentationTime() {
        val analyzer = BoundedAcousticAnalyzer()
        val samples = ShortArray(40) { if (it in 12..22) 16_384 else 0 }
        val output = analyzer.analyzeWithRmsTimeline(sequenceOf(
            P6PcmChunk(123_000, 1_000, 1, samples.copyOfRange(0, 17)),
            P6PcmChunk(140_000, 1_000, 1, samples.copyOfRange(17, 40)),
        )).rmsTimeline
        assertEquals("audio_stream_time_zero", output.timelineOrigin)
        assertEquals(123_000L, output.firstSampleTimeUs)
        assertEquals(163_000L, output.lastSampleEndTimeUs)
        assertEquals(listOf(120_000L, 130_000L, 140_000L, 150_000L, 160_000L), output.bins.map { it.startTimeUs })
        assertEquals(40L, output.bins.sumOf { it.sampleFrameCount })
        assertTrue(output.bins.first().partialWindow)
        assertFalse(output.bins[1].partialWindow)
        assertEquals(kotlin.math.sqrt(6.0 / 10.0) * 0.5, output.maximumBin?.rmsFullScale ?: 0.0, 1e-12)
    }

    @Test fun shiftedAudioMovesThePeakByTheSamePcmPresentationOffset() {
        val samples = ShortArray(1_000) { index -> if (index in 500..509) 20_000 else 0 }
        fun peak(startUs: Long) = BoundedAcousticAnalyzer().analyzeWithRmsTimeline(sequenceOf(
            P6PcmChunk(startUs, 1_000, 1, samples),
        )).rmsTimeline.maximumBin!!.startTimeUs
        assertEquals(400_000L, peak(500_000L) - peak(100_000L))
    }

    @Test fun stereoRmsKeepsEnergyWhenChannelsCancelInTheMonoTransientMix() {
        val samples = ShortArray(200) { if (it % 2 == 0) 12_000 else -12_000 }
        val output = BoundedAcousticAnalyzer().analyzeWithRmsTimeline(sequenceOf(
            P6PcmChunk(0, 1_000, 2, samples),
        )).rmsTimeline
        assertEquals(2, output.channelCount)
        assertEquals(0.0, output.maximumBin!!.rmsFullScale - 12_000.0 / 32768.0, 1e-12)
    }

    @Test fun clippingQualityDoesNotDisappearWhenStereoChannelsCancel() {
        val samples = ShortArray(40) { index -> if (index % 2 == 0) Short.MIN_VALUE else 0 }
        val analysis = BoundedAcousticAnalyzer().analyzeWithRmsTimeline(sequenceOf(
            P6PcmChunk(0, 1_000, 2, samples),
        ))
        assertEquals(1.0, analysis.quality.clippedFraction, 0.0)
        assertTrue(analysis.rmsTimeline.maximumBin!!.rmsFullScale > 0.7)
    }

    @Test fun silenceIsRepresentedWithoutInventingAUniquePeak() {
        val output = BoundedAcousticAnalyzer().analyzeWithRmsTimeline(sequenceOf(
            P6PcmChunk(0, 1_000, 1, ShortArray(30)),
        )).rmsTimeline
        assertEquals(3, output.bins.size)
        assertEquals(3, output.equalMaximumBinCount)
        assertEquals(0.0, output.maximumBin!!.rmsFullScale, 0.0)
    }

    @Test fun repeatedEqualAmplitudeEventsRemainMultipleStrongestIntervals() {
        val samples = ShortArray(200) { index -> if (index in 0..9 || index in 80..89) 16_384 else 0 }
        val output = BoundedAcousticAnalyzer().analyzeWithRmsTimeline(sequenceOf(
            P6PcmChunk(0, 1_000, 1, samples),
        )).rmsTimeline
        assertEquals(2, output.equalMaximumBinCount)
        assertEquals(listOf(0L, 80_000L), output.maximumBins.map { it.startTimeUs })
        assertTrue(output.bins.any { it.startTimeUs == 0L })
        assertTrue(output.bins.any { it.startTimeUs == 80_000L })
        assertEquals(output.bins.first { it.startTimeUs == 0L }.rmsFullScale, output.maximumBin!!.rmsFullScale, 1e-12)
    }

    @Test fun emptyAudioAndLongWaveformsHaveExplicitCoverageLimits() {
        val empty = BoundedAcousticAnalyzer().analyzeWithRmsTimeline(emptySequence()).rmsTimeline
        assertEquals(0L, empty.decodedFrameCount)
        assertNull(empty.maximumBin)
        assertTrue(empty.diagnostics.contains("NO_DECODABLE_AUDIO_SAMPLES"))

        val bounded = P6RmsTimelineAccumulator(maximumStoredBins = 2)
        repeat(4) { bin -> repeat(10) { frame ->
            val timeUs = (bin * 10 + frame) * 1_000L
            val amp = if (bin == 3) 0.75 else 0.1
            bounded.observe(timeUs, amp * amp, 1_000, 1)
        } }
        val output = bounded.finish()
        assertEquals(2, output.bins.size)
        assertTrue(output.waveformTruncated)
        assertEquals(30_000L, output.maximumBin!!.startTimeUs)
        assertEquals(0.75, output.maximumBin!!.rmsFullScale, 1e-12)
    }

    @Test fun repeatedStrongestIntervalsRemainBounded() {
        val accumulator = P6RmsTimelineAccumulator(maximumStoredBins = 20)
        repeat(10) { bin -> repeat(10) { frame ->
            val timeUs = (bin * 10 + frame) * 1_000L
            accumulator.observe(timeUs, 0.25, 1_000, 1)
        } }
        val output = accumulator.finish()
        assertEquals(10, output.equalMaximumBinCount)
        assertEquals(8, output.maximumBins.size)
        assertTrue(output.maximumBinsTruncated)
    }

    @Test fun equalSampleRatesAndChunksDoNotChangeTheTenMillisecondStatistic() {
        val whole = ShortArray(100) { if (it in 25..49) 8_192 else -4_096 }
        fun timeline(parts: List<ShortArray>) = BoundedAcousticAnalyzer().analyzeWithRmsTimeline(
            parts.asSequence().mapIndexed { index, part -> P6PcmChunk(index * 25_000L, 1_000, 1, part) },
        ).rmsTimeline
        val single = timeline(listOf(whole))
        val chunked = timeline(whole.toList().chunked(25).map { it.toShortArray() })
        assertEquals(single.bins.size, chunked.bins.size)
        single.bins.zip(chunked.bins).forEach { (a, b) -> assertEquals(a.rmsFullScale, b.rmsFullScale, 1e-12) }
        assertFalse(single.waveformTruncated)
        assertTrue(abs(single.maximumBin!!.rmsFullScale - chunked.maximumBin!!.rmsFullScale) < 1e-12)
    }
}
