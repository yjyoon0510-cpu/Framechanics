package org.framechanics.app.production

import org.framechanics.app.gate4.worldstate.GeneralizedGate4ToGate5HandoffFactory
import org.framechanics.app.result.ScientificResourceBudget
import org.framechanics.app.worldstate.WorldStateLineageExecutor
import org.framechanics.app.worldstate.WorldStateSyntheticFixture
import org.framechanics.app.worldstate.WorldTrackSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Production bridge contract: a lineage-bound world mixture can reach Gate 4 without promoting
 * image-space evidence to metric mechanics. Raw media decoding is deliberately outside this JVM
 * test; the bridge accepts only the product of that prior production stage.
 */
class ProductionWorldEventReachabilityTest {
    @Test fun `production world bridge executes generalized event mixture and withholds mechanics`() {
        val tracks = listOf(
            WorldTrackSpec("p0", "moving", 0, 40_000, 100.0, 100.0, 102.0, 100.0, staticSceneMembership = false),
            WorldTrackSpec("p1", "moving", 50_000, 90_000, 102.5, 100.0, 104.5, 100.0, staticSceneMembership = false),
            WorldTrackSpec("p2", "moving", 100_000, 140_000, 105.0, 100.0, 116.0, 100.0, staticSceneMembership = false),
        ) + (0 until 4).map { index ->
            WorldTrackSpec("scene$index", "scene", index * 50_000L, index * 50_000L + 40_000L,
                300.0, 80.0, 300.0, 80.0, staticSceneMembership = true)
        }
        val world = WorldStateLineageExecutor.execute(
            WorldStateSyntheticFixture.handoff(tracks),
            WorldStateSyntheticFixture.configuration(maximum = 32, topologies = 16),
        )
        val event = ProductionRawPipeline.executeGeneralizedEvent(world, ScientificResourceBudget(maximumEventHypotheses = 64))
        val mechanics = GeneralizedGate4ToGate5HandoffFactory.fromAcceptedProduct(event)

        assertTrue(event.product.worldMixtures.isNotEmpty())
        assertTrue(event.product.worldMixtures.flatMap { it.baselinePresenceAlternatives }.any { it.presence.name == "NO_EVENT" })
        assertEquals(event.product.performance.retainedEventHypothesisCount, event.product.worldMixtures.sumOf { it.events.size })
        assertTrue(mechanics.mechanicsAdmissibility.isNotEmpty())
        assertFalse(mechanics.mechanicsAdmissibility.any { it.mechanicsAdmissible })
        assertTrue(mechanics.mechanicsAdmissibility.all { "METRIC_SCALE_NOT_ADMITTED" in it.refusalReasons })
    }
}
