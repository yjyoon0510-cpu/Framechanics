package org.framechanics.app.gate6.generalized

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import org.framechanics.app.identifiability.DeclaredGaugeDirection
import org.framechanics.app.identifiability.LinearizedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.LinearizedParameter
import org.framechanics.app.identifiability.LinearizedTarget
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.identifiability.SensitivityObservation
import org.framechanics.app.uncertainty.CorrelatedUncertaintyBlock
import org.framechanics.app.uncertainty.DiscreteHypothesisCoordinator
import org.framechanics.app.uncertainty.DiscreteWeightSemantics
import org.framechanics.app.uncertainty.LinearityAuditConfiguration
import org.framechanics.app.uncertainty.LocalLinearityAuditor
import org.framechanics.app.uncertainty.NonlinearForwardModel
import org.framechanics.app.uncertainty.NonlinearUncertaintyPropagator
import org.framechanics.app.uncertainty.ScientificHypothesisAlternative
import org.framechanics.app.uncertainty.ScientificHypothesisSet
import org.framechanics.app.uncertainty.UncertainComponent
import org.framechanics.app.uncertainty.UncertaintyScope

internal object GeneralizedLocalAcousticInference {
    fun infer(input: AdmittedGeneralizedPcmInput, config: GeneralizedAcousticConfiguration): GeneralizedLocalAcousticProduct {
        val started = System.nanoTime()
        val invalid = validate(input, config)
        if (invalid.isNotEmpty()) return empty(input, AcousticObservationStatus.INVALID_INPUT, invalid, started)
        val pcm = input.pcm
        if (pcm.frameCount < config.windowSizesFrames.minOrNull()!!) {
            return empty(input, AcousticObservationStatus.INSUFFICIENT_DATA, listOf("PCM_SHORTER_THAN_MINIMUM_ANALYSIS_WINDOW"), started)
        }
        val preprocessing = mutableListOf<AcousticPreprocessingRecord>()
        val observations = mutableListOf<WindowObservation>()
        val transientScanObservations = mutableListOf<TransientEnergyObservation>()
        var visited = 0L
        var peakBytes = 0L
        var transientScanCoverageComplete = false
        RandomAccessFile(File(pcm.pcmCanonicalPath), "r").use { source ->
            for (channel in 0 until pcm.channelCount) for (size in config.windowSizesFrames.distinct().sorted()) {
                if (size > pcm.frameCount) continue
                val hop = max(1, (size * (1.0 - config.overlapFraction)).roundToInt())
                val offsets = boundedOffsets(pcm.frameCount, size, hop, config.maximumWindowsPerScalePerChannel)
                for ((ordinal, offset) in offsets.withIndex()) {
                    val samples = readChannelWindow(source, pcm, channel, offset, size)
                    visited += size
                    peakBytes = max(peakBytes, size.toLong() * 8L * 6L + pcm.channelCount * size.toLong() * pcm.encoding.bytesPerSample)
                    val windowId = "acoustic_window:c${channel}:n${size}:f${offset}:$ordinal"
                    preprocessing += AcousticPreprocessingRecord(
                        "preprocess:$windowId", channel, offset, offset + size,
                        AcousticWindowSpecification(size, hop, AcousticWindowFunction.HANN, dcRemoval = true, detrending = false, zeroPaddingFactor = 1),
                        listOf("DC_MEAN_REMOVED", "HANN_WINDOW_FOR_SPECTRAL_ESTIMATION", "RAW_DIGITAL_RMS_RETAINED_SEPARATELY"), true,
                        pcm.dependencyGroupIds + "pcm_window:$channel:$offset:${offset + size}",
                    )
                    observations += analyzeWindow(windowId, channel, offset, samples, pcm, config)
                }
            }
            val transientPlan = transientScanPlan(pcm.frameCount, config.windowSizesFrames.minOrNull()!!, config.maximumTransientScanFrames)
            transientScanCoverageComplete = transientPlan.coverageComplete
            for (channel in 0 until pcm.channelCount) for ((ordinal, offset) in transientPlan.offsets.withIndex()) {
                val size = config.windowSizesFrames.minOrNull()!!
                val samples = readChannelWindow(source, pcm, channel, offset, size)
                visited += size
                peakBytes = max(peakBytes, size.toLong() * 8L + pcm.channelCount * size.toLong() * pcm.encoding.bytesPerSample)
                transientScanObservations += TransientEnergyObservation(channel, offset, size, rms(samples),
                    pcm.dependencyGroupIds + "pcm_window:$channel:$offset:${offset + size}")
            }
        }
        val generatedComponents = observations.sumOf { it.components.size }
        val initiallyRetainedComponents = observations.flatMap { it.components }
            .sortedWith(compareByDescending<AcousticSpectralComponentCandidate> { it.amplitudeProxySampleCode }.thenBy { it.componentId })
            .take(config.maximumTotalComponents).sortedBy { it.frequencyHz }
        val generatedTransients = inferTransients(transientScanObservations, pcm, config)
        val transients = generatedTransients.take(config.maximumTransients)
        preprocessing += transients.map { transientPreprocessing(it) }
        val counts = observations.map { componentCountAlternative(it, config) }
        val clipping = observations.sumOf { it.clippedSamples.toLong() }
        val nearClipping = observations.sumOf { it.nearClippedSamples.toLong() }
        val silent = observations.count(WindowObservation::silent)
        val gainChange = observations.count(WindowObservation::possibleGainChange)
        val streamProcessingUnsafe = clipping > 0 || gainChange > 0 || pcm.processing.automaticGainControlState != "DISABLED_VERIFIED"
        val consistencyAuditedComponents = withholdInconsistentRepeatedDamping(initiallyRetainedComponents)
        val retainedComponents = if (!streamProcessingUnsafe) consistencyAuditedComponents else consistencyAuditedComponents.map { component ->
            component.copy(
                damping = dampingRefusal("STREAM_CLIPPING_GAIN_OR_AGC_INVALIDATES_SHARED_DECAY_ENVELOPE"),
                modelAdequacy = AcousticModelAdequacy.NOT_EVALUATED,
                diagnostics = component.diagnostics + "STREAM_PROCESSING_UNSAFE_DAMPING_AND_Q_WITHHELD",
            )
        }
        val fingerprints = fingerprints(retainedComponents)
        val processingDiagnostics = AcousticProcessingDiagnostics(clipping, nearClipping, silent, gainChange, pcm.timestamps.isEmpty(), buildList {
            add("COUNTS_REFER_TO_STREAMED_ANALYSIS_WINDOW_VISITS_AND_MAY_INCLUDE_OVERLAP")
            add("PCM_AMPLITUDE_REMAINS_DIGITAL_SAMPLE_CODE")
            if (clipping > 0) add("DIGITAL_CLIPPING_PRESENT_AMPLITUDE_DAMPING_UNSAFE")
            if (nearClipping > 0) add("NEAR_CLIPPING_PRESENT")
            if (gainChange > 0) add("GAIN_OR_ENVELOPE_STEP_PRESENT_DEVICE_PROCESSING_UNRESOLVED")
            if (pcm.timestamps.isEmpty()) add("AUDIO_CLOCK_MAPPING_MISSING")
            if (pcm.processing.automaticGainControlState != "DISABLED_VERIFIED") add("AUTOMATIC_GAIN_CONTROL_STATE_NOT_DISABLED_VERIFIED")
            if (!transientScanCoverageComplete) add("TRANSIENT_SCAN_COVERAGE_INCOMPLETE_RESOURCE_LIMITED")
        }, transientScanCoverageComplete, transientScanObservations.sumOf { it.samplesCount.toLong() })
        val sourceCoordination = DiscreteHypothesisCoordinator.coordinate(ScientificHypothesisSet(
            "local_acoustic_source_alternatives", sourceAlternatives.map { source -> ScientificHypothesisAlternative(
                "source:${source.name.lowercase()}", source.name, "NO_BODY_OR_EVENT_TOPOLOGY", if (source == AcousticSourceHypothesis.SOURCE_NOT_IDENTIFIABLE) 1.0 else .9,
                null, pcm.dependencyGroupIds, listOf(pcm.evidenceId), listOf("SOURCE_ROLE_IS_UNRESOLVED_LOCAL_HYPOTHESIS"), true,
            ) }, DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, true, null,
        ))
        val inadequate = observations.any { it.modelInadequate } ||
            retainedComponents.any { "INCONSISTENT_COMPONENT_MIXTURE_OR_NONSTATIONARITY" in it.diagnostics.joinToString() } ||
            fingerprints.any { "NONSTATIONARY" in it.diagnostics.joinToString() }
        val status = when {
            !transientScanCoverageComplete -> AcousticObservationStatus.RESOURCE_LIMITED
            retainedComponents.isEmpty() && transients.isEmpty() -> AcousticObservationStatus.INSUFFICIENT_DATA
            else -> AcousticObservationStatus.LOCAL_ACOUSTIC_MIXTURE
        }
        return GeneralizedLocalAcousticProduct(
            input.boundarySourceMechanicsNodeId, input.boundarySourceMechanicsSha256, pcm.evidenceId, pcm.pcmArtifactId, pcm.pcmSha256,
            status, preprocessing, processingDiagnostics, transients, retainedComponents, counts, fingerprints, sourceAlternatives,
            if (retainedComponents.isEmpty() && transients.isEmpty()) ScientificIdentifiabilityStatus.INSUFFICIENT_DATA else ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            if (inadequate) AcousticModelAdequacy.INADEQUATE else AcousticModelAdequacy.ADEQUATE_CONDITIONALLY,
            GeneralizedAcousticPerformance(visited, observations.size, generatedComponents, retainedComponents.size,
                generatedTransients.size, transients.size, peakBytes, System.nanoTime() - started, transientScanObservations.size, transientScanCoverageComplete),
            pcm.dependencyGroupIds, buildList {
                add("LOCAL_PCM_ANALYSIS_IN_AUDIO_CLOCK_DOMAIN_ONLY")
                add("NO_NEAREST_VISUAL_EVENT_MATCHING")
                add("TRANSIENT_NOT_IMPACT_PEAK_NOT_BODY_MODE")
                add("AMPLITUDE_GAIN_EXCITATION_TRANSFER_GAUGE_NOT_IDENTIFIABLE")
                add("SUPPORT_ROOM_DEVICE_SPEECH_MUSIC_UNRELATED_AND_MIXTURE_ALTERNATIVES_RETAINED")
                add("STREAMED_MULTI_SCALE_RADIX2_FFT_NO_PERSISTED_FULL_SPECTROGRAM")
                add("ZERO_PADDING_FACTOR_ONE_INFORMATION_LIMITED_BY_WINDOW_SUPPORT")
                addAll(amplitudeGaugeDiagnostics())
                addAll(sourceCoordination.diagnostics)
                if (generatedComponents > retainedComponents.size) add("COMPONENTS_PRUNED_DETERMINISTICALLY_BY_BOUNDED_RESOURCE_POLICY")
                if (status == AcousticObservationStatus.INSUFFICIENT_DATA) add("NO_SUPPORTED_LOCAL_TRANSIENT_OR_SPECTRAL_COMPONENT")
                if (status == AcousticObservationStatus.RESOURCE_LIMITED) add("TRANSIENT_OBSERVATION_INCOMPLETE_RESOURCE_LIMITED")
            }, listOf(input.boundarySourceMechanicsNodeId, pcm.evidenceId),
        )
    }

