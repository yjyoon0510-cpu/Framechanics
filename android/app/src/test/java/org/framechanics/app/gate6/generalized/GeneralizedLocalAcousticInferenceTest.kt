package org.framechanics.app.gate6.generalized

import java.lang.reflect.Modifier
import kotlin.math.abs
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

class GeneralizedLocalAcousticInferenceTest {
    @Test fun `off bin damped sinusoid is bounded by finite support uncertainty`() {
        val truth = 731.25
        val result = product(PcmFixtureOptions(frequencyHz = truth))
        val component = result.components.minBy { abs(it.frequencyHz - truth) }
        assertTrue(truth in component.frequencyIntervalHz)
        assertTrue(component.frequencyStandardDeviationHz >= component.fftBinWidthHz / 2.0)
        assertTrue(abs(component.interpolatedBinOffset) > 1e-4)
        assertTrue(component.diagnostics.contains("FFT_BIN_INTERPOLATION_DOES_NOT_CREATE_EXTRA_INFORMATION"))
    }

    @Test fun `clean ringdown supports component specific damping and conditional Q`() {
        val result = product()
        val component = result.components.filter { abs(it.frequencyHz - 731.25) < 4.0 }.firstOrNull { it.damping.decayRatePerSecond != null }
        assertNotNull(component)
        assertEquals(6.0, component!!.damping.decayRatePerSecond!!, 2.0)
        assertNotNull(component.damping.qualityFactor)
        assertTrue(component.damping.diagnostics.contains("COMPONENT_SPECIFIC_DEMODULATED_LOG_ENVELOPE"))
    }

    @Test fun `separated components retain distinct damping support`() {
        val result = product(PcmFixtureOptions(signalCase = AcousticSignalCase.TWO_DAMPED))
        assertTrue(result.components.any { abs(it.frequencyHz - 731.25) < 4.0 })
        assertTrue(result.components.any { abs(it.frequencyHz - 1234.5) < 4.0 })
        assertTrue(result.components.filter { it.damping.decayRatePerSecond != null }.map { it.damping.decayRatePerSecond }.distinct().size > 1)
    }

    @Test fun `F08 validation only fixture independently contains two spectral modes and two excitation supports`() {
        val options = F08ValidationOnlyTwoClickTwoModeFixture.options()
        val samples = GeneralizedAcousticSyntheticFixture.validationOnlySamples(options)
        fun projection(hz: Double): Double = samples.indices.sumOf { index ->
            val phase = 2.0 * Math.PI * hz * index / options.sampleRateHz
            samples[index] * kotlin.math.sin(phase)
        }.let { kotlin.math.abs(it) }
        // This direct fixture-generation check intentionally does not invoke Gate 6 inference.
        assertTrue(projection(F08ValidationOnlyTwoClickTwoModeFixture.firstModeHz) > projection(680.0) * 2.0)
        assertTrue(projection(F08ValidationOnlyTwoClickTwoModeFixture.secondModeHz) > projection(1180.0) * 2.0)
        fun excitationPeak(frame: Int) = samples.slice(frame..frame + 8).maxOf { kotlin.math.abs(it) }
        assertTrue(excitationPeak(F08ValidationOnlyTwoClickTwoModeFixture.firstExcitationStartFrame) > 20_000)
        assertTrue(excitationPeak(F08ValidationOnlyTwoClickTwoModeFixture.secondExcitationStartFrame) > 20_000)
        val result = product(options)
        assertTrue(result.components.any { F08ValidationOnlyTwoClickTwoModeFixture.firstModeHz in it.frequencyIntervalHz })
        assertTrue(result.components.any { F08ValidationOnlyTwoClickTwoModeFixture.secondModeHz in it.frequencyIntervalHz })
        assertTrue(result.transients.any { F08ValidationOnlyTwoClickTwoModeFixture.firstExcitationStartFrame in it.support.startFrameInclusive until it.support.endFrameExclusive })
        assertTrue(result.transients.any { F08ValidationOnlyTwoClickTwoModeFixture.secondExcitationStartFrame in it.support.startFrameInclusive until it.support.endFrameExclusive })
        assertTrue(result.processingDiagnostics.transientScanCoverageComplete)
        assertTrue(result.components.all { it.sourceAlternatives.size > 1 })
    }

