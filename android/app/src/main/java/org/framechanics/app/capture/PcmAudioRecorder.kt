package org.framechanics.app.capture

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.os.Process
import android.os.SystemClock
import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.contract.CaptureCapabilityPolicy
import org.framechanics.app.contract.MissingField
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.diagnostics.TimestampDiagnosticsAccumulator
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

sealed interface AudioStartResult {
    data class Started(val initialRecord: AudioStreamRecord) : AudioStartResult
    data class Failed(val record: AudioStreamRecord) : AudioStartResult
}

data class AudioStopResult(
    val record: AudioStreamRecord,
    val stoppedCleanly: Boolean,
)

class PcmAudioRecorder(private val context: Context) {
    private val running = AtomicBoolean(false)
    private val framesCaptured = AtomicLong(0)
    private val timestampCount = AtomicLong(0)
    private var timestampDiagnostics = TimestampDiagnosticsAccumulator(expectedMonotonic = true)
    private val observedEffects = linkedSetOf<String>()
    private val activeConfiguration = linkedMapOf<String, String>()
    private val missingFields = mutableListOf<MissingField>()

    private var audioRecord: AudioRecord? = null
    private var captureThread: Thread? = null
    private var callbackExecutor: ExecutorService? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private var timestampWriter: JsonLinesWriter? = null
    private var configurationWriter: JsonLinesWriter? = null
    private var selectedSourceName: String? = null
    private var fallbackReason: String? = null
    private var unprocessedCapability: Boolean? = null
    private var configuredSampleRate = 0
    private var configuredChannelCount = 0
    private var processingStatus = "UNKNOWN"
    @Volatile private var terminalError: String? = null

    @SuppressLint("MissingPermission")
    fun start(
        pcmFile: File,
        timestampFile: File,
        configurationFile: File,
    ): AudioStartResult {
        check(!running.get()) { "Audio capture already running" }
        resetState()
        val audioManager = context.getSystemService(AudioManager::class.java)
        unprocessedCapability = audioManager
            .getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)
            ?.toBooleanStrictOrNull()

        val sourcePlan = CaptureCapabilityPolicy.audioSourcePlan(unprocessedCapability)
        missingFields += sourcePlan.missingFields
        val candidates = sourcePlan.candidateNames.map { name ->
            SourceCandidate(
                name,
                when (name) {
                    "UNPROCESSED" -> MediaRecorder.AudioSource.UNPROCESSED
                    "VOICE_RECOGNITION" -> MediaRecorder.AudioSource.VOICE_RECOGNITION
                    else -> MediaRecorder.AudioSource.MIC
                },
            )
        }

        val selected = candidates.firstNotNullOfOrNull { candidate ->
            SAMPLE_RATES.firstNotNullOfOrNull { rate -> createAudioRecord(candidate, rate) }
        }
        if (selected == null) {
            return AudioStartResult.Failed(
                unavailableRecord(
                    AbsenceReason.CAPTURE_INITIALIZATION_FAILED,
                    "No tested PCM source/sample-rate configuration initialized",
                ),
            )
        }

        audioRecord = selected.record
        selectedSourceName = selected.candidate.name
        configuredSampleRate = selected.record.sampleRate
        configuredChannelCount = selected.record.channelCount
        fallbackReason = when (selected.candidate.name) {
            "UNPROCESSED" -> null
            "VOICE_RECOGNITION" -> if (unprocessedCapability == true) {
                "UNPROCESSED_INITIALIZATION_FAILED"
            } else {
                "UNPROCESSED_CAPABILITY_NOT_REPORTED_SUPPORTED"
            }
            else -> "UNPROCESSED_AND_VOICE_RECOGNITION_UNAVAILABLE"
        }
        processingStatus = when (selected.candidate.name) {
            "UNPROCESSED" -> "UNPROCESSED_SOURCE_SUPPORTED_AND_SELECTED_PROCESSING_NOT_CALIBRATED"
            "VOICE_RECOGNITION" -> "DOCUMENTED_LOW_PROCESSING_FALLBACK_PROCESSING_NOT_CALIBRATED"
            else -> "MIC_FALLBACK_PROCESSING_UNKNOWN"
        }

