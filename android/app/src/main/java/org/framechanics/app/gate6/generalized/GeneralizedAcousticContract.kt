package org.framechanics.app.gate6.generalized

import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.uncertainty.PropagationMethod

const val GENERALIZED_PCM_EVIDENCE_SCHEMA = "org.framechanics.generalized_pcm_evidence"
const val GENERALIZED_PCM_EVIDENCE_VERSION = "1.0.0"
const val GENERALIZED_LOCAL_ACOUSTIC_SCHEMA = "org.framechanics.generalized_local_acoustic_mixture"
const val GENERALIZED_LOCAL_ACOUSTIC_VERSION = "1.1.0"
const val GENERALIZED_ACOUSTIC_TO_AV_SCHEMA = "org.framechanics.generalized_acoustic_to_audiovisual_handoff"
const val GENERALIZED_ACOUSTIC_TO_MODAL_SCHEMA = "org.framechanics.generalized_acoustic_to_modal_handoff"
const val GENERALIZED_ACOUSTIC_HANDOFF_VERSION = "1.0.0"
const val GENERALIZED_GATE6_ALGORITHM_ID = "org.framechanics.gate6.generalized_local_acoustic"
const val GENERALIZED_GATE6_ALGORITHM_VERSION = "1.1.0"

enum class PcmEncoding(val bytesPerSample: Int) { PCM_SIGNED_16_LITTLE_ENDIAN(2) }
enum class GeneralizedPcmEvidenceClass { PHYSICAL_MEASUREMENT, SYNTHETIC_TEST }
enum class AcousticModelAdequacy { ADEQUATE_CONDITIONALLY, INADEQUATE, NOT_EVALUATED }
enum class AcousticObservationStatus { LOCAL_ACOUSTIC_MIXTURE, INSUFFICIENT_DATA, RESOURCE_LIMITED, INVALID_INPUT }
enum class AcousticAmplitudeSemantics { DIGITAL_SAMPLE_CODE, WINDOW_COHERENT_GAIN_NORMALIZED_SAMPLE_CODE }
enum class AcousticWindowFunction { HANN, RECTANGULAR }
enum class AcousticStationarity { STATIONARY_CANDIDATE, NONSTATIONARY_CANDIDATE, NOT_IDENTIFIABLE }
enum class AcousticComponentCountStatus { RESOLVED_CONDITIONALLY, COMPONENT_COUNT_UNCERTAIN, INSUFFICIENT_DATA }
enum class AcousticSourceHypothesis {
    BODY_STRUCTURAL_SOURCE_CANDIDATE,
    SUPPORT_STRUCTURAL_SOURCE_CANDIDATE,
    ROOM_RESPONSE_CANDIDATE,
    MICROPHONE_DEVICE_ARTIFACT,
    SPEECH_CANDIDATE,
    MUSIC_CANDIDATE,
    UNRELATED_TRANSIENT,
    MULTIPLE_SOURCE_MIXTURE,
    SOURCE_NOT_IDENTIFIABLE,
}

data class AudioFrameTimestampEvidence(
    val audioFramePosition: Long,
    val captureTimeNanoseconds: Long,
    val standardUncertaintyNanoseconds: Long,
)

data class AudioProcessingEvidence(
    val audioSourceMode: String,
    val deviceId: String?,
    val automaticGainControlState: String,
    val noiseSuppressorState: String,
    val acousticEchoCancelerState: String,
    val otherEffects: List<String>,
)

data class GeneralizedPcmEvidence(
    val evidenceId: String,
    val sessionId: String,
    val sourceMechanicsNodeId: String,
    val pcmArtifactId: String,
    val pcmSha256: String,
    val sampleRateHz: Int,
    val channelCount: Int,
    val encoding: PcmEncoding,
    val frameCount: Long,
    val clockDomainId: String,
    val timestamps: List<AudioFrameTimestampEvidence>,
    val processing: AudioProcessingEvidence,
    val digitalMinimumCode: Int,
    val digitalMaximumCode: Int,
    val sourceEvidenceNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val assumptions: List<String>,
    val evidenceClass: GeneralizedPcmEvidenceClass,
    val validationStatus: String,
    internal val pcmCanonicalPath: String,
    internal val evidenceCanonicalPath: String,
    internal val evidenceSha256: String,
)

