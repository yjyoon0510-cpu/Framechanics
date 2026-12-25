package org.framechanics.app.worldstate

import org.framechanics.app.lineage.LineageNodeKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldStateLineageTest {
    @Test fun `accepted world state contains complete camera observation track body topology chain`() {
        val handoff = WorldStateSyntheticFixture.handoff()
        val result = WorldStateLineageExecutor.execute(handoff, WorldStateSyntheticFixture.configuration(maximum = 64))
        val kinds = result.context.graph.nodes.map { it.nodeKind }.toSet()
        assertTrue(kinds.containsAll(setOf(LineageNodeKind.CAMERA_STATE_HYPOTHESIS, LineageNodeKind.LOCAL_VISUAL_OBSERVATION,
            LineageNodeKind.LOCAL_TRACK_FRAGMENT, LineageNodeKind.ANONYMOUS_BODY_HYPOTHESIS, LineageNodeKind.WORLD_IDENTITY_TOPOLOGY, LineageNodeKind.WORLD_STATE_HYPOTHESIS)))
        val root = result.context.graph.nodes.single { it.nodeId == result.resultNodeId }
        assertEquals(WORLD_STATE_ALGORITHM_ID, root.producingAlgorithmId)
        assertTrue(root.sourceNodeIds.isNotEmpty())
        assertTrue(root.dependencyGroupIds.containsAll(handoff.dependencyGroupIds))
    }

    @Test fun `world result constructor and executor reject caller supplied identities`() {
        assertTrue(LineageBoundWorldStateProduct::class.java.declaredConstructors.filter { java.lang.reflect.Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        assertFalse(WorldStateLineageExecutor::class.java.methods.single { it.name == "execute" }.parameterTypes.any {
            it == CameraConditionedWorldState::class.java || it == IdentityTopologyAlternative::class.java || it == AnonymousBodyWorldHypothesis::class.java
        })
    }

    @Test fun `Gate 4 handoff preserves alternatives and contains no later physics`() {
        val accepted = WorldStateLineageExecutor.execute(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration(maximum = 64))
        val handoff = WorldStateToGate4HandoffFactory.fromAcceptedProduct(accepted)
        val root = JSONObject(handoff.worldStatePayloadJson)
        assertEquals(WORLD_STATE_TO_GATE4_HANDOFF_SCHEMA, handoff.schemaName)
        assertEquals(WORLD_STATE_TO_GATE4_HANDOFF_VERSION, handoff.schemaVersion)
        assertTrue(handoff.identityTopologyIds.size > 1)
        assertTrue(handoff.cameraHypothesisIds.size > 1)
        assertTrue(handoff.bodyCountMaximum >= handoff.bodyCountMinimum)
        val lower = root.toString().lowercase()
        listOf("physical_contact_established", "collision_label", "mass_kg", "restitution", "friction").forEach { forbidden -> assertFalse(lower.contains(forbidden)) }
    }

    @Test fun `legacy Gate 3 product cannot masquerade as accepted world state`() {
        val method = WorldStateToGate4HandoffFactory::class.java.methods.single { it.name == "fromAcceptedProduct" }
        assertEquals(listOf(LineageBoundWorldStateProduct::class.java), method.parameterTypes.toList())
        assertFalse(method.parameterTypes.any { it.name.contains("Gate3") || it.name.contains("CameraPerceptionHandoff") })
    }
}
