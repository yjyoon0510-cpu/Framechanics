package org.framechanics.app.camera

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import org.framechanics.app.uncertainty.CorrelatedUncertaintyBlock
import org.framechanics.app.uncertainty.LinearityAuditConfiguration
import org.framechanics.app.uncertainty.LinearityAuditStatus
import org.framechanics.app.uncertainty.LocalLinearityAudit
import org.framechanics.app.uncertainty.LocalLinearityAuditor
import org.framechanics.app.uncertainty.NonlinearForwardModel
import org.framechanics.app.uncertainty.UncertainComponent
import org.framechanics.app.uncertainty.UncertaintyScope

data class Vector2(val x: Double, val y: Double)
data class Vector3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(other: Vector3) = Vector3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vector3) = Vector3(x - other.x, y - other.y, z - other.z)
    operator fun times(scale: Double) = Vector3(x * scale, y * scale, z * scale)
    fun norm() = sqrt(x * x + y * y + z * z)
    fun isFinite() = x.isFinite() && y.isFinite() && z.isFinite()
}

data class Matrix3(val values: List<List<Double>>) {
    init { require(values.size == 3 && values.all { it.size == 3 && it.all(Double::isFinite) }) }
    operator fun times(vector: Vector3) = Vector3(
        values[0][0] * vector.x + values[0][1] * vector.y + values[0][2] * vector.z,
        values[1][0] * vector.x + values[1][1] * vector.y + values[1][2] * vector.z,
        values[2][0] * vector.x + values[2][1] * vector.y + values[2][2] * vector.z,
    )
    operator fun times(other: Matrix3) = Matrix3(List(3) { row -> List(3) { column -> (0..2).sumOf { values[row][it] * other.values[it][column] } } })
    companion object { val IDENTITY = Matrix3(listOf(listOf(1.0, 0.0, 0.0), listOf(0.0, 1.0, 0.0), listOf(0.0, 0.0, 1.0))) }
}

enum class CalibrationKnowledge { CALIBRATED, PARTIALLY_KNOWN, UNKNOWN }
data class LensDistortion(val k1: Double, val k2: Double, val p1: Double, val p2: Double, val k3: Double = 0.0)
data class CameraIntrinsicsHypothesis(
    val cameraModuleId: String,
    val cameraConfigurationId: String,
    val imageWidthPx: Int,
    val imageHeightPx: Int,
    val fxPx: Double?, val fyPx: Double?, val cxPx: Double?, val cyPx: Double?,
    val distortion: LensDistortion?,
    val intrinsicsKnowledge: CalibrationKnowledge,
    val distortionKnowledge: CalibrationKnowledge,
    val calibrationNodeIds: List<String>,
)

enum class StabilizationKnowledge { KNOWN_NONE, KNOWN_IMAGE_HOMOGRAPHY, UNKNOWN_VENDOR_TRANSFORM }
data class DigitalImageTransform(
    val cropLeftPx: Double,
    val cropTopPx: Double,
    val cropWidthPx: Double,
    val cropHeightPx: Double,
    val outputWidthPx: Int,
    val outputHeightPx: Int,
    val clockwiseOrientationDegrees: Int,
    val stabilizationKnowledge: StabilizationKnowledge,
    val stabilizationHomography: Matrix3? = null,
)

/** Constant-twist local camera state; higher-order motion requires a different versioned model. */
data class ContinuousCameraState(
    val cameraModuleId: String,
    val cameraConfigurationId: String,
    val referenceTimeSeconds: Double,
    val cameraCenterWorldAtReference: Vector3,
    val worldToCameraRotationAtReference: Matrix3,
    val cameraCenterVelocityWorldPerSecond: Vector3,
    val angularVelocityCameraRadiansPerSecond: Vector3,
    val metricTranslationScaleEstablished: Boolean,
) {
    fun cameraCenterAt(timeSeconds: Double) = cameraCenterWorldAtReference + cameraCenterVelocityWorldPerSecond * (timeSeconds - referenceTimeSeconds)
    fun worldToCameraAt(timeSeconds: Double): Matrix3 = rodrigues(angularVelocityCameraRadiansPerSecond * (timeSeconds - referenceTimeSeconds)) * worldToCameraRotationAtReference
}

