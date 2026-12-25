package org.framechanics.app.gate2.contract

import org.json.JSONArray
import org.json.JSONObject

class UnsupportedObservationIndexVersionException(version: String) :
    IllegalArgumentException("Unsupported observation-index schema version: $version")

object ObservationIndexJsonCodec {
    fun encode(value: ObservationIndex): String = toJson(value).toString(2)

    fun decode(json: String): ObservationIndex {
        val root = JSONObject(json)
        val schemaName = root.getString("schema_name")
        require(schemaName == OBSERVATION_INDEX_SCHEMA_NAME) { "Unexpected schema: $schemaName" }
        val version = root.getString("schema_version")
        val major = version.substringBefore('.').toIntOrNull()
            ?: throw UnsupportedObservationIndexVersionException(version)
        if (major != OBSERVATION_INDEX_SCHEMA_VERSION.substringBefore('.').toInt()) {
            throw UnsupportedObservationIndexVersionException(version)
        }
        return ObservationIndex(
            schemaName = schemaName,
            schemaVersion = version,
            algorithmId = root.getString("algorithm_id"),
            algorithmVersion = root.getString("algorithm_version"),
            sourceSession = sourceFromJson(root.getJSONObject("source_session")),
            integrity = integrityFromJson(root.getJSONObject("integrity")),
            video = root.nullableObject("video")?.let(::videoFromJson),
            camera = root.nullableObject("camera")?.let(::cameraFromJson),
            audio = root.nullableObject("audio")?.let(::audioFromJson),
            sensors = root.array("sensors").objects(::sensorFromJson),
            clockDomains = root.array("clock_domains").objects(::clockDomainFromJson),
            clockRelations = root.array("clock_relations").objects(::clockRelationFromJson),
            cameraMp4Association = associationFromJson(root.getJSONObject("camera_mp4_association")),
            diagnostics = root.array("diagnostics").objects(::diagnosticFromJson),
            missingEvidence = root.array("missing_evidence").objects(::missingFromJson),
        )
    }

    private fun toJson(value: ObservationIndex) = JSONObject()
        .put("schema_name", value.schemaName)
        .put("schema_version", value.schemaVersion)
        .put("algorithm_id", value.algorithmId)
        .put("algorithm_version", value.algorithmVersion)
        .put("source_session", toJson(value.sourceSession))
        .put("integrity", toJson(value.integrity))
        .putNullable("video", value.video?.let(::toJson))
        .putNullable("camera", value.camera?.let(::toJson))
        .putNullable("audio", value.audio?.let(::toJson))
        .put("sensors", value.sensors.toJsonArray(::toJson))
        .put("clock_domains", value.clockDomains.toJsonArray(::toJson))
        .put("clock_relations", value.clockRelations.toJsonArray(::toJson))
        .put("camera_mp4_association", toJson(value.cameraMp4Association))
        .put("diagnostics", value.diagnostics.toJsonArray(::toJson))
        .put("missing_evidence", value.missingEvidence.toJsonArray(::toJson))

    private fun toJson(value: SourceSessionProvenance) = JSONObject()
        .put("session_id", value.sessionId)
        .put("source_directory_name", value.sourceDirectoryName)
        .put("manifest_schema_name", value.manifestSchemaName)
        .put("manifest_schema_version", value.manifestSchemaVersion)
        .put("manifest_sha256", value.manifestSha256)
        .put("device_manufacturer", value.deviceManufacturer)
        .put("device_model", value.deviceModel)
        .put("device_sdk_int", value.deviceSdkInt)
        .put("capture_app_version", value.captureAppVersion)

    private fun sourceFromJson(value: JSONObject) = SourceSessionProvenance(
        sessionId = value.getString("session_id"),
        sourceDirectoryName = value.getString("source_directory_name"),
        manifestSchemaName = value.getString("manifest_schema_name"),
        manifestSchemaVersion = value.getString("manifest_schema_version"),
        manifestSha256 = value.getString("manifest_sha256"),
        deviceManufacturer = value.getString("device_manufacturer"),
        deviceModel = value.getString("device_model"),
        deviceSdkInt = value.getInt("device_sdk_int"),
        captureAppVersion = value.getString("capture_app_version"),
    )

    private fun toJson(value: IntegrityEvidence) = JSONObject()
        .put("status", value.status.name)
        .put("checked_before_indexing", value.checkedBeforeIndexing)
        .put("artifacts", value.artifacts.toJsonArray(::toJson))

