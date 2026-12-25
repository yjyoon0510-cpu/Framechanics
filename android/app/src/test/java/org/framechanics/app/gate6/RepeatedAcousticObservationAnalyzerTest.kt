package org.framechanics.app.gate6

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatedAcousticObservationAnalyzerTest {
    private val analyzer = RepeatedAcousticObservationAnalyzer()
    private val rate = 4096

    @Test fun `repeated damped tone forms one unassigned repeated mode`() {
        val result = analyzer.analyze(listOf(
            window("w1", dampedTone(512.0, 3.0)), window("w2", dampedTone(512.0, 3.2)), window("w3", dampedTone(512.0, 2.8)),
        ), rate)
        val mode = result.repeatedModes.single()
        assertEquals(512.0, mode.frequencyHz, 4.0)
        assertEquals(listOf("w1", "w2", "w3"), mode.supportingWindowIds)
        assertTrue(mode.dampingPerSecond!! > 0.0)
        assertTrue(mode.sourceAlternatives.contains(AcousticSourceAlternative.UNRELATED_ENVIRONMENT_CANDIDATE))
    }

    @Test fun `repeated two-tone mixture retains both alternatives`() {
        val result = analyzer.analyze(listOf(window("w1", twoTone()), window("w2", twoTone()), window("w3", twoTone())), rate)
        assertTrue(result.repeatedModes.any { kotlin.math.abs(it.frequencyHz - 512.0) <= 4.0 })
        assertTrue(result.repeatedModes.any { kotlin.math.abs(it.frequencyHz - 768.0) <= 4.0 })
    }

    @Test fun `changing synthetic speech noise proxy refuses a repeated mode`() {
        val random = Random(6_101)
        val windows = listOf(340.0, 620.0, 980.0).mapIndexed { index, frequency ->
            val samples = DoubleArray(1024) { sample ->
                .7 * sin(2 * PI * frequency * sample / rate) + .2 * sin(2 * PI * (frequency + 84.0) * sample / rate) + random.nextDouble(-.05, .05)
            }
            RepeatedAcousticWindow("speech_$index", samples, declaredContaminationPresent = true)
        }
        val result = analyzer.analyze(windows, rate)
        assertTrue(result.repeatedModes.isEmpty())
        assertTrue(result.diagnostics.contains("DECLARED_CONTAMINATION_SOURCE_UNRESOLVED"))
        assertTrue(result.diagnostics.contains("NO_REPEATED_MODAL_CANDIDATE"))
    }

    @Test fun `single repeated window refuses aggregation`() {
        val result = analyzer.analyze(listOf(window("w1", dampedTone(512.0, 3.0))), rate)
        assertTrue(result.repeatedModes.isEmpty())
        assertTrue(result.diagnostics.contains("INSUFFICIENT_REPEATED_AUDIO_SUPPORT"))
    }

    private fun window(id: String, samples: DoubleArray) = RepeatedAcousticWindow(id, samples)
    private fun dampedTone(frequency: Double, damping: Double) = DoubleArray(1024) { index -> exp(-damping * index / rate) * sin(2 * PI * frequency * index / rate) }
    private fun twoTone() = DoubleArray(1024) { index -> sin(2 * PI * 512 * index / rate) + .7 * sin(2 * PI * 768 * index / rate) }
}
