package org.framechanics.app.gate5.worldstate

import java.lang.reflect.Modifier
import org.framechanics.app.gate6.mechanics.GeneralizedAcousticEventAdmissionStatus
import org.framechanics.app.gate6.mechanics.GeneralizedAcousticEventInput
import org.framechanics.app.gate6.mechanics.GeneralizedAcousticEventInputAdmission
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedGate6BoundaryTest {
    @Test fun `strict Gate 6 boundary retains alternatives and admits no acoustic observation`() {
        val base = GeneralizedMechanicsSyntheticFixture.base(2)
        val evidence = GeneralizedMechanicsSyntheticFixture.evidence(base)
        val input = GeneralizedMechanicsEvidenceAdmission.admit(base.input, listOf(evidence), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        val accepted = GeneralizedMechanicsLineageExecutor.execute(input, GeneralizedMechanicsSyntheticFixture.configuration())
        val gate6 = GeneralizedAcousticEventInputAdmission.admit(GeneralizedMechanicsHandoffFactory.toGate6(accepted))
        assertEquals(GeneralizedAcousticEventAdmissionStatus.NO_TYPED_ACOUSTIC_OBSERVATION, gate6.status)
        assertTrue(gate6.eventTimingHypothesesJson.contains("presence_alternatives"))
        assertTrue(gate6.eventTimingHypothesesJson.contains("cause_alternatives"))
        assertTrue(gate6.diagnostics.contains("NO_AUDIOVISUAL_ASSOCIATION"))
    }

    @Test fun `Gate 6 generalized input cannot be caller constructed or accept samples`() {
        assertTrue(GeneralizedAcousticEventInput::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val method = GeneralizedAcousticEventInputAdmission::class.java.methods.single { it.name == "admit" }
        assertEquals(GeneralizedMechanicsToGate6Handoff::class.java, method.parameterTypes.single())
        assertFalse(method.parameterTypes.any { it.name.contains("Audio") || it.name.contains("Pcm") })
    }
}
