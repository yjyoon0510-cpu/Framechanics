package org.framechanics.app.gate2.audio

import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.gate2.contract.AudioTimingIndexSummary
import org.framechanics.app.gate2.contract.DiagnosticSeverity
import org.framechanics.app.gate2.contract.Gate2Diagnostic
import org.framechanics.app.gate2.contract.MissingEvidence
import org.framechanics.app.gate2.contract.MissingEvidenceReason
import org.framechanics.app.gate2.diagnostics.SequenceDiagnosticsAccumulator
import org.framechanics.app.gate2.storage.DerivedJsonLinesWriter
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

data class AudioTimingIndexingResult(
    val summary: AudioTimingIndexSummary,
    val diagnostics: List<Gate2Diagnostic>,
)

class AudioTimingSidecarIndexer {
    fun index(
        sidecar: File,
        sourceArtifactId: String,
        audioRecord: AudioStreamRecord,
        writer: DerivedJsonLinesWriter,
    ): AudioTimingIndexingResult {
        val captureTimes = SequenceDiagnosticsAccumulator(AUDIO_GAP_THRESHOLD_NANOS)
        val framePositions = SequenceDiagnosticsAccumulator()
        val diagnostics = mutableListOf<Gate2Diagnostic>()
        var timingRecords = 0L
        var successful = 0L
        var missing = 0L

        sidecar.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
            lines.forEachIndexed { zeroBasedLine, rawLine ->
                val sourceLine = zeroBasedLine + 1L
                val raw = try {
                    JSONObject(rawLine)
                } catch (error: Throwable) {
                    diagnostics += Gate2Diagnostic(
                        "AUDIO_TIMING_SIDECAR_PARSE_FAILURE",
                        DiagnosticSeverity.ERROR,
                        "Audio timing line $sourceLine is invalid JSON: ${error.message}",
                        sourceArtifactId,
                        timingRecords,
                    )
                    return@forEachIndexed
                }
                timingRecords += 1
                val estimatedTime = raw.nullableLong("estimated_capture_time_nanos")
                val audioFrame = raw.nullableLong("audio_frame_position")
                if (estimatedTime != null && audioFrame != null) {
                    successful += 1
                    captureTimes.observe(estimatedTime)
                    framePositions.observe(audioFrame)
                } else {
                    missing += 1
                }
                writer.write(
                    JSONObject()
                        .put("record_type", "AUDIO_TIMING_OBSERVATION")
                        .put("observation_index", timingRecords - 1)
                        .put("source_artifact_id", sourceArtifactId)
                        .put("source_line_number", sourceLine)
                        .put("first_written_frame_position", raw.opt("first_written_frame_position") ?: JSONObject.NULL)
                        .put("frame_count", raw.opt("frame_count") ?: JSONObject.NULL)
                        .put(
                            "read_completion_elapsed_realtime_nanos",
                            raw.opt("read_completion_elapsed_realtime_nanos") ?: JSONObject.NULL,
                        )
                        .put("audio_timestamp_status", raw.opt("audio_timestamp_status") ?: JSONObject.NULL)
                        .put("audio_timestamp_timebase", raw.opt("audio_timestamp_timebase") ?: JSONObject.NULL)
                        .put("audio_frame_position", audioFrame ?: JSONObject.NULL)
                        .put("estimated_capture_time_nanos", estimatedTime ?: JSONObject.NULL)
                        .put("clock_domain_id", audioRecord.timestampClockDomainId ?: JSONObject.NULL)
                        .put("timestamp_semantics", "ESTIMATED_CAPTURE_TIME_FOR_AUDIO_FRAME_POSITION")
                        .put("timestamp_available", estimatedTime != null && audioFrame != null),
                )
            }
        }
        val artifact = writer.finish()
        val captureSnapshot = captureTimes.snapshot()
        val frameSnapshot = framePositions.snapshot()
        if (
            captureSnapshot.reversalCount > 0 || captureSnapshot.duplicateCount > 0 ||
            captureSnapshot.largeGapCount > 0 || frameSnapshot.reversalCount > 0 ||
            frameSnapshot.duplicateCount > 0
        ) {
            diagnostics += Gate2Diagnostic(
                "AUDIO_TIMING_DEFECT",
                DiagnosticSeverity.WARNING,
                "Audio timing: time reversals=${captureSnapshot.reversalCount}, " +
                    "time duplicates=${captureSnapshot.duplicateCount}, gaps=${captureSnapshot.largeGapCount}, " +
                    "frame reversals=${frameSnapshot.reversalCount}, frame duplicates=${frameSnapshot.duplicateCount}",
                sourceArtifactId,
            )
        }
        val missingEvidence = mutableListOf<MissingEvidence>()
        if (missing > 0) {
            missingEvidence += MissingEvidence(
                "audio_timing.timestamp_rows",
                MissingEvidenceReason.METADATA_NOT_REPORTED,
                "$missing AudioRecord rows had no successful timestamp/frame-position pair",
            )
        }
        return AudioTimingIndexingResult(
            summary = AudioTimingIndexSummary(
                streamId = audioRecord.streamId,
                clockDomainId = audioRecord.timestampClockDomainId,
                sampleRateHz = audioRecord.configuredSampleRateHz,
                channelCount = audioRecord.channelCount,
                framesCaptured = audioRecord.framesCaptured,
                timingRecordCount = timingRecords,
                successfulTimestampCount = successful,
                missingTimestampCount = missing,
                captureTimestampDiagnostics = captureSnapshot,
                audioFramePositionDiagnostics = frameSnapshot,
                observationsArtifact = artifact,
                missingEvidence = missingEvidence,
            ),
            diagnostics = diagnostics,
        )
    }

    private fun JSONObject.nullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else runCatching { getLong(key) }.getOrNull()

    companion object {
        const val AUDIO_GAP_THRESHOLD_NANOS = 250_000_000L
    }
}
