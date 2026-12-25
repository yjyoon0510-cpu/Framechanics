package org.framechanics.app.gate7.global

import java.lang.reflect.Modifier
import java.nio.file.Files
import org.framechanics.app.gate6.generalized.GeneralizedModalSyntheticFixture
import org.framechanics.app.gate6.modal.GeneralizedModalHandoffFactory
import org.framechanics.app.gate8.material.GeneralizedMassMaterialAdmissionStatus
import org.framechanics.app.gate8.material.GeneralizedMassMaterialInputAdmission
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.framechanics.app.lineage.TypedEvidenceCodec
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class GeneralizedGlobalInferenceTest {
    @Test fun `exact lineage-bound modal and mechanics products create global alternatives without mass material outputs`() {
        val modal = GeneralizedModalSyntheticFixture.execute()
        val input = GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(modal))
        val result = GeneralizedGlobalLineageExecutor.execute(input)
        assertTrue(result.product.hypotheses.isNotEmpty())
        assertTrue(result.product.hypotheses.all { it.dependencyGraph.complete })
        assertTrue(result.productJson.contains("product_level_mass_results\":\"ABSENT_GATE8_ONLY"))
        assertTrue(result.productJson.contains("product_level_material_results\":\"ABSENT_GATE8_ONLY"))
        assertFalse(result.productJson.contains("final_mass_kg"))
        assertTrue(result.context.graph.nodes.any { it.nodeKind == LineageNodeKind.GENERALIZED_GLOBAL_SHARED_LATENT_MIXTURE })
        assertTrue(result.context.graph.nodes.any { it.nodeKind == LineageNodeKind.GLOBAL_DEPENDENCY_GRAPH })
    }

    @Test fun `shared body mass uses one topology-scoped latent while modal inertia remains distinct`() {
        val result = executeFixture()
        result.product.hypotheses.forEach { hypothesis ->
            assertEquals(hypothesis.latentVariables.map { it.latentId }.distinct().size, hypothesis.latentVariables.size)
            val masses = hypothesis.latentVariables.filter { it.kind == GlobalLatentKind.MASS }
            assertEquals(masses.map { it.ownerIds.single() to it.identityTopologyId }.distinct().size, masses.size)
            hypothesis.latentVariables.filter { it.kind == GlobalLatentKind.GENERALIZED_INERTIA }.forEach { inertia ->
                assertFalse(inertia.latentId.startsWith("mass:"))
                assertTrue("not silently equated to mass" in inertia.physicalMeaning)
            }
        }
    }

    @Test fun `relative geometry and unresolved boundary latents add no measurement rank`() {
        val geometry = GlobalLatentVariable.verified("geometry:T:A:length", GlobalLatentKind.GEOMETRY_LENGTH, "relative partial length",
            listOf("A"), "T", listOf("E"), "relative_length", "body", "positive", GlobalParameterization.LOG_POSITIVE,
            listOf("geometry_source"), listOf("dep_geometry"))
        val boundary = GlobalLatentVariable.verified("boundary:T:A:support", GlobalLatentKind.BOUNDARY_STIFFNESS, "unresolved support parameter",
            listOf("A"), "T", listOf("E"), "model_conditioned_boundary_parameter", "body_support", "positive_or_model_discrete",
            GlobalParameterization.LOG_POSITIVE, listOf("boundary_source"), listOf("dep_boundary"))
        val (_, audit, conflicts) = GlobalSystemAnalyzer.analyze(listOf(geometry, boundary), emptyList())
        assertTrue(conflicts.isEmpty())
        assertEquals(0, audit.rank)
        assertEquals(2, audit.nullity)
        assertEquals(GlobalSolverStatus.INSUFFICIENT_DATA, audit.solverStatus)
    }

    @Test fun `single exact ratio derives one relative combination and one scale gauge`() {
        val scope = scope()
        val latents = listOf(latent("mass:T:A", "A"), latent("mass:T:B", "B"))
        val ratio = factor("ratio", latents.map { it.latentId }, listOf(1.0, -1.0), 0.7, 0.0, scope = scope)
        val (_, audit, conflicts) = GlobalSystemAnalyzer.analyze(latents, listOf(ratio))
        assertTrue(conflicts.isEmpty())
        assertEquals(1, audit.rank)
        assertEquals(1, audit.nullity)
        assertEquals(GlobalSolverStatus.EXACT_CONSTRAINT_SYSTEM, audit.solverStatus)
        assertEquals(1, audit.identifiedCombinations.size)
    }

    @Test fun `compatible measurement anchor removes only its connected scale gauge`() {
        val scope = scope()
        val a = latent("mass:T:A", "A")
        val b = latent("mass:T:B", "B")
        val ratio = factor("ratio", listOf(a.latentId, b.latentId), listOf(1.0, -1.0), 0.7, 0.0, scope = scope)
        val anchor = factor("anchor", listOf(b.latentId), listOf(1.0), 0.0, 0.0, GlobalFactorRole.CALIBRATION_ANCHOR, scope)
        val (_, audit, _) = GlobalSystemAnalyzer.analyze(listOf(a, b), listOf(ratio, anchor))
        assertEquals(2, audit.rank)
        assertEquals(0, audit.nullity)
        assertEquals(listOf("anchor"), audit.connectedComponents.single().anchorFactorIds)
    }

    @Test fun `disconnected ratio components retain two independent scale gauges`() {
        val scope = scope()
        val latents = listOf("A", "B", "C", "D").map { latent("mass:T:$it", it) }
        val factors = listOf(
            factor("ab", latents.take(2).map { it.latentId }, listOf(1.0, -1.0), 0.5, 0.0, scope = scope),
            factor("cd", latents.takeLast(2).map { it.latentId }, listOf(1.0, -1.0), 0.8, 0.0, scope = scope),
        )
        val (_, audit, _) = GlobalSystemAnalyzer.analyze(latents, factors)
        assertEquals(2, audit.rank)
        assertEquals(2, audit.nullity)
        assertEquals(2, audit.connectedComponents.size)
        assertTrue(audit.connectedComponents.all { it.hasUnresolvedScaleGauge })
    }

    @Test fun `duplicate factor is structurally refused rather than counted twice`() {
        val scope = scope()
        val latents = listOf(latent("mass:T:A", "A"), latent("mass:T:B", "B"))
        val first = factor("f1", latents.map { it.latentId }, listOf(1.0, -1.0), 0.5, 0.1, scope = scope)
        val duplicate = factor("f2", latents.map { it.latentId }, listOf(1.0, -1.0), 0.5, 0.1, scope = scope)
        val (graph, audit, _) = GlobalSystemAnalyzer.analyze(latents, listOf(first, duplicate))
        assertEquals(setOf("f1", "f2"), graph.duplicateFactorIds.toSet())
        assertEquals(GlobalSolverStatus.INVALID, audit.solverStatus)
        assertEquals(0, audit.rank)
    }

    @Test fun `conflicting exact constraints are not compromised by least squares or jitter`() {
        val scope = scope()
        val latent = latent("mass:T:A", "A")
        val one = factor("exact1", listOf(latent.latentId), listOf(1.0), 0.0, 0.0, scope = scope)
        val two = factor("exact2", listOf(latent.latentId), listOf(1.0), 1.0, 0.0, scope = scope, dependency = "dep2")
        val (_, audit, conflicts) = GlobalSystemAnalyzer.analyze(listOf(latent), listOf(one, two))
        assertEquals(GlobalSolverStatus.FACTOR_CONFLICT, audit.solverStatus)
        assertEquals(1, conflicts.size)
        assertTrue(conflicts.single().diagnostics.contains("NO_JITTER_OR_LEAST_SQUARES_COMPROMISE"))
    }

    @Test fun `shared raw dependency with missing cross covariance withholds continuous uncertainty`() {
        val scope = scope()
        val latents = listOf(latent("mass:T:A", "A"), latent("mass:T:B", "B"), latent("mass:T:C", "C"))
        val first = factor("ab", latents.take(2).map { it.latentId }, listOf(1.0, -1.0), 0.5, 0.04, scope = scope)
        val second = factor("bc", latents.takeLast(2).map { it.latentId }, listOf(1.0, -1.0), 0.7, 0.04, scope = scope)
        val (graph, audit, _) = GlobalSystemAnalyzer.analyze(latents, listOf(first, second))
        assertTrue(graph.dependencyEdges.single().rawEvidenceOverlap)
        assertFalse(graph.dependencyEdges.single().crossCovarianceKnown)
        assertEquals(GlobalSolverStatus.MISSING_CROSS_COVARIANCE, audit.solverStatus)
        assertTrue(audit.identifiedCombinations.all { it.conditionalStandardDeviation == null })
    }

    @Test fun `explicit correlated covariance is jointly whitened`() {
        val scope = scope()
        val latents = listOf(latent("mass:T:A", "A"), latent("mass:T:B", "B"), latent("mass:T:C", "C"))
        val first = factor("ab", latents.take(2).map { it.latentId }, listOf(1.0, -1.0), 0.5, 0.04, scope = scope,
            covariance = mapOf("bc" to 0.01))
        val second = factor("bc", latents.takeLast(2).map { it.latentId }, listOf(1.0, -1.0), 0.7, 0.04, scope = scope,
            covariance = mapOf("ab" to 0.01))
        val (graph, audit, _) = GlobalSystemAnalyzer.analyze(latents, listOf(first, second))
        assertTrue(graph.dependencyEdges.single().crossCovarianceKnown)
        assertEquals(GlobalSolverStatus.CORRELATED_SYSTEM, audit.solverStatus)
        assertEquals(2, audit.rank)
        assertEquals(1, audit.nullity)
    }

    @Test fun `prior regularization and bounds cannot create structural identifiability`() {
        val scope = scope()
        val latent = latent("mass:T:A", "A")
        val prior = factor("prior", listOf(latent.latentId), listOf(1.0), 0.0, 1.0, GlobalFactorRole.PRIOR, scope)
        val (_, audit, _) = GlobalSystemAnalyzer.analyze(listOf(latent), listOf(prior))
        assertEquals(0, audit.rank)
        assertEquals(1, audit.nullity)
        assertEquals(GlobalSolverStatus.INSUFFICIENT_DATA, audit.solverStatus)
    }

    @Test fun `mass material layer starts only from exact frozen global handoff`() {
        val global = executeFixture()
        val handoff = GeneralizedGlobalHandoffFactory.toMassMaterial(global)
        val input = GeneralizedMassMaterialInputAdmission.admit(handoff)
        assertEquals(GeneralizedMassMaterialAdmissionStatus.NO_PRODUCT_LEVEL_INFERENCE_BEFORE_TARGET_IDENTIFIABILITY_AND_PROPERTY_MODEL_SPECIFICATION, input.status)
        assertTrue(input.sharedLatentFactorGraphJson.contains("identifiability_audit"))
        assertFalse(input.sharedLatentFactorGraphJson.contains("final_mass_kg"))
    }

    @Test fun `working and retained hypothesis limits preserve deterministic non-identifiability pruning provenance`() {
        val modal = GeneralizedModalSyntheticFixture.execute()
        val input = GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(modal))
        val product = GeneralizedGlobalInference.infer(input, GeneralizedGlobalConfiguration(maximumGlobalHypotheses = 1,
            maximumLatentsPerHypothesis = 128, maximumFactorsPerHypothesis = 256, maximumWorkingCombinations = 1))
        assertEquals(1, product.hypotheses.size)
        assertEquals(GlobalOutcome.RESOURCE_LIMITED, product.status)
        assertEquals(GlobalHypothesisCoverageStatus.INCOMPLETE_HYPOTHESIS_COVERAGE, product.hypothesisCoverage.status)
        assertTrue(product.performance.generatedHypothesisCount >= product.performance.retainedHypothesisCount)
        assertTrue(product.pruningRecords.all { "SEMANTIC_COVERAGE" in it.reason })
        assertTrue(product.pruningRecords.any { "MAXIMUM_WORKING_COMBINATIONS" in it.reason })
    }

    @Test fun `semantic coverage pruning is invariant to permutation and incidental identifiers`() {
        val first = listOf(
            candidate("opaque-a", "numeric", "mechanics:NUMERIC:GENERAL", "factor:FACTOR_BEARING"),
            candidate("opaque-b", "refusal", "mechanics:NONNUMERIC:PARTICIPANTS_INCOMPLETE", "factor:FACTOR_FREE"),
            candidate("opaque-c", "external", "mechanics:NONNUMERIC:IMPULSIVE_WITH_EXTERNAL_IMPULSE", "factor:FACTOR_FREE"),
        )
        val second = listOf(
            candidate("different-3", "external", "mechanics:NONNUMERIC:IMPULSIVE_WITH_EXTERNAL_IMPULSE", "factor:FACTOR_FREE"),
            candidate("different-1", "numeric", "mechanics:NUMERIC:GENERAL", "factor:FACTOR_BEARING"),
            candidate("different-2", "refusal", "mechanics:NONNUMERIC:PARTICIPANTS_INCOMPLETE", "factor:FACTOR_FREE"),
        )
        assertEquals(GlobalSemanticCoveragePruner.select(first, 3).retained.map { it.canonicalSemanticSignature },
            GlobalSemanticCoveragePruner.select(second, 3).retained.map { it.canonicalSemanticSignature })
    }

    @Test fun `bounded coverage retains factor and refusal classes without numeric preference`() {
        val candidates = (0 until 40).map { index -> candidate("null-$index", "null-$index", "mechanics:NONNUMERIC:PROLONGED_CONTACT", "factor:FACTOR_FREE") } +
            (0 until 40).map { index -> candidate("factor-$index", "factor-$index", "mechanics:NUMERIC:GENERAL", "factor:FACTOR_BEARING") }
        val result = GlobalSemanticCoveragePruner.select(candidates.reversed(), 2)
        val retainedClasses = result.retained.flatMap { it.semanticClasses }.toSet()
        assertTrue("factor:FACTOR_BEARING" in retainedClasses)
        assertTrue("factor:FACTOR_FREE" in retainedClasses)
        assertTrue("mechanics:NONNUMERIC:PROLONGED_CONTACT" in retainedClasses)
        assertFalse(result.complete)
    }

    @Test fun `exact semantic duplicates consume one slot while distinct classes remain distinct`() {
        val duplicateA = candidate("id-a", "same", "mechanics:NONNUMERIC:CONTACT_GEOMETRY_UNRESOLVED", "factor:FACTOR_FREE")
        val duplicateB = candidate("id-b", "same", "mechanics:NONNUMERIC:CONTACT_GEOMETRY_UNRESOLVED", "factor:FACTOR_FREE")
        val distinct = candidate("id-c", "different", "mechanics:NONNUMERIC:PARTICIPANTS_INCOMPLETE", "factor:FACTOR_FREE")
        val result = GlobalSemanticCoveragePruner.select(listOf(duplicateB, distinct, duplicateA), 2)
        assertEquals(2, result.canonicalCount)
        assertEquals(setOf("same", "different"), result.retained.map { it.canonicalSemanticSignature }.toSet())
        assertTrue(result.complete)
    }

    @Test fun `typed admitted mass anchor cannot attach without compatible mass latent and synthetic cannot claim physical evidence`() {
        val modal = GeneralizedModalSyntheticFixture.execute()
        val handoff = GeneralizedModalHandoffFactory.toGlobal(modal)
        val unanchored = GeneralizedGlobalInference.infer(GeneralizedSharedLatentInputAdmission.admit(handoff))
        val hypothesis = unanchored.hypotheses.first()
        val candidates = JSONObject(handoff.structuralConstraintMixtureJson).getJSONArray("body_structural_constraint_alternatives")
        val body = (0 until candidates.length()).asSequence().map { candidates.getJSONObject(it).getJSONArray("candidate_body_ids") }
            .first { it.length() > 0 }.getString(0)
        val eventNode = handoff.lineageContext.graph.nodes.first { it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS &&
            hypothesis.scope.eventHypothesisIds.any { event -> event in it.eventIds } }
        val directory = Files.createTempDirectory("gate7-global-anchor").toFile()
        val artifact = TypedEvidenceArtifact("global_mass_anchor", EvidenceArtifactKind.ABSOLUTE_MASS_ANCHOR,
            handoff.lineageContext.graph.sessionId, null, "synthetic_global_anchor_scope", null, null, listOf(body),
            hypothesis.scope.eventHypothesisIds, listOf(eventNode.nodeId), "kilogram", null, null, null, 0.05, "kilogram",
            "synthetic_reference_balance", "TEST_ONLY_NOT_PHYSICAL", listOf("dep_global_anchor"), EvidenceClass.SYNTHETIC_TEST,
            "ANALYTICALLY_VERIFIED", JSONObject().put("kilograms", 2.0).put("standard_deviation_kg", 0.05)
                .put("measurement_method", "synthetic_reference_balance").toString())
        val file = java.io.File(directory, "anchor.json").also { it.writeText(TypedEvidenceCodec.encode(artifact)) }
        val admitted = GeneralizedSharedLatentInputAdmission.admitAnchors(handoff, listOf(file), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        val anchored = GeneralizedGlobalInference.infer(admitted)
        assertTrue(admitted.lineageContext.graph.nodes.any { it.nodeId == "global_mass_anchor" && it.nodeKind == LineageNodeKind.ABSOLUTE_MASS_ANCHOR })
        assertTrue(anchored.hypotheses.all { branch -> branch.factors.none { it.role == GlobalFactorRole.CALIBRATION_ANCHOR } })
        assertTrue(anchored.hypotheses.flatMap { it.latentVariables }.none { it.anchorStatus == GlobalAnchorStatus.MEASUREMENT_ANCHORED })
        assertThrows(IllegalArgumentException::class.java) {
            GeneralizedSharedLatentInputAdmission.admitAnchors(handoff, listOf(file), LineageAdmissionPurpose.PHYSICAL_INFERENCE)
        }
    }

    @Test fun `sixteen manual bypass surfaces remain closed`() {
        val fixture = executeFixture()
        val checks = listOf(
            GlobalFactor::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            GlobalLatentVariable::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            GeneralizedSharedLatentInput::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            LineageBoundGeneralizedGlobalProduct::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            GeneralizedGlobalToMassMaterialHandoff::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            org.framechanics.app.gate8.material.GeneralizedMassMaterialInput::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic },
            GeneralizedGlobalInference::class.java.methods.filter { it.name == "infer" }.all { method -> method.parameterTypes.none { "Factor" in it.simpleName } },
            GeneralizedGlobalLineageExecutor::class.java.methods.filter { it.name == "execute" }.all { method -> method.parameterTypes.none { "Factor" in it.simpleName } },
            GeneralizedGlobalHandoffFactory::class.java.methods.single { it.name == "toMassMaterial" }.parameterTypes.single().simpleName == "LineageBoundGeneralizedGlobalProduct",
            GeneralizedMassMaterialInputAdmission::class.java.methods.single { it.name == "admit" }.parameterTypes.single().simpleName == "GeneralizedGlobalToMassMaterialHandoff",
            fixture.product.hypotheses.all { it.factors.all { factor -> factor.sourceNodeIds.isNotEmpty() } },
            fixture.product.hypotheses.all { it.factors.all { factor -> factor.dependencyGroupIds.isNotEmpty() } },
            fixture.product.hypotheses.all { it.scope.identityTopologyId.isNotBlank() },
            fixture.product.hypotheses.all { it.weightSemantics == "VECTOR_OF_UPSTREAM_RELATIVE_SCORES_NOT_PROBABILITY" },
            fixture.productJson.contains("product_level_mass_results\":\"ABSENT_GATE8_ONLY"),
            fixture.productJson.contains("product_level_material_results\":\"ABSENT_GATE8_ONLY"),
        )
        assertEquals(16, checks.size)
        assertTrue("failed bypass checks ${checks.mapIndexedNotNull { index, passed -> if (passed) null else index + 1 }}", checks.all { it })
    }

    private fun executeFixture(): LineageBoundGeneralizedGlobalProduct {
        val modal = GeneralizedModalSyntheticFixture.execute()
        return GeneralizedGlobalLineageExecutor.execute(GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(modal)))
    }

    private fun candidate(value: String, signature: String, vararg classes: String) =
        GlobalSemanticCoverageCandidate(value, signature, classes.toList())

    private fun scope() = GlobalDiscreteScope("W", "C", "T", listOf("E"), listOf("M"), emptyList(), listOf("Q"), emptyList(), emptyList())
    private fun latent(id: String, body: String) = GlobalLatentVariable.verified(id, GlobalLatentKind.MASS, "mass", listOf(body), "T", listOf("E"), "kg",
        "world", "positive", GlobalParameterization.LOG_POSITIVE, listOf("source"), listOf("dep"))
    private fun factor(id: String, latents: List<String>, coefficients: List<Double>, value: Double, variance: Double,
        role: GlobalFactorRole = GlobalFactorRole.DERIVED_MEASUREMENT, scope: GlobalDiscreteScope, dependency: String = "dep",
        covariance: Map<String, Double> = emptyMap()) = GlobalFactor.verified(id,
        if (role == GlobalFactorRole.CALIBRATION_ANCHOR) GlobalFactorKind.CALIBRATION_ANCHOR else GlobalFactorKind.MASS_RATIO,
        role, "analytic_test", latents, coefficients, value, "dimensionless", variance, variance == 0.0,
        if (covariance.isEmpty()) null else "block", covariance, listOf("source"), listOf(dependency),
        if (role == GlobalFactorRole.CALIBRATION_ANCHOR) listOf("calibration") else emptyList(), scope, listOf("ANALYTIC_TEST"),
        ScientificIdentifiabilityStatus.MODEL_DEPENDENT)
}