    private fun integrityFromJson(value: JSONObject) = IntegrityEvidence(
        status = Gate2IntegrityStatus.valueOf(value.getString("status")),
        checkedBeforeIndexing = value.getBoolean("checked_before_indexing"),
        artifacts = value.array("artifacts").objects(::integrityArtifactFromJson),
    )

    private fun toJson(value: IntegrityArtifactEvidence) = JSONObject()
        .put("artifact_id", value.artifactId)
        .put("relative_path", value.relativePath)
        .putNullable("expected_byte_length", value.expectedByteLength)
        .putNullable("actual_byte_length", value.actualByteLength)
        .putNullable("expected_sha256", value.expectedSha256)
        .putNullable("actual_sha256", value.actualSha256)
        .put("status", value.status)

    private fun integrityArtifactFromJson(value: JSONObject) = IntegrityArtifactEvidence(
        artifactId = value.getString("artifact_id"),
        relativePath = value.getString("relative_path"),
        expectedByteLength = value.nullableLong("expected_byte_length"),
        actualByteLength = value.nullableLong("actual_byte_length"),
        expectedSha256 = value.nullableString("expected_sha256"),
        actualSha256 = value.nullableString("actual_sha256"),
        status = value.getString("status"),
    )

    private fun toJson(value: DerivedArtifactRef) = JSONObject()
        .put("artifact_id", value.artifactId)
        .put("relative_path", value.relativePath)
        .put("media_type", value.mediaType)
        .put("record_count", value.recordCount)
        .put("byte_length", value.byteLength)
        .put("sha256", value.sha256)
        .put("source_artifact_ids", value.sourceArtifactIds.toJsonArray())

    private fun derivedArtifactFromJson(value: JSONObject) = DerivedArtifactRef(
        artifactId = value.getString("artifact_id"),
        relativePath = value.getString("relative_path"),
        mediaType = value.getString("media_type"),
        recordCount = value.getLong("record_count"),
        byteLength = value.getLong("byte_length"),
        sha256 = value.getString("sha256"),
        sourceArtifactIds = value.array("source_artifact_ids").strings(),
    )

    private fun toJson(value: SequenceDiagnostics) = JSONObject()
        .put("observation_count", value.observationCount)
        .putNullable("first_timestamp", value.firstTimestamp)
        .putNullable("last_timestamp", value.lastTimestamp)
        .put("reversal_count", value.reversalCount)
        .put("duplicate_count", value.duplicateCount)
        .put("positive_interval_count", value.positiveIntervalCount)
        .putNullable("minimum_positive_interval", value.minimumPositiveInterval)
        .putNullable("maximum_positive_interval", value.maximumPositiveInterval)
        .put("large_gap_count", value.largeGapCount)
        .putNullable("large_gap_threshold", value.largeGapThreshold)

    private fun sequenceFromJson(value: JSONObject) = SequenceDiagnostics(
        observationCount = value.getLong("observation_count"),
        firstTimestamp = value.nullableLong("first_timestamp"),
        lastTimestamp = value.nullableLong("last_timestamp"),
        reversalCount = value.getLong("reversal_count"),
        duplicateCount = value.getLong("duplicate_count"),
        positiveIntervalCount = value.getLong("positive_interval_count"),
        minimumPositiveInterval = value.nullableLong("minimum_positive_interval"),
        maximumPositiveInterval = value.nullableLong("maximum_positive_interval"),
        largeGapCount = value.getLong("large_gap_count"),
        largeGapThreshold = value.nullableLong("large_gap_threshold"),
    )

    private fun toJson(value: DecodeCheck) = JSONObject()
        .put("check_id", value.checkId)
        .put("strategy", value.strategy)
        .putNullable("requested_sample_index", value.requestedSampleIndex)
        .putNullable("requested_presentation_time_us", value.requestedPresentationTimeUs)
        .put("status", value.status.name)
        .putNullable("detail", value.detail)

    private fun decodeCheckFromJson(value: JSONObject) = DecodeCheck(
        checkId = value.getString("check_id"),
        strategy = value.getString("strategy"),
        requestedSampleIndex = value.nullableLong("requested_sample_index"),
        requestedPresentationTimeUs = value.nullableLong("requested_presentation_time_us"),
        status = DecodeCheckStatus.valueOf(value.getString("status")),
        detail = value.nullableString("detail"),
    )

