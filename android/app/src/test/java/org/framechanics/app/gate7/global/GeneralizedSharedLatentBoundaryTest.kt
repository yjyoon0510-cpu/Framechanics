package org.framechanics.app.gate7.global

import java.lang.reflect.Modifier
import org.framechanics.app.gate6.generalized.GeneralizedModalSyntheticFixture
import org.framechanics.app.gate6.modal.GeneralizedModalHandoffFactory
import org.framechanics.app.lineage.LineageNodeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedSharedLatentBoundaryTest {
    @Test fun `strict global boundary retains modal constraints and ancestry but creates no factor or physical result`() {
        val accepted = GeneralizedModalSyntheticFixture.execute()
        val input = GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(accepted))
        assertEquals(GeneralizedSharedLatentAdmissionStatus.NO_ADMISSIBLE_GLOBAL_COMBINATION_WITHOUT_COMPLETE_FACTOR_DEPENDENCY_GRAPH, input.status)
        assertTrue(input.structuralConstraintMixtureJson.contains("body_structural_constraint_alternatives"))
        assertTrue(input.structuralConstraintMixtureJson.contains("ABSENT_REQUIRES_LATER_GLOBAL_INFERENCE"))
        assertFalse(input.lineageContext.graph.nodes.any { it.producingAlgorithmId.contains("shared_latent_factor") })
        assertTrue(input.lineageContext.graph.nodes.any { it.nodeKind == LineageNodeKind.GENERALIZED_MODAL_VIBRATION_MIXTURE })
    }

    @Test fun `global boundary cannot accept caller factors material mass or detached modal products`() {
        assertTrue(GeneralizedSharedLatentInput::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val admit = GeneralizedSharedLatentInputAdmission::class.java.methods.single { it.name == "admit" }
        assertEquals("GeneralizedModalToGlobalHandoff", admit.parameterTypes.single().simpleName)
        assertFalse(admit.parameterTypes.any { type -> listOf("Factor", "Posterior", "Material", "Mass", "BodySelection").any { it in type.simpleName } })
    }
}
