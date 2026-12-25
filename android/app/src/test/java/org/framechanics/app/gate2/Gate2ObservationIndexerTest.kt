package org.framechanics.app.gate2

import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.contract.CameraCapabilityRecord
import org.framechanics.app.contract.ClockDomainRecord
import org.framechanics.app.contract.ClockRelationRecord
import org.framechanics.app.contract.ClockRelationState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.MissingField
import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.gate2.contract.AssociationStatus
import org.framechanics.app.gate2.contract.ClockRelationEvidenceState
import org.framechanics.app.gate2.contract.ObservationIndexJsonCodec
import org.framechanics.app.gate2.media.ContainerSample
import org.framechanics.app.gate2.media.VideoSampleSource
import org.framechanics.app.gate2.media.VideoSourceResult
import org.framechanics.app.gate2.media.VideoTrackMetadata
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.framechanics.app.storage.IntegrityVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Gate2ObservationIndexerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `end to end index is derived read-only provenance complete and unsynchronized`() {
        val session = createSession()
        val rawHashesBefore = session.walkTopDown().filter(File::isFile)
            .associate { it.relativeTo(session).path to IntegrityVerifier.sha256(it) }
        val derivedRoot = temporary.newFolder("derived")
        val result = index(session, derivedRoot)

        assertTrue(result is Gate2IndexingResult.Success)
        val success = result as Gate2IndexingResult.Success
        assertTrue(success.observationIndexFile.isFile)
        assertFalse(success.run.runDirectory.canonicalPath.startsWith(session.canonicalPath))
        assertEquals(AssociationStatus.ASSOCIATION_AMBIGUOUS, success.observationIndex.cameraMp4Association.status)
        assertTrue(success.observationIndex.missingEvidence.any { it.field.contains("lens_intrinsic_calibration") })
        assertEquals(8, success.observationIndex.video!!.sampleCount)
        assertEquals(8, success.observationIndex.camera!!.totalCaptureResultCount)
        assertEquals(1, success.observationIndex.sensors.single().eventCount)
        assertEquals(1, success.observationIndex.audio!!.successfulTimestampCount)
        val videoCamera = success.observationIndex.clockRelations.single {
            setOf(it.leftClockDomainId, it.rightClockDomainId) == setOf("video_clock", "camera_clock")
        }
        assertEquals(ClockRelationEvidenceState.INFERRED_CANDIDATE, videoCamera.state)
        assertFalse(videoCamera.mappingApplied)
        val decoded = ObservationIndexJsonCodec.decode(success.observationIndexFile.readText())
        assertEquals(success.observationIndex, decoded)
        val rawHashesAfter = session.walkTopDown().filter(File::isFile)
            .associate { it.relativeTo(session).path to IntegrityVerifier.sha256(it) }
        assertEquals(rawHashesBefore, rawHashesAfter)
    }

    @Test
    fun `absent optional sensor with a stale artifact binding is retained as missing evidence`() {
        val result = index(createSession(includeImu = false, staleAbsentSensorArtifactId = true), temporary.newFolder("derived_absent"))

        assertTrue(result is Gate2IndexingResult.Success)
        val sensor = (result as Gate2IndexingResult.Success).observationIndex.sensors.single()
        assertEquals(0, sensor.eventCount)
        assertEquals(null, sensor.observationsArtifact)
        assertTrue(sensor.missingEvidence.any { it.field == "imu_gyroscope.artifact" })
    }

    private fun index(session: File, derivedRoot: File): Gate2IndexingResult {
        val source = VideoSampleSource { _, consumer ->
            repeat(8) { index ->
                consumer(ContainerSample(index.toLong(), index * 33_333L, 10, 0, index == 0, false, false))
            }
            VideoSourceResult(
                VideoTrackMetadata(0, "video/avc", 1920, 1080, null, null, null, null, 266_664, 30),
                8,
            )
        }
        val indexer = Gate2ObservationIndexer(
            Gate2DerivedStore(derivedRoot, { "run_test" }),
            source,
        )
        return indexer.index(session)
    }

    private fun createSession(
        includeImu: Boolean = true,
        staleAbsentSensorArtifactId: Boolean = false,
    ): File {
        val session = temporary.newFolder("session_pipeline")
        val video = session.resolve("raw/video.mp4").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeBytes(byteArrayOf(1, 2, 3))
        }
        val camera = session.resolve("metadata/camera.jsonl").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeText(
                (0 until 8).flatMap { index ->
                    val timestamp = index * 33_333_000L
                    listOf(
                        """{"record_type":"CAPTURE_STARTED","frame_number":${100 + index},"exposure_start_timestamp_nanos":$timestamp,"clock_domain_id":"camera_clock"}""",
                        """{"record_type":"TOTAL_CAPTURE_RESULT","frame_number":${100 + index},"sequence_id":1,"sensor_timestamp_nanos":$timestamp,"clock_domain_id":"camera_clock","exposure_time_nanos":10000000,"frame_duration_nanos":33333000,"rolling_shutter_skew_nanos":20000000,"lens_focal_length_mm":4.3,"crop_region_px":{"left":0,"top":0,"right":1920,"bottom":1080},"video_stabilization_mode":0,"optical_stabilization_mode":0}""",
                    )
                }.joinToString("\n", postfix = "\n"),
            )
        }
        val audio = session.resolve("metadata/audio.jsonl").also {
            it.writeText(
                """{"record_type":"AUDIO_READ_TIMESTAMP","first_written_frame_position":0,"frame_count":10,"read_completion_elapsed_realtime_nanos":101,"audio_timestamp_status":0,"audio_timestamp_timebase":"TIMEBASE_BOOTTIME","audio_frame_position":0,"estimated_capture_time_nanos":100}
""",
            )
        }
        val imu = if (includeImu) session.resolve("raw/imu.jsonl").also {
            it.writeText(
                """{"record_type":"SENSOR_STREAM_HEADER","sensor_name":"test","unit":"RADIAN_PER_SECOND","coordinate_frame":"ANDROID_DEVICE_SENSOR_AXES","clock_domain_id":"imu_clock","reported_min_delay_us":2000}
{"record_type":"SENSOR_EVENT","native_timestamp_nanos":100,"clock_domain_id":"imu_clock","accuracy":3,"values":[1,2,3],"first_event_after_discontinuity":null}
""",
            )
        } else null
        val artifacts = buildList {
            add(artifact("video", "ENCODED_VIDEO", "raw/video.mp4", video))
            add(artifact("camera", "CAMERA_CAPTURE_METADATA", "metadata/camera.jsonl", camera))
            add(artifact("audio_time", "AUDIO_TIMESTAMPS", "metadata/audio.jsonl", audio))
            if (imu != null) add(artifact("imu", "SENSOR_STREAM", "raw/imu.jsonl", imu))
        }
        val manifest = SessionManifest(
            sessionId = session.name,
            lifecycleState = SessionLifecycleState.FINALIZED,
            createdWallTimeEpochMillis = 1,
            sessionTimeOrigin = "native domains",
            storageLocation = "test",
            deviceProvenance = DeviceProvenance("test", 1, "test", "maker", "model", "d", "p", "10", 29),
            clockDomains = listOf(
                ClockDomainRecord("camera_clock", "Camera2", "NANOSECOND", "first-row exposure", underlyingTimebase = "BOOTTIME"),
                ClockDomainRecord("video_clock", "MediaExtractor", "MICROSECOND", "presentation time"),
                ClockDomainRecord("imu_clock", "SensorEvent", "NANOSECOND", "event", underlyingTimebase = "BOOTTIME"),
                ClockDomainRecord("audio_clock", "AudioTimestamp", "NANOSECOND", "capture estimate", underlyingTimebase = "BOOTTIME"),
            ),
            clockRelations = listOf(
                ClockRelationRecord("video_clock", "camera_clock", ClockRelationState.CLOCK_RELATION_UNKNOWN),
                ClockRelationRecord("imu_clock", "camera_clock", ClockRelationState.DOCUMENTED_COMPARABLE),
            ),
            artifacts = artifacts,
            video = VideoStreamRecord(
                availability = StreamAvailability.CAPTURED,
                artifactId = "video",
                metadataArtifactId = "camera",
                codec = "H264",
                cameraTimestampClockDomainId = "camera_clock",
                containerTimestampClockDomainId = "video_clock",
                capability = CameraCapabilityRecord(
                    "0", "BACK", "FULL", "REALTIME", 90,
                    missingFields = listOf(
                        MissingField("lens_intrinsic_calibration", AbsenceReason.METADATA_NOT_REPORTED),
                        MissingField("lens_distortion", AbsenceReason.METADATA_NOT_REPORTED),
                    ),
                ),
            ),
            audio = AudioStreamRecord(
                availability = StreamAvailability.CAPTURED,
                timestampArtifactId = "audio_time",
                configuredSampleRateHz = 48_000,
                channelCount = 1,
                timestampClockDomainId = "audio_clock",
                framesCaptured = 10,
            ),
            sensors = if (includeImu) {
                listOf(
                    SensorStreamRecord(
                        "imu_gyroscope", "GYROSCOPE", StreamAvailability.CAPTURED,
                        artifactId = "imu", unit = "RADIAN_PER_SECOND", clockDomainId = "imu_clock",
                    ),
                )
            } else {
                listOf(
                    SensorStreamRecord(
                        "imu_gyroscope", "GYROSCOPE", StreamAvailability.ABSENT,
                        artifactId = if (staleAbsentSensorArtifactId) "imu" else null,
                        unit = "RADIAN_PER_SECOND",
                        clockDomainId = "imu_clock",
                        absence = MissingField("sensor_stream", AbsenceReason.SENSOR_ABSENT, "No gyroscope"),
                    ),
                )
            },
        )
        session.resolve("manifest.json").writeText(ManifestJsonCodec.encode(manifest))
        return session
    }

    private fun artifact(id: String, type: String, path: String, file: File) = ArtifactRecord(
        artifactId = id,
        type = type,
        relativePath = path,
        mediaType = "application/octet-stream",
        format = "test",
        byteLength = file.length(),
        sha256 = IntegrityVerifier.sha256(file),
        state = ArtifactState.FINALIZED,
        immutable = true,
        createdBy = "test",
    )
}
