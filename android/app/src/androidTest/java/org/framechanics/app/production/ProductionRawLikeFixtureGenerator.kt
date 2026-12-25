package org.framechanics.app.production

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.contract.CameraCapabilityRecord
import org.framechanics.app.contract.ClockDomainRecord
import org.framechanics.app.contract.ClockRelationRecord
import org.framechanics.app.contract.ClockRelationState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.SensorStreamRecord
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.storage.IntegrityVerifier
import java.io.File
import java.nio.ByteBuffer

/**
 * Development-only raw-session constructor frozen for production_raw_like_v1.
 *
 * This class deliberately writes only raw artifacts and a finalized SessionManifest.  It does
 * not decode media, construct an ObservationIndex, or call any scientific production stage.
 * A campaign runner may invoke [create] only after the separately frozen campaign is authorized.
 */
internal object ProductionRawLikeFixtureGenerator {
    const val ID = "production_raw_like_fixture_generator"
    const val VERSION = "1.0.0"
    private const val WIDTH = 160
    private const val HEIGHT = 120

    enum class VideoBase { CLEAN_SINGLE, MULTI_BODY, OCCLUSION, CAMERA_BODY_AMBIGUITY, CONSTANT_CADENCE_PRESSURE }
    enum class AudioState { ABSENT, VALID_PCM, MALFORMED_TIMING_SIDECAR }
    enum class ImuState { ABSENT, UNASSOCIATED_VALID }

    data class Plan(
        val caseId: String,
        val videoBase: VideoBase,
        val presentationTimesUs: List<Long>,
        val cameraSensorTimesNanos: List<Long>,
        val audioState: AudioState,
        val imuState: ImuState,
        val corruptVideoAfterManifest: Boolean = false,
    ) {
        init {
            require(presentationTimesUs.size >= 6) { "At least six MP4 samples are required" }
            require(cameraSensorTimesNanos.size >= 6) { "At least six Camera2 results are required" }
            require(presentationTimesUs.zipWithNext().all { (a, b) -> b > a }) { "PTS must increase" }
            require(cameraSensorTimesNanos.zipWithNext().all { (a, b) -> b > a }) { "Camera time must increase" }
        }
    }

    fun create(context: Context, plan: Plan): File {
        val root = requireNotNull(context.getExternalFilesDir(null))
        val session = File(root, "production_raw_like_v1/${plan.caseId}")
        check(!session.exists()) { "Refusing to overwrite raw fixture ${session.absolutePath}" }
        val video = File(session, "raw/video_primary.mp4").also { it.parentFile!!.mkdirs() }
        encode(video, plan.presentationTimesUs, plan.videoBase)
        val camera = File(session, "metadata/camera_capture.jsonl").also { it.parentFile!!.mkdirs() }
        camera.writeText(cameraRows(plan.cameraSensorTimesNanos))

        val artifacts = mutableListOf(artifact("video", "ENCODED_VIDEO", video, session), artifact("camera", "CAMERA_CAPTURE_METADATA", camera, session))
        var audio = AudioStreamRecord(availability = StreamAvailability.ABSENT, missingFields = emptyList())
        if (plan.audioState != AudioState.ABSENT) {
            val pcm = File(session, "raw/audio.pcm").also { it.parentFile!!.mkdirs(); it.writeBytes(ByteArray(480) { ((it * 13) and 0x7f).toByte() }) }
            val timing = File(session, "metadata/audio_timing.jsonl").also { it.parentFile!!.mkdirs() }
            timing.writeText(if (plan.audioState == AudioState.MALFORMED_TIMING_SIDECAR) "{not-json}" else "{\"audio_frame_position\":0,\"estimated_capture_time_nanos\":1000}")
            artifacts += artifact("audio_pcm", "PCM_AUDIO", pcm, session)
            artifacts += artifact("audio_timing", "AUDIO_TIMING_METADATA", timing, session)
            audio = AudioStreamRecord(availability = StreamAvailability.CAPTURED, artifactId = "audio_pcm", timestampArtifactId = "audio_timing", configuredSampleRateHz = 48_000, channelCount = 1, encoding = "PCM_SIGNED_16", byteOrder = "LITTLE_ENDIAN", timestampClockDomainId = "audio_clock", framesCaptured = 240)
        }
        if (plan.imuState == ImuState.UNASSOCIATED_VALID) {
            val imu = File(session, "metadata/imu_accelerometer.jsonl").also { it.parentFile!!.mkdirs() }
            imu.writeText((0 until 6).joinToString("\n") { n -> "{\"record_type\":\"SENSOR_EVENT\",\"native_timestamp_nanos\":${1_000_000L + n * 10_000_000L},\"clock_domain_id\":\"imu_clock\",\"values\":[0.0,9.8,0.0]}" })
            artifacts += artifact("imu_accelerometer", "IMU_SENSOR", imu, session)
        }
        val manifest = SessionManifest(
            sessionId = session.name, lifecycleState = SessionLifecycleState.FINALIZED, createdWallTimeEpochMillis = 1,
            sessionTimeOrigin = "production_raw_like_v1_deterministic", storageLocation = "androidTest",
            deviceProvenance = DeviceProvenance("androidTest", 1, "fixture", "generic", "avd", "avd", "avd", "1", 36),
            clockDomains = buildList {
                add(ClockDomainRecord("video_clock", "mp4", "MICROSECOND", "pts"))
                add(ClockDomainRecord("camera_clock", "camera", "NANOSECOND", "sensor"))
                if (plan.audioState != AudioState.ABSENT) add(ClockDomainRecord("audio_clock", "audio", "NANOSECOND", "capture"))
                if (plan.imuState == ImuState.UNASSOCIATED_VALID) add(ClockDomainRecord("imu_clock", "android_sensor", "NANOSECOND", "sensor"))
            },
            clockRelations = buildList {
                add(ClockRelationRecord("video_clock", "camera_clock", ClockRelationState.CLOCK_RELATION_UNKNOWN))
                if (plan.imuState == ImuState.UNASSOCIATED_VALID) add(ClockRelationRecord("video_clock", "imu_clock", ClockRelationState.CLOCK_RELATION_UNKNOWN))
            },
            artifacts = artifacts,
            video = VideoStreamRecord(availability = StreamAvailability.CAPTURED, artifactId = "video", metadataArtifactId = "camera", cameraId = "0", codec = "H264", container = "MP4", cameraTimestampClockDomainId = "camera_clock", containerTimestampClockDomainId = "video_clock", captureResultCount = plan.cameraSensorTimesNanos.size.toLong(), capability = CameraCapabilityRecord("0", "BACK", "LIMITED", "UNKNOWN", 0)),
            audio = audio,
            sensors = if (plan.imuState == ImuState.UNASSOCIATED_VALID) listOf(
                SensorStreamRecord("imu_accelerometer", "ACCELEROMETER", StreamAvailability.CAPTURED, "imu_accelerometer", unit = "m/s^2", clockDomainId = "imu_clock", sampleCount = 6),
            ) else emptyList(),
        )
        File(session, "manifest.json").writeText(ManifestJsonCodec.encode(manifest))
        if (plan.corruptVideoAfterManifest) video.appendBytes(byteArrayOf(0x7f))
        return session
    }

