package org.framechanics.app.gate3.hypothesis

import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.gate3Frame
import org.framechanics.app.gate3.syntheticMotionGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityConfidenceAndPruningTest {
    private val frames = (0..6).map(::gate3Frame)

    @Test
    fun `calibration categories distinguish confident uncertain and protected against incorrect confidence`() {
        val unique = listOf(
            syntheticMotionGroup("unique_pre_0", frames[0], 20.0, 30.0, 4.0, "unique_pre_"),
            syntheticMotionGroup("unique_pre_1", frames[1], 24.0, 30.0, 4.0, "unique_pre_"),
            syntheticMotionGroup("unique_pre_2", frames[2], 28.0, 30.0, 4.0, "unique_pre_"),
            syntheticMotionGroup("unique_post_4", frames[4], 36.0, 30.0, 4.0, "unique_post_"),
            syntheticMotionGroup("unique_post_5", frames[5], 40.0, 30.0, 4.0, "unique_post_"),
            syntheticMotionGroup("unique_post_6", frames[6], 44.0, 30.0, 4.0, "unique_post_"),
        )
        val uniqueResult = engine().build(frames, unique, emptyList())
        assertEquals(Gate3Identifiability.WEAKLY_IDENTIFIABLE, uniqueResult.globalIdentityHypotheses.first().identifiability)

        val branched = buildBranchedGroups()
        val uncertain = engine().build(frames, branched, emptyList())
        assertEquals(Gate3Identifiability.NOT_IDENTIFIABLE, uncertain.globalIdentityHypotheses.first().identifiability)

        val scoreGap = uncertain.globalIdentityHypotheses[0].relativeScore - uncertain.globalIdentityHypotheses[1].relativeScore
        assertTrue("provisional scores should actually differ in this guard case", scoreGap > 0.1)
        assertEquals(
            "a clear but uncalibrated score gap must not create incorrect confidence when the graph branches",
            Gate3Identifiability.NOT_IDENTIFIABLE,
            uncertain.globalIdentityHypotheses[0].identifiability,
        )
    }

    @Test
    fun `deterministic pruning keeps full-cardinality top alternatives and records removals`() {
        val configuration = Gate3AnonymousBodyAnalyzer.defaultConfiguration().copy(maximumGlobalHypotheses = 2)
        val groups = buildBranchedGroups(includeThirdBody = true)

        val first = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())
        val second = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())

        assertEquals(first.globalIdentityHypotheses, second.globalIdentityHypotheses)
        assertEquals(first.pruningDiagnostics, second.pruningDiagnostics)
        assertEquals(2, first.globalIdentityHypotheses.size)
        assertTrue(first.globalIdentityHypotheses.all { it.selectedIdentityLinkIds.size == 3 })
        assertTrue(first.pruningDiagnostics.isNotEmpty())
        assertTrue(first.pruningDiagnostics.all { it.reason.contains("LIMIT") })
    }

    private fun engine() = AnonymousBodyHypothesisEngine(Gate3AnonymousBodyAnalyzer.defaultConfiguration())

    private fun buildBranchedGroups(includeThirdBody: Boolean = false) = buildList {
        add(syntheticMotionGroup("pre_a_0", frames[0], 25.0, 50.0, 5.0, "pre_a_"))
        add(syntheticMotionGroup("pre_a_1", frames[1], 30.0, 50.0, 5.0, "pre_a_"))
        add(syntheticMotionGroup("pre_a_2", frames[2], 35.0, 50.0, 5.0, "pre_a_"))
        add(syntheticMotionGroup("pre_b_0", frames[0], 85.0, 50.0, -5.0, "pre_b_"))
        add(syntheticMotionGroup("pre_b_1", frames[1], 80.0, 50.0, -5.0, "pre_b_"))
        add(syntheticMotionGroup("pre_b_2", frames[2], 75.0, 50.0, -5.0, "pre_b_"))
        add(syntheticMotionGroup("post_a_4", frames[4], 45.0, 50.0, 5.0, "post_a_"))
        add(syntheticMotionGroup("post_a_5", frames[5], 50.0, 50.0, 5.0, "post_a_"))
        add(syntheticMotionGroup("post_a_6", frames[6], 55.0, 50.0, 5.0, "post_a_"))
        add(syntheticMotionGroup("post_b_4", frames[4], 65.0, 50.0, -5.0, "post_b_"))
        add(syntheticMotionGroup("post_b_5", frames[5], 60.0, 50.0, -5.0, "post_b_"))
        add(syntheticMotionGroup("post_b_6", frames[6], 55.0, 50.0, -5.0, "post_b_"))
        if (includeThirdBody) {
            add(syntheticMotionGroup("pre_c_0", frames[0], 55.0, 75.0, 0.0, "pre_c_"))
            add(syntheticMotionGroup("pre_c_1", frames[1], 55.0, 75.0, 0.0, "pre_c_"))
            add(syntheticMotionGroup("pre_c_2", frames[2], 55.0, 75.0, 0.0, "pre_c_"))
            add(syntheticMotionGroup("post_c_4", frames[4], 55.0, 75.0, 0.0, "post_c_"))
            add(syntheticMotionGroup("post_c_5", frames[5], 55.0, 75.0, 0.0, "post_c_"))
            add(syntheticMotionGroup("post_c_6", frames[6], 55.0, 75.0, 0.0, "post_c_"))
        }
    }
}
