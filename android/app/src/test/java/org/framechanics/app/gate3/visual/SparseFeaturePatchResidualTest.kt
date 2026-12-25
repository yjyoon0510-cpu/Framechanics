package org.framechanics.app.gate3.visual

import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class SparseFeaturePatchResidualTest {
    private val tracker = SparseFeatureTracker(Gate3AnonymousBodyAnalyzer.defaultConfiguration())

    @Test
    fun `single pixel difference has analytic centered energy`() {
        val first = GrayFrame(25, 25, ByteArray(25 * 25) { 100.toByte() })
        val secondPixels = first.pixels.copyOf()
        secondPixels[12 * 25 + 12] = 101.toByte()
        val second = GrayFrame(25, 25, secondPixels)
        val count = 49.0
        val expected = (count - 1.0) / (count * count * 255.0 * 255.0)

        assertEquals(expected, tracker.patchResidual(first, second, 12, 12, 12, 12)!!, 1e-18)
        assertNull(tracker.patchResidual(first, second, 2, 12, 12, 12))
    }

    @Test
    fun `uniform code offset has exactly zero centered energy`() {
        val firstPixels = ByteArray(25 * 25) { offset -> (40 + offset % 161).toByte() }
        val secondPixels = ByteArray(25 * 25) { offset ->
            ((firstPixels[offset].toInt() and 0xff) + 17).toByte()
        }
        val first = GrayFrame(25, 25, firstPixels)
        val second = GrayFrame(25, 25, secondPixels)

        assertEquals(0.0, tracker.patchResidual(first, second, 12, 12, 12, 12)!!, 0.0)
    }

    @Test
    fun `integer sufficient statistics agree with the prior two pass reference`() {
        val random = Random(6281)
        repeat(200) { case ->
            val firstPixels = ByteArray(30 * 30) { random.nextInt(256).toByte() }
            val secondPixels = ByteArray(30 * 30) { offset ->
                if (case % 4 == 0) ((firstPixels[offset].toInt() and 0xff) + 17).coerceAtMost(255).toByte()
                else if (case % 4 == 1) firstPixels[offset]
                else random.nextInt(256).toByte()
            }
            val first = GrayFrame(30, 30, firstPixels)
            val second = GrayFrame(30, 30, secondPixels)
            val x = 4 + random.nextInt(22)
            val y = 4 + random.nextInt(22)
            val tx = 4 + random.nextInt(22)
            val ty = 4 + random.nextInt(22)

            val expected = twoPassReference(first, second, x, y, tx, ty)
            val actual = tracker.patchResidual(first, second, x, y, tx, ty)!!

            assertEquals("case=$case", expected, actual, 2e-15)
        }
    }

    private fun twoPassReference(
        first: GrayFrame,
        second: GrayFrame,
        x: Int,
        y: Int,
        tx: Int,
        ty: Int,
    ): Double {
        val radius = 3
        val count = 49
        var firstMean = 0.0
        var secondMean = 0.0
        for (dy in -radius..radius) for (dx in -radius..radius) {
            firstMean += first.value(x + dx, y + dy)
            secondMean += second.value(tx + dx, ty + dy)
        }
        firstMean /= count
        secondMean /= count
        var squared = 0.0
        for (dy in -radius..radius) for (dx in -radius..radius) {
            val difference = (first.value(x + dx, y + dy) - firstMean) -
                (second.value(tx + dx, ty + dy) - secondMean)
            squared += difference * difference
        }
        return squared / count / (255.0 * 255.0)
    }
}
