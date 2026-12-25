package org.framechanics.app.gate2.sensor

import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.gate2.contract.DiagnosticSeverity
import org.framechanics.app.gate2.contract.Gate2Diagnostic
import org.framechanics.app.gate2.contract.MissingEvidence
import org.framechanics.app.gate2.contract.MissingEvidenceReason
import org.framechanics.app.gate2.contract.SensorIndexSummary
import org.framechanics.app.gate2.diagnostics.SequenceDiagnosticsAccumulator
import org.framechanics.app.gate2.storage.DerivedJsonLinesWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import kotlin.math.max

data class ImuSidecarIndexingResult(
    val summary: SensorIndexSummary,
    val diagnostics: List<Gate2Diagnostic>,
)

class ImuSidecarIndexer {
    fun index(
        sidecar: File,
        sourceArtifactId: String,
        streamRecord: SensorStreamRecord,
        deviceSdkInt: Int,
        writer: DerivedJsonLinesWriter,
    ): ImuSidecarIndexingResult {
        val thresholdNanos = max(
            DEFAULT_LARGE_GAP_THRESHOLD_NANOS,
            (streamRecord.reportedMinimumDelayUs ?: 0).toLong() * 1_000L * 10L,
        )
        val timestampDiagnostics = SequenceDiagnosticsAccumulator(thresholdNanos)
        val diagnostics = mutableListOf<Gate2Diagnostic>()
        val configuration = linkedMapOf<String, String>()
        var eventCount = 0L
        var nonFiniteCount = 0L
        var outputObservationIndex = 0L

        sidecar.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
            lines.forEachIndexed { zeroBasedLine, rawLine ->
                val sourceLine = zeroBasedLine + 1L
                val raw = try {
                    JSONObject(rawLine)
                } catch (error: Throwable) {
                    diagnostics += Gate2Diagnostic(
                        "IMU_SIDECAR_PARSE_FAILURE",
                        DiagnosticSeverity.ERROR,
                        "IMU sidecar line $sourceLine is invalid JSON: ${error.message}",
                        sourceArtifactId,
                        outputObservationIndex,
                    )
                    return@forEachIndexed
                }
                val sourceType = raw.optString("record_type", "UNKNOWN")
                val normalized = JSONObject()
                    .put("record_type", "IMU_OBSERVATION")
                    .put("sensor_record_type", sourceType)
                    .put("observation_index", outputObservationIndex)
                    .put("source_artifact_id", sourceArtifactId)
                    .put("source_line_number", sourceLine)
                    .put("stream_id", streamRecord.streamId)
                    .put("sensor_type", streamRecord.sensorType)
                    .put("unit", streamRecord.unit)
                    .put("coordinate_frame", streamRecord.coordinateFrame)
                when (sourceType) {
                    "SENSOR_STREAM_HEADER" -> {
                        HEADER_FIELDS.forEach { field ->
                            if (raw.has(field) && !raw.isNull(field)) {
                                configuration[field] = raw.get(field).toString()
                                normalized.put(field, raw.get(field))
                            }
                        }
                    }
                    "SENSOR_ACCURACY_CHANGED" -> {
                        normalized
                            .put("accuracy", raw.opt("accuracy") ?: JSONObject.NULL)
                            .put("sensor_android_type", raw.opt("sensor_android_type") ?: JSONObject.NULL)
                    }
                    "SENSOR_EVENT" -> {
                        eventCount += 1
                        val timestamp = raw.nullableLong("native_timestamp_nanos")
                        timestamp?.let(timestampDiagnostics::observe)
                        val sourceValues = raw.optJSONArray("values")
                        var valuesFinite = sourceValues != null
                        val values = JSONArray()
                        if (sourceValues != null) {
                            for (index in 0 until sourceValues.length()) {
                                val value = runCatching { sourceValues.getDouble(index) }.getOrNull()
                                if (value == null || !value.isFinite()) {
                                    valuesFinite = false
                                } else {
                                    values.put(value)
                                }
                            }
                        }
                        if (!valuesFinite) {
                            nonFiniteCount += 1
                            diagnostics += Gate2Diagnostic(
                                "IMU_NON_FINITE_VALUE",
                                DiagnosticSeverity.ERROR,
                                "IMU event $eventCount contains a missing or non-finite value",
                                sourceArtifactId,
                                outputObservationIndex,
                            )
                        }
                        normalized
                            .put("event_index", eventCount - 1)
                            .put("native_timestamp_nanos", timestamp ?: JSONObject.NULL)
                            .put(
                                "clock_domain_id",
                                raw.opt("clock_domain_id") ?: streamRecord.clockDomainId,
                            )
                            .put("timestamp_semantics", "ANDROID_SENSOR_EVENT_TIME")
                            .put("accuracy", raw.opt("accuracy") ?: JSONObject.NULL)
                            .put("values", if (valuesFinite) values else JSONObject.NULL)
                            .put("values_finite", valuesFinite)
                            .put(
                                "first_event_after_discontinuity",
                                raw.opt("first_event_after_discontinuity") ?: JSONObject.NULL,
                            )
                    }
                    else -> diagnostics += Gate2Diagnostic(
                        "UNKNOWN_IMU_RECORD_TYPE",
                        DiagnosticSeverity.WARNING,
                        "Unknown IMU record_type '$sourceType' retained by source reference",
                        sourceArtifactId,
                        outputObservationIndex,
                    )
                }
                writer.write(normalized)
                outputObservationIndex += 1
            }
        }
        val artifact = writer.finish()
        val snapshot = timestampDiagnostics.snapshot()
        if (snapshot.reversalCount > 0 || snapshot.duplicateCount > 0 || snapshot.largeGapCount > 0) {
            diagnostics += Gate2Diagnostic(
                "IMU_TIMING_DEFECT",
                DiagnosticSeverity.WARNING,
                "${streamRecord.streamId}: reversals=${snapshot.reversalCount}, " +
                    "duplicates=${snapshot.duplicateCount}, gaps=${snapshot.largeGapCount}",
                sourceArtifactId,
            )
        }
        val missing = mutableListOf<MissingEvidence>()
        if (deviceSdkInt < 33) {
            missing += MissingEvidence(
                "${streamRecord.streamId}.first_event_after_discontinuity",
                MissingEvidenceReason.API_UNAVAILABLE,
                "SensorEvent.firstEventAfterDiscontinuity requires API 33",
            )
        }
        if (eventCount == 0L) {
            missing += MissingEvidence(
                "${streamRecord.streamId}.events",
                MissingEvidenceReason.NOT_RECORDED,
                "No SENSOR_EVENT rows were indexed",
            )
        }
        return ImuSidecarIndexingResult(
            summary = SensorIndexSummary(
                streamId = streamRecord.streamId,
                sensorType = streamRecord.sensorType,
                clockDomainId = streamRecord.clockDomainId,
                unit = streamRecord.unit,
                coordinateFrame = streamRecord.coordinateFrame,
                eventCount = eventCount,
                nonFiniteValueCount = nonFiniteCount,
                timestampDiagnostics = snapshot,
                observationsArtifact = artifact,
                sensorConfiguration = configuration,
                missingEvidence = missing,
            ),
            diagnostics = diagnostics,
        )
    }

    private fun JSONObject.nullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else runCatching { getLong(key) }.getOrNull()

    companion object {
        const val DEFAULT_LARGE_GAP_THRESHOLD_NANOS = 100_000_000L
        private val HEADER_FIELDS = listOf(
            "sensor_android_type",
            "sensor_name",
            "sensor_vendor",
            "sensor_version",
            "sensor_id",
            "unit",
            "coordinate_frame",
            "clock_domain_id",
            "timestamp_unit",
            "requested_sampling_period",
            "reported_min_delay_us",
            "reported_max_delay_us",
            "reported_resolution",
            "reported_maximum_range",
            "fifo_max_event_count",
        )
    }
}
