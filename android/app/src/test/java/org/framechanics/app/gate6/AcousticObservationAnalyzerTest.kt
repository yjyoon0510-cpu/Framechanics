package org.framechanics.app.gate6

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AcousticObservationAnalyzerTest {
    private val analyzer = AcousticObservationAnalyzer()
    @Test fun `damped tone yields modal candidate without contact conclusion`() {
        val rate = 4096
        val samples = DoubleArray(1024) { i -> exp(-3.0 * i / rate) * sin(2 * PI * 512 * i / rate) }
        val result = analyzer.analyze(samples, rate)
        assertEquals(512.0, result.modes.single().frequencyHz, 4.0)
        assertTrue(result.modes.single().dampingPerSecond!! > 0.0)
        assertTrue(result.modes.single().sourceAlternatives.contains(AcousticSourceAlternative.UNRELATED_ENVIRONMENT_CANDIDATE))
    }
    @Test fun `silence refuses modal claim`() {
        val result = analyzer.analyze(DoubleArray(128), 4000)
        assertTrue(result.modes.isEmpty())
        assertTrue(result.diagnostics.contains("NO_STABLE_MODAL_CANDIDATE"))
    }
    @Test fun `two-tone mixture retains both local components without assigning either to a body`() {
        val rate = 4096
        val samples = DoubleArray(1024) { i ->
            sin(2 * PI * 512 * i / rate) + 0.7 * sin(2 * PI * 768 * i / rate)
        }

        val result = analyzer.analyze(samples, rate)

        assertTrue(result.modes.any { kotlin.math.abs(it.frequencyHz - 512.0) <= 4.0 })
        assertTrue(result.modes.any { kotlin.math.abs(it.frequencyHz - 768.0) <= 4.0 })
        assertTrue(result.modes.all { it.sourceAlternatives.contains(AcousticSourceAlternative.SUPPORT_OR_ROOM_CANDIDATE) })
        assertTrue(result.modes.all { it.dampingPerSecond == null })
        assertTrue(result.diagnostics.contains("PER_COMPONENT_DAMPING_NOT_IDENTIFIABLE_IN_SPECTRAL_MIXTURE"))
    }

    @Test fun `repeated identical local observations are deterministic`() {
        val rate = 4096
        val samples = DoubleArray(1024) { i -> sin(2 * PI * 640 * i / rate) }

        val first = analyzer.analyze(samples, rate)
        val second = analyzer.analyze(samples, rate)

        assertEquals(first, second)
    }
    @Test fun `seeded exact-bin tones are retained as local observations`() {
        val rate = 4096
        val random = Random(6_001)
        repeat(16) {
            val frequency = random.nextInt(2, 160) * 4.0
            val samples = DoubleArray(1024) { index -> sin(2 * PI * frequency * index / rate) }
            val result = analyzer.analyze(samples, rate)
            assertTrue("frequency=$frequency modes=${result.modes}", result.modes.any { kotlin.math.abs(it.frequencyHz - frequency) <= 4.0 })
            assertTrue(result.modes.all { it.sourceAlternatives.contains(AcousticSourceAlternative.UNRELATED_ENVIRONMENT_CANDIDATE) })
        }
    }

    @Test fun `unrelated transient is not attributed to the retained local tone`() {
        val rate = 4096
        val samples = DoubleArray(1024) { index -> sin(2 * PI * 512 * index / rate) }
        samples[320] += 50.0
        val result = analyzer.analyze(samples, rate)
        assertTrue(result.transients.isNotEmpty())
        assertTrue(result.modes.any { kotlin.math.abs(it.frequencyHz - 512.0) <= 4.0 })
        assertTrue(result.modes.all { it.sourceAlternatives.contains(AcousticSourceAlternative.UNRELATED_ENVIRONMENT_CANDIDATE) })
    }
}
