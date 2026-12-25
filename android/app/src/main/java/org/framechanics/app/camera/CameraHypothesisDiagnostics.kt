package org.framechanics.app.camera

import kotlin.math.abs
import kotlin.math.sqrt

enum class CameraMotionModelKind {
    STATIC_CAMERA,
    TRANSLATION_DOMINANT_IMAGE_MOTION,
    PURE_ROTATION,
    COMBINED_SIX_DOF,
    PLANAR_PROJECTIVE,
    DEPTH_DEPENDENT_PARALLAX,
    MULTIPLE_MOTION_LAYERS,
    UNKNOWN_VENDOR_STABILIZATION,
    MODEL_INADEQUATE,
    INSUFFICIENT_GLOBAL_SCENE_SUPPORT,
}

enum class CameraIdentifiability {
    IDENTIFIABLE,
    WEAKLY_IDENTIFIABLE,
    MODEL_DEPENDENT,
    NOT_IDENTIFIABLE,
    INSUFFICIENT_DATA,
}

data class CameraGaugeDiagnostic(
    val metricTranslation: CameraIdentifiability,
    val rotation: CameraIdentifiability,
    val relativeDepth: CameraIdentifiability,
    val gauges: List<String>,
    val diagnostics: List<String>,
)

object CameraGaugeAnalyzer {
    fun analyze(state: ContinuousCameraState, hasMultipleRelativeDepths: Boolean, intrinsicsKnown: Boolean): CameraGaugeDiagnostic {
        val translationPresent = state.cameraCenterVelocityWorldPerSecond.norm() > 0.0
        val rotationPresent = state.angularVelocityCameraRadiansPerSecond.norm() > 0.0
        val gauges = mutableListOf<String>()
        val diagnostics = mutableListOf<String>()
        val translation = when {
            !translationPresent -> CameraIdentifiability.INSUFFICIENT_DATA
            state.metricTranslationScaleEstablished -> CameraIdentifiability.WEAKLY_IDENTIFIABLE
            else -> { gauges += "COMMON_SCENE_DEPTH_AND_CAMERA_TRANSLATION_SCALE"; CameraIdentifiability.NOT_IDENTIFIABLE }
        }
        val rotation = when {
            !rotationPresent -> CameraIdentifiability.INSUFFICIENT_DATA
            intrinsicsKnown -> CameraIdentifiability.WEAKLY_IDENTIFIABLE
            else -> { gauges += "FOCAL_ROTATION_CALIBRATION_COUPLING"; CameraIdentifiability.MODEL_DEPENDENT }
        }
        val depth = when {
            !translationPresent -> { diagnostics += "PURE_ROTATION_CARRIES_NO_TRANSLATIONAL_DEPTH_INFORMATION"; CameraIdentifiability.NOT_IDENTIFIABLE }
            hasMultipleRelativeDepths -> CameraIdentifiability.WEAKLY_IDENTIFIABLE
            else -> { diagnostics += "INSUFFICIENT_DEPTH_VARIATION_FOR_PARALLAX"; CameraIdentifiability.INSUFFICIENT_DATA }
        }
        if (!state.metricTranslationScaleEstablished && translationPresent) diagnostics += "OPTIMIZER_OR_REGULARIZATION_CANNOT_FIX_METRIC_SCALE_GAUGE"
        return CameraGaugeDiagnostic(translation, rotation, depth, gauges, diagnostics)
    }
}

data class MotionFieldObservation(
    val observationId: String,
    val displacementPx: Vector2,
    val standardDeviationPx: Double,
    val relativeInverseDepth: Double?,
    val selectedAsBackgroundUnderHypothesis: Boolean,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
)

data class CameraModelAdequacyRequirement(
    val minimumBackgroundSupport: Int,
    val minimumRelativeInverseDepthSpan: Double,
    val maximumNormalizedRmsResidual: Double,
    val minimumParallaxResidualReductionFraction: Double,
)

enum class SceneMotionDiagnosticStatus {
    STATIC_OR_TRANSLATION_IMAGE_MODEL_ADEQUATE,
    DEPTH_DEPENDENT_PARALLAX_SUPPORTED,
    COMPETING_CAMERA_EXPLANATIONS_NOT_IDENTIFIABLE,
    PLANAR_MODEL_CONDITIONAL,
    MODEL_INADEQUATE,
    INSUFFICIENT_GLOBAL_SCENE_SUPPORT,
    INVALID_INPUT,
}