    @Test fun `near degenerate modes retain component count uncertainty`() {
        val result = product(PcmFixtureOptions(signalCase = AcousticSignalCase.CLOSE_MODES))
        assertTrue(result.componentCountAlternatives.any { it.status == AcousticComponentCountStatus.COMPONENT_COUNT_UNCERTAIN } ||
            result.components.any { it.identifiability == ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE })
        val nearby = result.components.filter { abs(it.frequencyHz - 731.75) < 5.0 }
        assertTrue(nearby.joinToString { "f=${it.frequencyHz},q=${it.damping.qualityFactor},alpha=${it.damping.decayRatePerSecond},diag=${it.damping.diagnostics}" },
            nearby.all { it.damping.qualityFactor == null })
    }

    @Test fun `candidate transient has interval and never impact semantics`() {
        val result = product(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE))
        assertTrue(result.transients.isNotEmpty())
        val transient = result.transients.first()
        assertTrue(transient.onsetInterval.endFrameExclusive > transient.onsetInterval.startFrameInclusive)
        assertTrue(transient.sourceAlternatives.contains(AcousticSourceHypothesis.UNRELATED_TRANSIENT))
        assertTrue(transient.diagnostics.contains("TRANSIENT_CAUSE_NOT_IMPACT_TRUTH"))
        assertFalse(result.diagnostics.any { it == "CONFIRMED_IMPACT" })
    }

    @Test fun `clipping and gain step withhold damping and physical amplitude`() {
        val clipped = product(PcmFixtureOptions(signalCase = AcousticSignalCase.CLIPPED))
        assertTrue(clipped.processingDiagnostics.clippedSampleCount > 0)
        assertTrue(clipped.components.all { it.damping.qualityFactor == null })
        assertTrue(clipped.components.all { it.amplitudeSemantics == AcousticAmplitudeSemantics.WINDOW_COHERENT_GAIN_NORMALIZED_SAMPLE_CODE })
        val gain = product(PcmFixtureOptions(signalCase = AcousticSignalCase.GAIN_STEP))
        assertTrue(gain.processingDiagnostics.possibleGainChangeWindowCount > 0 || gain.processingDiagnostics.diagnostics.any { it.contains("AUTOMATIC_GAIN") })
        assertTrue(gain.components.filter { "GAIN_OR_ENVELOPE_STEP_CORRUPTS_DAMPING" in it.diagnostics }.all { it.damping.qualityFactor == null })
    }

    @Test fun `silence returns insufficient data without fabricated component`() {
        val result = product(PcmFixtureOptions(signalCase = AcousticSignalCase.SILENCE))
        assertEquals(AcousticObservationStatus.INSUFFICIENT_DATA, result.status)
        assertTrue(result.components.isEmpty()); assertTrue(result.transients.isEmpty())
    }

    @Test fun `nonstationary signal preserves model inadequacy or temporal alternatives`() {
        val result = product(PcmFixtureOptions(signalCase = AcousticSignalCase.NONSTATIONARY))
        assertTrue(result.modelAdequacy == AcousticModelAdequacy.INADEQUATE ||
            result.fingerprints.any { it.repeatedExcitationConsistency.contains("NONSTATIONARY") } ||
            result.componentCountAlternatives.any { it.status == AcousticComponentCountStatus.COMPONENT_COUNT_UNCERTAIN })
    }

    @Test fun `repeated fingerprints retain shared dependencies and no body association`() {
        val result = product()
        assertTrue(result.fingerprints.isNotEmpty())
        assertTrue(result.fingerprints.all { it.bodyAssociationStatus == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE })
        assertTrue(result.fingerprints.all { "dep_device_transfer" in it.dependencyGroupIds })
        assertTrue(result.fingerprints.all { it.sourceAlternatives.contains(AcousticSourceHypothesis.ROOM_RESPONSE_CANDIDATE) })
    }

    @Test fun `audio timing remains in declared clock and has no event matching`() {
        val result = product(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE))
        assertTrue(result.transients.all { it.support.clockDomainId == "synthetic_audio_frame_clock" })
        assertTrue(result.transients.all { it.support.startTimeNanoseconds != null })
        assertTrue(result.diagnostics.contains("NO_NEAREST_VISUAL_EVENT_MATCHING"))
    }

    @Test fun `lineage binds preprocessing windows components fingerprints and root`() {
        val accepted = GeneralizedAcousticSyntheticFixture.execute()
        val kinds = accepted.context.graph.nodes.map { it.nodeKind }.toSet()
        assertTrue(kinds.containsAll(setOf(LineageNodeKind.GENERALIZED_PCM_EVIDENCE, LineageNodeKind.ACOUSTIC_PREPROCESSING,
            LineageNodeKind.ACOUSTIC_WINDOW_OBSERVATION, LineageNodeKind.ACOUSTIC_SPECTRAL_COMPONENT,
            LineageNodeKind.ACOUSTIC_MODAL_CANDIDATE_FINGERPRINT, LineageNodeKind.GENERALIZED_ACOUSTIC_MIXTURE)))
        assertEquals(accepted.evidence.pcmSha256, accepted.product.pcmSha256)
    }

    @Test fun `strict handoffs expose no selected event body material or mass`() {
        val accepted = GeneralizedAcousticSyntheticFixture.execute(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE))
        val audiovisual = GeneralizedAcousticHandoffFactory.toAudiovisual(accepted)
        assertTrue(audiovisual.diagnostics.contains("NO_SELECTED_VISUAL_EVENT"))
        assertFalse(audiovisual.transientEvidenceJson.contains("event_hypothesis_id"))
        assertTrue(audiovisual.componentTemporalSupportJson.contains("temporal_support"))
        val modal = GeneralizedAcousticHandoffFactory.toModal(accepted)
        assertTrue(modal.diagnostics.contains("NO_BODY_ASSOCIATION"))
        val lower = modal.modalCandidateEvidenceJson.lowercase()
        assertFalse(lower.contains("mass_kg")); assertFalse(lower.contains("material_class")); assertFalse(lower.contains("body_id"))
    }

    @Test fun `tampered PCM and evidence refuse execution`() {
        val input = GeneralizedAcousticSyntheticFixture.admit()
        java.io.File(input.pcm.pcmCanonicalPath).appendBytes(byteArrayOf(0, 0))
        expectFailure("PCM_BYTES_CHANGED") { GeneralizedAcousticLineageExecutor.execute(input, GeneralizedAcousticSyntheticFixture.configuration()) }
        val second = GeneralizedAcousticSyntheticFixture.admit()
        java.io.File(second.pcm.evidenceCanonicalPath).appendText(" ")
        expectFailure("EVIDENCE_FILE_CHANGED") { GeneralizedAcousticLineageExecutor.execute(second, GeneralizedAcousticSyntheticFixture.configuration()) }
    }

    @Test fun `wrong session digest and extent refuse admission`() {
        val (_, wrongSession) = GeneralizedAcousticSyntheticFixture.pcmEvidence(PcmFixtureOptions(sessionOverride = "wrong_session"))
        expectFailure("SESSION_MISMATCH") { GeneralizedPcmEvidenceAdmission.admit(GeneralizedAcousticSyntheticFixture.boundary, wrongSession, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST) }
        val (_, wrongDigest) = GeneralizedAcousticSyntheticFixture.pcmEvidence(PcmFixtureOptions(pcmDigestOverride = "0".repeat(64)))
        expectFailure("DIGEST_MISMATCH") { GeneralizedPcmEvidenceAdmission.admit(GeneralizedAcousticSyntheticFixture.boundary, wrongDigest, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST) }
        val (_, wrongExtent) = GeneralizedAcousticSyntheticFixture.pcmEvidence(PcmFixtureOptions(declaredFrameCountOverride = 7))
        expectFailure("BYTE_EXTENT") { GeneralizedPcmEvidenceAdmission.admit(GeneralizedAcousticSyntheticFixture.boundary, wrongExtent, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST) }
    }

    @Test fun `synthetic and caller labelled PCM cannot become physical evidence`() {
        val (_, synthetic) = GeneralizedAcousticSyntheticFixture.pcmEvidence()
        expectFailure("SYNTHETIC_PCM_NOT_PHYSICAL") { GeneralizedPcmEvidenceAdmission.admit(GeneralizedAcousticSyntheticFixture.boundary, synthetic, LineageAdmissionPurpose.PHYSICAL_INFERENCE) }
        val (_, callerPhysical) = GeneralizedAcousticSyntheticFixture.pcmEvidence(PcmFixtureOptions(evidenceClass = GeneralizedPcmEvidenceClass.PHYSICAL_MEASUREMENT))
        expectFailure("CALLER_CREATED_PCM_NOT_PHYSICAL") { GeneralizedPcmEvidenceAdmission.admit(GeneralizedAcousticSyntheticFixture.boundary, callerPhysical, LineageAdmissionPurpose.PHYSICAL_INFERENCE) }
        val (_, wrongRatePhysical) = GeneralizedAcousticSyntheticFixture.pcmEvidence(PcmFixtureOptions(
            declaredSampleRateOverride = 16_000, evidenceClass = GeneralizedPcmEvidenceClass.PHYSICAL_MEASUREMENT,
        ))
        expectFailure("CALLER_CREATED_PCM_NOT_PHYSICAL") {
            GeneralizedPcmEvidenceAdmission.admit(GeneralizedAcousticSyntheticFixture.boundary, wrongRatePhysical, LineageAdmissionPurpose.PHYSICAL_INFERENCE)
        }
        val (_, duplicateDependencies) = GeneralizedAcousticSyntheticFixture.pcmEvidence(PcmFixtureOptions(
            dependencyGroupIds = listOf("dep_pcm_samples", "dep_pcm_samples"),
        ))
        expectFailure("DEPENDENCIES_INVALID") {
            GeneralizedPcmEvidenceAdmission.admit(GeneralizedAcousticSyntheticFixture.boundary, duplicateDependencies, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        }
    }

    @Test fun `accepted result cannot be caller constructed or receive legacy peaks`() {
        assertTrue(LineageBoundGeneralizedAcousticProduct::class.java.declaredConstructors.filter { Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        val execute = GeneralizedAcousticLineageExecutor::class.java.methods.single { it.name == "execute" }
        assertEquals(AdmittedGeneralizedPcmInput::class.java, execute.parameterTypes.first())
        assertFalse(execute.parameterTypes.any { it.name.contains("AcousticModeCandidate") || it.name.contains("AcousticTransient") })
        assertFalse(execute.parameterTypes.any { it.name.contains("Preprocessing") || it.name.contains("SpectralComponent") })
    }

    @Test fun `long PCM analysis is bounded deterministic and does not retain full spectrogram`() {
        val options = PcmFixtureOptions(frameCount = 65_536)
        val first = product(options); val second = product(options)
        val config = GeneralizedAcousticSyntheticFixture.configuration()
        assertTrue(first.performance.analyzedWindowCount <= config.windowSizesFrames.size * config.maximumWindowsPerScalePerChannel)
        assertTrue(first.performance.pcmFramesVisited <= config.windowSizesFrames.sum().toLong() * config.maximumWindowsPerScalePerChannel + options.frameCount)
        assertTrue(first.performance.transientScanCoverageComplete)
        assertTrue(first.performance.estimatedPeakWorkingBytes < 2_000_000L)
        assertEquals(first.components.map { it.frequencyHz }, second.components.map { it.frequencyHz })
    }

    @Test fun `transient scan preserves finite-window support at centers boundaries and recording edges`() {
        val starts = listOf(128, 255, 256, 252, 0, 8_183)
        val result = product(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE, validationTransientClickStartsFrames = starts))
        starts.forEach { start ->
            assertTrue("missing support for click at $start", result.transients.any { start in it.support.startFrameInclusive until it.support.endFrameExclusive })
        }
        assertTrue(result.processingDiagnostics.transientScanCoverageComplete)
    }

    @Test fun `two resolvable and sub-resolution clicks preserve only supported temporal alternatives`() {
        val resolvable = product(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE, validationTransientClickStartsFrames = listOf(1180, 3448)))
        assertTrue(resolvable.transients.any { 1180 in it.support.startFrameInclusive until it.support.endFrameExclusive })
        assertTrue(resolvable.transients.any { 3448 in it.support.startFrameInclusive until it.support.endFrameExclusive })
        val subResolution = product(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE, validationTransientClickStartsFrames = listOf(1180, 1188)))
        val supports = subResolution.transients.filter { 1180 in it.support.startFrameInclusive until it.support.endFrameExclusive ||
            1188 in it.support.startFrameInclusive until it.support.endFrameExclusive }.map { it.support.startFrameInclusive..it.support.endFrameExclusive }.distinct()
        assertEquals(1, supports.size)
    }

    @Test fun `incomplete transient scan is explicit resource limited rather than absent transient evidence`() {
        val result = GeneralizedAcousticSyntheticFixture.execute(
            PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE),
            GeneralizedAcousticSyntheticFixture.configuration().copy(maximumTransientScanFrames = 256),
        ).product
        assertEquals(AcousticObservationStatus.RESOURCE_LIMITED, result.status)
        assertFalse(result.processingDiagnostics.transientScanCoverageComplete)
        assertTrue(result.diagnostics.contains("TRANSIENT_OBSERVATION_INCOMPLETE_RESOURCE_LIMITED"))
    }

    private fun product(options: PcmFixtureOptions = PcmFixtureOptions()) = GeneralizedAcousticSyntheticFixture.execute(options).product
    private fun expectFailure(fragment: String, block: () -> Unit) {
        try { block(); fail("Expected failure containing $fragment") } catch (error: IllegalArgumentException) {
            assertTrue("${error.message} did not contain $fragment", error.message.orEmpty().contains(fragment, ignoreCase = true))
        }
    }
}
