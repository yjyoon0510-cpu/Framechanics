package org.framechanics.app.gate3.visual

import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.framechanics.app.gate3.SyntheticBodyRaster
import org.framechanics.app.gate3.gate3Frame
import org.framechanics.app.gate3.texturedFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class SparseFeatureTrackerTest {
    private val configuration = Gate3AnonymousBodyAnalyzer.defaultConfiguration().copy(
        maximumAnalysisWidthPx = 160,
        maximumAnalysisHeightPx = 120,
        maximumFeatureCount = 48,
    )

    @Test
    fun `known translation links persistent features within frozen localization tolerance`() {
        val frameCount = 2
        val frames = (0 until frameCount).asSequence().map { index ->
            texturedFrame(index, globalX = index * 2, globalY = index)
        }

        val result = SparseFeatureTracker(configuration).track(frames)
        val xErrors = result.links.map { abs((it.toXPx - it.fromXPx) - 2.0) }.sorted()
        val yErrors = result.links.map { abs((it.toYPx - it.fromYPx) - 1.0) }.sorted()
        val localizationErrors = result.links.map {
            hypot((it.toXPx - it.fromXPx) - 2.0, (it.toYPx - it.fromYPx) - 1.0)
        }.sorted()
        val correctLinks = localizationErrors.count { it <= 2.5 }
        val expectedCleanLinks = result.featureObservations.count { it.decodedFrameId == "frame_0" }
        val linkRecall = correctLinks.toDouble() / expectedCleanLinks
        val falseLinkFraction = (result.links.size - correctLinks).toDouble() / result.links.size

        assertTrue(result.links.isNotEmpty())
        assertTrue(xErrors[xErrors.size / 2] <= 1.0)
        assertTrue(yErrors[yErrors.size / 2] <= 1.0)
        assertTrue("median=${localizationErrors[localizationErrors.size / 2]}", localizationErrors[localizationErrors.size / 2] <= 1.0)
        assertTrue("p95=${localizationErrors[(localizationErrors.size * 0.95).toInt().coerceAtMost(localizationErrors.lastIndex)]}",
            localizationErrors[(localizationErrors.size * 0.95).toInt().coerceAtMost(localizationErrors.lastIndex)] <= 2.5)
        assertTrue("linkRecall=$linkRecall", linkRecall >= 0.90)
        assertTrue("falseLinkFraction=$falseLinkFraction", falseLinkFraction <= 0.05)
        assertTrue(result.tracklets.any { it.observedFrameCount == frameCount })
    }

    @Test
    fun `tracking output is deterministic including tie ordering`() {
        val frames = (0 until 5).map { texturedFrame(it, globalX = it) }
        val tracker = SparseFeatureTracker(configuration)

        val first = tracker.track(frames.asSequence())
        val second = tracker.track(frames.asSequence())

        assertEquals(first.featureObservations, second.featureObservations)
        assertEquals(first.tracklets, second.tracklets)
        assertEquals(first.links, second.links)
    }

    @Test
    fun `feature admission retains spatial evidence outside dominant texture cell`() {
        val width = 160
        val height = 120
        val pixels = ByteArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            val dominant = x < width / 4 && y < height / 3
            val amplitude = if (dominant) 120 else 38
            val sign = if (((x / 3) xor (y / 3)) and 1 == 0) -1 else 1
            pixels[y * width + x] = (128 + sign * amplitude).coerceIn(0, 255).toByte()
        }
        val balancedConfiguration = configuration.copy(maximumFeatureCount = 12, pyramidLevels = 1)

        val result = SparseFeatureTracker(balancedConfiguration).track(
            sequenceOf(TrackingFrameInput(gate3Frame(0, width, height), GrayFrame(width, height, pixels))),
        )
        val observations = result.featureObservations
        val occupiedCells = observations.map { observation ->
            val column = (observation.xPx * 4 / width).toInt().coerceIn(0, 3)
            val row = (observation.yPx * 3 / height).toInt().coerceIn(0, 2)
            row * 4 + column
        }.toSet()

        assertEquals(12, observations.size)
        assertTrue("occupiedCells=$occupiedCells", occupiedCells.size >= 8)
        assertTrue(observations.any { it.xPx >= width / 2.0 })
        assertTrue(observations.any { it.yPx >= height / 2.0 })
    }

    @Test
    fun `three-level tracker admits patch-valid border texture and links its translation`() {
        val width = 160
        val height = 120
        fun frame(index: Int): TrackingFrameInput {
            val shift = index * 2
            val pixels = ByteArray(width * height) { offset ->
                val x = offset % width - shift
                val y = offset / width
                if (x in 8..31 && y in 8..31) {
                    ((x * 73 + y * 151 + x * y * 17) xor (x * 31 shl 2)).toByte()
                } else {
                    128.toByte()
                }
            }
            return TrackingFrameInput(gate3Frame(index, width, height), GrayFrame(width, height, pixels))
        }

        val result = SparseFeatureTracker(configuration).track(sequenceOf(frame(0), frame(1)))
        val borderFeatures = result.featureObservations.filter {
            it.decodedFrameId == gate3Frame(0, width, height).decodedFrameId &&
                it.xPx < 32.0 && it.yPx < 32.0
        }
        val correctBorderLinks = result.links.filter {
            it.fromXPx < 32.0 && it.fromYPx < 32.0 &&
                abs((it.toXPx - it.fromXPx) - 2.0) <= 1.0 &&
                abs(it.toYPx - it.fromYPx) <= 1.0
        }

        assertTrue("borderFeatures=${borderFeatures.size}", borderFeatures.isNotEmpty())
        assertTrue("correctBorderLinks=${correctBorderLinks.size}", correctBorderLinks.isNotEmpty())
        assertTrue(result.featureObservations.filter { it.decodedFrameId == "frame_0" }
            .all { it.xPx in 12.0..147.0 && it.yPx in 12.0..107.0 })
    }

    @Test
    fun `streaming session retains only bounded raster scratch estimate`() {
        val tracker = SparseFeatureTracker(configuration)
        val session = tracker.newStreamingSession()
        (0 until 20).forEach { index ->
            session.accept(
                texturedFrame(
                    index,
                    bodies = listOf(SyntheticBodyRaster(30.0, 50.0, 2.0, 0.0)),
                ),
            )
        }

        val result = session.finish()

        assertTrue(result.maximumEstimatedScratchBytes <= 160L * 120L * 3L)
        assertTrue(result.featureObservations.isNotEmpty())
    }
}
