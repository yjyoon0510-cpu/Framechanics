package org.framechanics.app.contract

import org.json.JSONArray
import org.json.JSONObject

class UnsupportedSchemaVersionException(version: String) :
    IllegalArgumentException("Unsupported session schema version: $version")

object ManifestJsonCodec {
    fun encode(manifest: SessionManifest): String = toJson(manifest).toString(2)

    fun decode(json: String): SessionManifest {
        val root = JSONObject(json)
        val schemaName = root.getString("schema_name")
        require(schemaName == SESSION_SCHEMA_NAME) { "Unexpected schema: $schemaName" }
        val version = root.getString("schema_version")
        val major = version.substringBefore('.').toIntOrNull()
            ?: throw UnsupportedSchemaVersionException(version)
        if (major != SESSION_SCHEMA_VERSION.substringBefore('.').toInt()) {
            throw UnsupportedSchemaVersionException(version)
        }
        return SessionManifest(
            schemaName = schemaName,
            schemaVersion = version,
            sessionId = root.getString("session_id"),
            lifecycleState = SessionLifecycleState.valueOf(root.getString("lifecycle_state")),
            createdWallTimeEpochMillis = root.getLong("created_wall_time_epoch_millis"),
            sessionTimeOrigin = root.getString("session_time_origin"),
            storageLocation = root.getString("storage_location"),
            deviceProvenance = deviceFromJson(root.getJSONObject("device_provenance")),
            mediaProvenance = root.nullableString("media_provenance")
                ?.let(SessionMediaProvenance::valueOf)
                ?: SessionMediaProvenance.CAMERA2_CAPTURE,
            validationStatus = ValidationStatus.valueOf(root.getString("validation_status")),
            clockDomains = root.array("clock_domains").objects(::clockFromJson),
            clockRelations = root.array("clock_relations").objects(::clockRelationFromJson),
            artifacts = root.array("artifacts").objects(::artifactFromJson),
            video = videoFromJson(root.getJSONObject("video")),
            audio = audioFromJson(root.getJSONObject("audio")),
            sensors = root.array("sensors").objects(::sensorFromJson),
            capabilityProbes = root.objectOrEmpty("capability_probes").toStringMap(),
            fallbacks = root.array("fallbacks").strings(),
            warnings = root.array("warnings").strings(),
            interruptions = root.array("interruptions").strings(),
            errors = root.array("errors").strings(),
            finalizedWallTimeEpochMillis = root.nullableLong("finalized_wall_time_epoch_millis"),
        )
    }

    private fun toJson(value: SessionManifest): JSONObject = JSONObject()
        .put("schema_name", value.schemaName)
        .put("schema_version", value.schemaVersion)
        .put("session_id", value.sessionId)
        .put("lifecycle_state", value.lifecycleState.name)
        .put("created_wall_time_epoch_millis", value.createdWallTimeEpochMillis)
        .put("session_time_origin", value.sessionTimeOrigin)
        .put("storage_location", value.storageLocation)
        .put("device_provenance", toJson(value.deviceProvenance))
        .put("media_provenance", value.mediaProvenance.name)
        .put("validation_status", value.validationStatus.name)
        .put("clock_domains", value.clockDomains.toJsonArray(::toJson))
        .put("clock_relations", value.clockRelations.toJsonArray(::toJson))
        .put("artifacts", value.artifacts.toJsonArray(::toJson))
        .put("video", toJson(value.video))
        .put("audio", toJson(value.audio))
        .put("sensors", value.sensors.toJsonArray(::toJson))
        .put("capability_probes", value.capabilityProbes.toJsonObject())
        .put("fallbacks", value.fallbacks.toJsonArray())
        .put("warnings", value.warnings.toJsonArray())
        .put("interruptions", value.interruptions.toJsonArray())
        .put("errors", value.errors.toJsonArray())
        .putNullable("finalized_wall_time_epoch_millis", value.finalizedWallTimeEpochMillis)

