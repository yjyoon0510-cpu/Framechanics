package org.framechanics.app.camera

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt
import org.framechanics.app.identifiability.CorrelatedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.CorrelatedIdentifiabilityResult
import org.framechanics.app.identifiability.CorrelatedSensitivityBlock
import org.framechanics.app.identifiability.LinearizedParameter
import org.framechanics.app.identifiability.LinearizedTarget
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.uncertainty.CorrelatedUncertaintyBlock
import org.framechanics.app.uncertainty.DiscreteHypothesisCoordinator
import org.framechanics.app.uncertainty.DiscreteWeightSemantics
import org.framechanics.app.uncertainty.HypothesisCoordinationResult
import org.framechanics.app.uncertainty.ScientificHypothesisAlternative
import org.framechanics.app.uncertainty.ScientificHypothesisSet
import org.framechanics.app.uncertainty.UncertainComponent
import org.framechanics.app.uncertainty.UncertaintyScope
import org.framechanics.app.uncertainty.symmetricEigen

const val CAMERA_INVERSE_ALGORITHM_ID = "org.framechanics.camera.covariance_robust_local_inverse"
const val CAMERA_INVERSE_ALGORITHM_VERSION = "2.0.0"

/**
 * A single admitted feature displacement. Coordinates are distorted sensor pixels; the
 * inverse performs its own calibrated undistortion before evaluating the differential of
 * [CameraProjector]'s perspective model. PTS values are evidence, never reconstructed FPS.
 */
data class CameraInverseObservation(
    val observationId: String,
    val trackFragmentId: String,
    val fromSensorPixel: Vector2,
    val toSensorPixel: Vector2,
    val fromPresentationTimeUs: Long,
    val toPresentationTimeUs: Long,
    val fromSensorRow: Double,
    val toSensorRow: Double,
    val relativeInverseDepth: Double?,
    val inverseDepthIsMetric: Boolean,
    val selectedAsStaticSceneUnderHypothesis: Boolean,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
    val blurExtentPx: Double? = null,
    /** True only when admitted appearance evidence cannot discriminate this correspondence. */
    val appearanceCorrespondenceAmbiguous: Boolean = false,
)

data class CameraInverseTiming(
    val rollingShutterSkewUs: Long?,
    val activeArrayHeightRows: Int?,
    val exposureDurationUs: Long?,
    val readoutKnowledge: CalibrationKnowledge,
    val exposureKnowledge: CalibrationKnowledge,
    val timingEvidenceNodeIds: List<String>,
)

data class CameraInverseProblem(
    val problemId: String,
    val observations: List<CameraInverseObservation>,
    /** Interleaved residual ordering: [u0,v0,u1,v1,...], in squared sensor pixels. */
    val jointLocalizationCovariancePx2: List<List<Double>>,
    val intrinsics: CameraIntrinsicsHypothesis,
    val timing: CameraInverseTiming,
    val stabilizationKnowledge: StabilizationKnowledge,
    val scope: UncertaintyScope,
    val covarianceDependencyGroupIds: List<String>,
    val provenanceNodeIds: List<String>,
)

data class CameraInverseConfiguration(
    val minimumStaticSceneSupport: Int = 4,
    /** Huber's 95%-Gaussian-efficiency tuning constant; fixed by the declared loss, not data. */
    val huberNormalEfficiencyConstant: Double = 1.345,
    val maximumIterations: Int = 30,
)

enum class CameraInverseStatus {
    INFERRED_CONDITIONALLY,
    MULTIPLE_HYPOTHESES,
    NOT_IDENTIFIABLE,
    INSUFFICIENT_DATA,
    MODEL_INADEQUATE,
    INVALID_INPUT,
    NUMERICAL_FAILURE,
}

enum class CameraParameterizationKind {
    ZERO_MOTION,
    ROTATION_VECTOR_RATE,
    TRANSLATION_TIMES_INVERSE_DEPTH,
    LOCAL_TWIST_WITH_INVERSE_DEPTH,
    DIFFERENTIAL_PLANAR_HOMOGRAPHY,
    IMAGE_DOMAIN_STABILIZATION_NUISANCE,
}

data class CameraParameterEstimate(
    val parameterId: String,
    val value: Double?,
    val standardDeviation: Double?,
    val unit: String,
    val identifiability: ScientificIdentifiabilityStatus,
    val diagnostics: List<String>,
)

data class CameraResidualDiagnostics(
    val covarianceWhiteningStatus: String,
    val whitenedResidualRms: Double?,
    val robustObjective: Double?,
    val effectiveDownweightedModes: Int,
    val exactCovarianceConstraintResidual: Double?,
    val residualDegreesOfFreedom: Int,
    val diagnostics: List<String>,
)

data class CameraOptimizationDiagnostics(
    val converged: Boolean,
    val iterations: Int,
    val boundedIterationLimit: Int,
    val initialization: String,
    val conditioning: Double?,
    val diagnostics: List<String>,
)

data class CameraModelInverseResult(
    val hypothesisId: String,
    val modelKind: CameraMotionModelKind,
    val parameterization: CameraParameterizationKind,
    val parameters: List<CameraParameterEstimate>,
    val covariance: List<List<Double>>?,
    val informationCriterion: Double?,
    val relativeEvidenceScore: Double,
    val residuals: CameraResidualDiagnostics,
    val optimization: CameraOptimizationDiagnostics,
    val identifiabilityAudit: CorrelatedIdentifiabilityResult?,
    val gauges: List<String>,
    val unresolvedQuantities: List<String>,
    val assumptions: List<String>,
    val diagnostics: List<String>,
)

data class CameraInverseResult(
    val status: CameraInverseStatus,
    val models: List<CameraModelInverseResult>,
    val coordination: HypothesisCoordinationResult?,
    val depthParallaxState: String,
    val rollingShutterState: String,
    val exposureBlurState: String,
    val calibrationState: String,
    val residualObservationIds: List<String>,
    val dependencyGroupIds: List<String>,
    val provenanceNodeIds: List<String>,
    val diagnostics: List<String>,
    val algorithmId: String = CAMERA_INVERSE_ALGORITHM_ID,
    val algorithmVersion: String = CAMERA_INVERSE_ALGORITHM_VERSION,
)

