package org.framechanics.app.gate6.generalized

import java.io.File
import java.lang.reflect.Modifier
import kotlin.math.abs
import org.framechanics.app.gate6.association.AdmittedAudiovisualAssociationEvidence
import org.framechanics.app.gate6.association.AudiovisualAssociationStatus
import org.framechanics.app.gate6.association.AudiovisualClockRelationKind
import org.framechanics.app.gate6.association.AudiovisualTopologyStatus
import org.framechanics.app.gate6.association.AudiovisualWeightSemantics
import org.framechanics.app.gate6.association.ClockResetState
import org.framechanics.app.gate6.association.EmissionDelayKind
import org.framechanics.app.gate6.association.GeneralizedAudiovisualHandoffFactory
import org.framechanics.app.gate6.association.GeneralizedAudiovisualLineageExecutor
import org.framechanics.app.gate6.association.LineageBoundAudiovisualAssociationProduct
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageNodeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeneralizedAudiovisualAssociationInferenceTest {
    @Test fun `known affine clock propagation and emission create compatible edges without forcing topology`() {
        val result = product()
        assertTrue(result.edges.toString(), result.edges.any { it.temporallyCompatible })
        assertTrue(result.topologies.any { it.status == AudiovisualTopologyStatus.ALL_NULL })
        assertTrue(result.diagnostics.contains("NO_NEAREST_EVENT_MATCHING"))
        assertTrue(result.edges.all { "TEMPORAL_COMPATIBILITY_USES_MAPPED_INTERVAL_AND_EXPLICIT_DELAYS_NOT_NEAREST_CENTRE" in it.diagnostics })
    }

    @Test fun `clock propagation emission gauge preserves only combined delay when uncalibrated`() {
        val result = product(AudiovisualFixtureOptions(clockCalibrated = false, propagationCalibrated = false, emissionCalibrated = false))
        val gauge = result.timingGauges.single()
        assertEquals(ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, gauge.individualStatus)
        assertTrue(gauge.dimensionlessNullDirections.size >= 2)
        assertTrue(gauge.identifiableCombination.contains("clock_offset + propagation_delay + emission_delay"))
    }

    @Test fun `common clock and nonzero propagation remain explicit`() {
        val result = product(AudiovisualFixtureOptions(commonClock = true, clockKind = AudiovisualClockRelationKind.IDENTICAL_DOMAIN,
            propagationDelay = 0.002..0.004, emissionDelay = 0.0..0.001))
        assertTrue(result.edges.all { it.clockHypothesisId == "clock_primary" })
        assertTrue(result.edges.toString(), result.edges.any { it.predictedAudioOnsetSeconds != null })
    }

    @Test fun `multiple clock mappings remain conditional and are never averaged`() {
        val result = product(AudiovisualFixtureOptions(secondClockOffsetDeltaSeconds = .4, clockCalibrated = false))
        assertTrue(result.topologies.mapNotNull { it.clockHypothesisId }.containsAll(listOf("clock_primary", "clock_alternative")))
        assertTrue(result.edges.map { it.clockHypothesisId }.toSet().size == 2)
        assertFalse(result.diagnostics.any { "AVERAGED_CLOCK" in it })
    }

    @Test fun `unknown clock supports many mappings and retains all null hypotheses`() {
        val result = product(AudiovisualFixtureOptions(clockKind = AudiovisualClockRelationKind.NOT_IDENTIFIABLE,
            clockDriftFraction = null, propagationDelay = null, propagationCalibrated = false,
            emissionKind = EmissionDelayKind.NOT_IDENTIFIABLE, emissionDelay = null, emissionCalibrated = false))
        assertEquals(result.edges.toString(), AudiovisualAssociationStatus.CLOCK_RELATION_NOT_IDENTIFIABLE, result.status)
        assertTrue(result.edges.all { it.identifiability == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE })
        assertTrue(result.topologies.any { it.status == AudiovisualTopologyStatus.ALL_NULL })
    }

    @Test fun `one to many and many to one topologies are explicit under unresolved timing`() {
        val result = product(AudiovisualFixtureOptions(signalCase = AcousticSignalCase.TWO_CLICKS_AND_TONE,
            clockKind = AudiovisualClockRelationKind.NOT_IDENTIFIABLE, clockDriftFraction = null,
            propagationDelay = null, propagationCalibrated = false, emissionKind = EmissionDelayKind.NOT_IDENTIFIABLE,
            emissionDelay = null, emissionCalibrated = false), GeneralizedAudiovisualSyntheticFixture.configuration(maximumEdges = 512, maximumTopologies = 256))
        assertTrue(result.performance.acousticTransientCount >= 2)
        assertTrue(result.topologies.any { "ONE_VISUAL_EVENT_TO_MULTIPLE_ACOUSTIC_TRANSIENTS" in it.diagnostics })
        assertTrue(result.topologies.any { "MULTIPLE_VISUAL_EVENTS_TO_ONE_UNRESOLVED_TRANSIENT" in it.diagnostics })
    }

    @Test fun `no sound no visual and unrelated branches are first class`() {
        val result = product()
        val nullTopology = result.topologies.first { it.status == AudiovisualTopologyStatus.ALL_NULL }
        assertEquals(result.performance.visualEventCount, nullTopology.unmatchedVisualEventIds.size)
        assertEquals(result.performance.acousticTransientCount, nullTopology.unmatchedAcousticTransientIds.size)
        assertEquals(nullTopology.unmatchedAcousticTransientIds, nullTopology.unrelatedAcousticTransientIds)
        assertTrue(nullTopology.diagnostics.any { it.contains("NO_IDENTIFIABLE_ACOUSTIC_COUNTERPART") })
    }

    @Test fun `supported visual events with no acoustic candidate return explicit no counterpart status`() {
        val result = product(AudiovisualFixtureOptions(signalCase = AcousticSignalCase.SILENCE))
        assertEquals(AudiovisualAssociationStatus.NO_ACOUSTIC_COUNTERPART_SUPPORTED, result.status)
        assertTrue(result.edges.isEmpty())
        assertTrue(result.topologies.all { it.status == AudiovisualTopologyStatus.ALL_NULL })
    }

    @Test fun `scores are relative not probabilities and broad ambiguity is not collapsed`() {
        val result = product(AudiovisualFixtureOptions(clockCalibrated = false, secondClockOffsetDeltaSeconds = .001))
        assertTrue(result.topologies.all { it.weightSemantics == AudiovisualWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY })
        assertTrue(result.topologies.size > 1)
        assertFalse(result.topologies.sumOf { it.relativeScore }.let { abs(it - 1.0) < 1e-12 })
    }

    @Test fun `association lineage binds event transient clock propagation edges and root`() {
        val accepted = GeneralizedAudiovisualSyntheticFixture.execute()
        val kinds = accepted.context.graph.nodes.map { it.nodeKind }.toSet()
        assertTrue(kinds.containsAll(setOf(LineageNodeKind.AUDIOVISUAL_CLOCK_RELATION_EVIDENCE, LineageNodeKind.ACOUSTIC_PROPAGATION_EVIDENCE,
            LineageNodeKind.AUDIOVISUAL_ASSOCIATION_HYPOTHESIS, LineageNodeKind.GENERALIZED_AUDIOVISUAL_ASSOCIATION_MIXTURE)))
        val root = accepted.context.graph.nodes.single { it.nodeId == accepted.resultNodeId }
        assertEquals(accepted.productJson, root.payloadJson)
    }

    @Test fun `strict modal handoff carries candidates but no component body material mass or impact claim`() {
        val accepted = GeneralizedAudiovisualSyntheticFixture.execute()
        val handoff = GeneralizedAudiovisualHandoffFactory.toModal(accepted)
        val lower = handoff.eventAcousticCandidateJson.lowercase()
        assertTrue(lower.contains("component_to_body_assignment\":\"absent"))
        assertFalse(lower.contains("mass_kg")); assertFalse(lower.contains("material_class")); assertFalse(lower.contains("confirmed_impact"))
        assertTrue(handoff.diagnostics.contains("NO_COMPONENT_TO_BODY_ASSIGNMENT"))
    }

    @Test fun `altered clock and propagation evidence refuse execution`() {
        val clockInput = GeneralizedAudiovisualSyntheticFixture.admitted()
        File(clockInput.clock.canonicalPath).appendText(" ")
        expectFailure("CLOCK_EVIDENCE_CHANGED") { GeneralizedAudiovisualLineageExecutor.execute(clockInput, GeneralizedAudiovisualSyntheticFixture.configuration()) }
        val propagationInput = GeneralizedAudiovisualSyntheticFixture.admitted()
        File(propagationInput.propagation.canonicalPath).appendText(" ")
        expectFailure("PROPAGATION_EVIDENCE_CHANGED") { GeneralizedAudiovisualLineageExecutor.execute(propagationInput, GeneralizedAudiovisualSyntheticFixture.configuration()) }
    }

    @Test fun `wrong sessions clocks duplicate dependencies and fabricated zero delay refuse admission`() {
        expectFailure("SESSION_MISMATCH") { GeneralizedAudiovisualSyntheticFixture.admitted(AudiovisualFixtureOptions(sessionOverride = "wrong")) }
        expectFailure("CLOCK_DOMAIN_SCOPE_MISMATCH") { GeneralizedAudiovisualSyntheticFixture.admitted(AudiovisualFixtureOptions(audioClockOverride = "wrong_audio_clock")) }
        expectFailure("DEPENDENCIES_INVALID") { GeneralizedAudiovisualSyntheticFixture.admitted(AudiovisualFixtureOptions(clockDependencies = listOf("dep", "dep"))) }
        expectFailure("DOES_NOT_ENCLOSE") { GeneralizedAudiovisualSyntheticFixture.admitted(AudiovisualFixtureOptions(
            propagationDelay = 0.0..0.0, distance = 1.0..1.0, soundSpeed = 340.0..350.0)) }
    }

    @Test fun `synthetic and caller labelled evidence cannot become physical association input`() {
        val synthetic = GeneralizedAudiovisualSyntheticFixture.admitted()
        assertEquals(EvidenceClass.SYNTHETIC_TEST, synthetic.clock.evidenceClass)
        expectFailure("CALLER_CREATED_AUDIOVISUAL_EVIDENCE_NOT_PHYSICAL") {
            physicalAdmissionAttempt(AudiovisualFixtureOptions(evidenceClass = EvidenceClass.PHYSICAL_MEASUREMENT))
        }
        expectFailure("SYNTHETIC_AUDIOVISUAL_EVIDENCE_NOT_PHYSICAL") { physicalAdmissionAttempt(AudiovisualFixtureOptions()) }
    }

    @Test fun `manual edges nearest insertion mechanics material and post computation attachment have no accepted route`() {
        assertTrue(LineageBoundAudiovisualAssociationProduct::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val execute = GeneralizedAudiovisualLineageExecutor::class.java.methods.single { it.name == "execute" }
        assertEquals(AdmittedAudiovisualAssociationEvidence::class.java, execute.parameterTypes.first())
        assertFalse(execute.parameterTypes.any { type -> listOf("Edge", "Nearest", "Mechanics", "Material", "Mode").any { it in type.simpleName } })
    }

    @Test fun `clock reset or unsupported mapping cannot be overridden by timing mechanics or material`() {
        val result = product(AudiovisualFixtureOptions(clockKind = AudiovisualClockRelationKind.UNSUPPORTED, clockDriftFraction = null,
            resetState = ClockResetState.RESET_ESTABLISHED, propagationDelay = 0.0..0.0, emissionDelay = 0.0..0.0))
        assertEquals(AudiovisualAssociationStatus.MODEL_INADEQUATE, result.status)
        assertTrue(result.edges.none { it.temporallyCompatible })
        assertTrue(result.topologies.all { it.edgeIds.isEmpty() })
    }

    @Test fun `bounded pruning preserves null and alternative clock hypotheses deterministically`() {
        val options = AudiovisualFixtureOptions(secondClockOffsetDeltaSeconds = .01, clockCalibrated = false)
        val config = GeneralizedAudiovisualSyntheticFixture.configuration(maximumEdges = 8, maximumTopologies = 5)
        val first = product(options, config); val second = product(options, config)
        assertTrue(first.performance.retainedEdgeCount <= 8); assertTrue(first.performance.retainedTopologyCount <= 5)
        assertTrue(first.topologies.any { it.status == AudiovisualTopologyStatus.ALL_NULL })
        assertTrue(first.topologies.mapNotNull { it.clockHypothesisId }.toSet().containsAll(setOf("clock_primary", "clock_alternative")))
        assertEquals(first.topologies.map { it.topologyId }, second.topologies.map { it.topologyId })
    }

    @Test fun `working hypothesis cap is hard while null branch survives`() {
        val result = product(AudiovisualFixtureOptions(signalCase = AcousticSignalCase.TWO_CLICKS_AND_TONE,
            secondClockOffsetDeltaSeconds = .01), GeneralizedAudiovisualSyntheticFixture.configuration(maximumEdges = 64, maximumTopologies = 5)
            .copy(maximumWorkingHypotheses = 7))
        assertTrue(result.performance.generatedEdgeCount <= 7)
        assertTrue(result.topologies.any { it.status == AudiovisualTopologyStatus.ALL_NULL })
    }

    private fun product(options: AudiovisualFixtureOptions = AudiovisualFixtureOptions(), config: org.framechanics.app.gate6.association.AudiovisualAssociationConfiguration = GeneralizedAudiovisualSyntheticFixture.configuration()) =
        GeneralizedAudiovisualSyntheticFixture.execute(options, config).product

    private fun physicalAdmissionAttempt(options: AudiovisualFixtureOptions) {
        // The normal fixture admission is synthetic-purpose; reconstruct exact files and invoke physical purpose through the production admission.
        val accepted = GeneralizedAcousticSyntheticFixture.execute(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE))
        val acoustic = GeneralizedAcousticHandoffFactory.toAudiovisual(accepted)
        val boundary = org.framechanics.app.gate6.association.GeneralizedAudiovisualAssociationAdmission.admit(acoustic, GeneralizedAcousticSyntheticFixture.boundary)
        val files = GeneralizedAudiovisualSyntheticFixture.evidenceFiles(boundary.visualEventTimingAlternativesJson, acoustic.transientEvidenceJson,
            acoustic.audioClockDomainId, accepted.context.graph.sessionId, accepted.resultNodeId, options)
        org.framechanics.app.gate6.association.GeneralizedAudiovisualEvidenceAdmission.admit(boundary, files.first, files.second,
            org.framechanics.app.lineage.LineageAdmissionPurpose.PHYSICAL_INFERENCE)
    }

    private fun expectFailure(fragment: String, block: () -> Unit) {
        try { block(); fail("Expected failure containing $fragment") } catch (error: IllegalArgumentException) {
            assertTrue("${error.message} did not contain $fragment", error.message.orEmpty().contains(fragment, ignoreCase = true))
        }
    }
}
