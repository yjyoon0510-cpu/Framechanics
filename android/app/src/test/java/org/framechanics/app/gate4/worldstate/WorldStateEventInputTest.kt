package org.framechanics.app.gate4.worldstate

import org.framechanics.app.worldstate.WorldStateLineageExecutor
import org.framechanics.app.worldstate.WorldStateSyntheticFixture
import org.framechanics.app.worldstate.WorldStateToGate4HandoffFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldStateEventInputTest {
    @Test fun `Gate 4 input admission preserves every world camera and topology alternative`() {
        val accepted = WorldStateLineageExecutor.execute(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration(maximum = 64))
        val handoff = WorldStateToGate4HandoffFactory.fromAcceptedProduct(accepted)
        val input = WorldStateEventInputAdmission.admit(handoff)
        assertEquals(handoff.cameraHypothesisIds.toSet(), input.worldAlternatives.map { it.cameraHypothesisId }.toSet())
        assertEquals(handoff.identityTopologyIds.toSet(), input.identityTopologies.map { it.topologyId }.toSet())
        assertTrue(input.bodyCountMaximum >= input.bodyCountMinimum)
        assertTrue(input.worldAlternatives.all { it.weightSemantics == "RELATIVE_SCORE_NOT_PROBABILITY" })
        assertTrue(input.timing.timingReferencePayloadJson.isNotBlank())
        assertTrue(input.timing.rollingShutterState.isNotBlank())
        assertTrue(input.timing.exposureBlurState.isNotBlank())
    }

    @Test fun `Gate 4 input is not an exact body or physical event result`() {
        val accepted = WorldStateLineageExecutor.execute(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration(maximum = 64))
        val input = WorldStateEventInputAdmission.admit(WorldStateToGate4HandoffFactory.fromAcceptedProduct(accepted))
        assertTrue(input.worldAlternatives.map { it.bodyCount }.distinct().size > 1)
        val fields = WorldStateEventInput::class.java.declaredFields.map { it.name.lowercase() }
        assertFalse(fields.any { it.contains("collision") || it.contains("impulse") || it.contains("mass") || it.contains("restitution") })
    }

    @Test fun `only the versioned world-state handoff is admitted`() {
        val method = WorldStateEventInputAdmission::class.java.methods.single { it.name == "admit" }
        assertEquals("org.framechanics.app.worldstate.WorldStateToGate4Handoff", method.parameterTypes.single().name)
    }

    @Test fun `Gate 3 incomplete semantic coverage is explicit at the Gate 4 boundary`() {
        val accepted = WorldStateLineageExecutor.execute(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration(maximum = 5))
        val input = WorldStateEventInputAdmission.admit(WorldStateToGate4HandoffFactory.fromAcceptedProduct(accepted))
        assertEquals("RESOURCE_LIMITED", input.worldStateStatus)
        assertFalse(input.worldCoverage.coverageComplete)
        assertTrue(input.worldCoverage.prunedSemanticClasses.isNotEmpty())
        assertTrue(input.diagnostics.contains("INCOMPLETE_HYPOTHESIS_COVERAGE"))
    }
}