    private fun artifact(id: String, type: String, file: File, session: File) = ArtifactRecord(id, type = type, relativePath = file.relativeTo(session).path.replace('\\', '/'), mediaType = "application/octet-stream", format = "androidTest", byteLength = file.length(), sha256 = IntegrityVerifier.sha256(file), state = ArtifactState.FINALIZED, immutable = true, createdBy = ID)

    private fun cameraRows(times: List<Long>) = times.indices.flatMap { i -> listOf(
        "{\"record_type\":\"CAPTURE_STARTED\",\"frame_number\":$i,\"exposure_start_timestamp_nanos\":${times[i]},\"clock_domain_id\":\"camera_clock\"}",
        "{\"record_type\":\"TOTAL_CAPTURE_RESULT\",\"frame_number\":$i,\"sequence_id\":1,\"sensor_timestamp_nanos\":${times[i]},\"clock_domain_id\":\"camera_clock\"}",
    ) }.joinToString("\n")

    private fun encode(target: File, pts: List<Long>, base: VideoBase) {
        val format = MediaFormat.createVideoFormat("video/avc", WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)
            setInteger(MediaFormat.KEY_BIT_RATE, 250_000); setInteger(MediaFormat.KEY_FRAME_RATE, 30); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType("video/avc")
        val muxer = MediaMuxer(target.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1; var started = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
            val info = MediaCodec.BufferInfo(); var input = 0; var eos = false
            while (!eos) {
                if (input < pts.size) codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { index ->
                    codec.getInputBuffer(index)!!.apply { clear(); fillNv12(this, input, base) }
                    codec.queueInputBuffer(index, 0, WIDTH * HEIGHT * 3 / 2, pts[input], 0); input++
                } else codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { index -> codec.queueInputBuffer(index, 0, 0, pts.last() + 33_000, MediaCodec.BUFFER_FLAG_END_OF_STREAM); input++ }
                var output = codec.dequeueOutputBuffer(info, 10_000)
                while (output >= 0 || output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true }
                    else {
                        if (info.size > 0) { codec.getOutputBuffer(output)!!.apply { position(info.offset); limit(info.offset + info.size) }; muxer.writeSampleData(track, codec.getOutputBuffer(output)!!, info) }
                        val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0; codec.releaseOutputBuffer(output, false); if (end) eos = true
                    }
                    output = codec.dequeueOutputBuffer(info, 0)
                }
            }
        } finally { codec.stop(); codec.release(); if (started) muxer.stop(); muxer.release() }
    }

    private fun fillNv12(buffer: ByteBuffer, frame: Int, base: VideoBase) {
        repeat(WIDTH * HEIGHT) { pixel ->
            val x = pixel % WIDTH; val y = pixel / WIDTH
            val value = when (base) {
                VideoBase.CLEAN_SINGLE -> if (x in (20 + frame * 3)..(44 + frame * 3) && y in 42..66) 210 else 48
                VideoBase.MULTI_BODY -> if ((x in (16 + frame * 2)..(35 + frame * 2) && y in 25..44) || (x in (124 - frame * 2)..(143 - frame * 2) && y in 75..94)) 210 else 48
                VideoBase.OCCLUSION -> if (frame in 4..7) 48 else if (x in (18 + frame * 2)..(38 + frame * 2) && y in 48..68) 210 else 48
                VideoBase.CAMERA_BODY_AMBIGUITY -> if (x in (40 + frame * 2)..(66 + frame * 2) && y in 42..68) 210 else ((x + frame * 2) % 32 + 32)
                VideoBase.CONSTANT_CADENCE_PRESSURE -> if (x in (20 + frame % 30)..(44 + frame % 30) && y in 42..66) 210 else 48
            }
            buffer.put(value.toByte())
        }
        repeat(WIDTH * HEIGHT / 2) { buffer.put(if (frame % 2 == 0) 96.toByte() else 160.toByte()) }
    }
}