    private data class WindowObservation(
        val windowId: String, val channel: Int, val startFrame: Long, val samplesCount: Int, val rms: Double,
        val components: List<AcousticSpectralComponentCandidate>, val clippedSamples: Int, val nearClippedSamples: Int,
        val silent: Boolean, val possibleGainChange: Boolean, val broadbandRatio: Double, val modelInadequate: Boolean,
        val dependencyGroupIds: List<String>,
    )

    private data class TransientEnergyObservation(
        val channel: Int,
        val startFrame: Long,
        val samplesCount: Int,
        val rms: Double,
        val dependencyGroupIds: List<String>,
    )

    private fun analyzeWindow(
        windowId: String, channel: Int, startFrame: Long, raw: DoubleArray, pcm: GeneralizedPcmEvidence, config: GeneralizedAcousticConfiguration,
    ): WindowObservation {
        val mean = raw.average()
        val centred = DoubleArray(raw.size) { raw[it] - mean }
        val rms = sqrt(raw.sumOf { it * it } / raw.size)
        val clipped = raw.count { it <= pcm.digitalMinimumCode || it >= pcm.digitalMaximumCode }
        val nearLimit = max(abs(pcm.digitalMinimumCode.toDouble()), abs(pcm.digitalMaximumCode.toDouble())) * config.nearClippingFraction
        val near = raw.count { abs(it) >= nearLimit }
        val segments = 8
        val segmentRms = (0 until segments).map { segment ->
            val from = segment * raw.size / segments; val until = (segment + 1) * raw.size / segments
            sqrt(raw.sliceArray(from until until).sumOf { it * it } / max(1, until - from))
        }
        val stepRatios = segmentRms.zipWithNext().map { (a, b) -> max(a, b) / max(1.0, min(a, b)) }
        val possibleGainChange = stepRatios.any { it > 3.0 }
        val hann = DoubleArray(raw.size) { index -> 0.5 - 0.5 * cos(2.0 * PI * index / (raw.size - 1)) }
        val re = DoubleArray(raw.size) { centred[it] * hann[it] }
        val im = DoubleArray(raw.size)
        radix2(re, im)
        val powers = DoubleArray(raw.size / 2) { bin -> re[bin] * re[bin] + im[bin] * im[bin] }
        val positive = powers.drop(1).sorted()
        val medianPower = positive.getOrElse(positive.size / 2) { 0.0 }.coerceAtLeast(1e-18)
        val totalPower = powers.drop(1).sum().coerceAtLeast(1e-18)
        val peakBins = (2 until powers.lastIndex).filter { bin ->
            powers[bin] > powers[bin - 1] && powers[bin] >= powers[bin + 1] &&
                powers[bin] / medianPower >= config.minimumPeakToMedianPowerRatio && powers[bin] / totalPower >= config.minimumPeakFractionOfWindowPower
        }.sortedByDescending { powers[it] }.take(config.maximumComponentsPerWindow)
        val windowDependency = pcm.dependencyGroupIds + "pcm_window:$channel:$startFrame:${startFrame + raw.size}"
        val support = interval(startFrame, startFrame + raw.size, pcm)
        val preliminary = peakBins.mapIndexed { ordinal, bin ->
            val left = ln(powers[bin - 1].coerceAtLeast(1e-30)); val centre = ln(powers[bin].coerceAtLeast(1e-30)); val right = ln(powers[bin + 1].coerceAtLeast(1e-30))
            val denominator = left - 2.0 * centre + right
            val offset = if (abs(denominator) <= 1e-15) 0.0 else (0.5 * (left - right) / denominator).coerceIn(-0.5, 0.5)
            val binWidth = pcm.sampleRateHz.toDouble() / raw.size
            val frequency = (bin + offset) * binWidth
            val snr = powers[bin] / medianPower
            val finiteSupportSigma = binWidth / 2.0
            val noiseSigma = binWidth / sqrt(max(4.0, snr))
            val clockSigma = frequency * config.sampleRateRelativeStandardUncertainty
            val sigma = sqrt(max(finiteSupportSigma, noiseSigma).pow(2) + clockSigma.pow(2))
            val linewidth = halfPowerWidth(powers, bin)?.let { it * binWidth }
            val amplitude = 2.0 * sqrt(powers[bin]) / hann.sum().coerceAtLeast(1e-12)
            PreliminaryComponent(ordinal, bin, frequency, sigma, binWidth, offset, linewidth, amplitude, atan2(im[bin], re[bin]), snr)
        }
        val closeMixture = preliminary.any { first -> preliminary.any { second -> first !== second && abs(first.frequency - second.frequency) <= 2.0 * max(first.sigma, second.sigma) } }
        val components = preliminary.map { value ->
            val damping = damping(raw, value.frequency, value.sigma, pcm, config, clipped > 0 || possibleGainChange, preliminary.size, closeMixture, windowDependency)
            AcousticSpectralComponentCandidate(
                "$windowId:component:${value.ordinal}", windowId, channel, support, value.frequency,
                (max(0.0, value.frequency - 1.96 * value.sigma))..(value.frequency + 1.96 * value.sigma), value.sigma,
                value.binWidth, value.offset, value.linewidth, value.amplitude, AcousticAmplitudeSemantics.WINDOW_COHERENT_GAIN_NORMALIZED_SAMPLE_CODE,
                value.phase, damping, sourceAlternatives,
                if (closeMixture) AcousticStationarity.NOT_IDENTIFIABLE else AcousticStationarity.STATIONARY_CANDIDATE,
                if (closeMixture) ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE else ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
                if (closeMixture) AcousticModelAdequacy.NOT_EVALUATED else AcousticModelAdequacy.ADEQUATE_CONDITIONALLY,
                windowDependency, buildList {
                    add("FREQUENCY_INTERVAL_INCLUDES_FINITE_WINDOW_NOISE_AND_SAMPLE_CLOCK_TERMS")
                    add("FFT_BIN_INTERPOLATION_DOES_NOT_CREATE_EXTRA_INFORMATION")
                    add("NEIGHBORING_SPECTRAL_BINS_NOT_TREATED_AS_INDEPENDENT")
                    add("AMPLITUDE_IS_UNCALIBRATED_DIGITAL_SAMPLE_CODE_PROXY")
                    if (closeMixture) add("NEARBY_COMPONENT_COUNT_AND_PARAMETERS_COUPLED")
                    if (clipped > 0) add("CLIPPING_CORRUPTS_AMPLITUDE_AND_ENVELOPE")
                    if (possibleGainChange) add("GAIN_OR_ENVELOPE_STEP_CORRUPTS_DAMPING")
                },
            )
        }
        val geometricMean = if (positive.isEmpty()) 0.0 else exp(positive.map { ln(it.coerceAtLeast(1e-30)) }.average())
        val arithmeticMean = if (positive.isEmpty()) 0.0 else positive.average()
        return WindowObservation(windowId, channel, startFrame, raw.size, rms, components, clipped, near, rms <= 1.0,
            possibleGainChange, if (arithmeticMean <= 0.0) 0.0 else geometricMean / arithmeticMean, closeMixture,
            windowDependency)
    }

