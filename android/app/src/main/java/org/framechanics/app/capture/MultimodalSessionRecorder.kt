package org.framechanics.app.capture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.TextureView
import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.contract.ClockDomainRecord
import org.framechanics.app.contract.ClockRelationRecord
import org.framechanics.app.contract.ClockRelationState
import org.framechanics.app.contract.CaptureCapabilityPolicy
import org.framechanics.app.contract.MissingField
import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.storage.AndroidSessionEnvironment
import org.framechanics.app.storage.IntegrityCheckStatus
import org.framechanics.app.storage.SessionFiles
import org.framechanics.app.storage.SessionStore
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

interface SessionRecorderListener {
    fun onStatus(message: String)
    fun onPreviewReady()
    fun onRecordingStarted(sessionId: String)
    fun onSessionFinalized(sessionDirectory: File, manifest: SessionManifest)
    fun onSessionInterrupted(sessionDirectory: File?, message: String)
    fun onError(message: String)
}

class MultimodalSessionRecorder(
    private val context: Context,
    previewView: TextureView,
    private val listener: SessionRecorderListener,
) : CameraPreviewListener {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "framechanics-session-orchestrator")
    }
    private val storageSelection = AndroidSessionEnvironment.selectStorage(context)
    private val sessionStore = SessionStore(storageSelection.sessionsRoot)
    private val camera = Camera2VideoRecorder(context, previewView)
    private var previewRecord: VideoStreamRecord? = null
    private var audio: PcmAudioRecorder? = null
    private var imu: ImuRecorder? = null
    private var sessionFiles: SessionFiles? = null
    private var manifest: SessionManifest? = null
    private var artifacts: ArtifactBundle? = null
    @Volatile private var active = false
    @Volatile private var interrupting = false
    @Volatile private var closing = false
    @Volatile private var pendingInterruptionReason: String? = null

    fun recoverInterruptedSessions(): Int = sessionStore.recoverInterruptedSessions().size

    fun openPreview() {
        camera.openPreview(this)
    }

    override fun onPreviewReady(record: VideoStreamRecord) {
        previewRecord = record
        dispatch {
            listener.onPreviewReady()
            listener.onStatus("Camera preview ready")
        }
    }

    override fun onCameraError(message: String) {
        if (active) {
            interrupt("CAMERA_FAILURE: $message")
        } else {
            dispatch { listener.onError(message) }
        }
    }

    fun startSession(microphonePermissionGranted: Boolean) {
        if (active || closing) {
            dispatch { listener.onError("A recording session is already active") }
            return
        }
        val preview = previewRecord
        if (preview == null) {
            dispatch { listener.onError("Camera preview is not ready") }
            return
        }
        active = true
        interrupting = false
        pendingInterruptionReason = null
        dispatch { listener.onStatus("Creating local session") }
        worker.execute {
            try {
                val (files, created) = sessionStore.create(
                    AndroidSessionEnvironment.deviceProvenance(),
                    storageSelection.description,
                )
                sessionFiles = files
                manifest = created
                if (pendingInterruptionReason != null) return@execute
                val allocated = allocateArtifacts(files, microphonePermissionGranted)
                artifacts = allocated

                val sensorAvailability = availableSensors()
                val sensorFiles = mutableMapOf<Int, File>()
                val initialSensors = mutableListOf<SensorStreamRecord>()
                if (Sensor.TYPE_ACCELEROMETER in sensorAvailability) {
                    sensorFiles[Sensor.TYPE_ACCELEROMETER] = allocated.accelerometerFile!!
                } else {
                    initialSensors += absentSensor(
                        Sensor.TYPE_ACCELEROMETER,
                        "imu_accelerometer",
                        "ACCELEROMETER",
                        "METRE_PER_SECOND_SQUARED",
                    )
                }
                if (Sensor.TYPE_GYROSCOPE in sensorAvailability) {
                    sensorFiles[Sensor.TYPE_GYROSCOPE] = allocated.gyroscopeFile!!
                } else {
                    initialSensors += absentSensor(
                        Sensor.TYPE_GYROSCOPE,
                        "imu_gyroscope",
                        "GYROSCOPE",
                        "RADIAN_PER_SECOND",
                    )
                }

                val audioRecord = if (microphonePermissionGranted) {
                    audio = PcmAudioRecorder(context)
                    when (
                        val result = audio!!.start(
                            allocated.audioPcmFile!!,
                            allocated.audioTimestampFile!!,
                            allocated.audioConfigurationFile!!,
                        )
                    ) {
                        is AudioStartResult.Started -> result.initialRecord.copy(
                            artifactId = AUDIO_ARTIFACT_ID,
                            timestampArtifactId = AUDIO_TIMESTAMP_ARTIFACT_ID,
                            configurationArtifactId = AUDIO_CONFIGURATION_ARTIFACT_ID,
                        )
                        is AudioStartResult.Failed -> result.record.copy(
                            artifactId = AUDIO_ARTIFACT_ID,
                            timestampArtifactId = AUDIO_TIMESTAMP_ARTIFACT_ID,
                            configurationArtifactId = AUDIO_CONFIGURATION_ARTIFACT_ID,
                        )
                    }
                } else {
                    CaptureCapabilityPolicy.microphonePermissionDenied()
                }

                imu = ImuRecorder(context)
                val startedSensors = imu!!.start(sensorFiles)
                val sensorRecords = mergeSensorRecords(initialSensors, startedSensors).map { sensor ->
                    when (sensor.sensorType) {
                        "ACCELEROMETER" -> sensor.copy(
                            artifactId = if (sensor.availability == StreamAvailability.ABSENT) null else ACCELEROMETER_ARTIFACT_ID,
                        )
                        "GYROSCOPE" -> sensor.copy(
                            artifactId = if (sensor.availability == StreamAvailability.ABSENT) null else GYROSCOPE_ARTIFACT_ID,
                        )
                        else -> sensor
                    }
                }

                val clockModel = buildClocks(preview, microphonePermissionGranted)
                val initialManifest = created.copy(
                    clockDomains = clockModel.first,
                    clockRelations = clockModel.second,
                    artifacts = allocated.records,
                    video = preview.copy(
                        artifactId = VIDEO_ARTIFACT_ID,
                        metadataArtifactId = CAMERA_METADATA_ARTIFACT_ID,
                    ),
                    audio = audioRecord,
                    sensors = sensorRecords,
                    capabilityProbes = mapOf(
                        "session_create_elapsed_realtime_nanos" to SystemClock.elapsedRealtimeNanos().toString(),
                        "camera_sensor_timestamp_source" to
                            (preview.capability?.sensorTimestampSource ?: "NOT_REPORTED"),
                        "microphone_permission_granted" to microphonePermissionGranted.toString(),
                        "accelerometer_available" to
                            (Sensor.TYPE_ACCELEROMETER in sensorAvailability).toString(),
                        "gyroscope_available" to
                            (Sensor.TYPE_GYROSCOPE in sensorAvailability).toString(),
                    ),
                    warnings = created.warnings + storageSelection.warnings,
                    fallbacks = listOfNotNull(audioRecord.fallbackReason),
                )
                manifest = initialManifest
                sessionStore.writeManifest(files, initialManifest)
                if (pendingInterruptionReason != null) return@execute

                camera.startRecording(
                    allocated.videoFile,
                    allocated.cameraMetadataFile,
                    onStarted = { startedVideo ->
                        worker.execute {
                            startSucceeded(
                                startedVideo.copy(
                                    artifactId = VIDEO_ARTIFACT_ID,
                                    metadataArtifactId = CAMERA_METADATA_ARTIFACT_ID,
                                ),
                            )
                        }
                    },
                    onFailure = { error -> worker.execute { startFailed(error) } },
                )
            } catch (error: Throwable) {
                failBeforeRecording("Session creation failed: ${error.message ?: error.javaClass.simpleName}")
            }
        }
    }

    private fun startSucceeded(video: VideoStreamRecord) {
        val files = sessionFiles ?: return
        val current = manifest ?: return
        try {
            val updated = current.copy(video = video)
            sessionStore.writeManifest(files, updated)
            val recording = sessionStore.transition(files, updated, SessionLifecycleState.RECORDING)
            manifest = recording
            dispatch {
                listener.onRecordingStarted(recording.sessionId)
                listener.onStatus("Recording ${recording.sessionId}")
            }
        } catch (error: Throwable) {
            interrupt("MANIFEST_RECORDING_TRANSITION_FAILED: ${error.message}")
        }
    }

    private fun startFailed(message: String) {
        val files = sessionFiles
        val current = manifest
        runCatching { audio?.stop() }
        runCatching { imu?.stop() }
        if (files != null && current != null) {
            val incomplete = markAllOpenArtifactsIncomplete(files, current, message)
            val failed = current.copy(
                artifacts = incomplete,
                errors = current.errors + message,
            )
            runCatching {
                sessionStore.writeManifest(files, failed)
                manifest = sessionStore.transition(files, failed, SessionLifecycleState.FAILED)
            }
        }
        active = false
        interrupting = false
        pendingInterruptionReason = null
        dispatch { listener.onError(message) }
        closeAfterTerminalStateIfRequested()
    }

    private fun failBeforeRecording(message: String) {
        startFailed(message)
    }

    fun submit() {
        val files = sessionFiles
        val current = manifest
        if (!active || files == null || current?.lifecycleState != SessionLifecycleState.RECORDING) {
            dispatch { listener.onError("No recording session is ready to submit") }
            return
        }
        worker.execute {
            try {
                manifest = sessionStore.transition(files, current, SessionLifecycleState.FINALIZING)
                dispatch { listener.onStatus("Finalizing local evidence") }
                camera.stopRecording { videoResult ->
                    worker.execute { finishFinalization(videoResult) }
                }
            } catch (error: Throwable) {
                interrupt("FINALIZATION_START_FAILED: ${error.message}")
            }
        }
    }

    private fun finishFinalization(videoResult: VideoStopResult) {
        val files = sessionFiles ?: return
        val current = manifest ?: return
        val allocated = artifacts ?: return
        val audioResult = runCatching { audio?.stop() }.getOrNull()
        val imuResult = runCatching { imu?.stop() }.getOrNull()
        var updatedArtifacts = current.artifacts
        updatedArtifacts = updateArtifactsForVideo(files, updatedArtifacts, videoResult)
        updatedArtifacts = updateArtifactsForAudio(files, updatedArtifacts, audioResult)
        updatedArtifacts = updateArtifactsForSensors(files, updatedArtifacts, imuResult)

        val updatedVideo = videoResult.record.copy(
            artifactId = VIDEO_ARTIFACT_ID,
            metadataArtifactId = CAMERA_METADATA_ARTIFACT_ID,
        )
        val updatedAudio = (audioResult?.record ?: current.audio).copy(
            artifactId = current.audio.artifactId,
            timestampArtifactId = current.audio.timestampArtifactId,
            configurationArtifactId = current.audio.configurationArtifactId,
        )
        val updatedSensors = mergeSensorRecords(current.sensors, imuResult?.streams.orEmpty()).map { sensor ->
            sensor.copy(
                artifactId = if (sensor.availability == StreamAvailability.ABSENT) {
                    null
                } else {
                    current.sensors.firstOrNull { it.sensorType == sensor.sensorType }?.artifactId
                },
            )
        }
        val errors = buildList {
            addAll(current.errors)
            videoResult.record.error?.let(::add)
            audioResult?.record?.error?.let(::add)
            imuResult?.streams?.mapNotNullTo(this) { it.error }
        }
        val prepared = current.copy(
            artifacts = updatedArtifacts,
            video = updatedVideo,
            audio = updatedAudio,
            sensors = updatedSensors,
            errors = errors,
        )

        val videoArtifactsValid = listOf(VIDEO_ARTIFACT_ID, CAMERA_METADATA_ARTIFACT_ID).all { id ->
            prepared.artifacts.firstOrNull { it.artifactId == id }?.state == ArtifactState.FINALIZED
        }
        if (!videoResult.stoppedCleanly || !videoArtifactsValid) {
            val failed = prepared.copy(
                errors = prepared.errors + "Core video evidence failed finalization",
            )
            runCatching {
                sessionStore.writeManifest(files, failed)
                manifest = sessionStore.transition(
                    files,
                    failed,
                    SessionLifecycleState.FINALIZATION_FAILED,
                )
            }
            active = false
            dispatch {
                listener.onError("Session preserved but not finalized: core video evidence is incomplete")
            }
            closeAfterTerminalStateIfRequested()
            return
        }

        try {
            sessionStore.writeManifest(files, prepared)
            val badFinalizedArtifacts = sessionStore.verify(prepared, files).filter { result ->
                val artifact = prepared.artifacts.first { it.artifactId == result.artifactId }
                artifact.state == ArtifactState.FINALIZED && result.status != IntegrityCheckStatus.VERIFIED
            }
            if (badFinalizedArtifacts.isNotEmpty()) {
                val failed = prepared.copy(
                    errors = prepared.errors + "Artifact integrity verification failed before finalization",
                )
                manifest = sessionStore.transition(
                    files,
                    failed,
                    SessionLifecycleState.FINALIZATION_FAILED,
                )
                active = false
                dispatch {
                    listener.onError("Session preserved but not finalized: artifact integrity verification failed")
                }
            } else {
                val finalized = sessionStore.transition(files, prepared, SessionLifecycleState.FINALIZED)
                manifest = finalized
                active = false
                dispatch { listener.onSessionFinalized(files.sessionDirectory, finalized) }
            }
            closeAfterTerminalStateIfRequested()
        } catch (error: Throwable) {
            active = false
            dispatch {
                listener.onError("Final manifest write failed; session remains incomplete: ${error.message}")
            }
            closeAfterTerminalStateIfRequested()
        }
    }

    @Synchronized
    fun interrupt(reason: String) {
        if (!active || interrupting) return
        interrupting = true
        pendingInterruptionReason = reason
        dispatch { listener.onStatus("Preserving interrupted session") }
        worker.execute { performInterrupt(reason) }
    }

    private fun performInterrupt(reason: String) {
        if (!active) {
            interrupting = false
            pendingInterruptionReason = null
            closeAfterTerminalStateIfRequested()
            return
        }
        val files = sessionFiles
        val current = manifest
        if (files == null || current == null) {
            active = false
            interrupting = false
            pendingInterruptionReason = null
            dispatch { listener.onSessionInterrupted(null, reason) }
            closeAfterTerminalStateIfRequested()
            return
        }
        camera.stopRecording {
            worker.execute {
                runCatching { audio?.stop() }
                runCatching { imu?.stop() }
                val interrupted = current.copy(
                    artifacts = markAllOpenArtifactsIncomplete(files, current, reason),
                    interruptions = current.interruptions + reason,
                )
                runCatching {
                    sessionStore.writeManifest(files, interrupted)
                    manifest = when (interrupted.lifecycleState) {
                        SessionLifecycleState.CREATING,
                        SessionLifecycleState.RECORDING,
                        SessionLifecycleState.FINALIZING,
                        -> sessionStore.transition(files, interrupted, SessionLifecycleState.INTERRUPTED)
                        else -> interrupted
                    }
                }
                active = false
                interrupting = false
                pendingInterruptionReason = null
                dispatch { listener.onSessionInterrupted(files.sessionDirectory, reason) }
                closeAfterTerminalStateIfRequested()
            }
        }
    }

    fun isRecording(): Boolean = active && manifest?.lifecycleState == SessionLifecycleState.RECORDING

    fun isActive(): Boolean = active

    @Synchronized
    fun close() {
        if (closing) return
        closing = true
        if (active) {
            interrupt("RECORDER_CLOSED_WHILE_ACTIVE")
            return
        }
        finishClose()
    }

    private fun closeAfterTerminalStateIfRequested() {
        if (closing) finishClose()
    }

    @Synchronized
    private fun finishClose() {
        if (!closing) return
        camera.close()
        worker.shutdown()
    }

    private fun allocateArtifacts(files: SessionFiles, microphonePermission: Boolean): ArtifactBundle {
        val records = mutableListOf<ArtifactRecord>()
        fun allocate(
            id: String,
            relativePath: String,
            type: String,
            mediaType: String,
            format: String,
            creator: String,
        ): File {
            val file = sessionStore.createArtifactFile(files, relativePath)
            records += ArtifactRecord(
                artifactId = id,
                type = type,
                relativePath = relativePath,
                mediaType = mediaType,
                format = format,
                createdBy = creator,
            )
            return file
        }

        val video = allocate(
            VIDEO_ARTIFACT_ID,
            "raw/video_primary.mp4",
            "ENCODED_VIDEO",
            "video/mp4",
            "MP4_H264_VIDEO_ONLY",
            "Camera2+MediaRecorder",
        )
        val cameraMetadata = allocate(
            CAMERA_METADATA_ARTIFACT_ID,
            "metadata/camera_capture_results.jsonl",
            "CAMERA_CAPTURE_METADATA",
            "application/x-ndjson",
            "UTF8_JSON_LINES",
            "Camera2 capture callbacks",
        )

        var pcm: File? = null
        var audioTimestamps: File? = null
        var audioConfiguration: File? = null
        if (microphonePermission) {
            pcm = allocate(
                AUDIO_ARTIFACT_ID,
                "raw/audio_scientific_s16le.pcm",
                "PCM_AUDIO",
                "application/octet-stream",
                "PCM_SIGNED_16_LITTLE_ENDIAN_WITH_SIDECAR",
                "AudioRecord",
            )
            audioTimestamps = allocate(
                AUDIO_TIMESTAMP_ARTIFACT_ID,
                "metadata/audio_timestamps.jsonl",
                "AUDIO_TIMESTAMPS",
                "application/x-ndjson",
                "UTF8_JSON_LINES",
                "AudioRecord.getTimestamp",
            )
            audioConfiguration = allocate(
                AUDIO_CONFIGURATION_ARTIFACT_ID,
                "metadata/audio_configuration.jsonl",
                "AUDIO_CONFIGURATION",
                "application/x-ndjson",
                "UTF8_JSON_LINES",
                "AudioRecordingConfiguration",
            )
        }

        val available = availableSensors()
        val accelerometer = if (Sensor.TYPE_ACCELEROMETER in available) {
            allocate(
                ACCELEROMETER_ARTIFACT_ID,
                "raw/imu_accelerometer.jsonl",
                "SENSOR_STREAM",
                "application/x-ndjson",
                "ANDROID_SENSOR_EVENT_JSON_LINES",
                "SensorManager",
            )
        } else null
        val gyroscope = if (Sensor.TYPE_GYROSCOPE in available) {
            allocate(
                GYROSCOPE_ARTIFACT_ID,
                "raw/imu_gyroscope.jsonl",
                "SENSOR_STREAM",
                "application/x-ndjson",
                "ANDROID_SENSOR_EVENT_JSON_LINES",
                "SensorManager",
            )
        } else null

        return ArtifactBundle(
            records,
            video,
            cameraMetadata,
            pcm,
            audioTimestamps,
            audioConfiguration,
            accelerometer,
            gyroscope,
        )
    }

    private fun buildClocks(
        video: VideoStreamRecord,
        microphonePermission: Boolean,
    ): Pair<List<ClockDomainRecord>, List<ClockRelationRecord>> {
        val cameraRealtime = video.capability?.sensorTimestampSource == "REALTIME"
        val cameraDomain = if (cameraRealtime) {
            Camera2VideoRecorder.CAMERA_REALTIME_CLOCK_DOMAIN
        } else {
            Camera2VideoRecorder.CAMERA_UNKNOWN_CLOCK_DOMAIN
        }
        val domains = mutableListOf(
            ClockDomainRecord(
                "wall_clock_utc_epoch_millis",
                "System.currentTimeMillis",
                "MILLISECOND",
                "Administrative creation/finalization provenance only",
                monotonic = false,
                underlyingTimebase = "UTC_WALL_CLOCK",
            ),
            ClockDomainRecord(
                "android_elapsed_realtime_nanos",
                "SystemClock.elapsedRealtimeNanos",
                "NANOSECOND",
                "Process/session markers since boot including sleep",
                resolutionNanos = 1,
                monotonic = true,
                underlyingTimebase = "ANDROID_BOOTTIME",
            ),
            ClockDomainRecord(
                cameraDomain,
                "Camera2 SENSOR_TIMESTAMP/onCaptureStarted",
                "NANOSECOND",
                "Start of exposure of first active-array row",
                resolutionNanos = 1,
                monotonic = true,
                underlyingTimebase = if (cameraRealtime) "ANDROID_BOOTTIME" else "CAMERA_UNKNOWN_EPOCH",
            ),
            ClockDomainRecord(
                Camera2VideoRecorder.VIDEO_CONTAINER_CLOCK_DOMAIN,
                "MediaRecorder MP4 presentation timestamps",
                "CONTAINER_TIMEBASE",
                "Encoded sample presentation time retained in MP4",
                monotonic = null,
                underlyingTimebase = "MEDIARECORDER_INTERNAL",
            ),
            ClockDomainRecord(
                ImuRecorder.IMU_CLOCK_DOMAIN,
                "SensorEvent.timestamp",
                "NANOSECOND",
                "Physical sensor event time",
                resolutionNanos = 1,
                monotonic = true,
                underlyingTimebase = "ANDROID_BOOTTIME",
            ),
        )
        if (microphonePermission) {
            domains += ClockDomainRecord(
                PcmAudioRecorder.AUDIO_CLOCK_DOMAIN,
                "AudioRecord.getTimestamp(TIMEBASE_BOOTTIME)",
                "NANOSECOND_AND_AUDIO_FRAME_POSITION",
                "Estimated capture time for an audio frame position",
                resolutionNanos = 1,
                monotonic = true,
                underlyingTimebase = "ANDROID_BOOTTIME",
            )
        }
        val relations = mutableListOf(
            ClockRelationRecord(
                ImuRecorder.IMU_CLOCK_DOMAIN,
                "android_elapsed_realtime_nanos",
                ClockRelationState.DOCUMENTED_COMPARABLE,
                documentedBasis = "SensorEvent.timestamp uses elapsedRealtimeNanos timebase",
            ),
            ClockRelationRecord(
                Camera2VideoRecorder.VIDEO_CONTAINER_CLOCK_DOMAIN,
                cameraDomain,
                ClockRelationState.CLOCK_RELATION_UNKNOWN,
                documentedBasis = "MP4 PTS preserved but frame mapping is deferred to Gate 2",
            ),
        )
        if (microphonePermission) {
            relations += ClockRelationRecord(
                PcmAudioRecorder.AUDIO_CLOCK_DOMAIN,
                "android_elapsed_realtime_nanos",
                ClockRelationState.DOCUMENTED_COMPARABLE,
                documentedBasis = "AudioTimestamp.TIMEBASE_BOOTTIME uses elapsedRealtimeNanos timebase",
            )
        }
        relations += ClockRelationRecord(
            cameraDomain,
            "android_elapsed_realtime_nanos",
            if (cameraRealtime) {
                ClockRelationState.DOCUMENTED_COMPARABLE
            } else {
                ClockRelationState.CLOCK_RELATION_UNKNOWN
            },
            documentedBasis = if (cameraRealtime) {
                "Camera timestamp source REALTIME uses elapsedRealtimeNanos timebase"
            } else {
                "Camera timestamp source UNKNOWN cannot be compared across subsystems"
            },
        )
        return domains to relations
    }

    private fun updateArtifactsForVideo(
        files: SessionFiles,
        current: List<ArtifactRecord>,
        result: VideoStopResult,
    ): List<ArtifactRecord> = current.map { artifact ->
        when (artifact.artifactId) {
            VIDEO_ARTIFACT_ID,
            CAMERA_METADATA_ARTIFACT_ID,
            -> if (result.stoppedCleanly) {
                sessionStore.finalizeArtifact(files, artifact)
            } else {
                sessionStore.markArtifactIncomplete(files, artifact, result.record.error ?: "Video stop failed")
            }
            else -> artifact
        }
    }

    private fun updateArtifactsForAudio(
        files: SessionFiles,
        current: List<ArtifactRecord>,
        result: AudioStopResult?,
    ): List<ArtifactRecord> = current.map { artifact ->
        if (artifact.artifactId !in AUDIO_ARTIFACT_IDS) return@map artifact
        if (result?.stoppedCleanly == true && result.record.framesCaptured > 0) {
            sessionStore.finalizeArtifact(files, artifact)
        } else {
            sessionStore.markArtifactIncomplete(
                files,
                artifact,
                result?.record?.error ?: "Audio unavailable or incomplete",
            )
        }
    }

    private fun updateArtifactsForSensors(
        files: SessionFiles,
        current: List<ArtifactRecord>,
        result: ImuStopResult?,
    ): List<ArtifactRecord> = current.map { artifact ->
        val sensorType = when (artifact.artifactId) {
            ACCELEROMETER_ARTIFACT_ID -> "ACCELEROMETER"
            GYROSCOPE_ARTIFACT_ID -> "GYROSCOPE"
            else -> return@map artifact
        }
        val stream = result?.streams?.firstOrNull { it.sensorType == sensorType }
        if (stream?.availability == StreamAvailability.CAPTURED && stream.sampleCount > 0) {
            sessionStore.finalizeArtifact(files, artifact)
        } else {
            sessionStore.markArtifactIncomplete(
                files,
                artifact,
                stream?.error ?: "Sensor stream unavailable or empty",
            )
        }
    }

    private fun markAllOpenArtifactsIncomplete(
        files: SessionFiles,
        current: SessionManifest,
        reason: String,
    ): List<ArtifactRecord> = current.artifacts.map { artifact ->
        if (artifact.state == ArtifactState.OPEN) {
            sessionStore.markArtifactIncomplete(files, artifact, reason)
        } else {
            artifact
        }
    }

    private fun availableSensors(): Set<Int> {
        val manager = context.getSystemService(SensorManager::class.java)
        return buildSet {
            if (manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) add(Sensor.TYPE_ACCELEROMETER)
            if (manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null) add(Sensor.TYPE_GYROSCOPE)
        }
    }

    private fun absentSensor(
        androidType: Int,
        streamId: String,
        type: String,
        unit: String,
    ) = CaptureCapabilityPolicy.missingSensor(
        androidSensorType = androidType,
        streamId = streamId,
        sensorType = type,
        unit = unit,
        clockDomainId = ImuRecorder.IMU_CLOCK_DOMAIN,
    )

    private fun dispatch(block: () -> Unit) {
        mainHandler.post(block)
    }

    private data class ArtifactBundle(
        val records: List<ArtifactRecord>,
        val videoFile: File,
        val cameraMetadataFile: File,
        val audioPcmFile: File?,
        val audioTimestampFile: File?,
        val audioConfigurationFile: File?,
        val accelerometerFile: File?,
        val gyroscopeFile: File?,
    )

    companion object {
        private const val VIDEO_ARTIFACT_ID = "artifact_video_primary_mp4"
        private const val CAMERA_METADATA_ARTIFACT_ID = "artifact_camera_capture_results"
        private const val AUDIO_ARTIFACT_ID = "artifact_audio_scientific_pcm"
        private const val AUDIO_TIMESTAMP_ARTIFACT_ID = "artifact_audio_timestamps"
        private const val AUDIO_CONFIGURATION_ARTIFACT_ID = "artifact_audio_configuration"
        private const val ACCELEROMETER_ARTIFACT_ID = "artifact_imu_accelerometer"
        private const val GYROSCOPE_ARTIFACT_ID = "artifact_imu_gyroscope"
        private val AUDIO_ARTIFACT_IDS = setOf(
            AUDIO_ARTIFACT_ID,
            AUDIO_TIMESTAMP_ARTIFACT_ID,
            AUDIO_CONFIGURATION_ARTIFACT_ID,
        )
    }
}

internal fun mergeSensorRecords(
    earlier: List<SensorStreamRecord>,
    later: List<SensorStreamRecord>,
): List<SensorStreamRecord> {
    val recordsByType = linkedMapOf<String, SensorStreamRecord>()
    earlier.forEach { record -> recordsByType[record.sensorType] = record }
    later.forEach { record -> recordsByType[record.sensorType] = record }
    return recordsByType.values.toList()
}