enum class CaptureTimestampSemantics { FIRST_ACTIVE_ROW_EXPOSURE_START, PRESENTATION_TIME_ONLY, UNKNOWN }
data class CaptureTimingEvidence(
    val presentationTimeUs: Long,
    val exposureStartTimeUs: Long?,
    val exposureDurationUs: Long?,
    val rollingShutterSkewUs: Long?,
    val activeArrayHeightRows: Int?,
    val timestampSemantics: CaptureTimestampSemantics,
    val clockDomainId: String,
    val timingEvidenceNodeIds: List<String>,
) {
    fun rowExposureIntervalSeconds(row: Double): ClosedFloatingPointRange<Double>? {
        if (timestampSemantics != CaptureTimestampSemantics.FIRST_ACTIVE_ROW_EXPOSURE_START || exposureStartTimeUs == null || exposureDurationUs == null || rollingShutterSkewUs == null || activeArrayHeightRows == null || activeArrayHeightRows < 2) return null
        if (row < 0.0 || row > activeArrayHeightRows - 1.0 || exposureDurationUs < 0L || rollingShutterSkewUs < 0L) return null
        val rowStartUs = exposureStartTimeUs.toDouble() + row / (activeArrayHeightRows - 1.0) * rollingShutterSkewUs.toDouble()
        return rowStartUs / 1_000_000.0..(rowStartUs + exposureDurationUs) / 1_000_000.0
    }
}

enum class ProjectionStatus { PROJECTED, BEHIND_CAMERA, CALIBRATION_UNRESOLVED, DIGITAL_TRANSFORM_UNRESOLVED, INVALID_INPUT }
data class CameraProjectionResult(
    val status: ProjectionStatus,
    val normalizedCameraCoordinate: Vector2?,
    val sensorPixel: Vector2?,
    val outputPixel: Vector2?,
    val depthInCameraCoordinates: Double?,
    val diagnostics: List<String>,
)

object CameraProjector {
    fun project(worldPoint: Vector3, timeSeconds: Double, state: ContinuousCameraState, intrinsics: CameraIntrinsicsHypothesis, digital: DigitalImageTransform): CameraProjectionResult {
        if (!worldPoint.isFinite() || !timeSeconds.isFinite()) return refusal(ProjectionStatus.INVALID_INPUT, "NONFINITE_POINT_OR_TIME")
        if (state.cameraModuleId != intrinsics.cameraModuleId || state.cameraConfigurationId != intrinsics.cameraConfigurationId) return refusal(ProjectionStatus.CALIBRATION_UNRESOLVED, "CAMERA_MODULE_OR_CONFIGURATION_CALIBRATION_SCOPE_MISMATCH")
        val cameraPoint = state.worldToCameraAt(timeSeconds) * (worldPoint - state.cameraCenterAt(timeSeconds))
        if (!cameraPoint.isFinite() || cameraPoint.z <= 0.0) return CameraProjectionResult(ProjectionStatus.BEHIND_CAMERA, null, null, null, cameraPoint.z, listOf("POINT_NOT_IN_FRONT_OF_CAMERA"))
        val normalized = Vector2(cameraPoint.x / cameraPoint.z, cameraPoint.y / cameraPoint.z)
        val fx = intrinsics.fxPx; val fy = intrinsics.fyPx; val cx = intrinsics.cxPx; val cy = intrinsics.cyPx
        if (intrinsics.intrinsicsKnowledge != CalibrationKnowledge.CALIBRATED || listOf(fx, fy, cx, cy).any { it == null || !it.isFinite() } || fx!! <= 0.0 || fy!! <= 0.0) {
            return CameraProjectionResult(ProjectionStatus.CALIBRATION_UNRESOLVED, normalized, null, null, cameraPoint.z, listOf("INTRINSICS_NOT_CALIBRATED_NO_PIXEL_PROJECTION"))
        }
        if (intrinsics.distortionKnowledge != CalibrationKnowledge.CALIBRATED || intrinsics.distortion == null) {
            return CameraProjectionResult(ProjectionStatus.CALIBRATION_UNRESOLVED, normalized, null, null, cameraPoint.z, listOf("DISTORTION_NOT_CALIBRATED_NO_ZERO_DISTORTION_ASSUMPTION"))
        }
        val distorted = distort(normalized, intrinsics.distortion)
        val sensor = Vector2(fx * distorted.x + cx!!, fy * distorted.y + cy!!)
        if (digital.stabilizationKnowledge == StabilizationKnowledge.UNKNOWN_VENDOR_TRANSFORM) return CameraProjectionResult(
            ProjectionStatus.DIGITAL_TRANSFORM_UNRESOLVED, normalized, sensor, null, cameraPoint.z,
            listOf("UNKNOWN_VENDOR_STABILIZATION_PREVENTS_OUTPUT_PIXEL_PREDICTION", "SENSOR_PROJECTION_IS_CONDITIONAL_PRE_DIGITAL_PROCESSING"),
        )
        val output = applyDigital(sensor, digital) ?: return CameraProjectionResult(ProjectionStatus.INVALID_INPUT, normalized, sensor, null, cameraPoint.z, listOf("INVALID_CROP_OR_DIGITAL_TRANSFORM"))
        return CameraProjectionResult(ProjectionStatus.PROJECTED, normalized, sensor, output, cameraPoint.z,
            buildList { add("CONTINUOUS_TIME_PERSPECTIVE_PROJECTION"); add("LENS_DISTORTION_APPLIED"); if (digital.stabilizationKnowledge == StabilizationKnowledge.KNOWN_IMAGE_HOMOGRAPHY) add("KNOWN_DIGITAL_STABILIZATION_HOMOGRAPHY_APPLIED") })
    }