        timestampWriter = JsonLinesWriter(timestampFile)
        configurationWriter = JsonLinesWriter(configurationFile)
        val record = selected.record
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("AudioRecord did not enter RECORDSTATE_RECORDING")
            }
        } catch (error: Throwable) {
            terminalError = error.message ?: error.javaClass.simpleName
            closeResources()
            return AudioStartResult.Failed(
                unavailableRecord(AbsenceReason.CAPTURE_START_FAILED, terminalError!!),
            )
        }

        registerConfigurationCallback(record)
        snapshotActiveConfiguration(record, "CAPTURE_STARTED")
        running.set(true)
        captureThread = Thread(
            { captureLoop(record, pcmFile) },
            "framechanics-audio-capture",
        ).also { it.start() }

        return AudioStartResult.Started(buildRecord(StreamAvailability.CAPTURED))
    }

    fun stop(): AudioStopResult {
        val record = audioRecord
        if (record == null) {
            return AudioStopResult(
                unavailableRecord(AbsenceReason.NOT_RECORDED, "Audio capture was not started"),
                stoppedCleanly = false,
            )
        }
        running.set(false)
        var clean = true
        runCatching {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
        }.onFailure {
            clean = false
            terminalError = "Audio stop failed: ${it.message}"
        }
        captureThread?.join(STOP_JOIN_TIMEOUT_MILLIS)
        if (captureThread?.isAlive == true) {
            clean = false
            terminalError = "Audio capture thread did not stop before timeout"
        }
        snapshotActiveConfiguration(record, "CAPTURE_STOPPED")
        closeResources()
        val availability = if (clean && terminalError == null) {
            StreamAvailability.CAPTURED
        } else {
            StreamAvailability.PARTIAL
        }
        return AudioStopResult(buildRecord(availability), clean && terminalError == null)
    }

    private fun captureLoop(record: AudioRecord, pcmFile: File) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val shortBuffer = ShortArray(FRAMES_PER_READ)
        val byteBuffer = ByteArray(FRAMES_PER_READ * BYTES_PER_SAMPLE)
        try {
            BufferedOutputStream(FileOutputStream(pcmFile, false), AUDIO_FILE_BUFFER_BYTES).use { output ->
                while (running.get()) {
                    val read = record.read(
                        shortBuffer,
                        0,
                        shortBuffer.size,
                        AudioRecord.READ_BLOCKING,
                    )
                    val completionBootNanos = SystemClock.elapsedRealtimeNanos()
                    if (read < 0) {
                        terminalError = "AudioRecord.read returned $read"
                        running.set(false)
                        break
                    }
                    if (read == 0) continue
                    encodeLittleEndian(shortBuffer, read, byteBuffer)
                    output.write(byteBuffer, 0, read * BYTES_PER_SAMPLE)
                    val firstFrame = framesCaptured.getAndAdd(read.toLong())
                    writeTimestampEvidence(record, firstFrame, read, completionBootNanos)
                }
                output.flush()
            }
        } catch (error: Throwable) {
            terminalError = "Audio write failed: ${error.message ?: error.javaClass.simpleName}"
            running.set(false)
        }
    }

    private fun writeTimestampEvidence(
        record: AudioRecord,
        firstWrittenFrame: Long,
        frameCount: Int,
        readCompletionBootNanos: Long,
    ) {
        val audioTimestamp = AudioTimestamp()
        val timestampStatus = record.getTimestamp(audioTimestamp, AudioTimestamp.TIMEBASE_BOOTTIME)
        val line = JSONObject()
            .put("record_type", "AUDIO_READ_TIMESTAMP")
            .put("first_written_frame_position", firstWrittenFrame)
            .put("frame_count", frameCount)
            .put("read_completion_elapsed_realtime_nanos", readCompletionBootNanos)
            .put("audio_timestamp_status", timestampStatus)
            .put("audio_timestamp_timebase", "TIMEBASE_BOOTTIME")
        if (timestampStatus == AudioRecord.SUCCESS) {
            line.put("audio_frame_position", audioTimestamp.framePosition)
            line.put("estimated_capture_time_nanos", audioTimestamp.nanoTime)
            timestampDiagnostics.observe(audioTimestamp.nanoTime)
            timestampCount.incrementAndGet()
        } else {
            line.put("audio_frame_position", JSONObject.NULL)
            line.put("estimated_capture_time_nanos", JSONObject.NULL)
        }
        timestampWriter?.write(line)
    }

    private fun registerConfigurationCallback(record: AudioRecord) {
        callbackExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "framechanics-audio-config")
        }
        recordingCallback = object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                    snapshotActiveConfiguration(record, "CONFIGURATION_CHANGED")
                }
            }
        record.registerAudioRecordingCallback(callbackExecutor!!, recordingCallback!!)
    }

    private fun snapshotActiveConfiguration(record: AudioRecord, reason: String) {
        val config = runCatching { record.activeRecordingConfiguration }.getOrNull()
        val objectValue = JSONObject()
            .put("record_type", "AUDIO_CONFIGURATION")
            .put("reason", reason)
            .put("elapsed_realtime_nanos", SystemClock.elapsedRealtimeNanos())
        if (config == null) {
            objectValue.put("availability", "NOT_REPORTED")
        } else {
            val effects = config.effects.map { descriptor ->
                "${descriptor.name}|${descriptor.implementor}|${descriptor.uuid}"
            }
            synchronized(observedEffects) { observedEffects += effects }
            synchronized(activeConfiguration) {
                activeConfiguration["client_silenced"] = config.isClientSilenced.toString()
                activeConfiguration["client_sample_rate_hz"] = config.clientFormat.sampleRate.toString()
                activeConfiguration["device_sample_rate_hz"] = config.format.sampleRate.toString()
                activeConfiguration["client_channel_count"] = config.clientFormat.channelCount.toString()
                activeConfiguration["device_channel_count"] = config.format.channelCount.toString()
                activeConfiguration["client_encoding"] = config.clientFormat.encoding.toString()
                activeConfiguration["device_encoding"] = config.format.encoding.toString()
                activeConfiguration["audio_device"] = config.audioDevice?.let {
                    "id=${it.id},type=${it.type},product=${it.productName}"
                } ?: "NOT_REPORTED"
            }
            objectValue
                .put("availability", "REPORTED")
                .put("client_silenced", config.isClientSilenced)
                .put("client_format", audioFormatJson(config.clientFormat))
                .put("device_format", audioFormatJson(config.format))
                .put("active_effects", JSONArray(effects))
                .put("client_effects", JSONArray(config.clientEffects.map { it.name }))
                .put(
                    "audio_device",
                    synchronized(activeConfiguration) { activeConfiguration.getValue("audio_device") },
                )
        }
        runCatching { configurationWriter?.write(objectValue) }
    }

    private fun audioFormatJson(format: AudioFormat) = JSONObject()
        .put("sample_rate_hz", format.sampleRate)
        .put("channel_count", format.channelCount)
        .put("channel_mask", format.channelMask)
        .put("channel_index_mask", format.channelIndexMask)
        .put("encoding", format.encoding)

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(candidate: SourceCandidate, sampleRate: Int): SelectedRecord? {
        val minimum = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minimum <= 0) return null
        return runCatching {
            val record = AudioRecord.Builder()
                .setAudioSource(candidate.id)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minimum * 2, FRAMES_PER_READ * BYTES_PER_SAMPLE * 4))
                .build()
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                null
            } else {
                SelectedRecord(candidate, record)
            }
        }.getOrNull()
    }

    private fun buildRecord(availability: StreamAvailability): AudioStreamRecord = AudioStreamRecord(
        availability = availability,
        selectedSource = selectedSourceName,
        fallbackReason = fallbackReason,
        unprocessedCapabilityReported = unprocessedCapability,
        processingStatus = if (observedEffects.isEmpty()) {
            processingStatus
        } else {
            "$processingStatus;ACTIVE_EFFECTS_REPORTED"
        },
        configuredSampleRateHz = configuredSampleRate.takeIf { it > 0 },
        channelCount = configuredChannelCount.takeIf { it > 0 },
        encoding = "PCM_SIGNED_16",
        byteOrder = "LITTLE_ENDIAN",
        timestampClockDomainId = AUDIO_CLOCK_DOMAIN,
        framesCaptured = framesCaptured.get(),
        timestampRecordCount = timestampCount.get(),
        timestampDiagnostics = timestampDiagnostics.snapshot(),
        activeEffects = synchronized(observedEffects) { observedEffects.toList() },
        activeConfiguration = synchronized(activeConfiguration) { activeConfiguration.toMap() },
        missingFields = missingFields.toList() + if (
            framesCaptured.get() > 0 && timestampCount.get() == 0L
        ) {
            listOf(
                MissingField(
                    "audio_capture_timestamp",
                    AbsenceReason.TIMESTAMP_NOT_AVAILABLE,
                    "AudioRecord returned no successful AudioTimestamp during capture",
                ),
            )
        } else {
            emptyList()
        },
        error = terminalError,
    )

    private fun unavailableRecord(reason: AbsenceReason, detail: String) = AudioStreamRecord(
        availability = StreamAvailability.ABSENT,
        unprocessedCapabilityReported = unprocessedCapability,
        missingFields = missingFields + MissingField("audio_stream", reason, detail),
        error = detail,
    )

    private fun closeResources() {
        recordingCallback?.let { callback ->
            runCatching { audioRecord?.unregisterAudioRecordingCallback(callback) }
        }
        callbackExecutor?.shutdownNow()
        runCatching { timestampWriter?.close() }
        runCatching { configurationWriter?.close() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        timestampWriter = null
        configurationWriter = null
        callbackExecutor = null
        recordingCallback = null
        captureThread = null
    }

    private fun resetState() {
        framesCaptured.set(0)
        timestampCount.set(0)
        timestampDiagnostics = TimestampDiagnosticsAccumulator(expectedMonotonic = true)
        synchronized(observedEffects) { observedEffects.clear() }
        synchronized(activeConfiguration) { activeConfiguration.clear() }
        missingFields.clear()
        terminalError = null
        selectedSourceName = null
        fallbackReason = null
        configuredSampleRate = 0
        configuredChannelCount = 0
        processingStatus = "UNKNOWN"
    }

    private fun encodeLittleEndian(source: ShortArray, count: Int, destination: ByteArray) {
        for (index in 0 until count) {
            val value = source[index].toInt()
            destination[index * 2] = (value and 0xff).toByte()
            destination[index * 2 + 1] = ((value ushr 8) and 0xff).toByte()
        }
    }

    private data class SourceCandidate(val name: String, val id: Int)
    private data class SelectedRecord(val candidate: SourceCandidate, val record: AudioRecord)

    companion object {
        const val AUDIO_CLOCK_DOMAIN = "audio_frame_capture_boottime"
        private val SAMPLE_RATES = listOf(48_000, 44_100)
        private const val FRAMES_PER_READ = 2_048
        private const val BYTES_PER_SAMPLE = 2
        private const val AUDIO_FILE_BUFFER_BYTES = 256 * 1024
        private const val STOP_JOIN_TIMEOUT_MILLIS = 3_000L
    }
}
