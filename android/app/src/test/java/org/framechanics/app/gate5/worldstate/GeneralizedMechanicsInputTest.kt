package org.framechanics.app.gate5.worldstate

import java.lang.reflect.Modifier
import org.framechanics.app.gate4.worldstate.GeneralizedEventConfiguration
import org.framechanics.app.gate4.worldstate.GeneralizedEventLineageExecutor
import org.framechanics.app.gate4.worldstate.GeneralizedGate4ToGate5HandoffFactory
import org.framechanics.app.gate4.worldstate.WorldStateEventInputAdmission
import org.framechanics.app.worldstate.WorldStateLineageExecutor
import org.framechanics.app.worldstate.WorldStateSyntheticFixture
import org.framechanics.app.worldstate.WorldStateToGate4HandoffFactory
import org.framechanics.app.worldstate.WorldTrackSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedMechanicsInputTest {
    @Test fun `exact generalized event handoff is admitted without authorizing mechanics`() {
        val input = admit()
        assertEquals(GeneralizedMechanicsAdmissionStatus.NO_ADMISSIBLE_MECHANICS_HYPOTHESIS, input.status)
        assertTrue(input.mechanicsAdmissibility.isNotEmpty())
        assertTrue(input.mechanicsAdmissibility.all { !it.mechanicsAdmissible })
        assertTrue(input.diagnostics.contains("NO_MECHANICS_INFERENCE_AUTHORIZED"))
    }

    @Test fun `Gate 5 admission preserves every serialized event scope`() {
        val input = admit()
        val serialized = org.json.JSONObject(input.canonicalEventProductJson).getJSONArray("world_mixtures")
        val serializedCount = (0 until serialized.length()).sumOf { serialized.getJSONObject(it).getJSONArray("events").length() }
        assertEquals(serializedCount, input.mechanicsAdmissibility.size)
        assertEquals(input.sourceGeneralizedGate4Sha256,
            input.lineageContext.graph.nodes.single { it.nodeId == input.sourceGeneralizedGate4NodeId }.payloadSha256)
    }

    @Test fun `Gate 4 scope refusals remain distinct without manufacturing mechanics quantities`() {
        val input = admit()
        val product = GeneralizedMechanicsInference.infer(input, GeneralizedMechanicsSyntheticFixture.configuration())
        val hypotheses = product.eventMixtures.flatMap { it.hypotheses }
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL })
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.PARTICIPANTS_INCOMPLETE })
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.IMPULSIVE_WITH_EXTERNAL_IMPULSE })
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.CONTACT_GEOMETRY_UNRESOLVED })
        assertTrue(hypotheses.all { it.quantities.isEmpty() && it.contactIds.isEmpty() && it.participantIds.isEmpty() })
        assertTrue(hypotheses.filter { it.model != ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL }
            .all { hypothesis -> hypothesis.gauges.any { it.gaugeId.startsWith("metric_scale_unestablished:") } })
    }

    @Test fun `Gate 5 boundary has no caller-created input or legacy Gate 4 admission route`() {
        assertTrue(GeneralizedMechanicsInput::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val method = GeneralizedMechanicsInputAdmission::class.java.methods.single { it.name == "admit" }
        assertEquals("org.framechanics.app.gate4.worldstate.GeneralizedGate4ToGate5Handoff", method.parameterTypes.single().name)
        assertFalse(method.parameterTypes.single().name.contains("EventContactGraph"))
    }

    private fun admit(): GeneralizedMechanicsInput {
        val eventSpecs = listOf(
            WorldTrackSpec("g5e0", "g5_event", 0, 40_000, 100.0, 100.0, 102.0, 100.0, staticSceneMembership = false),
            WorldTrackSpec("g5e1", "g5_event", 50_000, 90_000, 102.5, 100.0, 104.5, 100.0, staticSceneMembership = false),
            WorldTrackSpec("g5e2", "g5_event", 100_000, 140_000, 105.0, 100.0, 115.0, 100.0, staticSceneMembership = false),
        ) + (0 until 4).map { index ->
            WorldTrackSpec("g5_scene_$index", "g5_scene", index * 50_000L, index * 50_000L + 40_000L,
                300.0, 80.0, 300.0, 80.0, staticSceneMembership = true)
        }
        val world = WorldStateLineageExecutor.execute(
            WorldStateSyntheticFixture.handoff(eventSpecs),
            WorldStateSyntheticFixture.configuration(maximum = 64),
        )
        val eventInput = WorldStateEventInputAdmission.admit(WorldStateToGate4HandoffFactory.fromAcceptedProduct(world))
        val eventProduct = GeneralizedEventLineageExecutor.execute(
            eventInput,
            GeneralizedEventConfiguration(128, 8, 2, 9.210340371976184, 50_000, 500_000, 120_000, 100_000),
        )
        return GeneralizedMechanicsInputAdmission.admit(GeneralizedGate4ToGate5HandoffFactory.fromAcceptedProduct(eventProduct))
    }
}