    private fun refusal(status: ProjectionStatus, reason: String) = CameraProjectionResult(status, null, null, null, null, listOf(reason))
}

enum class ExposureProjectionRegime { EFFECTIVELY_INSTANTANEOUS, FINITE_EXPOSURE_LOCALLY_LINEAR, NONLINEAR_EXPOSURE_INTEGRATED, INSUFFICIENTLY_MODELED }
data class ExposureIntegratedProjection(
    val regime: ExposureProjectionRegime,
    val centroidOutputPixel: Vector2?,
    val blurPathExtentPx: Double?,
    val exposureIntervalSeconds: ClosedFloatingPointRange<Double>?,
    val rowTimeSeconds: Double?,
    val linearityAudit: LocalLinearityAudit?,
    val diagnostics: List<String>,
)

object ExposureIntegratedCameraProjector {
    fun project(
        worldPoint: Vector3,
        observedSensorRow: Double,
        state: ContinuousCameraState,
        intrinsics: CameraIntrinsicsHypothesis,
        digital: DigitalImageTransform,
        timing: CaptureTimingEvidence,
        linearityRequirement: LinearityAuditConfiguration?,
    ): ExposureIntegratedProjection {
        val interval = timing.rowExposureIntervalSeconds(observedSensorRow) ?: return ExposureIntegratedProjection(
            ExposureProjectionRegime.INSUFFICIENTLY_MODELED, null, null, null, null, null,
            listOf("ROW_EXPOSURE_TIMING_NOT_IDENTIFIABLE", "GLOBAL_SHUTTER_NOT_ASSUMED"),
        )
        val duration = interval.endInclusive - interval.start
        val midpoint = (interval.start + interval.endInclusive) * 0.5
        val midpointProjection = CameraProjector.project(worldPoint, midpoint, state, intrinsics, digital)
        if (midpointProjection.status != ProjectionStatus.PROJECTED) return ExposureIntegratedProjection(ExposureProjectionRegime.INSUFFICIENTLY_MODELED, null, null, interval, midpoint, null, midpointProjection.diagnostics)
        if (duration == 0.0) return ExposureIntegratedProjection(ExposureProjectionRegime.EFFECTIVELY_INSTANTANEOUS, midpointProjection.outputPixel, 0.0, interval, midpoint, null, listOf("ZERO_DURATION_EXPOSURE_MODEL"))
        val model = TimeToPixelModel(worldPoint, state, intrinsics, digital, midpoint)
        val scope = UncertaintyScope("camera_projection", emptyList(), emptyList(), "output_image", timing.clockDomainId)
        val timeBlock = CorrelatedUncertaintyBlock(
            "exposure_time_uniform_variance", listOf(UncertainComponent("exposure_time_seconds", midpoint, "second", duration, scope)),
            listOf(listOf(duration * duration / 12.0)), listOf("dependency:exposure_timing"), timing.timingEvidenceNodeIds,
        )
        val audit = LocalLinearityAuditor.audit(timeBlock, model, linearityRequirement)
        val endpoints = listOf(interval.start, interval.endInclusive).map { CameraProjector.project(worldPoint, it, state, intrinsics, digital) }
        if (endpoints.any { it.status != ProjectionStatus.PROJECTED }) return ExposureIntegratedProjection(ExposureProjectionRegime.INSUFFICIENTLY_MODELED, null, null, interval, midpoint, audit, listOf("EXPOSURE_PATH_CROSSES_PROJECTION_DOMAIN") + endpoints.flatMap { it.diagnostics })
        val endpointPixels = endpoints.map { requireNotNull(it.outputPixel) }
        val extent = hypot(endpointPixels[1].x - endpointPixels[0].x, endpointPixels[1].y - endpointPixels[0].y)
        return if (audit.status == LinearityAuditStatus.ADEQUATE) ExposureIntegratedProjection(
            ExposureProjectionRegime.FINITE_EXPOSURE_LOCALLY_LINEAR, midpointProjection.outputPixel, extent, interval, midpoint, audit,
            listOf("MIDPOINT_EQUALS_MEAN_UNDER_AUDITED_LOCAL_LINEARITY", "BLUR_EXTENT_FROM_EXPOSURE_ENDPOINTS"),
        ) else if (audit.status == LinearityAuditStatus.INADEQUATE && audit.diagnostics.none { it.contains("BOUNDARY") || it.contains("DOMAIN") }) {
            val samples = gaussLegendre5(interval.start, interval.endInclusive).map { (time, weight) ->
                val projection = CameraProjector.project(worldPoint, time, state, intrinsics, digital)
                if (projection.status != ProjectionStatus.PROJECTED) return ExposureIntegratedProjection(ExposureProjectionRegime.INSUFFICIENTLY_MODELED, null, null, interval, midpoint, audit, listOf("NONLINEAR_EXPOSURE_QUADRATURE_PROJECTION_FAILED"))
                requireNotNull(projection.outputPixel) to weight
            }
            ExposureIntegratedProjection(ExposureProjectionRegime.NONLINEAR_EXPOSURE_INTEGRATED, Vector2(samples.sumOf { it.first.x * it.second }, samples.sumOf { it.first.y * it.second }), extent, interval, midpoint, audit,
                listOf("FIVE_POINT_GAUSS_LEGENDRE_EXPOSURE_CENTROID", "BLUR_IS_PATH_NOT_GENERIC_CONFIDENCE_INFLATION"))
        } else ExposureIntegratedProjection(ExposureProjectionRegime.INSUFFICIENTLY_MODELED, null, null, interval, midpoint, audit, audit.diagnostics + "EXPOSURE_MODEL_REFUSED")
    }
}

