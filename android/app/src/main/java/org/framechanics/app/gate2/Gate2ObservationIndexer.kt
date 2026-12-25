package org.framechanics.app.gate2

import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.gate2.association.CameraMp4AssociationInput
import org.framechanics.app.gate2.association.CameraMp4Associator
import org.framechanics.app.gate2.audio.AudioTimingSidecarIndexer
import org.framechanics.app.gate2.camera.Camera2SidecarIndexer
import org.framechanics.app.gate2.contract.AssociationStatus
import org.framechanics.app.gate2.contract.AudioTimingIndexSummary
import org.framechanics.app.gate2.contract.DiagnosticSeverity
import org.framechanics.app.gate2.contract.Gate2Diagnostic
import org.framechanics.app.gate2.contract.MissingEvidence
import org.framechanics.app.gate2.contract.MissingEvidenceReason
import org.framechanics.app.gate2.contract.ObservationIndex
import org.framechanics.app.gate2.contract.SensorIndexSummary
import org.framechanics.app.gate2.contract.SourceSessionProvenance
import org.framechanics.app.gate2.ingest.Gate2SessionAdmission
import org.framechanics.app.gate2.ingest.Gate2SessionReader
import org.framechanics.app.gate2.ingest.SessionAdmissionFailure
import org.framechanics.app.gate2.media.StrategicDecodeValidator
import org.framechanics.app.gate2.media.VideoSampleIndexer
import org.framechanics.app.gate2.media.VideoSampleSource
import org.framechanics.app.gate2.media.VideoSourceException
import org.framechanics.app.gate2.sensor.ImuSidecarIndexer
import org.framechanics.app.gate2.storage.Gate2DerivedRun
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.framechanics.app.gate2.time.ClockEvidenceGraphBuilder
import java.io.File

enum class Gate2IndexingFailureCode {
    SESSION_REJECTED,
    DERIVED_STORAGE_FAILED,
    MP4_INDEXING_FAILED,
    CAMERA_INDEXING_FAILED,
    AUDIO_INDEXING_FAILED,
    IMU_INDEXING_FAILED,
    OBSERVATION_INDEX_WRITE_FAILED,
}

data class Gate2IndexingFailure(
    val code: Gate2IndexingFailureCode,
    val message: String,
    val admissionFailure: SessionAdmissionFailure? = null,
    val derivedRunDirectory: File? = null,
)

sealed class Gate2IndexingResult {
    data class Success(
        val run: Gate2DerivedRun,
        val observationIndexFile: File,
        val observationIndex: ObservationIndex,
    ) : Gate2IndexingResult()

    data class Failure(val failure: Gate2IndexingFailure) : Gate2IndexingResult()
}