    private fun toJson(value: DeviceProvenance): JSONObject = JSONObject()
        .put("app_version_name", value.appVersionName)
        .put("app_version_code", value.appVersionCode)
        .put("build_type", value.buildType)
        .put("manufacturer", value.manufacturer)
        .put("model", value.model)
        .put("device", value.device)
        .put("product", value.product)
        .put("os_release", value.osRelease)
        .put("sdk_int", value.sdkInt)

    private fun deviceFromJson(value: JSONObject) = DeviceProvenance(
        appVersionName = value.getString("app_version_name"),
        appVersionCode = value.getLong("app_version_code"),
        buildType = value.getString("build_type"),
        manufacturer = value.getString("manufacturer"),
        model = value.getString("model"),
        device = value.getString("device"),
        product = value.getString("product"),
        osRelease = value.getString("os_release"),
        sdkInt = value.getInt("sdk_int"),
    )

    private fun toJson(value: ClockDomainRecord): JSONObject = JSONObject()
        .put("clock_domain_id", value.clockDomainId)
        .put("source", value.source)
        .put("native_unit", value.nativeUnit)
        .put("timestamp_semantics", value.timestampSemantics)
        .putNullable("resolution_nanos", value.resolutionNanos)
        .putNullable("monotonic", value.monotonic)
        .putNullable("underlying_timebase", value.underlyingTimebase)
        .put("uncertainty", value.uncertainty)

    private fun clockFromJson(value: JSONObject) = ClockDomainRecord(
        clockDomainId = value.getString("clock_domain_id"),
        source = value.getString("source"),
        nativeUnit = value.getString("native_unit"),
        timestampSemantics = value.getString("timestamp_semantics"),
        resolutionNanos = value.nullableLong("resolution_nanos"),
        monotonic = value.nullableBoolean("monotonic"),
        underlyingTimebase = value.nullableString("underlying_timebase"),
        uncertainty = value.getString("uncertainty"),
    )

    private fun toJson(value: ClockRelationRecord): JSONObject = JSONObject()
        .put("left_clock_domain_id", value.leftClockDomainId)
        .put("right_clock_domain_id", value.rightClockDomainId)
        .put("state", value.state.name)
        .putNullable("documented_basis", value.documentedBasis)
        .putNullable("known_offset_nanos", value.knownOffsetNanos)
        .putNullable("measured_offset_nanos", value.measuredOffsetNanos)
        .putNullable("measured_drift_ppm", value.measuredDriftPpm)
        .put("uncertainty", value.uncertainty)
        .put("mapping_applied", value.mappingApplied)

    private fun clockRelationFromJson(value: JSONObject) = ClockRelationRecord(
        leftClockDomainId = value.getString("left_clock_domain_id"),
        rightClockDomainId = value.getString("right_clock_domain_id"),
        state = ClockRelationState.valueOf(value.getString("state")),
        documentedBasis = value.nullableString("documented_basis"),
        knownOffsetNanos = value.nullableLong("known_offset_nanos"),
        measuredOffsetNanos = value.nullableLong("measured_offset_nanos"),
        measuredDriftPpm = value.nullableDouble("measured_drift_ppm"),
        uncertainty = value.getString("uncertainty"),
        mappingApplied = value.getBoolean("mapping_applied"),
    )

    private fun toJson(value: ArtifactRecord): JSONObject = JSONObject()
        .put("artifact_id", value.artifactId)
        .put("role", value.role)
        .put("type", value.type)
        .put("relative_path", value.relativePath)
        .put("media_type", value.mediaType)
        .put("format", value.format)
        .putNullable("byte_length", value.byteLength)
        .putNullable("sha256", value.sha256)
        .put("state", value.state.name)
        .put("immutable", value.immutable)
        .putNullable("read_only_applied", value.readOnlyApplied)
        .put("created_by", value.createdBy)
        .putNullable("error", value.error)

    private fun artifactFromJson(value: JSONObject) = ArtifactRecord(
        artifactId = value.getString("artifact_id"),
        role = value.getString("role"),
        type = value.getString("type"),
        relativePath = value.getString("relative_path"),
        mediaType = value.getString("media_type"),
        format = value.getString("format"),
        byteLength = value.nullableLong("byte_length"),
        sha256 = value.nullableString("sha256"),
        state = ArtifactState.valueOf(value.getString("state")),
        immutable = value.getBoolean("immutable"),
        readOnlyApplied = value.nullableBoolean("read_only_applied"),
        createdBy = value.getString("created_by"),
        error = value.nullableString("error"),
    )

