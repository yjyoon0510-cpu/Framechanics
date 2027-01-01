package org.framechanics.app.p12

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Conditional two-body ratio from noisy planar velocity changes. For each trial r = mA/mB,
 * the unobserved true changes are profiled out of r*deltaA + deltaB = 0. This gives
 * sum((r*a+b)^2/(r^2*varA+varB)) over the two image axes. The profile interval assumes
 * independent Gaussian fit errors and a fixed isolated/common-plane branch; it does not
 * account for an unknown external impulse or model/identity uncertainty.
 */
internal object P12MomentumRatioProfile {
    data class Result(val ratio: Double, val lower: Double, val upper: Double, val score: Double)

    fun estimate(a: DoubleArray, b: DoubleArray, sigmaA: DoubleArray, sigmaB: DoubleArray): Result? {
        if (listOf(a, b, sigmaA, sigmaB).any { it.size != 2 || it.any { value -> !value.isFinite() } } ||
            sigmaA.any { it <= 0.0 } || sigmaB.any { it <= 0.0 }
        ) return null
        val magnitudeA = sqrt(a.sumOf { it * it })
        val magnitudeB = sqrt(b.sumOf { it * it })
        if (magnitudeA <= 0.0 || magnitudeB <= 0.0) return null
        val center = ln(magnitudeB / magnitudeA)
        if (!center.isFinite()) return null
        val minimum = center - LOG_SPAN
        val step = 2.0 * LOG_SPAN / GRID_STEPS
        fun score(logRatio: Double): Double {
            val ratio = exp(logRatio)
            var total = 0.0
            for (axis in 0..1) {
                val residual = ratio * a[axis] + b[axis]
                val variance = ratio * ratio * sigmaA[axis] * sigmaA[axis] + sigmaB[axis] * sigmaB[axis]
                total += residual * residual / variance
            }
            return total
        }
        val grid = DoubleArray(GRID_STEPS + 1) { score(minimum + it * step) }
        val smallest = grid.indices.minByOrNull { grid[it] } ?: return null
        if (smallest == 0 || smallest == GRID_STEPS) return null
        // Refine the selected basin without assuming an exact closed form for anisotropic errors.
        var left = minimum + (smallest - 1) * step
        var right = minimum + (smallest + 1) * step
        repeat(72) {
            val oneThird = (right - left) / 3.0
            val first = left + oneThird
            val second = right - oneThird
            if (score(first) <= score(second)) right = second else left = first
        }
        val optimum = (left + right) / 2.0
        val minimumScore = score(optimum)
        if (!minimumScore.isFinite()) return null
        val cutoff = minimumScore + PROFILE_95_DELTA
        // An interval reaching either search boundary is unresolved, never clipped and reported.
        val lowerIndex = (0 until smallest).lastOrNull { grid[it] >= cutoff } ?: return null
        val upperIndex = (smallest + 1..GRID_STEPS).firstOrNull { grid[it] >= cutoff } ?: return null
        // A disconnected admissible set cannot be summarized by one narrow interval.
        if ((0 until lowerIndex).any { grid[it] <= cutoff } ||
            (upperIndex + 1..GRID_STEPS).any { grid[it] <= cutoff }) return null
        fun crossing(low: Double, high: Double, rising: Boolean): Double {
            var l = low
            var h = high
            repeat(72) {
                val mid = (l + h) / 2.0
                if (score(mid) >= cutoff) {
                    if (rising) h = mid else l = mid
                } else {
                    if (rising) l = mid else h = mid
                }
            }
            return (l + h) / 2.0
        }
        // On the lower side the score falls with increasing log ratio; on the upper it rises.
        val lower = crossing(minimum + lowerIndex * step, minimum + (lowerIndex + 1) * step, false)
        val upper = crossing(minimum + (upperIndex - 1) * step, minimum + upperIndex * step, true)
        val estimate = exp(optimum)
        val lowerRatio = exp(lower)
        val upperRatio = exp(upper)
        if (!estimate.isFinite() || !lowerRatio.isFinite() || !upperRatio.isFinite() ||
            lowerRatio <= 0.0 || !(lowerRatio < estimate && estimate < upperRatio)
        ) return null
        return Result(estimate, lowerRatio, upperRatio, minimumScore)
    }

    private const val GRID_STEPS = 400
    private const val LOG_SPAN = 13.815510557964274 // Six decades on either side of measured change ratio.
    private const val PROFILE_95_DELTA = 3.841458820694124 // Chi-square(1) 95% profile cutoff.
}