private class TimeToPixelModel(
    private val point: Vector3, private val state: ContinuousCameraState, private val intrinsics: CameraIntrinsicsHypothesis,
    private val digital: DigitalImageTransform, midpoint: Double,
) : NonlinearForwardModel {
    override val modelId = "org.framechanics.camera.continuous_time_pixel_projection"
    override val modelVersion = "1.0.0"
    override val outputIds = listOf("output_u_px", "output_v_px")
    override val outputUnits = listOf("pixel", "pixel")
    override val outputScales = listOf(1.0, 1.0)
    private val derivative = centralDerivative(midpoint)
    override fun evaluate(input: DoubleArray): DoubleArray = CameraProjector.project(point, input[0], state, intrinsics, digital).outputPixel!!.let { doubleArrayOf(it.x, it.y) }
    override fun analyticJacobian(input: DoubleArray) = arrayOf(doubleArrayOf(derivative.x), doubleArrayOf(derivative.y))
    override fun domainStatus(input: DoubleArray) = CameraProjector.project(point, input[0], state, intrinsics, digital).takeIf { it.status != ProjectionStatus.PROJECTED }?.status?.name
    private fun centralDerivative(time: Double): Vector2 {
        val scale = maxOf(abs(time), 1.0)
        val step = sqrt(Math.ulp(scale))
        val left = CameraProjector.project(point, time - step, state, intrinsics, digital).outputPixel ?: return Vector2(Double.NaN, Double.NaN)
        val right = CameraProjector.project(point, time + step, state, intrinsics, digital).outputPixel ?: return Vector2(Double.NaN, Double.NaN)
        return Vector2((right.x - left.x) / (2.0 * step), (right.y - left.y) / (2.0 * step))
    }
}