    private data class PreliminaryComponent(
        val ordinal: Int, val bin: Int, val frequency: Double, val sigma: Double, val binWidth: Double, val offset: Double,
        val linewidth: Double?, val amplitude: Double, val phase: Double, val snr: Double,
    )

    private fun damping(
        raw: DoubleArray, frequency: Double, frequencySigma: Double, pcm: GeneralizedPcmEvidence, config: GeneralizedAcousticConfiguration,
        processingUnsafe: Boolean, componentCount: Int, closeMixture: Boolean, dependencies: List<String>,
    ): AcousticDampingCandidate {
        if (processingUnsafe) return dampingRefusal("CLIPPING_OR_GAIN_STEP_INVALIDATES_FREE_DECAY_ENVELOPE")
        if (closeMixture) return dampingRefusal("CLOSE_COMPONENT_INTERFERENCE_INVALIDATES_COMPONENT_DECAY")
        if (raw.size.toDouble() / pcm.sampleRateHz < config.minimumDampingObservationSeconds) {
            return dampingRefusal("INSUFFICIENT_RINGDOWN_DURATION_FOR_DAMPING_MODEL")
        }
        val count = max(config.minimumDampingSegments, 6)
        val segmentSize = raw.size / count
        if (segmentSize < 16) return dampingRefusal("INSUFFICIENT_COMPONENT_SPECIFIC_TEMPORAL_SUPPORT")
        val points = (0 until count).map { segment ->
            val from = segment * segmentSize; val until = if (segment == count - 1) raw.size else (segment + 1) * segmentSize
            var re = 0.0; var im = 0.0
            for (index in from until until) {
                val phase = 2.0 * PI * frequency * index / pcm.sampleRateHz
                re += raw[index] * cos(phase); im -= raw[index] * sin(phase)
            }
            val amplitude = 2.0 * sqrt(re * re + im * im) / max(1, until - from)
            ((from + until - 1) * .5 / pcm.sampleRateHz) to ln(amplitude.coerceAtLeast(1e-12))
        }
        val meanT = points.map { it.first }.average(); val meanY = points.map { it.second }.average()
        val sxx = points.sumOf { (it.first - meanT).pow(2) }
        if (sxx <= 0.0) return dampingRefusal("DAMPING_TIME_DESIGN_SINGULAR")
        val slope = points.sumOf { (it.first - meanT) * (it.second - meanY) } / sxx
        val intercept = meanY - slope * meanT
        val residuals = points.map { it.second - (intercept + slope * it.first) }
        val sse = residuals.sumOf { it * it }; val sst = points.sumOf { (it.second - meanY).pow(2) }
        val r2 = if (sst <= 1e-20) 0.0 else 1.0 - sse / sst
        val sigmaSlope = if (points.size > 2) sqrt((sse / (points.size - 2)) / sxx) else Double.POSITIVE_INFINITY
        val alpha = -slope
        if (!alpha.isFinite() || alpha <= 0.0 || !sigmaSlope.isFinite() || r2 < config.minimumDampingFitRSquared) {
            return dampingRefusal("FREE_DAMPED_COMPONENT_MODEL_INADEQUATE_R2_${"%.3f".format(r2)}")
        }
        val q = PI * frequency / alpha
        val propagation = qUncertainty(frequency, frequencySigma, alpha, sigmaSlope, pcm, dependencies, config)
        if (propagation.sigma == null || propagation.sigma / q > config.maximumQRelativeLinearUncertainty) {
            return AcousticDampingCandidate(alpha, sigmaSlope, null, null, propagation.method, ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
                AcousticModelAdequacy.ADEQUATE_CONDITIONALLY, propagation.diagnostics + listOf("Q_WITHHELD_NONLINEAR_OR_RELATIVE_UNCERTAINTY_TOO_LARGE"))
        }
        return AcousticDampingCandidate(alpha, sigmaSlope, q, propagation.sigma, propagation.method, ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
            AcousticModelAdequacy.ADEQUATE_CONDITIONALLY, propagation.diagnostics + listOf(
                "COMPONENT_SPECIFIC_DEMODULATED_LOG_ENVELOPE", "Q_EQUALS_PI_F_OVER_ALPHA_UNDER_DECLARED_LIGHTLY_DAMPED_MODEL",
                if (componentCount > 1) "MULTICOMPONENT_DAMPING_REQUIRES_SEPARATED_COMPONENT_SUPPORT" else "SINGLE_COMPONENT_SUPPORT",
            ))
    }