/**
 * Small deterministic local inverse. It fits only parameterizations admitted by the evidence.
 * Every fitted design is a differential of the existing pinhole forward model. The routine is
 * deliberately not a global bundle adjuster and never turns robust residuals into body labels.
 */
object CameraInverseInference {
    fun infer(problem: CameraInverseProblem, configuration: CameraInverseConfiguration = CameraInverseConfiguration()): CameraInverseResult {
        val invalid = validate(problem, configuration)
        if (invalid.isNotEmpty()) return refusal(problem, CameraInverseStatus.INVALID_INPUT, invalid)
        val selected = problem.observations.filter(CameraInverseObservation::selectedAsStaticSceneUnderHypothesis)
        if (selected.size < configuration.minimumStaticSceneSupport) return refusal(
            problem,
            CameraInverseStatus.INSUFFICIENT_DATA,
            listOf("INSUFFICIENT_STATIC_SCENE_SUPPORT", "STATIC_SCENE_MEMBERSHIP_IS_HYPOTHESIS_CONDITIONAL"),
        )
        if (problem.stabilizationKnowledge == StabilizationKnowledge.UNKNOWN_VENDOR_TRANSFORM) {
            val nuisance = nuisanceResult(problem)
            return result(
                problem,
                CameraInverseStatus.NOT_IDENTIFIABLE,
                listOf(nuisance),
                "DEPTH_CONDITIONAL_ON_UNKNOWN_STABILIZATION",
                readoutState(problem),
                exposureState(problem),
                "CALIBRATION_CONDITIONAL",
                listOf("UNKNOWN_STABILIZATION_PREVENTS_PHYSICAL_CAMERA_TRAJECTORY", "IMAGE_DOMAIN_NUISANCE_RETAINED"),
            )
        }
        if (problem.intrinsics.intrinsicsKnowledge != CalibrationKnowledge.CALIBRATED ||
            listOf(problem.intrinsics.fxPx, problem.intrinsics.fyPx, problem.intrinsics.cxPx, problem.intrinsics.cyPx).any { it == null }
        ) return refusal(problem, CameraInverseStatus.NOT_IDENTIFIABLE, listOf("INTRINSICS_NOT_CALIBRATED", "FOCAL_DEPTH_ROTATION_COUPLING_WITHHELD"))
        if (problem.intrinsics.distortionKnowledge != CalibrationKnowledge.CALIBRATED || problem.intrinsics.distortion == null) {
            return refusal(problem, CameraInverseStatus.NOT_IDENTIFIABLE, listOf("DISTORTION_NOT_CALIBRATED", "DISTORTION_MOTION_COUPLING_WITHHELD"))
        }

        val prepared = prepare(problem, selected) ?: return refusal(problem, CameraInverseStatus.INVALID_INPUT, listOf("OBSERVATION_COORDINATE_OR_TIMING_TRANSFORM_FAILED"))
        val designs = mutableListOf<ModelDesign>()
        designs += staticDesign(prepared)
        designs += rotationDesign(prepared)
        designs += planarDesign(prepared)
        if (prepared.all { it.inverseDepth != null }) {
            designs += translationDesign(prepared)
            designs += twistDesign(prepared)
        }
        val fitted = designs.map { fit(problem, prepared, it, configuration) }.toMutableList()
        val finiteCriteria = fitted.mapNotNull(CameraModelInverseResult::informationCriterion)
        val best = finiteCriteria.minOrNull()
        val rescored = fitted.map { model ->
            val score = if (best == null || model.informationCriterion == null) 0.0 else exp(-0.5 * (model.informationCriterion - best).coerceAtMost(1_400.0))
            model.copy(relativeEvidenceScore = score)
        }.toMutableList()
        if (rescored.all { it.residuals.whitenedResidualRms?.isFinite() != true }) {
            return refusal(problem, CameraInverseStatus.NUMERICAL_FAILURE, listOf("ALL_ADMISSIBLE_CAMERA_MODELS_FAILED_NUMERICALLY"))
        }

        val extra = mutableListOf<CameraModelInverseResult>()
        val adequatelyConverged = rescored.filter { it.optimization.converged && it.residuals.exactCovarianceConstraintResidual?.let { value -> value <= exactTolerance(it) } != false }
        val bestConverged = adequatelyConverged.minByOrNull { it.informationCriterion ?: Double.POSITIVE_INFINITY }
        if (adequatelyConverged.isEmpty()) extra += inadequateResult(problem, "NO_MODEL_SATISFIES_NUMERICAL_AND_EXACT_COVARIANCE_CONSTRAINTS")
        else if ((bestConverged?.residuals?.whitenedResidualRms ?: 0.0) > configuration.huberNormalEfficiencyConstant) {
            extra += inadequateResult(problem, "BEST_ADMISSIBLE_MODEL_EXCEEDS_DECLARED_ROBUST_LOSS_BREAKPOINT")
        }
        if (hasMultipleResidualLayers(prepared, bestConverged)) {
            extra += multipleLayersResult(problem)
        }
        val allModels = rescored + extra
        val hypothesisSet = ScientificHypothesisSet(
            "camera_models:${problem.problemId}",
            allModels.map { model ->
                ScientificHypothesisAlternative(
                    model.hypothesisId,
                    model.modelKind.name,
                    null,
                    model.relativeEvidenceScore,
                    model.toDistribution(problem),
                    problem.covarianceDependencyGroupIds,
                    problem.provenanceNodeIds,
                    emptyList(),
                    true,
                )
            },
            DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
            false,
            null,
        )
        val coordination = DiscreteHypothesisCoordinator.coordinate(hypothesisSet)
        val hasIdentifiable = allModels.any { model -> model.parameters.any { it.identifiability == ScientificIdentifiabilityStatus.IDENTIFIABLE || it.identifiability == ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE } }
        val status = when {
            extra.any { it.modelKind in setOf(CameraMotionModelKind.MULTIPLE_MOTION_LAYERS, CameraMotionModelKind.MODEL_INADEQUATE, CameraMotionModelKind.INSUFFICIENT_GLOBAL_SCENE_SUPPORT) } && !hasIdentifiable -> CameraInverseStatus.MODEL_INADEQUATE
            hasIdentifiable && allModels.count { it.relativeEvidenceScore > 0.0 } > 1 -> CameraInverseStatus.MULTIPLE_HYPOTHESES
            hasIdentifiable -> CameraInverseStatus.INFERRED_CONDITIONALLY
            else -> CameraInverseStatus.NOT_IDENTIFIABLE
        }
        val depthState = when {
            prepared.none { it.inverseDepth != null } -> "DEPTH_NOT_OBSERVED_TRANSLATION_WITHHELD"
            prepared.all { it.inverseDepthMetric } -> "METRIC_INVERSE_DEPTH_ADMITTED_CONDITIONALLY"
            else -> "RELATIVE_INVERSE_DEPTH_ONLY_COMMON_SCALE_GAUGE"
        }
        return result(
            problem,
            status,
            allModels,
            depthState,
            readoutState(problem),
            exposureState(problem),
            "CALIBRATED_INTRINSICS_AND_DISTORTION_CONSUMED",
            listOf(
                "LOCAL_DIFFERENTIAL_FORWARD_MODEL_ONLY",
                "STATIC_SCENE_MEMBERSHIP_IS_HYPOTHESIS_CONDITIONAL",
                "RELATIVE_INFORMATION_CRITERION_SCORES_ARE_NOT_PROBABILITIES",
                "ROBUST_DOWNWEIGHTING_DOES_NOT_ASSIGN_FOREGROUND_IDENTITY",
            ),
            coordination,
        )
    }

