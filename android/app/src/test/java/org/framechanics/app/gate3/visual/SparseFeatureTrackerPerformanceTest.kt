package org.framechanics.app.gate3.visual

import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.framechanics.app.gate3.SyntheticBodyRaster
import org.framechanics.app.gate3.texturedFrame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

class SparseFeatureTrackerPerformanceTest {
    @Test
    fun `frozen host envelope processes ninety 320 by 180 frames within runtime and scratch limits`() {
        val frames = (0 until 90).map { index ->
            texturedFrame(
                index,
                width = 320,
                height = 180,
                globalX = index % 6,
                bodies = listOf(
                    SyntheticBodyRaster(35.0, 55.0, 2.0, 0.0),
                    SyntheticBodyRaster(260.0, 120.0, -1.5, 0.0),
                ),
            )
        }
        lateinit var result: SparseTrackingOutput

        val elapsed = measureTimeMillis {
            result = SparseFeatureTracker(Gate3AnonymousBodyAnalyzer.defaultConfiguration()).track(frames.asSequence())
        }

        assertTrue("elapsed=$elapsed ms", elapsed <= 10_000L)
        assertTrue(result.maximumEstimatedScratchBytes <= 96L * 1024L * 1024L)
    }
}
