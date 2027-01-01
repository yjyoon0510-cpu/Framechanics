package org.framechanics.app.p12

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

class P12MomentumRatioProfileTest {
    @Test fun `independent noisy changes retain interval coverage across ratios and oblique directions`() {
        val random = Random(20261229L)
        var admitted = 0
        var covered = 0
        for (trueRatio in listOf(0.25, 1.0, 4.0)) repeat(100) {
            val angle = random.nextDouble() * 6.283185307179586
            val trueA = doubleArrayOf(45.0 * cos(angle), 45.0 * sin(angle))
            val trueB = doubleArrayOf(-trueRatio * trueA[0], -trueRatio * trueA[1])
            val a = DoubleArray(2) { trueA[it] + random.nextGaussian() * 2.0 }
            val b = DoubleArray(2) { trueB[it] + random.nextGaussian() * 2.0 }
            val estimate = P12MomentumRatioProfile.estimate(a, b, doubleArrayOf(2.0, 2.0), doubleArrayOf(2.0, 2.0))
            if (estimate != null) {
                admitted++
                if (trueRatio in estimate.lower..estimate.upper) covered++
            }
        }
        assertTrue("admitted=$admitted", admitted >= 285)
        assertTrue("covered=$covered/$admitted", covered >= 260)
    }

    @Test fun `weak denominator has no bounded ratio interval`() {
        assertNull(P12MomentumRatioProfile.estimate(
            doubleArrayOf(-0.1, 0.0), doubleArrayOf(0.2, 0.0),
            doubleArrayOf(5.0, 5.0), doubleArrayOf(5.0, 5.0),
        ))
    }

    @Test fun `known opposite changes give a finite symmetric error profile`() {
        val estimate = requireNotNull(P12MomentumRatioProfile.estimate(
            doubleArrayOf(-40.0, -20.0), doubleArrayOf(20.0, 10.0),
            doubleArrayOf(5.0, 5.0), doubleArrayOf(5.0, 5.0),
        ))
        assertEquals(0.5, estimate.ratio, 1e-5)
        assertTrue(estimate.lower < 0.5 && estimate.upper > 0.5)
        assertTrue(estimate.score < 1e-10)
    }
}