    private data class Prepared(
        val source: CameraInverseObservation,
        val x: Double,
        val y: Double,
        val vx: Double,
        val vy: Double,
        val durationSeconds: Double,
        val inverseDepth: Double?,
        val inverseDepthMetric: Boolean,
        val covarianceScaleX: Double,
        val covarianceScaleY: Double,
    )

    private data class ModelDesign(
        val kind: CameraMotionModelKind,
        val parameterization: CameraParameterizationKind,
        val parameterIds: List<String>,
        val units: List<String>,
        val design: Array<DoubleArray>,
        val observations: DoubleArray,
        val assumptions: List<String>,
    )

    private fun prepare(problem: CameraInverseProblem, observations: List<CameraInverseObservation>): List<Prepared>? {
        val fx = problem.intrinsics.fxPx!!; val fy = problem.intrinsics.fyPx!!
        val cx = problem.intrinsics.cxPx!!; val cy = problem.intrinsics.cyPx!!
        val distortion = problem.intrinsics.distortion!!
        return observations.map { observation ->
            val start = undistort(Vector2((observation.fromSensorPixel.x - cx) / fx, (observation.fromSensorPixel.y - cy) / fy), distortion) ?: return null
            val end = undistort(Vector2((observation.toSensorPixel.x - cx) / fx, (observation.toSensorPixel.y - cy) / fy), distortion) ?: return null
            var deltaUs = observation.toPresentationTimeUs - observation.fromPresentationTimeUs
            val skew = problem.timing.rollingShutterSkewUs
            val height = problem.timing.activeArrayHeightRows
            if (problem.timing.readoutKnowledge == CalibrationKnowledge.CALIBRATED && skew != null && height != null && height > 1) {
                deltaUs += (((observation.toSensorRow - observation.fromSensorRow) / (height - 1.0)) * skew).toLong()
            }
            if (deltaUs <= 0L) return null
            val dt = deltaUs / 1_000_000.0
            Prepared(observation, start.x, start.y, (end.x - start.x) / dt, (end.y - start.y) / dt, dt,
                observation.relativeInverseDepth, observation.inverseDepthIsMetric, 1.0 / (fx * dt), 1.0 / (fy * dt))
        }
    }

    private fun staticDesign(values: List<Prepared>) = design(values, CameraMotionModelKind.STATIC_CAMERA, CameraParameterizationKind.ZERO_MOTION, emptyList(), emptyList(), listOf("STATIC_SCENE_ZERO_CAMERA_MOTION")) { _, _ -> doubleArrayOf() }

    private fun rotationDesign(values: List<Prepared>) = design(
        values, CameraMotionModelKind.PURE_ROTATION, CameraParameterizationKind.ROTATION_VECTOR_RATE,
        listOf("omega_x", "omega_y", "omega_z"), List(3) { "radian_per_second" }, listOf("TRANSLATION_ZERO_UNDER_MODEL"),
    ) { value, vertical -> if (!vertical) doubleArrayOf(value.x * value.y, -(1.0 + value.x * value.x), value.y) else doubleArrayOf(1.0 + value.y * value.y, -value.x * value.y, -value.x) }

    private fun translationDesign(values: List<Prepared>) = design(
        values, CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX, CameraParameterizationKind.TRANSLATION_TIMES_INVERSE_DEPTH,
        listOf("translation_x", "translation_y", "translation_z"), List(3) { "scene_unit_per_second" }, listOf("ROTATION_ZERO_UNDER_MODEL", "DEPTH_VALUES_CONDITIONAL"),
    ) { value, vertical ->
        val q = requireNotNull(value.inverseDepth)
        if (!vertical) doubleArrayOf(-q, 0.0, value.x * q) else doubleArrayOf(0.0, -q, value.y * q)
    }

