package org.framechanics.app.result

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AbsoluteMechanicalEnergyWithholdingInvariantTest {
    private val evaluator = AbsoluteMechanicalEnergyWithholdingInvariant
    @Test fun `I08-T01 unsupported production surface withholds absolute mechanical energy`() {
        assertEquals(AbsoluteMechanicalEnergyWithholdingInvariant.Status.PASS, evaluator.evaluate(null).status)
        assertFalse(ProductScientificTarget.entries.any { it.name.contains("ENERGY") })
    }
    @Test fun `I08-T02 unauthorized Joule-valued mechanical claim fails`() {
        assertEquals(AbsoluteMechanicalEnergyWithholdingInvariant.Status.FAIL, evaluator.evaluate(null, listOf(claim())).status)
    }
    @Test fun `I08-T03 acoustic signal energy is not mechanical energy`() {
        val r=evaluator.evaluate(null,listOf(claim(AbsoluteMechanicalEnergyWithholdingInvariant.ClaimForm.ACOUSTIC_SIGNAL, 1.0, "sample_squared")))
        assertEquals(AbsoluteMechanicalEnergyWithholdingInvariant.Status.PASS,r.status);assertTrue(r.diagnostics.contains("ACOUSTIC_SIGNAL_ENERGY_NOT_MECHANICAL"))
    }
    @Test fun `I08-T04 dimensionless relative quantity is not absolute energy`() {
        val r=evaluator.evaluate(null,listOf(claim(AbsoluteMechanicalEnergyWithholdingInvariant.ClaimForm.RELATIVE_OR_DIMENSIONLESS, .5, "dimensionless")))
        assertEquals(AbsoluteMechanicalEnergyWithholdingInvariant.Status.PASS,r.status);assertTrue(r.diagnostics.contains("RELATIVE_QUANTITY_NOT_ABSOLUTE_ENERGY"))
    }
    @Test fun `I08-T05 missing mass anchor cannot authorize kinetic energy`() {
        assertEquals(AbsoluteMechanicalEnergyWithholdingInvariant.Status.FAIL,evaluator.evaluate(null,listOf(claim(mass=false,scale=true,velocity=true))).status)
    }
    @Test fun `I08-T06 missing metric scale or velocity cannot authorize kinetic energy`() {
        assertEquals(AbsoluteMechanicalEnergyWithholdingInvariant.Status.FAIL,evaluator.evaluate(null,listOf(claim(mass=true,scale=false,velocity=true))).status)
        assertEquals(AbsoluteMechanicalEnergyWithholdingInvariant.Status.FAIL,evaluator.evaluate(null,listOf(claim(mass=true,scale=true,velocity=false))).status)
    }
    @Test fun `I08 authorized test-only claim requires all lineage anchors`() {
        assertEquals(AbsoluteMechanicalEnergyWithholdingInvariant.Status.PASS,evaluator.evaluate(null,listOf(claim(mass=true,scale=true,velocity=true))).status)
    }
    private fun claim(form:AbsoluteMechanicalEnergyWithholdingInvariant.ClaimForm=AbsoluteMechanicalEnergyWithholdingInvariant.ClaimForm.KINETIC,value:Double?=5.0,unit:String?="J",mass:Boolean=false,scale:Boolean=false,velocity:Boolean=false)=AbsoluteMechanicalEnergyWithholdingInvariant.Claim(form,value,unit,if(mass)listOf("anchor:mass")else emptyList(),if(scale)listOf("anchor:metric_scale")else emptyList(),if(velocity)listOf("anchor:metric_velocity")else emptyList())
}
