package org.framechanics.app.p22

import org.framechanics.app.p12.P12BodyIdentityStatus
import org.framechanics.app.p12.P12BodySample
import org.framechanics.app.p12.P12BodyTrack
import org.framechanics.app.p6.P6InteractionHypothesis
import org.framechanics.app.p6.P6Measurement
import org.framechanics.app.p6.P6SupportLevel
import org.framechanics.app.p6.P7TemporalCandidate
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class P22WallImpactInput(
    val tracks: List<P12BodyTrack>,
    val temporalCandidates: List<P7TemporalCandidate>,
    val stationaryCameraSupported: Boolean,
    /** Container-audio PTS is comparable; separately captured Camera2 PCM is not. */
    val audioVideoClockComparable: Boolean,
)

data class P22WallImpactAnalysis(
    val hypotheses: List<P6InteractionHypothesis>,
    val measurements: List<P6Measurement>,
    val diagnostics: List<String>,
)

/**
 * Conservative single-anonymous-body, stationary-environment impact analysis.
 *
 * This estimates image-plane kinematics first.  A reported restitution is explicitly an
 * effective normal coefficient conditional on the inferred image-plane normal and a passive,
 * stationary environment; it neither identifies a wall nor supplies mass or impulse.
 */
class P22WallImpactEngine(
    private val minimumFitSamples: Int = 3,
    private val fitWindowUs: Long = 350_000L,
) {
    fun analyze(input: P22WallImpactInput): P22WallImpactAnalysis {
        if (!input.stationaryCameraSupported) return refusal("CAMERA_MOTION_NOT_BOUNDED_BY_BACKGROUND_STABILITY")
        val candidates = input.temporalCandidates
            .filter { input.audioVideoClockComparable || it.acousticCandidateId == null }
            .sortedBy { it.lowerTimeUs }
        if (candidates.isEmpty()) return refusal(
            if (input.audioVideoClockComparable) "VISUAL_OR_COMPARABLE_AUDIO_TIMING_INTERVAL_REQUIRED"
            else "VIDEO_IMPACT_INTERVAL_REQUIRED_AUDIO_CLOCK_UNRESOLVED",
        )
        // When container audio has a comparable clock, let its bounded transient nominate the
        // impact window and use decoded video for the kinematics. Coarse visual activity spans
        // ordinary approach motion and must not manufacture extra impacts beside a comparable
        // audio transient. With no comparable audio every retained visual window remains an
        // alternative and a non-unique set is refused.
        val comparableAudio = candidates.filter { it.acousticCandidateId != null }
        val clusters = timingClusters(if (comparableAudio.isNotEmpty()) comparableAudio else candidates)
        if (clusters.size != 1) return refusal("MULTIPLE_DISTINCT_IMPACT_WINDOWS_UNRESOLVED_SECONDARY_IMPACT_OR_REPEATED_MOTION_CHANGE")
        val timing = clusters.single()
        val continuous = input.tracks.filter { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS && hasFitCoverage(it, timing) }.sortedBy { it.bodyId }
        val alternatives = input.tracks.filter { it.identityStatus != P12BodyIdentityStatus.CONTINUOUS && hasFitCoverage(it, timing) }
        if (continuous.size != 1 || alternatives.isNotEmpty()) {
            return refusal(
                when {
                    continuous.isEmpty() -> "ONE_CONTINUOUS_BODY_CANDIDATE_WITH_PRE_POST_COVERAGE_REQUIRED"
                    continuous.size > 1 || alternatives.isNotEmpty() -> "EXTRA_BODY_OR_AMBIGUOUS_MOTION_REGION_UNRESOLVED"
                    else -> "WALL_IMPACT_BODY_ASSOCIATION_UNRESOLVED"
                },
            )
        }
        val body = continuous.single()
        val fit = fit(body, timing.centerUs) ?: return refusal("ONE_BODY_PRE_POST_PTS_VELOCITY_FITS_REQUIRED")
        val usesComparableAudio = input.audioVideoClockComparable && timing.acousticCandidateIds.isNotEmpty()
        val provenance = listOf(timing.id, body.bodyId) + timing.acousticCandidateIds
        val base = velocityMeasurements(body.bodyId, fit, provenance) + listOf(
            P6Measurement(
                "wall_impact_time_interval",
                null,
                "s",
                timing.lowerTimeUs / 1_000_000.0,
                timing.upperTimeUs / 1_000_000.0,
                "MODEL_DEPENDENT",
                if (usesComparableAudio) "Comparable container-audio and video timing nominate this interval; the sound does not establish a wall contact."
                else "Video-only motion-change interval; audio was absent or its clock was not comparable.",
                provenance,
            ),
        )
        val delta = fit.post.v - fit.pre.v
        val sigmaDelta = Vec(
            sqrt(fit.pre.sigmaX * fit.pre.sigmaX + fit.post.sigmaX * fit.post.sigmaX),
            sqrt(fit.pre.sigmaY * fit.pre.sigmaY + fit.post.sigmaY * fit.post.sigmaY),
        )
        val deltaMagnitude = norm(delta)
        val deltaSigma = norm(sigmaDelta)
        val direction = directionChange(fit.pre, fit.post)
        val kinematics = base + listOf(
            P6Measurement("wall_impact_delta_velocity_x_${body.bodyId}", delta.x, "px/s", delta.x - 1.96 * sigmaDelta.x, delta.x + 1.96 * sigmaDelta.x, "MODEL_DEPENDENT", "Difference of independent local pre/post PTS velocity fits.", provenance),
            P6Measurement("wall_impact_delta_velocity_y_${body.bodyId}", delta.y, "px/s", delta.y - 1.96 * sigmaDelta.y, delta.y + 1.96 * sigmaDelta.y, "MODEL_DEPENDENT", "Difference of independent local pre/post PTS velocity fits.", provenance),
            P6Measurement("wall_impact_direction_change_${body.bodyId}", direction.value, "rad", direction.lower, direction.upper, "MODEL_DEPENDENT", "Image-plane change between fitted velocity directions; its interval is a first-order component-fit approximation.", provenance),
        )
        if (deltaMagnitude <= 3.0 * deltaSigma) return partial(body, timing, kinematics, provenance, "VELOCITY_CHANGE_DEGENERATE_RELATIVE_TO_FIT_UNCERTAINTY", usesComparableAudio)

        // With a single stationary environment participant, the observed velocity-change vector
        // is the only available image-plane normal proxy.  This remains a model assumption, not
        // a detected wall boundary or a 3D contact normal.
        val normal = delta * (1.0 / deltaMagnitude)
        val tangent = Vec(-normal.y, normal.x)
        val preNormal = dot(fit.pre.v, normal)
        val postNormal = dot(fit.post.v, normal)
        val sigmaPreNormal = projectedSigma(fit.pre, normal)
        val sigmaPostNormal = projectedSigma(fit.post, normal)
        val tangentialDifference = dot(fit.post.v - fit.pre.v, tangent)
        val sigmaTangentialDifference = sqrt(projectedSigma(fit.pre, tangent).let { it * it } + projectedSigma(fit.post, tangent).let { it * it })
        if (preNormal >= -3.0 * sigmaPreNormal || postNormal <= 3.0 * sigmaPostNormal) {
            return partial(body, timing, kinematics, provenance, "REVERSAL_ALONG_INFERRED_ENVIRONMENT_NORMAL_NOT_SUPPORTED", usesComparableAudio)
        }
        if (kotlin.math.abs(tangentialDifference) > 2.5 * sigmaTangentialDifference) {
            return partial(body, timing, kinematics, provenance, "TANGENTIAL_CHANGE_INCOMPATIBLE_WITH_EFFECTIVE_NORMAL_RESTITUTION_MODEL", usesComparableAudio)
        }
        val restitution = -postNormal / preNormal
        val sigmaRestitution = kotlin.math.abs(restitution) * sqrt(
            (sigmaPostNormal / kotlin.math.abs(postNormal)).let { it * it } +
                (sigmaPreNormal / kotlin.math.abs(preNormal)).let { it * it },
        )
        if (!restitution.isFinite() || restitution <= 0.0) return partial(body, timing, kinematics, provenance, "POSITIVE_EFFECTIVE_NORMAL_RESTITUTION_NOT_SUPPORTED", usesComparableAudio)
        if (restitution - 1.96 * sigmaRestitution > 1.0) return partial(body, timing, kinematics, provenance, "PASSIVE_STATIONARY_ENVIRONMENT_RESTITUTION_RANGE_INCOMPATIBLE", usesComparableAudio)
        val hypothesis = P6InteractionHypothesis(
            hypothesisId = "p22_wall_${body.bodyId}_${timing.id}",
            lowerTimeUs = timing.lowerTimeUs,
            upperTimeUs = timing.upperTimeUs,
            acousticCandidateId = timing.acousticCandidateIds.firstOrNull().takeIf { usesComparableAudio },
            participantTrackIds = listOf(body.bodyId),
            relativeSupport = 0.0,
            supportLevel = P6SupportLevel.WEAK_SUPPORT,
            sourceStatus = "SINGLE_BODY_STATIONARY_ENVIRONMENT_EFFECTIVE_NORMAL_MODEL",
            alternativesRetained = 1,
            diagnostics = listOf(
                "ONE_PERSISTENT_ANONYMOUS_BODY_CANDIDATE",
                if (usesComparableAudio) "COMPARABLE_AUDIO_TIMING_NOMINATES_WINDOW" else "VIDEO_MOTION_TIMING_NOMINATES_WINDOW",
                "IMAGE_PLANE_NORMAL_INFERRED_FROM_VELOCITY_CHANGE",
                "ROTATION_NOT_OBSERVED_FROM_MOTION_REGION_CENTROIDS",
                "DEFORMATION_NOT_ESTABLISHED_FROM_MOTION_REGION_BOUNDARIES",
                "VALIDATION_STATUS_IMPLEMENTED_NOT_EXPERIMENTALLY_VALIDATED",
            ),
        )
        return P22WallImpactAnalysis(
            hypotheses = listOf(hypothesis),
            measurements = kinematics + listOf(
                P6Measurement("effective_normal_restitution_${body.bodyId}", restitution, "dimensionless", max(0.0, restitution - 1.96 * sigmaRestitution), restitution + 1.96 * sigmaRestitution, "MODEL_DEPENDENT", "Effective image-plane normal restitution conditional on a stationary passive environment, inferred normal direction, one persistent body, bounded camera motion, and tangentially consistent velocity fits. It is not a material property or a confirmed wall contact.", provenance),
                P6Measurement("absolute_mass", null, "kg", null, null, "NOT_IDENTIFIABLE", "One-body rebound kinematics do not identify mass without independent physical evidence.", provenance),
                P6Measurement("wall_impact_impulse", null, "N s", null, null, "NOT_IDENTIFIABLE", "Impulse requires independently identified mass and metric velocity calibration, neither of which is available here.", provenance),
            ),
            diagnostics = listOf("P22_SINGLE_BODY_WALL_IMPACT_CONDITIONAL_MODEL", "P22_ROTATION_DEFORMATION_SECONDARY_IMPACT_NOT_SILENTLY_ASSUMED") +
                if (usesComparableAudio) listOf("P22_COMPARABLE_AUDIO_INTERVAL_USED") else listOf("P22_VIDEO_ONLY_INTERVAL_USED_AUDIO_NOT_COMPARABLE_OR_ABSENT"),
        )
    }

    private fun partial(body: P12BodyTrack, timing: TimingCluster, kinematics: List<P6Measurement>, provenance: List<String>, reason: String, usesComparableAudio: Boolean): P22WallImpactAnalysis =
        P22WallImpactAnalysis(
            hypotheses = listOf(P6InteractionHypothesis("p22_wall_${body.bodyId}_${timing.id}", timing.lowerTimeUs, timing.upperTimeUs, timing.acousticCandidateIds.firstOrNull().takeIf { usesComparableAudio }, listOf(body.bodyId), 0.0, P6SupportLevel.AMBIGUOUS, "SINGLE_BODY_MOTION_RETAINED_RESTITUTION_WITHHELD", 1, listOf(reason, "ROTATION_OR_DEFORMATION_OR_EXTERNAL_IMPULSE_NOT_EXCLUDED"))),
            measurements = kinematics + listOf(
                P6Measurement("effective_normal_restitution_${body.bodyId}", null, "dimensionless", null, null, "INSUFFICIENT_DATA", reason, provenance),
                P6Measurement("absolute_mass", null, "kg", null, null, "NOT_IDENTIFIABLE", "One-body rebound kinematics do not identify mass without independent physical evidence.", provenance),
                P6Measurement("wall_impact_impulse", null, "N s", null, null, "NOT_IDENTIFIABLE", "Impulse requires independently identified mass and metric velocity calibration, neither of which is available here.", provenance),
            ),
            diagnostics = listOf("P22_PARTIAL_SINGLE_BODY_KINEMATICS_RETAINED", reason, "ROTATION_DEFORMATION_SECONDARY_IMPACT_OR_EXTERNAL_CAUSE_NOT_EXCLUDED"),
        )

    private fun refusal(reason: String) = P22WallImpactAnalysis(emptyList(), listOf(P6Measurement("effective_normal_restitution", null, "dimensionless", null, null, "INSUFFICIENT_DATA", reason, emptyList())), listOf(reason))

    private fun hasFitCoverage(track: P12BodyTrack, timing: TimingCluster): Boolean =
        track.samples.count { it.presentationTimeUs < timing.centerUs && it.presentationTimeUs >= timing.centerUs - fitWindowUs } >= minimumFitSamples &&
            track.samples.count { it.presentationTimeUs > timing.centerUs && it.presentationTimeUs <= timing.centerUs + fitWindowUs } >= minimumFitSamples

    private fun fit(track: P12BodyTrack, eventUs: Long): TrackFit? {
        val before = track.samples.filter { it.presentationTimeUs < eventUs && it.presentationTimeUs >= eventUs - fitWindowUs }
        val after = track.samples.filter { it.presentationTimeUs > eventUs && it.presentationTimeUs <= eventUs + fitWindowUs }
        if (before.size < minimumFitSamples || after.size < minimumFitSamples) return null
        val preX = linearFit(before, true) ?: return null
        val preY = linearFit(before, false) ?: return null
        val postX = linearFit(after, true) ?: return null
        val postY = linearFit(after, false) ?: return null
        return TrackFit(VelocityFit(preX.slope, preY.slope, preX.sigma, preY.sigma), VelocityFit(postX.slope, postY.slope, postX.sigma, postY.sigma))
    }

    private fun linearFit(samples: List<P12BodySample>, xAxis: Boolean): AxisFit? {
        val origin = samples.minOf { it.presentationTimeUs }
        val times = samples.map { (it.presentationTimeUs - origin) / 1_000_000.0 }
        val values = samples.map { if (xAxis) it.centerXPx else it.centerYPx }
        val weights = samples.map { 1.0 / max(0.25, it.localizationRadiusPx * it.localizationRadiusPx) }
        val sumW = weights.sum()
        val meanT = times.indices.sumOf { weights[it] * times[it] } / sumW
        val meanV = values.indices.sumOf { weights[it] * values[it] } / sumW
        val denominator = times.indices.sumOf { weights[it] * (times[it] - meanT) * (times[it] - meanT) }
        if (denominator <= 1e-12) return null
        val slope = times.indices.sumOf { weights[it] * (times[it] - meanT) * (values[it] - meanV) } / denominator
        val intercept = meanV - slope * meanT
        val residualVariance = times.indices.sumOf { weights[it] * (values[it] - intercept - slope * times[it]) * (values[it] - intercept - slope * times[it]) } / max(1.0, samples.size - 2.0)
        return AxisFit(slope, sqrt(max(1e-12, residualVariance / denominator)))
    }

    private fun velocityMeasurements(bodyId: String, fit: TrackFit, provenance: List<String>) = listOf(
        P6Measurement("${bodyId}_pre_velocity_x", fit.pre.v.x, "px/s", fit.pre.v.x - 1.96 * fit.pre.sigmaX, fit.pre.v.x + 1.96 * fit.pre.sigmaX, "MODEL_DEPENDENT", "PTS-weighted fit to an anonymous motion-region body candidate.", provenance),
        P6Measurement("${bodyId}_pre_velocity_y", fit.pre.v.y, "px/s", fit.pre.v.y - 1.96 * fit.pre.sigmaY, fit.pre.v.y + 1.96 * fit.pre.sigmaY, "MODEL_DEPENDENT", "PTS-weighted fit to an anonymous motion-region body candidate.", provenance),
        P6Measurement("${bodyId}_post_velocity_x", fit.post.v.x, "px/s", fit.post.v.x - 1.96 * fit.post.sigmaX, fit.post.v.x + 1.96 * fit.post.sigmaX, "MODEL_DEPENDENT", "PTS-weighted fit to an anonymous motion-region body candidate.", provenance),
        P6Measurement("${bodyId}_post_velocity_y", fit.post.v.y, "px/s", fit.post.v.y - 1.96 * fit.post.sigmaY, fit.post.v.y + 1.96 * fit.post.sigmaY, "MODEL_DEPENDENT", "PTS-weighted fit to an anonymous motion-region body candidate.", provenance),
    )

    private fun timingClusters(candidates: List<P7TemporalCandidate>): List<TimingCluster> {
        val clusters = mutableListOf<TimingCluster>()
        candidates.forEach { candidate ->
            val last = clusters.lastOrNull()
            if (last == null || candidate.lowerTimeUs > last.upperTimeUs) {
                val acousticCandidateIds = mutableListOf<String>()
                candidate.acousticCandidateId?.let { acousticCandidateIds += it }
                clusters += TimingCluster(
                    "p22_timing_${clusters.size}",
                    candidate.lowerTimeUs,
                    candidate.upperTimeUs,
                    mutableListOf(candidate.candidateId),
                    acousticCandidateIds,
                )
            } else {
                last.upperTimeUs = max(last.upperTimeUs, candidate.upperTimeUs)
                last.candidateIds += candidate.candidateId
                candidate.acousticCandidateId?.let { last.acousticCandidateIds += it }
            }
        }
        return clusters
    }

    private fun projectedSigma(v: VelocityFit, axis: Vec): Double = sqrt(axis.x * axis.x * v.sigmaX * v.sigmaX + axis.y * axis.y * v.sigmaY * v.sigmaY)
    private fun directionChange(pre: VelocityFit, post: VelocityFit): Direction {
        val preMagnitude = norm(pre.v)
        val postMagnitude = norm(post.v)
        if (preMagnitude <= 1e-9 || postMagnitude <= 1e-9) return Direction(null, null, null)
        val angle = acos((dot(pre.v, post.v) / (preMagnitude * postMagnitude)).coerceIn(-1.0, 1.0))
        val sigma = sqrt((norm(Vec(pre.sigmaX, pre.sigmaY)) / preMagnitude).let { it * it } + (norm(Vec(post.sigmaX, post.sigmaY)) / postMagnitude).let { it * it })
        return Direction(angle, max(0.0, angle - 1.96 * sigma), min(Math.PI, angle + 1.96 * sigma))
    }

    private data class TimingCluster(val id: String, val lowerTimeUs: Long, var upperTimeUs: Long, val candidateIds: MutableList<String>, val acousticCandidateIds: MutableList<String>) {
        val centerUs: Long get() = (lowerTimeUs + upperTimeUs) / 2L
    }
    private data class AxisFit(val slope: Double, val sigma: Double)
    private data class VelocityFit(val x: Double, val y: Double, val sigmaX: Double, val sigmaY: Double) { val v get() = Vec(x, y) }
    private data class TrackFit(val pre: VelocityFit, val post: VelocityFit)
    private data class Direction(val value: Double?, val lower: Double?, val upper: Double?)
    private data class Vec(val x: Double, val y: Double) {
        operator fun minus(other: Vec) = Vec(x - other.x, y - other.y)
        operator fun times(scale: Double) = Vec(x * scale, y * scale)
    }
    private fun dot(a: Vec, b: Vec) = a.x * b.x + a.y * b.y
    private fun norm(value: Vec) = sqrt(dot(value, value))
}