    private data class QPropagation(val sigma: Double?, val method: org.framechanics.app.uncertainty.PropagationMethod?, val diagnostics: List<String>)
    private fun qUncertainty(
        frequency: Double, frequencySigma: Double, alpha: Double, alphaSigma: Double, pcm: GeneralizedPcmEvidence,
        dependencies: List<String>, config: GeneralizedAcousticConfiguration,
    ): QPropagation {
        val scope = UncertaintyScope(pcm.sessionId, emptyList(), emptyList(), "microphone_channel", pcm.clockDomainId)
        val block = CorrelatedUncertaintyBlock("q:$frequency:$alpha", listOf(
            UncertainComponent("frequency_hz", frequency, "hertz", frequency.coerceAtLeast(1.0), scope),
            UncertainComponent("decay_rate_per_second", alpha, "per_second", alpha.coerceAtLeast(1.0), scope),
        ), listOf(listOf(frequencySigma.pow(2), 0.0), listOf(0.0, alphaSigma.pow(2))), dependencies, listOf(pcm.evidenceId))
        val model = QualityFactorModel()
        val audit = LocalLinearityAuditor.audit(block, model, LinearityAuditConfiguration(.1, .25))
        val result = NonlinearUncertaintyPropagator.automatic(block, model, audit)
        val variance = result.covariance?.singleOrNull()?.singleOrNull()
        return QPropagation(variance?.takeIf { it.isFinite() && it >= 0.0 }?.let(::sqrt), result.method,
            audit.diagnostics + result.diagnostics + "FREQUENCY_DAMPING_CROSS_COVARIANCE_NOT_ESTABLISHED_SHARED_DEPENDENCY_RETAINED")
    }

