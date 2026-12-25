package org.framechanics.app.gate2.contract

const val OBSERVATION_INDEX_SCHEMA_NAME = "org.framechanics.observation_index"
const val OBSERVATION_INDEX_SCHEMA_VERSION = "1.0.0"
const val GATE2_ALGORITHM_ID = "org.framechanics.gate2.indexer"
const val GATE2_ALGORITHM_VERSION = "1.0.0"

enum class Gate2IntegrityStatus {
    VERIFIED,
    REJECTED,
}

enum class ClockRelationEvidenceState {
    DOCUMENTED_COMPARABLE,
    MEASURED_MAPPING,
    INFERRED_CANDIDATE,
    UNKNOWN_RELATION,
    INVALIDATED,
}

enum class AssociationStatus {
    UNIQUE_CANDIDATE,
    ASSOCIATION_AMBIGUOUS,
    INSUFFICIENT_EVIDENCE,
    INVALID_INPUT,
}

enum class AssociationIdentifiability {
    WEAKLY_IDENTIFIABLE,
    NOT_IDENTIFIABLE,
    INSUFFICIENT_DATA,
}

enum class DiagnosticSeverity {
    INFO,
    WARNING,
    ERROR,
}

enum class MissingEvidenceReason {
    NOT_RECORDED,
    API_UNAVAILABLE,
    PLATFORM_API_NOT_EXPOSED,
    METADATA_NOT_REPORTED,
    NOT_APPLICABLE,
    UNDECODABLE,
    CORRUPT,
    INSUFFICIENT_EVIDENCE,
    UNKNOWN,
}

enum class DecodeCheckStatus {
    DECODED,
    FAILED,
    NOT_TESTED,
}

data class MissingEvidence(
    val field: String,
    val reason: MissingEvidenceReason,
    val detail: String? = null,
)

data class Gate2Diagnostic(
    val code: String,
    val severity: DiagnosticSeverity,
    val message: String,
    val sourceArtifactId: String? = null,
    val observationIndex: Long? = null,
)

data class SourceSessionProvenance(
    val sessionId: String,
    val sourceDirectoryName: String,
    val manifestSchemaName: String,
    val manifestSchemaVersion: String,
    val manifestSha256: String,
    val deviceManufacturer: String,
    val deviceModel: String,
    val deviceSdkInt: Int,
    val captureAppVersion: String,
)

data class IntegrityArtifactEvidence(
    val artifactId: String,
    val relativePath: String,
    val expectedByteLength: Long?,
    val actualByteLength: Long?,
    val expectedSha256: String?,
    val actualSha256: String?,
    val status: String,
)

data class IntegrityEvidence(
    val status: Gate2IntegrityStatus,
    val checkedBeforeIndexing: Boolean,
    val artifacts: List<IntegrityArtifactEvidence>,
)

data class DerivedArtifactRef(
    val artifactId: String,
    val relativePath: String,
    val mediaType: String,
    val recordCount: Long,
    val byteLength: Long,
    val sha256: String,
    val sourceArtifactIds: List<String>,
)

data class SequenceDiagnostics(
    val observationCount: Long = 0,
    val firstTimestamp: Long? = null,
    val lastTimestamp: Long? = null,
    val reversalCount: Long = 0,
    val duplicateCount: Long = 0,
    val positiveIntervalCount: Long = 0,
    val minimumPositiveInterval: Long? = null,
    val maximumPositiveInterval: Long? = null,
    val largeGapCount: Long = 0,
    val largeGapThreshold: Long? = null,
)

data class DecodeCheck(
    val checkId: String,
    val strategy: String,
    val requestedSampleIndex: Long?,
    val requestedPresentationTimeUs: Long?,
    val status: DecodeCheckStatus,
    val detail: String? = null,
)

data class VideoTrackIndex(
    val streamId: String,
    val trackIndex: Int,
    val mimeType: String,
    val presentationClockDomainId: String,
    val codecDescription: String?,
    val codedWidthPx: Int?,
    val codedHeightPx: Int?,
    val displayWidthPx: Int?,
    val displayHeightPx: Int?,
    val durationUs: Long?,
    val originalTimescale: Long?,
    val sampleCount: Long,
    val firstPresentationTimeUs: Long?,
    val lastPresentationTimeUs: Long?,
    val keyframeCount: Long,
    val presentationDiagnostics: SequenceDiagnostics,
    val variableFrameIntervalsObserved: Boolean,
    val samplesArtifact: DerivedArtifactRef,
    val decodeChecks: List<DecodeCheck>,
    val missingEvidence: List<MissingEvidence>,
)

data class CameraStaticMetadata(
    val cameraId: String?,
    val lensFacing: String?,
    val hardwareLevel: String?,
    val timestampSource: String?,
    val sensorOrientationDegrees: Int?,
    val reportedValues: Map<String, String>,
    val missingEvidence: List<MissingEvidence>,
)