data class SceneMotionDiagnostic(
    val status: SceneMotionDiagnosticStatus,
    val constantFlowNormalizedRms: Double?,
    val parallaxFlowNormalizedRms: Double?,
    val relativeInverseDepthSpan: Double?,
    val candidateModels: List<CameraMotionModelKind>,
    val diagnostics: List<String>,
)

/** Small deterministic diagnostic; it never calls an image region a physical background truth. */
object CameraSceneMotionDiagnostic {
    fun evaluate(observations: List<MotionFieldObservation>, requirement: CameraModelAdequacyRequirement): SceneMotionDiagnostic {
        if (requirement.minimumBackgroundSupport < 2 || requirement.minimumRelativeInverseDepthSpan < 0.0 || requirement.maximumNormalizedRmsResidual <= 0.0 || requirement.minimumParallaxResidualReductionFraction !in 0.0..1.0 ||
            observations.any { it.observationId.isBlank() || !it.displacementPx.x.isFinite() || !it.displacementPx.y.isFinite() || !it.standardDeviationPx.isFinite() || it.standardDeviationPx <= 0.0 || it.dependencyGroupIds.isEmpty() || it.lineageNodeIds.isEmpty() }
        ) return result(SceneMotionDiagnosticStatus.INVALID_INPUT, diagnostics = listOf("INVALID_MODEL_ADEQUACY_REQUIREMENT_OR_OBSERVATION"))
        val background = observations.filter(MotionFieldObservation::selectedAsBackgroundUnderHypothesis)
        if (background.size < requirement.minimumBackgroundSupport) return result(
            SceneMotionDiagnosticStatus.INSUFFICIENT_GLOBAL_SCENE_SUPPORT,
            candidates = listOf(CameraMotionModelKind.INSUFFICIENT_GLOBAL_SCENE_SUPPORT, CameraMotionModelKind.MULTIPLE_MOTION_LAYERS),
            diagnostics = listOf("BACKGROUND_MEMBERSHIP_IS_HYPOTHESIS_CONDITIONAL", "FOREGROUND_DOMINANCE_OR_SPARSE_SUPPORT"),
        )
        val constantX = weightedMean(background) { it.displacementPx.x }
        val constantY = weightedMean(background) { it.displacementPx.y }
        val constantRms = normalizedRms(background) { Vector2(constantX, constantY) }
        val withDepth = background.filter { it.relativeInverseDepth?.isFinite() == true }
        if (withDepth.size < requirement.minimumBackgroundSupport) {
            return if (constantRms <= requirement.maximumNormalizedRmsResidual) result(
                SceneMotionDiagnosticStatus.COMPETING_CAMERA_EXPLANATIONS_NOT_IDENTIFIABLE, constantRms,
                candidates = listOf(CameraMotionModelKind.TRANSLATION_DOMINANT_IMAGE_MOTION, CameraMotionModelKind.PURE_ROTATION, CameraMotionModelKind.PLANAR_PROJECTIVE),
                diagnostics = listOf("DEPTH_EVIDENCE_INSUFFICIENT", "IMAGE_FLOW_ALONE_DOES_NOT_IDENTIFY_OPTICAL_CAMERA_MOTION"),
            ) else result(SceneMotionDiagnosticStatus.MODEL_INADEQUATE, constantRms, candidates = listOf(CameraMotionModelKind.MULTIPLE_MOTION_LAYERS), diagnostics = listOf("GLOBAL_CONSTANT_FLOW_INADEQUATE_AND_DEPTH_UNAVAILABLE"))
        }
        val depths = withDepth.map { requireNotNull(it.relativeInverseDepth) }
        val span = depths.maxOrNull()!! - depths.minOrNull()!!
        if (span < requirement.minimumRelativeInverseDepthSpan) return result(
            if (constantRms <= requirement.maximumNormalizedRmsResidual) SceneMotionDiagnosticStatus.PLANAR_MODEL_CONDITIONAL else SceneMotionDiagnosticStatus.MODEL_INADEQUATE,
            constantRms, depthSpan = span,
            candidates = listOf(CameraMotionModelKind.PLANAR_PROJECTIVE, CameraMotionModelKind.PURE_ROTATION),
            diagnostics = listOf("DEPTH_SPAN_BELOW_DECLARED_PARALLAX_REQUIREMENT", "PLANAR_OR_NARROW_DEPTH_MODEL_CONDITIONAL"),
        )
        val fitX = weightedLine(withDepth) { it.displacementPx.x }
        val fitY = weightedLine(withDepth) { it.displacementPx.y }
        val parallaxRms = normalizedRms(withDepth) { observation ->
            val inverseDepth = requireNotNull(observation.relativeInverseDepth)
            Vector2(fitX.first + fitX.second * inverseDepth, fitY.first + fitY.second * inverseDepth)
        }
        val reduction = if (constantRms > 0.0) (constantRms - parallaxRms) / constantRms else 0.0
        return when {
            parallaxRms <= requirement.maximumNormalizedRmsResidual && reduction >= requirement.minimumParallaxResidualReductionFraction -> result(
                SceneMotionDiagnosticStatus.DEPTH_DEPENDENT_PARALLAX_SUPPORTED, constantRms, parallaxRms, span,
                listOf(CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX, CameraMotionModelKind.COMBINED_SIX_DOF),
                listOf("FLOW_VARIES_WITH_RELATIVE_INVERSE_DEPTH", "METRIC_TRANSLATION_SCALE_NOT_ESTABLISHED_BY_PARALLAX"),
            )
            constantRms <= requirement.maximumNormalizedRmsResidual && parallaxRms <= requirement.maximumNormalizedRmsResidual -> result(
                SceneMotionDiagnosticStatus.COMPETING_CAMERA_EXPLANATIONS_NOT_IDENTIFIABLE, constantRms, parallaxRms, span,
                listOf(CameraMotionModelKind.PURE_ROTATION, CameraMotionModelKind.PLANAR_PROJECTIVE, CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX),
                listOf("MULTIPLE_CAMERA_MODELS_MEET_DECLARED_RESIDUAL_REQUIREMENT", "DO_NOT_SELECT_BY_OPTIMIZER_CONVERGENCE"),
            )
            else -> result(
                SceneMotionDiagnosticStatus.MODEL_INADEQUATE, constantRms, parallaxRms, span,
                listOf(CameraMotionModelKind.MULTIPLE_MOTION_LAYERS, CameraMotionModelKind.UNKNOWN_VENDOR_STABILIZATION),
                listOf("SINGLE_GLOBAL_OR_DEPTH_LINEAR_MODEL_INADEQUATE", "RESIDUAL_STRUCTURE_MUST_NOT_BECOME_FALSE_BODY_MOTION"),
            )
        }
    }

