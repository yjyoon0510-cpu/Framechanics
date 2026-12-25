package org.framechanics.app.gate6.generalized

import java.lang.reflect.Modifier
import org.framechanics.app.gate6.association.GeneralizedAudiovisualHandoffFactory
import org.framechanics.app.gate6.modal.GeneralizedModalVibrationAdmissionStatus
import org.framechanics.app.gate6.modal.GeneralizedModalVibrationInput
import org.framechanics.app.gate6.modal.GeneralizedModalVibrationInputAdmission
import org.framechanics.app.lineage.LineageNodeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedModalVibrationBoundaryTest {
    @Test fun `strict modal boundary preserves association and components but creates no body mode`() {
        val association = GeneralizedAudiovisualSyntheticFixture.execute()
        val input = GeneralizedModalVibrationInputAdmission.admit(GeneralizedAudiovisualHandoffFactory.toModal(association))
        assertEquals(GeneralizedModalVibrationAdmissionStatus.NO_ADMISSIBLE_BODY_MODE_ASSOCIATION_WITHOUT_VISUAL_VIBRATION_OR_STRUCTURAL_MODEL, input.status)
        assertTrue(input.eventAcousticCandidateJson.contains("association_topologies"))
        assertTrue(input.eventAcousticCandidateJson.contains("acoustic_component_candidates"))
        assertTrue(input.eventAcousticCandidateJson.contains("frequency_interval_hz"))
        assertTrue(input.eventAcousticCandidateJson.contains("acoustic_component_count_alternatives"))
        assertTrue(input.eventAcousticCandidateJson.contains("acoustic_processing_diagnostics"))
        assertTrue(input.eventAcousticCandidateJson.contains("ABSENT_REQUIRES_LATER_MODAL_BODY_ASSOCIATION"))
        assertFalse(input.lineageContext.graph.nodes.any { it.nodeKind == LineageNodeKind.MODAL_VIBRATION_ASSOCIATION_BOUNDARY })
        assertTrue(input.diagnostics.contains("VISUAL_VIBRATION_EVIDENCE_NOT_ADMITTED"))
    }

    @Test fun `modal input is nonconstructible and accepts only strict association handoff`() {
        assertTrue(GeneralizedModalVibrationInput::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val admit = GeneralizedModalVibrationInputAdmission::class.java.methods.single { it.name == "admit" }
        assertEquals("GeneralizedAudiovisualToModalHandoff", admit.parameterTypes.single().simpleName)
        assertFalse(admit.parameterTypes.any { type -> listOf("Component", "Body", "Material", "Mass", "Mode").any { it in type.simpleName } })
    }
}
