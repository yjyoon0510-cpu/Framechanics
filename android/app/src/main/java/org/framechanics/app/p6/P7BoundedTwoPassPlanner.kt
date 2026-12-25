package org.framechanics.app.p6

import kotlin.math.abs

data class P7VisualScanCandidate(
    val candidateId: String,
    val centerTimeUs: Long,
    val relativeMotionSupport: Double,
    val diagnostics: List<String> = emptyList(),
)

data class P7FocusedWindow(
    val windowId: String,
    val lowerTimeUs: Long,
    val upperTimeUs: Long,
    val audioCandidateIds: List<String>,
    val visualCandidateIds: List<String>,
    val diagnostics: List<String>,
)

/** Plans focused windows from pass-one descriptors without retaining decoded long-clip media. */
class P7BoundedTwoPassPlanner(
    private val halfWindowUs: Long = 500_000L,
    private val mergeDistanceUs: Long = 250_000L,
    private val maximumWindows: Int = 12,
) {
    /**
     * Audio timing cannot select visual observations. Video activity seeds windows; deterministic
     * duration-only coverage windows fill large gaps so events between activity peaks remain
     * observable. A coverage window is sampling effort, not a motion/body detection.
     */
    fun planVisualOnly(durationUs: Long?, visual: List<P7VisualScanCandidate>): List<P7FocusedWindow> {
        val windows = plan(durationUs, emptyList(), visual).toMutableList()
        if (durationUs == null || durationUs <= 0L) return windows

        var coverageIndex = 0
        while (windows.size < maximumWindows) {
            val gap = largestGap(durationUs, windows) ?: break
            if (gap.upperUs - gap.lowerUs <= halfWindowUs) break
            val center = gap.lowerUs + (gap.upperUs - gap.lowerUs) / 2L
            val lower = (center - halfWindowUs).coerceAtLeast(0L)
            val upper = (center + halfWindowUs).coerceAtMost(durationUs)
            if (upper <= lower || windows.any { it.lowerTimeUs <= lower && it.upperTimeUs >= upper }) break
            windows += P7FocusedWindow(
                windowId = "visual_coverage_${coverageIndex.toString().padStart(3, '0')}",
                lowerTimeUs = lower,
                upperTimeUs = upper,
                audioCandidateIds = emptyList(),
                visualCandidateIds = emptyList(),
                diagnostics = listOf("VISUAL_COVERAGE_ONLY_WINDOW", "NOT_A_MOTION_OR_BODY_DETECTION"),
            )
            coverageIndex += 1
        }
        val remainingGap = largestGap(durationUs, windows)
        if (remainingGap != null && remainingGap.upperUs - remainingGap.lowerUs > halfWindowUs && windows.isNotEmpty()) {
            val lastIndex = windows.lastIndex
            windows[lastIndex] = windows[lastIndex].copy(
                diagnostics = windows[lastIndex].diagnostics + "VISUAL_COVERAGE_CAP_REACHED_UNSAMPLED_GAP",
            )
        }
        return windows.sortedBy { it.lowerTimeUs }
    }

    fun plan(
        durationUs: Long?,
        audio: List<P6AcousticTransient>,
        visual: List<P7VisualScanCandidate>,
    ): List<P7FocusedWindow> {
        require(maximumWindows > 0 && halfWindowUs > 0 && mergeDistanceUs >= 0)
        val seeds = (audio.map { Seed(it.centerTimeUs, it.candidateId, null) } +
            visual.map { Seed(it.centerTimeUs, null, it.candidateId) })
            .sortedBy { it.timeUs }
        if (seeds.isEmpty()) return emptyList()
        val groups = mutableListOf<MutableList<Seed>>()
        for (seed in seeds) {
            val group = groups.lastOrNull()
            if (group == null || seed.timeUs - group.last().timeUs > mergeDistanceUs) groups += mutableListOf(seed) else group += seed
        }
        return groups.mapIndexed { index, group ->
            val center = group.map { it.timeUs }.sorted()[group.size / 2]
            val lower = (center - halfWindowUs).coerceAtLeast(0L)
            val upper = durationUs?.let { (center + halfWindowUs).coerceAtMost(it) } ?: center + halfWindowUs
            P7FocusedWindow(
                windowId = "focused_${index.toString().padStart(3, '0')}",
                lowerTimeUs = lower,
                upperTimeUs = upper,
                audioCandidateIds = group.mapNotNull { it.audioId }.sorted(),
                visualCandidateIds = group.mapNotNull { it.visualId }.sorted(),
                diagnostics = buildList {
                    if (group.any { it.audioId != null } && group.any { it.visualId != null }) add("AUDIO_AND_VISUAL_PASS_ONE_CANDIDATES_COLOCATED")
                    else if (group.any { it.audioId != null }) add("AUDIO_ONLY_FOCUSED_WINDOW")
                    else add("VISUAL_ONLY_FOCUSED_WINDOW")
                },
            )
        }.sortedByDescending { it.audioCandidateIds.size + it.visualCandidateIds.size }.take(maximumWindows)
            .sortedBy { it.lowerTimeUs }
    }

    private data class Seed(val timeUs: Long, val audioId: String?, val visualId: String?)

    private data class Gap(val lowerUs: Long, val upperUs: Long)

    private fun largestGap(durationUs: Long, windows: List<P7FocusedWindow>): Gap? {
        val covered = windows
            .map { it.lowerTimeUs.coerceAtLeast(0L) to it.upperTimeUs.coerceAtMost(durationUs) }
            .filter { it.second > it.first }
            .sortedBy { it.first }
        var cursor = 0L
        var largest: Gap? = null
        for ((lower, upper) in covered) {
            if (lower > cursor && (largest == null || lower - cursor > largest.upperUs - largest.lowerUs)) {
                largest = Gap(cursor, lower)
            }
            cursor = maxOf(cursor, upper)
        }
        if (cursor < durationUs && (largest == null || durationUs - cursor > largest.upperUs - largest.lowerUs)) {
            largest = Gap(cursor, durationUs)
        }
        return largest
    }
}