    private fun toJson(value: VideoTrackIndex) = JSONObject()
        .put("stream_id", value.streamId)
        .put("track_index", value.trackIndex)
        .put("mime_type", value.mimeType)
        .put("presentation_clock_domain_id", value.presentationClockDomainId)
        .putNullable("codec_description", value.codecDescription)
        .putNullable("coded_width_px", value.codedWidthPx)
        .putNullable("coded_height_px", value.codedHeightPx)
        .putNullable("display_width_px", value.displayWidthPx)
        .putNullable("display_height_px", value.displayHeightPx)
        .putNullable("duration_us", value.durationUs)
        .putNullable("original_timescale", value.originalTimescale)
        .put("sample_count", value.sampleCount)
        .putNullable("first_presentation_time_us", value.firstPresentationTimeUs)
        .putNullable("last_presentation_time_us", value.lastPresentationTimeUs)
        .put("keyframe_count", value.keyframeCount)
        .put("presentation_diagnostics", toJson(value.presentationDiagnostics))
        .put("variable_frame_intervals_observed", value.variableFrameIntervalsObserved)
        .put("samples_artifact", toJson(value.samplesArtifact))
        .put("decode_checks", value.decodeChecks.toJsonArray(::toJson))
        .put("missing_evidence", value.missingEvidence.toJsonArray(::toJson))

    private fun videoFromJson(value: JSONObject) = VideoTrackIndex(
        streamId = value.getString("stream_id"),
        trackIndex = value.getInt("track_index"),
        mimeType = value.getString("mime_type"),
        presentationClockDomainId = value.getString("presentation_clock_domain_id"),
        codecDescription = value.nullableString("codec_description"),
        codedWidthPx = value.nullableInt("coded_width_px"),
        codedHeightPx = value.nullableInt("coded_height_px"),
        displayWidthPx = value.nullableInt("display_width_px"),
        displayHeightPx = value.nullableInt("display_height_px"),
        durationUs = value.nullableLong("duration_us"),
        originalTimescale = value.nullableLong("original_timescale"),
        sampleCount = value.getLong("sample_count"),
        firstPresentationTimeUs = value.nullableLong("first_presentation_time_us"),
        lastPresentationTimeUs = value.nullableLong("last_presentation_time_us"),
        keyframeCount = value.getLong("keyframe_count"),
        presentationDiagnostics = sequenceFromJson(value.getJSONObject("presentation_diagnostics")),
        variableFrameIntervalsObserved = value.getBoolean("variable_frame_intervals_observed"),
        samplesArtifact = derivedArtifactFromJson(value.getJSONObject("samples_artifact")),
        decodeChecks = value.array("decode_checks").objects(::decodeCheckFromJson),
        missingEvidence = value.array("missing_evidence").objects(::missingFromJson),
    )

    private fun toJson(value: CameraStaticMetadata) = JSONObject()
        .putNullable("camera_id", value.cameraId)
        .putNullable("lens_facing", value.lensFacing)
        .putNullable("hardware_level", value.hardwareLevel)
        .putNullable("timestamp_source", value.timestampSource)
        .putNullable("sensor_orientation_degrees", value.sensorOrientationDegrees)
        .put("reported_values", value.reportedValues.toJsonObject())
        .put("missing_evidence", value.missingEvidence.toJsonArray(::toJson))

    private fun cameraStaticFromJson(value: JSONObject) = CameraStaticMetadata(
        cameraId = value.nullableString("camera_id"),
        lensFacing = value.nullableString("lens_facing"),
        hardwareLevel = value.nullableString("hardware_level"),
        timestampSource = value.nullableString("timestamp_source"),
        sensorOrientationDegrees = value.nullableInt("sensor_orientation_degrees"),
        reportedValues = value.objectOrEmpty("reported_values").toStringMap(),
        missingEvidence = value.array("missing_evidence").objects(::missingFromJson),
    )

    private fun toJson(value: CameraIndexSummary): JSONObject = JSONObject()
        .putNullable("clock_domain_id", value.clockDomainId)
        .put("capture_started_count", value.captureStartedCount)
        .put("total_capture_result_count", value.totalCaptureResultCount)
        .put("capture_failure_count", value.captureFailureCount)
        .put("timestamp_diagnostics", toJson(value.timestampDiagnostics))
        .put("frame_number_gap_count", value.frameNumberGapCount)
        .putNullable("exposure_duration_min_nanos", value.exposureDurationMinNanos)
        .putNullable("exposure_duration_max_nanos", value.exposureDurationMaxNanos)
        .putNullable("frame_duration_min_nanos", value.frameDurationMinNanos)
        .putNullable("frame_duration_max_nanos", value.frameDurationMaxNanos)
        .putNullable("rolling_shutter_skew_min_nanos", value.rollingShutterSkewMinNanos)
        .putNullable("rolling_shutter_skew_max_nanos", value.rollingShutterSkewMaxNanos)
        .put("observations_artifact", toJson(value.observationsArtifact))
        .put("static_metadata", toJson(value.staticMetadata))
        .put("missing_evidence", value.missingEvidence.toJsonArray(::toJson))

