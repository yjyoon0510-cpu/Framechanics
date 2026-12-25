package org.framechanics.app.gate2.association

import org.framechanics.app.gate2.contract.AssociationCandidate
import org.framechanics.app.gate2.contract.AssociationIdentifiability
import org.framechanics.app.gate2.contract.AssociationHypothesisCoverageStatus
import org.framechanics.app.gate2.contract.AssociationStatus
import org.framechanics.app.gate2.contract.CameraMp4Association
import kotlin.math.exp
import kotlin.math.sqrt

data class CameraMp4AssociationInput(
    val cameraSensorTimestampsNanos: LongArray,
    val cameraFrameNumbers: LongArray,
    val videoPresentationTimesUs: LongArray,
    val cameraTotalResultCount: Int = cameraSensorTimestampsNanos.size,
)

class CameraMp4Associator(
    private val maximumOrdinalOffset: Int = 64,
    private val minimumMatchedObservations: Int = 6,
) {
    fun associate(input: CameraMp4AssociationInput): CameraMp4Association {
        val camera = input.cameraSensorTimestampsNanos
        val video = input.videoPresentationTimesUs
        if (
            input.cameraTotalResultCount < 0 ||
            camera.size != input.cameraTotalResultCount ||
            input.cameraFrameNumbers.size != input.cameraTotalResultCount
        ) {
            return unresolved(
                AssociationStatus.INSUFFICIENT_EVIDENCE,
                AssociationIdentifiability.INSUFFICIENT_DATA,
                input.cameraTotalResultCount.coerceAtLeast(0),
                video.size,
                "Every Camera2 total result needs both frame number and sensor timestamp before " +
                    "source ordinals can enter association; results=${input.cameraTotalResultCount}, " +
                    "timestamps=${camera.size}, frame_numbers=${input.cameraFrameNumbers.size}",
            )
        }
        if (camera.size < minimumMatchedObservations || video.size < minimumMatchedObservations) {
            return unresolved(
                AssociationStatus.INSUFFICIENT_EVIDENCE,
                AssociationIdentifiability.INSUFFICIENT_DATA,
                camera.size,
                video.size,
                "At least $minimumMatchedObservations observations per sequence are required",
            )
        }
        val cameraDefect = firstNonIncreasing(camera)
        val videoDefect = firstNonIncreasing(video)
        if (cameraDefect != null || videoDefect != null) {
            return unresolved(
                AssociationStatus.INVALID_INPUT,
                AssociationIdentifiability.INSUFFICIENT_DATA,
                camera.size,
                video.size,
                "Non-increasing timestamps prevent ordinal-cadence association: " +
                    "camera_defect=$cameraDefect, video_defect=$videoDefect",
            )
        }
        val frameGap = firstFrameNumberGap(input.cameraFrameNumbers)
        if (frameGap != null) {
            return unresolved(
                AssociationStatus.INSUFFICIENT_EVIDENCE,
                AssociationIdentifiability.INSUFFICIENT_DATA,
                camera.size,
                video.size,
                "Camera2 frame-number gap $frameGap invalidates the fixed ordinal-offset candidate model",
            )
        }

        val minimumLength = minOf(camera.size, video.size)
        val minimumOverlap = maxOf(minimumMatchedObservations, (minimumLength * MINIMUM_OVERLAP_FRACTION).toInt())
        val possible = mutableListOf<AssociationCandidate>()
        for (offset in -maximumOrdinalOffset..maximumOrdinalOffset) {
            val cameraStart = if (offset < 0) -offset else 0
            val videoStart = if (offset > 0) offset else 0
            val matchCount = minOf(camera.size - cameraStart, video.size - videoStart)
            if (matchCount < minimumOverlap) continue
            val residuals = DoubleArray(matchCount - 1)
            for (index in 1 until matchCount) {
                val cameraIntervalUs = (
                    camera[cameraStart + index] - camera[cameraStart + index - 1]
                    ) / 1_000.0
                val videoIntervalUs = (
                    video[videoStart + index] - video[videoStart + index - 1]
                    ).toDouble()
                residuals[index - 1] = cameraIntervalUs - videoIntervalUs
            }
            val rms = sqrt(residuals.sumOf { it * it } / residuals.size)
            val medianAbs = median(residuals.map { kotlin.math.abs(it) }.toDoubleArray())
            val scale = maxOf(
                1.0,
                medianIntervalsUs(camera),
                medianIntervalsUs(video),
            )
            val score = exp(-rms / scale)
            possible += AssociationCandidate(
                candidateId = "camera_mp4_offset_${if (offset >= 0) "plus" else "minus"}_${kotlin.math.abs(offset)}",
                cameraStartOrdinal = cameraStart,
                videoStartOrdinal = videoStart,
                matchedObservationCount = matchCount,
                ordinalOffset = offset,
                relativeScore = score,
                intervalResidualRmsUs = rms,
                intervalResidualMedianAbsUs = medianAbs,
                unmatchedCameraOrdinals = unmatched(camera.size, cameraStart, matchCount),
                unmatchedVideoOrdinals = unmatched(video.size, videoStart, matchCount),
                evidence = listOf(
                    "Observed relative interval residuals only",
                    "No absolute offset, drift, or encoder buffer identity was measured",
                    "Ordinal offset is a candidate hypothesis, not a correspondence claim",
                ),
            )
        }
        if (possible.isEmpty()) {
            return unresolved(
                AssociationStatus.INSUFFICIENT_EVIDENCE,
                AssociationIdentifiability.INSUFFICIENT_DATA,
                camera.size,
                video.size,
                "No candidate had sufficient overlap",
            )
        }
        val ranked = possible.sortedWith(
            compareByDescending<AssociationCandidate> { it.relativeScore }
                .thenByDescending { it.matchedObservationCount }
                .thenBy { kotlin.math.abs(it.ordinalOffset) },
        )
        val best = ranked.first()
        val medianScale = maxOf(1.0, medianIntervalsUs(camera), medianIntervalsUs(video))
        val normalizedBestResidual = best.intervalResidualRmsUs / medianScale
        if (normalizedBestResidual > MAXIMUM_DEFENSIBLE_NORMALIZED_RMS) {
            return unresolved(
                AssociationStatus.INSUFFICIENT_EVIDENCE,
                AssociationIdentifiability.INSUFFICIENT_DATA,
                camera.size,
                video.size,
                "Best relative-cadence residual is too large: normalized_rms=$normalizedBestResidual",
            )
        }

        val second = ranked.getOrNull(1)
        val distinctive = maxOf(dynamicRangeFraction(camera), dynamicRangeFraction(video)) >=
            MINIMUM_DISTINCTIVE_INTERVAL_RANGE
        val scoreSeparated = second == null ||
            second.relativeScore <= best.relativeScore * MAXIMUM_SECOND_TO_BEST_SCORE_RATIO
        val unique = distinctive && scoreSeparated &&
            normalizedBestResidual <= MAXIMUM_UNIQUE_NORMALIZED_RMS
        val status = if (unique) AssociationStatus.UNIQUE_CANDIDATE else AssociationStatus.ASSOCIATION_AMBIGUOUS
        val identifiability = if (unique) {
            AssociationIdentifiability.WEAKLY_IDENTIFIABLE
        } else {
            AssociationIdentifiability.NOT_IDENTIFIABLE
        }
        val reportingPool = if (unique) ranked else {
            val close = ranked.filter { it.relativeScore >= best.relativeScore * AMBIGUOUS_SCORE_RETENTION_RATIO }
            if (close.size >= 2) close else ranked
        }
        val reported = reportingPool.take(MAXIMUM_RETAINED_CANDIDATES)
        val coverage = if (reportingPool.size > MAXIMUM_RETAINED_CANDIDATES) {
            AssociationHypothesisCoverageStatus.INCOMPLETE_HYPOTHESIS_COVERAGE
        } else AssociationHypothesisCoverageStatus.COMPLETE
        return CameraMp4Association(
            status = status,
            identifiability = identifiability,
            candidates = reported,
            unmatchedCameraOrdinals = definitivelyUnmatched(camera.size, reported, camera = true),
            unmatchedVideoOrdinals = definitivelyUnmatched(video.size, reported, camera = false),
            evidence = listOf(
                "Compared observed adjacent Camera2 sensor-time and MP4 presentation-time intervals",
                "Candidate scores are relative, uncalibrated, and are not probabilities",
                "Similar sample counts and nominal FPS were not used as proof",
                if (distinctive) "Cadence contained distinguishing interval variation" else
                    "Cadence lacked enough distinctive variation for a unique offset",
                if (coverage == AssociationHypothesisCoverageStatus.INCOMPLETE_HYPOTHESIS_COVERAGE)
                    "Association reporting set was resource-limited to $MAXIMUM_RETAINED_CANDIDATES of ${reportingPool.size} defensible alternatives; retained alternatives are not exhaustive"
                else "Association reporting set is complete at ${reportingPool.size} defensible alternatives",
            ),
            missingEvidenceRequirements = STRONGER_EVIDENCE_REQUIREMENTS,
            admissibleCandidateCount = reportingPool.size,
            hypothesisCoverageStatus = coverage,
        )
    }

    private fun unresolved(
        status: AssociationStatus,
        identifiability: AssociationIdentifiability,
        cameraCount: Int,
        videoCount: Int,
        reason: String,
    ) = CameraMp4Association(
        status = status,
        identifiability = identifiability,
        candidates = emptyList(),
        unmatchedCameraOrdinals = (0 until cameraCount).toList(),
        unmatchedVideoOrdinals = (0 until videoCount).toList(),
        evidence = listOf(reason, "No Camera2-to-MP4 mapping was applied"),
            missingEvidenceRequirements = STRONGER_EVIDENCE_REQUIREMENTS,
            admissibleCandidateCount = 0,
            hypothesisCoverageStatus = AssociationHypothesisCoverageStatus.COMPLETE,
        )

    private fun firstNonIncreasing(values: LongArray): Int? {
        for (index in 1 until values.size) if (values[index] <= values[index - 1]) return index
        return null
    }

    private fun firstFrameNumberGap(values: LongArray): String? {
        if (values.isEmpty()) return null
        for (index in 1 until values.size) {
            if (values[index] != values[index - 1] + 1L) {
                return "${values[index - 1]}->${values[index]}"
            }
        }
        return null
    }

    private fun unmatched(size: Int, start: Int, count: Int): List<Int> =
        (0 until size).filter { it < start || it >= start + count }

    private fun definitivelyUnmatched(
        size: Int,
        candidates: List<AssociationCandidate>,
        camera: Boolean,
    ): List<Int> {
        if (candidates.isEmpty()) return (0 until size).toList()
        return (0 until size).filter { ordinal ->
            candidates.all { candidate ->
                ordinal in if (camera) candidate.unmatchedCameraOrdinals else candidate.unmatchedVideoOrdinals
            }
        }
    }

    private fun medianIntervalsUs(values: LongArray): Double {
        if (values.size < 2) return 0.0
        val intervals = DoubleArray(values.size - 1) { index ->
            (values[index + 1] - values[index]).toDouble()
        }
        val unitScale = if (intervals.maxOrNull() ?: 0.0 > NANOSECOND_INTERVAL_HEURISTIC) 1_000.0 else 1.0
        return median(intervals) / unitScale
    }

    private fun dynamicRangeFraction(values: LongArray): Double {
        if (values.size < 3) return 0.0
        val intervals = DoubleArray(values.size - 1) { index ->
            (values[index + 1] - values[index]).toDouble()
        }
        val median = median(intervals)
        if (median <= 0) return 0.0
        return ((intervals.maxOrNull() ?: median) - (intervals.minOrNull() ?: median)) / median
    }

    private fun median(values: DoubleArray): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sortedArray()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2.0
    }

    companion object {
        private const val MINIMUM_OVERLAP_FRACTION = 0.75
        private const val MAXIMUM_RETAINED_CANDIDATES = 8
        private const val AMBIGUOUS_SCORE_RETENTION_RATIO = 0.98
        private const val MAXIMUM_SECOND_TO_BEST_SCORE_RATIO = 0.80
        private const val MAXIMUM_DEFENSIBLE_NORMALIZED_RMS = 0.50
        private const val MAXIMUM_UNIQUE_NORMALIZED_RMS = 0.15
        private const val MINIMUM_DISTINCTIVE_INTERVAL_RANGE = 0.10
        private const val NANOSECOND_INTERVAL_HEURISTIC = 1_000_000.0
        private val STRONGER_EVIDENCE_REQUIREMENTS = listOf(
            "Recorded encoder input/output buffer identity or timestamp callback tied to Camera2 buffers",
            "Controlled optical timing marker visible in encoded output with independently measured camera timing",
            "Device-specific start/stop, buffering, dropped-frame, offset, and drift characterization",
        )
    }
}
