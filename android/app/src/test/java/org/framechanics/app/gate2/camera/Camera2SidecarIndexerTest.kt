package org.framechanics.app.gate2.camera

import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.CameraCapabilityRecord
import org.framechanics.app.contract.MissingField
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Camera2SidecarIndexerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `exposure rolling shutter geometry stabilization and explicit static absence are retained`() {
        val rows = listOf(
            """{"record_type":"CAPTURE_STARTED","frame_number":1,"exposure_start_timestamp_nanos":100,"clock_domain_id":"camera"}""",
            result(1, 100, 10, 20, 5),
            """{"record_type":"CAPTURE_STARTED","frame_number":2,"exposure_start_timestamp_nanos":120,"clock_domain_id":"camera"}""",
            result(2, 120, 12, 25, null),
        )
        val video = video(
            static = mapOf(
                "sensor_active_array_px" to "Rect(0, 0 - 100, 80)",
                "lens_intrinsic_calibration" to "[1, 2, 3, 4, 5]",
                "lens_distortion" to "[0, 0, 0, 0, 0]",
            ),
            missing = emptyList(),
        )

        val result = index(rows, video)

        assertEquals(2, result.summary.totalCaptureResultCount)
        assertEquals(10L, result.summary.exposureDurationMinNanos)
        assertEquals(12L, result.summary.exposureDurationMaxNanos)
        assertEquals(5L, result.summary.rollingShutterSkewMinNanos)
        assertEquals("[1, 2, 3, 4, 5]", result.summary.staticMetadata.reportedValues["lens_intrinsic_calibration"])
        val output = lastRun.resolve(result.summary.observationsArtifact.relativePath).readText()
        assertTrue(output.contains("\"exposure_end_timestamp_nanos\":110"))
        assertTrue(output.contains("ROLLING_SHUTTER_METADATA_UNAVAILABLE"))
        assertTrue(output.contains("\"row_time_function_applied\":false"))
        assertTrue(output.contains("\"video_stabilization_mode\":0"))
    }

    @Test
    fun `timestamp duplicate reversal frame gap failure and missing calibration remain explicit`() {
        val rows = listOf(
            result(1, 100, 10, 20, null),
            result(3, 100, 11, 21, null),
            result(4, 90, 12, 22, null),
            """{"record_type":"CAPTURE_FAILED","frame_number":5,"sequence_id":1,"reason":0,"was_image_captured":false}""",
        )
        val video = video(
            static = emptyMap(),
            missing = listOf(
                MissingField("lens_intrinsic_calibration", AbsenceReason.METADATA_NOT_REPORTED),
                MissingField("lens_distortion", AbsenceReason.METADATA_NOT_REPORTED),
            ),
        )

        val result = index(rows, video)

        assertEquals(1, result.summary.timestampDiagnostics.duplicateCount)
        assertEquals(1, result.summary.timestampDiagnostics.reversalCount)
        assertEquals(1, result.summary.frameNumberGapCount)
        assertEquals(1, result.summary.captureFailureCount)
        assertTrue(result.summary.staticMetadata.missingEvidence.any { it.field.endsWith("lens_intrinsic_calibration") })
        assertTrue(result.summary.staticMetadata.missingEvidence.any { it.field.endsWith("lens_distortion") })
        assertTrue(result.diagnostics.any { it.code == "CAMERA_TIMESTAMP_REVERSAL" })
    }

    private lateinit var lastRun: java.io.File

    private fun index(rows: List<String>, video: VideoStreamRecord): CameraSidecarIndexingResult {
        val sourceRoot = temporary.newFolder("source_${System.nanoTime()}")
        val source = sourceRoot.resolve("camera.jsonl").also { it.writeText(rows.joinToString("\n", postfix = "\n")) }
        val store = Gate2DerivedStore(temporary.newFolder("derived_${System.nanoTime()}"), { "run" })
        val run = store.createRun(sourceRoot, sourceRoot.name)
        lastRun = run.runDirectory
        val writer = store.openJsonLines(run, "camera.jsonl", "camera_derived", listOf("camera_raw"))
        return Camera2SidecarIndexer().index(source, "camera_raw", video, writer)
    }

    private fun video(static: Map<String, String>, missing: List<MissingField>) = VideoStreamRecord(
        cameraTimestampClockDomainId = "camera",
        capability = CameraCapabilityRecord(
            "0", "BACK", "FULL", "REALTIME", 90, static, missing,
        ),
    )

    private fun result(frame: Long, timestamp: Long, exposure: Long, duration: Long, skew: Long?): String =
        """{"record_type":"TOTAL_CAPTURE_RESULT","frame_number":$frame,"sequence_id":1,"sensor_timestamp_nanos":$timestamp,"clock_domain_id":"camera","exposure_time_nanos":$exposure,"frame_duration_nanos":$duration,"rolling_shutter_skew_nanos":${skew ?: "null"},"lens_focal_length_mm":4.3,"crop_region_px":{"left":0,"top":0,"right":100,"bottom":80},"video_stabilization_mode":0,"optical_stabilization_mode":0}"""
}
