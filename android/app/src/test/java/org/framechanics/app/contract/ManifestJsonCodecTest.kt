package org.framechanics.app.contract

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ManifestJsonCodecTest {
    @Test
    fun `round trip preserves evidence, absence, and independent clocks`() {
        val manifest = sampleManifest()

        val decoded = ManifestJsonCodec.decode(ManifestJsonCodec.encode(manifest))

        assertEquals(manifest, decoded)
        assertEquals(AbsenceReason.PERMISSION_DENIED, decoded.audio.missingFields.single().reason)
        assertEquals(ClockRelationState.CLOCK_RELATION_UNKNOWN, decoded.clockRelations.single().state)
        assertFalse(decoded.clockRelations.single().mappingApplied)
        assertNull(decoded.clockRelations.single().measuredOffsetNanos)
    }

    @Test
    fun `compatible reader ignores unknown fields`() {
        val json = JSONObject(ManifestJsonCodec.encode(sampleManifest()))
            .put("future_optional_field", "ignored")
            .toString()

        assertEquals("session_test", ManifestJsonCodec.decode(json).sessionId)
    }

    @Test
    fun `pre P6 manifest defaults provenance to Camera2 capture`() {
        val root = JSONObject(ManifestJsonCodec.encode(sampleManifest()))
        root.remove("media_provenance")
        root.put("schema_version", "1.0.0")
        val json = root.toString()

        assertEquals(SessionMediaProvenance.CAMERA2_CAPTURE, ManifestJsonCodec.decode(json).mediaProvenance)
    }

    @Test
    fun `incompatible schema major is rejected`() {
        val json = JSONObject(ManifestJsonCodec.encode(sampleManifest()))
            .put("schema_version", "2.0.0")
            .toString()

        assertThrows(UnsupportedSchemaVersionException::class.java) {
            ManifestJsonCodec.decode(json)
        }
    }

    private fun sampleManifest() = SessionManifest(
        sessionId = "session_test",
        lifecycleState = SessionLifecycleState.RECORDING,
        createdWallTimeEpochMillis = 1234L,
        sessionTimeOrigin = "Native domains retained",
        storageLocation = "test",
        deviceProvenance = DeviceProvenance(
            "0.1", 1L, "debug", "maker", "model", "device", "product", "15", 35,
        ),
        clockDomains = listOf(
            ClockDomainRecord(
                "camera", "SENSOR_TIMESTAMP", "NANOSECOND", "exposure start",
                monotonic = true,
            ),
            ClockDomainRecord(
                "audio", "AudioTimestamp", "NANOSECOND", "frame capture estimate",
                monotonic = true,
            ),
        ),
        clockRelations = listOf(
            ClockRelationRecord(
                "camera", "audio", ClockRelationState.CLOCK_RELATION_UNKNOWN,
            ),
        ),
        artifacts = listOf(
            ArtifactRecord(
                artifactId = "video",
                type = "ENCODED_VIDEO",
                relativePath = "raw/video.mp4",
                mediaType = "video/mp4",
                format = "MP4_H264",
                createdBy = "test",
            ),
        ),
        audio = AudioStreamRecord(
            availability = StreamAvailability.ABSENT,
            missingFields = listOf(
                MissingField("microphone_permission", AbsenceReason.PERMISSION_DENIED),
            ),
        ),
        sensors = listOf(
            SensorStreamRecord(
                streamId = "imu_accelerometer",
                sensorType = "ACCELEROMETER",
                availability = StreamAvailability.CAPTURED,
                unit = "METRE_PER_SECOND_SQUARED",
                clockDomainId = "imu",
                sampleCount = 3,
                observedSampleRateHz = 99.5,
            ),
        ),
    )
}
