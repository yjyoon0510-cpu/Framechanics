package org.framechanics.app.p6

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class P7BoundedTwoPassPlannerTest {
    @Test fun visualWindowsDependOnlyOnVideoCandidatesNotShiftedAudioCandidates() {
        val planner = P7BoundedTwoPassPlanner()
        val video = listOf(P7VisualScanCandidate("visual_a", 1_500_000, 0.8))
        val audioA = listOf(P6AcousticTransient("audio_a", 1_500_000, 1_490_000, 1_510_000, 0.8, 12.0, 0.5, 0.2, 0.4, false, 1000.0, emptyList()))
        val audioB = listOf(P6AcousticTransient("audio_b", 1_900_000, 1_890_000, 1_910_000, 0.8, 12.0, 0.5, 0.2, 0.4, false, 1000.0, emptyList()))
        val visualWindows = planner.planVisualOnly(3_000_000, video)
        assertEquals(visualWindows, planner.planVisualOnly(3_000_000, video))
        val activityWindow = visualWindows.single { "visual_a" in it.visualCandidateIds }
        assertEquals(1_000_000L, activityWindow.lowerTimeUs)
        assertEquals(2_000_000L, activityWindow.upperTimeUs)
        assertTrue(visualWindows.all { it.audioCandidateIds.isEmpty() })
        val audioWindowA = planner.plan(3_000_000, audioA, emptyList()).single()
        val audioWindowB = planner.plan(3_000_000, audioB, emptyList()).single()
        assertEquals(400_000L, audioWindowB.lowerTimeUs - audioWindowA.lowerTimeUs)
    }
    @Test
    fun `long timeline descriptor produces bounded focused windows without media allocation`() {
        val planner = P7BoundedTwoPassPlanner(maximumWindows = 3)
        val audio = (1..50).map { index -> candidate("a$index", index * 10_000_000L) }

        val windows = planner.plan(3_600_000_000L, audio, emptyList())

        assertEquals(3, windows.size)
        assertTrue(windows.all { it.upperTimeUs - it.lowerTimeUs <= 1_000_000L })
        assertTrue(windows.all { "AUDIO_ONLY_FOCUSED_WINDOW" in it.diagnostics })
    }

    @Test
    fun `nearby audio and visual candidates merge while missing audio leaves visual path valid`() {
        val windows = P7BoundedTwoPassPlanner().plan(
            5_000_000L,
            listOf(candidate("audio", 2_000_000L)),
            listOf(P7VisualScanCandidate("visual", 2_100_000L, 0.6)),
        )

        assertEquals(1, windows.size)
        assertEquals(listOf("audio"), windows.single().audioCandidateIds)
        assertEquals(listOf("visual"), windows.single().visualCandidateIds)
    }

    @Test
    fun `visual only coverage fills a long activity gap without assigning motion evidence`() {
        val planner = P7BoundedTwoPassPlanner()
        val activity = listOf(
            P7VisualScanCandidate("early", 280_000L, 0.8),
            P7VisualScanCandidate("late", 2_140_000L, 0.7),
        )

        val windows = planner.planVisualOnly(2_400_000L, activity)
        val coverage = windows.single { "VISUAL_COVERAGE_ONLY_WINDOW" in it.diagnostics }

        assertTrue(coverage.lowerTimeUs <= 1_020_000L)
        assertTrue(coverage.upperTimeUs >= 1_020_000L)
        assertTrue(coverage.audioCandidateIds.isEmpty())
        assertTrue(coverage.visualCandidateIds.isEmpty())
        assertTrue("NOT_A_MOTION_OR_BODY_DETECTION" in coverage.diagnostics)
        assertEquals(windows, planner.planVisualOnly(2_400_000L, activity))

        val capped = P7BoundedTwoPassPlanner(maximumWindows = 1).planVisualOnly(2_400_000L, activity)
        assertEquals(1, capped.size)
        assertTrue(capped.single().diagnostics.contains("VISUAL_COVERAGE_CAP_REACHED_UNSAMPLED_GAP"))
    }

    private fun candidate(id: String, center: Long) = P6AcousticTransient(id, center, center - 20_000L, center + 20_000L, 0.5, 12.0, 0.2, 0.2, 0.2, false, 1_000.0, emptyList())
}
