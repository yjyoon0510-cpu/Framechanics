package org.framechanics.app.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.CameraCapabilityRecord
import org.framechanics.app.contract.MissingField
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.diagnostics.TimestampDiagnosticsAccumulator
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

interface CameraPreviewListener {
    fun onPreviewReady(record: VideoStreamRecord)
    fun onCameraError(message: String)
}

data class VideoStopResult(
    val record: VideoStreamRecord,
    val stoppedCleanly: Boolean,
)

class Camera2VideoRecorder(
    private val context: Context,
    private val previewView: TextureView,
) {
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val captureResultCount = AtomicLong(0)
    private val observedCaptureFields = linkedSetOf<String>()
    private var timestampDiagnostics = TimestampDiagnosticsAccumulator(expectedMonotonic = true)
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var mediaRecorder: MediaRecorder? = null
    private var metadataWriter: JsonLinesWriter? = null
    private var listener: CameraPreviewListener? = null
    private var cameraId: String? = null
    private var characteristics: CameraCharacteristics? = null
    private var videoSize: Size? = null
    private var previewSize: Size? = null
    private var capability: CameraCapabilityRecord? = null
    private var selectedFpsRange: Range<Int>? = null
    private var recording = false
    private var startPending = false
    private var cancelPendingStart = false
    private val pendingStopCallbacks = mutableListOf<(VideoStopResult) -> Unit>()
    private var terminalError: String? = null
    private var orientationHintDegrees: Int? = null

    fun startThread() {
        if (cameraThread != null) return
        cameraThread = HandlerThread("framechanics-camera").also { it.start() }
        cameraHandler = Handler(cameraThread!!.looper)
    }

    @SuppressLint("MissingPermission")
    fun openPreview(listener: CameraPreviewListener) {
        this.listener = listener
        startThread()
        // Results/History hide the TextureView while idle, which releases its
        // SurfaceTexture. Keep listening across those destination changes so a
        // return to Camera recreates a preview session on the replacement surface.
        previewView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                cameraHandler?.post { openOrRecreatePreview() }
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                // Recording keeps the camera container visible, so an idle preview is
                // the only session that may be released on destination navigation.
                cameraHandler?.post {
                    if (!recording && !startPending) closeCaptureSession()
                }
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
        if (!previewView.isAvailable) {
            return
        } else {
            cameraHandler?.post { openOrRecreatePreview() }
        }
    }

    private fun openOrRecreatePreview() {
        if (cameraDevice == null) openCameraDevice() else createPreviewSession()
    }

    @SuppressLint("MissingPermission")
    private fun openCameraDevice() {
        if (cameraDevice != null) return
        try {
            cameraId = selectCameraId()
            val selectedId = cameraId ?: error("No camera device available")
            characteristics = cameraManager.getCameraCharacteristics(selectedId)
            val map = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                ?: error("Camera has no stream configuration map")
            videoSize = chooseVideoSize(map.getOutputSizes(MediaRecorder::class.java).orEmpty())
            previewSize = choosePreviewSize(map.getOutputSizes(SurfaceTexture::class.java).orEmpty(), videoSize!!)
            selectedFpsRange = chooseFpsRange(
                characteristics?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES).orEmpty(),
            )
            capability = buildCapability(selectedId, characteristics!!)
            cameraManager.openCamera(selectedId, cameraStateCallback, cameraHandler)
        } catch (error: Throwable) {
            notifyError("Camera initialization failed: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    private val cameraStateCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            cameraDevice = camera
            createPreviewSession()
        }

        override fun onDisconnected(camera: CameraDevice) {
            camera.close()
            cameraDevice = null
            startPending = false
            closeRecorder()
            closeMetadataWriter()
            completePendingStops("Camera disconnected while recording was starting")
            notifyError("Camera disconnected")
        }

        override fun onError(camera: CameraDevice, error: Int) {
            camera.close()
            cameraDevice = null
            startPending = false
            closeRecorder()
            closeMetadataWriter()
            completePendingStops("Camera error $error while recording was starting")
            notifyError("Camera device error code $error")
        }
    }

    private fun createPreviewSession() {
        val camera = cameraDevice ?: return
        val texture = previewView.surfaceTexture ?: return
        val size = previewSize ?: return
        closeCaptureSession()
        texture.setDefaultBufferSize(size.width, size.height)
        previewSurface = Surface(texture)
        try {
            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface!!)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            }
            camera.createCaptureSession(
                listOf(previewSurface!!),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        runCatching {
                            session.setRepeatingRequest(request.build(), null, cameraHandler)
                        }.onSuccess {
                            listener?.onPreviewReady(baseVideoRecord(StreamAvailability.AVAILABLE))
                        }.onFailure {
                            notifyError("Preview request failed: ${it.message}")
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        notifyError("Camera preview session configuration failed")
                    }
                },
                cameraHandler,
            )
        } catch (error: Throwable) {
            notifyError("Preview setup failed: ${error.message}")
        }
    }

    fun startRecording(
        videoFile: File,
        cameraMetadataFile: File,
        onStarted: (VideoStreamRecord) -> Unit,
        onFailure: (String) -> Unit,
    ) {
        cameraHandler?.post {
            if (recording || startPending) {
                onFailure("Video recording already active or starting")
                return@post
            }
            val camera = cameraDevice
            val texture = previewView.surfaceTexture
            val size = videoSize
            if (camera == null || texture == null || size == null) {
                onFailure("Camera preview is not ready")
                return@post
            }
            startPending = true
            cancelPendingStart = false
            terminalError = null
            captureResultCount.set(0)
            observedCaptureFields.clear()
            timestampDiagnostics = TimestampDiagnosticsAccumulator(expectedMonotonic = true)
            metadataWriter = JsonLinesWriter(cameraMetadataFile)
            val recorder = runCatching { prepareMediaRecorder(videoFile, size) }
                .getOrElse {
                    startPending = false
                    closeMetadataWriter()
                    onFailure("Video encoder preparation failed: ${it.message}")
                    return@post
                }
            mediaRecorder = recorder
            closeCaptureSession()
            texture.setDefaultBufferSize((previewSize ?: size).width, (previewSize ?: size).height)
            previewSurface = Surface(texture)
            val recorderSurface = recorder.surface
            try {
                val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                    addTarget(previewSurface!!)
                    addTarget(recorderSurface)
                    set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                    selectedFpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                    requestStabilizationOff(this, characteristics!!)
                }
                camera.createCaptureSession(
                    listOf(previewSurface!!, recorderSurface),
                    object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            captureSession = session
                            if (cancelPendingStart) {
                                startPending = false
                                closeRecorder()
                                closeMetadataWriter()
                                createPreviewSession()
                                completePendingStops("Video start cancelled before recording")
                                return
                            }
                            runCatching {
                                session.setRepeatingRequest(request.build(), captureCallback, cameraHandler)
                                recorder.start()
                            }.onSuccess {
                                startPending = false
                                recording = true
                                onStarted(baseVideoRecord(StreamAvailability.CAPTURED))
                            }.onFailure {
                                startPending = false
                                terminalError = "Video start failed: ${it.message}"
                                closeRecorder()
                                closeMetadataWriter()
                                createPreviewSession()
                                onFailure(terminalError!!)
                            }
                        }

                        override fun onConfigureFailed(session: CameraCaptureSession) {
                            startPending = false
                            terminalError = "Camera record session configuration failed"
                            closeRecorder()
                            closeMetadataWriter()
                            createPreviewSession()
                            if (cancelPendingStart) {
                                completePendingStops("Video start cancelled during session configuration")
                            } else {
                                onFailure(terminalError!!)
                            }
                        }
                    },
                    cameraHandler,
                )
            } catch (error: Throwable) {
                startPending = false
                terminalError = "Camera record setup failed: ${error.message}"
                closeRecorder()
                closeMetadataWriter()
                createPreviewSession()
                onFailure(terminalError!!)
            }
        }
    }

    fun stopRecording(onStopped: (VideoStopResult) -> Unit) {
        cameraHandler?.post {
            if (!recording) {
                if (startPending) {
                    cancelPendingStart = true
                    pendingStopCallbacks += onStopped
                    return@post
                }
                onStopped(
                    VideoStopResult(
                        baseVideoRecord(StreamAvailability.ABSENT).copy(error = "Video was not recording"),
                        stoppedCleanly = false,
                    ),
                )
                return@post
            }
            var clean = true
            runCatching { captureSession?.stopRepeating() }
                .onFailure { terminalError = "Camera stopRepeating failed: ${it.message}" }
            runCatching { mediaRecorder?.stop() }
                .onFailure {
                    clean = false
                    terminalError = "MediaRecorder stop failed; MP4 may be incomplete: ${it.message}"
                }
            recording = false
            closeRecorder()
            closeMetadataWriter()
            val record = baseVideoRecord(
                if (clean && terminalError == null) StreamAvailability.CAPTURED else StreamAvailability.PARTIAL,
            ).copy(error = terminalError)
            createPreviewSession()
            onStopped(VideoStopResult(record, clean && terminalError == null))
        } ?: onStopped(
            VideoStopResult(
                baseVideoRecord(StreamAvailability.ABSENT).copy(error = "Camera thread unavailable"),
                stoppedCleanly = false,
            ),
        )
    }

    private fun completePendingStops(message: String) {
        cancelPendingStart = false
        val result = VideoStopResult(
            baseVideoRecord(StreamAvailability.ABSENT).copy(error = message),
            stoppedCleanly = false,
        )
        pendingStopCallbacks.toList().also { pendingStopCallbacks.clear() }.forEach { callback ->
            callback(result)
        }
    }

    private val captureCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureStarted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            timestamp: Long,
            frameNumber: Long,
        ) {
            writeMetadata(
                JSONObject()
                    .put("record_type", "CAPTURE_STARTED")
                    .put("frame_number", frameNumber)
                    .put("exposure_start_timestamp_nanos", timestamp)
                    .put("clock_domain_id", cameraClockDomainId()),
            )
        }

        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult,
        ) {
            val sensorTimestamp = result.get(CaptureResult.SENSOR_TIMESTAMP)
            if (sensorTimestamp != null) timestampDiagnostics.observe(sensorTimestamp)
            captureResultCount.incrementAndGet()
            val json = JSONObject()
                .put("record_type", "TOTAL_CAPTURE_RESULT")
                .put("frame_number", result.frameNumber)
                .put("sequence_id", result.sequenceId)
                .putCaptureField("sensor_timestamp_nanos", sensorTimestamp)
                .put("clock_domain_id", cameraClockDomainId())
                .putCaptureField("exposure_time_nanos", result.get(CaptureResult.SENSOR_EXPOSURE_TIME))
                .putCaptureField("frame_duration_nanos", result.get(CaptureResult.SENSOR_FRAME_DURATION))
                .putCaptureField("rolling_shutter_skew_nanos", result.get(CaptureResult.SENSOR_ROLLING_SHUTTER_SKEW))
                .putCaptureField("sensor_sensitivity_iso", result.get(CaptureResult.SENSOR_SENSITIVITY))
                .putCaptureField("lens_focal_length_mm", result.get(CaptureResult.LENS_FOCAL_LENGTH))
                .putCaptureField("lens_focus_distance_diopters", result.get(CaptureResult.LENS_FOCUS_DISTANCE))
                .putCaptureField("lens_aperture_f_number", result.get(CaptureResult.LENS_APERTURE))
                .putCaptureField("crop_region_px", result.get(CaptureResult.SCALER_CROP_REGION)?.toJson())
                .putCaptureField("ae_target_fps_range", result.get(CaptureResult.CONTROL_AE_TARGET_FPS_RANGE)?.toString())
                .putCaptureField("video_stabilization_mode", result.get(CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE))
                .putCaptureField("optical_stabilization_mode", result.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE))
                .putCaptureField("af_mode", result.get(CaptureResult.CONTROL_AF_MODE))
                .putCaptureField("af_state", result.get(CaptureResult.CONTROL_AF_STATE))
                .putCaptureField("ae_state", result.get(CaptureResult.CONTROL_AE_STATE))
                .putCaptureField("awb_state", result.get(CaptureResult.CONTROL_AWB_STATE))
                .putCaptureField("lens_state", result.get(CaptureResult.LENS_STATE))
                .putCaptureField(
                    "active_physical_camera_id",
                    result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID),
                )
            if (Build.VERSION.SDK_INT >= 30) {
                json.putCaptureField("control_zoom_ratio", result.get(CaptureResult.CONTROL_ZOOM_RATIO))
            }
            writeMetadata(json)
        }

        override fun onCaptureFailed(
            session: CameraCaptureSession,
            request: CaptureRequest,
            failure: CaptureFailure,
        ) {
            writeMetadata(
                JSONObject()
                    .put("record_type", "CAPTURE_FAILED")
                    .put("frame_number", failure.frameNumber)
                    .put("sequence_id", failure.sequenceId)
                    .put("reason", failure.reason)
                    .put("was_image_captured", failure.wasImageCaptured()),
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun prepareMediaRecorder(outputFile: File, size: Size): MediaRecorder {
        val recorder = MediaRecorder()
        orientationHintDegrees = calculateOrientationHint()
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setOutputFile(outputFile.absolutePath)
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        recorder.setVideoSize(size.width, size.height)
        recorder.setVideoFrameRate(REQUESTED_FPS)
        recorder.setVideoEncodingBitRate(calculateBitrate(size))
        recorder.setOrientationHint(orientationHintDegrees ?: 0)
        recorder.setOnErrorListener { _, what, extra ->
            terminalError = "MediaRecorder asynchronous error what=$what extra=$extra"
        }
        recorder.prepare()
        return recorder
    }

    private fun baseVideoRecord(availability: StreamAvailability): VideoStreamRecord {
        val size = videoSize
        val captureMissingFields = if (captureResultCount.get() > 0) {
            (EXPECTED_CAPTURE_FIELDS + if (Build.VERSION.SDK_INT >= 30) {
                setOf("control_zoom_ratio")
            } else {
                emptySet()
            })
                .filterNot(observedCaptureFields::contains)
                .map { field ->
                    MissingField(
                        field,
                        AbsenceReason.METADATA_NOT_REPORTED,
                        "No non-null value observed in completed capture results",
                    )
                } + if (Build.VERSION.SDK_INT < 30) {
                listOf(
                    MissingField(
                        "control_zoom_ratio",
                        AbsenceReason.API_UNAVAILABLE,
                        "Requires API 30",
                    ),
                )
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }
        return VideoStreamRecord(
            availability = availability,
            cameraId = cameraId,
            requestedWidth = PREFERRED_WIDTH,
            requestedHeight = PREFERRED_HEIGHT,
            requestedFps = REQUESTED_FPS,
            requestedBitrate = size?.let(::calculateBitrate),
            configuredWidth = size?.width,
            configuredHeight = size?.height,
            codec = "H.264/AVC via MediaRecorder",
            container = "MP4",
            orientationHintDegrees = orientationHintDegrees,
            cameraTimestampClockDomainId = cameraClockDomainId(),
            containerTimestampClockDomainId = VIDEO_CONTAINER_CLOCK_DOMAIN,
            captureResultCount = captureResultCount.get(),
            timestampDiagnostics = timestampDiagnostics.snapshot(),
            capability = capability,
            missingFields = captureMissingFields,
            error = terminalError,
        )
    }

    private fun buildCapability(
        selectedId: String,
        value: CameraCharacteristics,
    ): CameraCapabilityRecord {
        val missing = mutableListOf<MissingField>()
        fun optional(name: String, data: Any?): String? {
            if (data == null) {
                missing += MissingField(name, AbsenceReason.METADATA_NOT_REPORTED)
                return null
            }
            return when (data) {
                is FloatArray -> data.joinToString(prefix = "[", postfix = "]")
                is IntArray -> data.joinToString(prefix = "[", postfix = "]")
                is LongArray -> data.joinToString(prefix = "[", postfix = "]")
                is Array<*> -> data.joinToString(prefix = "[", postfix = "]")
                else -> data.toString()
            }
        }
        val static = linkedMapOf<String, String>()
        optional("lens_intrinsic_calibration", value.get(CameraCharacteristics.LENS_INTRINSIC_CALIBRATION))
            ?.let { static["lens_intrinsic_calibration"] = it }
        optional("lens_distortion", value.get(CameraCharacteristics.LENS_DISTORTION))
            ?.let { static["lens_distortion"] = it }
        optional("sensor_physical_size_mm", value.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE))
            ?.let { static["sensor_physical_size_mm"] = it }
        optional("sensor_active_array_px", value.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE))
            ?.let { static["sensor_active_array_px"] = it }
        optional(
            "sensor_pre_correction_active_array_px",
            value.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE),
        )?.let { static["sensor_pre_correction_active_array_px"] = it }
        optional("available_focal_lengths_mm", value.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS))
            ?.let { static["available_focal_lengths_mm"] = it }
        optional("available_apertures", value.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES))
            ?.let { static["available_apertures"] = it }
        optional("minimum_focus_distance_diopters", value.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE))
            ?.let { static["minimum_focus_distance_diopters"] = it }
        optional("available_ae_fps_ranges", value.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES))
            ?.let { static["available_ae_fps_ranges"] = it }
        optional("available_video_stabilization_modes", value.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES))
            ?.let { static["available_video_stabilization_modes"] = it }
        optional("available_optical_stabilization_modes", value.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION))
            ?.let { static["available_optical_stabilization_modes"] = it }
        optional("request_capabilities", value.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES))
            ?.let { static["request_capabilities"] = it }
        static["selected_video_size_px"] = videoSize.toString()
        static["selected_preview_size_px"] = previewSize.toString()
        static["selected_requested_ae_fps_range"] = selectedFpsRange.toString()
        if (Build.VERSION.SDK_INT >= 34) {
            optional("sensor_readout_timestamp_support", value.get(CameraCharacteristics.SENSOR_READOUT_TIMESTAMP))
                ?.let { static["sensor_readout_timestamp_support"] = it }
        } else {
            missing += MissingField(
                "sensor_readout_timestamp_support",
                AbsenceReason.API_UNAVAILABLE,
                "Requires API 34",
            )
        }
        return CameraCapabilityRecord(
            cameraId = selectedId,
            lensFacing = lensFacingName(value.get(CameraCharacteristics.LENS_FACING)),
            hardwareLevel = hardwareLevelName(value.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)),
            sensorTimestampSource = timestampSourceName(
                value.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE),
            ),
            sensorOrientationDegrees = value.get(CameraCharacteristics.SENSOR_ORIENTATION),
            staticValues = static,
            missingFields = missing,
        )
    }

    private fun requestStabilizationOff(
        builder: CaptureRequest.Builder,
        value: CameraCharacteristics,
    ) {
        val videoModes = value.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            ?: intArrayOf()
        if (CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF in videoModes) {
            builder.set(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF,
            )
        }
        val opticalModes = value.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            ?: intArrayOf()
        if (CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF in opticalModes) {
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF,
            )
        }
    }

    private fun selectCameraId(): String {
        val ids = cameraManager.cameraIdList.toList()
        return ids.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: ids.firstOrNull() ?: error("Device reports no cameras")
    }

    private fun chooseVideoSize(sizes: Array<out Size>): Size {
        require(sizes.isNotEmpty()) { "No MediaRecorder output size" }
        return sizes.firstOrNull { it.width == PREFERRED_WIDTH && it.height == PREFERRED_HEIGHT }
            ?: sizes.filter { it.width <= PREFERRED_WIDTH && it.height <= PREFERRED_HEIGHT }
                .maxByOrNull { it.width.toLong() * it.height }
            ?: sizes.minBy { it.width.toLong() * it.height }
    }

    private fun choosePreviewSize(sizes: Array<out Size>, video: Size): Size =
        sizes.firstOrNull { it == video }
            ?: sizes.filter { it.width <= video.width && it.height <= video.height }
                .maxByOrNull { it.width.toLong() * it.height }
            ?: sizes.firstOrNull()
            ?: video

    private fun chooseFpsRange(ranges: Array<out Range<Int>>): Range<Int>? =
        ranges.firstOrNull { it.lower == REQUESTED_FPS && it.upper == REQUESTED_FPS }
            ?: ranges.filter { REQUESTED_FPS in it }.minByOrNull { it.upper - it.lower }
            ?: ranges.maxByOrNull { it.upper }

    private fun calculateBitrate(size: Size): Int =
        (size.width.toLong() * size.height * 5L).coerceIn(4_000_000L, 20_000_000L).toInt()

    @Suppress("DEPRECATION")
    private fun calculateOrientationHint(): Int {
        val rotation = if (Build.VERSION.SDK_INT >= 30) {
            context.display?.rotation ?: Surface.ROTATION_0
        } else {
            context.getSystemService(WindowManager::class.java).defaultDisplay.rotation
        }
        val deviceDegrees = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        val sensorDegrees = characteristics?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        val front = characteristics?.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        return if (front) {
            (sensorDegrees + deviceDegrees) % 360
        } else {
            (sensorDegrees - deviceDegrees + 360) % 360
        }
    }

    private fun cameraClockDomainId(): String = when (
        characteristics?.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE)
    ) {
        CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME -> CAMERA_REALTIME_CLOCK_DOMAIN
        else -> CAMERA_UNKNOWN_CLOCK_DOMAIN
    }

    private fun writeMetadata(value: JSONObject) {
        runCatching { metadataWriter?.write(value) }.onFailure {
            terminalError = "Camera metadata write failed: ${it.message}"
        }
    }

    private fun closeCaptureSession() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { previewSurface?.release() }
        previewSurface = null
    }

    private fun closeRecorder() {
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
    }

    private fun closeMetadataWriter() {
        runCatching { metadataWriter?.close() }
        metadataWriter = null
    }

    fun close() {
        startPending = false
        cancelPendingStart = true
        if (recording) {
            runCatching { mediaRecorder?.stop() }
            recording = false
        }
        closeRecorder()
        closeMetadataWriter()
        closeCaptureSession()
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        cameraThread?.quitSafely()
        cameraThread?.join(CLOSE_JOIN_TIMEOUT_MILLIS)
        cameraThread = null
        cameraHandler = null
    }

    private fun notifyError(message: String) {
        terminalError = message
        listener?.onCameraError(message)
    }

    private fun Rect.toJson() = JSONObject()
        .put("left", left)
        .put("top", top)
        .put("right", right)
        .put("bottom", bottom)

    private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
        put(key, value ?: JSONObject.NULL)

    private fun JSONObject.putCaptureField(key: String, value: Any?): JSONObject {
        if (value != null) observedCaptureFields += key
        return putNullable(key, value)
    }

    private fun lensFacingName(value: Int?): String = when (value) {
        CameraCharacteristics.LENS_FACING_BACK -> "BACK"
        CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
        CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXTERNAL"
        else -> "UNKNOWN"
    }

    private fun timestampSourceName(value: Int?): String = when (value) {
        CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME -> "REALTIME"
        CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_UNKNOWN -> "UNKNOWN"
        else -> "NOT_REPORTED"
    }

    private fun hardwareLevelName(value: Int?): String = when (value) {
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
        else -> "UNKNOWN"
    }

    companion object {
        const val CAMERA_REALTIME_CLOCK_DOMAIN = "camera_sensor_realtime_nanos"
        const val CAMERA_UNKNOWN_CLOCK_DOMAIN = "camera_sensor_unknown_epoch_nanos"
        const val VIDEO_CONTAINER_CLOCK_DOMAIN = "video_mp4_presentation_time"
        private const val PREFERRED_WIDTH = 1_920
        private const val PREFERRED_HEIGHT = 1_080
        private const val REQUESTED_FPS = 30
        private const val CLOSE_JOIN_TIMEOUT_MILLIS = 2_000L
        private val EXPECTED_CAPTURE_FIELDS = setOf(
            "sensor_timestamp_nanos",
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
        )
    }
}
