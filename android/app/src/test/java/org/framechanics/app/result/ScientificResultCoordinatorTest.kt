package org.framechanics.app.result

import java.lang.reflect.Modifier
import org.framechanics.app.gate6.generalized.GeneralizedModalSyntheticFixture
import org.framechanics.app.gate6.modal.GeneralizedModalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalLineageExecutor
import org.framechanics.app.gate7.global.GeneralizedSharedLatentInputAdmission
import org.framechanics.app.gate8.material.GeneralizedMassMaterialInputAdmission
import org.framechanics.app.gate8.material.GeneralizedMassMaterialLineageExecutor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScientificResultCoordinatorTest {
    @Test fun `coordinator retains every conditional Gate8 entry and exposes no invented value`() {
        val gate8 = gate8()
        val result = ScientificResultCoordinator.coordinate(gate8)
        assertTrue(result.diagnostics.contains("NO_NEW_SCIENTIFIC_INFERENCE"))
        assertTrue(result.entries.all { it.sourceGate8RootSha256 == gate8.resultSha256 })
        assertTrue(result.entries.filter { it.kind == ScientificResultEntryKind.REFUSAL }.all { it.value == null && it.relativeValues.isEmpty() && it.equation == null })
        assertTrue(result.entries.filter { it.value != null }.all { it.unit != null && it.identifiability.isNotBlank() })
        assertFalse(result.entries.any { "semantic" in it.quantity.lowercase() })
    }

    @Test fun `coordinator accepts only lineage bound Gate8 product and has no caller value surface`() {
        val public = ScientificResultCoordinator::class.java.methods.filter { it.name == "coordinate" }
        assertTrue(public.isNotEmpty())
        assertTrue(public.all { method -> method.parameterTypes.contentEquals(arrayOf(org.framechanics.app.gate8.material.LineageBoundGeneralizedMassMaterialProduct::class.java)) })
        assertTrue(ScientificResultEntry::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.isNotEmpty())
    }

    private fun gate8(): org.framechanics.app.gate8.material.LineageBoundGeneralizedMassMaterialProduct {
        val modal = GeneralizedModalSyntheticFixture.execute()
        val globalInput = GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(modal))
        val global = GeneralizedGlobalLineageExecutor.execute(globalInput)
        val input = GeneralizedMassMaterialInputAdmission.admit(GeneralizedGlobalHandoffFactory.toMassMaterial(global))
        return GeneralizedMassMaterialLineageExecutor.execute(input)
    }
}
