package org.framechanics.app.gate6

/** Validation/reference-facing repeated PCM windows; raw amplitude remains uncalibrated. */
data class RepeatedAcousticWindow(
    val windowId: String,
    val samples: DoubleArray,
    /** A protocol/annotation flag, never an inferred material, body, or collision label. */
    val declaredContaminationPresent: Boolean = false,
)
data class RepeatedAcousticModeCandidate(
    val frequencyHz: Double,
    val dampingPerSecond: Double?,
    val supportingWindowIds: List<String>,
    val amplitudeUnit: String,
    val sourceAlternatives: List<AcousticSourceAlternative>,
)
data class RepeatedAcousticObservationResult(
    val windowResults: Map<String, AcousticObservationResult>,
    val repeatedModes: List<RepeatedAcousticModeCandidate>,
    val diagnostics: List<String>,
)

/**
 * Groups repeatable local spectral observations without assigning them to a body, visual event,
 * support, room, or material.  A one-off peak is deliberately not promoted to a repeated mode.
 */
class RepeatedAcousticObservationAnalyzer(
    private val localAnalyzer: AcousticObservationAnalyzer = AcousticObservationAnalyzer(),
) {
    fun analyze(windows: List<RepeatedAcousticWindow>, sampleRateHz: Int): RepeatedAcousticObservationResult {
        require(sampleRateHz > 0)
        if (windows.size < 2) return RepeatedAcousticObservationResult(emptyMap(), emptyList(), listOf("INSUFFICIENT_REPEATED_AUDIO_SUPPORT"))
        if (windows.map { it.windowId }.distinct().size != windows.size) return RepeatedAcousticObservationResult(emptyMap(), emptyList(), listOf("DUPLICATE_REPEATED_AUDIO_WINDOW_ID"))
        val results = windows.associate { it.windowId to localAnalyzer.analyze(it.samples, sampleRateHz) }
        // All local transforms cap at 2048 samples.  The widest possible retained DFT bin is used
        // as a tolerance, keeping aggregation tied to the actual measurement resolution.
        val binWidthHz = windows.maxOf { sampleRateHz.toDouble() / Integer.highestOneBit(it.samples.size).coerceAtLeast(32).coerceAtMost(2_048) }
        val grouped = results.flatMap { (windowId, result) -> result.modes.map { LocalMode(windowId, it) } }
            .sortedBy { it.mode.frequencyHz }
            .fold(mutableListOf<MutableList<LocalMode>>()) { clusters, local ->
                val last = clusters.lastOrNull()
                if (last != null && kotlin.math.abs(local.mode.frequencyHz - last.map { it.mode.frequencyHz }.average()) <= binWidthHz) last += local
                else clusters += mutableListOf(local)
                clusters
            }
        val repeated = grouped.mapNotNull { cluster ->
            val uniqueWindowIds = cluster.map { it.windowId }.distinct().sorted()
            if (uniqueWindowIds.size < 2) null else RepeatedAcousticModeCandidate(
                frequencyHz = cluster.map { it.mode.frequencyHz }.average(),
                dampingPerSecond = cluster.mapNotNull { it.mode.dampingPerSecond }.takeIf { it.isNotEmpty() }?.average(),
                supportingWindowIds = uniqueWindowIds,
                amplitudeUnit = "NORMALIZED_PCM_OR_SAMPLE_CODE",
                sourceAlternatives = alternatives(),
            )
        }.sortedBy { it.frequencyHz }
        return RepeatedAcousticObservationResult(results, repeated, buildList {
            add("AMPLITUDE_NOT_CALIBRATED_PRESSURE")
            add("REPEATED_MODES_ARE_UNASSIGNED_SOURCE_MIXTURE_ALTERNATIVES")
            if (windows.any { it.declaredContaminationPresent }) add("DECLARED_CONTAMINATION_SOURCE_UNRESOLVED")
            if (repeated.isEmpty()) add("NO_REPEATED_MODAL_CANDIDATE")
        })
    }

    private data class LocalMode(val windowId: String, val mode: AcousticModeCandidate)
    private fun alternatives() = listOf(AcousticSourceAlternative.VISUAL_EVENT_CANDIDATE, AcousticSourceAlternative.SUPPORT_OR_ROOM_CANDIDATE, AcousticSourceAlternative.UNRELATED_ENVIRONMENT_CANDIDATE)
}