    private fun twistDesign(values: List<Prepared>) = design(
        values, CameraMotionModelKind.COMBINED_SIX_DOF, CameraParameterizationKind.LOCAL_TWIST_WITH_INVERSE_DEPTH,
        listOf("translation_x", "translation_y", "translation_z", "omega_x", "omega_y", "omega_z"),
        listOf("scene_unit_per_second", "scene_unit_per_second", "scene_unit_per_second", "radian_per_second", "radian_per_second", "radian_per_second"),
        listOf("LOCAL_CONSTANT_TWIST", "DEPTH_VALUES_CONDITIONAL"),
    ) { value, vertical ->
        val q = requireNotNull(value.inverseDepth)
        if (!vertical) doubleArrayOf(-q, 0.0, value.x * q, value.x * value.y, -(1.0 + value.x * value.x), value.y)
        else doubleArrayOf(0.0, -q, value.y * q, 1.0 + value.y * value.y, -value.x * value.y, -value.x)
    }

    private fun planarDesign(values: List<Prepared>) = design(
        values, CameraMotionModelKind.PLANAR_PROJECTIVE, CameraParameterizationKind.DIFFERENTIAL_PLANAR_HOMOGRAPHY,
        (0 until 8).map { "homography_rate_$it" }, List(8) { "per_second" }, listOf("IMAGE_PLANE_PROJECTIVE_MODEL_DOES_NOT_IDENTIFY_PHYSICAL_POSE"),
    ) { value, vertical -> if (!vertical) doubleArrayOf(1.0, value.x, value.y, 0.0, 0.0, 0.0, -value.x * value.x, -value.x * value.y)
        else doubleArrayOf(0.0, 0.0, 0.0, 1.0, value.x, value.y, -value.x * value.y, -value.y * value.y) }

    private fun design(
        values: List<Prepared>, kind: CameraMotionModelKind, parameterization: CameraParameterizationKind,
        ids: List<String>, units: List<String>, assumptions: List<String>, row: (Prepared, Boolean) -> DoubleArray,
    ): ModelDesign {
        val matrix = Array(values.size * 2) { index -> row(values[index / 2], index % 2 == 1) }
        val observed = DoubleArray(values.size * 2) { index -> if (index % 2 == 0) values[index / 2].vx else values[index / 2].vy }
        return ModelDesign(kind, parameterization, ids, units, matrix, observed, assumptions)
    }

    private fun fit(problem: CameraInverseProblem, prepared: List<Prepared>, model: ModelDesign, configuration: CameraInverseConfiguration): CameraModelInverseResult {
        val transformedCovariance = transformedCovariance(problem, prepared)
        val whitening = whiten(model.design, model.observations, transformedCovariance)
            ?: return numericFailure(problem, model, "COVARIANCE_WHITENING_FAILED")
        if (model.parameterIds.isEmpty()) {
            val residual = whitening.noisyObservation.copyOf()
            val objective = residual.sumOf(::huberLoss)
            return baseResult(problem, model, emptyList(), null, 2.0 * objective + criterionPenalty(0, residual.size), residual, whitening, true, 0, null, emptyList())
        }
        var parameters = DoubleArray(model.parameterIds.size)
        var converged = false
        var iterations = 0
        var condition: Double? = null
        var solveDiagnostics = emptyList<String>()
        while (iterations < configuration.maximumIterations) {
            iterations++
            val residual = subtract(whitening.noisyObservation, multiply(whitening.noisyDesign, parameters))
            val weights = residual.map { huberWeight(it, configuration.huberNormalEfficiencyConstant) }.toDoubleArray()
            val solution = constrainedWeightedLeastSquares(whitening.noisyDesign, whitening.noisyObservation, weights, whitening.exactDesign, whitening.exactObservation)
            if (solution == null) { solveDiagnostics = listOf("WEIGHTED_NORMAL_EQUATIONS_SINGULAR_OR_INCONSISTENT"); break }
            condition = solution.condition
            val delta = norm(subtract(solution.parameters, parameters))
            val scale = max(1.0, norm(parameters))
            parameters = solution.parameters
            if (delta <= sqrt(Math.ulp(1.0)) * scale) { converged = true; break }
        }
        val noisyResidual = subtract(whitening.noisyObservation, multiply(whitening.noisyDesign, parameters))
        val exactResidual = if (whitening.exactDesign.isEmpty()) 0.0 else norm(subtract(whitening.exactObservation, multiply(whitening.exactDesign, parameters)))
        val objective = noisyResidual.sumOf { huberLoss(it, configuration.huberNormalEfficiencyConstant) }
        val information = 2.0 * objective + criterionPenalty(model.parameterIds.size, noisyResidual.size)
        val identifiability = identifiability(problem, prepared, model)
        val covariance = if (converged && whitening.exactDesign.isEmpty() && identifiability?.analysis?.nullity == 0) covarianceOf(whitening.noisyDesign, noisyResidual.map { huberWeight(it, configuration.huberNormalEfficiencyConstant) }.toDoubleArray()) else null
        val estimates = model.parameterIds.indices.map { index ->
            val audit = identifiability?.analysis?.targets?.getOrNull(index)
            val relativeDepthOnly = index < 3 && prepared.any { it.inverseDepth != null && !it.inverseDepthMetric } && model.kind in setOf(CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX, CameraMotionModelKind.COMBINED_SIX_DOF)
            val status = when {
                relativeDepthOnly -> ScientificIdentifiabilityStatus.MODEL_DEPENDENT
                audit?.status == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE -> ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE
                !converged -> ScientificIdentifiabilityStatus.INSUFFICIENT_DATA
                else -> audit?.status ?: ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE
            }
            CameraParameterEstimate(
                if (relativeDepthOnly) "${model.parameterIds[index]}_times_relative_inverse_depth_scale" else model.parameterIds[index],
                parameters[index].takeIf { status != ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE && status != ScientificIdentifiabilityStatus.INSUFFICIENT_DATA },
                covariance?.get(index)?.get(index)?.takeIf { it >= 0.0 }?.let(::sqrt),
                if (relativeDepthOnly) "relative_scene_unit_per_second" else model.units[index],
                status,
                buildList {
                    addAll(audit?.diagnostics.orEmpty())
                    if (relativeDepthOnly) add("METRIC_TRANSLATION_WITHHELD_COMMON_DEPTH_SCALE_GAUGE")
                    if (covariance == null) add("CONTINUOUS_COVARIANCE_WITHHELD_DUE_TO_RANK_EXACT_SUBSPACE_OR_NONCONVERGENCE")
                }.distinct(),
            )
        }
        val unresolved = buildList {
            if (prepared.any { it.inverseDepth != null && !it.inverseDepthMetric }) add("METRIC_TRANSLATION_MAGNITUDE")
            if (model.kind == CameraMotionModelKind.PLANAR_PROJECTIVE) add("PHYSICAL_CAMERA_POSE_FROM_PLANAR_HOMOGRAPHY")
            if (problem.timing.readoutKnowledge != CalibrationKnowledge.CALIBRATED) add("ROLLING_SHUTTER_READOUT_VERSUS_CAMERA_MOTION")
            if (problem.timing.exposureKnowledge != CalibrationKnowledge.CALIBRATED) add("EXPOSURE_MOTION_COUPLING")
            add("CAMERA_MOTION_VERSUS_MISCLASSIFIED_SCENE_MOTION")
        }.distinct()
        return baseResult(problem, model, estimates, covariance, information, noisyResidual, whitening, converged, iterations, condition, solveDiagnostics, identifiability, exactResidual, unresolved)
    }

