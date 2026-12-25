package org.framechanics.app.gate2.contract

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ObservationIndexJsonCodecTest {
    @Test
    fun `round trip preserves provenance absence clock relations and multiple candidates`() {
        val value = sampleIndex()

        val decoded = ObservationIndexJsonCodec.decode(ObservationIndexJsonCodec.encode(value))

        assertEquals(value, decoded)
        assertEquals(2, decoded.cameraMp4Association.candidates.size)
        assertEquals(AssociationStatus.ASSOCIATION_AMBIGUOUS, decoded.cameraMp4Association.status)
        assertEquals(MissingEvidenceReason.METADATA_NOT_REPORTED, decoded.missingEvidence.single().reason)
        assertFalse(decoded.clockRelations.single().mappingApplied)
        assertNull(decoded.clockRelations.single().measuredOffsetNanos)
        assertEquals("abc", decoded.sourceSession.manifestSha256)
    }

    @Test
    fun `compatible minor reader ignores unknown fields`() {
        val root = JSONObject(ObservationIndexJsonCodec.encode(sampleIndex()))
            .put("schema_version", "1.7.4")
            .put("future_optional_field", JSONObject().put("anything", true))

        assertEquals("1.7.4", ObservationIndexJsonCodec.decode(root.toString()).schemaVersion)
    }

    @Test
    fun `incompatible major version is rejected`() {
        val root = JSONObject(ObservationIndexJsonCodec.encode(sampleIndex()))
            .put("schema_version", "2.0.0")

        assertThrows(UnsupportedObservationIndexVersionException::class.java) {
            ObservationIndexJsonCodec.decode(root.toString())
        }
    }

    private fun sampleIndex(): ObservationIndex {
        val artifact = DerivedArtifactRef(
            "derived", "samples.jsonl", "application/x-ndjson", 2, 100, "def", listOf("raw"),
        )
        val sequence = SequenceDiagnostics(
            observationCount = 2,
            firstTimestamp = 10,
            lastTimestamp = 20,
            positiveIntervalCount = 1,
            minimumPositiveInterval = 10,
            maximumPositiveInterval = 10,
        )
        val candidates = listOf(0, 1).map { offset ->
            AssociationCandidate(
                candidateId = "candidate_$offset",
                cameraStartOrdinal = 0,
                videoStartOrdinal = offset,
                matchedObservationCount = 2,
                ordinalOffset = offset,
                relativeScore = 1.0,
                intervalResidualRmsUs = 0.0,
                intervalResidualMedianAbsUs = 0.0,
                unmatchedCameraOrdinals = emptyList(),
                unmatchedVideoOrdinals = listOf(offset),
                evidence = listOf("relative cadence"),
            )
        }
        return ObservationIndex(
            sourceSession = SourceSessionProvenance(
                "session_test", "session_test", "org.framechanics.recording_session", "1.0.0",
                "abc", "maker", "model", 29, "0.1",
            ),
            integrity = IntegrityEvidence(
                Gate2IntegrityStatus.VERIFIED,
                true,
                listOf(IntegrityArtifactEvidence("raw", "raw/video.mp4", 1, 1, "a", "a", "VERIFIED")),
            ),
            video = VideoTrackIndex(
                "video", 0, "video/avc", "video_clock", "H264", 10, 10, 10, 10, 10, null,
                2, 10, 20, 1, sequence, false, artifact, emptyList(), emptyList(),
            ),
            camera = CameraIndexSummary(
                "camera", 2, 2, 0, sequence, 0, 1, 2, 3, 4, null, null, artifact,
                CameraStaticMetadata("0", "BACK", "FULL", "REALTIME", 90, emptyMap(), emptyList()),
                emptyList(),
            ),
            audio = AudioTimingIndexSummary(
                "audio", "audio_clock", 48_000, 1, 10, 2, 2, 0, sequence, sequence, artifact,
                emptyList(),
            ),
            sensors = listOf(
                SensorIndexSummary(
                    "imu", "GYROSCOPE", "imu_clock", "RADIAN_PER_SECOND", "DEVICE", 2, 0,
                    sequence, artifact, mapOf("name" to "sensor"), emptyList(),
                ),
            ),
            clockDomains = listOf(ClockDomainEvidence("camera", "sensor", "NANOSECOND", "start", "BOOTTIME", "UNKNOWN")),
            clockRelations = listOf(
                ClockRelationEvidence(
                    "camera", "video", ClockRelationEvidenceState.UNKNOWN_RELATION,
                    listOf("unmeasured"), mappingApplied = false,
                ),
            ),
            cameraMp4Association = CameraMp4Association(
                AssociationStatus.ASSOCIATION_AMBIGUOUS,
                AssociationIdentifiability.NOT_IDENTIFIABLE,
                candidates = candidates,
                unmatchedCameraOrdinals = emptyList(),
                unmatchedVideoOrdinals = emptyList(),
                evidence = listOf("ambiguous"),
                missingEvidenceRequirements = listOf("marker"),
            ),
            diagnostics = listOf(Gate2Diagnostic("UNKNOWN_CLOCK_RELATION", DiagnosticSeverity.WARNING, "unknown")),
            missingEvidence = listOf(
                MissingEvidence("camera.intrinsics", MissingEvidenceReason.METADATA_NOT_REPORTED),
            ),
        )
    }
}
