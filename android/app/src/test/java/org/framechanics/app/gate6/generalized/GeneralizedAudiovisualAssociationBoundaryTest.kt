package org.framechanics.app.gate6.generalized

import java.lang.reflect.Modifier
import org.framechanics.app.gate6.association.GeneralizedAudiovisualAssociationAdmission
import org.framechanics.app.gate6.association.GeneralizedAudiovisualAssociationAdmissionStatus
import org.framechanics.app.gate6.association.GeneralizedAudiovisualAssociationInput
import org.framechanics.app.lineage.LineageNodeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedAudiovisualAssociationBoundaryTest {
    @Test fun `boundary retains both domains and creates no nearest event pairing`() {
        val accepted = GeneralizedAcousticSyntheticFixture.execute(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE))
        val handoff = GeneralizedAcousticHandoffFactory.toAudiovisual(accepted)
        val input = GeneralizedAudiovisualAssociationAdmission.admit(handoff, GeneralizedAcousticSyntheticFixture.boundary)
        assertEquals(GeneralizedAudiovisualAssociationAdmissionStatus.NO_ADMISSIBLE_ASSOCIATION_WITHOUT_CLOCK_AND_PROPAGATION_EVIDENCE, input.status)
        assertTrue(input.acousticTransientEvidenceJson.contains("onset_interval"))
        assertTrue(input.acousticComponentTemporalSupportJson.contains("temporal_support"))
        assertTrue(input.visualEventTimingAlternativesJson.contains("event_hypothesis_id"))
        assertFalse(input.acousticTransientEvidenceJson.contains("event_hypothesis_id"))
        assertTrue(input.diagnostics.contains("NO_NEAREST_EVENT_MATCHING"))
        assertFalse(input.lineageContext.graph.nodes.any { it.nodeKind == LineageNodeKind.AUDIOVISUAL_ASSOCIATION_HYPOTHESIS })
    }

    @Test fun `boundary is nonconstructible and exposes no association executor`() {
        assertTrue(GeneralizedAudiovisualAssociationInput::class.java.declaredConstructors
            .filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        assertEquals(1, GeneralizedAudiovisualAssociationAdmission::class.java.methods.count { it.name == "admit" })
        assertFalse(GeneralizedAudiovisualAssociationAdmission::class.java.methods.any { it.name.contains("nearest", ignoreCase = true) })
    }
}