    private class QualityFactorModel : NonlinearForwardModel {
        override val modelId = "org.framechanics.gate6.quality_factor_pi_f_over_alpha"
        override val modelVersion = "1.0.0"
        override val outputIds = listOf("quality_factor")
        override val outputUnits = listOf("dimensionless_ratio")
        override val outputScales = listOf(1.0)
        override fun evaluate(input: DoubleArray) = doubleArrayOf(PI * input[0] / input[1])
        override fun analyticJacobian(input: DoubleArray) = arrayOf(doubleArrayOf(PI / input[1], -PI * input[0] / (input[1] * input[1])))
        override fun domainStatus(input: DoubleArray) = if (input.size != 2 || input[0] <= 0.0 || input[1] <= 0.0) "NONPOSITIVE_FREQUENCY_OR_DAMPING" else null
    }

    private fun dampingRefusal(reason: String) = AcousticDampingCandidate(null, null, null, null, null,
        ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, AcousticModelAdequacy.NOT_EVALUATED, listOf(reason))

    private fun inferTransients(windows: List<TransientEnergyObservation>, pcm: GeneralizedPcmEvidence, config: GeneralizedAcousticConfiguration): List<AcousticTransientCandidate> {
        if (windows.isEmpty()) return emptyList()
        return windows.groupBy(TransientEnergyObservation::channel).flatMap { (channel, channelWindows) ->
            val ordered = channelWindows.sortedBy { it.startFrame }
            val median = ordered.map { it.rms }.median()
            val mad = ordered.map { abs(it.rms - median) }.median()
            val threshold = max(median * config.transientMinimumMedianRatio, median + config.transientMadMultiplier * 1.4826 * mad)
            ordered.filter { it.rms > threshold && it.rms > 1.0 }.mapIndexed { index, window ->
                val support = interval(window.startFrame, window.startFrame + window.samplesCount, pcm)
                AcousticTransientCandidate(
                    "transient:c$channel:${window.startFrame}:$index", channel, support, support,
                    1L..window.samplesCount.toLong(), window.rms, AcousticAmplitudeSemantics.DIGITAL_SAMPLE_CODE,
                    "ENERGY_EXCURSION_SPECTRALLY_UNRESOLVED",
                    sourceAlternatives, ScientificIdentifiabilityStatus.MODEL_DEPENDENT, window.dependencyGroupIds,
                    listOf("ONSET_IS_WINDOW_INTERVAL_NOT_EXACT_SAMPLE", "ENERGY_PROXY_UNCALIBRATED", "TRANSIENT_SCAN_RAW_TEMPORAL_ENERGY_ONLY", "TRANSIENT_CAUSE_NOT_IMPACT_TRUTH"),
                )
            }
        }.sortedBy { it.support.startFrameInclusive }
    }

