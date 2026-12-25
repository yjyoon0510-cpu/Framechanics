package org.framechanics.app.gate2.audio

import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioTimingSidecarIndexerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `audio frame and boottime evidence remain separate with missing rows and timing defects`() {
        val root = temporary.newFolder("source")
        val sidecar = root.resolve("audio.jsonl")
        sidecar.writeText(
            listOf(
                row(0, 100, 1000),
                """{"record_type":"AUDIO_READ_TIMESTAMP","first_written_frame_position":10,"frame_count":10,"read_completion_elapsed_realtime_nanos":2000,"audio_timestamp_status":-1,"audio_timestamp_timebase":"TIMEBASE_BOOTTIME","audio_frame_position":null,"estimated_capture_time_nanos":null}""",
                row(20, 100, 900),
                row(30, 90, 300_000_000),
            ).joinToString("\n", postfix = "\n"),
        )
        val store = Gate2DerivedStore(temporary.newFolder("derived"), { "run" })
        val run = store.createRun(root, "session")
        val writer = store.openJsonLines(run, "audio.jsonl", "audio_derived", listOf("audio_raw"))
        val record = AudioStreamRecord(
            configuredSampleRateHz = 48_000,
            channelCount = 1,
            framesCaptured = 40,
            timestampClockDomainId = "audio_boottime",
        )

        val result = AudioTimingSidecarIndexer().index(sidecar, "audio_raw", record, writer)

        assertEquals(4, result.summary.timingRecordCount)
        assertEquals(3, result.summary.successfulTimestampCount)
        assertEquals(1, result.summary.missingTimestampCount)
        assertEquals(1, result.summary.captureTimestampDiagnostics.reversalCount)
        assertEquals(1, result.summary.audioFramePositionDiagnostics.duplicateCount)
        assertTrue(result.summary.missingEvidence.isNotEmpty())
        assertTrue(result.diagnostics.any { it.code == "AUDIO_TIMING_DEFECT" })
    }

    private fun row(firstWritten: Long, audioFrame: Long, time: Long) =
        """{"record_type":"AUDIO_READ_TIMESTAMP","first_written_frame_position":$firstWritten,"frame_count":10,"read_completion_elapsed_realtime_nanos":${time + 1},"audio_timestamp_status":0,"audio_timestamp_timebase":"TIMEBASE_BOOTTIME","audio_frame_position":$audioFrame,"estimated_capture_time_nanos":$time}"""
}
