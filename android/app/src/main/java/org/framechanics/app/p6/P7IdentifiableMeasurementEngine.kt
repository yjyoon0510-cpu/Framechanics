package org.framechanics.app.p6

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A PTS-indexed image-space observation. It intentionally contains no semantic object label. */
enum class P7TrackEvidenceKind { ANONYMOUS_BODY_HYPOTHESIS, FEATURE_TRACKLET }

data class P7TrackObservation(
    val trackId: String,
    val presentationTimeUs: Long,
    val xPx: Double,
    val yPx: Double,
    val localizationRadiusPx: Double,
    val visible: Boolean = true,
    val evidenceKind: P7TrackEvidenceKind = P7TrackEvidenceKind.FEATURE_TRACKLET,
)

data class P7TemporalCandidate(
    val candidateId: String,
    val lowerTimeUs: Long,
    val upperTimeUs: Long,
    val acousticCandidateId: String? = null,
    val audioSupport: Double = 0.0,
    val diagnostics: List<String> = emptyList(),
    /** Audio candidate time plus this bounded offset gives the corresponding video time. */
    val videoTimeOffsetLowerUs: Long = 0L,
    val videoTimeOffsetUpperUs: Long = 0L,
)

data class P7CameraTranslation(
    val vxPxPerSecond: Double,
    val vyPxPerSecond: Double,
    val uncertaintyPxPerSecond: Double,
    val evidenceId: String,
)

data class P7AnalysisInput(
    val provenance: P6MediaProvenance,
    val acousticQuality: P6AcousticQuality,
    val acousticCandidates: List<P6AcousticTransient>,
    val temporalCandidates: List<P7TemporalCandidate>,
    val observations: List<P7TrackObservation>,
    val cameraTranslation: P7CameraTranslation? = null,
    val maximumTimingUncertaintyUs: Long = 150_000L,
)

/**
 * Deterministic Tier-1/Tier-2 estimator. It makes no metric or contact claim: calculated
 * restitution/mass ratio are explicitly conditional on the image-plane common-impulse model.
 */
