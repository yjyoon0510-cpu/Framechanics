package org.framechanics.app.p23

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One PTS-indexed local feature displacement; it is not a body observation. */
data class P23FeatureLink(
    val fromPresentationTimeUs: Long,
    val toPresentationTimeUs: Long,
    val fromXPx: Double,
    val fromYPx: Double,
    val toXPx: Double,
    val toYPx: Double,
    val localizationRadiusPx: Double,
    val trackletId: String,
)

data class P23MotionSample(
    val presentationTimeUs: Long,
    val centerXPx: Double,
    val centerYPx: Double,
    val localizationRadiusPx: Double,
    val supportingFeatureCount: Int,
)

data class P23DominantMotionTrack(
    val trackId: String,
    val samples: List<P23MotionSample>,
    val diagnostics: List<String>,
)

data class P23AxisFit(val velocityPxPerSecond: Double, val lower: Double, val upper: Double)

/**
 * A bounded PTS-fitted residual-region hypothesis. It is deliberately not a
 * body identity: comparable hypotheses remain separate rather than being
 * merged or ranked into a semantic object.
 */
data class P23AnonymousMotionCandidate(
    val track: P23DominantMotionTrack,
    val velocityX: P23AxisFit,
    val velocityY: P23AxisFit,
    val displacementPx: Double,
)

data class P23DominantMotionResult(
    val track: P23DominantMotionTrack?,
    val velocityX: P23AxisFit?,
    val velocityY: P23AxisFit?,
    val displacementPx: Double?,
    val diagnostics: List<String>,
    val anonymousCandidates: List<P23AnonymousMotionCandidate> = emptyList(),
)

/** Optional local-validation trace; never substitutes for the public scientific result. */
data class P23ResidualRegionAudit(
    val presentationTimeUs: Long,
    val centerXPx: Double,
    val centerYPx: Double,
    val supportingFeatureCount: Int,
)

data class P23FeatureResidualAudit(
    val trackletId: String,
    val toXPx: Double,
    val toYPx: Double,
    val residualPx: Double,
    val aboveOutlierThreshold: Boolean,
)

data class P23FrameResidualAudit(
    val presentationTimeUs: Long,
    val modelStatus: String,
    val inputLinkCount: Int,
    val medianResidualPx: Double?,
    val outlierThresholdPx: Double?,
    val featureResiduals: List<P23FeatureResidualAudit>,
)

data class P23AssemblyStageAudit(
    val residualRegions: List<P23ResidualRegionAudit>,
    val assembledTracks: List<P23DominantMotionTrack>,
    val eligibleTrackIdsBeforeAxisFit: List<String>,
    val frameResiduals: List<P23FrameResidualAudit>,
)

/**
 * Conservative image-motion reconstruction.  The affine fit is a local image-motion nuisance
 * model only: it neither estimates camera pose nor promotes its residual features to a physical
 * body. Residual regions are associated using PTS-aware constant-image-velocity prediction;
 * near ties remain explicitly ambiguous rather than being resolved by label or iteration order.
 */