    private fun componentCountAlternative(window: WindowObservation, config: GeneralizedAcousticConfiguration): AcousticComponentCountAlternative {
        val overlapping = window.components.any { first -> window.components.any { second -> first.componentId != second.componentId &&
            first.frequencyIntervalHz.start <= second.frequencyIntervalHz.endInclusive && second.frequencyIntervalHz.start <= first.frequencyIntervalHz.endInclusive } }
        val count = window.components.size
        // A finite local periodogram cannot exclude additional sub-resolution components under a retained peak.
        // Count is therefore a discrete alternative, even when the detected peaks are well separated.
        val unresolvedSubResolutionMultiplicity = count > 0
        val range = when {
            count == 0 -> 0..0
            overlapping -> max(1, count - 1)..min(config.maximumComponentsPerWindow, count + 1)
            unresolvedSubResolutionMultiplicity -> count..min(config.maximumComponentsPerWindow, count + 1)
            else -> count..count
        }
        val status = when {
            count == 0 -> AcousticComponentCountStatus.INSUFFICIENT_DATA
            overlapping || unresolvedSubResolutionMultiplicity -> AcousticComponentCountStatus.COMPONENT_COUNT_UNCERTAIN
            else -> AcousticComponentCountStatus.RESOLVED_CONDITIONALLY
        }
        val alternatives = range.map { value -> ScientificHypothesisAlternative("${window.windowId}:count:$value", "COMPONENT_COUNT_$value", "LOCAL_AUDIO_ONLY", 1.0,
            null, window.dependencyGroupIds, listOf(window.windowId), listOf("COUNT_CONDITIONAL_ON_WINDOW_AND_PEAK_MODEL"), true) }
        val coordination = DiscreteHypothesisCoordinator.coordinate(ScientificHypothesisSet("component_count:${window.windowId}", alternatives,
            DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, true, null))
        return AcousticComponentCountAlternative("component_count:${window.windowId}", window.windowId, range, status, 1.0,
            "RELATIVE_SCORE_NOT_PROBABILITY", coordination.diagnostics + buildList {
                if (overlapping) add("OVERLAPPING_FREQUENCY_INTERVALS_PREVENT_EXACT_COUNT")
                if (unresolvedSubResolutionMultiplicity) add("FINITE_WINDOW_CANNOT_EXCLUDE_SUB_RESOLUTION_COMPONENTS")
            })
    }

    private fun fingerprints(components: List<AcousticSpectralComponentCandidate>): List<AcousticModalCandidateFingerprint> {
        val groups = components.sortedBy { it.frequencyHz }.fold(mutableListOf<MutableList<AcousticSpectralComponentCandidate>>()) { clusters, component ->
            val last = clusters.lastOrNull()
            if (last != null && component.frequencyIntervalHz.start <= last.maxOf { it.frequencyIntervalHz.endInclusive } &&
                last.minOf { it.frequencyIntervalHz.start } <= component.frequencyIntervalHz.endInclusive) last += component else clusters += mutableListOf(component)
            clusters
        }
        return groups.mapIndexedNotNull { index, group ->
            val windows = group.map { it.windowId }.distinct()
            if (windows.size < 2) null else {
                val frequencies = group.map { it.frequencyHz }.sorted()
                val dampingBounds = group.mapNotNull { component -> component.damping.decayRatePerSecond?.let { value ->
                    val sigma = component.damping.decayRateStandardDeviation ?: 0.0; max(0.0, value - 1.96 * sigma)..(value + 1.96 * sigma)
                } }
                val spread = frequencies.last() - frequencies.first()
                val uncertainty = group.maxOf { it.frequencyStandardDeviationHz }
                AcousticModalCandidateFingerprint(
                    "acoustic_fingerprint:$index", group.map { it.componentId }, windows.sorted(),
                    group.minOf { it.frequencyIntervalHz.start }..group.maxOf { it.frequencyIntervalHz.endInclusive }, frequencies[frequencies.size / 2],
                    if (dampingBounds.isEmpty()) null else dampingBounds.minOf { it.start }..dampingBounds.maxOf { it.endInclusive },
                    if (spread <= 2.0 * uncertainty) "REPEATED_FREQUENCY_CANDIDATE" else "NONSTATIONARY_OR_MULTIPLE_COMPONENT_CANDIDATE",
                    sourceAlternatives, ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, group.flatMap { it.dependencyGroupIds }.distinct(),
                    buildList {
                        add("OBSERVED_MODAL_CANDIDATE_FINGERPRINT_NOT_BODY_OR_MATERIAL_FINGERPRINT")
                        add("REPEATABILITY_DOES_NOT_RESOLVE_SUPPORT_ROOM_DEVICE_SOURCE")
                        add("SHARED_PCM_CLOCK_DEVICE_AND_PREPROCESSING_DEPENDENCIES_RETAINED")
                        if (spread > 2.0 * uncertainty) add("NONSTATIONARY_FREQUENCY_OR_COMPONENT_PERMUTATION_UNRESOLVED")
                    },
                )
            }
        }
    }

    private fun withholdInconsistentRepeatedDamping(
        components: List<AcousticSpectralComponentCandidate>,
    ): List<AcousticSpectralComponentCandidate> {
        val groups = components.sortedBy { it.frequencyHz }.fold(mutableListOf<MutableList<AcousticSpectralComponentCandidate>>()) { clusters, component ->
            val last = clusters.lastOrNull()
            if (last != null && component.frequencyIntervalHz.start <= last.maxOf { it.frequencyIntervalHz.endInclusive } &&
                last.minOf { it.frequencyIntervalHz.start } <= component.frequencyIntervalHz.endInclusive) last += component else clusters += mutableListOf(component)
            clusters
        }
        val inconsistentIds = groups.flatMap { group ->
            val estimates = group.mapNotNull { component -> component.damping.decayRatePerSecond?.let { value ->
                val sigma = component.damping.decayRateStandardDeviation ?: return@let null
                component.componentId to (max(0.0, value - 1.96 * sigma)..(value + 1.96 * sigma))
            } }
            val mutuallyCompatible = estimates.size < 2 || estimates.all { first -> estimates.all { second ->
                first.second.start <= second.second.endInclusive && second.second.start <= first.second.endInclusive
            } }
            if (mutuallyCompatible) emptyList() else group.map { it.componentId }
        }.toSet()
        return components.map { component ->
            if (component.componentId !in inconsistentIds) component else component.copy(
                damping = dampingRefusal("CROSS_WINDOW_DAMPING_INCONSISTENT_COMPONENT_MIXTURE_OR_NONSTATIONARITY"),
                stationarity = AcousticStationarity.NONSTATIONARY_CANDIDATE,
                identifiability = ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
                modelAdequacy = AcousticModelAdequacy.INADEQUATE,
                diagnostics = component.diagnostics + "CROSS_WINDOW_DAMPING_INCONSISTENT_COMPONENT_MIXTURE_OR_NONSTATIONARITY",
            )
        }
    }