class Gate2ObservationIndexer(
    private val derivedStore: Gate2DerivedStore,
    sampleSource: VideoSampleSource,
    decodeValidator: StrategicDecodeValidator? = null,
    private val associator: CameraMp4Associator = CameraMp4Associator(),
) {
    private val videoIndexer = VideoSampleIndexer(sampleSource, decodeValidator)
    private val cameraIndexer = Camera2SidecarIndexer()
    private val audioIndexer = AudioTimingSidecarIndexer()
    private val imuIndexer = ImuSidecarIndexer()

    fun index(sessionDirectory: File): Gate2IndexingResult {
        val admitted = when (val admission = Gate2SessionReader.admit(sessionDirectory)) {
            is Gate2SessionAdmission.Accepted -> admission.session
            is Gate2SessionAdmission.Rejected -> return Gate2IndexingResult.Failure(
                Gate2IndexingFailure(
                    Gate2IndexingFailureCode.SESSION_REJECTED,
                    admission.failure.message,
                    admissionFailure = admission.failure,
                ),
            )
        }
        val run = try {
            derivedStore.createRun(sessionDirectory, admitted.manifest.sessionId)
        } catch (error: Throwable) {
            return failure(
                Gate2IndexingFailureCode.DERIVED_STORAGE_FAILED,
                error,
            )
        }
        val manifest = admitted.manifest
        val diagnostics = mutableListOf<Gate2Diagnostic>()

        val videoArtifactId = requireNotNull(manifest.video.artifactId)
        val videoFile = admitted.artifactFile(videoArtifactId)
        val videoResult = try {
            val writer = derivedStore.openJsonLines(
                run,
                "video_samples.jsonl",
                "derived_gate2_video_samples",
                listOf(videoArtifactId),
            )
            videoIndexer.index(
                file = videoFile,
                streamId = manifest.video.streamId,
                codecDescription = manifest.video.codec,
                containerClockDomainId = requireNotNull(manifest.video.containerTimestampClockDomainId),
                writer = writer,
            )
        } catch (error: VideoSourceException) {
            return failure(Gate2IndexingFailureCode.MP4_INDEXING_FAILED, error, run.runDirectory)
        } catch (error: Throwable) {
            return failure(Gate2IndexingFailureCode.MP4_INDEXING_FAILED, error, run.runDirectory)
        }
        val videoDiagnostics = videoResult.index.presentationDiagnostics
        if (videoDiagnostics.reversalCount > 0) diagnostics += Gate2Diagnostic(
            "MP4_SAMPLE_TIMESTAMP_REVERSAL",
            DiagnosticSeverity.ERROR,
            "MP4 samples contain ${videoDiagnostics.reversalCount} presentation-time reversals",
            videoArtifactId,
        )
        if (videoDiagnostics.duplicateCount > 0) diagnostics += Gate2Diagnostic(
            "MP4_SAMPLE_TIMESTAMP_DUPLICATE",
            DiagnosticSeverity.WARNING,
            "MP4 samples contain ${videoDiagnostics.duplicateCount} duplicate presentation times",
            videoArtifactId,
        )
        if (videoDiagnostics.largeGapCount > 0) diagnostics += Gate2Diagnostic(
            "MP4_SAMPLE_GAP",
            DiagnosticSeverity.WARNING,
            "MP4 samples contain ${videoDiagnostics.largeGapCount} gaps over " +
                "${videoDiagnostics.largeGapThreshold} microseconds",
            videoArtifactId,
        )

        val cameraArtifactId = requireNotNull(manifest.video.metadataArtifactId)
        val cameraResult = try {
            val writer = derivedStore.openJsonLines(
                run,
                "camera_observations.jsonl",
                "derived_gate2_camera_observations",
                listOf(cameraArtifactId),
            )
            cameraIndexer.index(
                admitted.artifactFile(cameraArtifactId),
                cameraArtifactId,
                manifest.video,
                writer,
            )
        } catch (error: Throwable) {
            return failure(Gate2IndexingFailureCode.CAMERA_INDEXING_FAILED, error, run.runDirectory)
        }
        diagnostics += cameraResult.diagnostics

        val association = associator.associate(
            CameraMp4AssociationInput(
                cameraSensorTimestampsNanos = cameraResult.sensorTimestampsNanos,
                cameraFrameNumbers = cameraResult.frameNumbers,
                videoPresentationTimesUs = videoResult.presentationTimesUs,
                cameraTotalResultCount = cameraResult.summary.totalCaptureResultCount.toInt(),
            ),
        )
        if (association.status != AssociationStatus.UNIQUE_CANDIDATE) {
            diagnostics += Gate2Diagnostic(
                "CAMERA2_MP4_ASSOCIATION_${association.status.name}",
                DiagnosticSeverity.WARNING,
                "Camera2-to-MP4 correspondence remains ${association.status}; no mapping was applied",
            )
        }

        val audioResult = try {
            indexAudio(admitted, run)
        } catch (error: Throwable) {
            return failure(Gate2IndexingFailureCode.AUDIO_INDEXING_FAILED, error, run.runDirectory)
        }
        diagnostics += audioResult.second

        val sensorSummaries = mutableListOf<SensorIndexSummary>()
        try {
            manifest.sensors.forEach { sensor ->
                val (summary, sensorDiagnostics) = indexSensor(admitted, run, sensor)
                sensorSummaries += summary
                diagnostics += sensorDiagnostics
            }
        } catch (error: Throwable) {
            return failure(Gate2IndexingFailureCode.IMU_INDEXING_FAILED, error, run.runDirectory)
        }

        val clockGraph = ClockEvidenceGraphBuilder.build(manifest, association)
        val missing = buildList {
            addAll(videoResult.index.missingEvidence)
            addAll(cameraResult.summary.staticMetadata.missingEvidence)
            addAll(cameraResult.summary.missingEvidence)
            addAll(audioResult.first?.missingEvidence.orEmpty())
            sensorSummaries.forEach { addAll(it.missingEvidence) }
        }
        val source = SourceSessionProvenance(
            sessionId = manifest.sessionId,
            sourceDirectoryName = sessionDirectory.name,
            manifestSchemaName = manifest.schemaName,
            manifestSchemaVersion = manifest.schemaVersion,
            manifestSha256 = admitted.manifestSha256,
            deviceManufacturer = manifest.deviceProvenance.manufacturer,
            deviceModel = manifest.deviceProvenance.model,
            deviceSdkInt = manifest.deviceProvenance.sdkInt,
            captureAppVersion = manifest.deviceProvenance.appVersionName,
        )
        val observationIndex = ObservationIndex(
            sourceSession = source,
            integrity = admitted.integrity,
            video = videoResult.index,
            camera = cameraResult.summary,
            audio = audioResult.first,
            sensors = sensorSummaries,
            clockDomains = clockGraph.domains,
            clockRelations = clockGraph.relations,
            cameraMp4Association = association,
            diagnostics = diagnostics,
            missingEvidence = missing.distinctBy { Triple(it.field, it.reason, it.detail) },
        )
        val indexFile = try {
            derivedStore.writeObservationIndex(run, observationIndex)
        } catch (error: Throwable) {
            return failure(Gate2IndexingFailureCode.OBSERVATION_INDEX_WRITE_FAILED, error, run.runDirectory)
        }
        return Gate2IndexingResult.Success(run, indexFile, observationIndex)
    }

    private fun indexAudio(
        admitted: org.framechanics.app.gate2.ingest.AdmittedGate1Session,
        run: Gate2DerivedRun,
    ): Pair<AudioTimingIndexSummary?, List<Gate2Diagnostic>> {
        val audio = admitted.manifest.audio
        val timestampArtifactId = audio.timestampArtifactId
        if (timestampArtifactId == null) {
            return AudioTimingIndexSummary(
                streamId = audio.streamId,
                clockDomainId = audio.timestampClockDomainId,
                sampleRateHz = audio.configuredSampleRateHz,
                channelCount = audio.channelCount,
                framesCaptured = audio.framesCaptured,
                timingRecordCount = 0,
                successfulTimestampCount = 0,
                missingTimestampCount = 0,
                captureTimestampDiagnostics = org.framechanics.app.gate2.contract.SequenceDiagnostics(),
                audioFramePositionDiagnostics = org.framechanics.app.gate2.contract.SequenceDiagnostics(),
                observationsArtifact = null,
                missingEvidence = listOf(
                    MissingEvidence(
                        "audio_timing.sidecar",
                        audio.missingFields.firstOrNull()?.reason.toGate2Reason(),
                        audio.missingFields.firstOrNull()?.detail ?: "Audio timing sidecar is absent",
                    ),
                ),
            ) to emptyList()
        }
        val writer = derivedStore.openJsonLines(
            run,
            "audio_timing_observations.jsonl",
            "derived_gate2_audio_timing_observations",
            listOf(timestampArtifactId),
        )
        val result = audioIndexer.index(
            admitted.artifactFile(timestampArtifactId),
            timestampArtifactId,
            audio,
            writer,
        )
        return result.summary to result.diagnostics
    }

    private fun indexSensor(
        admitted: org.framechanics.app.gate2.ingest.AdmittedGate1Session,
        run: Gate2DerivedRun,
        sensor: SensorStreamRecord,
    ): Pair<SensorIndexSummary, List<Gate2Diagnostic>> {
        val artifactId = sensor.artifactId
        if (sensor.availability == StreamAvailability.ABSENT || artifactId == null) {
            return SensorIndexSummary(
                streamId = sensor.streamId,
                sensorType = sensor.sensorType,
                clockDomainId = sensor.clockDomainId,
                unit = sensor.unit,
                coordinateFrame = sensor.coordinateFrame,
                eventCount = 0,
                nonFiniteValueCount = 0,
                timestampDiagnostics = org.framechanics.app.gate2.contract.SequenceDiagnostics(),
                observationsArtifact = null,
                sensorConfiguration = emptyMap(),
                missingEvidence = listOf(
                    MissingEvidence(
                        "${sensor.streamId}.artifact",
                        sensor.absence?.reason.toGate2Reason(),
                        sensor.absence?.detail ?: "Sensor artifact is absent",
                    ),
                ),
            ) to emptyList()
        }
        val writer = derivedStore.openJsonLines(
            run,
            "${sensor.streamId}_observations.jsonl",
            "derived_gate2_${sensor.streamId}_observations",
            listOf(artifactId),
        )
        val result = imuIndexer.index(
            admitted.artifactFile(artifactId),
            artifactId,
            sensor,
            admitted.manifest.deviceProvenance.sdkInt,
            writer,
        )
        return result.summary to result.diagnostics
    }

    private fun AbsenceReason?.toGate2Reason(): MissingEvidenceReason = when (this) {
        AbsenceReason.API_UNAVAILABLE -> MissingEvidenceReason.API_UNAVAILABLE
        AbsenceReason.NOT_RECORDED,
        AbsenceReason.PERMISSION_DENIED,
        AbsenceReason.SENSOR_ABSENT,
        -> MissingEvidenceReason.NOT_RECORDED
        AbsenceReason.CORRUPT -> MissingEvidenceReason.CORRUPT
        AbsenceReason.METADATA_NOT_REPORTED,
        AbsenceReason.TIMESTAMP_NOT_AVAILABLE,
        -> MissingEvidenceReason.METADATA_NOT_REPORTED
        else -> MissingEvidenceReason.UNKNOWN
    }

    private fun failure(
        code: Gate2IndexingFailureCode,
        error: Throwable,
        runDirectory: File? = null,
    ) = Gate2IndexingResult.Failure(
        Gate2IndexingFailure(
            code = code,
            message = error.message ?: error.javaClass.simpleName,
            derivedRunDirectory = runDirectory,
        ),
    )
}