    private fun toJson(value: MissingField): JSONObject = JSONObject()
        .put("field", value.field)
        .put("reason", value.reason.name)
        .putNullable("detail", value.detail)

    private fun missingFromJson(value: JSONObject) = MissingField(
        field = value.getString("field"),
        reason = AbsenceReason.valueOf(value.getString("reason")),
        detail = value.nullableString("detail"),
    )

    private fun toJson(value: TimestampDiagnostics): JSONObject = JSONObject()
        .put("sample_count", value.sampleCount)
        .putNullable("first_timestamp", value.firstTimestamp)
        .putNullable("last_timestamp", value.lastTimestamp)
        .put("reversal_count", value.reversalCount)
        .put("duplicate_count", value.duplicateCount)
        .put("discontinuity_count", value.discontinuityCount)
        .putNullable("expected_monotonic", value.expectedMonotonic)

    private fun diagnosticsFromJson(value: JSONObject) = TimestampDiagnostics(
        sampleCount = value.getLong("sample_count"),
        firstTimestamp = value.nullableLong("first_timestamp"),
        lastTimestamp = value.nullableLong("last_timestamp"),
        reversalCount = value.getLong("reversal_count"),
        duplicateCount = value.getLong("duplicate_count"),
        discontinuityCount = value.getLong("discontinuity_count"),
        expectedMonotonic = value.nullableBoolean("expected_monotonic"),
    )

    private fun toJson(value: CameraCapabilityRecord): JSONObject = JSONObject()
        .put("camera_id", value.cameraId)
        .put("lens_facing", value.lensFacing)
        .put("hardware_level", value.hardwareLevel)
        .put("sensor_timestamp_source", value.sensorTimestampSource)
        .putNullable("sensor_orientation_degrees", value.sensorOrientationDegrees)
        .put("static_values", value.staticValues.toJsonObject())
        .put("missing_fields", value.missingFields.toJsonArray(::toJson))

    private fun cameraCapabilityFromJson(value: JSONObject) = CameraCapabilityRecord(
        cameraId = value.getString("camera_id"),
        lensFacing = value.getString("lens_facing"),
        hardwareLevel = value.getString("hardware_level"),
        sensorTimestampSource = value.getString("sensor_timestamp_source"),
        sensorOrientationDegrees = value.nullableInt("sensor_orientation_degrees"),
        staticValues = value.objectOrEmpty("static_values").toStringMap(),
        missingFields = value.array("missing_fields").objects(::missingFromJson),
    )

    private fun toJson(value: VideoStreamRecord): JSONObject = JSONObject()
        .put("stream_id", value.streamId)
        .put("availability", value.availability.name)
        .putNullable("artifact_id", value.artifactId)
        .putNullable("metadata_artifact_id", value.metadataArtifactId)
        .putNullable("camera_id", value.cameraId)
        .putNullable("requested_width", value.requestedWidth)
        .putNullable("requested_height", value.requestedHeight)
        .putNullable("requested_fps", value.requestedFps)
        .putNullable("requested_bitrate", value.requestedBitrate)
        .putNullable("configured_width", value.configuredWidth)
        .putNullable("configured_height", value.configuredHeight)
        .putNullable("codec", value.codec)
        .putNullable("container", value.container)
        .putNullable("orientation_hint_degrees", value.orientationHintDegrees)
        .putNullable("camera_timestamp_clock_domain_id", value.cameraTimestampClockDomainId)
        .putNullable("container_timestamp_clock_domain_id", value.containerTimestampClockDomainId)
        .put("capture_result_count", value.captureResultCount)
        .put("timestamp_diagnostics", toJson(value.timestampDiagnostics))
        .putNullable("capability", value.capability?.let { capability -> toJson(capability) })
        .put("missing_fields", value.missingFields.toJsonArray(::toJson))
        .putNullable("error", value.error)

