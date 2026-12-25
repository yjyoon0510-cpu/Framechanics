package org.framechanics.app.gate6.generalized

import java.io.File
import java.lang.reflect.Modifier
import org.framechanics.app.gate6.association.GeneralizedAudiovisualHandoffFactory
import org.framechanics.app.gate6.modal.AdmittedModalVibrationEvidence
import org.framechanics.app.gate6.modal.GeneralizedModalEvidenceAdmission
import org.framechanics.app.gate6.modal.GeneralizedModalHandoffFactory
import org.framechanics.app.gate6.modal.GeneralizedModalLineageExecutor
import org.framechanics.app.gate6.modal.GeneralizedModalVibrationInputAdmission
import org.framechanics.app.gate6.modal.GeneralizedModalVibrationProduct
import org.framechanics.app.gate6.modal.LineageBoundGeneralizedModalProduct
import org.framechanics.app.gate6.modal.ModalFrequencyRelation
import org.framechanics.app.gate6.modal.ModalOwnerKind
import org.framechanics.app.gate6.modal.StructuralBoundaryKind
import org.framechanics.app.gate6.modal.StructuralGeometryScaleStatus
import org.framechanics.app.gate6.modal.StructuralModelFamily
import org.framechanics.app.gate6.modal.StructuralResponseKind
import org.framechanics.app.gate6.modal.VisualMotionAlternative
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageNodeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeneralizedModalVibrationInferenceTest {
    @Test fun `matched audiovisual evidence yields conditional modes while null support room and coupled branches survive`() {
        val product = product()
        assertTrue(product.candidates.any { it.frequencyRelation == ModalFrequencyRelation.COMPATIBLE_SAME_MODE })
        assertTrue(product.candidates.any { it.ownerKind == ModalOwnerKind.NO_STRUCTURAL_MODE })
        assertTrue(product.candidates.any { it.ownerKind == ModalOwnerKind.ANONYMOUS_BODY })
        assertTrue(product.candidates.any { it.ownerKind == ModalOwnerKind.SUPPORT_OR_ENVIRONMENT })
        assertTrue(product.candidates.any { it.ownerKind == ModalOwnerKind.COUPLED_BODY_SUPPORT })
        assertTrue(product.candidates.any { it.ownerKind == ModalOwnerKind.ROOM_OR_DEVICE_RESPONSE })
        assertEquals(ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, product.identifiability)
    }

    @Test fun `frequency intervals harmonics aliases and coincidence remain distinct and never nearest matched`() {
        assertTrue(product(ModalFixtureOptions(frequencyScale = 2.0)).candidates.any { it.frequencyRelation == ModalFrequencyRelation.HARMONICALLY_RELATED })
        val far = product(ModalFixtureOptions(frequencyOffsetHz = 73.0))
        assertTrue(far.candidates.any { it.frequencyRelation == ModalFrequencyRelation.COINCIDENTAL_FREQUENCIES })
        assertTrue(far.diagnostics.contains("NO_NEAREST_FREQUENCY_MATCHING"))
        val acoustic = product().candidates.first { it.acousticComponentIds.isNotEmpty() }.frequencyIntervalHz!!
        val aliased = product(ModalFixtureOptions(frequencyOffsetHz = 73.0, aliasIntervals = listOf(acoustic)))
        assertTrue(aliased.candidates.any { it.frequencyRelation == ModalFrequencyRelation.ALIAS_ALTERNATIVE })
    }

    @Test fun `rigid camera and artifact alternatives are retained rather than residualized to truth`() {
        val candidate = product().candidates.first { it.visualObservationIds.isNotEmpty() }
        assertTrue(candidate.diagnostics.any { it.contains("RIGID") || it.contains("CAMERA") })
        assertTrue(product().diagnostics.contains("RIGID_CAMERA_DEFORMATION_ARTIFACT_ALTERNATIVES_RETAINED"))
    }

    @Test fun `boundary alternative enumeration order does not change synthetic evidence meaning`() {
        val first = GeneralizedModalSyntheticFixture.execute(ModalFixtureOptions(
            boundaryKinds = listOf(StructuralBoundaryKind.FREE_FREE, StructuralBoundaryKind.UNKNOWN_BOUNDARY),
            stableEvidencePrefix = "boundary_order",
        ))
        val reversed = GeneralizedModalSyntheticFixture.execute(ModalFixtureOptions(
            boundaryKinds = listOf(StructuralBoundaryKind.UNKNOWN_BOUNDARY, StructuralBoundaryKind.FREE_FREE),
            stableEvidencePrefix = "boundary_order",
        ))
        assertEquals(first.productJson, reversed.productJson)
    }

    @Test fun `duplicate boundary transport is one admitted alternative not additional information`() {
        val options = ModalFixtureOptions(
            boundaryKinds = listOf(StructuralBoundaryKind.FREE_FREE, StructuralBoundaryKind.UNKNOWN_BOUNDARY, StructuralBoundaryKind.FREE_FREE),
            stableEvidencePrefix = "boundary_duplicate",
        )
        val admitted = GeneralizedModalSyntheticFixture.admitted(options)
        assertEquals(2, admitted.structuralBoundary.hypotheses.size)
        val baseline = product(ModalFixtureOptions(
            boundaryKinds = listOf(StructuralBoundaryKind.FREE_FREE, StructuralBoundaryKind.UNKNOWN_BOUNDARY),
            stableEvidencePrefix = "boundary_duplicate",
        ))
        val duplicated = product(options)
        assertEquals(
            baseline.candidates.size,
            duplicated.candidates.size,
        )
        assertEquals(
            baseline.candidates.mapNotNull { it.boundaryHypothesisId }.toSet().size,
            duplicated.candidates.mapNotNull { it.boundaryHypothesisId }.toSet().size,
        )
    }

    @Test fun `rigid camera evidence and event participation cannot create body mode ownership`() {
        val product = product(ModalFixtureOptions(motionAlternatives = listOf(VisualMotionAlternative.RIGID_TRANSLATION,
            VisualMotionAlternative.RIGID_ROTATION, VisualMotionAlternative.CAMERA_RESIDUAL, VisualMotionAlternative.TRACKING_ARTIFACT)))
        assertTrue(product.candidates.any { it.visualObservationIds.isNotEmpty() })
        assertFalse(product.candidates.any { it.ownerKind == ModalOwnerKind.ANONYMOUS_BODY || it.ownerKind == ModalOwnerKind.COUPLED_BODY_SUPPORT })
        assertTrue(product.candidates.any { it.ownerKind == ModalOwnerKind.SOURCE_UNRESOLVED })
    }

    @Test fun `finite exposure is represented and missing visual amplitude cannot refute vibration`() {
        val product = product(ModalFixtureOptions(exposureSeconds = .01..0.02))
        assertTrue(product.candidates.flatMap { it.diagnostics }.any { it.startsWith("FINITE_EXPOSURE_SINC_MAGNITUDE_INTERVAL=") })
        assertTrue(product.candidates.flatMap { it.diagnostics }.contains("MISSING_VISUAL_VIBRATION_IS_NOT_NO_VIBRATION_EVIDENCE"))
    }

    @Test fun `partial geometry admits beam conditionally but generic family and unknown boundary remain`() {
        val product = product()
        assertTrue(product.candidates.any { it.structuralModelFamily == StructuralModelFamily.BEAM_LIKE_FLEXURAL })
        assertTrue(product.candidates.any { it.structuralModelFamily == StructuralModelFamily.GENERIC_MODAL_BASIS })
        assertTrue(product.candidates.any { candidate -> candidate.boundaryHypothesisId?.contains("boundary_1") == true })
        assertTrue(product.candidates.filter { it.structuralModelFamily == StructuralModelFamily.BEAM_LIKE_FLEXURAL }
            .flatMap { it.constraints }.any { it.expression.contains("model_derived_continuum") })
    }

    @Test fun `mode index and count remain uncertain including zero and unknown index`() {
        val product = product()
        assertTrue(product.countAlternatives.any { 0 in it.countInterval && it.status == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE })
        assertTrue(product.candidates.filter { it.ownerKind != ModalOwnerKind.NO_STRUCTURAL_MODE }.all { candidate ->
            candidate.modeIndexAlternatives.any { it.modeIndex == null } && candidate.modeIndexAlternatives.any { it.modeIndex == 1 }
        })
    }

    @Test fun `free forced nonlinear and time varying alternatives are explicit without fixed mode fit`() {
        val responses = listOf(StructuralResponseKind.FORCED_RESPONSE, StructuralResponseKind.WEAKLY_NONLINEAR,
            StructuralResponseKind.TIME_VARYING, StructuralResponseKind.MODEL_INADEQUATE)
        val product = product(ModalFixtureOptions(responseAlternatives = responses))
        assertTrue(product.candidates.any { it.responseAlternatives.containsAll(responses) })
        assertTrue(product.candidates.any { it.modelAdequacy == "MODEL_INADEQUATE" })
    }

    @Test fun `visual mode shape retains complex scale phase projection sparse and nodal gauges`() {
        val shape = product(ModalFixtureOptions(observedShapeSamples = 2)).candidates.mapNotNull { it.projectedModeShape }.first()
        assertTrue(shape.normalizationGauge.contains("ARBITRARY"))
        assertTrue(shape.phaseSignGauge.contains("PHASE"))
        assertTrue(shape.diagnostics.contains("NODAL_LOW_MOTION_NOT_BOUNDARY_PROOF"))
        assertEquals(ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE, shape.identifiability)
    }

    @Test fun `structural gauges identify only ratios and emit no final material or mass number`() {
        val accepted = GeneralizedModalSyntheticFixture.execute()
        val text = accepted.productJson.lowercase()
        assertTrue(text.contains("k_to_ck_and_m_to_cm") || text.contains("common_stiffness_inertia_scale"))
        assertTrue(text.contains("stiffness_to_inertia_combination"))
        assertTrue(text.contains("absent_forbidden_in_modal_layer"))
        assertFalse(text.contains("mass_kg")); assertFalse(text.contains("youngs_modulus_pa")); assertFalse(text.contains("material_class"))
        assertTrue(accepted.product.candidates.flatMap { it.gauges }.any { it.identifiableCombination.contains("stiffness - log_generalized_inertia") })
        assertTrue(accepted.product.candidates.flatMap { it.gauges }.flatMap { it.diagnostics }.any { it.startsWith("IDENTIFIABILITY_METHOD=") })
    }

    @Test fun `damping stays admitted component evidence and never intrinsic material damping`() {
        val candidate = product().candidates.first { it.dampingEvidenceJson != null }
        assertTrue(candidate.diagnostics.contains("ACOUSTIC_DECAY_NOT_INTRINSIC_MATERIAL_DAMPING"))
        assertFalse(candidate.diagnostics.any { it.contains("MATERIAL_DAMPING_IDENTIFIED") })
    }

    @Test fun `lineage binds association visual geometry boundary candidates and exact mixture`() {
        val accepted = GeneralizedModalSyntheticFixture.execute()
        val kinds = accepted.context.graph.nodes.map { it.nodeKind }.toSet()
        assertTrue(kinds.containsAll(setOf(LineageNodeKind.VISUAL_VIBRATION_EVIDENCE, LineageNodeKind.STRUCTURAL_GEOMETRY_EVIDENCE,
            LineageNodeKind.STRUCTURAL_BOUNDARY_EVIDENCE, LineageNodeKind.STRUCTURAL_MODE_HYPOTHESIS,
            LineageNodeKind.GENERALIZED_MODAL_VIBRATION_MIXTURE)))
        assertEquals(accepted.productJson, accepted.context.graph.nodes.single { it.nodeId == accepted.resultNodeId }.payloadJson)
    }

    @Test fun `strict global handoff retains constraints alternatives gauges and dependencies without solving material or mass`() {
        val handoff = GeneralizedModalHandoffFactory.toGlobal(GeneralizedModalSyntheticFixture.execute())
        val text = handoff.structuralConstraintMixtureJson.lowercase()
        assertTrue(text.contains("body_structural_constraint_alternatives")); assertTrue(text.contains("dependency_group_ids"))
        assertTrue(text.contains("absent_requires_later_global_inference")); assertFalse(text.contains("mass_kg"))
    }

    @Test fun `deterministic resource cap retains mandatory no mode and owner alternatives`() {
        val config = GeneralizedModalSyntheticFixture.configuration(maximumCandidates = 16)
        val first = product(config = config); val second = product(config = config)
        assertTrue(first.performance.retainedCandidateCount <= 16)
        assertTrue(first.candidates.any { it.ownerKind == ModalOwnerKind.NO_STRUCTURAL_MODE })
        assertTrue(first.candidates.any { it.ownerKind == ModalOwnerKind.ANONYMOUS_BODY })
        assertTrue(first.candidates.any { it.ownerKind == ModalOwnerKind.SUPPORT_OR_ENVIRONMENT })
        assertEquals(first.candidates.map { it.modeHypothesisId }, second.candidates.map { it.modeHypothesisId })
        assertTrue(first.performance.estimatedStateBytes > 0 && first.performance.runtimeNanos > 0)
    }

    @Test fun `wrong session body topology camera and source lineage refuse`() {
        expectFailure("SESSION_MISMATCH") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(sessionOverride = "wrong")) }
        expectFailure("BODY_SCOPE_NOT_ADMITTED") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(bodyOverride = "body_manual")) }
        expectFailure("TOPOLOGY_NOT_ADMITTED") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(topologyOverride = "topology_manual")) }
        expectFailure("CAMERA_HYPOTHESIS_NOT_ADMITTED") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(cameraOverride = "camera_manual")) }
        expectFailure("SOURCE_NOT_ADMITTED") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(sourceIds = listOf("manual_source"))) }
    }

    @Test fun `manual metric geometry boundary label covariance and repeated dependency bypasses refuse`() {
        expectFailure("UNANCHORED_METRIC_GEOMETRY") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(
            scaleStatus = StructuralGeometryScaleStatus.METRIC_ANCHORED, dimensionUnit = "metre", metricAnchorNodeId = "manual_scale")) }
        expectFailure("MUST_RETAIN_UNKNOWN") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(boundaryKinds = listOf(StructuralBoundaryKind.FIXED_OR_CLAMPED_LIKE))) }
        expectFailure("COVARIANCE_NOT_POSITIVE_SEMIDEFINITE") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(
            covariance = listOf(listOf(1.0, 2.0), listOf(2.0, 1.0)))) }
        expectFailure("DEPENDENCIES_INVALID") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(dependencies = listOf("dup", "dup"))) }
        expectFailure("SOLE_MOTION_ALTERNATIVE") { GeneralizedModalSyntheticFixture.admitted(ModalFixtureOptions(
            motionAlternatives = listOf(VisualMotionAlternative.STRUCTURAL_DEFORMATION_CANDIDATE))) }
    }

    @Test fun `synthetic and caller labelled artifacts cannot enter physical purpose`() {
        expectFailure("SYNTHETIC_MODAL_EVIDENCE_NOT_PHYSICAL") { physicalAdmission(ModalFixtureOptions()) }
        expectFailure("CALLER_CREATED_MODAL_EVIDENCE_NOT_PHYSICAL") { physicalAdmission(ModalFixtureOptions(
            evidenceClass = EvidenceClass.PHYSICAL_MEASUREMENT, sourceIds = emptyList())) }
        expectFailure("PHYSICAL_SOURCE_LINEAGE_INCOMPLETE") { physicalAdmission(ModalFixtureOptions(evidenceClass = EvidenceClass.PHYSICAL_MEASUREMENT)) }
    }

    @Test fun `changed evidence and post computation attachment refuse exact execution`() {
        val visual = GeneralizedModalSyntheticFixture.admitted(); File(visual.visual.canonicalPath).appendText(" ")
        expectFailure("VISUAL_VIBRATION_EVIDENCE_CHANGED") { GeneralizedModalLineageExecutor.execute(visual, GeneralizedModalSyntheticFixture.configuration()) }
        val geometry = GeneralizedModalSyntheticFixture.admitted(); File(geometry.geometry.canonicalPath).appendText(" ")
        expectFailure("STRUCTURAL_GEOMETRY_EVIDENCE_CHANGED") { GeneralizedModalLineageExecutor.execute(geometry, GeneralizedModalSyntheticFixture.configuration()) }
        val boundary = GeneralizedModalSyntheticFixture.admitted(); File(boundary.structuralBoundary.canonicalPath).appendText(" ")
        expectFailure("STRUCTURAL_BOUNDARY_EVIDENCE_CHANGED") { GeneralizedModalLineageExecutor.execute(boundary, GeneralizedModalSyntheticFixture.configuration()) }
    }

    @Test fun `mode products cannot be caller constructed or injected as inference inputs`() {
        assertTrue(LineageBoundGeneralizedModalProduct::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val execute = GeneralizedModalLineageExecutor::class.java.methods.single { it.name == "execute" }
        assertEquals(AdmittedModalVibrationEvidence::class.java, execute.parameterTypes.first())
        assertFalse(execute.parameterTypes.any { type -> listOf("ModeCandidate", "BodyAssignment", "Material", "Mass", "BoundaryKind").any { it in type.simpleName } })
    }

    private fun product(options: ModalFixtureOptions = ModalFixtureOptions(),
        config: org.framechanics.app.gate6.modal.GeneralizedModalConfiguration = GeneralizedModalSyntheticFixture.configuration()): GeneralizedModalVibrationProduct =
        GeneralizedModalSyntheticFixture.execute(options, config).product

    private fun physicalAdmission(options: ModalFixtureOptions) {
        val association = GeneralizedAudiovisualSyntheticFixture.execute()
        val boundary = GeneralizedModalVibrationInputAdmission.admit(GeneralizedAudiovisualHandoffFactory.toModal(association))
        val files = GeneralizedModalSyntheticFixture.evidenceFiles(boundary.eventAcousticCandidateJson, association, options)
        GeneralizedModalEvidenceAdmission.admit(boundary, files.visual, files.geometry, files.boundary, LineageAdmissionPurpose.PHYSICAL_INFERENCE)
    }

    private fun expectFailure(fragment: String, block: () -> Unit) {
        try { block(); fail("Expected failure containing $fragment") } catch (error: IllegalArgumentException) {
            assertTrue("${error.message} did not contain $fragment", error.message.orEmpty().contains(fragment, ignoreCase = true))
        }
    }
}
