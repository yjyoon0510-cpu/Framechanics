package org.framechanics.app.p23

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P23DominantMotionAssemblerTest {
    @Test fun `optional stage audit leaves the scientific result unchanged`() {
        val links = sequence(includeCompetitor = true)
        var audit: P23AssemblyStageAudit? = null
        val withAudit = P23DominantMotionAssembler(auditSink = { audit = it }).reconstruct(links)
        val withoutAudit = P23DominantMotionAssembler().reconstruct(links)

        assertEquals(withoutAudit, withAudit)
        assertTrue(requireNotNull(audit).residualRegions.isNotEmpty())
        assertEquals(5, requireNotNull(audit).frameResiduals.size)
        assertTrue(requireNotNull(audit).frameResiduals.all { frame ->
            frame.modelStatus == "AFFINE_RESIDUALS_COMPUTED" &&
                frame.featureResiduals.count { it.aboveOutlierThreshold } >= 4 &&
                frame.featureResiduals.all { it.aboveOutlierThreshold ==
                    (it.residualPx > requireNotNull(frame.outlierThresholdPx)) }
        })
        assertEquals(withAudit.anonymousCandidates.map { it.track.trackId }.toSet(),
            requireNotNull(audit).eligibleTrackIdsBeforeAxisFit.toSet())
    }

    @Test fun `retains one spatially coherent region whose motion differs from affine background`() {
        val result = P23DominantMotionAssembler().reconstruct(sequence(includeCompetitor = false))

        assertNotNull(result.track)
        assertEquals(5, result.track!!.samples.size)
        assertTrue(result.displacementPx!! > 20.0)
        assertTrue(result.velocityX!!.velocityPxPerSecond > 100.0)
        assertTrue(result.diagnostics.contains("P23_DOMINANT_COHERENT_FEATURE_REGION_RETAINED"))
    }

    @Test fun `refuses two comparably supported moving regions`() {
        val result = P23DominantMotionAssembler().reconstruct(sequence(includeCompetitor = true))

        assertNull(result.track)
        assertTrue(result.diagnostics.contains("P23_MULTIPLE_COMPARABLE_MOTION_REGIONS_UNRESOLVED"))
        assertEquals(2, result.anonymousCandidates.size)
        assertTrue(result.anonymousCandidates.all { candidate -> candidate.track.diagnostics.none { it == "P23_REGION_ASSOCIATION_NEAR_TIE" } })
        assertTrue(result.anonymousCandidates.all { candidate -> candidate.displacementPx > 20.0 })
    }

    @Test fun `refuses residual cluster without temporal support`() {
        val result = P23DominantMotionAssembler().reconstruct(sequence(includeCompetitor = false).take(2 * 16))

        assertNull(result.track)
        assertTrue(result.diagnostics.contains("P23_NO_TEMPORALLY_COHERENT_DOMINANT_MOTION_REGION"))
    }

    @Test fun `keeps a fast residual region through a PTS velocity-predicted association`() {
        val links = buildList {
            val positions = listOf(25.0, 67.0, 109.0, 151.0, 193.0)
            positions.forEachIndexed { frame, x ->
                val from = frame * 33_333L
                val to = from + 33_333L
                listOf(15.0 to 20.0, 55.0 to 20.0, 95.0 to 20.0, 135.0 to 20.0, 15.0 to 100.0, 55.0 to 100.0, 95.0 to 100.0, 135.0 to 100.0, 15.0 to 150.0, 55.0 to 150.0, 95.0 to 150.0, 135.0 to 150.0).forEachIndexed { index, (bx, by) ->
                    add(P23FeatureLink(from, to, bx, by, bx + 1.0, by + 0.4, 1.0, "background_$index"))
                }
                fastMovingCluster(from, to, x, 70.0, "fast").forEach(::add)
            }
        }

        val result = P23DominantMotionAssembler().reconstruct(links)

        assertNotNull(result.track)
        assertEquals(5, result.track!!.samples.size)
        assertTrue(result.track!!.diagnostics.contains("P26_PTS_PREDICTED_ONE_TO_ONE_REGION_ASSOCIATION"))
        assertTrue(result.velocityX!!.velocityPxPerSecond > 500.0)
    }

    private fun sequence(includeCompetitor: Boolean): List<P23FeatureLink> = buildList {
        repeat(5) { frame ->
            val from = frame * 33_333L
            val to = from + 33_333L
            // Static-scene features have a small affine image flow from camera motion.
            listOf(15.0 to 20.0, 55.0 to 20.0, 95.0 to 20.0, 135.0 to 20.0, 15.0 to 100.0, 55.0 to 100.0, 95.0 to 100.0, 135.0 to 100.0, 15.0 to 150.0, 55.0 to 150.0, 95.0 to 150.0, 135.0 to 150.0).forEachIndexed { index, (x, y) ->
                add(P23FeatureLink(from, to, x, y, x + 1.0 + y * 0.01, y + 0.4, 1.0, "background_$index"))
            }
            movingCluster(from, to, 25.0 + frame * 6.0, 70.0, "primary").forEach { add(it) }
            if (includeCompetitor) movingCluster(from, to, 125.0 - frame * 6.0, 145.0, "secondary").forEach { add(it) }
        }
    }

    private fun movingCluster(from: Long, to: Long, x: Double, y: Double, prefix: String): List<P23FeatureLink> =
        listOf(-3.0 to -3.0, 3.0 to -3.0, -3.0 to 3.0, 3.0 to 3.0).mapIndexed { index, (dx, dy) ->
            P23FeatureLink(from, to, x + dx, y + dy, x + dx + 6.0, y + dy + 2.0, 1.5, "$prefix$index")
        }

    private fun fastMovingCluster(from: Long, to: Long, x: Double, y: Double, prefix: String): List<P23FeatureLink> =
        listOf(-3.0 to -3.0, 3.0 to -3.0, -3.0 to 3.0, 3.0 to 3.0).mapIndexed { index, (dx, dy) ->
            P23FeatureLink(from, to, x + dx, y + dy, x + dx + 42.0, y + dy + 2.0, 1.5, "$prefix$index")
        }
}
