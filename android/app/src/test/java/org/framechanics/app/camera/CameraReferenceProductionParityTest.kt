package org.framechanics.app.camera

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraReferenceProductionParityTest {
    @Test fun `independent analytic projection rolling shutter and exposure fixtures agree with production`() {
        val data = JSONObject(referenceFile().readText())
        val projections = data.getJSONArray("projection_cases")
        for (index in 0 until projections.length()) {
            val case = projections.getJSONObject(index)
            val state = state(case.getJSONArray("camera_velocity").vector3(), case.getJSONArray("angular_velocity").vector3())
            val result = CameraProjector.project(case.getJSONArray("world_point").vector3(), case.getDouble("time_seconds"), state, intrinsics(), digital())
            val expected = case.getJSONArray("expected_pixel")
            val output = requireNotNull(result.outputPixel)
            assertEquals(expected.getDouble(0), output.x, 1e-10)
            assertEquals(expected.getDouble(1), output.y, 1e-10)
        }
        val rolling = data.getJSONObject("rolling_shutter_case")
        val timing = CaptureTimingEvidence(0, rolling.getLong("exposure_start_us"), rolling.getLong("exposure_duration_us"), rolling.getLong("rolling_shutter_skew_us"), rolling.getInt("active_rows"), CaptureTimestampSemantics.FIRST_ACTIVE_ROW_EXPOSURE_START, "camera", listOf("timing"))
        val interval = requireNotNull(timing.rowExposureIntervalSeconds(rolling.getDouble("row")))
        assertEquals(rolling.getJSONArray("expected_interval_seconds").getDouble(0), interval.start, 1e-12)
        assertEquals(rolling.getJSONArray("expected_interval_seconds").getDouble(1), interval.endInclusive, 1e-12)
    }

    private fun state(velocity: Vector3, angular: Vector3) = ContinuousCameraState("wide", "config", 0.0, Vector3(0.0, 0.0, 0.0), Matrix3.IDENTITY, velocity, angular, false)
    private fun intrinsics() = CameraIntrinsicsHypothesis("wide", "config", 640, 480, 500.0, 500.0, 320.0, 240.0, LensDistortion(0.0, 0.0, 0.0, 0.0), CalibrationKnowledge.CALIBRATED, CalibrationKnowledge.CALIBRATED, listOf("calibration"))
    private fun digital() = DigitalImageTransform(0.0, 0.0, 640.0, 480.0, 640, 480, 0, StabilizationKnowledge.KNOWN_NONE)
    private fun referenceFile() = listOf(File("testdata/camera/reference_cases_v1.json"), File("../testdata/camera/reference_cases_v1.json"), File("../../testdata/camera/reference_cases_v1.json")).firstOrNull(File::isFile) ?: error("camera reference fixture not found")
}

private fun JSONArray.vector3() = Vector3(getDouble(0), getDouble(1), getDouble(2))
