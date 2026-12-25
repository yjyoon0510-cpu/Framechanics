package org.framechanics.app.capture

import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.MissingField
import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.TimestampDiagnostics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SensorRecordMergeTest {
    @Test
    fun `final captured record replaces initial captured placeholder`() {
        val initial = sensorRecord(StreamAvailability.CAPTURED)
        val final = sensorRecord(
            availability = StreamAvailability.CAPTURED,
            sampleCount = 125,
            diagnostics = TimestampDiagnostics(
                sampleCount = 125,
                firstTimestamp = 10,
                lastTimestamp = 1_000_000_010,
                expectedMonotonic = true,
            ),
        )

        val merged = mergeSensorRecords(listOf(initial), listOf(final)).single()

        assertEquals(125, merged.sampleCount)
        assertEquals(125, merged.timestampDiagnostics.sampleCount)
        assertNull(merged.error)
    }

    @Test
    fun `later partial result replaces optimistic initial state`() {
        val initial = sensorRecord(StreamAvailability.CAPTURED)
        val partial = sensorRecord(
            availability = StreamAvailability.PARTIAL,
            sampleCount = 4,
            error = "Sensor write failed",
        )

        val merged = mergeSensorRecords(listOf(initial), listOf(partial)).single()

        assertEquals(StreamAvailability.PARTIAL, merged.availability)
        assertEquals(4, merged.sampleCount)
        assertEquals("Sensor write failed", merged.error)
    }

    @Test
    fun `later start result replaces absence while unrelated absence is retained`() {
        val accelerometerAbsent = sensorRecord(
            availability = StreamAvailability.ABSENT,
            absence = MissingField("sensor_stream", AbsenceReason.SENSOR_ABSENT),
        )
        val gyroscopeAbsent = sensorRecord(
            availability = StreamAvailability.ABSENT,
            sensorType = "GYROSCOPE",
            absence = MissingField("sensor_stream", AbsenceReason.SENSOR_ABSENT),
        )
        val accelerometerStarted = sensorRecord(StreamAvailability.CAPTURED)

        val merged = mergeSensorRecords(
            listOf(accelerometerAbsent, gyroscopeAbsent),
            listOf(accelerometerStarted),
        )

        assertEquals(StreamAvailability.CAPTURED, merged[0].availability)
        assertEquals(StreamAvailability.ABSENT, merged[1].availability)
        assertEquals("GYROSCOPE", merged[1].sensorType)
    }

    private fun sensorRecord(
        availability: StreamAvailability,
        sensorType: String = "ACCELEROMETER",
        sampleCount: Long = 0,
        diagnostics: TimestampDiagnostics = TimestampDiagnostics(expectedMonotonic = true),
        absence: MissingField? = null,
        error: String? = null,
    ) = SensorStreamRecord(
        streamId = "imu_${sensorType.lowercase()}",
        sensorType = sensorType,
        availability = availability,
        unit = if (sensorType == "GYROSCOPE") "RADIAN_PER_SECOND" else "METRE_PER_SECOND_SQUARED",
        clockDomainId = ImuRecorder.IMU_CLOCK_DOMAIN,
        sampleCount = sampleCount,
        timestampDiagnostics = diagnostics,
        absence = absence,
        error = error,
    )
}