data class AcousticWindowSpecification(
    val windowSizeFrames: Int,
    val hopSizeFrames: Int,
    val function: AcousticWindowFunction,
    val dcRemoval: Boolean,
    val detrending: Boolean,
    val zeroPaddingFactor: Int,
)

data class AcousticPreprocessingRecord(
    val preprocessingId: String,
    val channelIndex: Int,
    val startFrameInclusive: Long,
    val endFrameExclusive: Long,
    val specification: AcousticWindowSpecification,
    val transformations: List<String>,
    val preservesDigitalAmplitudeSemantics: Boolean,
    val dependencyGroupIds: List<String>,
)

data class AcousticProcessingDiagnostics(
    val clippedSampleCount: Long,
    val nearClippedSampleCount: Long,
    val silentWindowCount: Int,
    val possibleGainChangeWindowCount: Int,
    val missingTimestampCoverage: Boolean,
    val diagnostics: List<String>,
    /** A false value means unscanned PCM intervals cannot be treated as transient-free. */
    val transientScanCoverageComplete: Boolean = true,
    val transientScannedFrameCount: Long = 0,
)

data class AcousticTimeInterval(
    val startFrameInclusive: Long,
    val endFrameExclusive: Long,
    val startTimeNanoseconds: Long?,
    val endTimeNanoseconds: Long?,
    val clockDomainId: String,
    val standardUncertaintyNanoseconds: Long?,
)

