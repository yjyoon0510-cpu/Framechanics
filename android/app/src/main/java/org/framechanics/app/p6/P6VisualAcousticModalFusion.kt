package org.framechanics.app.p6

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import org.framechanics.app.p12.P12BodyIdentityStatus
import org.framechanics.app.p12.P12BodyTrack

/**
 * A PTS-indexed visual oscillation observation from an anonymous motion-region body candidate.
 * It is not a rigid-body identity, a structural mode, or a deformation measurement.
 */
data class P6VisualOscillationObservation(
    val observationId: String,
    val bodyCandidateId: String,
    val lowerTimeUs: Long,
    val upperTimeUs: Long,
    val frequencyHz: Double,
    val lowerFrequencyHz: Double,
    val upperFrequencyHz: Double,
    val amplitudePx: Double,
    val supportingSampleCount: Int,
    val diagnostics: List<String>,
)

/** Frequency compatibility is an association hypothesis, not a source assignment. */
data class P6AudioVisualModalCompatibility(
    val compatibilityId: String,
    val acousticObservationId: String,
    val visualObservationId: String,
    val lowerTimeUs: Long,
    val upperTimeUs: Long,
    val lowerFrequencyHz: Double,
    val upperFrequencyHz: Double,
    val diagnostics: List<String>,
)

data class P6VisualAcousticModalAnalysis(
    val visualObservations: List<P6VisualOscillationObservation>,
    val compatibilities: List<P6AudioVisualModalCompatibility>,
    val diagnostics: List<String>,
)

/**
 * Bounded harmonic screening on actual PTS samples.  It deliberately refuses a visual/audio
 * source assignment when their clocks are not comparable and retains frequency overlap only as
 * a competing explanation: camera residual, rotational/translation motion, and support modes
 * remain possible.
 */
