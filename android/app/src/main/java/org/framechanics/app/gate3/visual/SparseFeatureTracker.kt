package org.framechanics.app.gate3.visual

import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.FeatureObservation
import org.framechanics.app.gate3.contract.Gate3AnalysisConfiguration
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.MotionSourceRole
import org.framechanics.app.gate3.contract.Tracklet
import org.framechanics.app.gate3.contract.TrackletTerminationReason
import org.framechanics.app.gate3.contract.VisibilityState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class GrayFrame(
    val width: Int,
    val height: Int,
    val pixels: ByteArray,
) {
    init {
        require(width > 0 && height > 0)
        require(pixels.size == width * height)
    }

    fun value(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 0xff

    fun downsample(maximumWidth: Int, maximumHeight: Int): GrayFrame {
        val scale = min(1.0, min(maximumWidth.toDouble() / width, maximumHeight.toDouble() / height))
        if (scale >= 1.0) return this
        val targetWidth = max(1, (width * scale).roundToInt())
        val targetHeight = max(1, (height * scale).roundToInt())
        val output = ByteArray(targetWidth * targetHeight)
        for (y in 0 until targetHeight) {
            val sourceY = min(height - 1, ((y + 0.5) / scale).toInt())
            for (x in 0 until targetWidth) {
                val sourceX = min(width - 1, ((x + 0.5) / scale).toInt())
                output[y * targetWidth + x] = pixels[sourceY * width + sourceX]
            }
        }
        return GrayFrame(targetWidth, targetHeight, output)
    }

    fun half(): GrayFrame {
        if (width < 2 || height < 2) return this
        val outWidth = max(1, width / 2)
        val outHeight = max(1, height / 2)
        val output = ByteArray(outWidth * outHeight)
        for (y in 0 until outHeight) {
            for (x in 0 until outWidth) {
                val sx = x * 2
                val sy = y * 2
                val sum = value(sx, sy) + value(min(sx + 1, width - 1), sy) +
                    value(sx, min(sy + 1, height - 1)) + value(min(sx + 1, width - 1), min(sy + 1, height - 1))
                output[y * outWidth + x] = (sum / 4).toByte()
            }
        }
        return GrayFrame(outWidth, outHeight, output)
    }
}

data class TrackingFrameInput(
    val observation: DecodedFrameObservation,
    val gray: GrayFrame,
)

data class FeatureLink(
    val trackletId: String,
    val fromFeatureObservationId: String,
    val toFeatureObservationId: String,
    val fromDecodedFrameId: String,
    val toDecodedFrameId: String,
    val fromPresentationTimeUs: Long,
    val toPresentationTimeUs: Long,
    val fromXPx: Double,
    val fromYPx: Double,
    val toXPx: Double,
    val toYPx: Double,
    val patchResidual: Double,
    val reverseErrorPx: Double,
)

data class SparseTrackingOutput(
    val featureObservations: List<FeatureObservation>,
    val tracklets: List<Tracklet>,
    val links: List<FeatureLink>,
    val maximumEstimatedScratchBytes: Long,
)

class SparseFeatureTracker(private val configuration: Gate3AnalysisConfiguration) {
    private data class PointCandidate(
        val x: Int,
        val y: Int,
        val score: Double,
        val orientation: Double,
    )

    private data class ActiveTrack(
        val id: String,
        var x: Int,
        var y: Int,
        var priorDx: Int = 0,
        var priorDy: Int = 0,
        val observations: MutableList<FeatureObservation> = mutableListOf(),
        val velocitiesX: MutableList<Double> = mutableListOf(),
        val velocitiesY: MutableList<Double> = mutableListOf(),
        val qualities: MutableList<Double> = mutableListOf(),
    )

    private data class Match(
        val x: Int,
        val y: Int,
        val residual: Double,
        val reverseError: Double,
    )

    inner class StreamingSession internal constructor() {
        private val observations = mutableListOf<FeatureObservation>()
        private val links = mutableListOf<FeatureLink>()
        private val completed = mutableListOf<Pair<ActiveTrack, TrackletTerminationReason>>()
        private val active = linkedMapOf<String, ActiveTrack>()
        private var previous: TrackingFrameInput? = null
        private var previousPyramid: List<GrayFrame>? = null
        private var nextTracklet = 0L
        private var maximumScratch = 0L
        private var finished = false

        fun accept(rawInput: TrackingFrameInput) {
            check(!finished) { "Sparse tracking session is already finished" }
            val analysis = rawInput.gray.downsample(
                configuration.maximumAnalysisWidthPx,
                configuration.maximumAnalysisHeightPx,
            )
            val input = rawInput.copy(gray = analysis)
            val pyramid = buildPyramid(analysis)
            maximumScratch = max(maximumScratch, pyramid.sumOf { it.pixels.size.toLong() } * 2L)
            val priorInput = previous
            val priorPyramid = previousPyramid
            if (priorInput != null && priorPyramid != null) {
                val frameGap = input.observation.decoderSequenceIndex - priorInput.observation.decoderSequenceIndex
                if (frameGap > 1L) {
                    active.values.forEach { completed += it to TrackletTerminationReason.FRAME_GAP }
                    active.clear()
                } else {
                    val iterator = active.entries.iterator()
                    while (iterator.hasNext()) {
                        val track = iterator.next().value
                        val match = matchBidirectional(priorPyramid, pyramid, track)
                        if (match == null) {
                            completed += track to terminationFor(track.x, track.y, analysis)
                            iterator.remove()
                            continue
                        }
                        val priorObservation = track.observations.last()
                        val dtSeconds = (input.observation.decoderPresentationTimeUs - priorObservation.presentationTimeUs) / 1_000_000.0
                        if (dtSeconds <= 0.0) {
                            completed += track to TrackletTerminationReason.FRAME_GAP
                            iterator.remove()
                            continue
                        }
                        val dx = match.x - track.x
                        val dy = match.y - track.y
                        val candidate = trackability(analysis, match.x, match.y)
                        val quality = qualityScore(candidate.score, match.residual, match.reverseError)
                        val current = featureObservation(
                            track = track,
                            input = input,
                            x = match.x,
                            y = match.y,
                            point = candidate,
                            patchResidual = match.residual,
                            reverseError = match.reverseError,
                            quality = quality,
                        )
                        track.observations += current
                        track.velocitiesX += dx / dtSeconds
                        track.velocitiesY += dy / dtSeconds
                        track.qualities += quality
                        track.priorDx = dx
                        track.priorDy = dy
                        track.x = match.x
                        track.y = match.y
                        observations += current
                        links += FeatureLink(
                            track.id,
                            priorObservation.featureObservationId,
                            current.featureObservationId,
                            priorObservation.decodedFrameId,
                            current.decodedFrameId,
                            priorObservation.presentationTimeUs,
                            current.presentationTimeUs,
                            priorObservation.xPx,
                            priorObservation.yPx,
                            current.xPx,
                            current.yPx,
                            match.residual,
                            match.reverseError,
                        )
                    }
                }
            }

            val remaining = configuration.maximumFeatureCount - active.size
            if (remaining > 0) {
                val exclusion = active.values.map { it.x to it.y }
                detectFeatures(pyramid, remaining, exclusion).forEach { point ->
                    val id = "tracklet_${nextTracklet++}"
                    val track = ActiveTrack(id, point.x, point.y)
                    val quality = qualityScore(point.score, null, null)
                    val observation = featureObservation(track, input, point.x, point.y, point, null, null, quality)
                    track.observations += observation
                    track.qualities += quality
                    active[id] = track
                    observations += observation
                }
            }
            previous = input
            previousPyramid = pyramid
        }

        fun finish(): SparseTrackingOutput {
            check(!finished) { "Sparse tracking session is already finished" }
            finished = true
            active.values.forEach { completed += it to TrackletTerminationReason.ACTIVE_AT_RECORDING_END }
            active.clear()
            previous = null
            previousPyramid = null
            return SparseTrackingOutput(
                featureObservations = observations.toList(),
                tracklets = completed.map { (track, reason) -> toTracklet(track, reason) }.sortedBy { it.trackletId },
                links = links.toList(),
                maximumEstimatedScratchBytes = maximumScratch,
            )
        }
    }

    fun newStreamingSession(): StreamingSession = StreamingSession()

    fun track(frames: Sequence<TrackingFrameInput>): SparseTrackingOutput =
        newStreamingSession().also { session -> frames.forEach(session::accept) }.finish()

    private fun buildPyramid(frame: GrayFrame): List<GrayFrame> {
        val levels = mutableListOf(frame)
        while (levels.size < configuration.pyramidLevels) {
            val next = levels.last().half()
            if (next.width == levels.last().width || next.height == levels.last().height) break
            levels += next
        }
        return levels
    }

    private fun detectFeatures(
        pyramid: List<GrayFrame>,
        limit: Int,
        exclusion: List<Pair<Int, Int>>,
    ): List<PointCandidate> {
        val frame = pyramid.first()
        val coarsest = pyramid.last()
        val scale = 1 shl (pyramid.size - 1)
        val radius = configuration.patchRadiusPx
        // Only the source patch must fit at every scale. Search can be one-sided near an image
        // boundary; matching still rejects invalid target patches and requires reverse agreement.
        val minX = max(2, radius * scale)
        val minY = max(2, radius * scale)
        val maxXExclusive = min(frame.width - max(radius, 2), (coarsest.width - radius) * scale)
        val maxYExclusive = min(frame.height - max(radius, 2), (coarsest.height - radius) * scale)
        if (maxXExclusive <= minX || maxYExclusive <= minY) return emptyList()
        val candidates = mutableListOf<PointCandidate>()
        var maximum = 0.0
        for (y in minY until maxYExclusive step 2) {
            for (x in minX until maxXExclusive step 2) {
                val point = trackability(frame, x, y)
                maximum = max(maximum, point.score)
                candidates += point
            }
        }
        if (maximum <= 0.0) return emptyList()
        val threshold = maximum * 0.02
        val eligible = candidates.asSequence().filter { it.score >= threshold }
            .sortedWith(compareByDescending<PointCandidate> { it.score }.thenBy { it.y }.thenBy { it.x })
            .toList()
        val selected = mutableListOf<PointCandidate>()
        fun isSeparated(candidate: PointCandidate): Boolean =
            (exclusion.asSequence() + selected.asSequence().map { it.x to it.y })
                .all { (x, y) -> hypot((candidate.x - x).toDouble(), (candidate.y - y).toDouble()) >= 6.0 }

        // A global score-only budget can be exhausted by one highly textured distractor. Admit
        // only already-trackable candidates here; the coarse-grid pass diversifies where those
        // observations originate without assigning body/background semantics or inventing points.
        val cellCounts = IntArray(FEATURE_GRID_COLUMNS * FEATURE_GRID_ROWS)
        val perCellQuota = max(1, limit / cellCounts.size)
        eligible.forEach { candidate ->
            if (selected.size >= limit) return@forEach
            val column = (candidate.x * FEATURE_GRID_COLUMNS / frame.width).coerceIn(0, FEATURE_GRID_COLUMNS - 1)
            val row = (candidate.y * FEATURE_GRID_ROWS / frame.height).coerceIn(0, FEATURE_GRID_ROWS - 1)
            val cell = row * FEATURE_GRID_COLUMNS + column
            if (cellCounts[cell] < perCellQuota && isSeparated(candidate)) {
                selected += candidate
                cellCounts[cell] += 1
            }
        }
        // Sparse/empty cells must not strand capacity. Preserve the former deterministic global
        // ranking as the fill policy after the balanced first pass.
        eligible.forEach { candidate ->
            if (selected.size >= limit) return@forEach
            if (candidate !in selected && isSeparated(candidate)) selected += candidate
        }
        return selected
    }

    private fun trackability(frame: GrayFrame, x: Int, y: Int): PointCandidate {
        if (x < 2 || y < 2 || x >= frame.width - 2 || y >= frame.height - 2) {
            return PointCandidate(x, y, 0.0, 0.0)
        }
        var xx = 0.0
        var yy = 0.0
        var xy = 0.0
        for (oy in -1..1) for (ox in -1..1) {
            val gx = (frame.value(x + ox + 1, y + oy) - frame.value(x + ox - 1, y + oy)) / 2.0
            val gy = (frame.value(x + ox, y + oy + 1) - frame.value(x + ox, y + oy - 1)) / 2.0
            xx += gx * gx
            yy += gy * gy
            xy += gx * gy
        }
        val trace = xx + yy
        val discriminant = sqrt(max(0.0, (xx - yy) * (xx - yy) + 4.0 * xy * xy))
        val minimumEigenvalue = max(0.0, (trace - discriminant) / 2.0)
        val normalized = minimumEigenvalue / (minimumEigenvalue + 2_000.0)
        return PointCandidate(x, y, normalized, 0.5 * atan2(2.0 * xy, xx - yy))
    }

    private fun matchBidirectional(
        previous: List<GrayFrame>,
        current: List<GrayFrame>,
        track: ActiveTrack,
    ): Match? {
        val pyramidForward = pyramidalMatch(previous, current, track.x, track.y, track.priorDx, track.priorDy)
        val fineForward = fineMatch(
            previous.first(),
            current.first(),
            track.x,
            track.y,
            track.x + track.priorDx,
            track.y + track.priorDy,
            configuration.searchRadiusPerLevelPx * 2,
        )
        val forward = listOfNotNull(pyramidForward, fineForward)
            .minWithOrNull(compareBy<Triple<Int, Int, Double>> { it.third }.thenBy { it.second }.thenBy { it.first })
            ?: return null
        val forwardDx = forward.first - track.x
        val forwardDy = forward.second - track.y
        val pyramidReverse = pyramidalMatch(current, previous, forward.first, forward.second, -forwardDx, -forwardDy)
        val fineReverse = fineMatch(
            current.first(),
            previous.first(),
            forward.first,
            forward.second,
            track.x,
            track.y,
            configuration.searchRadiusPerLevelPx,
        )
        val reverse = listOfNotNull(pyramidReverse, fineReverse)
            .minWithOrNull(compareBy<Triple<Int, Int, Double>> { it.third }.thenBy { it.second }.thenBy { it.first })
            ?: return null
        val reverseError = hypot((reverse.first - track.x).toDouble(), (reverse.second - track.y).toDouble())
        if (forward.third > MAX_NORMALIZED_PATCH_RESIDUAL || reverseError > MAX_REVERSE_ERROR_PX) return null
        return Match(forward.first, forward.second, forward.third, reverseError)
    }

    private fun fineMatch(
        from: GrayFrame,
        to: GrayFrame,
        sourceX: Int,
        sourceY: Int,
        targetCenterX: Int,
        targetCenterY: Int,
        radius: Int,
    ): Triple<Int, Int, Double>? {
        var best: Triple<Int, Int, Double>? = null
        for (dy in -radius..radius) for (dx in -radius..radius) {
            val targetX = targetCenterX + dx
            val targetY = targetCenterY + dy
            val residual = patchResidual(from, to, sourceX, sourceY, targetX, targetY) ?: continue
            val current = best
            if (current == null || residual < current.third ||
                (residual == current.third && (targetY < current.second ||
                    (targetY == current.second && targetX < current.first)))
            ) {
                best = Triple(targetX, targetY, residual)
            }
        }
        return best
    }

    private fun pyramidalMatch(
        from: List<GrayFrame>,
        to: List<GrayFrame>,
        sourceX: Int,
        sourceY: Int,
        predictedDx: Int,
        predictedDy: Int,
    ): Triple<Int, Int, Double>? {
        val levels = min(from.size, to.size)
        var targetX = 0
        var targetY = 0
        var residual = Double.POSITIVE_INFINITY
        for (level in levels - 1 downTo 0) {
            val scale = 1 shl level
            val sx = sourceX / scale
            val sy = sourceY / scale
            if (level == levels - 1) {
                targetX = sx + predictedDx / scale
                targetY = sy + predictedDy / scale
            } else {
                targetX *= 2
                targetY *= 2
            }
            var bestX = targetX
            var bestY = targetY
            var best = Double.POSITIVE_INFINITY
            for (dy in -configuration.searchRadiusPerLevelPx..configuration.searchRadiusPerLevelPx) {
                for (dx in -configuration.searchRadiusPerLevelPx..configuration.searchRadiusPerLevelPx) {
                    val tx = targetX + dx
                    val ty = targetY + dy
                    val score = patchResidual(from[level], to[level], sx, sy, tx, ty) ?: continue
                    if (score < best || (score == best && (ty < bestY || (ty == bestY && tx < bestX)))) {
                        best = score
                        bestX = tx
                        bestY = ty
                    }
                }
            }
            if (!best.isFinite()) return null
            targetX = bestX
            targetY = bestY
            residual = best
        }
        return Triple(targetX, targetY, residual)
    }

    internal fun patchResidual(
        first: GrayFrame,
        second: GrayFrame,
        firstX: Int,
        firstY: Int,
        secondX: Int,
        secondY: Int,
    ): Double? {
        val r = configuration.patchRadiusPx
        if (firstX - r < 0 || firstY - r < 0 || firstX + r >= first.width || firstY + r >= first.height ||
            secondX - r < 0 || secondY - r < 0 || secondX + r >= second.width || secondY + r >= second.height
        ) return null
        val count = (2 * r + 1) * (2 * r + 1)
        var differenceSum = 0L
        var squaredDifferenceSum = 0L
        for (dy in -r..r) for (dx in -r..r) {
            val difference = first.value(firstX + dx, firstY + dy) -
                second.value(secondX + dx, secondY + dy)
            differenceSum += difference
            squaredDifferenceSum += difference.toLong() * difference
        }
        // Centering two patches is equivalent to centering their per-pixel difference.
        // Keep the numerator exact so uniform exposure offsets have exactly zero energy.
        val numerator = count.toLong() * squaredDifferenceSum - differenceSum * differenceSum
        return numerator.toDouble() / (count.toDouble() * count * 255.0 * 255.0)
    }

    private fun featureObservation(
        track: ActiveTrack,
        input: TrackingFrameInput,
        x: Int,
        y: Int,
        point: PointCandidate,
        patchResidual: Double?,
        reverseError: Double?,
        quality: Double,
    ): FeatureObservation {
        val flags = buildList {
            if (point.score < 0.15) add("LOW_TRACKABILITY")
            if (patchResidual != null && patchResidual > 0.06) add("HIGH_PATCH_RESIDUAL")
            if (reverseError != null && reverseError > 0.75) add("FORWARD_REVERSE_DISAGREEMENT")
            if (x <= configuration.patchRadiusPx + 1 || y <= configuration.patchRadiusPx + 1 ||
                x >= input.gray.width - configuration.patchRadiusPx - 2 ||
                y >= input.gray.height - configuration.patchRadiusPx - 2
            ) add("NEAR_IMAGE_BOUNDARY")
        }
        val uncertaintyRadius = max(0.5, 0.5 + (reverseError ?: 0.0) + sqrt(patchResidual ?: 0.0) * 4.0)
        return FeatureObservation(
            featureObservationId = "${track.id}_observation_${track.observations.size}",
            trackletId = track.id,
            decodedFrameId = input.observation.decodedFrameId,
            gate2SampleIds = input.observation.gate2SampleIds,
            presentationTimeUs = input.observation.decoderPresentationTimeUs,
            xPx = x.toDouble(),
            yPx = y.toDouble(),
            coordinateFrameId = "image:${input.observation.decodedFrameId}:analysis_raster",
            localizationIntervalRadiusPx = uncertaintyRadius,
            localizationUncertaintySemantics = "PROVISIONAL_UNCALIBRATED_PIXEL_INTERVAL_NOT_STANDARD_DEVIATION",
            trackabilityScore = point.score,
            patchResidual = patchResidual,
            reverseErrorPx = reverseError,
            scaleEvidencePx = (configuration.patchRadiusPx * 2 + 1).toDouble(),
            orientationEvidenceRad = point.orientation,
            appearanceEvidenceHash = patchHash(input.gray, x, y),
            qualityFlags = flags + if (quality < 0.25) listOf("OBSERVATION_QUALITY_LOW") else emptyList(),
        )
    }

    private fun patchHash(frame: GrayFrame, x: Int, y: Int): String? {
        val r = configuration.patchRadiusPx
        if (x - r < 0 || y - r < 0 || x + r >= frame.width || y + r >= frame.height) return null
        var hash = -3750763034362895579L
        for (dy in -r..r) for (dx in -r..r) {
            hash = (hash xor frame.value(x + dx, y + dy).toLong()) * 1099511628211L
        }
        return java.lang.Long.toUnsignedString(hash, 16).lowercase(Locale.ROOT)
    }

    private fun qualityScore(trackability: Double, residual: Double?, reverseError: Double?): Double {
        val residualFactor = if (residual == null) 1.0 else (1.0 - residual / MAX_NORMALIZED_PATCH_RESIDUAL).coerceIn(0.0, 1.0)
        val reverseFactor = if (reverseError == null) 1.0 else (1.0 - reverseError / MAX_REVERSE_ERROR_PX).coerceIn(0.0, 1.0)
        return (trackability * residualFactor * reverseFactor).coerceIn(0.0, 1.0)
    }

    private fun toTracklet(track: ActiveTrack, reason: TrackletTerminationReason): Tracklet {
        val enough = track.observations.size >= configuration.minimumTrackLength
        val roleScores = if (enough) {
            mapOf(
                MotionSourceRole.ANONYMOUS_BODY_CANDIDATE to 0.5,
                MotionSourceRole.NUISANCE_MOTION to 0.5,
                MotionSourceRole.UNRESOLVED_MOVING_REGION to 1.0,
            )
        } else {
            mapOf(
                MotionSourceRole.TRANSIENT_ARTIFACT to 1.0,
                MotionSourceRole.UNRESOLVED_MOVING_REGION to 0.5,
            )
        }
        return Tracklet(
            trackletId = track.id,
            orderedFeatureObservationIds = track.observations.map { it.featureObservationId },
            firstPresentationTimeUs = track.observations.first().presentationTimeUs,
            lastPresentationTimeUs = track.observations.last().presentationTimeUs,
            observedFrameCount = track.observations.size,
            medianVelocityXPxPerSecond = medianOrNull(track.velocitiesX),
            medianVelocityYPxPerSecond = medianOrNull(track.velocitiesY),
            trackletQualityScore = track.qualities.average().takeIf { it.isFinite() } ?: 0.0,
            trackletQualitySemantics = "RELATIVE_QUALITY_UNCALIBRATED",
            visibilityState = if (reason == TrackletTerminationReason.ACTIVE_AT_RECORDING_END) {
                VisibilityState.VISIBLE
            } else {
                VisibilityState.LOST
            },
            terminationReason = reason,
            sourceRoleScores = roleScores,
            weightSemantics = Gate3WeightSemantics.RELATIVE_SCORE,
        )
    }

    private fun terminationFor(x: Int, y: Int, frame: GrayFrame): TrackletTerminationReason =
        if (x < configuration.patchRadiusPx || y < configuration.patchRadiusPx ||
            x >= frame.width - configuration.patchRadiusPx || y >= frame.height - configuration.patchRadiusPx
        ) TrackletTerminationReason.OUT_OF_FRAME else TrackletTerminationReason.PATCH_MATCH_FAILED

    private fun medianOrNull(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2.0
    }

    companion object {
        private const val FEATURE_GRID_COLUMNS = 4
        private const val FEATURE_GRID_ROWS = 3
        private const val MAX_NORMALIZED_PATCH_RESIDUAL = 0.12
        private const val MAX_REVERSE_ERROR_PX = 1.5
    }
}

fun blurScore(frame: GrayFrame): Double {
    if (frame.width < 3 || frame.height < 3) return 0.0
    var sum = 0.0
    var count = 0
    for (y in 1 until frame.height - 1 step 2) for (x in 1 until frame.width - 1 step 2) {
        val laplacian = 4 * frame.value(x, y) - frame.value(x - 1, y) - frame.value(x + 1, y) -
            frame.value(x, y - 1) - frame.value(x, y + 1)
        sum += abs(laplacian).toDouble()
        count += 1
    }
    return if (count == 0) 0.0 else (sum / count / 255.0).coerceIn(0.0, 1.0)
}
