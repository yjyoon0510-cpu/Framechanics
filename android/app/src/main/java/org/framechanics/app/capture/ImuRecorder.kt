package org.framechanics.app.capture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.MissingField
import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.diagnostics.TimestampDiagnosticsAccumulator
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class ImuStopResult(
    val streams: List<SensorStreamRecord>,
    val stoppedCleanly: Boolean,
)

class ImuRecorder(private val context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val sensors = linkedMapOf<Int, Sensor?>()
    private val writers = ConcurrentHashMap<Int, JsonLinesWriter>()
    private val diagnostics = ConcurrentHashMap<Int, TimestampDiagnosticsAccumulator>()
    private val counts = ConcurrentHashMap<Int, AtomicLong>()
    private val errors = ConcurrentHashMap<Int, String>()
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private var started = false

    fun start(filesBySensorType: Map<Int, File>): List<SensorStreamRecord> {
        check(!started) { "IMU recording already started" }
        sensors[Sensor.TYPE_ACCELEROMETER] = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        sensors[Sensor.TYPE_GYROSCOPE] = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        handlerThread = HandlerThread("framechanics-imu-capture").also { it.start() }
        handler = Handler(handlerThread!!.looper)

        val initial = mutableListOf<SensorStreamRecord>()
        for ((type, sensor) in sensors) {
            val specification = specification(type)
            val file = filesBySensorType[type]
            if (sensor == null) {
                initial += absentRecord(type, AbsenceReason.SENSOR_ABSENT, "SensorManager returned no default sensor")
                continue
            }
            if (file == null) {
                initial += absentRecord(type, AbsenceReason.STORAGE_UNAVAILABLE, "No artifact file allocated")
                continue
            }
            val writer = JsonLinesWriter(file)
            writers[type] = writer
            diagnostics[type] = TimestampDiagnosticsAccumulator(
                expectedMonotonic = true,
                discontinuityThresholdNanos = DISCONTINUITY_THRESHOLD_NANOS,
            )
            counts[type] = AtomicLong(0)
            val registered = sensorManager.registerListener(
                this,
                sensor,
                SensorManager.SENSOR_DELAY_FASTEST,
                0,
                handler,
            )
            if (!registered) {
                writer.close()
                writers.remove(type)
                initial += absentRecord(
                    type,
                    AbsenceReason.CAPTURE_START_FAILED,
                    "SensorManager.registerListener returned false",
                )
            } else {
                writer.write(
                    JSONObject()
                        .put("record_type", "SENSOR_STREAM_HEADER")
                        .put("sensor_type", specification.name)
                        .put("sensor_android_type", sensor.type)
                        .put("sensor_name", sensor.name)
                        .put("sensor_vendor", sensor.vendor)
                        .put("sensor_version", sensor.version)
                        .put("sensor_id", sensor.id)
                        .put("unit", specification.unit)
                        .put("coordinate_frame", "ANDROID_DEVICE_SENSOR_AXES")
                        .put("clock_domain_id", IMU_CLOCK_DOMAIN)
                        .put("timestamp_unit", "NANOSECOND")
                        .put("requested_sampling_period", "SENSOR_DELAY_FASTEST")
                        .put("reported_min_delay_us", sensor.minDelay)
                        .put("reported_max_delay_us", sensor.maxDelay)
                        .put("reported_resolution", sensor.resolution)
                        .put("reported_maximum_range", sensor.maximumRange)
                        .put("fifo_max_event_count", sensor.fifoMaxEventCount),
                )
                initial += recordFor(type, StreamAvailability.CAPTURED)
            }
        }
        started = true
        return initial
    }

    fun stop(): ImuStopResult {
        if (!started) {
            return ImuStopResult(
                listOf(
                    absentRecord(Sensor.TYPE_ACCELEROMETER, AbsenceReason.NOT_RECORDED, "IMU capture not started"),
                    absentRecord(Sensor.TYPE_GYROSCOPE, AbsenceReason.NOT_RECORDED, "IMU capture not started"),
                ),
                stoppedCleanly = false,
            )
        }
        sensorManager.unregisterListener(this)
        var clean = true
        for ((type, writer) in writers) {
            runCatching { writer.close() }.onFailure {
                clean = false
                errors[type] = "Sensor artifact close failed: ${it.message}"
            }
        }
        handlerThread?.quitSafely()
        handlerThread?.join(STOP_JOIN_TIMEOUT_MILLIS)
        if (handlerThread?.isAlive == true) clean = false
        val result = sensors.keys.map { type ->
            if (sensors[type] == null || !writers.containsKey(type)) {
                absentRecord(
                    type,
                    if (sensors[type] == null) AbsenceReason.SENSOR_ABSENT else AbsenceReason.CAPTURE_START_FAILED,
                    errors[type] ?: "Sensor stream unavailable",
                )
            } else {
                recordFor(
                    type,
                    if (errors[type] == null) StreamAvailability.CAPTURED else StreamAvailability.PARTIAL,
                )
            }
        }
        writers.clear()
        handler = null
        handlerThread = null
        started = false
        return ImuStopResult(result, clean && errors.isEmpty())
    }

    override fun onSensorChanged(event: SensorEvent) {
        val writer = writers[event.sensor.type] ?: return
        diagnostics[event.sensor.type]?.observe(event.timestamp)
        counts[event.sensor.type]?.incrementAndGet()
        runCatching {
            writer.write(
                JSONObject()
                    .put("record_type", "SENSOR_EVENT")
                    .put("native_timestamp_nanos", event.timestamp)
                    .put("clock_domain_id", IMU_CLOCK_DOMAIN)
                    .put("accuracy", event.accuracy)
                    .put("values", JSONArray(event.values.toList()))
                    .put(
                        "first_event_after_discontinuity",
                        if (Build.VERSION.SDK_INT >= 33) event.firstEventAfterDiscontinuity else JSONObject.NULL,
                    ),
            )
        }.onFailure {
            errors[event.sensor.type] = "Sensor write failed: ${it.message}"
            sensorManager.unregisterListener(this, event.sensor)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        runCatching {
            writers[sensor.type]?.write(
                JSONObject()
                    .put("record_type", "SENSOR_ACCURACY_CHANGED")
                    .put("sensor_android_type", sensor.type)
                    .put("accuracy", accuracy),
            )
        }
    }

    private fun recordFor(type: Int, availability: StreamAvailability): SensorStreamRecord {
        val sensor = sensors[type]
        val specification = specification(type)
        val timestampSnapshot = diagnostics[type]?.snapshot()
            ?: org.framechanics.app.contract.TimestampDiagnostics(expectedMonotonic = true)
        val sampleCount = counts[type]?.get() ?: 0
        val durationNanos = timestampSnapshot.firstTimestamp?.let { first ->
            timestampSnapshot.lastTimestamp?.minus(first)
        }
        val observedRateHz = if (sampleCount > 1 && durationNanos != null && durationNanos > 0) {
            (sampleCount - 1).toDouble() * 1_000_000_000.0 / durationNanos
        } else {
            null
        }
        return SensorStreamRecord(
            streamId = specification.streamId,
            sensorType = specification.name,
            availability = availability,
            sensorName = sensor?.name,
            sensorVendor = sensor?.vendor,
            sensorVersion = sensor?.version,
            sensorId = sensor?.id,
            unit = specification.unit,
            clockDomainId = IMU_CLOCK_DOMAIN,
            requestedSamplingPeriodUs = 0,
            reportedMinimumDelayUs = sensor?.minDelay,
            reportedResolution = sensor?.resolution,
            reportedMaximumRange = sensor?.maximumRange,
            sampleCount = sampleCount,
            observedSampleRateHz = observedRateHz,
            timestampDiagnostics = timestampSnapshot,
            error = errors[type],
        )
    }

    private fun absentRecord(type: Int, reason: AbsenceReason, detail: String): SensorStreamRecord {
        val specification = specification(type)
        return SensorStreamRecord(
            streamId = specification.streamId,
            sensorType = specification.name,
            availability = StreamAvailability.ABSENT,
            unit = specification.unit,
            clockDomainId = IMU_CLOCK_DOMAIN,
            absence = MissingField("sensor_stream", reason, detail),
            error = detail,
        )
    }

    private fun specification(type: Int): SensorSpecification = when (type) {
        Sensor.TYPE_ACCELEROMETER -> SensorSpecification(
            "imu_accelerometer",
            "ACCELEROMETER",
            "METRE_PER_SECOND_SQUARED",
        )
        Sensor.TYPE_GYROSCOPE -> SensorSpecification(
            "imu_gyroscope",
            "GYROSCOPE",
            "RADIAN_PER_SECOND",
        )
        else -> error("Unsupported Gate 1 sensor type: $type")
    }

    private data class SensorSpecification(
        val streamId: String,
        val name: String,
        val unit: String,
    )

    companion object {
        const val IMU_CLOCK_DOMAIN = "android_sensor_elapsed_realtime_nanos"
        private const val DISCONTINUITY_THRESHOLD_NANOS = 250_000_000L
        private const val STOP_JOIN_TIMEOUT_MILLIS = 2_000L
    }
}
