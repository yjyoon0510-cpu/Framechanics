package org.framechanics.app.camera

import kotlin.math.abs
import org.framechanics.app.uncertainty.LinearityAuditConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HarshSceneCameraKernelTest {
    @Test fun `fixed camera moving body and moving camera static scene remain distinct generative causes`() {
        val static = state()
        val movingCamera = state(centerVelocity = Vector3(1.0, 0.0, 0.0), metricScale = false)
        val initial = pixel(Vector3(0.0, 0.0, 5.0), 0.0, static)
        val movingBody = pixel(Vector3(1.0, 0.0, 5.0), 1.0, static)
        val cameraMotion = pixel(Vector3(0.0, 0.0, 5.0), 1.0, movingCamera)
        assertTrue(movingBody.x > initial.x)
        assertTrue(cameraMotion.x < initial.x)
    }

    @Test fun `moving camera and moving body compose in continuous world time`() {
        val camera = state(centerVelocity = Vector3(0.5, 0.0, 0.0), metricScale = true)
        val bodyWorldAtOneSecond = Vector3(1.0, 0.0, 5.0)
        assertEquals(370.0, pixel(bodyWorldAtOneSecond, 1.0, camera).x, 1e-10)
    }

    @Test fun `pure rotation is depth independent along a common ray`() {
        val rotating = state(angularVelocity = Vector3(0.0, 0.1, 0.0))
        val near = pixel(Vector3(1.0, 0.0, 5.0), 1.0, rotating)
        val far = pixel(Vector3(2.0, 0.0, 10.0), 1.0, rotating)
        assertEquals(near.x, far.x, 1e-10)
        assertEquals(CameraIdentifiability.NOT_IDENTIFIABLE, CameraGaugeAnalyzer.analyze(rotating, true, true).relativeDepth)
    }

    @Test fun `camera translation produces depth dependent parallax`() {
        val translating = state(centerVelocity = Vector3(1.0, 0.0, 0.0), metricScale = false)
        val nearFlow = pixel(Vector3(0.0, 0.0, 5.0), 1.0, translating).x - pixel(Vector3(0.0, 0.0, 5.0), 0.0, translating).x
        val farFlow = pixel(Vector3(0.0, 0.0, 10.0), 1.0, translating).x - pixel(Vector3(0.0, 0.0, 10.0), 0.0, translating).x
        assertEquals(2.0, nearFlow / farFlow, 1e-10)
    }

    @Test fun `common scene depth and translation scaling is an explicit gauge`() {
        val first = state(centerVelocity = Vector3(1.0, 0.0, 0.0), metricScale = false)
        val second = state(centerVelocity = Vector3(2.0, 0.0, 0.0), metricScale = false)
        assertEquals(pixel(Vector3(0.0, 0.0, 5.0), 1.0, first).x, pixel(Vector3(0.0, 0.0, 10.0), 1.0, second).x, 1e-10)
        val gauge = CameraGaugeAnalyzer.analyze(first, true, true)
        assertEquals(CameraIdentifiability.NOT_IDENTIFIABLE, gauge.metricTranslation)
        assertTrue(gauge.gauges.contains("COMMON_SCENE_DEPTH_AND_CAMERA_TRANSLATION_SCALE"))
    }

    @Test fun `rolling shutter row time uses first row exposure timing and never nominal fps`() {
        val timing = timing(startUs = 1_000_000, durationUs = 10_000, skewUs = 20_000, height = 101, ptsUs = 8_765_432)
        val first = requireNotNull(timing.rowExposureIntervalSeconds(0.0))
        val last = requireNotNull(timing.rowExposureIntervalSeconds(100.0))
        assertEquals(0.02, last.start - first.start, 1e-12)
        assertEquals(1.0, first.start, 0.0)
        assertNotEquals(timing.presentationTimeUs / 1_000_000.0, first.start, 0.0)
    }

    @Test fun `missing rolling shutter metadata refuses global shutter assumption`() {
        val missing = timing(skewUs = null)
        val result = ExposureIntegratedCameraProjector.project(Vector3(0.0, 0.0, 5.0), 50.0, state(), intrinsics(), digital(), missing, LinearityAuditConfiguration(0.1, 0.1))
        assertEquals(ExposureProjectionRegime.INSUFFICIENTLY_MODELED, result.regime)
        assertTrue(result.diagnostics.contains("GLOBAL_SHUTTER_NOT_ASSUMED"))
    }

    @Test fun `finite exposure lateral motion passes midpoint audit and reports blur path`() {
        val result = ExposureIntegratedCameraProjector.project(
            Vector3(0.0, 0.0, 5.0), 50.0, state(centerVelocity = Vector3(1.0, 0.0, 0.0), metricScale = true), intrinsics(), digital(),
            timing(durationUs = 20_000, skewUs = 0), LinearityAuditConfiguration(1e-4, 1e-4),
        )
        assertEquals(ExposureProjectionRegime.FINITE_EXPOSURE_LOCALLY_LINEAR, result.regime)
        assertTrue(requireNotNull(result.blurPathExtentPx) > 0.0)
    }

    @Test fun `nonlinear approach motion routes to exposure quadrature under strict audit`() {
        val result = ExposureIntegratedCameraProjector.project(
            Vector3(0.5, 0.0, 1.0), 50.0, state(centerVelocity = Vector3(0.0, 0.0, 5.0), metricScale = true), intrinsics(), digital(),
            timing(startUs = 0, durationUs = 100_000, skewUs = 0), LinearityAuditConfiguration(1e-6, 1e-6),
        )
        assertEquals(ExposureProjectionRegime.NONLINEAR_EXPOSURE_INTEGRATED, result.regime)
        assertTrue(result.diagnostics.contains("FIVE_POINT_GAUSS_LEGENDRE_EXPOSURE_CENTROID"))
    }

    @Test fun `irregular PTS are consumed as supplied and not rebuilt from frame index`() {
        val first = timing(ptsUs = 0, startUs = 0)
        val second = timing(ptsUs = 41_237, startUs = 41_000)
        val third = timing(ptsUs = 107_991, startUs = 107_000)
        assertEquals(listOf(0L, 41_237L, 107_991L), listOf(first.presentationTimeUs, second.presentationTimeUs, third.presentationTimeUs))
        assertNotEquals(second.presentationTimeUs - first.presentationTimeUs, third.presentationTimeUs - second.presentationTimeUs)
    }

    @Test fun `unknown calibration and vendor stabilization remain explicit refusals`() {
        val unknownIntrinsics = intrinsics().copy(intrinsicsKnowledge = CalibrationKnowledge.UNKNOWN)
        assertEquals(ProjectionStatus.CALIBRATION_UNRESOLVED, CameraProjector.project(Vector3(0.0, 0.0, 5.0), 0.0, state(), unknownIntrinsics, digital()).status)
        val unknownStabilization = digital().copy(stabilizationKnowledge = StabilizationKnowledge.UNKNOWN_VENDOR_TRANSFORM)
        val result = CameraProjector.project(Vector3(0.0, 0.0, 5.0), 0.0, state(), intrinsics(), unknownStabilization)
        assertEquals(ProjectionStatus.DIGITAL_TRANSFORM_UNRESOLVED, result.status)
        assertNull(result.outputPixel)
    }

    @Test fun `calibration cannot cross camera module or configuration`() {
        val mismatch = intrinsics().copy(cameraModuleId = "telephoto")
        val result = CameraProjector.project(Vector3(0.0, 0.0, 5.0), 0.0, state(), mismatch, digital())
        assertEquals(ProjectionStatus.CALIBRATION_UNRESOLVED, result.status)
        assertTrue(result.diagnostics.contains("CAMERA_MODULE_OR_CONFIGURATION_CALIBRATION_SCOPE_MISMATCH"))
    }

    @Test fun `planar or narrow depth support retains conditional projective alternatives`() {
        val observations = flowObservations(listOf(1.0, 1.0, 1.0, 1.0)) { 3.0 }
        val result = CameraSceneMotionDiagnostic.evaluate(observations, requirement())
        assertEquals(SceneMotionDiagnosticStatus.PLANAR_MODEL_CONDITIONAL, result.status)
        assertTrue(result.candidateModels.contains(CameraMotionModelKind.PLANAR_PROJECTIVE))
    }

    @Test fun `nonplanar inverse depth flow supports parallax without metric scale`() {
        val depths = listOf(0.2, 0.4, 0.8, 1.0)
        val observations = flowObservations(depths) { depth -> 2.0 + 8.0 * depth }
        val result = CameraSceneMotionDiagnostic.evaluate(observations, requirement())
        assertEquals(SceneMotionDiagnosticStatus.DEPTH_DEPENDENT_PARALLAX_SUPPORTED, result.status)
        assertTrue(result.diagnostics.contains("METRIC_TRANSLATION_SCALE_NOT_ESTABLISHED_BY_PARALLAX"))
    }

    @Test fun `sparse or foreground dominated support refuses global camera claim`() {
        val sparse = flowObservations(listOf(0.2, 0.4, 0.8, 1.0)) { 3.0 }.mapIndexed { index, observation -> observation.copy(selectedAsBackgroundUnderHypothesis = index == 0) }
        val result = CameraSceneMotionDiagnostic.evaluate(sparse, requirement())
        assertEquals(SceneMotionDiagnosticStatus.INSUFFICIENT_GLOBAL_SCENE_SUPPORT, result.status)
        assertTrue(result.diagnostics.contains("FOREGROUND_DOMINANCE_OR_SPARSE_SUPPORT"))
    }

    @Test fun `two adequate camera explanations remain not identifiable`() {
        val observations = flowObservations(listOf(0.2, 0.5, 0.8, 1.0)) { 3.0 }
        val result = CameraSceneMotionDiagnostic.evaluate(observations, requirement().copy(minimumRelativeInverseDepthSpan = 0.1))
        assertEquals(SceneMotionDiagnosticStatus.COMPETING_CAMERA_EXPLANATIONS_NOT_IDENTIFIABLE, result.status)
        assertTrue(result.candidateModels.size > 1)
    }

    @Test fun `structured residuals mark global model inadequate rather than body motion`() {
        val displacements = listOf(Vector2(-10.0, 0.0), Vector2(10.0, 5.0), Vector2(-8.0, -4.0), Vector2(12.0, 3.0))
        val observations = displacements.mapIndexed { index, displacement -> MotionFieldObservation("f$index", displacement, 0.1, listOf(0.2, 0.5, 0.8, 1.0)[index], true, listOf("dep"), listOf("features")) }
        val result = CameraSceneMotionDiagnostic.evaluate(observations, requirement())
        assertEquals(SceneMotionDiagnosticStatus.MODEL_INADEQUATE, result.status)
        assertTrue(result.diagnostics.contains("RESIDUAL_STRUCTURE_MUST_NOT_BECOME_FALSE_BODY_MOTION"))
    }

    private fun pixel(point: Vector3, time: Double, state: ContinuousCameraState) = requireNotNull(CameraProjector.project(point, time, state, intrinsics(), digital()).outputPixel)
    private fun state(centerVelocity: Vector3 = Vector3(0.0, 0.0, 0.0), angularVelocity: Vector3 = Vector3(0.0, 0.0, 0.0), metricScale: Boolean = true) = ContinuousCameraState(
        "wide", "1920x1080", 0.0, Vector3(0.0, 0.0, 0.0), Matrix3.IDENTITY, centerVelocity, angularVelocity, metricScale,
    )
    private fun intrinsics() = CameraIntrinsicsHypothesis("wide", "1920x1080", 640, 480, 500.0, 500.0, 320.0, 240.0, LensDistortion(0.0, 0.0, 0.0, 0.0), CalibrationKnowledge.CALIBRATED, CalibrationKnowledge.CALIBRATED, listOf("calibration"))
    private fun digital() = DigitalImageTransform(0.0, 0.0, 640.0, 480.0, 640, 480, 0, StabilizationKnowledge.KNOWN_NONE)
    private fun timing(ptsUs: Long = 1_000_000, startUs: Long? = 1_000_000, durationUs: Long? = 10_000, skewUs: Long? = 20_000, height: Int? = 101) = CaptureTimingEvidence(ptsUs, startUs, durationUs, skewUs, height, CaptureTimestampSemantics.FIRST_ACTIVE_ROW_EXPOSURE_START, "camera_clock", listOf("timing"))
    private fun requirement() = CameraModelAdequacyRequirement(3, 0.2, 1.0, 0.25)
    private fun flowObservations(depths: List<Double>, x: (Double) -> Double) = depths.mapIndexed { index, depth ->
        MotionFieldObservation("f$index", Vector2(x(depth), 0.0), 0.1, depth, true, listOf("dep:frame"), listOf("features"))
    }
}