class P6VisualAcousticModalFusion(
    private val minimumSamples: Int = 8,
    private val frequencyGridSize: Int = 48,
) {
    init {
        require(minimumSamples >= 6 && frequencyGridSize >= 12)
    }

    fun analyze(
        tracks: List<P12BodyTrack>,
        acoustic: List<P6ModalObservation>,
        audioVideoClockComparable: Boolean,
    ): P6VisualAcousticModalAnalysis {
        val visual = tracks.filter { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS }
            .mapNotNull(::visualObservation)
        val frequencyCompatible = if (!audioVideoClockComparable) emptyList() else acoustic.flatMap { sound -> visual.mapNotNull { sight ->
            val lowerFrequency = max(sound.lowerFrequencyHz, sight.lowerFrequencyHz)
            val upperFrequency = min(sound.upperFrequencyHz, sight.upperFrequencyHz)
            if (lowerFrequency > upperFrequency) null else sound to sight
        } }
        val compatibility = frequencyCompatible.mapNotNull { (sound, sight) ->
            val lowerTime = max(sound.lowerTimeUs, sight.lowerTimeUs)
            val upperTime = min(sound.upperTimeUs, sight.upperTimeUs)
            val lowerFrequency = max(sound.lowerFrequencyHz, sight.lowerFrequencyHz)
            val upperFrequency = min(sound.upperFrequencyHz, sight.upperFrequencyHz)
            if (lowerTime > upperTime) null else P6AudioVisualModalCompatibility(
                "modal_compat_${sound.observationId}_${sight.observationId}", sound.observationId, sight.observationId,
                lowerTime, upperTime, lowerFrequency, upperFrequency,
                listOf(
                    "FREQUENCY_INTERVAL_COMPATIBILITY_NOT_SOURCE_ASSIGNMENT",
                    "PTS_TIME_INTERVAL_OVERLAP_REQUIRED_FOR_CROSS_MODAL_COMPATIBILITY",
                    "ANONYMOUS_VISUAL_BODY_CANDIDATE_AND_ACOUSTIC_SOURCE_REMAIN_UNRESOLVED",
                    "MODAL_MASS_NOT_IDENTIFIABLE_WITHOUT_INDEPENDENT_STRUCTURAL_MODEL_AND_SCALE",
                ),
            )
        }.sortedBy { it.compatibilityId }
        return P6VisualAcousticModalAnalysis(
            visual,
            compatibility,
            buildList {
                if (tracks.none { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS }) add("NO_CONTINUOUS_VISUAL_BODY_CANDIDATE_FOR_OSCILLATION_SCREEN")
                if (visual.isEmpty() && tracks.any { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS }) add("NO_VISUAL_OSCILLATION_WITH_SUFFICIENT_PTS_SUPPORT")
                if (acoustic.isEmpty()) add("NO_ACOUSTIC_MODAL_COMPONENT_FOR_CROSS_MODAL_COMPARISON")
                if (!audioVideoClockComparable && acoustic.isNotEmpty() && visual.isNotEmpty()) add("AUDIO_VIDEO_CLOCK_UNRESOLVED_MODAL_SOURCE_ASSOCIATION_WITHHELD")
                if (audioVideoClockComparable && frequencyCompatible.isNotEmpty() && compatibility.isEmpty()) add("NO_AUDIO_VISUAL_MODAL_TIME_INTERVAL_OVERLAP")
                if (audioVideoClockComparable && acoustic.isNotEmpty() && visual.isNotEmpty() && frequencyCompatible.isEmpty()) add("NO_AUDIO_VISUAL_MODAL_FREQUENCY_INTERVAL_OVERLAP")
            },
        )
    }

    private fun visualObservation(track: P12BodyTrack): P6VisualOscillationObservation? {
        val samples = track.samples.distinctBy { it.presentationTimeUs }.sortedBy { it.presentationTimeUs }
        if (samples.size < minimumSamples) return null
        val origin = samples.first().presentationTimeUs
        val time = samples.map { (it.presentationTimeUs - origin) / 1_000_000.0 }
        val duration = time.last() - time.first()
        val positiveSteps = time.zipWithNext().map { (left, right) -> right - left }.filter { it > 0.0 }
        val medianStep = median(positiveSteps) ?: return null
        val minimumFrequency = 2.0 / duration
        val maximumFrequency = 0.4 / medianStep
        if (!duration.isFinite() || minimumFrequency >= maximumFrequency) return null
        val x = fitBest(time, samples.map { it.centerXPx }, samples.map { it.localizationRadiusPx }, minimumFrequency, maximumFrequency)
        val y = fitBest(time, samples.map { it.centerYPx }, samples.map { it.localizationRadiusPx }, minimumFrequency, maximumFrequency)
        val best = listOfNotNull(x, y).maxByOrNull { it.improvement } ?: return null
        if (best.improvement < MINIMUM_HARMONIC_IMPROVEMENT || best.amplitudePx < median(samples.map { it.localizationRadiusPx })!! * MINIMUM_AMPLITUDE_TO_LOCALIZATION_RATIO) return null
        val gridStep = (maximumFrequency - minimumFrequency) / (frequencyGridSize - 1)
        val halfWidth = max(1.0 / duration, gridStep)
        return P6VisualOscillationObservation(
            observationId = "visual_oscillation_${track.bodyId}_${samples.first().presentationTimeUs}",
            bodyCandidateId = track.bodyId,
            lowerTimeUs = samples.first().presentationTimeUs,
            upperTimeUs = samples.last().presentationTimeUs,
            frequencyHz = best.frequencyHz,
            lowerFrequencyHz = max(0.0, best.frequencyHz - halfWidth),
            upperFrequencyHz = best.frequencyHz + halfWidth,
            amplitudePx = best.amplitudePx,
            supportingSampleCount = samples.size,
            diagnostics = listOf(
                "PTS_HARMONIC_SCREEN_AFTER_LINEAR_MOTION_TREND",
                "ANONYMOUS_BODY_CANDIDATE_NOT_CONFIRMED_OBJECT_OR_DEFORMATION_MODE",
                "CAMERA_RESIDUAL_ROTATION_AND_TRANSLATION_ALTERNATIVES_RETAINED",
            ),
        )
    }

    private fun fitBest(time: List<Double>, values: List<Double>, radii: List<Double>, low: Double, high: Double): HarmonicFit? {
        val linear = weightedFit(time, values, radii, null) ?: return null
        var best: HarmonicFit? = null
        repeat(frequencyGridSize) { index ->
            val frequency = low + (high - low) * index / (frequencyGridSize - 1)
            val harmonic = weightedFit(time, values, radii, frequency) ?: return@repeat
            val improvement = ((linear.residual - harmonic.residual) / linear.residual.coerceAtLeast(1e-12)).coerceIn(0.0, 1.0)
            val candidate = HarmonicFit(frequency, hypot(harmonic.sinCoefficient, harmonic.cosCoefficient), improvement)
            if (best == null || candidate.improvement > best!!.improvement) best = candidate
        }
        return best
    }

    private fun weightedFit(time: List<Double>, values: List<Double>, radii: List<Double>, frequency: Double?): Regression? {
        val columns = if (frequency == null) 2 else 4
        val normal = Array(columns) { DoubleArray(columns) }
        val rhs = DoubleArray(columns)
        time.indices.forEach { index ->
            val row = DoubleArray(columns)
            row[0] = 1.0; row[1] = time[index]
            if (frequency != null) {
                row[2] = sin(2.0 * PI * frequency * time[index])
                row[3] = cos(2.0 * PI * frequency * time[index])
            }
            val weight = 1.0 / max(0.25, radii[index] * radii[index])
            for (left in row.indices) {
                rhs[left] += weight * row[left] * values[index]
                for (right in row.indices) normal[left][right] += weight * row[left] * row[right]
            }
        }
        val coefficients = solve(normal, rhs) ?: return null
        val residual = time.indices.sumOf { index ->
            val prediction = coefficients[0] + coefficients[1] * time[index] + if (frequency == null) 0.0 else coefficients[2] * sin(2.0 * PI * frequency * time[index]) + coefficients[3] * cos(2.0 * PI * frequency * time[index])
            val weight = 1.0 / max(0.25, radii[index] * radii[index])
            weight * (values[index] - prediction) * (values[index] - prediction)
        }
        return Regression(residual, if (frequency == null) 0.0 else coefficients[2], if (frequency == null) 0.0 else coefficients[3])
    }

    private fun solve(source: Array<DoubleArray>, rhs: DoubleArray): DoubleArray? {
        val size = rhs.size
        val matrix = Array(size) { row -> DoubleArray(size + 1) { column -> if (column < size) source[row][column] else rhs[row] } }
        for (column in 0 until size) {
            val pivot = (column until size).maxByOrNull { row -> kotlin.math.abs(matrix[row][column]) } ?: return null
            if (kotlin.math.abs(matrix[pivot][column]) <= 1e-10) return null
            val swap = matrix[column]; matrix[column] = matrix[pivot]; matrix[pivot] = swap
            val divisor = matrix[column][column]
            for (index in column..size) matrix[column][index] /= divisor
            for (row in 0 until size) if (row != column) {
                val scale = matrix[row][column]
                for (index in column..size) matrix[row][index] -= scale * matrix[column][index]
            }
        }
        return DoubleArray(size) { matrix[it][size] }.takeIf { values -> values.all(Double::isFinite) }
    }

    private fun median(values: List<Double>): Double? = values.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }

    private data class Regression(val residual: Double, val sinCoefficient: Double, val cosCoefficient: Double)
    private data class HarmonicFit(val frequencyHz: Double, val amplitudePx: Double, val improvement: Double)

    private companion object {
        const val MINIMUM_HARMONIC_IMPROVEMENT = 0.65
        const val MINIMUM_AMPLITUDE_TO_LOCALIZATION_RATIO = 1.5
    }
}

internal fun P6VisualAcousticModalAnalysis.asMeasurements(): List<P6Measurement> = buildList {
    visualObservations.forEach { visual ->
        add(P6Measurement(
            "visual_oscillation_frequency_${visual.observationId}", visual.frequencyHz, "Hz", visual.lowerFrequencyHz, visual.upperFrequencyHz,
            "WEAKLY_IDENTIFIABLE", "PTS harmonic screen on an anonymous body candidate; not a confirmed deformation mode or object identity.", listOf(visual.observationId, visual.bodyCandidateId),
        ))
    }
    compatibilities.forEach { compatible ->
        add(P6Measurement(
            "audio_visual_modal_frequency_${compatible.compatibilityId}", (compatible.lowerFrequencyHz + compatible.upperFrequencyHz) / 2.0, "Hz",
            compatible.lowerFrequencyHz, compatible.upperFrequencyHz, "MODEL_DEPENDENT",
            "Audio/visual frequency intervals overlap, but source assignment, structural mode, stiffness, and mass remain unresolved.", listOf(compatible.acousticObservationId, compatible.visualObservationId),
        ))
    }
}
