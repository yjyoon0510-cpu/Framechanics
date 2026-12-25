package org.framechanics.app.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureCapabilityPolicyTest {
    @Test
    fun `unsupported unprocessed audio is omitted and documented before fallback`() {
        val plan = CaptureCapabilityPolicy.audioSourcePlan(false)

        assertEquals(listOf("VOICE_RECOGNITION", "MIC"), plan.candidateNames)
        assertFalse("UNPROCESSED" in plan.candidateNames)
        assertEquals(
            AbsenceReason.PREFERRED_CONFIGURATION_UNSUPPORTED,
            plan.missingFields.single().reason,
        )
    }

    @Test
    fun `supported unprocessed audio is preferred without claiming calibration`() {
        val plan = CaptureCapabilityPolicy.audioSourcePlan(true)

        assertEquals("UNPROCESSED", plan.candidateNames.first())
        assertTrue(plan.missingFields.isEmpty())
    }

    @Test
    fun `permission denial and both missing sensors remain explicit`() {
        val audio = CaptureCapabilityPolicy.microphonePermissionDenied()
        val accelerometer = CaptureCapabilityPolicy.missingSensor(
            1, "accelerometer", "ACCELEROMETER", "METRE_PER_SECOND_SQUARED", "imu",
        )
        val gyroscope = CaptureCapabilityPolicy.missingSensor(
            4, "gyroscope", "GYROSCOPE", "RADIAN_PER_SECOND", "imu",
        )

        assertEquals(AbsenceReason.PERMISSION_DENIED, audio.missingFields.single().reason)
        assertEquals(AbsenceReason.SENSOR_ABSENT, accelerometer.absence?.reason)
        assertEquals(AbsenceReason.SENSOR_ABSENT, gyroscope.absence?.reason)
        assertNull(accelerometer.artifactId)
        assertNull(gyroscope.artifactId)
    }

    @Test
    fun `unavailable camera metadata is represented as missing rather than fabricated`() {
        val capability = CameraCapabilityRecord(
            cameraId = "0",
            lensFacing = "BACK",
            hardwareLevel = "LIMITED",
            sensorTimestampSource = "UNKNOWN",
            sensorOrientationDegrees = 90,
            missingFields = listOf(
                MissingField("lens_distortion", AbsenceReason.METADATA_NOT_REPORTED),
            ),
        )

        assertFalse(capability.staticValues.containsKey("lens_distortion"))
        assertEquals(AbsenceReason.METADATA_NOT_REPORTED, capability.missingFields.single().reason)
    }
}
