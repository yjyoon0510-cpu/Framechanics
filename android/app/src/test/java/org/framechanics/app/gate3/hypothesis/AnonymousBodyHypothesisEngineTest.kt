package org.framechanics.app.gate3.hypothesis

import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.contract.MotionSourceRole
import org.framechanics.app.gate3.contract.Tracklet
import org.framechanics.app.gate3.contract.TrackletTerminationReason
import org.framechanics.app.gate3.contract.VisibilityState
import org.framechanics.app.gate3.gate3Frame
import org.framechanics.app.gate3.syntheticMotionGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnonymousBodyHypothesisEngineTest {
    private val configuration = Gate3AnonymousBodyAnalyzer.defaultConfiguration()

    @Test
    fun `open candidate count supports zero one two three and six without identifying scene count`() {
        listOf(0, 1, 2, 3, 6).forEach { count ->
            val frames = listOf(gate3Frame(0), gate3Frame(1), gate3Frame(2))
            val groups = (0 until count).flatMap { body ->
                frames.map { frame ->
                    syntheticMotionGroup(
                        id = "group_${body}_${frame.decoderSequenceIndex}",
                        frame = frame,
                        x = 15.0 + body * 22.0 + frame.decoderSequenceIndex * 2.0,
                        y = 20.0 + (body % 3) * 30.0,
                        dx = 2.0,
                        trackletPrefix = "body_${body}_track_",
                    )
                }
            }

            val result = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())

            assertEquals("count=$count", count, result.bodies.size)
            assertEquals("lower count=$count", 0, result.bodyCountMinimum)
            assertEquals("upper count=$count", count, result.bodyCountMaximum)
            assertEquals(
                if (count == 0) Gate3Identifiability.INSUFFICIENT_DATA else Gate3Identifiability.NOT_IDENTIFIABLE,
                result.bodyCountIdentifiability,
            )
        }
    }

    @Test
    fun `symmetric occlusion retains two global explanations and refuses identity`() {
        val frames = (0..6).map(::gate3Frame)
        val groups = buildList {
            add(syntheticMotionGroup("pre_a_0", frames[0], 30.0, 40.0, 5.0, "pre_a_"))
            add(syntheticMotionGroup("pre_a_1", frames[1], 35.0, 40.0, 5.0, "pre_a_"))
            add(syntheticMotionGroup("pre_a_2", frames[2], 40.0, 40.0, 5.0, "pre_a_"))
            add(syntheticMotionGroup("pre_b_0", frames[0], 100.0, 40.0, -5.0, "pre_b_"))
            add(syntheticMotionGroup("pre_b_1", frames[1], 95.0, 40.0, -5.0, "pre_b_"))
            add(syntheticMotionGroup("pre_b_2", frames[2], 90.0, 40.0, -5.0, "pre_b_"))
            add(syntheticMotionGroup("post_c_5", frames[5], 65.0, 40.0, 0.0, "post_c_"))
            add(syntheticMotionGroup("post_c_6", frames[6], 65.0, 40.0, 0.0, "post_c_"))
            add(syntheticMotionGroup("post_c_7", gate3Frame(7), 65.0, 40.0, 0.0, "post_c_"))
            add(syntheticMotionGroup("post_d_5", frames[5], 65.0, 40.0, 0.0, "post_d_"))
            add(syntheticMotionGroup("post_d_6", frames[6], 65.0, 40.0, 0.0, "post_d_"))
            add(syntheticMotionGroup("post_d_7", gate3Frame(7), 65.0, 40.0, 0.0, "post_d_"))
        }

        val allFrames = frames + gate3Frame(7)
        val result = AnonymousBodyHypothesisEngine(configuration).build(allFrames, groups, emptyList())

        assertEquals(4, result.bodies.size)
        assertTrue(result.identityLinks.size >= 4)
        assertEquals(2, result.globalIdentityHypotheses.size)
        assertTrue(result.globalIdentityHypotheses.all { it.identifiability == Gate3Identifiability.NOT_IDENTIFIABLE })
        assertTrue(result.bodies.all { it.identityIdentifiability == Gate3Identifiability.NOT_IDENTIFIABLE })
        assertTrue(result.bodies.flatMap { it.bodyStates }.any { it.visibilityState == VisibilityState.IDENTITY_AMBIGUOUS })
    }

    @Test
    fun `unique occlusion yields explicit predicted states with nonshrinking intervals`() {
        val frames = (0..7).map(::gate3Frame)
        val groups = listOf(
            syntheticMotionGroup("before_0", frames[0], 20.0, 50.0, 5.0, "before_"),
            syntheticMotionGroup("before_1", frames[1], 25.0, 50.0, 5.0, "before_"),
            syntheticMotionGroup("before_2", frames[2], 30.0, 50.0, 5.0, "before_"),
            syntheticMotionGroup("after_5", frames[5], 45.0, 50.0, 5.0, "after_"),
            syntheticMotionGroup("after_6", frames[6], 50.0, 50.0, 5.0, "after_"),
            syntheticMotionGroup("after_7", frames[7], 55.0, 50.0, 5.0, "after_"),
        )

        val result = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())
        val predecessor = result.bodies.first { body ->
            result.identityLinks.any { it.predecessorBodyHypothesisId == body.bodyHypothesisId }
        }
        val inferred = predecessor.bodyStates.filter { !it.locationObserved }

        assertEquals(2, inferred.size)
        assertTrue(inferred.all { it.visibilityState == VisibilityState.FULLY_OCCLUDED })
        assertTrue(inferred.zipWithNext().all { (a, b) ->
            requireNotNull(b.locationIntervalRadiusPx) >= requireNotNull(a.locationIntervalRadiusPx)
        })
    }

    @Test
    fun `overlapping motion observations remain an explicit merge state`() {
        val frames = (0..2).map(::gate3Frame)
        val groups = frames.map { frame ->
            syntheticMotionGroup(
                "merged_${frame.decoderSequenceIndex}",
                frame,
                70.0,
                50.0,
                2.0,
                "merged_",
                overlap = listOf("competing_group_${frame.decoderSequenceIndex}"),
            )
        }

        val result = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())

        assertTrue(result.bodies.single().bodyStates.all { it.visibilityState == VisibilityState.MERGED_OBSERVATION })
        assertTrue(result.bodies.single().bodyStates.all { it.stateSemantics.contains("NOT_RESOLVED") })
    }

    @Test
    fun `within group coherence does not erase the retained nuisance explanation`() {
        val frames = (0..2).map(::gate3Frame)
        val groups = frames.map { frame ->
            syntheticMotionGroup(
                "uncertain_${frame.decoderSequenceIndex}",
                frame,
                40.0 + frame.decoderSequenceIndex * 3.0,
                45.0,
                3.0,
                "uncertain_track_",
            ).copy(
                coherenceScore = 1.0,
                sourceRoleScores = mapOf(
                    MotionSourceRole.ANONYMOUS_BODY_CANDIDATE to 0.6,
                    MotionSourceRole.NUISANCE_MOTION to 0.6,
                    MotionSourceRole.UNRESOLVED_MOVING_REGION to 1.0,
                ),
            )
        }

        val result = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())
        val body = result.bodies.single()

        assertEquals(0.6, body.membershipScore, 0.0)
        assertEquals(0.6, body.roleScores[MotionSourceRole.NUISANCE_MOTION]!!, 0.0)
        assertEquals(0, result.bodyCountMinimum)
        assertEquals(1, result.bodyCountMaximum)
        assertEquals(Gate3Identifiability.NOT_IDENTIFIABLE, result.bodyCountIdentifiability)
    }

    @Test
    fun `branched groups in one frame become one merged state rather than duplicate body states`() {
        val frames = (0..2).map(::gate3Frame)
        val groups = listOf(
            syntheticMotionGroup("branch_0", frames[0], 40.0, 50.0, 3.0, "branch_track_"),
            syntheticMotionGroup("branch_1_a", frames[1], 43.0, 49.0, 3.0, "branch_track_"),
            syntheticMotionGroup("branch_1_b", frames[1], 44.0, 51.0, 3.0, "branch_track_"),
            syntheticMotionGroup("branch_2", frames[2], 46.0, 50.0, 3.0, "branch_track_"),
        )

        val body = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList()).bodies.single()
        val middle = body.bodyStates.single { it.decodedFrameId == frames[1].decodedFrameId }

        assertEquals(3, body.bodyStates.size)
        assertEquals(VisibilityState.MERGED_OBSERVATION, middle.visibilityState)
        assertEquals(listOf("branch_1_a", "branch_1_b"), middle.supportingMotionGroupIds)
        assertTrue(middle.stateSemantics.contains("NOT_RESOLVED"))
    }

    @Test
    fun `crossing trajectories retain identities through supporting tracklets`() {
        val frames = (0..5).map(::gate3Frame)
        val groups = frames.flatMap { frame ->
            val index = frame.decoderSequenceIndex.toDouble()
            listOf(
                syntheticMotionGroup("a_${frame.decoderSequenceIndex}", frame, 30.0 + 12.0 * index, 50.0, 12.0, "a_track_"),
                syntheticMotionGroup("b_${frame.decoderSequenceIndex}", frame, 90.0 - 12.0 * index, 50.0, -12.0, "b_track_"),
            )
        }

        val result = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())

        assertEquals(2, result.bodies.size)
        result.bodies.forEach { body ->
            assertEquals(1, body.supportingTrackletIds.map { it.substringBeforeLast('_') }.distinct().size)
            assertEquals(Gate3Identifiability.IDENTIFIABLE, body.identityIdentifiability)
        }
        assertTrue(result.identityLinks.isEmpty())
    }

    @Test
    fun `entry exit and prior stationary support have distinct lifecycle semantics`() {
        val frames = (0..4).map(::gate3Frame)
        val entered = listOf(
            syntheticMotionGroup("enter_0", frames[0], 4.0, 30.0, 3.0, "enter_track_"),
            syntheticMotionGroup("enter_1", frames[1], 7.0, 30.0, 3.0, "enter_track_"),
            syntheticMotionGroup("enter_2", frames[2], 10.0, 30.0, 3.0, "enter_track_"),
        )
        val stationaryThenMoving = listOf(
            syntheticMotionGroup("later_2", frames[2], 60.0, 60.0, 2.0, "later_track_"),
            syntheticMotionGroup("later_3", frames[3], 62.0, 60.0, 2.0, "later_track_"),
            syntheticMotionGroup("later_4", frames[4], 64.0, 60.0, 2.0, "later_track_"),
        )
        val supporting = (0 until 4).map { index ->
            Tracklet(
                trackletId = "later_track_$index",
                orderedFeatureObservationIds = listOf("prior_$index", "moving_$index"),
                firstPresentationTimeUs = frames[0].decoderPresentationTimeUs,
                lastPresentationTimeUs = frames[4].decoderPresentationTimeUs,
                observedFrameCount = 5,
                medianVelocityXPxPerSecond = 30.0,
                medianVelocityYPxPerSecond = 0.0,
                trackletQualityScore = 0.8,
                trackletQualitySemantics = "RELATIVE_QUALITY_UNCALIBRATED",
                visibilityState = VisibilityState.VISIBLE,
                terminationReason = TrackletTerminationReason.ACTIVE_AT_RECORDING_END,
                sourceRoleScores = mapOf(MotionSourceRole.UNRESOLVED_MOVING_REGION to 1.0),
                weightSemantics = Gate3WeightSemantics.RELATIVE_SCORE,
            )
        }

        val result = AnonymousBodyHypothesisEngine(configuration).build(
            frames,
            entered + stationaryThenMoving,
            supporting,
        )

        assertTrue(result.bodies.any { it.birthReason.name == "ENTERED_FRAME" })
        assertTrue(result.bodies.any { it.birthReason.name == "NEWLY_MOVING_PRIOR_STATIONARY_SUPPORT" })
    }

    @Test
    fun `temporary feature fragmentation becomes a reconnection alternative not simultaneous duplication`() {
        val frames = (0..7).map(::gate3Frame)
        val groups = listOf(
            syntheticMotionGroup("before_0", frames[0], 30.0, 55.0, 3.0, "shared_before_"),
            syntheticMotionGroup("before_1", frames[1], 33.0, 55.0, 3.0, "shared_before_"),
            syntheticMotionGroup("before_2", frames[2], 36.0, 55.0, 3.0, "shared_before_"),
            syntheticMotionGroup("after_5", frames[5], 45.0, 55.0, 3.0, "shared_after_"),
            syntheticMotionGroup("after_6", frames[6], 48.0, 55.0, 3.0, "shared_after_"),
            syntheticMotionGroup("after_7", frames[7], 51.0, 55.0, 3.0, "shared_after_"),
        )

        val result = AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())

        assertEquals(0, result.bodyCountMinimum)
        assertTrue(result.identityLinks.isNotEmpty())
        assertTrue(result.globalIdentityHypotheses.first().selectedIdentityLinkIds.isNotEmpty())
    }
}