    private fun cameraFromJson(value: JSONObject) = CameraIndexSummary(
        clockDomainId = value.nullableString("clock_domain_id"),
        captureStartedCount = value.getLong("capture_started_count"),
        totalCaptureResultCount = value.getLong("total_capture_result_count"),
        captureFailureCount = value.getLong("capture_failure_count"),
        timestampDiagnostics = sequenceFromJson(value.getJSONObject("timestamp_diagnostics")),
        frameNumberGapCount = value.getLong("frame_number_gap_count"),
        exposureDurationMinNanos = value.nullableLong("exposure_duration_min_nanos"),
        exposureDurationMaxNanos = value.nullableLong("exposure_duration_max_nanos"),
        frameDurationMinNanos = value.nullableLong("frame_duration_min_nanos"),
        frameDurationMaxNanos = value.nullableLong("frame_duration_max_nanos"),
        rollingShutterSkewMinNanos = value.nullableLong("rolling_shutter_skew_min_nanos"),
        rollingShutterSkewMaxNanos = value.nullableLong("rolling_shutter_skew_max_nanos"),
        observationsArtifact = derivedArtifactFromJson(value.getJSONObject("observations_artifact")),
        staticMetadata = cameraStaticFromJson(value.getJSONObject("static_metadata")),
        missingEvidence = value.array("missing_evidence").objects(::missingFromJson),
    )

    private fun toJson(value: SensorIndexSummary) = JSONObject()
        .put("stream_id", value.streamId)
        .put("sensor_type", value.sensorType)
        .put("clock_domain_id", value.clockDomainId)
        .put("unit", value.unit)
        .put("coordinate_frame", value.coordinateFrame)
        .put("event_count", value.eventCount)
        .put("non_finite_value_count", value.nonFiniteValueCount)
        .put("timestamp_diagnostics", toJson(value.timestampDiagnostics))
        .putNullable("observations_artifact", value.observationsArtifact?.let(::toJson))
        .put("sensor_configuration", value.sensorConfiguration.toJsonObject())
        .put("missing_evidence", value.missingEvidence.toJsonArray(::toJson))

    private fun sensorFromJson(value: JSONObject) = SensorIndexSummary(
        streamId = value.getString("stream_id"),
        sensorType = value.getString("sensor_type"),
        clockDomainId = value.getString("clock_domain_id"),
        unit = value.getString("unit"),
        coordinateFrame = value.getString("coordinate_frame"),
        eventCount = value.getLong("event_count"),
        nonFiniteValueCount = value.getLong("non_finite_value_count"),
        timestampDiagnostics = sequenceFromJson(value.getJSONObject("timestamp_diagnostics")),
        observationsArtifact = value.nullableObject("observations_artifact")?.let(::derivedArtifactFromJson),
        sensorConfiguration = value.objectOrEmpty("sensor_configuration").toStringMap(),
        missingEvidence = value.array("missing_evidence").objects(::missingFromJson),
    )

    private fun toJson(value: AudioTimingIndexSummary) = JSONObject()
        .put("stream_id", value.streamId)
        .putNullable("clock_domain_id", value.clockDomainId)
        .putNullable("sample_rate_hz", value.sampleRateHz)
        .putNullable("channel_count", value.channelCount)
        .put("frames_captured", value.framesCaptured)
        .put("timing_record_count", value.timingRecordCount)
        .put("successful_timestamp_count", value.successfulTimestampCount)
        .put("missing_timestamp_count", value.missingTimestampCount)
        .put("capture_timestamp_diagnostics", toJson(value.captureTimestampDiagnostics))
        .put("audio_frame_position_diagnostics", toJson(value.audioFramePositionDiagnostics))
        .putNullable("observations_artifact", value.observationsArtifact?.let(::toJson))
        .put("missing_evidence", value.missingEvidence.toJsonArray(::toJson))

