package org.framechanics.app.gate8.material

import kotlin.math.ln
import kotlin.math.sqrt
import org.framechanics.app.gate6.generalized.GeneralizedModalSyntheticFixture
import org.framechanics.app.gate6.modal.GeneralizedModalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalLineageExecutor
import org.framechanics.app.gate7.global.GeneralizedSharedLatentInputAdmission
import org.framechanics.app.result.AbsoluteMassWithholdingInvariant
import org.framechanics.app.result.V7InvariantStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class V7AbsoluteMassInvariantTest {
    @Test fun `I07 evaluator receives actual Gate 8 ratio and absolute-mass outcomes`() {
        val input = input(); val hypothesis = ratioHypothesis()
        val absolute = Gate8TargetEvaluator.mass(input, hypothesis, request(input, hypothesis, "A", MassTargetType.ABSOLUTE_MASS))
        val relative = Gate8TargetEvaluator.mass(input, hypothesis, request(input, hypothesis, "A", MassTargetType.MASS_RATIO, "B"))
        assertEquals(V7InvariantStatus.PASS, AbsoluteMassWithholdingInvariant.evaluate(absolute, relative).status)
    }

    private fun input(): GeneralizedMassMaterialInput {
        val modal = GeneralizedModalSyntheticFixture.execute()
        val global = GeneralizedGlobalLineageExecutor.execute(GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(modal)))
        return GeneralizedMassMaterialInputAdmission.admit(GeneralizedGlobalHandoffFactory.toMassMaterial(global))
    }

    private fun ratioHypothesis(): Gate8HypothesisSnapshot {
        val a = Gate8LatentSnapshot("mass:T:A", "MASS", listOf("A"), "T", "kilogram", "LOG_POSITIVE", listOf("source"), listOf("dependency"), emptyList(), "UNANCHORED")
        val b = Gate8LatentSnapshot("mass:T:B", "MASS", listOf("B"), "T", "kilogram", "LOG_POSITIVE", listOf("source"), listOf("dependency"), emptyList(), "UNANCHORED")
        val factor = Gate8FactorSnapshot("ratio_AB", "PROPERTY_RELATION", "DERIVED_MEASUREMENT", "analytic_model", listOf(a.id, b.id), listOf(1.0, -1.0), ln(2.0), "dimensionless", 0.01, false, emptyMap(), listOf("source"), listOf("dependency"), emptyList(), listOf("ANALYTIC_TEST"))
        return Gate8HypothesisSnapshot("H", "T", listOf("E"), emptyList(), emptyList(), emptyList(), listOf(a, b), listOf(factor),
            Gate8AuditSnapshot(1, 1, listOf(listOf(1 / sqrt(2.0), 1 / sqrt(2.0))), listOf(Gate8ComponentSnapshot("component:AB", listOf(a.id, b.id), listOf(factor.id), emptyList(), true)), "SOLVED_CONDITIONAL_SYSTEM", "POSITIVE_DEFINITE", emptyList()), emptyList(), "ADEQUATE", emptyList())
    }

    private fun request(input: GeneralizedMassMaterialInput, h: Gate8HypothesisSnapshot, body: String, type: MassTargetType, related: String? = null): GeneralizedMassTargetRequest {
        val ids = h.latents.filter { it.kind == "MASS" && (body in it.owners || related != null && related in it.owners) }.map { it.id }
        return GeneralizedMassTargetRequest.verified("v7_i07", body, related, h.topology, h.id, "component:AB", type, input.sourceGlobalNodeId, input.sourceGlobalSha256, ids)
    }
}