    private data class Whitening(
        val noisyDesign: Array<DoubleArray>,
        val noisyObservation: DoubleArray,
        val exactDesign: Array<DoubleArray>,
        val exactObservation: DoubleArray,
        val status: String,
        val diagnostics: List<String>,
    )

    private fun whiten(design: Array<DoubleArray>, observed: DoubleArray, covariance: Array<DoubleArray>): Whitening? {
        val eigen = symmetricEigen(covariance)
        if (!eigen.converged || eigen.values.any { !it.isFinite() }) return null
        val largest = eigen.values.maxOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val tolerance = max(1, covariance.size) * Math.ulp(1.0) * largest
        if (eigen.values.any { it < -max(tolerance, Math.ulp(1.0)) }) return null
        val positive = eigen.values.indices.filter { eigen.values[it] > tolerance }
        val exact = eigen.values.indices.filterNot(positive::contains)
        fun projectedDesign(mode: Int): DoubleArray = DoubleArray(design.firstOrNull()?.size ?: 0) { column -> design.indices.sumOf { row -> eigen.vectors[row][mode] * design[row][column] } }
        fun projectedObservation(mode: Int): Double = observed.indices.sumOf { row -> eigen.vectors[row][mode] * observed[row] }
        val noisyDesign = positive.map { mode -> projectedDesign(mode).map { it / sqrt(eigen.values[mode]) }.toDoubleArray() }.toTypedArray()
        val noisyObserved = positive.map { mode -> projectedObservation(mode) / sqrt(eigen.values[mode]) }.toDoubleArray()
        val exactDesign = exact.map(::projectedDesign).toTypedArray()
        val exactObserved = exact.map(::projectedObservation).toDoubleArray()
        return Whitening(noisyDesign, noisyObserved, exactDesign, exactObserved,
            if (exact.isEmpty()) "POSITIVE_DEFINITE" else "SEMIDEFINITE_EXACT_SUBSPACE",
            buildList { add("FULL_JOINT_COVARIANCE_EIGEN_WHITENING"); if (exact.isNotEmpty()) add("ZERO_VARIANCE_MODES_RETAINED_AS_EXACT_EQUALITIES"); add("NO_JITTER_OR_DIAGONAL_APPROXIMATION") })
    }

    private data class Solve(val parameters: DoubleArray, val condition: Double?)
    private fun constrainedWeightedLeastSquares(a: Array<DoubleArray>, y: DoubleArray, weights: DoubleArray, c: Array<DoubleArray>, d: DoubleArray): Solve? {
        val p = a.firstOrNull()?.size ?: c.firstOrNull()?.size ?: return Solve(doubleArrayOf(), null)
        val size = p + c.size
        val matrix = Array(size) { DoubleArray(size) }
        val rhs = DoubleArray(size)
        for (row in a.indices) for (i in 0 until p) {
            rhs[i] += weights[row] * a[row][i] * y[row]
            for (j in 0 until p) matrix[i][j] += weights[row] * a[row][i] * a[row][j]
        }
        for (constraint in c.indices) for (i in 0 until p) {
            matrix[i][p + constraint] = c[constraint][i]
            matrix[p + constraint][i] = c[constraint][i]
            rhs[p + constraint] = d[constraint]
        }
        val diagonal = (0 until p).map { abs(matrix[it][it]) }.filter { it > 0.0 }
        val condition = if (diagonal.isEmpty()) null else diagonal.maxOrNull()!! / diagonal.minOrNull()!!
        val solved = solve(matrix, rhs) ?: return null
        return Solve(solved.copyOfRange(0, p), condition)
    }

    private fun solve(input: Array<DoubleArray>, inputRhs: DoubleArray): DoubleArray? {
        if (input.isEmpty()) return doubleArrayOf()
        val n = input.size
        if (input.any { it.size != n } || inputRhs.size != n) return null
        val a = Array(n) { input[it].copyOf() }; val b = inputRhs.copyOf()
        val scale = a.maxOfOrNull { row -> row.maxOfOrNull(::abs) ?: 0.0 } ?: 0.0
        val tolerance = max(1, n) * Math.ulp(1.0) * max(1.0, scale)
        for (column in 0 until n) {
            val pivot = (column until n).maxByOrNull { abs(a[it][column]) } ?: return null
            if (abs(a[pivot][column]) <= tolerance) return null
            val temp = a[column]; a[column] = a[pivot]; a[pivot] = temp
            val tb = b[column]; b[column] = b[pivot]; b[pivot] = tb
            val divisor = a[column][column]
            for (j in column until n) a[column][j] /= divisor
            b[column] /= divisor
            for (row in 0 until n) if (row != column) {
                val factor = a[row][column]
                for (j in column until n) a[row][j] -= factor * a[column][j]
                b[row] -= factor * b[column]
            }
        }
        return b.takeIf { it.all(Double::isFinite) }
    }

