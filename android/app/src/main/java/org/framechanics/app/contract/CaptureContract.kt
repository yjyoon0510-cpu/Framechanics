package org.framechanics.app.contract

const val SESSION_SCHEMA_NAME = "org.framechanics.recording_session"
const val SESSION_SCHEMA_VERSION = "1.1.0"

/** How the immutable local media artifact entered the application. */
enum class SessionMediaProvenance {
    CAMERA2_CAPTURE,
    IMPORTED_MEDIA,
}

enum class SessionLifecycleState {
    CREATING,
    RECORDING,
    FINALIZING,
    FINALIZED,
    INTERRUPTED,
    FAILED,
    FINALIZATION_FAILED,
}

enum class AbsenceReason {
    NOT_RECORDED,
    API_UNAVAILABLE,
    PERMISSION_DENIED,
    SENSOR_ABSENT,
    PREFERRED_CONFIGURATION_UNSUPPORTED,
    CAPTURE_INITIALIZATION_FAILED,
    CAPTURE_START_FAILED,
    CAPTURE_STOP_FAILED,
    STORAGE_UNAVAILABLE,
    STORAGE_WRITE_FAILED,
    METADATA_NOT_REPORTED,
    TIMESTAMP_NOT_AVAILABLE,
    CORRUPT,
    INTERRUPTED,
    UNKNOWN,
}

enum class StreamAvailability {
    AVAILABLE,
    CAPTURED,
    PARTIAL,
    ABSENT,
}

enum class ArtifactState {
    OPEN,
    FINALIZED,
    INCOMPLETE,
    CORRUPT,
    MISSING,
}

enum class ClockRelationState {
    DOCUMENTED_COMPARABLE,
    CLOCK_RELATION_UNKNOWN,
}

enum class ValidationStatus {
    UNVERIFIED,
    IMPLEMENTED,
    ANALYTICALLY_VERIFIED,
    SYNTHETICALLY_VERIFIED,
    EXPERIMENTALLY_VALIDATED,
    KNOWN_INVALID,
}

data class MissingField(
    val field: String,
    val reason: AbsenceReason,
    val detail: String? = null,
)

data class TimestampDiagnostics(
    val sampleCount: Long = 0,
    val firstTimestamp: Long? = null,
    val lastTimestamp: Long? = null,
    val reversalCount: Long = 0,
    val duplicateCount: Long = 0,
    val discontinuityCount: Long = 0,
    val expectedMonotonic: Boolean? = null,
)

data class ClockDomainRecord(
    val clockDomainId: String,
    val source: String,
    val nativeUnit: String,
    val timestampSemantics: String,
    val resolutionNanos: Long? = null,
    val monotonic: Boolean? = null,
    val underlyingTimebase: String? = null,
    val uncertainty: String = "UNKNOWN_NOT_CALIBRATED",
)

data class ClockRelationRecord(
    val leftClockDomainId: String,
    val rightClockDomainId: String,
    val state: ClockRelationState,
    val documentedBasis: String? = null,
    val knownOffsetNanos: Long? = null,
    val measuredOffsetNanos: Long? = null,
    val measuredDriftPpm: Double? = null,
    val uncertainty: String = "UNKNOWN_NOT_MEASURED",
    val mappingApplied: Boolean = false,
)

data class ArtifactRecord(
    val artifactId: String,
    val role: String = "RAW",
    val type: String,
    val relativePath: String,
    val mediaType: String,
    val format: String,
    val byteLength: Long? = null,
    val sha256: String? = null,
    val state: ArtifactState = ArtifactState.OPEN,
    val immutable: Boolean = false,
    val readOnlyApplied: Boolean? = null,
    val createdBy: String,
    val error: String? = null,
)

data class DeviceProvenance(
    val appVersionName: String,
    val appVersionCode: Long,
    val buildType: String,
    val manufacturer: String,
    val model: String,
    val device: String,
    val product: String,
    val osRelease: String,
    val sdkInt: Int,
)

data class CameraCapabilityRecord(
    val cameraId: String,
    val lensFacing: String,
    val hardwareLevel: String,
    val sensorTimestampSource: String,
    val sensorOrientationDegrees: Int?,
    val staticValues: Map<String, String> = emptyMap(),
    val missingFields: List<MissingField> = emptyList(),
)