class P23DominantMotionAssembler(
    private val minimumFeaturesPerRegion: Int = 3,
    private val minimumSamples: Int = 4,
    private val maximumGapUs: Long = 180_000L,
    private val clusterRadiusPx: Double = 24.0,
    private val auditSink: ((P23AssemblyStageAudit) -> Unit)? = null,
) {
    init {
        require(minimumFeaturesPerRegion >= 3 && minimumSamples >= 4)
        require(maximumGapUs > 0L && clusterRadiusPx > 0.0)
    }

    fun reconstruct(links: List<P23FeatureLink>): P23DominantMotionResult {
        val frameAudits = if (auditSink == null) null else mutableListOf<P23FrameResidualAudit>()
        val regions = links.groupBy { it.fromPresentationTimeUs to it.toPresentationTimeUs }
            .toSortedMap(compareBy<Pair<Long, Long>> { it.first }.thenBy { it.second })
            .flatMap { (times, grouped) -> residualRegions(times.second, grouped, frameAudits) }
        if (regions.isEmpty()) {
            auditSink?.invoke(P23AssemblyStageAudit(emptyList(), emptyList(), emptyList(), frameAudits.orEmpty()))
            return refusal("P23_NO_LOCALLY_INCONSISTENT_FEATURE_CLUSTER")
        }
        val tracks = assemble(regions)
        val eligible = tracks.filter { track ->
            "P23_REGION_ASSOCIATION_NEAR_TIE" !in track.diagnostics &&
            track.samples.size >= minimumSamples &&
                track.samples.last().presentationTimeUs - track.samples.first().presentationTimeUs >= 80_000L &&
                displacement(track.samples) >= max(8.0, track.samples.map { it.localizationRadiusPx }.average() * 2.0)
        }.sortedWith(compareByDescending<P23DominantMotionTrack> { score(it) }.thenBy { it.trackId })
        auditSink?.invoke(P23AssemblyStageAudit(
            regions.map { P23ResidualRegionAudit(it.timeUs, it.centerX, it.centerY, it.links.size) },
            tracks,
            eligible.map { it.trackId },
            frameAudits.orEmpty(),
        ))
        val candidates = eligible.mapNotNull { track ->
            val x = fit(track.samples, true) ?: return@mapNotNull null
            val y = fit(track.samples, false) ?: return@mapNotNull null
            P23AnonymousMotionCandidate(track, x, y, displacement(track.samples))
        }
        val selected = candidates.firstOrNull() ?: return refusal("P23_NO_TEMPORALLY_COHERENT_DOMINANT_MOTION_REGION")
        val runnerUp = candidates.getOrNull(1)
        if (runnerUp != null && score(runnerUp.track) >= score(selected.track) * 0.75) {
            return P23DominantMotionResult(
                track = null,
                velocityX = null,
                velocityY = null,
                displacementPx = null,
                diagnostics = listOf(
                    "P23_MULTIPLE_COMPARABLE_MOTION_REGIONS_UNRESOLVED",
                    "P23_DOMINANT_MOTION_REGION_WITHHELD",
                    "P24_ANONYMOUS_CANDIDATES_RETAINED_WITHOUT_BODY_PROMOTION",
                ),
                anonymousCandidates = candidates,
            )
        }
        return P23DominantMotionResult(
            track = selected.track,
            velocityX = selected.velocityX,
            velocityY = selected.velocityY,
            displacementPx = selected.displacementPx,
            diagnostics = listOf(
                "P23_BACKGROUND_AFFINE_FLOW_REFERENCE_NOT_CAMERA_POSE",
                "P23_DOMINANT_COHERENT_FEATURE_REGION_RETAINED",
                "P23_REGION_NOT_PROMOTED_TO_PHYSICAL_BODY_OR_CONTACT",
                "P23_ALTERNATIVE_REGIONS_RETAINED_OR_REFUSED_BY_DOMINANCE_GATE",
            ),
            anonymousCandidates = candidates,
        )
    }

    private fun residualRegions(
        timeUs: Long,
        links: List<P23FeatureLink>,
        frameAudits: MutableList<P23FrameResidualAudit>?,
    ): List<Region> {
        if (links.size < minimumFeaturesPerRegion * 2) {
            frameAudits?.add(P23FrameResidualAudit(timeUs, "INSUFFICIENT_LINKS", links.size, null, null, emptyList()))
            return emptyList()
        }
        val model = robustAffine(links)
        if (model == null) {
            frameAudits?.add(P23FrameResidualAudit(timeUs, "AFFINE_FIT_DEGENERATE", links.size, null, null, emptyList()))
            return emptyList()
        }
        val residuals = links.map { link ->
            val predictedX = model.x[0] + model.x[1] * link.fromXPx + model.x[2] * link.fromYPx
            val predictedY = model.y[0] + model.y[1] * link.fromXPx + model.y[2] * link.fromYPx
            LinkResidual(link, (link.toXPx - link.fromXPx) - predictedX, (link.toYPx - link.fromYPx) - predictedY)
        }
        val median = median(residuals.map { it.residualPx })
        val threshold = max(2.5, median * 3.0)
        val outliers = residuals.filter { it.residualPx > threshold }
        frameAudits?.add(P23FrameResidualAudit(
            timeUs, "AFFINE_RESIDUALS_COMPUTED", links.size, median, threshold,
            residuals.map { residual -> P23FeatureResidualAudit(
                residual.link.trackletId,
                residual.link.toXPx,
                residual.link.toYPx,
                residual.residualPx,
                residual.residualPx > threshold,
            ) },
        ))
        if (outliers.size < minimumFeaturesPerRegion) return emptyList()
        val visited = BooleanArray(outliers.size)
        val regions = mutableListOf<Region>()
        outliers.indices.forEach { start ->
            if (visited[start]) return@forEach
            val component = mutableListOf<LinkResidual>()
            val queue = ArrayDeque<Int>()
            queue.addLast(start)
            visited[start] = true
            while (queue.isNotEmpty()) {
                val index = queue.removeFirst()
                val current = outliers[index]
                component += current
                outliers.indices.forEach { other ->
                    if (!visited[other] && hypot(current.link.toXPx - outliers[other].link.toXPx, current.link.toYPx - outliers[other].link.toYPx) <= clusterRadiusPx) {
                        visited[other] = true
                        queue.addLast(other)
                    }
                }
            }
            if (component.size >= minimumFeaturesPerRegion) regions += Region(timeUs, component)
        }
        return regions
    }

    private fun assemble(regions: List<Region>): List<P23DominantMotionTrack> {
        val tracks = mutableListOf<MutableTrack>()
        var nextId = 0
        regions.groupBy { it.timeUs }.toSortedMap().forEach { (timeUs, frameRegions) ->
            val open = tracks.filter { it.samples.isNotEmpty() && timeUs - it.samples.last().presentationTimeUs <= maximumGapUs }
            data class Proposal(val track: MutableTrack, val regionIndex: Int, val residual: Double)
            val proposals = open.flatMap { track ->
                frameRegions.mapIndexedNotNull { index, region ->
                    val predicted = predict(track, timeUs)
                    val gate = max(clusterRadiusPx, track.samples.last().localizationRadiusPx + region.radiusPx + 8.0)
                    val distance = hypot(region.centerX - predicted.first, region.centerY - predicted.second)
                    Proposal(track, index, distance).takeIf { distance <= gate }
                }
            }.sortedWith(compareBy<Proposal> { it.residual }.thenBy { it.track.id }.thenBy { it.regionIndex })
            val assignedTracks = mutableSetOf<String>()
            val assignedRegions = mutableSetOf<Int>()
            proposals.forEach { proposal ->
                if (proposal.track.id in assignedTracks || proposal.regionIndex in assignedRegions) return@forEach
                val closeForTrack = proposals.filter { it.track == proposal.track && it.regionIndex !in assignedRegions }
                val closeForRegion = proposals.filter { it.regionIndex == proposal.regionIndex && it.track.id !in assignedTracks }
                if ((closeForTrack.getOrNull(1)?.residual ?: Double.POSITIVE_INFINITY) <= proposal.residual * 1.15 ||
                    (closeForRegion.getOrNull(1)?.residual ?: Double.POSITIVE_INFINITY) <= proposal.residual * 1.15) {
                    proposal.track.ambiguous = true
                }
                assignedTracks += proposal.track.id
                assignedRegions += proposal.regionIndex
                val region = frameRegions[proposal.regionIndex]
                append(proposal.track, timeUs, region)
            }
            frameRegions.indices.filter { it !in assignedRegions }.forEach { index ->
                val region = frameRegions[index]
                MutableTrack("p23_region_${nextId++}").also { track ->
                    append(track, timeUs, region)
                    tracks += track
                }
            }
        }
        return tracks.map { track ->
            P23DominantMotionTrack(
                track.id,
                track.samples.toList(),
                buildList {
                    add("P23_FEATURE_FLOW_RESIDUAL_REGION")
                    add("P26_PTS_PREDICTED_ONE_TO_ONE_REGION_ASSOCIATION")
                    if (track.ambiguous) add("P23_REGION_ASSOCIATION_NEAR_TIE")
                },
            )
        }
    }

    private fun predict(track: MutableTrack, timeUs: Long): Pair<Double, Double> {
        val last = track.samples.last()
        val previous = track.samples.dropLast(1).lastOrNull()
        if (previous == null) {
            val seconds = (timeUs - last.presentationTimeUs) / 1_000_000.0
            return if (seconds > 0.0 && track.lastObservedVelocityXPxPerSecond != null && track.lastObservedVelocityYPxPerSecond != null) {
                (last.centerXPx + requireNotNull(track.lastObservedVelocityXPxPerSecond) * seconds) to
                    (last.centerYPx + requireNotNull(track.lastObservedVelocityYPxPerSecond) * seconds)
            } else last.centerXPx to last.centerYPx
        }
        val dt = (last.presentationTimeUs - previous.presentationTimeUs) / 1_000_000.0
        val future = (timeUs - last.presentationTimeUs) / 1_000_000.0
        if (dt <= 0.0 || future < 0.0) return last.centerXPx to last.centerYPx
        return (last.centerXPx + (last.centerXPx - previous.centerXPx) / dt * future) to
            (last.centerYPx + (last.centerYPx - previous.centerYPx) / dt * future)
    }

    private fun append(track: MutableTrack, timeUs: Long, region: Region) {
        track.samples += P23MotionSample(timeUs, region.centerX, region.centerY, region.radiusPx, region.links.size)
        val dt = (region.timeUs - region.fromTimeUs) / 1_000_000.0
        if (dt > 0.0) {
            track.lastObservedVelocityXPxPerSecond = region.meanRawDeltaX / dt
            track.lastObservedVelocityYPxPerSecond = region.meanRawDeltaY / dt
        }
    }

    private fun robustAffine(links: List<P23FeatureLink>): Affine? {
        // A least-squares seed can absorb a compact moving region into the background flow.
        // Select the largest deterministic consensus set first, then refit it.  The bounded
        // 18-feature sample prevents this nuisance estimate becoming an unbounded video-cost.
        val sampleCount = min(18, links.size)
        val candidates = (0 until sampleCount).map { index ->
            links[(index * links.size) / sampleCount]
        }.distinct()
        if (candidates.size < 3) return affine(links)
        var bestModel: Affine? = null
        var bestInliers: List<P23FeatureLink> = emptyList()
        var bestError = Double.POSITIVE_INFINITY
        for (first in 0 until candidates.size - 2) for (second in first + 1 until candidates.size - 1) for (third in second + 1 until candidates.size) {
            val model = affine(listOf(candidates[first], candidates[second], candidates[third])) ?: continue
            val inliers = links.filter { residual(it, model) <= 2.0 }
            val error = inliers.sumOf { residual(it, model) }
            if (inliers.size > bestInliers.size || (inliers.size == bestInliers.size && error < bestError)) {
                bestModel = model
                bestInliers = inliers
                bestError = error
            }
        }
        val consensus = bestInliers.takeIf { it.size >= minimumFeaturesPerRegion * 2 } ?: return bestModel
        return affine(consensus) ?: bestModel
    }

    /** Fits image displacement as [a0 + a1*x + a2*y, b0 + b1*x + b2*y]. */
    private fun affine(links: List<P23FeatureLink>): Affine? {
        if (links.size < 3) return null
        val normal = Array(3) { DoubleArray(3) }
        val xRhs = DoubleArray(3)
        val yRhs = DoubleArray(3)
        links.forEach { link ->
            val row = doubleArrayOf(1.0, link.fromXPx, link.fromYPx)
            val dx = link.toXPx - link.fromXPx
            val dy = link.toYPx - link.fromYPx
            for (i in 0..2) for (j in 0..2) normal[i][j] += row[i] * row[j]
            for (i in 0..2) { xRhs[i] += row[i] * dx; yRhs[i] += row[i] * dy }
        }
        val x = solve(normal, xRhs) ?: return null
        val y = solve(normal, yRhs) ?: return null
        return Affine(x, y)
    }

    private fun solve(source: Array<DoubleArray>, rhsSource: DoubleArray): DoubleArray? {
        val matrix = Array(3) { row -> DoubleArray(4) { column -> if (column < 3) source[row][column] else rhsSource[row] } }
        for (column in 0..2) {
            val pivot = (column..2).maxByOrNull { row -> kotlin.math.abs(matrix[row][column]) } ?: return null
            if (kotlin.math.abs(matrix[pivot][column]) <= 1e-9) return null
            val swap = matrix[column]; matrix[column] = matrix[pivot]; matrix[pivot] = swap
            val divisor = matrix[column][column]
            for (index in column..3) matrix[column][index] /= divisor
            for (row in 0..2) if (row != column) {
                val factor = matrix[row][column]
                for (index in column..3) matrix[row][index] -= factor * matrix[column][index]
            }
        }
        return DoubleArray(3) { matrix[it][3] }
    }

    private fun residual(link: P23FeatureLink, model: Affine): Double {
        val predictedX = model.x[0] + model.x[1] * link.fromXPx + model.x[2] * link.fromYPx
        val predictedY = model.y[0] + model.y[1] * link.fromXPx + model.y[2] * link.fromYPx
        return hypot((link.toXPx - link.fromXPx) - predictedX, (link.toYPx - link.fromYPx) - predictedY)
    }

    private fun fit(samples: List<P23MotionSample>, xAxis: Boolean): P23AxisFit? {
        val origin = samples.minOf { it.presentationTimeUs }
        val times = samples.map { (it.presentationTimeUs - origin) / 1_000_000.0 }
        val values = samples.map { if (xAxis) it.centerXPx else it.centerYPx }
        val weights = samples.map { 1.0 / max(1.0, it.localizationRadiusPx * it.localizationRadiusPx) }
        val weightSum = weights.sum()
        val meanTime = times.indices.sumOf { weights[it] * times[it] } / weightSum
        val meanValue = values.indices.sumOf { weights[it] * values[it] } / weightSum
        val denominator = times.indices.sumOf { weights[it] * (times[it] - meanTime) * (times[it] - meanTime) }
        if (denominator <= 1e-12) return null
        val slope = times.indices.sumOf { weights[it] * (times[it] - meanTime) * (values[it] - meanValue) } / denominator
        val intercept = meanValue - slope * meanTime
        val variance = times.indices.sumOf { weights[it] * (values[it] - intercept - slope * times[it]) * (values[it] - intercept - slope * times[it]) } / max(1.0, samples.size - 2.0)
        val sigma = sqrt(max(1e-12, variance / denominator))
        return P23AxisFit(slope, slope - 1.96 * sigma, slope + 1.96 * sigma)
    }

    private fun displacement(samples: List<P23MotionSample>): Double = samples.zipWithNext().sumOf { (a, b) -> hypot(b.centerXPx - a.centerXPx, b.centerYPx - a.centerYPx) }
    private fun score(track: P23DominantMotionTrack): Double = track.samples.sumOf { it.supportingFeatureCount.toDouble() } * max(1.0, displacement(track.samples))
    private fun median(values: List<Double>): Double = values.sorted().let { sorted -> sorted[sorted.size / 2] }
    private fun refusal(reason: String) = P23DominantMotionResult(null, null, null, null, listOf(reason, "P23_DOMINANT_MOTION_REGION_WITHHELD"))

    private data class MutableTrack(
        val id: String,
        val samples: MutableList<P23MotionSample> = mutableListOf(),
        var ambiguous: Boolean = false,
        var lastObservedVelocityXPxPerSecond: Double? = null,
        var lastObservedVelocityYPxPerSecond: Double? = null,
    )
    private data class LinkResidual(val link: P23FeatureLink, val residualX: Double, val residualY: Double) {
        val residualPx: Double get() = hypot(residualX, residualY)
    }
    private data class Affine(val x: DoubleArray, val y: DoubleArray)
    private data class Region(val timeUs: Long, val links: List<LinkResidual>) {
        val fromTimeUs: Long get() = links.first().link.fromPresentationTimeUs
        val centerX: Double get() = links.map { it.link.toXPx }.average()
        val centerY: Double get() = links.map { it.link.toYPx }.average()
        val meanRawDeltaX: Double get() = links.map { it.link.toXPx - it.link.fromXPx }.average()
        val meanRawDeltaY: Double get() = links.map { it.link.toYPx - it.link.fromYPx }.average()
        val radiusPx: Double get() {
            val extent = links.maxOf { hypot(it.link.toXPx - centerX, it.link.toYPx - centerY) }
            return max(2.0, extent / sqrt(links.size.toDouble()) + links.map { it.link.localizationRadiusPx }.average())
        }
    }
}