    private fun covarianceOf(a: Array<DoubleArray>, weights: DoubleArray): List<List<Double>>? {
        val p = a.firstOrNull()?.size ?: return emptyList()
        val information = Array(p) { DoubleArray(p) }
        for (row in a.indices) for (i in 0 until p) for (j in 0 until p) information[i][j] += weights[row] * a[row][i] * a[row][j]
        val inverse = Array(p) { column -> solve(information, DoubleArray(p) { if (it == column) 1.0 else 0.0 }) ?: return null }
        return List(p) { row -> List(p) { column -> inverse[column][row] } }
    }

    private fun identifiability(problem: CameraInverseProblem, prepared: List<Prepared>, model: ModelDesign): CorrelatedIdentifiabilityResult? {
        if (model.parameterIds.isEmpty()) return null
        val covariance = transformedCovariance(problem, prepared).map(DoubleArray::toList)
        val derivatives = model.design.map(DoubleArray::toList)
        val parameters = model.parameterIds.map { LinearizedParameter(it, 1.0) }
        val targets = model.parameterIds.indices.map { index -> LinearizedTarget(model.parameterIds[index], List(model.parameterIds.size) { if (it == index) 1.0 else 0.0 }, 1.0) }
        return CorrelatedIdentifiabilityAnalyzer().analyze(
            parameters,
            CorrelatedSensitivityBlock(
                "camera_inverse:${problem.problemId}:${model.kind}",
                prepared.flatMap { listOf("${it.source.observationId}:u_rate", "${it.source.observationId}:v_rate") },
                List(prepared.size * 2) { "normalized_image_per_second" },
                List(prepared.size * 2) { 1.0 },
                derivatives,
                covariance,
                problem.scope,
                problem.covarianceDependencyGroupIds,
                problem.provenanceNodeIds,
            ),
            targets,
        )
    }

    private fun transformedCovariance(problem: CameraInverseProblem, prepared: List<Prepared>): Array<DoubleArray> {
        val scaleByOriginal = mutableMapOf<Int, Double>()
        prepared.forEachIndexed { selectedIndex, value ->
            val originalIndex = problem.observations.indexOf(value.source)
            scaleByOriginal[2 * originalIndex] = value.covarianceScaleX
            scaleByOriginal[2 * originalIndex + 1] = value.covarianceScaleY
        }
        val selectedIndices = scaleByOriginal.keys.sorted()
        val transformed = Array(selectedIndices.size) { row -> DoubleArray(selectedIndices.size) { column ->
            val originalRow = selectedIndices[row]; val originalColumn = selectedIndices[column]
            problem.jointLocalizationCovariancePx2[originalRow][originalColumn] * requireNotNull(scaleByOriginal[originalRow]) * requireNotNull(scaleByOriginal[originalColumn])
        } }
        // A finite, locally linear exposure traces a uniform line segment. Its centroid
        // localization contribution has path variance L^2/12 along the path, not isotropic
        // generic Gaussian noise. Nonlinear-path validity remains the forward auditor's job.
        prepared.forEachIndexed { index, value ->
            val extent = value.source.blurExtentPx ?: return@forEachIndexed
            if (extent <= 0.0) return@forEachIndexed
            val dx = value.source.toSensorPixel.x - value.source.fromSensorPixel.x
            val dy = value.source.toSensorPixel.y - value.source.fromSensorPixel.y
            val length = sqrt(dx * dx + dy * dy)
            if (length == 0.0) return@forEachIndexed
            val ux = dx / length; val uy = dy / length; val variance = extent * extent / 12.0
            val sx = value.covarianceScaleX; val sy = value.covarianceScaleY
            transformed[2 * index][2 * index] += variance * ux * ux * sx * sx
            transformed[2 * index + 1][2 * index + 1] += variance * uy * uy * sy * sy
            transformed[2 * index][2 * index + 1] += variance * ux * uy * sx * sy
            transformed[2 * index + 1][2 * index] += variance * ux * uy * sx * sy
        }
        return transformed
    }

    private fun validate(problem: CameraInverseProblem, configuration: CameraInverseConfiguration): List<String> = buildList {
        if (problem.problemId.isBlank() || problem.observations.isEmpty()) add("MISSING_PROBLEM_OR_OBSERVATIONS")
        if (configuration.minimumStaticSceneSupport < 2 || configuration.huberNormalEfficiencyConstant <= 0.0 || configuration.maximumIterations <= 0) add("INVALID_INVERSE_CONFIGURATION")
        if (problem.covarianceDependencyGroupIds.isEmpty() || problem.provenanceNodeIds.isEmpty()) add("COVARIANCE_DEPENDENCY_OR_PROVENANCE_MISSING")
        val dimension = problem.observations.size * 2
        if (problem.jointLocalizationCovariancePx2.size != dimension || problem.jointLocalizationCovariancePx2.any { row -> row.size != dimension || row.any { !it.isFinite() } }) add("INVALID_JOINT_LOCALIZATION_COVARIANCE_SHAPE")
        problem.observations.forEach { observation ->
            if (observation.observationId.isBlank() || observation.trackFragmentId.isBlank() || observation.lineageNodeIds.isEmpty() || observation.dependencyGroupIds.isEmpty()) add("OBSERVATION_LINEAGE_OR_DEPENDENCY_MISSING")
            if (!observation.fromSensorPixel.x.isFinite() || !observation.fromSensorPixel.y.isFinite() || !observation.toSensorPixel.x.isFinite() || !observation.toSensorPixel.y.isFinite()) add("NONFINITE_FEATURE_COORDINATE")
            if (observation.toPresentationTimeUs <= observation.fromPresentationTimeUs) add("NONPOSITIVE_PTS_INTERVAL")
            if (!problem.covarianceDependencyGroupIds.containsAll(observation.dependencyGroupIds)) add("OBSERVATION_DEPENDENCY_NOT_BOUND_TO_COVARIANCE")
            if (!problem.provenanceNodeIds.containsAll(observation.lineageNodeIds)) add("OBSERVATION_LINEAGE_NOT_BOUND_TO_PROBLEM")
            if (observation.relativeInverseDepth?.let { !it.isFinite() || it <= 0.0 } == true) add("INVALID_INVERSE_DEPTH")
        }
        if (problem.intrinsics.cameraModuleId.isBlank() || problem.intrinsics.cameraConfigurationId.isBlank()) add("CAMERA_CALIBRATION_SCOPE_MISSING")
    }.distinct()

