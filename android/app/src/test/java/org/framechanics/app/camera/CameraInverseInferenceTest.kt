package org.framechanics.app.camera

import java.io.File
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.uncertainty.HypothesisResolutionStatus
import org.framechanics.app.uncertainty.UncertaintyScope
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraInverseInferenceTest {
    @Test fun `static camera and static scene retain zero-motion and competing calibrated image explanations`() {
        val result = CameraInverseInference.infer(problem(rays().mapIndexed { index, ray -> observation(index, ray, velocity = Vector2(0.0, 0.0)) }))
        val static = result.models.single { it.modelKind == CameraMotionModelKind.STATIC_CAMERA }
        assertEquals(0.0, static.residuals.whitenedResidualRms ?: Double.NaN, 1e-12)
        assertEquals(CameraInverseStatus.MULTIPLE_HYPOTHESES, result.status)
        assertNull(result.coordination?.resolvedHypothesisId)
    }

    @Test fun `pure rotation is recovered from spatially distributed rays with actual irregular PTS`() {
        val omega = Vector3(0.04, -0.025, 0.015)
        val result = CameraInverseInference.infer(problem(observations = rays().mapIndexed { index, ray ->
            observation(index, ray, dtUs = listOf(31_000L, 43_000L, 57_000L)[index % 3], velocity = rotationFlow(ray, omega))
        }))
        val rotation = result.models.single { it.modelKind == CameraMotionModelKind.PURE_ROTATION }
        assertTrue(rotation.optimization.converged)
        assertEquals(omega.x, value(rotation, "omega_x"), 2e-6)
        assertEquals(omega.y, value(rotation, "omega_y"), 2e-6)
        assertEquals(omega.z, value(rotation, "omega_z"), 2e-6)
        assertTrue(rotation.gauges.contains("PURE_ROTATION_CARRIES_NO_DEPTH_INFORMATION"))
        assertEquals(HypothesisResolutionStatus.RELATIVE_EVIDENCE_ONLY_NOT_IDENTIFIABLE, result.coordination?.status)
    }

    @Test fun `metric known depth admits metric translation conditionally`() {
        val translation = Vector3(0.3, -0.08, 0.04)
        val observations = rays().mapIndexed { index, ray ->
            val inverseDepth = listOf(0.2, 0.35, 0.5, 0.8)[index % 4]
            observation(index, ray, inverseDepth = inverseDepth, metricDepth = true, velocity = translationFlow(ray, translation, inverseDepth))
        }
        val result = CameraInverseInference.infer(problem(observations = observations))
        val fit = result.models.single { it.modelKind == CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX }
        assertEquals(translation.x, value(fit, "translation_x"), 2e-6)
        assertEquals(translation.y, value(fit, "translation_y"), 2e-6)
        assertEquals(translation.z, value(fit, "translation_z"), 2e-6)
        assertFalse(fit.gauges.contains("COMMON_SCENE_DEPTH_AND_CAMERA_TRANSLATION_SCALE"))
        assertEquals("METRIC_INVERSE_DEPTH_ADMITTED_CONDITIONALLY", result.depthParallaxState)
    }

    @Test fun `relative depth recovers only scale dependent translation combination`() {
        val translation = Vector3(0.2, 0.0, 0.03)
        val observations = rays().mapIndexed { index, ray ->
            val inverseDepth = listOf(0.2, 0.4, 0.7, 1.0)[index % 4]
            observation(index, ray, inverseDepth = inverseDepth, metricDepth = false, velocity = translationFlow(ray, translation, inverseDepth))
        }
        val result = CameraInverseInference.infer(problem(observations = observations))
        val fit = result.models.single { it.modelKind == CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX }
        assertTrue(fit.gauges.contains("COMMON_SCENE_DEPTH_AND_CAMERA_TRANSLATION_SCALE"))
        assertTrue(fit.unresolvedQuantities.contains("METRIC_TRANSLATION_MAGNITUDE"))
        assertTrue(fit.parameters.take(3).all { it.identifiability == ScientificIdentifiabilityStatus.MODEL_DEPENDENT })
        assertEquals("RELATIVE_INVERSE_DEPTH_ONLY_COMMON_SCALE_GAUGE", result.depthParallaxState)
    }

    @Test fun `joint correlated covariance is whitened without diagonal approximation`() {
        val omega = Vector3(0.01, -0.02, 0.005)
        val observations = rays().mapIndexed { index, ray -> observation(index, ray, velocity = rotationFlow(ray, omega), dependency = "shared_frame") }
        val dimension = observations.size * 2
        val covariance = List(dimension) { row -> List(dimension) { column -> if (row == column) 0.04 else if (row / 2 == column / 2) 0.01 else 0.004 } }
        val result = CameraInverseInference.infer(problem(observations, covariance))
        val fit = result.models.single { it.modelKind == CameraMotionModelKind.PURE_ROTATION }
        assertEquals("POSITIVE_DEFINITE", fit.residuals.covarianceWhiteningStatus)
        assertTrue(fit.residuals.diagnostics.contains("NO_JITTER_OR_DIAGONAL_APPROXIMATION"))
        assertNotNull(fit.identifiabilityAudit)
    }

    @Test fun `singular covariance exact subspace is retained rather than jittered`() {
        val observations = rays().mapIndexed { index, ray -> observation(index, ray, velocity = Vector2(0.0, 0.0)) }
        val dimension = observations.size * 2
        val covariance = List(dimension) { row -> List(dimension) { column -> if (row == column && row > 0) 0.04 else 0.0 } }
        val result = CameraInverseInference.infer(problem(observations, covariance))
        assertTrue(result.models.any { it.residuals.covarianceWhiteningStatus == "SEMIDEFINITE_EXACT_SUBSPACE" })
        assertTrue(result.models.flatMap { it.residuals.diagnostics }.contains("ZERO_VARIANCE_MODES_RETAINED_AS_EXACT_EQUALITIES"))
    }

    @Test fun `deterministic robust fit downweights gross mismatch but preserves alternatives`() {
        val omega = Vector3(0.02, -0.01, 0.01)
        val observations = rays().mapIndexed { index, ray ->
            val flow = rotationFlow(ray, omega).let { if (index == 0) Vector2(it.x + 8.0, it.y - 5.0) else it }
            observation(index, ray, velocity = flow, track = if (index == 0) "mismatch" else "static")
        }
        val result = CameraInverseInference.infer(problem(observations))
        val fit = result.models.single { it.modelKind == CameraMotionModelKind.PURE_ROTATION }
        assertTrue(fit.residuals.effectiveDownweightedModes > 0)
        assertEquals(HypothesisResolutionStatus.RELATIVE_EVIDENCE_ONLY_NOT_IDENTIFIABLE, result.coordination?.status)
        assertTrue(result.diagnostics.contains("ROBUST_DOWNWEIGHTING_DOES_NOT_ASSIGN_FOREGROUND_IDENTITY"))
    }

    @Test fun `unknown focal and uncertain distortion refuse camera pose`() {
        val base = problem(rays().mapIndexed { index, ray -> observation(index, ray, velocity = Vector2(0.0, 0.0)) })
        val unknownFocal = CameraInverseInference.infer(base.copy(intrinsics = base.intrinsics.copy(fxPx = null, intrinsicsKnowledge = CalibrationKnowledge.UNKNOWN)))
        assertEquals(CameraInverseStatus.NOT_IDENTIFIABLE, unknownFocal.status)
        assertTrue(unknownFocal.diagnostics.contains("FOCAL_DEPTH_ROTATION_COUPLING_WITHHELD"))
        val uncertainDistortion = CameraInverseInference.infer(base.copy(intrinsics = base.intrinsics.copy(distortionKnowledge = CalibrationKnowledge.PARTIALLY_KNOWN)))
        assertEquals(CameraInverseStatus.NOT_IDENTIFIABLE, uncertainDistortion.status)
        assertTrue(uncertainDistortion.diagnostics.contains("DISTORTION_MOTION_COUPLING_WITHHELD"))
    }

    @Test fun `known nonzero distortion is inverted before rotation recovery`() {
        val lens = LensDistortion(-0.08, 0.015, 0.001, -0.001, 0.0)
        val omega = Vector3(0.015, -0.02, 0.008)
        val observations = rays().mapIndexed { index, ray ->
            val dtUs = 50_000L; val dt = dtUs / 1_000_000.0
            val endRay = rotationFlow(ray, omega).let { Vector2(ray.x + it.x * dt, ray.y + it.y * dt) }
            val startDistorted = distort(ray, lens); val endDistorted = distort(endRay, lens)
            observation(index, ray, dtUs, Vector2(0.0, 0.0)).copy(
                fromSensorPixel = Vector2(500.0 * startDistorted.x + 320.0, 500.0 * startDistorted.y + 240.0),
                toSensorPixel = Vector2(500.0 * endDistorted.x + 320.0, 500.0 * endDistorted.y + 240.0),
            )
        }
        val base = problem(observations)
        val result = CameraInverseInference.infer(base.copy(intrinsics = base.intrinsics.copy(distortion = lens)))
        val rotation = result.models.single { it.modelKind == CameraMotionModelKind.PURE_ROTATION }
        assertEquals(omega.x, value(rotation, "omega_x"), 5e-5)
        assertTrue(result.calibrationState.contains("DISTORTION"))
    }

    @Test fun `known rolling readout uses row-dependent elapsed time while unknown readout preserves ambiguity`() {
        val omega = Vector3(0.0, -0.02, 0.0); val skewUs = 20_000L; val height = 480
        val observations = rays().mapIndexed { index, ray ->
            val startRow = 500.0 * ray.y + 240.0
            val nominalDtUs = 50_000L
            val provisional = rotationFlow(ray, omega)
            val provisionalEndRow = 500.0 * (ray.y + provisional.y * nominalDtUs / 1_000_000.0) + 240.0
            val effectiveDtUs = nominalDtUs + ((provisionalEndRow - startRow) / (height - 1.0) * skewUs).toLong()
            observation(index, ray, nominalDtUs, rotationFlow(ray, omega)).let { base ->
                val effective = effectiveDtUs / 1_000_000.0
                base.copy(toSensorPixel = Vector2(500.0 * (ray.x + provisional.x * effective) + 320.0, 500.0 * (ray.y + provisional.y * effective) + 240.0), toSensorRow = 500.0 * (ray.y + provisional.y * effective) + 240.0)
            }
        }
        val base = problem(observations)
        val known = CameraInverseInference.infer(base.copy(timing = base.timing.copy(rollingShutterSkewUs = skewUs, activeArrayHeightRows = height, readoutKnowledge = CalibrationKnowledge.CALIBRATED)))
        assertEquals(omega.y, value(known.models.single { it.modelKind == CameraMotionModelKind.PURE_ROTATION }, "omega_y"), 1e-4)
        val unknown = CameraInverseInference.infer(base.copy(timing = base.timing.copy(rollingShutterSkewUs = null, readoutKnowledge = CalibrationKnowledge.PARTIALLY_KNOWN)))
        assertEquals("ROLLING_SHUTTER_CAMERA_MOTION_AMBIGUITY", unknown.rollingShutterState)
    }

    @Test fun `dropped fragments remain usable but insufficient and foreground dominated support abstains`() {
        val retained = rays().take(5).mapIndexed { index, ray -> observation(index, ray, velocity = rotationFlow(ray, Vector3(0.01, 0.0, 0.0))) }
        assertTrue(CameraInverseInference.infer(problem(retained)).models.isNotEmpty())
        val sparse = retained.mapIndexed { index, value -> value.copy(selectedAsStaticSceneUnderHypothesis = index < 2) }
        val refused = CameraInverseInference.infer(problem(sparse))
        assertEquals(CameraInverseStatus.INSUFFICIENT_DATA, refused.status)
        assertTrue(refused.diagnostics.contains("INSUFFICIENT_STATIC_SCENE_SUPPORT"))
    }

    @Test fun `narrow baseline keeps static and motion alternatives instead of promoting tiny translation`() {
        val observations = rays().mapIndexed { index, ray -> observation(index, ray, velocity = translationFlow(ray, Vector3(1e-5, 0.0, 0.0), 0.5), inverseDepth = 0.5) }
        val result = CameraInverseInference.infer(problem(observations))
        assertEquals(CameraInverseStatus.MULTIPLE_HYPOTHESES, result.status)
        assertTrue(result.models.any { it.modelKind == CameraMotionModelKind.STATIC_CAMERA && it.relativeEvidenceScore > 0.0 })
        assertTrue(result.models.any { it.modelKind == CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX && it.relativeEvidenceScore > 0.0 })
    }

    @Test fun `deliberate nonlinear model inadequacy remains explicit and is not converted to body motion`() {
        val observations = rays().mapIndexed { index, ray ->
            val adversarial = Vector2(if (index % 2 == 0) 30.0 else -25.0, if (index % 3 == 0) 18.0 else -14.0)
            observation(index, ray, velocity = adversarial, track = "layer_${index % 2}")
        }
        val result = CameraInverseInference.infer(problem(observations))
        assertTrue(result.models.any { it.modelKind == CameraMotionModelKind.MODEL_INADEQUATE })
        assertTrue(result.models.any { it.modelKind == CameraMotionModelKind.MULTIPLE_MOTION_LAYERS })
        assertTrue(result.models.flatMap { it.diagnostics }.none { it.contains("BODY_IDENTIFIED") })
    }

    @Test fun `unknown stabilization retains image nuisance and withholds physical trajectory`() {
        val base = problem(rays().mapIndexed { index, ray -> observation(index, ray, velocity = Vector2(0.0, 0.0)) })
        val result = CameraInverseInference.infer(base.copy(stabilizationKnowledge = StabilizationKnowledge.UNKNOWN_VENDOR_TRANSFORM))
        assertEquals(CameraInverseStatus.NOT_IDENTIFIABLE, result.status)
        assertEquals(CameraMotionModelKind.UNKNOWN_VENDOR_STABILIZATION, result.models.single().modelKind)
        assertTrue(result.models.single().unresolvedQuantities.contains("PHYSICAL_CAMERA_TRAJECTORY"))
    }

    @Test fun `missing readout never becomes global shutter and strong blur remains conditional`() {
        val observations = rays().mapIndexed { index, ray -> observation(index, ray, velocity = Vector2(0.0, 0.0)).copy(blurExtentPx = 4.0) }
        val base = problem(observations)
        val result = CameraInverseInference.infer(base.copy(timing = base.timing.copy(readoutKnowledge = CalibrationKnowledge.UNKNOWN, rollingShutterSkewUs = null)))
        assertEquals("READOUT_UNKNOWN_GLOBAL_SHUTTER_NOT_ASSUMED", result.rollingShutterState)
        assertTrue(result.exposureBlurState.contains("FINITE_EXPOSURE_BLUR_RETAINED"))
    }

    @Test fun `collinear feature support leaves physical camera parameters unresolved`() {
        val collinear = (-4..4).mapIndexed { index, step -> Vector2(step * 0.08, 0.0) }.mapIndexed { index, ray -> observation(index, ray, velocity = rotationFlow(ray, Vector3(0.02, 0.01, 0.01))) }
        val result = CameraInverseInference.infer(problem(collinear))
        val general = result.models.single { it.modelKind == CameraMotionModelKind.PLANAR_PROJECTIVE }
        assertTrue(requireNotNull(general.identifiabilityAudit).analysis.nullity > 0)
        assertTrue(general.parameters.any { it.identifiability == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE })
    }

    @Test fun `thirty preregistered adversarial cases each declare a scientific outcome`() {
        val file = listOf(File("testdata/camera/inverse_adversarial_cases_v2.json"), File("../testdata/camera/inverse_adversarial_cases_v2.json"), File("../../testdata/camera/inverse_adversarial_cases_v2.json")).firstOrNull(File::isFile)
            ?: error("camera inverse adversarial manifest not found")
        val cases = JSONObject(file.readText()).getJSONArray("cases")
        assertEquals(30, cases.length())
        val ids = (0 until cases.length()).map { cases.getJSONObject(it).getString("case_id") }
        assertEquals(30, ids.distinct().size)
        assertTrue((0 until cases.length()).all { cases.getJSONObject(it).getString("scientific_reason").isNotBlank() })
    }

    private fun value(model: CameraModelInverseResult, id: String) = requireNotNull(model.parameters.single { it.parameterId == id }.value)
    private fun rays() = listOf(
        Vector2(-0.45, -0.32), Vector2(-0.12, -0.38), Vector2(0.31, -0.29), Vector2(0.48, -0.04),
        Vector2(-0.41, 0.08), Vector2(-0.08, 0.04), Vector2(0.24, 0.17), Vector2(0.43, 0.35),
        Vector2(-0.28, 0.39), Vector2(0.07, 0.42), Vector2(0.19, -0.08), Vector2(-0.19, 0.22),
    )
    private fun rotationFlow(ray: Vector2, omega: Vector3) = Vector2(
        ray.x * ray.y * omega.x - (1.0 + ray.x * ray.x) * omega.y + ray.y * omega.z,
        (1.0 + ray.y * ray.y) * omega.x - ray.x * ray.y * omega.y - ray.x * omega.z,
    )
    private fun translationFlow(ray: Vector2, translation: Vector3, inverseDepth: Double) = Vector2(
        (-translation.x + ray.x * translation.z) * inverseDepth,
        (-translation.y + ray.y * translation.z) * inverseDepth,
    )
    private fun distort(point: Vector2, lens: LensDistortion): Vector2 {
        val radius2 = point.x * point.x + point.y * point.y
        val radial = 1.0 + lens.k1 * radius2 + lens.k2 * radius2 * radius2 + lens.k3 * radius2 * radius2 * radius2
        return Vector2(point.x * radial + 2.0 * lens.p1 * point.x * point.y + lens.p2 * (radius2 + 2.0 * point.x * point.x),
            point.y * radial + lens.p1 * (radius2 + 2.0 * point.y * point.y) + 2.0 * lens.p2 * point.x * point.y)
    }
    private fun observation(
        index: Int, ray: Vector2, dtUs: Long = 50_000L, velocity: Vector2, inverseDepth: Double? = null,
        metricDepth: Boolean = false, dependency: String = "frame_and_track", track: String = "track_$index",
    ): CameraInverseObservation {
        val fx = 500.0; val fy = 500.0; val cx = 320.0; val cy = 240.0; val dt = dtUs / 1_000_000.0
        val start = Vector2(fx * ray.x + cx, fy * ray.y + cy)
        val end = Vector2(fx * (ray.x + velocity.x * dt) + cx, fy * (ray.y + velocity.y * dt) + cy)
        return CameraInverseObservation("feature_$index", track, start, end, index * 1_000_000L, index * 1_000_000L + dtUs,
            start.y, end.y, inverseDepth, metricDepth, true, listOf(dependency), listOf("gate2"))
    }
    private fun problem(observations: List<CameraInverseObservation>, covariance: List<List<Double>>? = null): CameraInverseProblem {
        val dimension = observations.size * 2
        return CameraInverseProblem(
            "analytic", observations, covariance ?: List(dimension) { row -> List(dimension) { column -> if (row == column) 0.04 else 0.0 } },
            CameraIntrinsicsHypothesis("wide", "wide_640x480", 640, 480, 500.0, 500.0, 320.0, 240.0,
                LensDistortion(0.0, 0.0, 0.0, 0.0), CalibrationKnowledge.CALIBRATED, CalibrationKnowledge.CALIBRATED, listOf("calibration")),
            CameraInverseTiming(0, 480, 10_000, CalibrationKnowledge.CALIBRATED, CalibrationKnowledge.CALIBRATED, listOf("clock")),
            StabilizationKnowledge.KNOWN_NONE, UncertaintyScope("scene", emptyList(), emptyList(), "camera_sensor_pixel", "camera_clock"),
            observations.flatMap { it.dependencyGroupIds }.distinct(), listOf("gate2", "calibration", "clock"),
        )
    }
}
