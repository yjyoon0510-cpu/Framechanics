package org.framechanics.app.p12

import org.framechanics.app.gate3.visual.GrayFrame
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A connected region of observed inter-frame luma change. It is evidence for a body candidate,
 * not proof that a physical body or a contact exists.
 */
data class P12MotionRegion(
    val presentationTimeUs: Long,
    val centerXPx: Double,
    val centerYPx: Double,
    val leftPx: Int,
    val topPx: Int,
    val rightPx: Int,
    val bottomPx: Int,
    val activePixelCount: Int,
    val appearanceLumaCode: Double? = null,
) {
    val widthPx: Int get() = rightPx - leftPx + 1
    val heightPx: Int get() = bottomPx - topPx + 1
    val localizationRadiusPx: Double get() = max(0.75, hypot(widthPx.toDouble(), heightPx.toDouble()) / sqrt(max(2.0, activePixelCount.toDouble())))
}

data class P12BodySample(
    val presentationTimeUs: Long,
    val centerXPx: Double,
    val centerYPx: Double,
    val widthPx: Int,
    val heightPx: Int,
    val activePixelCount: Int,
    val localizationRadiusPx: Double,
    val appearanceLumaCode: Double? = null,
)

enum class P12BodyIdentityStatus { CONTINUOUS, AMBIGUOUS_ASSOCIATION, OCCLUDED_OR_LOST }

data class P12BodyTrack(
    val bodyId: String,
    val samples: List<P12BodySample>,
    val identityStatus: P12BodyIdentityStatus,
    val diagnostics: List<String>,
) {
    val visibleSampleCount: Int get() = samples.size
}

data class P12FrameRegions(
    val presentationTimeUs: Long,
    val regions: List<P12MotionRegion>,
    /** Whole-image change fraction; a rejection diagnostic for global/camera-like motion. */
    val globalChangeFraction: Double,
)

/**
 * Bounded local motion segmentation. Thresholds are deterministic software limits, not
 * calibrated physical criteria; downstream result status remains model-dependent until a real
 * benchmark establishes its operating envelope.
 */