    private fun baseResult(
        problem: CameraInverseProblem, model: ModelDesign, estimates: List<CameraParameterEstimate>, covariance: List<List<Double>>?,
        information: Double, residual: DoubleArray, whitening: Whitening, converged: Boolean, iterations: Int, condition: Double?, diagnostics: List<String>,
        identifiability: CorrelatedIdentifiabilityResult? = null, exactResidual: Double = 0.0, unresolved: List<String> = emptyList(),
    ): CameraModelInverseResult {
        val rms = if (residual.isEmpty()) 0.0 else sqrt(residual.sumOf { it * it } / residual.size)
        val robust = residual.sumOf(::huberLoss)
        return CameraModelInverseResult(
            "camera_inverse:${problem.problemId}:${model.kind}", model.kind, model.parameterization, estimates, covariance, information, 0.0,
            CameraResidualDiagnostics(whitening.status, rms, robust, residual.count { abs(it) > 1.345 }, exactResidual, residual.size - model.parameterIds.size, whitening.diagnostics),
            CameraOptimizationDiagnostics(converged, iterations, 30, "DETERMINISTIC_ZERO_LOCAL_INCREMENT", condition,
                diagnostics + listOf("BOUNDED_DETERMINISTIC_IRLS", "HUBER_1_345_NORMAL_EFFICIENCY_CONSTANT", "CONVERGENCE_DOES_NOT_ESTABLISH_IDENTIFIABILITY")),
            identifiability,
            buildList {
                if (preparedRelativeDepthGauge(problem, model)) add("COMMON_SCENE_DEPTH_AND_CAMERA_TRANSLATION_SCALE")
                if (model.kind == CameraMotionModelKind.PURE_ROTATION) add("PURE_ROTATION_CARRIES_NO_DEPTH_INFORMATION")
            },
            unresolved,
            model.assumptions + listOf("STATIC_SCENE_MEMBERSHIP_CONDITIONAL", "LOCAL_CONSTANT_MOTION_INTERVAL"),
            diagnostics,
        )
    }

    private fun numericFailure(problem: CameraInverseProblem, model: ModelDesign, reason: String): CameraModelInverseResult = CameraModelInverseResult(
        "camera_inverse:${problem.problemId}:${model.kind}", model.kind, model.parameterization, emptyList(), null, null, 0.0,
        CameraResidualDiagnostics("FAILED", null, null, 0, null, 0, listOf(reason)),
        CameraOptimizationDiagnostics(false, 0, 30, "DETERMINISTIC_ZERO_LOCAL_INCREMENT", null, listOf(reason)),
        null, emptyList(), model.parameterIds, model.assumptions, listOf(reason),
    )

    private fun nuisanceResult(problem: CameraInverseProblem) = CameraModelInverseResult(
        "camera_inverse:${problem.problemId}:UNKNOWN_STABILIZATION", CameraMotionModelKind.UNKNOWN_VENDOR_STABILIZATION,
        CameraParameterizationKind.IMAGE_DOMAIN_STABILIZATION_NUISANCE, emptyList(), null, null, 1.0,
        CameraResidualDiagnostics("NOT_EVALUATED", null, null, 0, null, 0, listOf("PIXEL_TRANSFORM_NOT_PHYSICAL_CAMERA_MOTION")),
        CameraOptimizationDiagnostics(false, 0, 0, "NONE", null, listOf("UNKNOWN_VENDOR_TRANSFORM")), null,
        listOf("PHYSICAL_CAMERA_MOTION_AND_DIGITAL_WARP"), listOf("PHYSICAL_CAMERA_TRAJECTORY", "METRIC_TRANSLATION", "ROTATION"),
        listOf("UNKNOWN_VENDOR_STABILIZATION_RETAINED"), listOf("NO_IMU_LIKE_MOTION_FROM_STABILIZED_PIXELS"),
    )

    private fun inadequateResult(problem: CameraInverseProblem, reason: String) = categoricalResult(problem, CameraMotionModelKind.MODEL_INADEQUATE, reason)
    private fun multipleLayersResult(problem: CameraInverseProblem) = categoricalResult(problem, CameraMotionModelKind.MULTIPLE_MOTION_LAYERS, "STRUCTURED_RESIDUAL_ALTERNATIVE_RETAINED_NO_BODY_ASSIGNMENT")
    private fun categoricalResult(problem: CameraInverseProblem, kind: CameraMotionModelKind, reason: String) = CameraModelInverseResult(
        "camera_inverse:${problem.problemId}:$kind", kind, CameraParameterizationKind.IMAGE_DOMAIN_STABILIZATION_NUISANCE,
        emptyList(), null, null, 1.0,
        CameraResidualDiagnostics("CONDITIONAL_DIAGNOSTIC", null, null, 0, null, 0, listOf(reason)),
        CameraOptimizationDiagnostics(false, 0, 0, "NONE", null, listOf(reason)), null, emptyList(), listOf("PHYSICAL_CAMERA_STATE"),
        listOf("RESIDUAL_LAYER_IS_NOT_SEMANTIC_BODY_LABEL"), listOf(reason),
    )