class P7IdentifiableMeasurementEngine(
    private val minimumFitSamples: Int = 3,
    private val fitWindowUs: Long = 350_000L,
    private val minimumTimeSpanUs: Long = 20_000L,
) {
    init {
        require(minimumFitSamples >= 3)
        require(fitWindowUs > 0 && minimumTimeSpanUs > 0)
    }

    fun analyze(input: P7AnalysisInput): P6AnalysisResult {
        val tracks = input.observations.filter { it.visible }.groupBy { it.trackId }.toSortedMap()
        val candidateOutputs = input.temporalCandidates.map { candidate ->
            val eventTime = videoInterval(candidate).let { (it.first + it.second) / 2 }
            val fitted = tracks.mapNotNull { (trackId, samples) ->
                fitTrack(trackId, samples, eventTime, input.cameraTranslation)?.let { trackId to it }
            }.toMap()
            CandidateOutput(
                fitted.values.flatMap { fit -> velocityMeasurements(fit, "pre", listOf(candidate.candidateId, fit.trackId)) + velocityMeasurements(fit, "post", listOf(candidate.candidateId, fit.trackId)) },
                fitted.values.filter { it.evidenceKind == P7TrackEvidenceKind.FEATURE_TRACKLET }.map { fit ->
                    featureMotionHypothesis(candidate, fit, input)
                } + fitted.keys.sorted().flatMapIndexed { leftIndex, leftId ->
                    fitted.keys.sorted().drop(leftIndex + 1).mapNotNull { rightId ->
                        val left = fitted.getValue(leftId)
                        val right = fitted.getValue(rightId)
                        if (left.evidenceKind != P7TrackEvidenceKind.ANONYMOUS_BODY_HYPOTHESIS || right.evidenceKind != P7TrackEvidenceKind.ANONYMOUS_BODY_HYPOTHESIS) null
                        else buildHypothesis(candidate, left, right, input)
                    }
                }
            )
        }
        val hypotheses = candidateOutputs.flatMap { it.hypotheses }
        val sorted = hypotheses.sortedWith(compareByDescending<P7Hypothesis> { it.support }.thenBy { it.id })
        val measurements = candidateOutputs.flatMap { it.individualMeasurements } + sorted.flatMap { it.measurements } + withheldMeasurements(input, sorted, candidateOutputs.any { it.individualMeasurements.isNotEmpty() })
        return P6AnalysisResult(
            schemaVersion = "p7_analysis_1.0.0",
            provenance = input.provenance,
            acousticQuality = input.acousticQuality,
            acousticCandidates = input.acousticCandidates,
            hypotheses = sorted.map { it.asContract(sorted.size) },
            measurements = measurements,
            trajectories = tracks.map { (trackId, samples) ->
                P6Trajectory(
                    trackId = trackId,
                    samples = samples.sortedBy { it.presentationTimeUs }.map {
                        P6TrajectorySample(it.presentationTimeUs, it.xPx, it.yPx, it.localizationRadiusPx, it.visible)
                    },
                    diagnostics = listOf("PTS_INDEXED_IMAGE_SPACE_TRACK"),
                )
            },
            withheld = listOf(
                "ABSOLUTE_MASS_NOT_IDENTIFIABLE",
                "ABSOLUTE_FORCE_NOT_IDENTIFIABLE",
                "ABSOLUTE_ENERGY_NOT_IDENTIFIABLE",
                "MATERIAL_IDENTITY_NOT_INFERRED",
                "CALIBRATED_EVENT_PROBABILITY_NOT_AVAILABLE",
                "METRIC_KINEMATICS_WITHHELD_WITHOUT_SCALE",
            ),
            diagnostics = buildList {
                add("P7_PTS_BASED_IMAGE_SPACE_ANALYSIS")
                if (input.acousticCandidates.isEmpty()) add("NO_AUDIO_CANDIDATE_VISUAL_ONLY_PATH_USED")
                if (input.cameraTranslation == null) add("IMAGE_VELOCITIES_NOT_CAMERA_TRANSLATION_COMPENSATED")
                if (sorted.isEmpty()) add("NO_PAIR_WITH_ADMISSIBLE_PRE_POST_TRAJECTORY_FITS")
            },
        )
    }

    private fun fitTrack(
        trackId: String,
        samples: List<P7TrackObservation>,
        eventTimeUs: Long,
        camera: P7CameraTranslation?,
    ): P7TrackFit? {
        val before = samples.filter { it.presentationTimeUs < eventTimeUs && it.presentationTimeUs >= eventTimeUs - fitWindowUs }
        val after = samples.filter { it.presentationTimeUs > eventTimeUs && it.presentationTimeUs <= eventTimeUs + fitWindowUs }
        val pre = fit(before, camera) ?: return null
        val post = fit(after, camera) ?: return null
        return P7TrackFit(trackId, pre, post, samples.filter { it.presentationTimeUs in (eventTimeUs - fitWindowUs)..(eventTimeUs + fitWindowUs) }, samples.map { it.evidenceKind }.groupingBy { it }.eachCount().maxBy { it.value }.key)
    }

    private fun fit(samples: List<P7TrackObservation>, camera: P7CameraTranslation?): P7VelocityFit? {
        if (samples.size < minimumFitSamples) return null
        val origin = samples.first().presentationTimeUs
        val t = samples.map { (it.presentationTimeUs - origin) / 1_000_000.0 }
        if ((t.maxOrNull() ?: 0.0) - (t.minOrNull() ?: 0.0) < minimumTimeSpanUs / 1_000_000.0) return null
        val x = linearFit(t, samples.map { it.xPx }, samples.map { it.localizationRadiusPx }) ?: return null
        val y = linearFit(t, samples.map { it.yPx }, samples.map { it.localizationRadiusPx }) ?: return null
        val cameraX = camera?.vxPxPerSecond ?: 0.0
        val cameraY = camera?.vyPxPerSecond ?: 0.0
        val cameraSigma = camera?.uncertaintyPxPerSecond ?: 0.0
        return P7VelocityFit(
            vx = x.slope - cameraX,
            vy = y.slope - cameraY,
            sigmaVx = sqrt(x.sigmaSlope * x.sigmaSlope + cameraSigma * cameraSigma),
            sigmaVy = sqrt(y.sigmaSlope * y.sigmaSlope + cameraSigma * cameraSigma),
            residualRmsPx = sqrt((x.residualRms * x.residualRms + y.residualRms * y.residualRms) / 2.0),
            interceptX = x.intercept,
            interceptY = y.intercept,
            sampleCount = samples.size,
            firstTimeUs = samples.minOf { it.presentationTimeUs },
            lastTimeUs = samples.maxOf { it.presentationTimeUs },
        )
    }

    private fun buildHypothesis(
        candidate: P7TemporalCandidate,
        a: P7TrackFit,
        b: P7TrackFit,
        input: P7AnalysisInput,
    ): P7Hypothesis? {
        val videoInterval = videoInterval(candidate)
        val eventTime = (videoInterval.first + videoInterval.second) / 2
        val relativePosition = vector(a.pre.positionAt(eventTime), b.pre.positionAt(eventTime))
        val distance = norm(relativePosition)
        if (distance < MINIMUM_NORMAL_BASELINE_PX) return null
        val normal = relativePosition / distance
        val preRelative = a.pre.velocity - b.pre.velocity
        val postRelative = a.post.velocity - b.post.velocity
        val closing = dot(preRelative, normal)
        val separation = dot(postRelative, normal)
        val eventWidth = videoInterval.second - videoInterval.first + 2 * input.maximumTimingUncertaintyUs
        val fitUncertainty = max(a.pre.maxSigma, b.pre.maxSigma) + max(a.post.maxSigma, b.post.maxSigma)
        val support = (candidate.audioSupport * 0.35 + motionSupport(a, b) * 0.65).coerceIn(0.0, 1.0)
        val provenance = listOf(candidate.candidateId, a.trackId, b.trackId) + listOfNotNull(candidate.acousticCandidateId, input.cameraTranslation?.evidenceId)
        val values = mutableListOf<P6Measurement>()
        values += P6Measurement("relative_closing_velocity_${a.trackId}_${b.trackId}", closing, "px/s", closing - fitUncertainty, closing + fitUncertainty, "WEAKLY_IDENTIFIABLE", "Image-plane normal is inferred from relative position at the candidate interval.", provenance)
        values += P6Measurement("relative_separation_velocity_${a.trackId}_${b.trackId}", separation, "px/s", separation - fitUncertainty, separation + fitUncertainty, "WEAKLY_IDENTIFIABLE", "Image-plane normal is inferred from relative position at the candidate interval.", provenance)
        values += P6Measurement("direction_change_${a.trackId}", angleBetween(a.pre.velocity, a.post.velocity), "rad", null, null, "WEAKLY_IDENTIFIABLE", "Image-plane fitted velocity direction change.", provenance)
        values += P6Measurement("direction_change_${b.trackId}", angleBetween(b.pre.velocity, b.post.velocity), "rad", null, null, "WEAKLY_IDENTIFIABLE", "Image-plane fitted velocity direction change.", provenance)
        values += P6Measurement("interaction_time_interval", null, "s", (videoInterval.first - input.maximumTimingUncertaintyUs) / 1_000_000.0, (videoInterval.second + input.maximumTimingUncertaintyUs) / 1_000_000.0, "WEAKLY_IDENTIFIABLE", "Includes declared A/V alignment and acoustic timing uncertainty.", provenance)
        val mechanics = mechanics(a, b, normal, closing, separation, fitUncertainty, provenance)
        values += mechanics.measurements
        return P7Hypothesis(
            id = "pair_${a.trackId}_${b.trackId}_${candidate.candidateId}", candidate = candidate, a = a, b = b,
            support = support, eventLowerUs = videoInterval.first, eventUpperUs = videoInterval.second, eventWidthUs = eventWidth, closing = closing, separation = separation,
            sourceStatus = "IMAGE_PLANE_PAIR_HYPOTHESIS_NOT_CONFIRMED_CONTACT",
            diagnostics = mechanics.diagnostics + listOf("TEMPORAL_PROXIMITY_AND_COMMON_IMPULSE_MODEL_ARE_SEPARATE_CLAIMS"),
            measurements = values,
        )
    }

    /**
     * Feature tracks can establish an image-space motion observation near a candidate interval.
     * They cannot establish a physical object, an interaction pair, or contact.  Keeping these
     * alternatives is preferable to hiding defensible px/s observations behind a broad refusal.
     */
    private fun featureMotionHypothesis(
        candidate: P7TemporalCandidate,
        fit: P7TrackFit,
        input: P7AnalysisInput,
    ): P7Hypothesis {
        val interval = videoInterval(candidate)
        val support = (candidate.audioSupport * 0.35 + trackMotionSupport(fit) * 0.65).coerceIn(0.0, 1.0)
        val provenance = listOfNotNull(candidate.acousticCandidateId) + listOf(candidate.candidateId, fit.trackId)
        val measurements = listOf(
            P6Measurement(
                name = "interaction_time_interval",
                value = null,
                unit = "s",
                lower = (interval.first - input.maximumTimingUncertaintyUs) / 1_000_000.0,
                upper = (interval.second + input.maximumTimingUncertaintyUs) / 1_000_000.0,
                status = "WEAKLY_IDENTIFIABLE",
                reason = "Candidate timing is bounded by audio/video alignment and PTS track fitting; feature identity is not a body identity.",
                provenanceIds = provenance,
            ),
            P6Measurement(
                name = "direction_change_${fit.trackId}",
                value = angleBetween(fit.pre.velocity, fit.post.velocity),
                unit = "rad",
                lower = null,
                upper = null,
                status = "WEAKLY_IDENTIFIABLE",
                reason = "Image-plane feature-track direction change only.",
                provenanceIds = provenance,
            ),
        )
        return P7Hypothesis(
            id = "feature_${fit.trackId}_${candidate.candidateId}",
            candidate = candidate,
            a = fit,
            b = null,
            support = support,
            eventLowerUs = interval.first,
            eventUpperUs = interval.second,
            eventWidthUs = interval.second - interval.first + 2 * input.maximumTimingUncertaintyUs,
            closing = null,
            separation = null,
            sourceStatus = "FEATURE_TRACKLET_MOTION_COINCIDENCE_NOT_OBJECT_OR_CONTACT",
            diagnostics = listOf(
                "FEATURE_TRACKLET_NOT_PROMOTED_TO_ANONYMOUS_BODY",
                "AUDIO_TEMPORAL_COINCIDENCE_DOES_NOT_ESTABLISH_CONTACT",
            ),
            measurements = measurements,
        )
    }

    private fun mechanics(a: P7TrackFit, b: P7TrackFit, normal: Vec, closing: Double, separation: Double, sigma: Double, provenance: List<String>): MechanicsOutput {
        val diagnostics = mutableListOf<String>()
        val measurements = mutableListOf<P6Measurement>()
        val deltaA = a.post.velocity - a.pre.velocity
        val deltaB = b.post.velocity - b.pre.velocity
        val changeDenominator = norm(deltaA) * norm(deltaB)
        val changeCosine = if (changeDenominator > 1e-9) dot(deltaA, deltaB) / changeDenominator else Double.NaN
        val admissibleRestitution = closing < -MINIMUM_RELATIVE_SPEED && separation > MINIMUM_RELATIVE_SPEED
        if (admissibleRestitution) {
            val value = -separation / closing
            val uncertainty = abs(value) * sqrt(2.0) * sigma / min(abs(closing), abs(separation)).coerceAtLeast(MINIMUM_RELATIVE_SPEED)
            measurements += P6Measurement("coefficient_of_restitution_${a.trackId}_${b.trackId}", value, "dimensionless", max(0.0, value - uncertainty), value + uncertainty, "MODEL_DEPENDENT", "Image-plane, identified-normal, two-body model; not a 3D material constant.", provenance)
        } else {
            diagnostics += "RESTITUTION_WITHHELD_NO_ADMISSIBLE_APPROACH_AND_SEPARATION"
        }
        val compatibleImpulse = changeCosine.isFinite() && changeCosine <= -0.95 && norm(deltaA) > MINIMUM_RELATIVE_SPEED && norm(deltaB) > MINIMUM_RELATIVE_SPEED
        if (compatibleImpulse) {
            val ratio = norm(deltaB) / norm(deltaA)
            val uncertainty = ratio * sqrt(2.0) * sigma / min(norm(deltaA), norm(deltaB)).coerceAtLeast(MINIMUM_RELATIVE_SPEED)
            measurements += P6Measurement("opposing_feature_velocity_change_ratio_${a.trackId}_over_${b.trackId}", ratio, "dimensionless", max(0.0, ratio - uncertainty), ratio + uncertainty, "AUXILIARY_INFERENCE", "Ratio of opposing changes in feature-track velocity. Feature tracks have not been established as separate physical bodies, so this is not a mass ratio.", provenance)
            diagnostics += "FEATURE_TRACK_CHANGE_RATIO_NOT_PHYSICAL_MASS"
        } else {
            diagnostics += "RELATIVE_MASS_RATIO_WITHHELD_COMMON_IMPULSE_INCOMPATIBLE"
        }
        return MechanicsOutput(measurements, diagnostics)
    }

    private fun velocityMeasurements(fit: P7TrackFit, phase: String, provenance: List<String>): List<P6Measurement> {
        val v = if (phase == "pre") fit.pre else fit.post
        return listOf(
            P6Measurement("${fit.trackId}_${phase}_velocity_x", v.vx, "px/s", v.vx - v.sigmaVx * 1.96, v.vx + v.sigmaVx * 1.96, "WEAKLY_IDENTIFIABLE", "PTS-weighted image-plane linear fit.", provenance),
            P6Measurement("${fit.trackId}_${phase}_velocity_y", v.vy, "px/s", v.vy - v.sigmaVy * 1.96, v.vy + v.sigmaVy * 1.96, "WEAKLY_IDENTIFIABLE", "PTS-weighted image-plane linear fit.", provenance),
        )
    }

    private fun withheldMeasurements(input: P7AnalysisInput, hypotheses: List<P7Hypothesis>, hasVelocityMeasurements: Boolean): List<P6Measurement> = buildList {
        if (input.acousticCandidates.isEmpty()) add(P6Measurement("audio_event_time", null, "s", null, null, "INSUFFICIENT_DATA", "No decodable acoustic transient; visual evidence was analyzed independently.", emptyList()))
        if (!hasVelocityMeasurements) add(P6Measurement("image_plane_velocity", null, "px/s", null, null, "INSUFFICIENT_DATA", "No feature or body track has usable pre/post PTS trajectory fits.", emptyList()))
        add(P6Measurement("metric_velocity", null, "m/s", null, null, "NOT_IDENTIFIABLE", "Scene scale and 3D geometry are not established.", emptyList()))
    }

    private fun motionSupport(a: P7TrackFit, b: P7TrackFit): Double =
        (1.0 / (1.0 + a.pre.residualRmsPx + a.post.residualRmsPx + b.pre.residualRmsPx + b.post.residualRmsPx)).coerceIn(0.0, 1.0)

    private fun trackMotionSupport(fit: P7TrackFit): Double =
        (1.0 / (1.0 + fit.pre.residualRmsPx + fit.post.residualRmsPx)).coerceIn(0.0, 1.0)

    private fun linearFit(t: List<Double>, values: List<Double>, radii: List<Double>): AxisFit? {
        val weights = radii.map { 1.0 / max(0.25, it * it) }
        val sumW = weights.sum(); val meanT = t.indices.sumOf { weights[it] * t[it] } / sumW
        val meanV = values.indices.sumOf { weights[it] * values[it] } / sumW
        val denominator = t.indices.sumOf { weights[it] * (t[it] - meanT) * (t[it] - meanT) }
        if (denominator <= 1e-12) return null
        val slope = t.indices.sumOf { weights[it] * (t[it] - meanT) * (values[it] - meanV) } / denominator
        val intercept = meanV - slope * meanT
        val residualVariance = t.indices.sumOf { weights[it] * (values[it] - (intercept + slope * t[it])) * (values[it] - (intercept + slope * t[it])) } / max(1.0, t.size - 2.0)
        return AxisFit(slope, intercept, sqrt(max(1e-12, residualVariance / denominator)), sqrt(max(0.0, residualVariance)))
    }

    private data class AxisFit(val slope: Double, val intercept: Double, val sigmaSlope: Double, val residualRms: Double)
    private data class P7VelocityFit(val vx: Double, val vy: Double, val sigmaVx: Double, val sigmaVy: Double, val residualRmsPx: Double, val interceptX: Double, val interceptY: Double, val sampleCount: Int, val firstTimeUs: Long, val lastTimeUs: Long) {
        val velocity get() = Vec(vx, vy)
        val maxSigma get() = max(sigmaVx, sigmaVy)
        fun positionAt(timeUs: Long): Vec { val seconds = (timeUs - firstTimeUs) / 1_000_000.0; return Vec(interceptX + vx * seconds, interceptY + vy * seconds) }
    }
    private data class P7TrackFit(val trackId: String, val pre: P7VelocityFit, val post: P7VelocityFit, val samples: List<P7TrackObservation>, val evidenceKind: P7TrackEvidenceKind)
    private data class CandidateOutput(val individualMeasurements: List<P6Measurement>, val hypotheses: List<P7Hypothesis>)
    private data class P7Hypothesis(val id: String, val candidate: P7TemporalCandidate, val a: P7TrackFit, val b: P7TrackFit?, val support: Double, val eventLowerUs: Long, val eventUpperUs: Long, val eventWidthUs: Long, val closing: Double?, val separation: Double?, val sourceStatus: String, val diagnostics: List<String>, val measurements: List<P6Measurement>) {
        fun asContract(alternatives: Int) = P6InteractionHypothesis(id, eventLowerUs, eventUpperUs, candidate.acousticCandidateId, listOfNotNull(a.trackId, b?.trackId), support, when { support >= 0.7 -> P6SupportLevel.STRONG_SUPPORT; support >= 0.45 -> P6SupportLevel.MODERATE_SUPPORT; support >= 0.2 -> P6SupportLevel.WEAK_SUPPORT; else -> P6SupportLevel.AMBIGUOUS }, sourceStatus, alternatives, diagnostics)
    }
    private data class MechanicsOutput(val measurements: List<P6Measurement>, val diagnostics: List<String>)
    private data class Vec(val x: Double, val y: Double) { operator fun minus(other: Vec) = Vec(x - other.x, y - other.y); operator fun div(scale: Double) = Vec(x / scale, y / scale) }
    private fun vector(a: Vec, b: Vec) = Vec(a.x - b.x, a.y - b.y)
    private fun dot(a: Vec, b: Vec) = a.x * b.x + a.y * b.y
    private fun norm(a: Vec) = sqrt(dot(a, a))
    private fun angleBetween(a: Vec, b: Vec): Double? { val d = norm(a) * norm(b); return if (d <= 1e-9) null else kotlin.math.acos((dot(a, b) / d).coerceIn(-1.0, 1.0)) }
    private fun videoInterval(candidate: P7TemporalCandidate): Pair<Long, Long> {
        val first = candidate.lowerTimeUs + candidate.videoTimeOffsetLowerUs
        val second = candidate.upperTimeUs + candidate.videoTimeOffsetUpperUs
        return min(first, second) to max(first, second)
    }

    private companion object {
        const val MINIMUM_NORMAL_BASELINE_PX = 2.0
        const val MINIMUM_RELATIVE_SPEED = 1.0
    }
}