    private fun videoFromJson(value: JSONObject) = VideoStreamRecord(
        streamId = value.getString("stream_id"),
        availability = StreamAvailability.valueOf(value.getString("availability")),
        artifactId = value.nullableString("artifact_id"),
        metadataArtifactId = value.nullableString("metadata_artifact_id"),
        cameraId = value.nullableString("camera_id"),
        requestedWidth = value.nullableInt("requested_width"),
        requestedHeight = value.nullableInt("requested_height"),
        requestedFps = value.nullableInt("requested_fps"),
        requestedBitrate = value.nullableInt("requested_bitrate"),
        configuredWidth = value.nullableInt("configured_width"),
        configuredHeight = value.nullableInt("configured_height"),
        codec = value.nullableString("codec"),
        container = value.nullableString("container"),
        orientationHintDegrees = value.nullableInt("orientation_hint_degrees"),
        cameraTimestampClockDomainId = value.nullableString("camera_timestamp_clock_domain_id"),
        containerTimestampClockDomainId = value.nullableString("container_timestamp_clock_domain_id"),
        captureResultCount = value.getLong("capture_result_count"),
        timestampDiagnostics = diagnosticsFromJson(value.getJSONObject("timestamp_diagnostics")),
        capability = value.nullableObject("capability")?.let(::cameraCapabilityFromJson),
        missingFields = value.array("missing_fields").objects(::missingFromJson),
        error = value.nullableString("error"),
    )

    private fun toJson(value: AudioStreamRecord): JSONObject = JSONObject()
        .put("stream_id", value.streamId)
        .put("availability", value.availability.name)
        .putNullable("artifact_id", value.artifactId)
        .putNullable("timestamp_artifact_id", value.timestampArtifactId)
        .putNullable("configuration_artifact_id", value.configurationArtifactId)
        .put("requested_source", value.requestedSource)
        .putNullable("selected_source", value.selectedSource)
        .putNullable("fallback_reason", value.fallbackReason)
        .putNullable("unprocessed_capability_reported", value.unprocessedCapabilityReported)
        .put("processing_status", value.processingStatus)
        .put("requested_sample_rate_hz", value.requestedSampleRateHz)
        .putNullable("configured_sample_rate_hz", value.configuredSampleRateHz)
        .putNullable("channel_count", value.channelCount)
        .putNullable("encoding", value.encoding)
        .put("amplitude_unit", value.amplitudeUnit)
        .putNullable("byte_order", value.byteOrder)
        .putNullable("timestamp_clock_domain_id", value.timestampClockDomainId)
        .put("frames_captured", value.framesCaptured)
        .put("timestamp_record_count", value.timestampRecordCount)
        .put("timestamp_diagnostics", toJson(value.timestampDiagnostics))
        .put("active_effects", value.activeEffects.toJsonArray())
        .put("active_configuration", value.activeConfiguration.toJsonObject())
        .put("missing_fields", value.missingFields.toJsonArray(::toJson))
        .putNullable("error", value.error)

    private fun audioFromJson(value: JSONObject) = AudioStreamRecord(
        streamId = value.getString("stream_id"),
        availability = StreamAvailability.valueOf(value.getString("availability")),
        artifactId = value.nullableString("artifact_id"),
        timestampArtifactId = value.nullableString("timestamp_artifact_id"),
        configurationArtifactId = value.nullableString("configuration_artifact_id"),
        requestedSource = value.getString("requested_source"),
        selectedSource = value.nullableString("selected_source"),
        fallbackReason = value.nullableString("fallback_reason"),
        unprocessedCapabilityReported = value.nullableBoolean("unprocessed_capability_reported"),
        processingStatus = value.getString("processing_status"),
        requestedSampleRateHz = value.getInt("requested_sample_rate_hz"),
        configuredSampleRateHz = value.nullableInt("configured_sample_rate_hz"),
        channelCount = value.nullableInt("channel_count"),
        encoding = value.nullableString("encoding"),
        amplitudeUnit = value.getString("amplitude_unit"),
        byteOrder = value.nullableString("byte_order"),
        timestampClockDomainId = value.nullableString("timestamp_clock_domain_id"),
        framesCaptured = value.getLong("frames_captured"),
        timestampRecordCount = value.getLong("timestamp_record_count"),
        timestampDiagnostics = diagnosticsFromJson(value.getJSONObject("timestamp_diagnostics")),
        activeEffects = value.array("active_effects").strings(),
        activeConfiguration = value.objectOrEmpty("active_configuration").toStringMap(),
        missingFields = value.array("missing_fields").objects(::missingFromJson),
        error = value.nullableString("error"),
    )