    private fun interval(start: Long, end: Long, pcm: GeneralizedPcmEvidence): AcousticTimeInterval {
        val startTime = frameTime(start, pcm); val endTime = frameTime(end, pcm)
        val uncertainty = pcm.timestamps.maxOfOrNull { it.standardUncertaintyNanoseconds }?.let { declared ->
            declared + ((end - start).toDouble() / pcm.sampleRateHz * 1e9 * .5 / max(1L, end - start)).toLong()
        }
        return AcousticTimeInterval(start, end, startTime, endTime, pcm.clockDomainId, uncertainty)
    }

    private fun frameTime(frame: Long, pcm: GeneralizedPcmEvidence): Long? {
        if (pcm.timestamps.isEmpty()) return null
        val before = pcm.timestamps.lastOrNull { it.audioFramePosition <= frame } ?: pcm.timestamps.first()
        val after = pcm.timestamps.firstOrNull { it.audioFramePosition >= frame } ?: pcm.timestamps.last()
        if (before.audioFramePosition == after.audioFramePosition) return before.captureTimeNanoseconds +
            ((frame - before.audioFramePosition).toDouble() / pcm.sampleRateHz * 1e9).toLong()
        val fraction = (frame - before.audioFramePosition).toDouble() / (after.audioFramePosition - before.audioFramePosition)
        return (before.captureTimeNanoseconds + fraction * (after.captureTimeNanoseconds - before.captureTimeNanoseconds)).toLong()
    }

    private fun readChannelWindow(source: RandomAccessFile, pcm: GeneralizedPcmEvidence, channel: Int, startFrame: Long, size: Int): DoubleArray {
        val bytes = ByteArray(size * pcm.channelCount * pcm.encoding.bytesPerSample)
        source.seek(startFrame * pcm.channelCount * pcm.encoding.bytesPerSample)
        source.readFully(bytes)
        return DoubleArray(size) { frame ->
            val offset = (frame * pcm.channelCount + channel) * 2
            ((bytes[offset].toInt() and 0xff) or (bytes[offset + 1].toInt() shl 8)).toShort().toDouble()
        }
    }

    private data class TransientScanPlan(val offsets: List<Long>, val coverageComplete: Boolean)

    /**
     * Temporal-energy support is a distinct observation problem from bounded spectral proposals.
     * It scans contiguous minimum windows whenever the explicit frame budget permits; otherwise the
     * retained sample is deterministic but the product must expose incomplete coverage.
     */
    private fun transientScanPlan(frameCount: Long, size: Int, maximumFrames: Long): TransientScanPlan {
        val lastStart = frameCount - size
        val allOffsets = buildList {
            var offset = 0L
            while (offset < lastStart) { add(offset); offset += size }
            add(lastStart)
        }.distinct()
        val capacity = (maximumFrames / size).coerceAtLeast(1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        if (allOffsets.size <= capacity) return TransientScanPlan(allOffsets, true)
        if (capacity == 1) return TransientScanPlan(listOf(0L), false)
        return TransientScanPlan((0 until capacity).map { index ->
            allOffsets[(index.toDouble() * (allOffsets.size - 1) / (capacity - 1)).roundToInt()]
        }.distinct(), false)
    }

    private fun rms(samples: DoubleArray): Double = sqrt(samples.sumOf { it * it } / max(1, samples.size).toDouble())

    /** Retain exact raw-window lineage only for a published transient candidate, never for silent scan blocks. */
    private fun transientPreprocessing(transient: AcousticTransientCandidate) = AcousticPreprocessingRecord(
        "preprocess:transient_scan:c${transient.channelIndex}:n${transient.support.endFrameExclusive - transient.support.startFrameInclusive}:f${transient.support.startFrameInclusive}:retained",
        transient.channelIndex, transient.support.startFrameInclusive, transient.support.endFrameExclusive,
        AcousticWindowSpecification((transient.support.endFrameExclusive - transient.support.startFrameInclusive).toInt(),
            (transient.support.endFrameExclusive - transient.support.startFrameInclusive).toInt(), AcousticWindowFunction.RECTANGULAR,
            dcRemoval = false, detrending = false, zeroPaddingFactor = 1),
        listOf("RAW_DIGITAL_RMS_FOR_TRANSIENT_SCAN", "NO_SPECTRAL_OR_CONTACT_CLAIM"), true, transient.dependencyGroupIds,
    )

    private fun boundedOffsets(frameCount: Long, size: Int, hop: Int, maximum: Int): List<Long> {
        val available = 1L + (frameCount - size) / hop
        if (available <= maximum) return (0 until available).map { it * hop }
        if (maximum == 1) return listOf(0L)
        return (0 until maximum).map { index -> ((index.toDouble() * (available - 1) / (maximum - 1)).roundToLong() * hop) }.distinct()
    }

    private fun halfPowerWidth(power: DoubleArray, peak: Int): Int? {
        val threshold = power[peak] * .5
        var left = peak; while (left > 1 && power[left] >= threshold) left--
        var right = peak; while (right < power.lastIndex && power[right] >= threshold) right++
        return (right - left).takeIf { it > 0 }
    }

    private fun radix2(re: DoubleArray, im: DoubleArray) {
        require(re.size == im.size && re.size > 1 && re.size and (re.size - 1) == 0) { "RADIX2_WINDOW_REQUIRED" }
        var j = 0
        for (i in 1 until re.size) {
            var bit = re.size shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val tr = re[i]; re[i] = re[j]; re[j] = tr; val ti = im[i]; im[i] = im[j]; im[j] = ti }
        }
        var length = 2
        while (length <= re.size) {
            val angle = -2.0 * PI / length
            val wLenRe = cos(angle); val wLenIm = sin(angle)
            var start = 0
            while (start < re.size) {
                var wr = 1.0; var wi = 0.0
                for (offset in 0 until length / 2) {
                    val even = start + offset; val odd = even + length / 2
                    val oddRe = re[odd] * wr - im[odd] * wi; val oddIm = re[odd] * wi + im[odd] * wr
                    val evenRe = re[even]; val evenIm = im[even]
                    re[even] = evenRe + oddRe; im[even] = evenIm + oddIm
                    re[odd] = evenRe - oddRe; im[odd] = evenIm - oddIm
                    val nextWr = wr * wLenRe - wi * wLenIm; wi = wr * wLenIm + wi * wLenRe; wr = nextWr
                }
                start += length
            }
            length = length shl 1
        }
    }