private fun distort(point: Vector2, distortion: LensDistortion): Vector2 {
    val r2 = point.x * point.x + point.y * point.y
    val radial = 1.0 + distortion.k1 * r2 + distortion.k2 * r2 * r2 + distortion.k3 * r2 * r2 * r2
    return Vector2(point.x * radial + 2.0 * distortion.p1 * point.x * point.y + distortion.p2 * (r2 + 2.0 * point.x * point.x),
        point.y * radial + distortion.p1 * (r2 + 2.0 * point.y * point.y) + 2.0 * distortion.p2 * point.x * point.y)
}

private fun applyDigital(sensor: Vector2, digital: DigitalImageTransform): Vector2? {
    if (digital.cropWidthPx <= 0.0 || digital.cropHeightPx <= 0.0 || digital.outputWidthPx <= 0 || digital.outputHeightPx <= 0 || digital.clockwiseOrientationDegrees !in setOf(0, 90, 180, 270)) return null
    var x = (sensor.x - digital.cropLeftPx) * digital.outputWidthPx / digital.cropWidthPx
    var y = (sensor.y - digital.cropTopPx) * digital.outputHeightPx / digital.cropHeightPx
    digital.stabilizationHomography?.let { h ->
        val transformed = h * Vector3(x, y, 1.0)
        if (transformed.z == 0.0) return null
        x = transformed.x / transformed.z; y = transformed.y / transformed.z
    }
    return when (digital.clockwiseOrientationDegrees) {
        0 -> Vector2(x, y)
        90 -> Vector2(digital.outputHeightPx - 1.0 - y, x)
        180 -> Vector2(digital.outputWidthPx - 1.0 - x, digital.outputHeightPx - 1.0 - y)
        else -> Vector2(y, digital.outputWidthPx - 1.0 - x)
    }
}

private fun rodrigues(rotationVector: Vector3): Matrix3 {
    val angle = rotationVector.norm()
    if (angle == 0.0) return Matrix3.IDENTITY
    val x = rotationVector.x / angle; val y = rotationVector.y / angle; val z = rotationVector.z / angle
    val c = cos(angle); val s = sin(angle); val one = 1.0 - c
    return Matrix3(listOf(
        listOf(c + x * x * one, x * y * one - z * s, x * z * one + y * s),
        listOf(y * x * one + z * s, c + y * y * one, y * z * one - x * s),
        listOf(z * x * one - y * s, z * y * one + x * s, c + z * z * one),
    ))
}

private fun gaussLegendre5(start: Double, end: Double): List<Pair<Double, Double>> {
    val nodes = listOf(-0.9061798459386640, -0.5384693101056831, 0.0, 0.5384693101056831, 0.9061798459386640)
    val weights = listOf(0.2369268850561891, 0.4786286704993665, 0.5688888888888889, 0.4786286704993665, 0.2369268850561891)
    val midpoint = (start + end) * 0.5; val half = (end - start) * 0.5
    return nodes.indices.map { midpoint + half * nodes[it] to weights[it] * 0.5 }
}