    private fun audioFromJson(value: JSONObject) = AudioTimingIndexSummary(
        streamId = value.getString("stream_id"),
        clockDomainId = value.nullableString("clock_domain_id"),
        sampleRateHz = value.nullableInt("sample_rate_hz"),
        channelCount = value.nullableInt("channel_count"),
        framesCaptured = value.getLong("frames_captured"),
        timingRecordCount = value.getLong("timing_record_count"),
        successfulTimestampCount = value.getLong("successful_timestamp_count"),
        missingTimestampCount = value.getLong("missing_timestamp_count"),
        captureTimestampDiagnostics = sequenceFromJson(value.getJSONObject("capture_timestamp_diagnostics")),
        audioFramePositionDiagnostics = sequenceFromJson(value.getJSONObject("audio_frame_position_diagnostics")),
        observationsArtifact = value.nullableObject("observations_artifact")?.let(::derivedArtifactFromJson),
        missingEvidence = value.array("missing_evidence").objects(::missingFromJson),
    )

    private fun toJson(value: ClockDomainEvidence) = JSONObject()
        .put("clock_domain_id", value.clockDomainId)
        .put("source", value.source)
        .put("native_unit", value.nativeUnit)
        .put("timestamp_semantics", value.timestampSemantics)
        .putNullable("underlying_timebase", value.underlyingTimebase)
        .put("uncertainty", value.uncertainty)

    private fun clockDomainFromJson(value: JSONObject) = ClockDomainEvidence(
        clockDomainId = value.getString("clock_domain_id"),
        source = value.getString("source"),
        nativeUnit = value.getString("native_unit"),
        timestampSemantics = value.getString("timestamp_semantics"),
        underlyingTimebase = value.nullableString("underlying_timebase"),
        uncertainty = value.getString("uncertainty"),
    )

    private fun toJson(value: ClockRelationEvidence) = JSONObject()
        .put("left_clock_domain_id", value.leftClockDomainId)
        .put("right_clock_domain_id", value.rightClockDomainId)
        .put("state", value.state.name)
        .put("evidence", value.evidence.toJsonArray())
        .putNullable("measured_offset_nanos", value.measuredOffsetNanos)
        .putNullable("measured_drift_ppm", value.measuredDriftPpm)
        .put("mapping_applied", value.mappingApplied)

    private fun clockRelationFromJson(value: JSONObject) = ClockRelationEvidence(
        leftClockDomainId = value.getString("left_clock_domain_id"),
        rightClockDomainId = value.getString("right_clock_domain_id"),
        state = ClockRelationEvidenceState.valueOf(value.getString("state")),
        evidence = value.array("evidence").strings(),
        measuredOffsetNanos = value.nullableLong("measured_offset_nanos"),
        measuredDriftPpm = value.nullableDouble("measured_drift_ppm"),
        mappingApplied = value.getBoolean("mapping_applied"),
    )

    private fun toJson(value: AssociationCandidate) = JSONObject()
        .put("candidate_id", value.candidateId)
        .put("camera_start_ordinal", value.cameraStartOrdinal)
        .put("video_start_ordinal", value.videoStartOrdinal)
        .put("matched_observation_count", value.matchedObservationCount)
        .put("ordinal_offset", value.ordinalOffset)
        .put("relative_score", value.relativeScore)
        .put("interval_residual_rms_us", value.intervalResidualRmsUs)
        .put("interval_residual_median_abs_us", value.intervalResidualMedianAbsUs)
        .put("unmatched_camera_ordinals", value.unmatchedCameraOrdinals.toJsonIntArray())
        .put("unmatched_video_ordinals", value.unmatchedVideoOrdinals.toJsonIntArray())
        .put("evidence", value.evidence.toJsonArray())

    private fun candidateFromJson(value: JSONObject) = AssociationCandidate(
        candidateId = value.getString("candidate_id"),
        cameraStartOrdinal = value.getInt("camera_start_ordinal"),
        videoStartOrdinal = value.getInt("video_start_ordinal"),
        matchedObservationCount = value.getInt("matched_observation_count"),
        ordinalOffset = value.getInt("ordinal_offset"),
        relativeScore = value.getDouble("relative_score"),
        intervalResidualRmsUs = value.getDouble("interval_residual_rms_us"),
        intervalResidualMedianAbsUs = value.getDouble("interval_residual_median_abs_us"),
        unmatchedCameraOrdinals = value.array("unmatched_camera_ordinals").ints(),
        unmatchedVideoOrdinals = value.array("unmatched_video_ordinals").ints(),
        evidence = value.array("evidence").strings(),
    )