data class VideoStreamRecord(
    val streamId: String = "video_primary",
    val availability: StreamAvailability = StreamAvailability.AVAILABLE,
    val artifactId: String? = null,
    val metadataArtifactId: String? = null,
    val cameraId: String? = null,
    val requestedWidth: Int? = null,
    val requestedHeight: Int? = null,
    val requestedFps: Int? = null,
    val requestedBitrate: Int? = null,
    val configuredWidth: Int? = null,
    val configuredHeight: Int? = null,
    val codec: String? = null,
    val container: String? = null,
    val orientationHintDegrees: Int? = null,
    val cameraTimestampClockDomainId: String? = null,
    val containerTimestampClockDomainId: String? = null,
    val captureResultCount: Long = 0,
    val timestampDiagnostics: TimestampDiagnostics = TimestampDiagnostics(),
    val capability: CameraCapabilityRecord? = null,
    val missingFields: List<MissingField> = emptyList(),
    val error: String? = null,
)

data class AudioStreamRecord(
    val streamId: String = "audio_scientific_pcm",
    val availability: StreamAvailability = StreamAvailability.AVAILABLE,
    val artifactId: String? = null,
    val timestampArtifactId: String? = null,
    val configurationArtifactId: String? = null,
    val requestedSource: String = "UNPROCESSED",
    val selectedSource: String? = null,
    val fallbackReason: String? = null,
    val unprocessedCapabilityReported: Boolean? = null,
    val processingStatus: String = "UNKNOWN",
    val requestedSampleRateHz: Int = 48_000,
    val configuredSampleRateHz: Int? = null,
    val channelCount: Int? = null,
    val encoding: String? = null,
    val amplitudeUnit: String = "SIGNED_PCM_CODE",
    val byteOrder: String? = null,
    val timestampClockDomainId: String? = null,
    val framesCaptured: Long = 0,
    val timestampRecordCount: Long = 0,
    val timestampDiagnostics: TimestampDiagnostics = TimestampDiagnostics(),
    val activeEffects: List<String> = emptyList(),
    val activeConfiguration: Map<String, String> = emptyMap(),
    val missingFields: List<MissingField> = emptyList(),
    val error: String? = null,
)

data class SensorStreamRecord(
    val streamId: String,
    val sensorType: String,
    val availability: StreamAvailability,
    val artifactId: String? = null,
    val sensorName: String? = null,
    val sensorVendor: String? = null,
    val sensorVersion: Int? = null,
    val sensorId: Int? = null,
    val unit: String,
    val coordinateFrame: String = "ANDROID_DEVICE_SENSOR_AXES",
    val clockDomainId: String,
    val requestedSamplingPeriodUs: Int? = null,
    val reportedMinimumDelayUs: Int? = null,
    val reportedResolution: Float? = null,
    val reportedMaximumRange: Float? = null,
    val sampleCount: Long = 0,
    val observedSampleRateHz: Double? = null,
    val timestampDiagnostics: TimestampDiagnostics = TimestampDiagnostics(),
    val absence: MissingField? = null,
    val error: String? = null,
)

data class SessionManifest(
    val schemaName: String = SESSION_SCHEMA_NAME,
    val schemaVersion: String = SESSION_SCHEMA_VERSION,
    val sessionId: String,
    val lifecycleState: SessionLifecycleState,
    val createdWallTimeEpochMillis: Long,
    val sessionTimeOrigin: String,
    val storageLocation: String,
    val deviceProvenance: DeviceProvenance,
    val mediaProvenance: SessionMediaProvenance = SessionMediaProvenance.CAMERA2_CAPTURE,
    val validationStatus: ValidationStatus = ValidationStatus.IMPLEMENTED,
    val clockDomains: List<ClockDomainRecord> = emptyList(),
    val clockRelations: List<ClockRelationRecord> = emptyList(),
    val artifacts: List<ArtifactRecord> = emptyList(),
    val video: VideoStreamRecord = VideoStreamRecord(),
    val audio: AudioStreamRecord = AudioStreamRecord(),
    val sensors: List<SensorStreamRecord> = emptyList(),
    val capabilityProbes: Map<String, String> = emptyMap(),
    val fallbacks: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val interruptions: List<String> = emptyList(),
    val errors: List<String> = emptyList(),
    val finalizedWallTimeEpochMillis: Long? = null,
)
