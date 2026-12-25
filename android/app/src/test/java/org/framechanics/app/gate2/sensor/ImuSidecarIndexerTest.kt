package org.framechanics.app.gate2.sensor

import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImuSidecarIndexerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `raw event timing units accuracy gaps and nonfinite values are indexed without resampling`() {
        val root = temporary.newFolder("source")
        val sidecar = root.resolve("imu.jsonl")
        sidecar.writeText(
            listOf(
                """{"record_type":"SENSOR_STREAM_HEADER","sensor_name":"test","unit":"RADIAN_PER_SECOND","coordinate_frame":"ANDROID_DEVICE_SENSOR_AXES","clock_domain_id":"imu","reported_min_delay_us":2000}""",
                """{"record_type":"SENSOR_EVENT","native_timestamp_nanos":100,"clock_domain_id":"imu","accuracy":3,"values":[1,2,3],"first_event_after_discontinuity":null}""",
                """{"record_type":"SENSOR_EVENT","native_timestamp_nanos":100,"clock_domain_id":"imu","accuracy":2,"values":[4,5,6],"first_event_after_discontinuity":null}""",
                """{"record_type":"SENSOR_EVENT","native_timestamp_nanos":90,"clock_domain_id":"imu","accuracy":1,"values":[7,8,9],"first_event_after_discontinuity":null}""",
                """{"record_type":"SENSOR_EVENT","native_timestamp_nanos":200000090,"clock_domain_id":"imu","accuracy":1,"values":[1e999,0,0],"first_event_after_discontinuity":null}""",
            ).joinToString("\n", postfix = "\n"),
        )
        val store = Gate2DerivedStore(temporary.newFolder("derived"), { "run" })
        val run = store.createRun(root, "session")
        val writer = store.openJsonLines(run, "imu.jsonl", "imu_derived", listOf("imu_raw"))
        val stream = SensorStreamRecord(
            "imu_gyroscope", "GYROSCOPE", StreamAvailability.CAPTURED,
            unit = "RADIAN_PER_SECOND", clockDomainId = "imu", reportedMinimumDelayUs = 2000,
        )

        val result = ImuSidecarIndexer().index(sidecar, "imu_raw", stream, 29, writer)

        assertEquals(4, result.summary.eventCount)
        assertEquals(1, result.summary.nonFiniteValueCount)
        assertEquals(1, result.summary.timestampDiagnostics.duplicateCount)
        assertEquals(1, result.summary.timestampDiagnostics.reversalCount)
        assertEquals(1, result.summary.timestampDiagnostics.largeGapCount)
        assertEquals("test", result.summary.sensorConfiguration["sensor_name"])
        assertTrue(result.summary.missingEvidence.any { it.field.endsWith("first_event_after_discontinuity") })
        val output = run.runDirectory.resolve(result.summary.observationsArtifact!!.relativePath).readText()
        assertTrue(output.contains("\"values_finite\":false"))
        assertTrue(output.contains("\"accuracy\":3"))
    }
}
