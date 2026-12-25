package org.framechanics.app.gate5.worldstate

import java.lang.reflect.Modifier
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageNodeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeneralizedMechanicsInferenceTest {
    @Test fun `unenriched Gate 4 handoff preserves no-admissible and scope-refusal mechanics`() {
        val result = GeneralizedMechanicsInference.infer(pair.input, configuration())
        val hypotheses = result.eventMixtures.flatMap { it.hypotheses }
        assertEquals(GeneralizedMechanicsStatus.CONDITIONAL_MIXTURE, result.status)
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL })
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.PARTICIPANTS_INCOMPLETE })
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.IMPULSIVE_WITH_EXTERNAL_IMPULSE })
        assertTrue(hypotheses.filter { it.model != ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL }
            .all { it.quantities.isEmpty() && it.contactIds.isEmpty() && it.participantIds.isEmpty() })
    }

    @Test fun `isolated equal mass vector exchange yields ratio only and common scale gauge`() {
        val result = infer()
        val isolated = result.eventMixtures.flatMap { it.hypotheses }.first { it.model == ConditionalMechanicsModel.ISOLATED_IMPULSIVE_PAIR }
        val ratio = isolated.quantities.single { it.quantityId.startsWith("mass_ratio:") }
        assertEquals(1.0, ratio.scalarValue!!, 1e-12)
        assertEquals("dimensionless_ratio", ratio.unit)
        assertEquals(ScientificIdentifiabilityStatus.MODEL_DEPENDENT, ratio.identifiability)
        assertTrue(isolated.gauges.any { it.gaugeId == "common_mass_impulse_scale" && it.status == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE })
        assertTrue(result.eventMixtures.flatMap { it.hypotheses }.any { it.model == ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL })
    }

    @Test fun `restitution uses resolved contact point velocity and uncertainty`() {
        val isolated = infer().eventMixtures.flatMap { it.hypotheses }.first { it.model == ConditionalMechanicsModel.ISOLATED_IMPULSIVE_PAIR }
        val restitution = isolated.quantities.single { it.quantityId.startsWith("normal_restitution:") }
        assertEquals(1.0, restitution.scalarValue!!, 1e-12)
        assertNotNull(restitution.standardDeviation)
        assertTrue(restitution.assumptions.any { it.contains("CONTACT_POINT") })
    }

    @Test fun `sliding ratio and sticking lower bound remain separate regime hypotheses`() {
        val hypotheses = infer().eventMixtures.flatMap { it.hypotheses }
        val sliding = hypotheses.single { it.model == ConditionalMechanicsModel.SLIDING_CONTACT }
        val sticking = hypotheses.single { it.model == ConditionalMechanicsModel.STICKING_CONTACT }
        assertEquals(0.2, sliding.quantities.single { it.quantityId.startsWith("effective_sliding") }.scalarValue!!, 1e-12)
        val bound = sticking.quantities.single { it.quantityId.startsWith("minimum_static") }
        assertEquals(0.2, bound.lowerBound!!, 1e-12)
        assertNull(bound.scalarValue)
    }

    @Test fun `external support or hidden impulse prevents isolated mass ratio`() {
        val result = infer(MechanicsEvidenceOptions(externalImpulseStatus = "RETAINED", isolationStatus = MechanicsIsolationStatus.EXTERNAL_OR_SUPPORT_REMAINS))
        val conditional = result.eventMixtures.flatMap { it.hypotheses }
        assertTrue(conditional.any { it.model == ConditionalMechanicsModel.IMPULSIVE_WITH_EXTERNAL_IMPULSE })
        assertTrue(conditional.flatMap { it.quantities }.none { it.quantityId.startsWith("mass_ratio:") })
    }

    @Test fun `three body simultaneous contact reports only net combinations`() {
        val base = three
        val result = infer(MechanicsEvidenceOptions(bodyCount = 3, contactCount = 2, orderingStatus = "SIMULTANEOUS_OR_OVERLAPPING"), base)
        val multi = result.eventMixtures.flatMap { it.hypotheses }.single { it.model == ConditionalMechanicsModel.SIMULTANEOUS_MULTI_CONTACT }
        assertTrue(multi.quantities.count { it.quantityId.startsWith("net_impulse_per_mass:") } == 3)
        assertTrue(multi.quantities.none { it.quantityId.startsWith("mass_ratio:") })
        assertTrue(multi.diagnostics.any { it.contains("PAIRWISE_ORDER_NOT_IDENTIFIABLE") })
    }

    @Test fun `prolonged and deformation evidence refuse rigid impulse reduction`() {
        val prolonged = infer(MechanicsEvidenceOptions(duration = MechanicsDurationRegime.PROLONGED))
        val prolongedHypotheses = prolonged.eventMixtures.flatMap { it.hypotheses }
        assertTrue(prolongedHypotheses.any { it.model == ConditionalMechanicsModel.PROLONGED_CONTACT })
        assertTrue(prolongedHypotheses.any { it.model == ConditionalMechanicsModel.MODEL_INADEQUATE &&
            it.modelAdequacy == MechanicsModelAdequacy.INADEQUATE && it.quantities.isEmpty() })
        assertEquals(GeneralizedMechanicsStatus.CONDITIONAL_MIXTURE, prolonged.status)
        assertTrue(prolongedHypotheses.flatMap { it.quantities }.none { it.quantityId.startsWith("mass_ratio:") })
        val deformation = infer(MechanicsEvidenceOptions(deformationStatus = "SIGNIFICANT"))
        val deformationHypotheses = deformation.eventMixtures.flatMap { it.hypotheses }
        assertTrue(deformationHypotheses.any { it.model == ConditionalMechanicsModel.DEFORMATION_SIGNIFICANT })
        assertTrue(deformationHypotheses.any { it.model == ConditionalMechanicsModel.MODEL_INADEQUATE &&
            it.modelAdequacy == MechanicsModelAdequacy.INADEQUATE && it.quantities.isEmpty() })
    }

    @Test fun `Gate 4 prolonged scope preserves an explicit nonnumeric rigid-impulse inadequacy branch`() {
        val scope = pair.record.copy(eventDurationRegime = org.framechanics.app.gate4.worldstate.EventDurationRegime.PROLONGED_CANDIDATE)
        val scopeInput = GeneralizedMechanicsInput.verified(
            pair.input.sourceGeneralizedGate4NodeId, pair.input.sourceGeneralizedGate4Sha256, pair.input.canonicalEventProductJson,
            listOf(scope), pair.input.status, pair.input.diagnostics, context = pair.input.lineageContext,
        )
        val result = GeneralizedMechanicsInference.infer(scopeInput, configuration())
        val hypotheses = result.eventMixtures.single().hypotheses
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.PROLONGED_CONTACT && it.modelAdequacy == MechanicsModelAdequacy.NOT_EVALUATED })
        assertTrue(hypotheses.any { it.model == ConditionalMechanicsModel.MODEL_INADEQUATE &&
            it.modelAdequacy == MechanicsModelAdequacy.INADEQUATE && it.quantities.isEmpty() && it.contactIds.isEmpty() && it.participantIds.isEmpty() })
        assertEquals(GeneralizedMechanicsStatus.CONDITIONAL_MIXTURE, result.status)
    }

    @Test fun `near zero approach unresolved normal and geometry family refuse restitution`() {
        val nearZero = infer(MechanicsEvidenceOptions(nearZeroChange = true)).eventMixtures.flatMap { it.hypotheses }.flatMap { it.quantities }
        assertTrue(nearZero.any { it.quantityId.startsWith("normal_restitution:") && it.scalarValue == null && it.identifiability == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE })
        val missingNormal = infer(MechanicsEvidenceOptions(normalResolved = false)).eventMixtures.flatMap { it.hypotheses }.flatMap { it.quantities }
        assertTrue(missingNormal.none { it.quantityId.startsWith("normal_restitution:") })
        val family = infer(MechanicsEvidenceOptions(contactLocationCount = 2)).eventMixtures.flatMap { it.hypotheses }.flatMap { it.quantities }
        assertTrue(family.none { it.quantityId.startsWith("normal_restitution:") })
    }

    @Test fun `rotation is observed without zero assumption and inertia gauge is explicit`() {
        val unknown = infer(MechanicsEvidenceOptions(angularChange = true)).eventMixtures.flatMap { it.hypotheses }.first { it.model == ConditionalMechanicsModel.ISOLATED_IMPULSIVE_PAIR }
        assertTrue(unknown.quantities.any { it.quantityId.startsWith("angular_impulse_per_inertia:") })
        assertTrue(unknown.gauges.any { it.gaugeId.startsWith("inertia_angular_impulse_scale:") })
        val known = infer(MechanicsEvidenceOptions(angularChange = true, knownInertia = true, knownMass = true)).eventMixtures.flatMap { it.hypotheses }.first { it.model == ConditionalMechanicsModel.ISOLATED_IMPULSIVE_PAIR }
        assertTrue(known.quantities.any { it.quantityId.startsWith("net_angular_impulse:") && it.unit == "newton_metre_second" })
        assertTrue(known.quantities.any { it.quantityId.startsWith("net_impulse:") && it.unit == "newton_second" })
    }

    @Test fun `correlated covariance is retained and changes propagated ratio uncertainty`() {
        val independent = infer().eventMixtures.flatMap { it.hypotheses }.first { it.model == ConditionalMechanicsModel.ISOLATED_IMPULSIVE_PAIR }
            .quantities.single { it.quantityId.startsWith("mass_ratio:") }.standardDeviation
        val correlated = infer(MechanicsEvidenceOptions(correlated = true)).eventMixtures.flatMap { it.hypotheses }.first { it.model == ConditionalMechanicsModel.ISOLATED_IMPULSIVE_PAIR }
            .quantities.single { it.quantityId.startsWith("mass_ratio:") }.standardDeviation
        assertNotNull(independent); assertNotNull(correlated); assertTrue(independent != correlated)
    }

    @Test fun `missing scale incomplete participants and model imbalance refuse precise mechanics`() {
        val noScale = infer(MechanicsEvidenceOptions(metricScaleStatus = "NOT_ESTABLISHED"))
        assertTrue(noScale.eventMixtures.flatMap { it.hypotheses }.filter { it.model != ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL }
            .flatMap { it.quantities }.isEmpty())
        val incomplete = infer(MechanicsEvidenceOptions(completeness = MechanicsCompleteness.POSSIBLY_MISSING))
        assertTrue(incomplete.eventMixtures.flatMap { it.hypotheses }.any { it.model == ConditionalMechanicsModel.PARTICIPANTS_INCOMPLETE })
        val inadequate = infer(MechanicsEvidenceOptions(unbalanced = true))
        assertTrue(inadequate.toString(), inadequate.eventMixtures.flatMap { it.hypotheses }.any { it.model == ConditionalMechanicsModel.MODEL_INADEQUATE })
    }

    @Test fun `output uses explicit SI units and no pixel or microsecond mechanics`() {
        val accepted = execute()
        val lower = accepted.productJson.lowercase()
        assertFalse(lower.contains("pixel"))
        assertFalse(lower.contains("microsecond"))
        assertTrue(lower.contains("metre_per_second"))
        assertTrue(lower.contains("dimensionless_ratio"))
    }

    @Test fun `mechanics lineage and strict downstream handoffs preserve conditions`() {
        val accepted = execute()
        val kinds = accepted.context.graph.nodes.map { it.nodeKind }.toSet()
        assertTrue(kinds.containsAll(setOf(LineageNodeKind.GENERALIZED_MECHANICS_EVIDENCE, LineageNodeKind.GENERALIZED_MECHANICS_HYPOTHESIS,
            LineageNodeKind.GENERALIZED_MECHANICS_MIXTURE)))
        val gate6 = GeneralizedMechanicsHandoffFactory.toGate6(accepted)
        assertTrue(gate6.eventTimingHypothesesJson.contains("presence_alternatives"))
        assertTrue(gate6.diagnostics.contains("NO_ACOUSTIC_SOURCE_ASSOCIATION"))
        val gate7 = GeneralizedMechanicsHandoffFactory.toGate7(accepted)
        assertTrue(gate7.ratioAndGaugePayloadJson.contains("common_mass_impulse_scale"))
        assertTrue(gate7.diagnostics.contains("NO_GLOBAL_POOLING"))
    }

    @Test fun `synthetic physical admission wrong session duplicate and changed evidence refuse`() {
        val file = GeneralizedMechanicsSyntheticFixture.evidence(pair)
        expectFailure("SYNTHETIC_MECHANICS_EVIDENCE_NOT_PHYSICAL") {
            GeneralizedMechanicsEvidenceAdmission.admit(pair.input, listOf(file), LineageAdmissionPurpose.PHYSICAL_INFERENCE)
        }
        val callerLabeledPhysical = GeneralizedMechanicsSyntheticFixture.evidence(
            pair,
            MechanicsEvidenceOptions(evidenceClass = MechanicsEvidenceClass.PHYSICAL_MEASUREMENT),
        )
        expectFailure("CALLER_CREATED_MECHANICS_EVIDENCE_NOT_PHYSICAL") {
            GeneralizedMechanicsEvidenceAdmission.admit(pair.input, listOf(callerLabeledPhysical), LineageAdmissionPurpose.PHYSICAL_INFERENCE)
        }
        val wrongSession = GeneralizedMechanicsSyntheticFixture.evidence(pair, MechanicsEvidenceOptions(sessionOverride = "wrong_session"))
        expectFailure("GENERALIZED_MECHANICS_SESSION_MISMATCH") {
            GeneralizedMechanicsEvidenceAdmission.admit(pair.input, listOf(wrongSession), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        }
        expectFailure("DUPLICATE") {
            GeneralizedMechanicsEvidenceAdmission.admit(pair.input, listOf(file, file), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        }
        val admitted = GeneralizedMechanicsEvidenceAdmission.admit(pair.input, listOf(file), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        file.appendText(" ")
        expectFailure("GENERALIZED_MECHANICS_EVIDENCE_FILE_CHANGED") { GeneralizedMechanicsLineageExecutor.execute(admitted, configuration()) }
    }

    @Test fun `caller created result and legacy mechanics objects cannot enter generalized executor`() {
        assertTrue(LineageBoundGeneralizedMechanicsProduct::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val method = GeneralizedMechanicsLineageExecutor::class.java.methods.single { it.name == "execute" }
        assertEquals(GeneralizedMechanicsInput::class.java, method.parameterTypes.first())
        assertFalse(method.parameterTypes.any { it.name.contains("MechanicsObservation") || it.name.contains("MechanicsResult") })
    }

    @Test fun `overlapping dependency bundles cannot be counted twice for one event`() {
        val first = GeneralizedMechanicsSyntheticFixture.evidence(pair)
        val second = GeneralizedMechanicsSyntheticFixture.evidence(pair)
        expectFailure("DUPLICATE_DEPENDENCY") {
            GeneralizedMechanicsEvidenceAdmission.admit(
                pair.input,
                listOf(first, second),
                LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST,
            )
        }
    }

    private fun infer(options: MechanicsEvidenceOptions = MechanicsEvidenceOptions(), base: GeneralizedMechanicsBase = pair): GeneralizedMechanicsProduct {
        val evidence = GeneralizedMechanicsSyntheticFixture.evidence(base, options)
        val admitted = GeneralizedMechanicsEvidenceAdmission.admit(base.input, listOf(evidence), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        return GeneralizedMechanicsInference.infer(admitted, configuration())
    }

    private fun execute(): LineageBoundGeneralizedMechanicsProduct {
        val evidence = GeneralizedMechanicsSyntheticFixture.evidence(pair)
        val admitted = GeneralizedMechanicsEvidenceAdmission.admit(pair.input, listOf(evidence), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        return GeneralizedMechanicsLineageExecutor.execute(admitted, configuration())
    }

    private fun configuration() = GeneralizedMechanicsSyntheticFixture.configuration()
    private fun expectFailure(fragment: String, block: () -> Unit) {
        try { block(); fail("Expected failure containing $fragment") } catch (error: IllegalArgumentException) {
            assertTrue("${error.message} did not contain $fragment", error.message.orEmpty().contains(fragment, ignoreCase = true))
        }
    }

    companion object {
        private val pair: GeneralizedMechanicsBase by lazy { GeneralizedMechanicsSyntheticFixture.base(2) }
        private val three: GeneralizedMechanicsBase by lazy { GeneralizedMechanicsSyntheticFixture.base(3) }
    }
}
