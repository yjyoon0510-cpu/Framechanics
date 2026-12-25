package org.framechanics.app.production

import org.framechanics.app.gate4.worldstate.EventCauseKind
import org.framechanics.app.gate4.worldstate.EventOrdering
import org.framechanics.app.gate4.worldstate.EventPresenceKind
import org.framechanics.app.gate4.worldstate.EventWeightSemantics
import org.framechanics.app.gate4.worldstate.GeneralizedGate4ToGate5HandoffFactory
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.result.ScientificResourceBudget
import org.framechanics.app.worldstate.WorldStateLineageExecutor
import org.framechanics.app.worldstate.WorldStateSyntheticFixture
import org.framechanics.app.worldstate.WorldTrackSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Test-only identity bindings for frozen RV03–RV05. The fixtures create only camera/world
 * observations; all event alternatives are produced by the production world-to-Gate-4 bridge.
 */
class ProductionGate4ContractIdentityTest {
    @Test fun `RV03 production Gate 4 retains scientifically distinct ambiguous causes without top one collapse`() {
        val product = execute(changingSpecs())
        val event = product.product.worldMixtures.flatMap { it.events }.first { candidate ->
            candidate.causeAlternatives.any { it.cause == EventCauseKind.BODY_ENVIRONMENT_INTERACTION_CANDIDATE } &&
                candidate.causeAlternatives.any { it.cause == EventCauseKind.CAMERA_MODEL_ARTIFACT }
        }
        val causes = event.causeAlternatives

        assertTrue(causes.map { it.cause }.containsAll(listOf(
            EventCauseKind.BODY_ENVIRONMENT_INTERACTION_CANDIDATE,
            EventCauseKind.CAMERA_MODEL_ARTIFACT,
            EventCauseKind.EXTERNAL_IMPULSE_OR_FORCE_CANDIDATE,
            EventCauseKind.NO_PHYSICAL_INTERACTION_SUPPORTED,
        )))
        assertTrue(causes.all { it.weightSemantics == EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY })
        assertTrue(event.presenceAlternatives.map { it.presence }.containsAll(listOf(EventPresenceKind.NO_EVENT, EventPresenceKind.EVENT_CANDIDATE)))
        assertEquals(EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, product.product.worldMixtures
            .single { it.worldHypothesisId == event.worldHypothesisId }.weightSemantics)
        val root = product.context.graph.nodes.single { it.nodeId == product.resultNodeId }
        assertEquals(LineageNodeKind.GENERALIZED_EVENT_MIXTURE, root.nodeKind)
        assertTrue(root.payloadJson.contains(EventCauseKind.BODY_ENVIRONMENT_INTERACTION_CANDIDATE.name))
        assertTrue(root.payloadJson.contains(EventCauseKind.CAMERA_MODEL_ARTIFACT.name))
        assertTrue(GeneralizedGate4ToGate5HandoffFactory.fromAcceptedProduct(product).canonicalEventProductJson
            .contains(EventCauseKind.EXTERNAL_IMPULSE_OR_FORCE_CANDIDATE.name))
    }

    @Test fun `RV05 production Gate 4 retains distinct sequential event alternatives and their lineage`() {
        val early = changingSpecs("early", 100.0, 100.0)
        val late = changingSpecs("late", 200.0, 200.0).map { value -> value.copy(
            observationId = "late_${value.observationId}", fromPtsUs = value.fromPtsUs + 700_000, toPtsUs = value.toPtsUs + 700_000,
        ) }
        val product = execute(early + late, worlds = 256, eventBudget = 512)
        val mixture = product.product.worldMixtures.first { it.events.size >= 2 }
        val events = mixture.events

        assertEquals(events.size, events.map { it.eventHypothesisId }.toSet().size)
        assertTrue(events.zipWithNext().all { (first, second) -> first.timing.latestPlausibleOnsetUs < second.timing.earliestPlausibleOnsetUs })
        assertTrue(mixture.orderingAlternatives.any { it.ordering == EventOrdering.RESOLVED_SEPARATE_INTERVALS })
        assertTrue(mixture.orderingAlternatives.all { it.weightSemantics == EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY })
        assertEquals(product.product.performance.generatedEventHypothesisCount,
            product.product.performance.retainedEventHypothesisCount + product.product.performance.prunedEventHypothesisCount)
        val eventNodes = product.context.graph.nodes.filter { it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS }
        assertTrue(events.all { event -> eventNodes.any { node -> node.payloadJson.contains(event.eventHypothesisId) } })
        val handoff = GeneralizedGate4ToGate5HandoffFactory.fromAcceptedProduct(product)
        assertTrue(events.all { it.eventHypothesisId in handoff.canonicalEventProductJson })
    }

    private fun execute(specs: List<WorldTrackSpec>, worlds: Int = 128, eventBudget: Int = 256) =
        ProductionRawPipeline.executeGeneralizedEvent(
            WorldStateLineageExecutor.execute(
                WorldStateSyntheticFixture.handoff(specs),
                WorldStateSyntheticFixture.configuration(maximum = worlds, topologies = 32),
            ),
            ScientificResourceBudget(maximumEventHypotheses = eventBudget),
        )

    private fun changingSpecs(track: String = "anonymous_track", x: Double = 100.0, y: Double = 200.0) = listOf(
        WorldTrackSpec("${track}0", track, 0, 40_000, x, y, x + 2.0, y, staticSceneMembership = false),
        WorldTrackSpec("${track}1", track, 50_000, 90_000, x + 2.5, y, x + 4.5, y, staticSceneMembership = false),
        WorldTrackSpec("${track}2", track, 100_000, 140_000, x + 5.0, y, x + 15.0, y, staticSceneMembership = false),
    ) + (0 until 4).map { index ->
        WorldTrackSpec("scene_$index", "scene_support", index * 50_000L, index * 50_000L + 40_000L,
            300.0, 80.0, 300.0, 80.0, staticSceneMembership = true)
    }
}