    private fun toJson(value: SensorStreamRecord): JSONObject = JSONObject()
        .put("stream_id", value.streamId)
        .put("sensor_type", value.sensorType)
        .put("availability", value.availability.name)
        .putNullable("artifact_id", value.artifactId)
        .putNullable("sensor_name", value.sensorName)
        .putNullable("sensor_vendor", value.sensorVendor)
        .putNullable("sensor_version", value.sensorVersion)
        .putNullable("sensor_id", value.sensorId)
        .put("unit", value.unit)
        .put("coordinate_frame", value.coordinateFrame)
        .put("clock_domain_id", value.clockDomainId)
        .putNullable("requested_sampling_period_us", value.requestedSamplingPeriodUs)
        .putNullable("reported_minimum_delay_us", value.reportedMinimumDelayUs)
        .putNullable("reported_resolution", value.reportedResolution)
        .putNullable("reported_maximum_range", value.reportedMaximumRange)
        .put("sample_count", value.sampleCount)
        .putNullable("observed_sample_rate_hz", value.observedSampleRateHz)
        .put("timestamp_diagnostics", toJson(value.timestampDiagnostics))
        .putNullable("absence", value.absence?.let(::toJson))
        .putNullable("error", value.error)

    private fun sensorFromJson(value: JSONObject) = SensorStreamRecord(
        streamId = value.getString("stream_id"),
        sensorType = value.getString("sensor_type"),
        availability = StreamAvailability.valueOf(value.getString("availability")),
        artifactId = value.nullableString("artifact_id"),
        sensorName = value.nullableString("sensor_name"),
        sensorVendor = value.nullableString("sensor_vendor"),
        sensorVersion = value.nullableInt("sensor_version"),
        sensorId = value.nullableInt("sensor_id"),
        unit = value.getString("unit"),
        coordinateFrame = value.getString("coordinate_frame"),
        clockDomainId = value.getString("clock_domain_id"),
        requestedSamplingPeriodUs = value.nullableInt("requested_sampling_period_us"),
        reportedMinimumDelayUs = value.nullableInt("reported_minimum_delay_us"),
        reportedResolution = value.nullableDouble("reported_resolution")?.toFloat(),
        reportedMaximumRange = value.nullableDouble("reported_maximum_range")?.toFloat(),
        sampleCount = value.getLong("sample_count"),
        observedSampleRateHz = value.nullableDouble("observed_sample_rate_hz"),
        timestampDiagnostics = diagnosticsFromJson(value.getJSONObject("timestamp_diagnostics")),
        absence = value.nullableObject("absence")?.let(::missingFromJson),
        error = value.nullableString("error"),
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

    private fun JSONObject.nullableBoolean(key: String): Boolean? =
        if (!has(key) || isNull(key)) null else getBoolean(key)

    private fun JSONObject.toStringMap(): Map<String, String> {
        val result = linkedMapOf<String, String>()
        keys().forEach { key -> result[key] = getString(key) }
        return result
    }

    private fun Map<String, String>.toJsonObject(): JSONObject {
        val value = JSONObject()
        forEach { (key, item) -> value.put(key, item) }
        return value
    }

    private fun List<String>.toJsonArray(): JSONArray = JSONArray().also { array ->
        forEach(array::put)
    }

    private fun <T> List<T>.toJsonArray(mapper: (T) -> JSONObject): JSONArray =
        JSONArray().also { array -> forEach { array.put(mapper(it)) } }

    private fun JSONArray.strings(): List<String> =
        (0 until length()).map(::getString)

    private fun <T> JSONArray.objects(mapper: (JSONObject) -> T): List<T> =
        (0 until length()).map { mapper(getJSONObject(it)) }
}
