package org.framechanics.app.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimestampDiagnosticsAccumulatorTest {
    @Test
    fun `records monotonicity defects without repairing observations`() {
        val accumulator = TimestampDiagnosticsAccumulator(
            expectedMonotonic = true,
            discontinuityThresholdNanos = 10,
        )
        listOf(100L, 105L, 105L, 90L, 120L).forEach(accumulator::observe)

        val result = accumulator.snapshot()
        assertEquals(5L, result.sampleCount)
        assertEquals(100L, result.firstTimestamp)
        assertEquals(120L, result.lastTimestamp)
        assertEquals(1L, result.duplicateCount)
        assertEquals(1L, result.reversalCount)
        assertEquals(1L, result.discontinuityCount)
        assertTrue(result.expectedMonotonic == true)
    }
}
