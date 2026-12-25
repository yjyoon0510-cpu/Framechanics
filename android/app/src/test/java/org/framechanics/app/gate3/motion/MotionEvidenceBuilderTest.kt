package org.framechanics.app.gate3.motion

import org.framechanics.app.gate3.gate3Frame
import org.framechanics.app.gate3.syntheticFeatureLinks
import org.framechanics.app.gate3.contract.GlobalMotionQuality
import org.framechanics.app.gate3.contract.MotionSourceRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionEvidenceBuilderTest {
    @Test
    fun `spatially distributed coherent pan becomes dominant image translation not a body`() {
        val from = gate3Frame(0)
        val to = gate3Frame(1)
        val links = syntheticFeatureLinks(from, to, List(12) { 3.0 to -1.0 })

        val result = MotionEvidenceBuilder().build(listOf(from, to), links)

        assertEquals(GlobalMotionQuality.GOOD, result.globalMotion.single().quality)
        assertEquals(3.0, result.globalMotion.single().translationXPx!!, 0.0)
        assertEquals(-1.0, result.globalMotion.single().translationYPx!!, 0.0)
        assertTrue(result.globalMotion.single().appliedToResidualMotion)
        assertTrue(result.motionGroups.all {
            MotionSourceRole.ANONYMOUS_BODY_CANDIDATE !in it.sourceRoleScores
        })
    }

    @Test
    fun `parallax-like incompatible motions fail the translation quality gate`() {
        val from = gate3Frame(0)
        val to = gate3Frame(1)
        val motions = List(12) { index -> if (index % 2 == 0) 5.0 to 0.0 else -5.0 to 0.0 }

        val result = MotionEvidenceBuilder().build(listOf(from, to), syntheticFeatureLinks(from, to, motions))

        assertEquals(GlobalMotionQuality.POOR, result.globalMotion.single().quality)
        assertFalse(result.globalMotion.single().appliedToResidualMotion)
        assertTrue(result.globalMotion.single().limitations.any { it.contains("parallax") })
        assertTrue(result.motionGroups.isNotEmpty())
        assertTrue(result.motionGroups.all { MotionSourceRole.UNRESOLVED_MOVING_REGION in it.sourceRoleScores })
        assertTrue(result.motionGroups.all { MotionSourceRole.NUISANCE_MOTION in it.sourceRoleScores })
        assertTrue(result.motionGroups.all { MotionSourceRole.ANONYMOUS_BODY_CANDIDATE !in it.sourceRoleScores })
        assertEquals(12, result.motionGroups.single().supportingTrackletIds.size)
    }

    @Test
    fun `poor global motion preserves distinct local flow observations without body admission`() {
        val from = gate3Frame(0)
        val to = gate3Frame(1)
        val links = syntheticFeatureLinks(from, to, List(9) { 0.0 to 0.0 }).mapIndexed { index, link ->
            val x = when {
                index < 4 -> 15.0 + 2.0 * index
                index < 8 -> 105.0 + 2.0 * (index - 4)
                else -> 80.0
            }
            val y = when {
                index < 4 -> 25.0 + index
                index < 8 -> 85.0 + index - 4
                else -> 15.0
            }
            val dx = when {
                index < 4 -> 5.0
                index < 8 -> -5.0
                else -> 0.0
            }
            link.copy(fromXPx = x, fromYPx = y, toXPx = x + dx, toYPx = y)
        }

        val result = MotionEvidenceBuilder().build(listOf(from, to), links)

        assertEquals(GlobalMotionQuality.POOR, result.globalMotion.single().quality)
        assertFalse(result.globalMotion.single().appliedToResidualMotion)
        assertEquals(3, result.motionGroups.size)
        val aggregate = result.motionGroups.single { it.motionGroupId.endsWith("_unresolved_global") }
        val clusters = result.motionGroups.filter { it.motionGroupId.contains("_unresolved_cluster_") }
        assertEquals(links.map { it.trackletId }.toSet(), aggregate.supportingTrackletIds.toSet())
        assertEquals(setOf("tracklet_0", "tracklet_1", "tracklet_2", "tracklet_3"),
            clusters[0].supportingTrackletIds.toSet())
        assertEquals(setOf("tracklet_4", "tracklet_5", "tracklet_6", "tracklet_7"),
            clusters[1].supportingTrackletIds.toSet())
        assertTrue(result.motionGroups.all {
            MotionSourceRole.NUISANCE_MOTION in it.sourceRoleScores &&
                MotionSourceRole.UNRESOLVED_MOVING_REGION in it.sourceRoleScores &&
                MotionSourceRole.ANONYMOUS_BODY_CANDIDATE !in it.sourceRoleScores
        })
        assertTrue(result.motionGroups.all {
            it.coherenceSemantics == "RAW_IMAGE_DISPLACEMENT_COHERENCE_UNCALIBRATED"
        })
    }

    @Test
    fun `localized coherent residual creates anonymous and nuisance alternatives`() {
        val from = gate3Frame(0)
        val to = gate3Frame(1)
        val background = syntheticFeatureLinks(from, to, List(12) { 0.0 to 0.0 })
        val localized = List(4) { index ->
            background[index].copy(
                trackletId = "moving_$index",
                fromFeatureObservationId = "moving_from_$index",
                toFeatureObservationId = "moving_to_$index",
                fromXPx = 60.0 + index * 2,
                fromYPx = 60.0 + index,
                toXPx = 64.0 + index * 2,
                toYPx = 60.0 + index,
            )
        }

        val result = MotionEvidenceBuilder().build(listOf(from, to), background + localized)
        val movingGroup = result.motionGroups.single {
            MotionSourceRole.ANONYMOUS_BODY_CANDIDATE in it.sourceRoleScores
        }

        assertTrue(MotionSourceRole.NUISANCE_MOTION in movingGroup.sourceRoleScores)
        assertEquals(4, movingGroup.supportingTrackletIds.size)
    }
}
