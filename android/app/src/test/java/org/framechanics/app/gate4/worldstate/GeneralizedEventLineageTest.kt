package org.framechanics.app.gate4.worldstate

import java.lang.reflect.Modifier
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.worldstate.WorldStateLineageExecutor
import org.framechanics.app.worldstate.WorldStateSyntheticFixture
import org.framechanics.app.worldstate.WorldStateToGate4HandoffFactory
import org.framechanics.app.worldstate.WorldTrackSpec
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedEventLineageTest {
    @Test fun `accepted event mixture has world change event and mixture lineage`() {
        val accepted = execute()
        val kinds = accepted.context.graph.nodes.map { it.nodeKind }.toSet()
        assertTrue(kinds.containsAll(setOf(LineageNodeKind.WORLD_STATE_HYPOTHESIS, LineageNodeKind.EVENT_CHANGE_EVIDENCE,
            LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS, LineageNodeKind.GENERALIZED_EVENT_MIXTURE)))
        val root = accepted.context.graph.nodes.single { it.nodeId == accepted.resultNodeId }
        assertEquals(accepted.productJson, root.payloadJson)
        assertTrue(root.sourceNodeIds.isNotEmpty())
    }

    @Test fun `caller event objects and legacy Gate 3 products cannot enter executor`() {
        assertTrue(LineageBoundGeneralizedGate4Product::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val method = GeneralizedEventLineageExecutor::class.java.methods.single { it.name == "execute" }
        assertEquals(WorldStateEventInput::class.java, method.parameterTypes.first())
        assertFalse(method.parameterTypes.any { it == GeneralizedGate4Product::class.java || it.name.contains("Gate3") || it.name.contains("EventContactGraphProduct") })
    }

    @Test fun `Gate 5 handoff refuses mechanics admission and preserves world scope`() {
        val accepted = execute()
        val handoff = GeneralizedGate4ToGate5HandoffFactory.fromAcceptedProduct(accepted)
        assertEquals(GENERALIZED_GATE4_TO_GATE5_SCHEMA, handoff.schemaName)
        assertEquals(GENERALIZED_GATE4_TO_GATE5_VERSION, handoff.schemaVersion)
        assertTrue(handoff.mechanicsAdmissibility.isNotEmpty())
        assertTrue(handoff.mechanicsAdmissibility.all { !it.mechanicsAdmissible && it.eventIsolationStatus == "NOT_ESTABLISHED" && it.metricScaleStatus == "NOT_ESTABLISHED" })
        assertTrue(handoff.mechanicsAdmissibility.all { it.participantCompleteness != ParticipantCompleteness.COMPLETE_UNDER_WORLD_HYPOTHESIS })
        assertEquals(accepted.product.worldMixtures.flatMap { it.events }.map { it.worldHypothesisId }.toSet(), handoff.mechanicsAdmissibility.map { it.worldHypothesisId }.toSet())
    }

    @Test fun `serialized event product retains alternatives and contains no mechanics values`() {
        val root = JSONObject(execute().productJson)
        assertTrue(root.getJSONArray("world_mixtures").length() > 1)
        val lower = root.toString().lowercase()
        listOf("mass_kg", "restitution", "friction_coefficient", "contact_force", "momentum_conservation").forEach { assertFalse(lower.contains(it)) }
        assertTrue(lower.contains("no_event"))
        assertTrue(lower.contains("no_physical_interaction_supported"))
    }

    @Test fun `Gate 5 factory accepts only lineage bound generalized Gate 4 product`() {
        val method = GeneralizedGate4ToGate5HandoffFactory::class.java.methods.single { it.name == "fromAcceptedProduct" }
        assertEquals(listOf(LineageBoundGeneralizedGate4Product::class.java), method.parameterTypes.toList())
    }

    private fun execute(): LineageBoundGeneralizedGate4Product {
        val specs = listOf(
            WorldTrackSpec("e0", "event", 0, 40_000, 100.0, 100.0, 102.0, 100.0, staticSceneMembership = false),
            WorldTrackSpec("e1", "event", 50_000, 90_000, 102.5, 100.0, 104.5, 100.0, staticSceneMembership = false),
            WorldTrackSpec("e2", "event", 100_000, 140_000, 105.0, 100.0, 115.0, 100.0, staticSceneMembership = false),
        ) + (0 until 4).map { index -> WorldTrackSpec("lineage_scene_$index", "lineage_scene", index * 50_000L, index * 50_000L + 40_000L,
            300.0, 80.0, 300.0, 80.0, staticSceneMembership = true) }
        val world = WorldStateLineageExecutor.execute(WorldStateSyntheticFixture.handoff(specs), WorldStateSyntheticFixture.configuration(maximum = 128, topologies = 32))
        val input = WorldStateEventInputAdmission.admit(WorldStateToGate4HandoffFactory.fromAcceptedProduct(world))
        return GeneralizedEventLineageExecutor.execute(input, GeneralizedEventConfiguration(256, 8, 2, 9.210340371976184, 50_000, 500_000, 120_000, 100_000))
    }
}
