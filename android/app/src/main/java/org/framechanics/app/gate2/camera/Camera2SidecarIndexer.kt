package org.framechanics.app.gate2.camera

import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.gate2.contract.CameraIndexSummary
import org.framechanics.app.gate2.contract.CameraStaticMetadata
import org.framechanics.app.gate2.contract.DiagnosticSeverity
import org.framechanics.app.gate2.contract.Gate2Diagnostic
import org.framechanics.app.gate2.contract.MissingEvidence
import org.framechanics.app.gate2.contract.MissingEvidenceReason
import org.framechanics.app.gate2.diagnostics.LongArrayBuilder
import org.framechanics.app.gate2.diagnostics.SequenceDiagnosticsAccumulator
import org.framechanics.app.gate2.storage.DerivedJsonLinesWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

data class CameraSidecarIndexingResult(
    val summary: CameraIndexSummary,
    val sensorTimestampsNanos: LongArray,
    val frameNumbers: LongArray,
    val diagnostics: List<Gate2Diagnostic>,
)

class Camera2SidecarIndexer {
    fun index(
        sidecar: File,
        sourceArtifactId: String,
        videoRecord: VideoStreamRecord,
        writer: DerivedJsonLinesWriter,
    ): CameraSidecarIndexingResult {
        val timestamps = LongArrayBuilder()
        val frameNumbers = LongArrayBuilder()
        val timestampDiagnostics = SequenceDiagnosticsAccumulator(CAMERA_GAP_THRESHOLD_NANOS)
        val diagnostics = mutableListOf<Gate2Diagnostic>()
        var captureStartedCount = 0L
        var totalResultCount = 0L
        var failureCount = 0L
        var previousFrameNumber: Long? = null
        var frameGapCount = 0L
        var exposureMin: Long? = null
        var exposureMax: Long? = null
        var frameDurationMin: Long? = null
        var frameDurationMax: Long? = null
        var skewMin: Long? = null
        var skewMax: Long? = null
        var observationIndex = 0L

        sidecar.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
            lines.forEachIndexed { zeroBasedLine, rawLine ->
                val sourceLine = zeroBasedLine + 1L
                val raw = try {
                    JSONObject(rawLine)
                } catch (error: Throwable) {
                    diagnostics += Gate2Diagnostic(
                        code = "CAMERA_SIDECAR_PARSE_FAILURE",
                        severity = DiagnosticSeverity.ERROR,
                        message = "Camera sidecar line $sourceLine is invalid JSON: ${error.message}",
                        sourceArtifactId = sourceArtifactId,
                        observationIndex = observationIndex,
                    )
                    return@forEachIndexed
                }
                val recordType = raw.optString("record_type", "UNKNOWN")
                val normalized = JSONObject()
                    .put("record_type", "CAMERA2_OBSERVATION")
                    .put("camera_record_type", recordType)
                    .put("observation_index", observationIndex)
                    .put("source_artifact_id", sourceArtifactId)
                    .put("source_line_number", sourceLine)
                when (recordType) {
                    "CAPTURE_STARTED" -> {
                        captureStartedCount += 1
                        normalized.copyIfPresent(raw, "frame_number")
                            .copyIfPresent(raw, "exposure_start_timestamp_nanos")
                            .copyIfPresent(raw, "clock_domain_id")
                            .put("timestamp_semantics", "FIRST_ACTIVE_ARRAY_ROW_EXPOSURE_START")
                    }
                    "TOTAL_CAPTURE_RESULT" -> {
                        totalResultCount += 1
                        val frameNumber = raw.nullableLong("frame_number")
                        val sensorTimestamp = raw.nullableLong("sensor_timestamp_nanos")
                        val exposure = raw.nullableLong("exposure_time_nanos")
                        val frameDuration = raw.nullableLong("frame_duration_nanos")
                        val skew = raw.nullableLong("rolling_shutter_skew_nanos")
                        if (frameNumber != null) {
                            previousFrameNumber?.let { previous ->
                                when {
                                    frameNumber > previous + 1 -> {
                                        frameGapCount += 1
                                        diagnostics += Gate2Diagnostic(
                                            "CAMERA_FRAME_NUMBER_GAP",
                                            DiagnosticSeverity.WARNING,
                                            "Camera2 frame number jumped from $previous to $frameNumber",
                                            sourceArtifactId,
                                            observationIndex,
                                        )
                                    }
                                    frameNumber <= previous -> diagnostics += Gate2Diagnostic(
                                        "CAMERA_FRAME_NUMBER_NON_INCREASING",
                                        DiagnosticSeverity.WARNING,
                                        "Camera2 frame number $frameNumber follows $previous",
                                        sourceArtifactId,
                                        observationIndex,
                                    )
                                }
                            }
                            previousFrameNumber = frameNumber
                        }
                        if (sensorTimestamp != null) {
                            timestampDiagnostics.observe(sensorTimestamp)
                        }
                        if (frameNumber != null && sensorTimestamp != null) {
                            frameNumbers.add(frameNumber)
                            timestamps.add(sensorTimestamp)
                        }
                        exposure?.let { value ->
                            exposureMin = exposureMin?.coerceAtMost(value) ?: value
                            exposureMax = exposureMax?.coerceAtLeast(value) ?: value
                        }
                        frameDuration?.let { value ->
                            frameDurationMin = frameDurationMin?.coerceAtMost(value) ?: value
                            frameDurationMax = frameDurationMax?.coerceAtLeast(value) ?: value
                        }
                        skew?.let { value ->
                            skewMin = skewMin?.coerceAtMost(value) ?: value
                            skewMax = skewMax?.coerceAtLeast(value) ?: value
                        }
                        CAPTURE_RESULT_FIELDS.forEach { field -> normalized.copyIfPresent(raw, field) }
                        normalized
                            .put("exposure_start_timestamp_nanos", sensorTimestamp ?: JSONObject.NULL)
                            .put(
                                "exposure_end_timestamp_nanos",
                                safeSum(sensorTimestamp, exposure) ?: JSONObject.NULL,
                            )
                            .put("exposure_interval_semantics", "FIRST_ROW_PIXEL_INTEGRATION_INTERVAL")
                            .put(
                                "rolling_shutter_representation",
                                if (skew == null) {
                                    "ROLLING_SHUTTER_METADATA_UNAVAILABLE"
                                } else {
                                    "FIRST_TO_ONE_PAST_LAST_ACTIVE_ARRAY_ROW_START_SKEW_NOT_CORRECTED"
                                },
                            )
                            .put("row_time_function_applied", false)
                            .put("missing_fields", missingCaptureFields(raw))
                    }
                    "CAPTURE_FAILED" -> {
                        failureCount += 1
                        listOf("frame_number", "sequence_id", "reason", "was_image_captured")
                            .forEach { field -> normalized.copyIfPresent(raw, field) }
                    }
                    else -> diagnostics += Gate2Diagnostic(
                        "UNKNOWN_CAMERA_RECORD_TYPE",
                        DiagnosticSeverity.WARNING,
                        "Unknown Camera2 sidecar record_type '$recordType' retained by source reference",
                        sourceArtifactId,
                        observationIndex,
                    )
                }
                writer.write(normalized)
                observationIndex += 1
            }
        }
        val artifact = writer.finish()
        val capability = videoRecord.capability
        val staticMissing = capability?.missingFields.orEmpty().map { missing ->
            MissingEvidence(
                field = "camera.static.${missing.field}",
                reason = missing.reason.toGate2Reason(),
                detail = missing.detail,
            )
        }
        val perCaptureMissing = videoRecord.missingFields.map { missing ->
            MissingEvidence(
                field = "camera.capture_result.${missing.field}",
                reason = missing.reason.toGate2Reason(),
                detail = missing.detail,
            )
        }
        val timestampSnapshot = timestampDiagnostics.snapshot()
        if (timestampSnapshot.reversalCount > 0) {
            diagnostics += Gate2Diagnostic(
                "CAMERA_TIMESTAMP_REVERSAL",
                DiagnosticSeverity.ERROR,
                "Camera2 sensor timestamps contain ${timestampSnapshot.reversalCount} reversals",
                sourceArtifactId,
            )
        }
        if (timestampSnapshot.duplicateCount > 0) {
            diagnostics += Gate2Diagnostic(
                "CAMERA_TIMESTAMP_DUPLICATE",
                DiagnosticSeverity.WARNING,
                "Camera2 sensor timestamps contain ${timestampSnapshot.duplicateCount} duplicates",
                sourceArtifactId,
            )
        }
        val summary = CameraIndexSummary(
            clockDomainId = videoRecord.cameraTimestampClockDomainId,
            captureStartedCount = captureStartedCount,
            totalCaptureResultCount = totalResultCount,
            captureFailureCount = failureCount,
            timestampDiagnostics = timestampSnapshot,
            frameNumberGapCount = frameGapCount,
            exposureDurationMinNanos = exposureMin,
            exposureDurationMaxNanos = exposureMax,
            frameDurationMinNanos = frameDurationMin,
            frameDurationMaxNanos = frameDurationMax,
            rollingShutterSkewMinNanos = skewMin,
            rollingShutterSkewMaxNanos = skewMax,
            observationsArtifact = artifact,
            staticMetadata = CameraStaticMetadata(
                cameraId = capability?.cameraId ?: videoRecord.cameraId,
                lensFacing = capability?.lensFacing,
                hardwareLevel = capability?.hardwareLevel,
                timestampSource = capability?.sensorTimestampSource,
                sensorOrientationDegrees = capability?.sensorOrientationDegrees,
                reportedValues = capability?.staticValues.orEmpty(),
                missingEvidence = staticMissing,
            ),
            missingEvidence = perCaptureMissing,
        )
        return CameraSidecarIndexingResult(
            summary = summary,
            sensorTimestampsNanos = timestamps.toArray(),
            frameNumbers = frameNumbers.toArray(),
            diagnostics = diagnostics,
        )
    }

    private fun missingCaptureFields(raw: JSONObject): JSONArray = JSONArray().also { missing ->
        REQUIRED_TIMING_FIELDS.filter { field -> !raw.has(field) || raw.isNull(field) }.forEach { field ->
            missing.put(
                JSONObject()
                    .put("field", field)
                    .put("reason", MissingEvidenceReason.METADATA_NOT_REPORTED.name),
            )
        }
    }

    private fun safeSum(left: Long?, right: Long?): Long? {
        if (left == null || right == null || right < 0) return null
        return runCatching { Math.addExact(left, right) }.getOrNull()
    }

    private fun JSONObject.copyIfPresent(source: JSONObject, key: String): JSONObject {
        put(key, if (source.has(key)) source.get(key) else JSONObject.NULL)
        return this
    }

    private fun JSONObject.nullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else runCatching { getLong(key) }.getOrNull()

    private fun AbsenceReason.toGate2Reason(): MissingEvidenceReason = when (this) {
        AbsenceReason.NOT_RECORDED -> MissingEvidenceReason.NOT_RECORDED
        AbsenceReason.API_UNAVAILABLE -> MissingEvidenceReason.API_UNAVAILABLE
        AbsenceReason.METADATA_NOT_REPORTED,
        AbsenceReason.TIMESTAMP_NOT_AVAILABLE,
        -> MissingEvidenceReason.METADATA_NOT_REPORTED
        AbsenceReason.CORRUPT -> MissingEvidenceReason.CORRUPT
        else -> MissingEvidenceReason.UNKNOWN
    }

    companion object {
        const val CAMERA_GAP_THRESHOLD_NANOS = 250_000_000L
        private val REQUIRED_TIMING_FIELDS = listOf(
            "sensor_timestamp_nanos",
            "exposure_time_nanos",
            "frame_duration_nanos",
            "rolling_shutter_skew_nanos",
        )
        private val CAPTURE_RESULT_FIELDS = listOf(
            "frame_number",
            "sequence_id",
            "sensor_timestamp_nanos",
            "clock_domain_id",
            "exposure_time_nanos",
            "frame_duration_nanos",
            "rolling_shutter_skew_nanos",
            "sensor_sensitivity_iso",
            "lens_focal_length_mm",
            "lens_focus_distance_diopters",
            "lens_aperture_f_number",
            "crop_region_px",
            "ae_target_fps_range",
            "video_stabilization_mode",
            "optical_stabilization_mode",
            "af_mode",
            "af_state",
            "ae_state",
            "awb_state",
            "lens_state",
            "active_physical_camera_id",
            "control_zoom_ratio",
        )
    }
}
