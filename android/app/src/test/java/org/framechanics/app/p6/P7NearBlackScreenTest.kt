package org.framechanics.app.p6

import org.junit.Assert.assertEquals
import org.junit.Test

class P7NearBlackScreenTest {
    @Test fun nearBlackCaptureRefusesVisualMotion() {
        // Sampled P99 code values from the preserved RC1 dark Camera2 recording were <= 15.
        assertEquals(
            P7VisualSignalStatus.NEAR_BLACK_UNINFORMATIVE,
            P7NearBlackScreen.status(listOf(6, 15, 15, 14, 15, 15, 15, 15)),
        )
    }

    @Test fun exposedFramesAndIncompleteSamplingDoNotTriggerThisNarrowRefusal() {
        assertEquals(P7VisualSignalStatus.NOT_NEAR_BLACK, P7NearBlackScreen.status(listOf(8, 9, 142, 10)))
        assertEquals(P7VisualSignalStatus.UNASSESSED, P7NearBlackScreen.status(listOf(8, 9, 10)))
    }

    @Test fun isolatedBrightOutlierDoesNotMakeBlackNoiseTrackable() {
        val histogram = IntArray(256)
        histogram[8] = 990
        histogram[200] = 10
        assertEquals(8, P7NearBlackScreen.upperCode(histogram, 1_000))
        histogram[8] = 989
        histogram[200] = 11
        assertEquals(200, P7NearBlackScreen.upperCode(histogram, 1_000))
    }
}
