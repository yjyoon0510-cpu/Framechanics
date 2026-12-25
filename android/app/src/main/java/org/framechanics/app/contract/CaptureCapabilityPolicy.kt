package org.framechanics.app.contract

data class AudioSourcePlan(
    val candidateNames: List<String>,
    val missingFields: List<MissingField>,
)

object CaptureCapabilityPolicy {
    fun audioSourcePlan(unprocessedCapabilityReported: Boolean?): AudioSourcePlan {
        val missing = if (unprocessedCapabilityReported == true) {
            emptyList()
        } else {
            listOf(
                MissingField(
                    field = "audio_source.UNPROCESSED",
                    reason = AbsenceReason.PREFERRED_CONFIGURATION_UNSUPPORTED,
                    detail = "PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED was not true",
                ),
            )
        }
        return AudioSourcePlan(
            candidateNames = buildList {
                if (unprocessedCapabilityReported == true) add("UNPROCESSED")
                add("VOICE_RECOGNITION")
                add("MIC")
            },
            missingFields = missing,
        )
    }

    fun microphonePermissionDenied() = AudioStreamRecord(
        availability = StreamAvailability.ABSENT,
        missingFields = listOf(
            MissingField(
                "microphone_permission",
                AbsenceReason.PERMISSION_DENIED,
                "Video and available IMU streams continue without audio",
            ),
        ),
        processingStatus = "AUDIO_UNAVAILABLE_PERMISSION_DENIED",
    )

    fun missingSensor(
        androidSensorType: Int,
        streamId: String,
        sensorType: String,
        unit: String,
        clockDomainId: String,
    ) = SensorStreamRecord(
        streamId = streamId,
        sensorType = sensorType,
        availability = StreamAvailability.ABSENT,
        unit = unit,
        clockDomainId = clockDomainId,
        absence = MissingField(
            "sensor_stream",
            AbsenceReason.SENSOR_ABSENT,
            "SensorManager reports no default sensor for Android type $androidSensorType",
        ),
    )
}
