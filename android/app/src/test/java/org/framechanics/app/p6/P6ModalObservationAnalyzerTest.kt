package org.framechanics.app.p6

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P6ModalObservationAnalyzerTest {
    @Test fun `damped source-unresolved tone yields bounded frequency and damping observations`() {
        val result = P6ModalObservationAnalyzer(windowFrames = 256, hopFrames = 128, maximumWindows = 96)
            .analyze(toneChunks(listOf(440.0 to 1.0), damping = 3.0))

        val observation = result.observations.maxByOrNull { it.supportingWindowCount }
        requireNotNull(observation)
        assertTrue(observation.frequencyHz in 400.0..480.0)
        assertTrue(observation.lowerFrequencyHz <= 440.0 && observation.upperFrequencyHz >= 440.0)
        assertTrue(requireNotNull(observation.dampingPerSecond) in 1.0..5.0)
        assertTrue("PERSISTENT_SPECTRAL_COMPONENT_SOURCE_UNRESOLVED" in observation.diagnostics)
        assertTrue("MODAL_MASS_AND_WHOLE_OBJECT_MASS_NOT_IDENTIFIABLE_FROM_COMPONENT_ALONE" in observation.diagnostics)
    }

    @Test fun `two persistent peaks remain separate source-unresolved alternatives`() {
        val result = P6ModalObservationAnalyzer(windowFrames = 256, hopFrames = 128, maximumWindows = 96)
            .analyze(toneChunks(listOf(320.0 to 1.0, 960.0 to 0.7), damping = 2.0))

        assertTrue(result.observations.any { it.frequencyHz in 280.0..360.0 })
        assertTrue(result.observations.any { it.frequencyHz in 920.0..1_000.0 })
        assertTrue(result.observations.all { it.diagnostics.contains("PERSISTENT_SPECTRAL_COMPONENT_SOURCE_UNRESOLVED") })
    }

    @Test fun `silence produces no invented modal observation`() {
        val silent = sequenceOf(P6PcmChunk(0L, 8_192, 1, ShortArray(8_192)))
        val result = P6ModalObservationAnalyzer(windowFrames = 256, hopFrames = 128).analyze(silent)

        assertTrue(result.observations.isEmpty())
        assertTrue("NO_PERSISTENT_SPECTRAL_COMPONENT_RETAINED" in result.diagnostics)
        assertNull(result.observations.firstOrNull())
    }

    @Test fun `bounded window budget stops secondary modal coverage explicitly`() {
        val result = P6ModalObservationAnalyzer(windowFrames = 256, hopFrames = 128, maximumWindows = 2)
            .analyze(toneChunks(listOf(440.0 to 1.0), damping = 1.0))

        assertTrue("MODAL_ANALYSIS_WINDOW_BUDGET_REACHED_PARTIAL_COVERAGE" in result.diagnostics)
    }

    @Test fun `budget prevents further decoder traversal`() {
        val samples = ShortArray(256) { index ->
            (0.5 * Short.MAX_VALUE * sin(2.0 * PI * 440.0 * index / 8_192.0)).roundToInt().toShort()
        }
        val chunks = sequence {
            yield(P6PcmChunk(0L, 8_192, 1, samples))
            yield(P6PcmChunk(31_250L, 8_192, 1, samples))
            error("modal analyzer consumed decoded audio after its declared budget")
        }

        val result = P6ModalObservationAnalyzer(windowFrames = 256, hopFrames = 128, maximumWindows = 1).analyze(chunks)

        assertTrue("MODAL_ANALYSIS_WINDOW_BUDGET_REACHED_PARTIAL_COVERAGE" in result.diagnostics)
    }

    private fun toneChunks(tones: List<Pair<Double, Double>>, damping: Double): Sequence<P6PcmChunk> = sequence {
        val sampleRate = 8_192
        val totalFrames = sampleRate * 2
        val chunkFrames = 256
        var start = 0
        while (start < totalFrames) {
            val count = minOf(chunkFrames, totalFrames - start)
            val samples = ShortArray(count) { offset ->
                val time = (start + offset).toDouble() / sampleRate
                val value = tones.sumOf { (frequency, amplitude) -> amplitude * exp(-damping * time) * sin(2.0 * PI * frequency * time) }
                (value.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).roundToInt().toShort()
            }
            yield(P6PcmChunk(start.toLong() * 1_000_000L / sampleRate, sampleRate, 1, samples))
            start += count
        }
    }
}
