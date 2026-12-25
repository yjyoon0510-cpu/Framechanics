package org.framechanics.app.gate8.material

import java.io.File
import java.lang.reflect.Modifier
import kotlin.math.ln
import kotlin.math.sqrt
import org.framechanics.app.gate6.generalized.GeneralizedModalSyntheticFixture
import org.framechanics.app.gate6.modal.GeneralizedModalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalLineageExecutor
import org.framechanics.app.gate7.global.GeneralizedSharedLatentInputAdmission
import org.framechanics.app.lineage.LineageNodeKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedMassMaterialInferenceTest {
    @Test fun `unanchored ratio emits relative result while absolute mass remains not identifiable`() {
        val input = input()
        val hypothesis = ratioHypothesis()
        val absolute = Gate8TargetEvaluator.mass(input, hypothesis, massRequest(input, hypothesis, "A", MassTargetType.ABSOLUTE_MASS))
        val ratio = Gate8TargetEvaluator.mass(input, hypothesis, massRequest(input, hypothesis, "A", MassTargetType.MASS_RATIO, "B"))
        assertEquals(MassResultClass.ABSOLUTE_MASS_NOT_IDENTIFIABLE, absolute.resultClass)
        assertNull(absolute.estimate)
        assertTrue("COMMON_OR_COMPONENT_MASS_SCALE_GAUGE" in absolute.gaugesRemaining)
        assertEquals(MassResultClass.MASS_RATIO_IDENTIFIED, ratio.resultClass)
        assertEquals(2.0, ratio.estimate!!.value, 1e-10)
        assertTrue(ratio.diagnostics.contains("NUMERICAL_NULL_GAUGE_EXCLUDED_FROM_ABSOLUTE_MASS"))
    }

    @Test fun `connected uncertain anchor identifies masses and propagates anchor plus ratio uncertainty`() {
        val input = input()
        val hypothesis = anchoredHypothesis()
        val result = Gate8TargetEvaluator.mass(input, hypothesis, massRequest(input, hypothesis, "A", MassTargetType.ABSOLUTE_MASS))
        assertEquals(MassResultClass.ABSOLUTE_MASS_IDENTIFIED, result.resultClass)
        assertEquals(2.0, result.estimate!!.value, 1e-10)
        assertTrue(result.estimate.standardDeviation!! > 0.0)
        assertEquals(listOf("anchor_B"), result.anchorsUsed)
        assertTrue(result.lineage.factorIds.containsAll(listOf("ratio_AB", "anchor_B")))
    }

    @Test fun `anchor locality prevents leakage between disconnected components`() {
        val input = input()
        val base = ratioHypothesis()
        val d = latent("mass:T:D", "MASS", "D", "kilogram")
        val anchoredD = factor("anchor_D", listOf(d.id), listOf(1.0), ln(9.0), 0.01, role = "CALIBRATION_ANCHOR")
        val targetComponent = base.audit.components.single()
        val otherComponent = Gate8ComponentSnapshot("component:D", listOf(d.id), listOf(anchoredD.id), listOf(anchoredD.id), false)
        val hypothesis = base.copy(latents = base.latents + d, factors = base.factors + anchoredD,
            audit = base.audit.copy(nullity = 1, nullDirections = listOf(listOf(1 / sqrt(2.0), 1 / sqrt(2.0), 0.0)),
                components = listOf(targetComponent, otherComponent)))
        val result = Gate8TargetEvaluator.mass(input, hypothesis, massRequest(input, hypothesis, "A", MassTargetType.ABSOLUTE_MASS))
        assertEquals(MassResultClass.MASS_TARGET_DISCONNECTED_FROM_ANCHOR, result.resultClass)
        assertTrue(result.diagnostics.contains("ANCHOR_EXISTS_ONLY_OUTSIDE_TARGET_COMPONENT"))
    }

    @Test fun `numerical gauges cannot invent a ratio across disconnected mass components`() {
        val input = input()
        val a = latent("mass:T:A", "MASS", "A", "kilogram")
        val b = latent("mass:T:B", "MASS", "B", "kilogram")
        val hypothesis = snapshot(listOf(a, b), emptyList(), listOf(listOf(1.0, 0.0), listOf(0.0, 1.0)), listOf(
            Gate8ComponentSnapshot("component:A", listOf(a.id), emptyList(), emptyList(), true),
            Gate8ComponentSnapshot("component:B", listOf(b.id), emptyList(), emptyList(), true),
        ))
        val result = Gate8TargetEvaluator.mass(input, hypothesis, massRequest(input, hypothesis, "A", MassTargetType.MASS_RATIO, "B"))
        assertEquals(MassResultClass.MASS_TARGET_TOPOLOGY_UNRESOLVED, result.resultClass)
        assertNull(result.estimate)
    }

    @Test fun `positivity bound regularization modal inertia and semantic priors cannot create mass`() {
        val input = input()
        val positive = latent("mass:T:A", "MASS", "A", "kilogram")
        val nonMeasurement = factor("bound", listOf(positive.id), listOf(1.0), 0.0, 1.0, role = "BOUND")
        val component = Gate8ComponentSnapshot("component:A", listOf(positive.id), emptyList(), emptyList(), true)
        val hypothesis = snapshot(listOf(positive), listOf(nonMeasurement), listOf(listOf(1.0)), listOf(component))
        val result = Gate8TargetEvaluator.mass(input, hypothesis, massRequest(input, hypothesis, "A", MassTargetType.ABSOLUTE_MASS))
        assertEquals(MassResultClass.ABSOLUTE_MASS_NOT_IDENTIFIABLE, result.resultClass)
        assertEquals("PRESENT_BUT_EXCLUDED_FROM_MEASUREMENT_RANK", result.priorOrBoundDominance)

        val inertia = latent("modal:T:A:I", "GENERALIZED_INERTIA", "A", "generalized_inertia")
        val inertiaHypothesis = snapshot(listOf(inertia), emptyList(), listOf(listOf(1.0)),
            listOf(Gate8ComponentSnapshot("component:I", listOf(inertia.id), emptyList(), emptyList(), true)))
        val inertiaResult = Gate8TargetEvaluator.mass(input, inertiaHypothesis, massRequest(input, inertiaHypothesis, "A", MassTargetType.ABSOLUTE_MASS))
        assertEquals(MassResultClass.REFUSED, inertiaResult.resultClass)

        val semantic = ratioHypothesis().let { h -> h.copy(factors = h.factors.map { it.copy(model = "semantic_material_typical_mass") }) }
        assertEquals(MassResultClass.REFUSED,
            Gate8TargetEvaluator.mass(input, semantic, massRequest(input, semantic, "A", MassTargetType.MASS_RATIO, "B")).resultClass)
    }

    @Test fun `factor conflicts and inadequate models remain explicit`() {
        val input = input()
        val base = anchoredHypothesis()
        val conflict = base.copy(conflictIds = listOf("conflicting_anchors"), audit = base.audit.copy(solverStatus = "FACTOR_CONFLICT"))
        assertEquals(MassResultClass.FACTOR_CONFLICT,
            Gate8TargetEvaluator.mass(input, conflict, massRequest(input, conflict, "A", MassTargetType.ABSOLUTE_MASS)).resultClass)
        val inadequate = base.copy(modelAdequacy = "MODEL_INADEQUATE")
        assertEquals(MassResultClass.MODEL_INADEQUATE,
            Gate8TargetEvaluator.mass(input, inadequate, massRequest(input, inadequate, "A", MassTargetType.ABSOLUTE_MASS)).resultClass)
    }

    @Test fun `density requires connected mass and metric volume with shared covariance preserved`() {
        val input = input()
        val mass = latent("mass:T:A", "MASS", "A", "kilogram")
        val volume = latent("volume:T:A", "GEOMETRY_VOLUME", "A", "cubic_metre")
        val density = latent("density:T:A", "DENSITY", "A", "kilogram_per_cubic_metre")
        val factors = listOf(
            factor("mass_anchor", listOf(mass.id), listOf(1.0), ln(2.0), 0.01, role = "CALIBRATION_ANCHOR", covariance = mapOf("volume_anchor" to 0.002)),
            factor("volume_anchor", listOf(volume.id), listOf(1.0), ln(0.001), 0.0025, role = "CALIBRATION_ANCHOR", covariance = mapOf("mass_anchor" to 0.002)),
            factor("rho_relation", listOf(density.id, mass.id, volume.id), listOf(1.0, -1.0, 1.0), 0.0, 0.0, model = "rho_equals_mass_over_metric_volume"),
        )
        val component = Gate8ComponentSnapshot("component:rho", listOf(mass.id, volume.id, density.id), factors.map { it.id }, listOf("mass_anchor", "volume_anchor"), false)
        val hypothesis = snapshot(listOf(mass, volume, density), factors, emptyList(), listOf(component), rank = 3)
        val request = materialRequest(input, hypothesis, "A", MaterialTargetType.DENSITY, listOf(density.id), "kilogram_per_cubic_metre")
        val result = Gate8TargetEvaluator.material(input, hypothesis, request)
        assertEquals(MaterialResultClass.PROPERTY_IDENTIFIED, result.resultClass)
        assertEquals(2000.0, result.estimate!!.value, 1e-6)
        assertTrue(result.estimate.standardDeviation!! > 0.0)

        val missingVolume = hypothesis.copy(latents = listOf(mass, density), factors = listOf(factors[0]),
            audit = Gate8AuditSnapshot(1, 1, listOf(listOf(0.0, 1.0)), listOf(Gate8ComponentSnapshot("component:no_volume",
                listOf(mass.id, density.id), listOf("mass_anchor"), listOf("mass_anchor"), true)), "SOLVED_CONDITIONAL_SYSTEM", "POSITIVE_DEFINITE", emptyList()))
        val refused = Gate8TargetEvaluator.material(input, missingVolume,
            materialRequest(input, missingVolume, "A", MaterialTargetType.DENSITY, listOf(density.id), "kilogram_per_cubic_metre"))
        assertEquals(MaterialResultClass.PROPERTY_NOT_IDENTIFIABLE, refused.resultClass)
    }

    @Test fun `E over rho remains a manifold until independent density breaks the gauge`() {
        val input = input()
        val e = latent("E:T:A", "ELASTIC_MODULUS", "A", "pascal")
        val rho = latent("rho:T:A", "DENSITY", "A", "kilogram_per_cubic_metre")
        val ratio = factor("E_over_rho", listOf(e.id, rho.id), listOf(1.0, -1.0), ln(4.0), 0.01, model = "structural_family_specific_E_over_rho")
        val component = Gate8ComponentSnapshot("component:E_rho", listOf(e.id, rho.id), listOf(ratio.id), emptyList(), true)
        val manifoldHypothesis = snapshot(listOf(e, rho), listOf(ratio), listOf(listOf(1 / sqrt(2.0), 1 / sqrt(2.0))), listOf(component))
        val manifold = Gate8TargetEvaluator.material(input, manifoldHypothesis,
            materialRequest(input, manifoldHypothesis, "A", MaterialTargetType.YOUNGS_MODULUS, listOf(e.id), "pascal_or_model_specific"))
        assertEquals(MaterialResultClass.PROPERTY_MANIFOLD, manifold.resultClass)
        assertEquals(listOf(e.id, rho.id), manifold.manifolds.single().parameterIds)

        val anchor = factor("rho_anchor", listOf(rho.id), listOf(1.0), ln(500.0), 0.01, role = "CALIBRATION_ANCHOR")
        val identified = snapshot(listOf(e, rho), listOf(ratio, anchor), emptyList(),
            listOf(component.copy(factorIds = listOf(ratio.id, anchor.id), anchorFactorIds = listOf(anchor.id), unresolvedScaleGauge = false)), rank = 2)
        val result = Gate8TargetEvaluator.material(input, identified,
            materialRequest(input, identified, "A", MaterialTargetType.YOUNGS_MODULUS, listOf(e.id), "pascal_or_model_specific"))
        assertEquals(MaterialResultClass.PROPERTY_IDENTIFIED, result.resultClass)
        assertEquals(2000.0, result.estimate!!.value, 1e-6)
    }

    @Test fun `boundary mode and damping interpretations remain conditional`() {
        val input = input()
        val e = latent("E:T:A", "ELASTIC_MODULUS", "A", "pascal")
        val anchor = factor("E_anchor", listOf(e.id), listOf(1.0), ln(1000.0), 0.01, role = "CALIBRATION_ANCHOR")
        val component = Gate8ComponentSnapshot("component:E", listOf(e.id), listOf(anchor.id), listOf(anchor.id), false)
        val boundary = snapshot(listOf(e), listOf(anchor), emptyList(), listOf(component), rank = 1, boundaryIds = listOf("B1"))
        assertEquals(MaterialResultClass.BOUNDARY_CONDITIONAL_PROPERTY, Gate8TargetEvaluator.material(input, boundary,
            materialRequest(input, boundary, "A", MaterialTargetType.YOUNGS_MODULUS, listOf(e.id), "pascal_or_model_specific")).resultClass)
        val mode = boundary.copy(boundaryIds = emptyList(), modalIds = listOf("mode_index_unknown"))
        assertEquals(MaterialResultClass.MODE_INDEX_CONDITIONAL_PROPERTY, Gate8TargetEvaluator.material(input, mode,
            materialRequest(input, mode, "A", MaterialTargetType.YOUNGS_MODULUS, listOf(e.id), "pascal_or_model_specific")).resultClass)

        val loss = latent("loss:T:A", "LOSS_PARAMETER", "A", "dimensionless")
        val qOnly = factor("q_decay", listOf(loss.id), listOf(1.0), ln(0.02), 0.01, role = "CALIBRATION_ANCHOR", model = "effective_acoustic_Q_decay")
        val lossHypothesis = snapshot(listOf(loss), listOf(qOnly), emptyList(),
            listOf(Gate8ComponentSnapshot("component:loss", listOf(loss.id), listOf(qOnly.id), listOf(qOnly.id), false)), rank = 1)
        assertEquals(MaterialResultClass.PROPERTY_NOT_IDENTIFIABLE, Gate8TargetEvaluator.material(input, lossHypothesis,
            materialRequest(input, lossHypothesis, "A", MaterialTargetType.LOSS_PARAMETER, listOf(loss.id), "dimensionless_or_model_specific")).resultClass)
    }

    @Test fun `missing cross covariance withholds numeric uncertainty instead of diagonalizing`() {
        val input = input()
        val hypothesis = ratioHypothesis().copy(audit = ratioHypothesis().audit.copy(solverStatus = "MISSING_CROSS_COVARIANCE",
            covarianceStatus = "CROSS_COVARIANCE_UNKNOWN_STRUCTURAL_RANK_ONLY"))
        val result = Gate8TargetEvaluator.mass(input, hypothesis, massRequest(input, hypothesis, "A", MassTargetType.MASS_RATIO, "B"))
        assertEquals(MassResultClass.MASS_RATIO_IDENTIFIED, result.resultClass)
        assertNull(result.estimate!!.standardDeviation)
        assertEquals("WITHHELD_MISSING_CROSS_COVARIANCE", result.estimate.uncertaintyTreatment)
    }

    @Test fun `frozen real synthetic chain produces a lineage bound Gate8 mixture without semantic interpretation`() {
        val input = input()
        val result = GeneralizedMassMaterialLineageExecutor.execute(input)
        assertTrue(result.productJson.contains("source_global_sha256"))
        assertTrue(result.productJson.contains("target_null_space_audit".replace("target_", "TARGET_").lowercase()).not()) // no prose-only placeholder
        assertTrue(result.productJson.contains("semantic_material_interpretation"))
        assertTrue(result.context.graph.nodes.any { it.nodeKind == LineageNodeKind.MASS_MATERIAL_INFERENCE_BOUNDARY })
        assertTrue(result.context.graph.nodes.any { it.nodeId == result.resultNodeId })
        assertFalse(result.productJson.contains("semantic_material_label"))
    }

    @Test fun `public bypass surface cannot insert values anchors factors or altered roots`() {
        val checks = listOf(
            GeneralizedMassTargetRequest::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            GeneralizedMaterialTargetRequest::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            GeneralizedMassMaterialInput::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            GeneralizedGate8TargetCatalog::class.java.methods.filter { it.declaringClass == GeneralizedGate8TargetCatalog::class.java }
                .all { method -> method.parameterTypes.none { it == Double::class.javaPrimitiveType } },
            GeneralizedMassMaterialInference::class.java.methods.filter { it.name == "infer" }
                .all { method -> method.parameterTypes.none { type -> "Factor" in type.simpleName || "Anchor" in type.simpleName } },
        )
        assertTrue(checks.all { it })
        val input = input()
        assertThrows(IllegalArgumentException::class.java) {
            GeneralizedGate8TargetCatalog.requestMass(input, "not_in_root", "A", MassTargetType.ABSOLUTE_MASS)
        }
    }

    @Test fun `shared preregistered registry has forty five cases and all false confidence outcomes`() {
        val registry = JSONObject(referenceFile().readText())
        val cases = registry.getJSONArray("cases")
        assertEquals(45, cases.length())
        val expected = (0 until cases.length()).map { cases.getJSONObject(it).getString("expected") }.toSet()
        assertTrue(expected.containsAll(setOf("ABSOLUTE_IDENTIFIED", "RELATIVE_ONLY", "PROPERTY_MANIFOLD", "MULTIPLE_HYPOTHESES",
            "NOT_IDENTIFIABLE", "DISCONNECTED", "FACTOR_CONFLICT", "MODEL_INADEQUATE", "REFUSED")))
        val ids = (0 until cases.length()).map { cases.getJSONObject(it).getString("id") }
        assertEquals(ids.distinct().size, ids.size)
    }

    @Test fun `resource bounds refuse excessive targets without answer based pruning`() {
        val input = input()
        val hypothesis = FrozenGate7SnapshotParser.parse(input).first()
        val request = GeneralizedMassTargetRequest.verified("bounded_request", "body", null, hypothesis.topology, hypothesis.id, null,
            MassTargetType.ABSOLUTE_MASS, input.sourceGlobalNodeId, input.sourceGlobalSha256, emptyList())
        assertThrows(IllegalArgumentException::class.java) {
            GeneralizedMassMaterialInference.infer(input, List(2) { request }, emptyList(), GeneralizedMassMaterialConfiguration(maximumTargetResults = 1))
        }
    }

    private fun input(): GeneralizedMassMaterialInput {
        val modal = GeneralizedModalSyntheticFixture.execute()
        val globalInput = GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(modal))
        val global = GeneralizedGlobalLineageExecutor.execute(globalInput)
        return GeneralizedMassMaterialInputAdmission.admit(GeneralizedGlobalHandoffFactory.toMassMaterial(global))
    }

    private fun ratioHypothesis(): Gate8HypothesisSnapshot {
        val a = latent("mass:T:A", "MASS", "A", "kilogram")
        val b = latent("mass:T:B", "MASS", "B", "kilogram")
        val ratio = factor("ratio_AB", listOf(a.id, b.id), listOf(1.0, -1.0), ln(2.0), 0.01)
        return snapshot(listOf(a, b), listOf(ratio), listOf(listOf(1 / sqrt(2.0), 1 / sqrt(2.0))),
            listOf(Gate8ComponentSnapshot("component:AB", listOf(a.id, b.id), listOf(ratio.id), emptyList(), true)))
    }

    private fun anchoredHypothesis(): Gate8HypothesisSnapshot {
        val a = latent("mass:T:A", "MASS", "A", "kilogram")
        val b = latent("mass:T:B", "MASS", "B", "kilogram")
        val ratio = factor("ratio_AB", listOf(a.id, b.id), listOf(1.0, -1.0), ln(2.0), 0.01)
        val anchor = factor("anchor_B", listOf(b.id), listOf(1.0), 0.0, 0.0025, role = "CALIBRATION_ANCHOR")
        return snapshot(listOf(a, b), listOf(ratio, anchor), emptyList(),
            listOf(Gate8ComponentSnapshot("component:AB", listOf(a.id, b.id), listOf(ratio.id, anchor.id), listOf(anchor.id), false)), rank = 2)
    }

    private fun snapshot(latents: List<Gate8LatentSnapshot>, factors: List<Gate8FactorSnapshot>, nulls: List<List<Double>>,
        components: List<Gate8ComponentSnapshot>, rank: Int = latents.size - nulls.size, boundaryIds: List<String> = emptyList(),
        modalIds: List<String> = emptyList()) = Gate8HypothesisSnapshot("H", "T", listOf("E"), modalIds, emptyList(), boundaryIds,
        latents, factors, Gate8AuditSnapshot(rank, nulls.size, nulls, components,
            if (factors.isEmpty()) "INSUFFICIENT_DATA" else "SOLVED_CONDITIONAL_SYSTEM", "POSITIVE_DEFINITE", emptyList()),
        emptyList(), "ADEQUATE", emptyList())

    private fun latent(id: String, kind: String, body: String, unit: String) = Gate8LatentSnapshot(id, kind, listOf(body), "T", unit,
        "LOG_POSITIVE", listOf("source"), listOf("dependency"), emptyList(), "UNANCHORED")

    private fun factor(id: String, latents: List<String>, coefficients: List<Double>, observed: Double, variance: Double,
        role: String = "DERIVED_MEASUREMENT", covariance: Map<String, Double> = emptyMap(), model: String = "analytic_model") =
        Gate8FactorSnapshot(id, if (role == "CALIBRATION_ANCHOR") "CALIBRATION_ANCHOR" else "PROPERTY_RELATION", role, model,
            latents, coefficients, observed, "dimensionless", variance, variance == 0.0, covariance, listOf("source"), listOf("dependency"),
            if (role == "CALIBRATION_ANCHOR") listOf("calibration") else emptyList(), listOf("ANALYTIC_TEST"))

    private fun massRequest(input: GeneralizedMassMaterialInput, hypothesis: Gate8HypothesisSnapshot, body: String, type: MassTargetType,
        related: String? = null): GeneralizedMassTargetRequest {
        val ids = hypothesis.latents.filter { it.kind == "MASS" && (body in it.owners || related != null && related in it.owners) }.map { it.id }
        val component = ids.firstOrNull()?.let { id -> hypothesis.audit.components.singleOrNull { id in it.latentIds }?.id }
        return GeneralizedMassTargetRequest.verified("request", body, related, hypothesis.topology, hypothesis.id, component, type,
            input.sourceGlobalNodeId, input.sourceGlobalSha256, ids)
    }

    private fun materialRequest(input: GeneralizedMassMaterialInput, hypothesis: Gate8HypothesisSnapshot, body: String, type: MaterialTargetType,
        ids: List<String>, unit: String): GeneralizedMaterialTargetRequest {
        val component = ids.firstOrNull()?.let { id -> hypothesis.audit.components.singleOrNull { id in it.latentIds }?.id }
        return GeneralizedMaterialTargetRequest.verified("request", body, hypothesis.topology, hypothesis.id, component, type, unit,
            input.sourceGlobalNodeId, input.sourceGlobalSha256, ids)
    }

    private fun referenceFile(): File = listOf(File("testdata/gate8_generalized/cases_v1.json"), File("../testdata/gate8_generalized/cases_v1.json"),
        File("../../testdata/gate8_generalized/cases_v1.json")).firstOrNull(File::isFile) ?: error("Gate 8 generalized registry not found")
}
