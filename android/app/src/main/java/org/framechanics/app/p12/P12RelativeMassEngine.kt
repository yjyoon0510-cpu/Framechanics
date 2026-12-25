package org.framechanics.app.p12

import org.framechanics.app.p6.P6InteractionHypothesis
import org.framechanics.app.p6.P6Measurement
import org.framechanics.app.p6.P6SupportLevel
import org.framechanics.app.p6.P7TemporalCandidate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class P12RelativeMassInput(
    val tracks: List<P12BodyTrack>,
    val temporalCandidates: List<P7TemporalCandidate>,
    val stationaryCameraSupported: Boolean,
    /** Camera2 PCM and encoded-video clocks are not accepted as jointly timed without calibration. */
    val audioVideoClockComparable: Boolean,
    /**
     * Candidate IDs whose complete pre/post observation blocks are independently
     * characterized. Empty by default: overlapping/raw-shared constraints must
     * not be fused merely because they involve different interaction windows.
     */
    val independentInteractionConstraintIds: Set<String> = emptySet(),
)

data class P12RelativeMassAnalysis(
    val hypotheses: List<P6InteractionHypothesis>,
    val measurements: List<P6Measurement>,
    val diagnostics: List<String>,
)

/**
 * Conditional two-body image-plane mass-ratio estimator. It reports no absolute mass and does
 * not establish contact: all output remains conditional on the isolated, common-plane impulse
 * model and uncalibrated body reconstruction quality gates.
 */