    private fun toJson(value: CameraMp4Association) = JSONObject()
        .put("status", value.status.name)
        .put("identifiability", value.identifiability.name)
        .put("score_semantics", value.scoreSemantics)
        .put("candidates", value.candidates.toJsonArray(::toJson))
        .put("unmatched_camera_ordinals", value.unmatchedCameraOrdinals.toJsonIntArray())
        .put("unmatched_video_ordinals", value.unmatchedVideoOrdinals.toJsonIntArray())
        .put("evidence", value.evidence.toJsonArray())
        .put("missing_evidence_requirements", value.missingEvidenceRequirements.toJsonArray())
        .put("admissible_candidate_count", value.admissibleCandidateCount)
        .put("hypothesis_coverage_status", value.hypothesisCoverageStatus.name)

    private fun associationFromJson(value: JSONObject) = CameraMp4Association(
        status = AssociationStatus.valueOf(value.getString("status")),
        identifiability = AssociationIdentifiability.valueOf(value.getString("identifiability")),
        scoreSemantics = value.getString("score_semantics"),
        candidates = value.array("candidates").objects(::candidateFromJson),
        unmatchedCameraOrdinals = value.array("unmatched_camera_ordinals").ints(),
        unmatchedVideoOrdinals = value.array("unmatched_video_ordinals").ints(),
        evidence = value.array("evidence").strings(),
        missingEvidenceRequirements = value.array("missing_evidence_requirements").strings(),
        admissibleCandidateCount = value.optInt("admissible_candidate_count", value.array("candidates").length()),
        hypothesisCoverageStatus = value.optString("hypothesis_coverage_status", "COMPLETE").let(AssociationHypothesisCoverageStatus::valueOf),
    )

    private fun toJson(value: Gate2Diagnostic) = JSONObject()
        .put("code", value.code)
        .put("severity", value.severity.name)
        .put("message", value.message)
        .putNullable("source_artifact_id", value.sourceArtifactId)
        .putNullable("observation_index", value.observationIndex)

    private fun diagnosticFromJson(value: JSONObject) = Gate2Diagnostic(
        code = value.getString("code"),
        severity = DiagnosticSeverity.valueOf(value.getString("severity")),
        message = value.getString("message"),
        sourceArtifactId = value.nullableString("source_artifact_id"),
        observationIndex = value.nullableLong("observation_index"),
    )

    private fun toJson(value: MissingEvidence) = JSONObject()
        .put("field", value.field)
        .put("reason", value.reason.name)
        .putNullable("detail", value.detail)

    private fun missingFromJson(value: JSONObject) = MissingEvidence(
        field = value.getString("field"),
        reason = MissingEvidenceReason.valueOf(value.getString("reason")),
        detail = value.nullableString("detail"),
    )

    private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
        put(key, value ?: JSONObject.NULL)

    private fun JSONObject.array(key: String): JSONArray = optJSONArray(key) ?: JSONArray()
    private fun JSONObject.objectOrEmpty(key: String): JSONObject = optJSONObject(key) ?: JSONObject()
    private fun JSONObject.nullableObject(key: String): JSONObject? =
        if (!has(key) || isNull(key)) null else getJSONObject(key)
    private fun JSONObject.nullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key)
    private fun JSONObject.nullableLong(key: String): Long? =
        if (!has(key) || isNull(key)) null else getLong(key)
    private fun JSONObject.nullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else getInt(key)
    private fun JSONObject.nullableDouble(key: String): Double? =
        if (!has(key) || isNull(key)) null else getDouble(key)

    private fun Map<String, String>.toJsonObject() = JSONObject().also { objectValue ->
        forEach { (key, value) -> objectValue.put(key, value) }
    }

    private fun JSONObject.toStringMap(): Map<String, String> = linkedMapOf<String, String>().also { result ->
        keys().forEach { key -> result[key] = getString(key) }
    }

    private fun List<String>.toJsonArray() = JSONArray().also { array -> forEach(array::put) }
    private fun List<Int>.toJsonIntArray() = JSONArray().also { array -> forEach(array::put) }
    private fun <T> List<T>.toJsonArray(mapper: (T) -> JSONObject) =
        JSONArray().also { array -> forEach { array.put(mapper(it)) } }
    private fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)
    private fun JSONArray.ints(): List<Int> = (0 until length()).map(::getInt)
    private fun <T> JSONArray.objects(mapper: (JSONObject) -> T): List<T> =
        (0 until length()).map { mapper(getJSONObject(it)) }
}