data class AcousticTransientCandidate(
    val transientId: String,
    val channelIndex: Int,
    val support: AcousticTimeInterval,
    val onsetInterval: AcousticTimeInterval,
    val durationFramesInterval: LongRange,
    val rmsSampleCode: Double,
    val amplitudeSemantics: AcousticAmplitudeSemantics,
    val broadbandEvidence: String,
    val sourceAlternatives: List<AcousticSourceHypothesis>,
    val identifiability: ScientificIdentifiabilityStatus,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class AcousticDampingCandidate(
    val decayRatePerSecond: Double?,
    val decayRateStandardDeviation: Double?,
    val qualityFactor: Double?,
    val qualityFactorStandardDeviation: Double?,
    val qualityFactorUncertaintyMethod: PropagationMethod?,
    val identifiability: ScientificIdentifiabilityStatus,
    val modelAdequacy: AcousticModelAdequacy,
    val diagnostics: List<String>,
)

data class AcousticSpectralComponentCandidate(
    val componentId: String,
    val windowId: String,
    val channelIndex: Int,
    val temporalSupport: AcousticTimeInterval,
    val frequencyHz: Double,
    val frequencyIntervalHz: ClosedFloatingPointRange<Double>,
    val frequencyStandardDeviationHz: Double,
    val fftBinWidthHz: Double,
    val interpolatedBinOffset: Double,
    val linewidthHz: Double?,
    val amplitudeProxySampleCode: Double,
    val amplitudeSemantics: AcousticAmplitudeSemantics,
    val phaseRadians: Double?,
    val damping: AcousticDampingCandidate,
    val sourceAlternatives: List<AcousticSourceHypothesis>,
    val stationarity: AcousticStationarity,
    val identifiability: ScientificIdentifiabilityStatus,
    val modelAdequacy: AcousticModelAdequacy,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class AcousticComponentCountAlternative(
    val alternativeId: String,
    val windowId: String,
    val componentCount: IntRange,
    val status: AcousticComponentCountStatus,
    val relativeScore: Double,
    val weightSemantics: String,
    val diagnostics: List<String>,
)

data class AcousticModalCandidateFingerprint(
    val fingerprintId: String,
    val componentIds: List<String>,
    val supportingWindowIds: List<String>,
    val frequencyIntervalHz: ClosedFloatingPointRange<Double>,
    val frequencyEstimateHz: Double,
    val dampingIntervalPerSecond: ClosedFloatingPointRange<Double>?,
    val repeatedExcitationConsistency: String,
    val sourceAlternatives: List<AcousticSourceHypothesis>,
    val bodyAssociationStatus: ScientificIdentifiabilityStatus,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
)

data class GeneralizedAcousticPerformance(
    val pcmFramesVisited: Long,
    val analyzedWindowCount: Int,
    val generatedComponentCount: Int,
    val retainedComponentCount: Int,
    val generatedTransientCount: Int,
    val retainedTransientCount: Int,
    val estimatedPeakWorkingBytes: Long,
    val runtimeNanoseconds: Long,
    val transientScanWindowCount: Int = 0,
    val transientScanCoverageComplete: Boolean = true,
)

data class GeneralizedLocalAcousticProduct(
    val sourceMechanicsNodeId: String,
    val sourceMechanicsSha256: String,
    val pcmEvidenceId: String,
    val pcmArtifactId: String,
    val pcmSha256: String,
    val status: AcousticObservationStatus,
    val preprocessing: List<AcousticPreprocessingRecord>,
    val processingDiagnostics: AcousticProcessingDiagnostics,
    val transients: List<AcousticTransientCandidate>,
    val components: List<AcousticSpectralComponentCandidate>,
    val componentCountAlternatives: List<AcousticComponentCountAlternative>,
    val fingerprints: List<AcousticModalCandidateFingerprint>,
    val sourceAlternatives: List<AcousticSourceHypothesis>,
    val identifiability: ScientificIdentifiabilityStatus,
    val modelAdequacy: AcousticModelAdequacy,
    val performance: GeneralizedAcousticPerformance,
    val dependencyGroupIds: List<String>,
    val diagnostics: List<String>,
    val lineageNodeIds: List<String>,
    val schemaName: String = GENERALIZED_LOCAL_ACOUSTIC_SCHEMA,
    val schemaVersion: String = GENERALIZED_LOCAL_ACOUSTIC_VERSION,
    val algorithmId: String = GENERALIZED_GATE6_ALGORITHM_ID,
    val algorithmVersion: String = GENERALIZED_GATE6_ALGORITHM_VERSION,
    val validationStatus: String = "SYNTHETICALLY_VERIFIED",
)

data class GeneralizedAcousticConfiguration(
    val windowSizesFrames: List<Int>,
    val overlapFraction: Double,
    val maximumWindowsPerScalePerChannel: Int,
    val maximumComponentsPerWindow: Int,
    val maximumTotalComponents: Int,
    val maximumTransients: Int,
    val minimumPeakToMedianPowerRatio: Double,
    val minimumPeakFractionOfWindowPower: Double,
    val clippingFraction: Double,
    val nearClippingFraction: Double,
    val transientMadMultiplier: Double,
    val transientMinimumMedianRatio: Double,
    val minimumDampingFitRSquared: Double,
    val minimumDampingSegments: Int,
    val minimumDampingObservationSeconds: Double,
    val maximumQRelativeLinearUncertainty: Double,
    val sampleRateRelativeStandardUncertainty: Double,
    /** Hard bounded raw-frame budget for complete temporal-energy transient observation. */
    val maximumTransientScanFrames: Long = 96_000L,
)

internal class AdmittedGeneralizedPcmInput private constructor(
    val boundarySourceMechanicsNodeId: String,
    val boundarySourceMechanicsSha256: String,
    val eventTimingHypothesesJson: String,
    val pcm: GeneralizedPcmEvidence,
    val diagnostics: List<String>,
    val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(node: String, digest: String, timings: String, pcm: GeneralizedPcmEvidence, diagnostics: List<String>, context: ScientificLineageContext) =
            AdmittedGeneralizedPcmInput(node, digest, timings, pcm, diagnostics, context)
    }
}

internal class LineageBoundGeneralizedAcousticProduct private constructor(
    val productJson: String,
    val resultNodeId: String,
    val product: GeneralizedLocalAcousticProduct,
    val evidence: GeneralizedPcmEvidence,
    val context: ScientificLineageContext,
) {
    companion object {
        internal fun verified(json: String, nodeId: String, product: GeneralizedLocalAcousticProduct, evidence: GeneralizedPcmEvidence, context: ScientificLineageContext) =
            LineageBoundGeneralizedAcousticProduct(json, nodeId, product, evidence, context)
    }
}

internal fun GeneralizedPcmEvidenceClass.toLineageClass() = when (this) {
    GeneralizedPcmEvidenceClass.PHYSICAL_MEASUREMENT -> EvidenceClass.PHYSICAL_MEASUREMENT
    GeneralizedPcmEvidenceClass.SYNTHETIC_TEST -> EvidenceClass.SYNTHETIC_TEST
}