    private fun result(
        problem: CameraInverseProblem, status: CameraInverseStatus, models: List<CameraModelInverseResult>, depth: String, readout: String,
        exposure: String, calibration: String, diagnostics: List<String>, coordination: HypothesisCoordinationResult? = null,
    ) = CameraInverseResult(status, models, coordination, depth, readout, exposure, calibration,
        problem.observations.map(CameraInverseObservation::observationId), problem.covarianceDependencyGroupIds, problem.provenanceNodeIds, diagnostics)

    private fun refusal(problem: CameraInverseProblem, status: CameraInverseStatus, diagnostics: List<String>) = result(
        problem, status, emptyList(), "NOT_EVALUATED", readoutState(problem), exposureState(problem), "NOT_ADMITTED_FOR_INFERENCE", diagnostics,
    )

    private fun readoutState(problem: CameraInverseProblem) = when (problem.timing.readoutKnowledge) {
        CalibrationKnowledge.CALIBRATED -> "KNOWN_READOUT_CONSUMED_NOT_FREELY_REFIT"
        CalibrationKnowledge.PARTIALLY_KNOWN -> "ROLLING_SHUTTER_CAMERA_MOTION_AMBIGUITY"
        CalibrationKnowledge.UNKNOWN -> "READOUT_UNKNOWN_GLOBAL_SHUTTER_NOT_ASSUMED"
    }
    private fun exposureState(problem: CameraInverseProblem): String {
        val strong = problem.observations.any { (it.blurExtentPx ?: 0.0) > 0.0 }
        return when {
            problem.timing.exposureKnowledge == CalibrationKnowledge.UNKNOWN -> "EXPOSURE_MOTION_AMBIGUITY"
            strong -> "FINITE_EXPOSURE_BLUR_RETAINED_LOCAL_CONSTANT_MIDPOINT_MODEL_CONDITIONAL"
            else -> "FINITE_EXPOSURE_METADATA_CONSUMED_NEGLIGIBLE_OR_UNOBSERVED_BLUR"
        }
    }

    private fun CameraModelInverseResult.toDistribution(problem: CameraInverseProblem): CorrelatedUncertaintyBlock? {
        val usable = parameters.filter { it.value != null }
        if (usable.isEmpty() || covariance == null || covariance.size != parameters.size) return null
        val indices = parameters.indices.filter { parameters[it].value != null }
        return CorrelatedUncertaintyBlock(
            "camera_distribution:$hypothesisId",
            indices.map { index -> UncertainComponent(parameters[index].parameterId, parameters[index].value!!, parameters[index].unit, 1.0, problem.scope) },
            indices.map { row -> indices.map { column -> covariance[row][column] } },
            problem.covarianceDependencyGroupIds,
            problem.provenanceNodeIds,
        )
    }

    private fun criterionPenalty(parameterCount: Int, observations: Int): Double {
        val aic = 2.0 * parameterCount
        return if (observations > parameterCount + 1) aic + 2.0 * parameterCount * (parameterCount + 1.0) / (observations - parameterCount - 1.0) else Double.POSITIVE_INFINITY
    }
    private fun huberWeight(value: Double, constant: Double = 1.345): Double = if (abs(value) <= constant || value == 0.0) 1.0 else constant / abs(value)
    private fun huberLoss(value: Double, constant: Double = 1.345): Double = if (abs(value) <= constant) 0.5 * value * value else constant * (abs(value) - 0.5 * constant)
    private fun multiply(matrix: Array<DoubleArray>, vector: DoubleArray) = DoubleArray(matrix.size) { row -> matrix[row].indices.sumOf { matrix[row][it] * vector[it] } }
    private fun subtract(left: DoubleArray, right: DoubleArray) = DoubleArray(left.size) { left[it] - right[it] }
    private fun norm(values: DoubleArray) = sqrt(values.sumOf { it * it })
    private fun exactTolerance(model: CameraModelInverseResult) = max(1, model.parameters.size) * Math.ulp(1.0) * max(1.0, model.parameters.mapNotNull { it.value?.let(::abs) }.maxOrNull() ?: 1.0)
    private fun preparedRelativeDepthGauge(problem: CameraInverseProblem, model: ModelDesign) = model.kind in setOf(CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX, CameraMotionModelKind.COMBINED_SIX_DOF) && problem.observations.any { it.relativeInverseDepth != null && !it.inverseDepthIsMetric }

    private fun hasMultipleResidualLayers(prepared: List<Prepared>, best: CameraModelInverseResult?): Boolean {
        if (best == null || prepared.size < 6 || best.residuals.whitenedResidualRms == null) return false
        val distinctTrackGroups = prepared.map { it.source.trackFragmentId }.distinct().size
        return distinctTrackGroups >= 2 && best.residuals.effectiveDownweightedModes > 0
    }

    private fun undistort(distorted: Vector2, lens: LensDistortion): Vector2? {
        var estimate = distorted
        repeat(12) {
            val projected = distortLocal(estimate, lens)
            val error = Vector2(distorted.x - projected.x, distorted.y - projected.y)
            estimate = Vector2(estimate.x + error.x, estimate.y + error.y)
            if (!estimate.x.isFinite() || !estimate.y.isFinite()) return null
        }
        return estimate
    }
    private fun distortLocal(point: Vector2, lens: LensDistortion): Vector2 {
        val r2 = point.x * point.x + point.y * point.y
        val radial = 1.0 + lens.k1 * r2 + lens.k2 * r2 * r2 + lens.k3 * r2 * r2 * r2
        return Vector2(
            point.x * radial + 2.0 * lens.p1 * point.x * point.y + lens.p2 * (r2 + 2.0 * point.x * point.x),
            point.y * radial + lens.p1 * (r2 + 2.0 * point.y * point.y) + 2.0 * lens.p2 * point.x * point.y,
        )
    }
}