    private fun weightedMean(values: List<MotionFieldObservation>, component: (MotionFieldObservation) -> Double): Double {
        val weights = values.map { 1.0 / (it.standardDeviationPx * it.standardDeviationPx) }
        return values.indices.sumOf { weights[it] * component(values[it]) } / weights.sum()
    }
    private fun weightedLine(values: List<MotionFieldObservation>, component: (MotionFieldObservation) -> Double): Pair<Double, Double> {
        val xMean = weightedMean(values) { requireNotNull(it.relativeInverseDepth) }
        val yMean = weightedMean(values, component)
        val numerator = values.sumOf { observation ->
            val weight = 1.0 / (observation.standardDeviationPx * observation.standardDeviationPx)
            weight * (requireNotNull(observation.relativeInverseDepth) - xMean) * (component(observation) - yMean)
        }
        val denominator = values.sumOf { observation ->
            val delta = requireNotNull(observation.relativeInverseDepth) - xMean
            delta * delta / (observation.standardDeviationPx * observation.standardDeviationPx)
        }
        val slope = if (denominator == 0.0) 0.0 else numerator / denominator
        return yMean - slope * xMean to slope
    }
    private fun normalizedRms(values: List<MotionFieldObservation>, prediction: (MotionFieldObservation) -> Vector2): Double = sqrt(values.sumOf { observation ->
        val predicted = prediction(observation)
        val dx = (observation.displacementPx.x - predicted.x) / observation.standardDeviationPx
        val dy = (observation.displacementPx.y - predicted.y) / observation.standardDeviationPx
        dx * dx + dy * dy
    } / (2.0 * values.size))

    private fun result(
        status: SceneMotionDiagnosticStatus, constant: Double? = null, parallax: Double? = null, depthSpan: Double? = null,
        candidates: List<CameraMotionModelKind> = emptyList(), diagnostics: List<String>,
    ) = SceneMotionDiagnostic(status, constant, parallax, depthSpan, candidates, diagnostics)
}
