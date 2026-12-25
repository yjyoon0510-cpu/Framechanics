package org.framechanics.app.production

import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.contract.CameraCapabilityRecord
import org.framechanics.app.contract.ClockDomainRecord
import org.framechanics.app.contract.ClockRelationRecord
import org.framechanics.app.contract.ClockRelationState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.gate2.Gate2IndexingResult
import org.framechanics.app.gate2.Gate2ObservationIndexer
import org.framechanics.app.gate2.association.CameraMp4Associator
import org.framechanics.app.gate2.ingest.Gate2SessionAdmission
import org.framechanics.app.gate2.ingest.Gate2SessionReader
import org.framechanics.app.gate2.media.ContainerSample
import org.framechanics.app.gate2.media.VideoSampleSource
import org.framechanics.app.gate2.media.VideoSourceResult
import org.framechanics.app.gate2.media.VideoTrackMetadata
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.framechanics.app.gate3.contract.AnonymousBodyObservationProduct
import org.framechanics.app.gate3.contract.Gate3BodyCountScope
import org.framechanics.app.gate3.contract.Gate3DerivedArtifactRef
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.contract.Gate3Performance
import org.framechanics.app.gate3.contract.Gate3SourceRef
import org.framechanics.app.gate3.contract.Gate3ValidationStatus
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProductionRawEvidenceAdapterTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `raw adapter retains indexed PTS association alternatives clocks PCM and IMU without a mapping`() {
        val session = createSession()
        val source = VideoSampleSource { _, consumer ->
            listOf(0L, 17_000L, 50_000L, 92_000L).forEachIndexed { index, pts ->
                consumer(ContainerSample(index.toLong(), pts, 10, 0, index == 0, false, false))
            }
            VideoSourceResult(VideoTrackMetadata(0, "video/avc", 640, 480, null, null, null, null, 92_000L, 30), 4)
        }
        val indexed = Gate2ObservationIndexer(Gate2DerivedStore(temporary.newFolder("derived"), { "run" }), source, associator = CameraMp4Associator()).index(session)
        assertTrue(indexed is Gate2IndexingResult.Success)
        indexed as Gate2IndexingResult.Success
        val admitted = Gate2SessionReader.admit(session)
        assertTrue(admitted is Gate2SessionAdmission.Accepted)
        val admittedSession = (admitted as Gate2SessionAdmission.Accepted).session
        val evidence = ProductionRawEvidence.fromAdmitted(admittedSession, indexed.observationIndex, indexed.observationIndexFile)

        assertEquals(4L, evidence.videoSampleCount)
        assertTrue(evidence.variableFrameIntervalsObserved)
        assertEquals(indexed.observationIndex.video!!.samplesArtifact.relativePath, evidence.videoSampleArtifactRelativePath)
        assertEquals(indexed.observationIndex.cameraMp4Association.status.name, evidence.cameraMp4AssociationStatus)
        assertEquals(indexed.observationIndex.cameraMp4Association.candidates.size, evidence.cameraMp4AssociationCandidates.size)
        assertFalse(evidence.canonicalJson().contains("\"mapping_applied\":true"))
        assertEquals("audio_clock", evidence.audioClockDomainId)
        assertEquals(8L, evidence.audioFramesCaptured)
        assertEquals(1, evidence.imuStreams.size)
        assertEquals("metre_per_second_squared", evidence.imuStreams.single().unit)
        assertTrue(evidence.clockRelations.any { setOf(it.leftClockDomainId, it.rightClockDomainId) == setOf("video_clock", "camera_clock") && !it.mappingApplied })
        assertFalse(evidence.canonicalJson().contains("ball"))

        val scoped = ProductionRawEvidence.fromAdmitted(
            admittedSession, indexed.observationIndex, indexed.observationIndexFile,
            gate3Product = candidateProduct(Gate3BodyCountScope.ADMITTED_VISUAL_HYPOTHESES_ONLY),
        )
        val scopedCount = JSONObject(scoped.canonicalJson()).getJSONObject("gate3")
        assertEquals(0, scopedCount.getInt("anonymous_body_count_minimum"))
        assertEquals(3, scopedCount.getInt("anonymous_body_count_maximum"))
        assertEquals("ADMITTED_VISUAL_HYPOTHESES_ONLY", scopedCount.getString("anonymous_body_count_scope"))
        assertEquals("NOT_IDENTIFIABLE", scopedCount.getString("anonymous_body_count_identifiability"))

        val legacy = ProductionRawEvidence.fromAdmitted(
            admittedSession, indexed.observationIndex, indexed.observationIndexFile,
            gate3Product = candidateProduct(Gate3BodyCountScope.LEGACY_UNSCOPED),
        )
        val legacyCount = JSONObject(legacy.canonicalJson()).getJSONObject("gate3")
        assertTrue(legacyCount.isNull("anonymous_body_count_minimum"))
        assertTrue(legacyCount.isNull("anonymous_body_count_maximum"))
        assertTrue(legacyCount.isNull("anonymous_body_count_identifiability"))
        assertEquals("LEGACY_UNSCOPED", legacyCount.getString("anonymous_body_count_scope"))
    }

    private fun candidateProduct(scope: Gate3BodyCountScope) = AnonymousBodyObservationProduct(
        source = Gate3SourceRef(
            sessionId = "synthetic",
            gate1ManifestSha256 = "a".repeat(64),
            gate2ObservationIndexSha256 = "b".repeat(64),
            gate2SchemaName = "synthetic",
            gate2SchemaVersion = "1.0.0",
            gate2AlgorithmId = "synthetic",
            gate2AlgorithmVersion = "1.0.0",
            gate2VideoStreamId = "video",
            gate2VideoArtifactSha256 = "c".repeat(64),
            cameraMp4AssociationStatus = "UNRESOLVED",
            cameraMp4AssociationIdentifiability = "NOT_IDENTIFIABLE",
            cameraMp4MappingApplied = false,
        ),
        configuration = Gate3AnonymousBodyAnalyzer.defaultConfiguration(),
        decodedFrames = emptyList(),
        featureObservationsArtifact = Gate3DerivedArtifactRef(
            "features", "features.jsonl", "application/x-ndjson", 0, 0,
            "d".repeat(64), emptyList(),
        ),
        tracklets = emptyList(),
        globalMotion = emptyList(),
        motionGroups = emptyList(),
        bodyHypotheses = emptyList(),
        identityLinkCandidates = emptyList(),
        globalIdentityHypotheses = emptyList(),
        identityWeightSemantics = Gate3WeightSemantics.RELATIVE_SCORE,
        bodyCountMinimum = 0,
        bodyCountMaximum = 3,
        bodyCountIdentifiability = Gate3Identifiability.NOT_IDENTIFIABLE,
        bodyCountScope = scope,
        pruningDiagnostics = emptyList(),
        diagnostics = emptyList(),
        performance = Gate3Performance(0, 0, 0, null, 0, 0),
        validationStatus = Gate3ValidationStatus.IMPLEMENTED,
    )

    private fun createSession(): File {
        val session = temporary.newFolder("raw_session")
        fun file(path: String, text: String) = session.resolve(path).also { target -> target.parentFile!!.mkdirs(); target.writeText(text) }
        val video = file("raw/video.mp4", "raw-not-decoded")
        val camera = file("metadata/camera.jsonl", (0 until 4).flatMap { index -> listOf(
            """{"record_type":"CAPTURE_STARTED","frame_number":${10 + index},"exposure_start_timestamp_nanos":${index * 33_000_000L},"clock_domain_id":"camera_clock"}""",
            """{"record_type":"TOTAL_CAPTURE_RESULT","frame_number":${10 + index},"sequence_id":1,"sensor_timestamp_nanos":${index * 33_000_000L},"clock_domain_id":"camera_clock","exposure_time_nanos":10000000,"frame_duration_nanos":33000000,"rolling_shutter_skew_nanos":12000000}""",
        ) }.joinToString("\n"))
        val pcm = session.resolve("raw/audio.pcm").also { it.writeBytes(byteArrayOf(1, 0, 2, 0, 3, 0, 4, 0)) }
        val audioTime = file("metadata/audio.jsonl", """{"audio_frame_position":0,"estimated_capture_time_nanos":100,"frame_count":8}""")
        val imu = file("raw/imu.jsonl", """{"record_type":"SENSOR_EVENT","native_timestamp_nanos":100,"clock_domain_id":"imu_clock","values":[1,2,3]}""")
        fun artifact(id: String, type: String, relative: String, value: File) = ArtifactRecord(id, type = type, relativePath = relative,
            mediaType = "application/octet-stream", format = "test", byteLength = value.length(), sha256 = IntegrityVerifier.sha256(value),
            state = ArtifactState.FINALIZED, immutable = true, createdBy = "test")
        val manifest = SessionManifest(
            sessionId = session.name, lifecycleState = SessionLifecycleState.FINALIZED, createdWallTimeEpochMillis = 1L,
            sessionTimeOrigin = "native", storageLocation = "test", deviceProvenance = DeviceProvenance("test", 1, "test", "m", "model", "d", "p", "1", 29),
            clockDomains = listOf(ClockDomainRecord("video_clock", "extractor", "MICROSECOND", "pts"), ClockDomainRecord("camera_clock", "camera", "NANOSECOND", "sensor"), ClockDomainRecord("audio_clock", "audio", "NANOSECOND", "capture"), ClockDomainRecord("imu_clock", "imu", "NANOSECOND", "event")),
            clockRelations = listOf(ClockRelationRecord("video_clock", "camera_clock", ClockRelationState.CLOCK_RELATION_UNKNOWN)),
            artifacts = listOf(artifact("video", "ENCODED_VIDEO", "raw/video.mp4", video), artifact("camera", "CAMERA_CAPTURE_METADATA", "metadata/camera.jsonl", camera), artifact("pcm", "PCM", "raw/audio.pcm", pcm), artifact("audio_time", "AUDIO_TIMESTAMPS", "metadata/audio.jsonl", audioTime), artifact("imu", "SENSOR_STREAM", "raw/imu.jsonl", imu)),
            video = VideoStreamRecord(availability = StreamAvailability.CAPTURED, artifactId = "video", metadataArtifactId = "camera", cameraId = "0", codec = "H264", cameraTimestampClockDomainId = "camera_clock", containerTimestampClockDomainId = "video_clock", capability = CameraCapabilityRecord("0", "BACK", "FULL", "REALTIME", 90)),
            audio = AudioStreamRecord(availability = StreamAvailability.CAPTURED, artifactId = "pcm", timestampArtifactId = "audio_time", configuredSampleRateHz = 8_000, channelCount = 1, timestampClockDomainId = "audio_clock", framesCaptured = 8),
            sensors = listOf(SensorStreamRecord("accelerometer", "ACCELEROMETER", StreamAvailability.CAPTURED, artifactId = "imu", unit = "metre_per_second_squared", clockDomainId = "imu_clock")),
        )
        session.resolve("manifest.json").writeText(ManifestJsonCodec.encode(manifest))
        return session
    }
}