    private fun amplitudeGaugeDiagnostics(): List<String> {
        val result = LinearizedIdentifiabilityAnalyzer().analyze(
            listOf(LinearizedParameter("log_source_amplitude", 1.0), LinearizedParameter("log_microphone_transfer_gain", 1.0)),
            listOf(SensitivityObservation("digital_amplitude_product", 1.0, listOf(1.0, 1.0))),
            listOf(LinearizedTarget("source_amplitude_alone", listOf(1.0, 0.0), 1.0, 2.0),
                LinearizedTarget("observed_digital_amplitude_product", listOf(1.0, 1.0), 1.0, 2.0)),
            listOf(DeclaredGaugeDirection("source_amplitude_microphone_gain_tradeoff", listOf(1.0, -1.0))),
        )
        return listOf(
            "AMPLITUDE_GAIN_GAUGE_SUPPORTED:${result.declaredGaugeDiagnostics.singleOrNull()?.supportedBySensitivityModel == true}",
            "SOURCE_AMPLITUDE_STATUS:${result.targets.firstOrNull()?.status ?: ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE}",
        )
    }

    private fun validate(input: AdmittedGeneralizedPcmInput, config: GeneralizedAcousticConfiguration): List<String> = buildList {
        if (input.boundarySourceMechanicsNodeId.isBlank() || input.boundarySourceMechanicsSha256.isBlank()) add("MECHANICS_BOUNDARY_SCOPE_MISSING")
        if (config.windowSizesFrames.isEmpty() || config.windowSizesFrames.any { it < 32 || it and (it - 1) != 0 }) add("WINDOW_SIZES_MUST_BE_RADIX2_AND_AT_LEAST_32")
        if (config.overlapFraction !in 0.0..<1.0 || config.maximumWindowsPerScalePerChannel < 1 || config.maximumComponentsPerWindow < 1 ||
            config.maximumTotalComponents < 1 || config.maximumTransients < 1 || config.maximumTransientScanFrames < config.windowSizesFrames.minOrNull()!!.toLong()) add("RESOURCE_CONFIGURATION_INVALID")
        if (listOf(config.minimumPeakToMedianPowerRatio, config.minimumPeakFractionOfWindowPower, config.clippingFraction,
                config.nearClippingFraction, config.transientMadMultiplier, config.transientMinimumMedianRatio,
                config.minimumDampingFitRSquared, config.minimumDampingObservationSeconds, config.maximumQRelativeLinearUncertainty,
                config.sampleRateRelativeStandardUncertainty).any { !it.isFinite() || it < 0.0 })
            add("NUMERICAL_CONFIGURATION_INVALID")
        if (config.clippingFraction !in 0.0..1.0 || config.nearClippingFraction !in 0.0..1.0 || config.minimumDampingFitRSquared !in 0.0..1.0 ||
            config.minimumDampingSegments < 3) add("ACOUSTIC_THRESHOLD_CONFIGURATION_INVALID")
    }

    private fun empty(input: AdmittedGeneralizedPcmInput, status: AcousticObservationStatus, diagnostics: List<String>, started: Long) =
        GeneralizedLocalAcousticProduct(input.boundarySourceMechanicsNodeId, input.boundarySourceMechanicsSha256, input.pcm.evidenceId,
            input.pcm.pcmArtifactId, input.pcm.pcmSha256, status, emptyList(), AcousticProcessingDiagnostics(0, 0, 0, 0,
                input.pcm.timestamps.isEmpty(), diagnostics, false, 0), emptyList(), emptyList(), emptyList(), emptyList(), sourceAlternatives,
            ScientificIdentifiabilityStatus.INSUFFICIENT_DATA, AcousticModelAdequacy.NOT_EVALUATED,
            GeneralizedAcousticPerformance(0, 0, 0, 0, 0, 0, 0, System.nanoTime() - started), input.pcm.dependencyGroupIds,
            diagnostics, listOf(input.boundarySourceMechanicsNodeId, input.pcm.evidenceId))

    private fun List<Double>.median(): Double = if (isEmpty()) 0.0 else sorted().let { if (it.size % 2 == 1) it[it.size / 2] else .5 * (it[it.size / 2 - 1] + it[it.size / 2]) }
    private val sourceAlternatives = AcousticSourceHypothesis.entries.toList()
}