class P12MotionRegionExtractor(
    private val lumaDifferenceThreshold: Int = 20,
    private val minimumRegionPixels: Int = 12,
) {
    init {
        require(lumaDifferenceThreshold in 1..255)
        require(minimumRegionPixels > 0)
    }

    fun regions(previous: GrayFrame, current: GrayFrame, presentationTimeUs: Long): P12FrameRegions {
        require(previous.width == current.width && previous.height == current.height)
        val width = current.width
        val height = current.height
        val active = BooleanArray(width * height)
        for (index in active.indices) active[index] = abs((previous.pixels[index].toInt() and 0xff) - (current.pixels[index].toInt() and 0xff)) >= lumaDifferenceThreshold
        // One-pixel dilation joins the paired boundary bands produced by a small moving opaque body.
        val dilated = active.copyOf()
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            val index = y * width + x
            if (!active[index]) continue
            dilated[index - 1] = true; dilated[index + 1] = true
            dilated[index - width] = true; dilated[index + width] = true
        }
        val visited = BooleanArray(dilated.size)
        val queue = IntArray(dilated.size)
        val regions = mutableListOf<P12MotionRegion>()
        for (start in dilated.indices) {
            if (!dilated[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var left = width; var right = 0; var top = height; var bottom = 0
            var sumX = 0.0; var sumY = 0.0; var sumLuma = 0.0; var count = 0
            while (head < tail) {
                val index = queue[head++]
                val x = index % width; val y = index / width
                left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
                sumX += x; sumY += y; sumLuma += (current.pixels[index].toInt() and 0xff); count += 1
                val neighbors = intArrayOf(index - 1, index + 1, index - width, index + width)
                for (neighbor in neighbors) if (neighbor >= 0 && neighbor < dilated.size && !visited[neighbor] && dilated[neighbor]) {
                    // Prevent wrapped horizontal neighbors across rows.
                    if ((neighbor == index - 1 || neighbor == index + 1) && neighbor / width != y) continue
                    visited[neighbor] = true
                    queue[tail++] = neighbor
                }
            }
            if (count >= minimumRegionPixels) regions += P12MotionRegion(presentationTimeUs, sumX / count, sumY / count, left, top, right, bottom, count, sumLuma / count)
        }
        val globalChangeFraction = active.count { it }.toDouble() / active.size
        return P12FrameRegions(presentationTimeUs, regions.sortedWith(compareBy<P12MotionRegion> { it.centerXPx }.thenBy { it.centerYPx }), globalChangeFraction)
    }
}

/**
 * One-to-one association of region observations. This deliberately leaves merges and near-tied
 * associations ambiguous instead of selecting a convenient pair for mechanics.
 */
class P12BodyTrackAssembler(
    private val maximumGapUs: Long = 150_000L,
    private val maximumNormalizedCenterDistance: Double = 3.5,
    private val appearanceCodeDistanceScale: Double = Double.POSITIVE_INFINITY,
    private val markOccludedAfterUs: Long = maximumGapUs / 2,
) {
    private data class WorkingTrack(
        val id: String,
        val samples: MutableList<P12BodySample> = mutableListOf(),
        var status: P12BodyIdentityStatus = P12BodyIdentityStatus.CONTINUOUS,
        val diagnostics: MutableList<String> = mutableListOf(),
    )

    fun assemble(frames: List<P12FrameRegions>, idPrefix: String): List<P12BodyTrack> {
        val tracks = mutableListOf<WorkingTrack>()
        var nextId = 0
        frames.sortedBy { it.presentationTimeUs }.forEach { frame ->
            val open = tracks.filter { it.samples.isNotEmpty() && frame.presentationTimeUs - it.samples.last().presentationTimeUs <= maximumGapUs }
            data class Proposal(val track: WorkingTrack, val regionIndex: Int, val normalizedResidual: Double, val score: Double)
            // A last-position gate swaps fast crossing trajectories. Predict only from the
            // track's preceding PTS-indexed observations. This is association support, not
            // interpolation: the retained sample remains the current observed region center.
            val proposals = open.flatMap { track ->
                val predicted = predict(track, frame.presentationTimeUs)
                frame.regions.mapIndexedNotNull { index, region ->
                    val last = track.samples.last()
                    val scale = max(8.0, max(last.widthPx, last.heightPx).toDouble()) +
                        last.localizationRadiusPx + region.localizationRadiusPx
                    val residual = hypot(region.centerXPx - predicted.first, region.centerYPx - predicted.second) / scale
                    val learnedAppearance = track.samples.takeLast(5).mapNotNull { it.appearanceLumaCode }.average().takeIf { !it.isNaN() }
                    val appearanceCost = if (learnedAppearance != null && region.appearanceLumaCode != null)
                        abs(region.appearanceLumaCode - learnedAppearance) / appearanceCodeDistanceScale else 0.0
                    Proposal(track, index, residual, residual + appearanceCost).takeIf { it.normalizedResidual <= maximumNormalizedCenterDistance }
                }
            }.sortedWith(compareBy<Proposal> { it.score }.thenBy { it.track.id }.thenBy { it.regionIndex })
            val assignedTracks = mutableSetOf<String>()
            val assignedRegions = mutableSetOf<Int>()
            proposals.forEach { proposal ->
                if (proposal.track.id in assignedTracks || proposal.regionIndex in assignedRegions) return@forEach
                val alternativesForTrack = proposals.filter { it.track == proposal.track && it.regionIndex !in assignedRegions }
                val alternativesForRegion = proposals.filter { it.regionIndex == proposal.regionIndex && it.track.id !in assignedTracks }
                if ((alternativesForTrack.getOrNull(1)?.score ?: Double.POSITIVE_INFINITY) <= proposal.score * 1.15 ||
                    (alternativesForRegion.getOrNull(1)?.score ?: Double.POSITIVE_INFINITY) <= proposal.score * 1.15
                ) {
                    proposal.track.status = P12BodyIdentityStatus.AMBIGUOUS_ASSOCIATION
                    proposal.track.diagnostics += "P12_PTS_PREDICTED_REGION_ASSOCIATION_NEAR_TIE"
                }
                assignedTracks += proposal.track.id
                assignedRegions += proposal.regionIndex
                val region = frame.regions[proposal.regionIndex]
                proposal.track.samples += P12BodySample(region.presentationTimeUs, region.centerXPx, region.centerYPx, region.widthPx, region.heightPx, region.activePixelCount, region.localizationRadiusPx, region.appearanceLumaCode)
            }
            frame.regions.indices.filter { it !in assignedRegions }.forEach { index ->
                val region = frame.regions[index]
                WorkingTrack("${idPrefix}_body_${nextId++}").also { track ->
                    track.samples += P12BodySample(region.presentationTimeUs, region.centerXPx, region.centerYPx, region.widthPx, region.heightPx, region.activePixelCount, region.localizationRadiusPx, region.appearanceLumaCode)
                    tracks += track
                }
            }
            open.filter { it.id !in assignedTracks && frame.presentationTimeUs - it.samples.last().presentationTimeUs > markOccludedAfterUs }.forEach {
                if (it.status == P12BodyIdentityStatus.CONTINUOUS) it.status = P12BodyIdentityStatus.OCCLUDED_OR_LOST
                it.diagnostics += "MOTION_REGION_EVIDENCE_GAP"
            }
        }
        return tracks.map { P12BodyTrack(it.id, it.samples.toList(), it.status, it.diagnostics.distinct()) }
            .filter { it.samples.size >= 3 }
            .sortedBy { it.bodyId }
    }

    private fun predict(track: WorkingTrack, timeUs: Long): Pair<Double, Double> {
        val last = track.samples.last()
        val previous = track.samples.dropLast(1).lastOrNull() ?: return last.centerXPx to last.centerYPx
        val observedDt = (last.presentationTimeUs - previous.presentationTimeUs) / 1_000_000.0
        val extrapolationDt = (timeUs - last.presentationTimeUs) / 1_000_000.0
        if (observedDt <= 0.0 || extrapolationDt < 0.0) return last.centerXPx to last.centerYPx
        return (
            last.centerXPx + (last.centerXPx - previous.centerXPx) * extrapolationDt / observedDt
        ) to (
            last.centerYPx + (last.centerYPx - previous.centerYPx) * extrapolationDt / observedDt
        )
    }
}

/**
 * Converts paired, co-moving inter-frame change boundaries into an anonymous body hypothesis.
 * A moving opaque region commonly produces two disconnected change bands (where it leaves and
 * enters the frame).  They are not independent bodies.  Pairing requires a stable separation
 * at common decoder PTS values and a continuous shared observation sequence; unpaired regions
 * remain explicit ambiguous alternatives rather than being discarded.
 */
class P12CoherentBoundaryBodyAssembler(
    private val maximumGapUs: Long = 150_000L,
    private val minimumSharedSamples: Int = 3,
) {
    data class Assembly(
        val bodies: List<P12BodyTrack>,
        val unpairedEvidence: List<P12BodyTrack>,
    )

    fun assemble(regions: List<P12BodyTrack>, idPrefix: String): Assembly {
        data class Pairing(val first: P12BodyTrack, val second: P12BodyTrack, val samples: List<Pair<P12BodySample, P12BodySample>>, val variation: Double)
        val pairings = regions.indices.flatMap { firstIndex ->
            ((firstIndex + 1) until regions.size).mapNotNull { secondIndex ->
                val first = regions[firstIndex]
                val second = regions[secondIndex]
                val byTime = second.samples.associateBy { it.presentationTimeUs }
                val shared = first.samples.mapNotNull { sample -> byTime[sample.presentationTimeUs]?.let { sample to it } }
                    .sortedBy { it.first.presentationTimeUs }
                if (shared.size < minimumSharedSamples || !continuous(shared.map { it.first.presentationTimeUs })) return@mapNotNull null
                val dx = shared.map { it.second.centerXPx - it.first.centerXPx }
                val dy = shared.map { it.second.centerYPx - it.first.centerYPx }
                val meanDx = dx.average()
                val meanDy = dy.average()
                val separation = hypot(meanDx, meanDy)
                val observedExtent = shared.map { max(max(it.first.widthPx, it.first.heightPx), max(it.second.widthPx, it.second.heightPx)).toDouble() }.average()
                if (separation < 1.0 || separation > observedExtent * MAXIMUM_BOUNDARY_SEPARATION_TO_EXTENT) return@mapNotNull null
                val variation = sqrt(shared.indices.sumOf { index ->
                    val x = dx[index] - meanDx
                    val y = dy[index] - meanDy
                    x * x + y * y
                } / shared.size)
                if (variation > max(1.0, separation * MAXIMUM_RELATIVE_SEPARATION_VARIATION)) return@mapNotNull null
                Pairing(first, second, shared, variation)
            }
        }.sortedWith(compareByDescending<Pairing> { it.samples.size }.thenBy { it.variation }.thenBy { it.first.bodyId }.thenBy { it.second.bodyId })

        val used = mutableSetOf<String>()
        val bodies = pairings.mapIndexedNotNull { index, pairing ->
            if (pairing.first.bodyId in used || pairing.second.bodyId in used) return@mapIndexedNotNull null
            used += pairing.first.bodyId
            used += pairing.second.bodyId
            val samples = pairing.samples.map { (first, second) ->
                P12BodySample(
                    presentationTimeUs = first.presentationTimeUs,
                    centerXPx = (first.centerXPx + second.centerXPx) / 2.0,
                    centerYPx = (first.centerYPx + second.centerYPx) / 2.0,
                    widthPx = (abs(first.centerXPx - second.centerXPx) + max(first.widthPx, second.widthPx)).toInt().coerceAtLeast(1),
                    heightPx = (abs(first.centerYPx - second.centerYPx) + max(first.heightPx, second.heightPx)).toInt().coerceAtLeast(1),
                    activePixelCount = first.activePixelCount + second.activePixelCount,
                    localizationRadiusPx = max(first.localizationRadiusPx, second.localizationRadiusPx),
                )
            }
            P12BodyTrack("$idPrefix$index", samples, P12BodyIdentityStatus.CONTINUOUS, listOf("COHERENT_PAIRED_MOTION_BOUNDARIES", "P12_BODY_CENTER_FROM_PAIRED_BOUNDARIES"))
        }
        val unpaired = regions.filter { it.bodyId !in used }.map {
            it.copy(identityStatus = P12BodyIdentityStatus.AMBIGUOUS_ASSOCIATION, diagnostics = (it.diagnostics + "UNPAIRED_MOTION_REGION_EVIDENCE").distinct())
        }
        return Assembly(bodies.sortedBy { it.samples.firstOrNull()?.centerXPx ?: Double.POSITIVE_INFINITY }, unpaired)
    }

    private fun continuous(times: List<Long>): Boolean = times.zipWithNext().all { (first, second) -> second - first <= maximumGapUs }

    private companion object {
        const val MAXIMUM_BOUNDARY_SEPARATION_TO_EXTENT = 1.5
        const val MAXIMUM_RELATIVE_SEPARATION_VARIATION = 0.15
    }
}

data class P12BodyReconstruction(
    val tracks: List<P12BodyTrack>,
    val globalChangeFractions: List<Double>,
    val diagnostics: List<String>,
) {
    /** This is a rejection diagnostic, not a camera-pose estimate. */
    val stationaryCameraSupported: Boolean
        get() = globalChangeFractions.isNotEmpty() && globalChangeFractions.count { it <= MAXIMUM_GLOBAL_CHANGE } * 1.0 / globalChangeFractions.size >= REQUIRED_STABLE_FRAME_FRACTION

    companion object {
        // Deterministic initial software gates. They are explicitly uncalibrated pending P12 real data.
        const val MAXIMUM_GLOBAL_CHANGE = 0.015
        const val REQUIRED_STABLE_FRAME_FRACTION = 0.8
    }
}