class P12RelativeMassEngine(
    private val minimumFitSamples: Int = 3,
    private val fitWindowUs: Long = 350_000L,
) {
    fun analyze(input: P12RelativeMassInput): P12RelativeMassAnalysis {
        if (!input.stationaryCameraSupported) return refusal("CAMERA_MOTION_NOT_BOUNDED_BY_BACKGROUND_STABILITY")
        // Audio-nominated windows are admissible only with a comparable clock. Visual-only windows
        // remain available, with their wider interval and no false audio-association claim.
        val timingCandidates = input.temporalCandidates.filter { input.audioVideoClockComparable || it.acousticCandidateId == null }.sortedBy { it.lowerTimeUs }
        if (timingCandidates.isEmpty()) return refusal(if (input.audioVideoClockComparable) "VISUAL_OR_COMPARABLE_AUDIO_TIMING_INTERVAL_REQUIRED" else "VIDEO_INTERACTION_INTERVAL_REQUIRED_AUDIO_CLOCK_UNRESOLVED")
        val localCandidates = timingCandidates.map { candidate ->
            val bodies = input.tracks.filter { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS && hasFitCoverage(it, candidate) }.sortedBy { it.bodyId }
            val alternatives = input.tracks.filter { it.identityStatus != P12BodyIdentityStatus.CONTINUOUS && hasFitCoverage(it, candidate) }
            CandidateBodies(candidate, bodies, alternatives)
        }
        val outputs = localCandidates.mapNotNull { local ->
            if (local.bodies.size == 2 && local.alternatives.isEmpty()) analyzeCandidate(local.bodies[0], local.bodies[1], local.candidate, input.audioVideoClockComparable && local.candidate.acousticCandidateId != null) else null
        }
        return if (outputs.isEmpty()) {
            val coverage = "NO_CANDIDATE_WITH_ADMISSIBLE_BODY_PRE_POST_FITS; " + timingCandidates.joinToString(";") { candidate ->
                val eventUs = (candidate.lowerTimeUs + candidate.upperTimeUs) / 2
                "P12_FIT_COVERAGE_${candidate.candidateId}=" + input.tracks.joinToString(",") { track ->
                    val before = track.samples.count { it.presentationTimeUs < eventUs && it.presentationTimeUs >= eventUs - fitWindowUs }
                    val after = track.samples.count { it.presentationTimeUs > eventUs && it.presentationTimeUs <= eventUs + fitWindowUs }
                    "${track.bodyId}:$before/$after"
                }
            }
            val gates = localCandidates.flatMap { local ->
                when {
                    local.bodies.size > 2 || local.alternatives.isNotEmpty() -> listOf("THIRD_BODY_OR_EXTRA_MOTION_REGION_UNRESOLVED")
                    local.bodies.size < 2 -> listOf("TWO_CONTINUOUS_BODY_CANDIDATES_REQUIRED")
                    else -> emptyList()
                }
            }.distinct()
            P12RelativeMassAnalysis(emptyList(), listOf(P6Measurement("relative_mass_ratio", null, "dimensionless", null, null, "INSUFFICIENT_DATA", coverage, emptyList())), gates + coverage)
        } else {
            val graphConstraints = outputs.mapNotNull { output ->
                output.massConstraint?.takeIf { it.dependencyGroupId in input.independentInteractionConstraintIds }
            }
            val graph = if (graphConstraints.size >= 2) P12RelativeMassGraphSolver.solve(graphConstraints) else null
            P12RelativeMassAnalysis(
                hypotheses = outputs.map { it.hypothesis },
                measurements = outputs.flatMap { it.measurements } + graphMeasurements(graph, graphConstraints),
                diagnostics = listOf("P12_TWO_BODY_COMMON_PLANE_CONDITIONAL_MODEL", "P12_ABSOLUTE_MASS_WITHHELD_WITHOUT_REFERENCE") +
                    (if (outputs.any { it.usesComparableAudio }) listOf("P12_AUDIO_INTERVAL_USED_FOR_EVENT_WINDOW") else listOf("P12_VISUAL_ONLY_INTERVAL_USED_AUDIO_NOT_COMPARABLE_OR_ABSENT")) +
                    when {
                        graph?.admitted == true -> graph.diagnostics
                        outputs.count { it.massConstraint != null } >= 2 && graphConstraints.size < 2 -> listOf("P12_SEQUENTIAL_MASS_GRAPH_WITHHELD_INDEPENDENT_CONSTRAINT_DECLARATION_REQUIRED")
                        graph != null -> graph.diagnostics
                        else -> emptyList()
                    },
            )
        }
    }

    private fun analyzeCandidate(first: P12BodyTrack, second: P12BodyTrack, candidate: P7TemporalCandidate, usesComparableAudio: Boolean): CandidateOutput? {
        val eventUs = (candidate.lowerTimeUs + candidate.upperTimeUs) / 2
        val a = fit(first, eventUs) ?: return null
        val b = fit(second, eventUs) ?: return null
        val deltaA = a.post.v - a.pre.v
        val deltaB = b.post.v - b.pre.v
        val sigmaA = Vec(sqrt(a.pre.sigmaX * a.pre.sigmaX + a.post.sigmaX * a.post.sigmaX), sqrt(a.pre.sigmaY * a.pre.sigmaY + a.post.sigmaY * a.post.sigmaY))
        val sigmaB = Vec(sqrt(b.pre.sigmaX * b.pre.sigmaX + b.post.sigmaX * b.post.sigmaX), sqrt(b.pre.sigmaY * b.pre.sigmaY + b.post.sigmaY * b.post.sigmaY))
        val denominator = dot(deltaA, deltaA)
        val magnitudeA = sqrt(denominator)
        val magnitudeB = norm(deltaB)
        val diagnostics = mutableListOf<String>()
        if (magnitudeA <= 3.0 * norm(sigmaA) || magnitudeB <= 3.0 * norm(sigmaB)) {
            diagnostics += "VELOCITY_CHANGE_DEGENERATE_RELATIVE_TO_FIT_UNCERTAINTY"
            return outputWithoutRatio(first, second, candidate, a, b, diagnostics, usesComparableAudio)
        }
        val ratio = -dot(deltaA, deltaB) / denominator
        if (!ratio.isFinite() || ratio <= 0.0) {
            diagnostics += "POSITIVE_MASS_RATIO_NOT_SUPPORTED_BY_MOMENTUM_CHANGE_DIRECTION"
            return outputWithoutRatio(first, second, candidate, a, b, diagnostics, usesComparableAudio)
        }
        val cosine = dot(deltaA, deltaB) / (magnitudeA * magnitudeB)
        val residual = norm(deltaA * ratio + deltaB)
        val residualSigma = sqrt(
            ratio * ratio * (sigmaA.x * sigmaA.x + sigmaA.y * sigmaA.y) + sigmaB.x * sigmaB.x + sigmaB.y * sigmaB.y,
        ).coerceAtLeast(1e-9)
        if (cosine > -0.95 || residual / residualSigma > 2.5) {
            diagnostics += "COMMON_TWO_BODY_IMPULSE_VECTOR_RESIDUAL_INCOMPATIBLE"
            return outputWithoutRatio(first, second, candidate, a, b, diagnostics + "CHANGE_VECTOR_COSINE=$cosine", usesComparableAudio)
        }
        val variance = ratioVariance(deltaA, deltaB, sigmaA, sigmaB)
        val sigma = sqrt(max(0.0, variance))
        val intervalLower = max(0.0, ratio - 1.96 * sigma)
        val intervalUpper = ratio + 1.96 * sigma
        val provenance = listOf(candidate.candidateId, first.bodyId, second.bodyId) + listOfNotNull(candidate.acousticCandidateId.takeIf { usesComparableAudio })
        val measurements = velocityMeasurements(first.bodyId, a, provenance) + velocityMeasurements(second.bodyId, b, provenance) + listOf(
            P6Measurement("interaction_time_interval", null, "s", candidate.lowerTimeUs / 1_000_000.0, candidate.upperTimeUs / 1_000_000.0, "MODEL_DEPENDENT", if (usesComparableAudio) "Audio-nominated comparable-clock interval; it does not prove contact." else "Video-only motion interval; audio was absent or its clock was not comparable.", provenance),
            P6Measurement("relative_mass_ratio_${first.bodyId}_over_${second.bodyId}", ratio, "dimensionless", intervalLower, intervalUpper, "MODEL_DEPENDENT", "Positive vector least-squares ratio conditional on two persistent body candidates, common local image plane, bounded camera motion, isolated impulse, and provisional independent fit-component uncertainty.", provenance),
            P6Measurement("relative_mass_vector_residual", residual, "px/s", 0.0, residual + 1.96 * residualSigma, "MODEL_DEPENDENT", "Residual of mA Delta-vA + mB Delta-vB after fitting the positive ratio; not an external-impulse measurement.", provenance),
            P6Measurement("absolute_mass", null, "kg", null, null, "NOT_IDENTIFIABLE", "Collision kinematics preserve a common positive mass scale. Supply a declared known reference mass only through the separate reference path.", provenance),
        )
        val hypothesis = P6InteractionHypothesis(
            hypothesisId = "p12_pair_${first.bodyId}_${second.bodyId}_${candidate.candidateId}",
            lowerTimeUs = candidate.lowerTimeUs,
            upperTimeUs = candidate.upperTimeUs,
            acousticCandidateId = candidate.acousticCandidateId.takeIf { usesComparableAudio },
            participantTrackIds = listOf(first.bodyId, second.bodyId),
            relativeSupport = 0.0,
            supportLevel = P6SupportLevel.WEAK_SUPPORT,
            sourceStatus = "TWO_BODY_COMMON_PLANE_ISOLATED_IMPULSE_CONDITIONAL",
            alternativesRetained = 1,
            diagnostics = listOf("BODY_REGIONS_PERSISTENT", if (usesComparableAudio) "AUDIO_TIMING_NOMINATES_WINDOW" else "VISUAL_MOTION_TIMING_NOMINATES_WINDOW", "VECTOR_MOMENTUM_RATIO_FIT", "VALIDATION_STATUS_IMPLEMENTED_NOT_EXPERIMENTALLY_VALIDATED", "CHANGE_VECTOR_COSINE=$cosine", "STANDARDIZED_RESIDUAL=${residual / residualSigma}"),
        )
        return CandidateOutput(
            hypothesis,
            measurements,
            usesComparableAudio,
            P12MassRatioConstraint(
                firstBodyId = first.bodyId,
                secondBodyId = second.bodyId,
                ratioFirstOverSecond = ratio,
                sigmaLogRatio = (sigma / ratio).coerceAtLeast(1e-9),
                dependencyGroupId = candidate.candidateId,
                provenanceIds = provenance,
            ),
        )
    }

    private fun outputWithoutRatio(first: P12BodyTrack, second: P12BodyTrack, candidate: P7TemporalCandidate, a: TrackFit, b: TrackFit, diagnostics: List<String>, usesComparableAudio: Boolean): CandidateOutput {
        val provenance = listOf(candidate.candidateId, first.bodyId, second.bodyId) + listOfNotNull(candidate.acousticCandidateId.takeIf { usesComparableAudio })
        return CandidateOutput(
            P6InteractionHypothesis("p12_pair_${first.bodyId}_${second.bodyId}_${candidate.candidateId}", candidate.lowerTimeUs, candidate.upperTimeUs, candidate.acousticCandidateId.takeIf { usesComparableAudio }, listOf(first.bodyId, second.bodyId), 0.0, P6SupportLevel.AMBIGUOUS, "TWO_BODY_MOTION_WITHHELD_FROM_MASS_MODEL", 1, diagnostics),
            velocityMeasurements(first.bodyId, a, provenance) + velocityMeasurements(second.bodyId, b, provenance) + P6Measurement("relative_mass_ratio_${first.bodyId}_over_${second.bodyId}", null, "dimensionless", null, null, "INSUFFICIENT_DATA", diagnostics.joinToString("; "), provenance),
            usesComparableAudio,
            null,
        )
    }

    private fun refusal(reason: String) = P12RelativeMassAnalysis(emptyList(), listOf(P6Measurement("relative_mass_ratio", null, "dimensionless", null, null, "INSUFFICIENT_DATA", reason, emptyList())), listOf(reason))

    private fun hasFitCoverage(track: P12BodyTrack, candidate: P7TemporalCandidate): Boolean {
        val eventUs = (candidate.lowerTimeUs + candidate.upperTimeUs) / 2
        return track.samples.count { it.presentationTimeUs < eventUs && it.presentationTimeUs >= eventUs - fitWindowUs } >= minimumFitSamples &&
            track.samples.count { it.presentationTimeUs > eventUs && it.presentationTimeUs <= eventUs + fitWindowUs } >= minimumFitSamples
    }

    private fun fit(track: P12BodyTrack, eventUs: Long): TrackFit? {
        val before = track.samples.filter { it.presentationTimeUs < eventUs && it.presentationTimeUs >= eventUs - fitWindowUs }
        val after = track.samples.filter { it.presentationTimeUs > eventUs && it.presentationTimeUs <= eventUs + fitWindowUs }
        return if (before.size < minimumFitSamples || after.size < minimumFitSamples) null else {
            val preX = linearFit(before, true) ?: return null; val preY = linearFit(before, false) ?: return null
            val postX = linearFit(after, true) ?: return null; val postY = linearFit(after, false) ?: return null
            TrackFit(VelocityFit(preX.slope, preY.slope, preX.sigma, preY.sigma), VelocityFit(postX.slope, postY.slope, postX.sigma, postY.sigma))
        }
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
        P6Measurement("${bodyId}_pre_velocity_x", fit.pre.v.x, "px/s", fit.pre.v.x - 1.96 * fit.pre.sigmaX, fit.pre.v.x + 1.96 * fit.pre.sigmaX, "MODEL_DEPENDENT", "PTS-weighted fit to a P12 motion-region body candidate.", provenance),
        P6Measurement("${bodyId}_pre_velocity_y", fit.pre.v.y, "px/s", fit.pre.v.y - 1.96 * fit.pre.sigmaY, fit.pre.v.y + 1.96 * fit.pre.sigmaY, "MODEL_DEPENDENT", "PTS-weighted fit to a P12 motion-region body candidate.", provenance),
        P6Measurement("${bodyId}_post_velocity_x", fit.post.v.x, "px/s", fit.post.v.x - 1.96 * fit.post.sigmaX, fit.post.v.x + 1.96 * fit.post.sigmaX, "MODEL_DEPENDENT", "PTS-weighted fit to a P12 motion-region body candidate.", provenance),
        P6Measurement("${bodyId}_post_velocity_y", fit.post.v.y, "px/s", fit.post.v.y - 1.96 * fit.post.sigmaY, fit.post.v.y + 1.96 * fit.post.sigmaY, "MODEL_DEPENDENT", "PTS-weighted fit to a P12 motion-region body candidate.", provenance),
    )

    private fun ratioVariance(a: Vec, b: Vec, sigmaA: Vec, sigmaB: Vec): Double {
        val d = dot(a, a); val n = dot(a, b)
        val ga = Vec(-(b.x * d - 2.0 * n * a.x) / (d * d), -(b.y * d - 2.0 * n * a.y) / (d * d))
        val gb = Vec(-a.x / d, -a.y / d)
        return ga.x * ga.x * sigmaA.x * sigmaA.x + ga.y * ga.y * sigmaA.y * sigmaA.y + gb.x * gb.x * sigmaB.x * sigmaB.x + gb.y * gb.y * sigmaB.y * sigmaB.y
    }

    private data class AxisFit(val slope: Double, val sigma: Double)
    private data class VelocityFit(val x: Double, val y: Double, val sigmaX: Double, val sigmaY: Double) { val v get() = Vec(x, y) }
    private data class TrackFit(val pre: VelocityFit, val post: VelocityFit)
    private data class CandidateBodies(val candidate: P7TemporalCandidate, val bodies: List<P12BodyTrack>, val alternatives: List<P12BodyTrack>)
    private fun graphMeasurements(
        graph: P12RelativeMassGraphResult?,
        constraints: List<P12MassRatioConstraint>,
    ): List<P6Measurement> {
        if (graph?.admitted != true) return emptyList()
        val anchor = requireNotNull(graph.anchorBodyId)
        val provenance = constraints.flatMap { it.provenanceIds }.distinct().sorted()
        return graph.normalizedMasses.filter { it.bodyId != anchor }.map { mass ->
            P6Measurement(
                "normalized_relative_mass_${mass.bodyId}_over_$anchor",
                mass.ratioToAnchor,
                "dimensionless",
                mass.lower,
                mass.upper,
                "MODEL_DEPENDENT",
                "Scale-free graph estimate from declared-independent conditional pairwise momentum ratios. It is not absolute mass or a confirmed contact topology.",
                provenance,
            )
        }
    }

    private data class CandidateOutput(
        val hypothesis: P6InteractionHypothesis,
        val measurements: List<P6Measurement>,
        val usesComparableAudio: Boolean,
        val massConstraint: P12MassRatioConstraint?,
    )
    private data class Vec(val x: Double, val y: Double) {
        operator fun plus(other: Vec) = Vec(x + other.x, y + other.y)
        operator fun minus(other: Vec) = Vec(x - other.x, y - other.y)
        operator fun times(scale: Double) = Vec(x * scale, y * scale)
    }
    private fun dot(a: Vec, b: Vec) = a.x * b.x + a.y * b.y
    private fun norm(value: Vec) = sqrt(dot(value, value))
}