data class CameraIndexSummary(
    val clockDomainId: String?,
    val captureStartedCount: Long,
    val totalCaptureResultCount: Long,
    val captureFailureCount: Long,
    val timestampDiagnostics: SequenceDiagnostics,
    val frameNumberGapCount: Long,
    val exposureDurationMinNanos: Long?,
    val exposureDurationMaxNanos: Long?,
    val frameDurationMinNanos: Long?,
    val frameDurationMaxNanos: Long?,
    val rollingShutterSkewMinNanos: Long?,
    val rollingShutterSkewMaxNanos: Long?,
    val observationsArtifact: DerivedArtifactRef,
    val staticMetadata: CameraStaticMetadata,
    val missingEvidence: List<MissingEvidence>,
)

data class SensorIndexSummary(
    val streamId: String,
    val sensorType: String,
    val clockDomainId: String,
    val unit: String,
    val coordinateFrame: String,
    val eventCount: Long,
    val nonFiniteValueCount: Long,
    val timestampDiagnostics: SequenceDiagnostics,
    val observationsArtifact: DerivedArtifactRef?,
    val sensorConfiguration: Map<String, String>,
    val missingEvidence: List<MissingEvidence>,
)

data class AudioTimingIndexSummary(
    val streamId: String,
    val clockDomainId: String?,
    val sampleRateHz: Int?,
    val channelCount: Int?,
    val framesCaptured: Long,
    val timingRecordCount: Long,
    val successfulTimestampCount: Long,
    val missingTimestampCount: Long,
    val captureTimestampDiagnostics: SequenceDiagnostics,
    val audioFramePositionDiagnostics: SequenceDiagnostics,
    val observationsArtifact: DerivedArtifactRef?,
    val missingEvidence: List<MissingEvidence>,
)

data class ClockDomainEvidence(
    val clockDomainId: String,
    val source: String,
    val nativeUnit: String,
    val timestampSemantics: String,
    val underlyingTimebase: String?,
    val uncertainty: String,
)

data class ClockRelationEvidence(
    val leftClockDomainId: String,
    val rightClockDomainId: String,
    val state: ClockRelationEvidenceState,
    val evidence: List<String>,
    val measuredOffsetNanos: Long? = null,
    val measuredDriftPpm: Double? = null,
    val mappingApplied: Boolean = false,
)

data class AssociationCandidate(
    val candidateId: String,
    val cameraStartOrdinal: Int,
    val videoStartOrdinal: Int,
    val matchedObservationCount: Int,
    val ordinalOffset: Int,
    val relativeScore: Double,
    val intervalResidualRmsUs: Double,
    val intervalResidualMedianAbsUs: Double,
    val unmatchedCameraOrdinals: List<Int>,
    val unmatchedVideoOrdinals: List<Int>,
    val evidence: List<String>,
)

/** Coverage is scoped to the association reporting set, never a session-wide failure. */
enum class AssociationHypothesisCoverageStatus { COMPLETE, INCOMPLETE_HYPOTHESIS_COVERAGE }

data class CameraMp4Association(
    val status: AssociationStatus,
    val identifiability: AssociationIdentifiability,
    val scoreSemantics: String = "RELATIVE_SCORE_NOT_PROBABILITY",
    val candidates: List<AssociationCandidate>,
    val unmatchedCameraOrdinals: List<Int>,
    val unmatchedVideoOrdinals: List<Int>,
    val evidence: List<String>,
    val missingEvidenceRequirements: List<String>,
    /** Number of defensible candidates immediately before the existing retention cap. */
    val admissibleCandidateCount: Int = candidates.size,
    val hypothesisCoverageStatus: AssociationHypothesisCoverageStatus = AssociationHypothesisCoverageStatus.COMPLETE,
)

data class ObservationIndex(
    val schemaName: String = OBSERVATION_INDEX_SCHEMA_NAME,
    val schemaVersion: String = OBSERVATION_INDEX_SCHEMA_VERSION,
    val algorithmId: String = GATE2_ALGORITHM_ID,
    val algorithmVersion: String = GATE2_ALGORITHM_VERSION,
    val sourceSession: SourceSessionProvenance,
    val integrity: IntegrityEvidence,
    val video: VideoTrackIndex?,
    val camera: CameraIndexSummary?,
    val audio: AudioTimingIndexSummary?,
    val sensors: List<SensorIndexSummary>,
    val clockDomains: List<ClockDomainEvidence>,
    val clockRelations: List<ClockRelationEvidence>,
    val cameraMp4Association: CameraMp4Association,
    val diagnostics: List<Gate2Diagnostic>,
    val missingEvidence: List<MissingEvidence>,
)
