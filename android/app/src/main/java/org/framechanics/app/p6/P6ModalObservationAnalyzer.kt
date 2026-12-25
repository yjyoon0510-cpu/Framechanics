package org.framechanics.app.p6

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Bounded spectral observation extraction for decoded phone PCM.  It deliberately produces
 * source-unresolved acoustic components, not body identities, contact claims, material labels,
 * stiffness, modal mass, or whole-object mass.  PTS of decoded PCM determines all windows.
 */
data class P6ModalObservation(
    val observationId: String,
    val lowerTimeUs: Long,
    val upperTimeUs: Long,
    val frequencyHz: Double,
    val lowerFrequencyHz: Double,
    val upperFrequencyHz: Double,
    val dampingPerSecond: Double?,
    val dampingStandardDeviationPerSecond: Double?,
    val supportingWindowCount: Int,
    val diagnostics: List<String>,
)

data class P6ModalAnalysis(
    val observations: List<P6ModalObservation>,
    val diagnostics: List<String>,
)

internal fun P6ModalAnalysis.asMeasurements(): List<P6Measurement> = observations.flatMap { observation ->
    val provenance = listOf(observation.observationId)
    buildList {
        add(P6Measurement(
            "acoustic_resonance_frequency_${observation.observationId}", observation.frequencyHz, "Hz",
            observation.lowerFrequencyHz, observation.upperFrequencyHz, "WEAKLY_IDENTIFIABLE",
            "Source-unresolved acoustic spectral component. It is not assigned to a visual object, contact, stiffness, or mass.", provenance,
        ))
        observation.dampingPerSecond?.let { damping ->
            val sigma = observation.dampingStandardDeviationPerSecond ?: 0.0
            add(P6Measurement(
                "acoustic_resonance_damping_${observation.observationId}", damping, "1/s",
                max(0.0, damping - 1.96 * sigma), damping + 1.96 * sigma, "MODEL_DEPENDENT",
                "Conditional single-exponential envelope fit for a source-unresolved acoustic component; it is not intrinsic material damping.", provenance,
            ))
        }
    }
}

class P6ModalObservationAnalyzer(
    private val windowFrames: Int = 1024,
    private val hopFrames: Int = 512,
    private val maximumWindows: Int = 256,
    private val maximumObservations: Int = 4,
) {
    init {
        require(windowFrames >= 128 && windowFrames and (windowFrames - 1) == 0) { "windowFrames must be a radix-2 size" }
        require(hopFrames in 1..windowFrames)
        require(maximumWindows > 0 && maximumObservations > 0)
    }

    fun analyze(chunks: Sequence<P6PcmChunk>): P6ModalAnalysis {
        var rate: Int? = null
        var channels: Int? = null
        var expectedNextUs: Long? = null
        var discontinuities = 0
        var processedWindows = 0
        var budgetReached = false
        val samples = DoubleArray(windowFrames)
        val timestamps = LongArray(windowFrames)
        var ringCount = 0
        var ringWrite = 0
        var ordinal = 0L
        val peaks = mutableListOf<WindowPeak>()

        fun reset() {
            ringCount = 0
            ringWrite = 0
        }
        fun processWindow() {
            if (processedWindows >= maximumWindows) {
                budgetReached = true
                return
            }
            val ordered = DoubleArray(windowFrames) { index -> samples[(ringWrite + index) % windowFrames] }
            val centerUs = timestamps[(ringWrite + windowFrames / 2) % windowFrames]
            val spectrum = spectrum(ordered)
            val lowerBin = 2
            val upperBin = spectrum.size / 2 - 1
            if (upperBin <= lowerBin) return
            val noise = median((lowerBin..upperBin).map { spectrum[it] }).coerceAtLeast(1e-12)
            for (bin in (lowerBin + 1) until upperBin) {
                val power = spectrum[bin]
                if (power >= noise * MINIMUM_PEAK_TO_MEDIAN_POWER && power >= spectrum[bin - 1] && power >= spectrum[bin + 1]) {
                    peaks += WindowPeak(centerUs, bin * (rate ?: return).toDouble() / windowFrames, power)
                }
            }
            processedWindows += 1
            // Stop immediately after the final admitted window. Otherwise a
            // streaming decoder must yield enough of a later chunk merely to
            // discover that the next window exceeds the declared budget.
            if (processedWindows >= maximumWindows) budgetReached = true
        }

        // The production sequence is backed by MediaCodec.  Stop consuming it once the
        // configured spectral budget is spent; merely ignoring later samples would still
        // decode a potentially long recording and violate this pass's bounded-cost contract.
        val iterator = chunks.iterator()
        while (iterator.hasNext() && !budgetReached) {
            val chunk = iterator.next()
            if (rate == null) {
                rate = chunk.sampleRateHz
                channels = chunk.channelCount
            }
            if (chunk.sampleRateHz != rate || chunk.channelCount != channels) {
                discontinuities += 1
                reset()
                rate = chunk.sampleRateHz
                channels = chunk.channelCount
                expectedNextUs = null
            }
            val expected = expectedNextUs
            if (expected != null && abs(chunk.startPresentationTimeUs - expected) > max(2L, 2_000_000L / chunk.sampleRateHz)) {
                discontinuities += 1
                reset()
            }
            var source = 0
            var frame = 0
            while (frame < chunk.frameCount && !budgetReached) {
                var mono = 0.0
                repeat(chunk.channelCount) { channel -> mono += chunk.interleavedSamples[source + channel] / 32768.0 }
                source += chunk.channelCount
                samples[ringWrite] = mono / chunk.channelCount
                timestamps[ringWrite] = chunk.startPresentationTimeUs + frame.toLong() * 1_000_000L / chunk.sampleRateHz
                ringWrite = (ringWrite + 1) % windowFrames
                ringCount = minOf(windowFrames, ringCount + 1)
                ordinal += 1
                if (ringCount == windowFrames && (ordinal - windowFrames) % hopFrames == 0L) processWindow()
                frame += 1
            }
            if (!budgetReached) {
                expectedNextUs = chunk.startPresentationTimeUs + chunk.frameCount * 1_000_000L / chunk.sampleRateHz
            }
        }
        val observations = groupPeaks(peaks, rate ?: 0).take(maximumObservations)
        return P6ModalAnalysis(
            observations,
            buildList {
                if (rate == null) add("NO_DECODABLE_AUDIO_FOR_MODAL_OBSERVATION")
                if (discontinuities > 0) add("MODAL_ANALYSIS_AUDIO_TIMESTAMP_DISCONTINUITY")
                if (budgetReached) add("MODAL_ANALYSIS_WINDOW_BUDGET_REACHED_PARTIAL_COVERAGE")
                if (observations.isEmpty() && rate != null) add("NO_PERSISTENT_SPECTRAL_COMPONENT_RETAINED")
                add("MODAL_COMPONENTS_SOURCE_UNRESOLVED_NOT_BODY_OR_MASS_EVIDENCE")
            },
        )
    }

    private fun groupPeaks(peaks: List<WindowPeak>, sampleRateHz: Int): List<P6ModalObservation> {
        if (sampleRateHz <= 0) return emptyList()
        val binWidth = sampleRateHz.toDouble() / windowFrames
        val sorted = peaks.sortedWith(compareBy<WindowPeak> { it.frequencyHz }.thenBy { it.timeUs })
        val groups = mutableListOf<MutableList<WindowPeak>>()
        sorted.forEach { peak ->
            val group = groups.lastOrNull()
            val groupMeanFrequency = group?.let { values -> values.sumOf { it.frequencyHz } / values.size }
            if (groupMeanFrequency != null && abs(groupMeanFrequency - peak.frequencyHz) <= binWidth * 2.0) group += peak
            else groups += mutableListOf(peak)
        }
        return groups.mapNotNull { group ->
            val ordered = group.sortedBy { it.timeUs }
            val timeGroups = ordered.fold(mutableListOf<MutableList<WindowPeak>>()) { accumulated, peak ->
                val previous = accumulated.lastOrNull()?.lastOrNull()
                if (previous != null && peak.timeUs - previous.timeUs <= hopFrames * 2L * 1_000_000L / sampleRateHz) accumulated.last() += peak
                else accumulated += mutableListOf(peak)
                accumulated
            }
            timeGroups.filter { it.size >= MINIMUM_SUPPORTING_WINDOWS }.maxByOrNull { it.sumOf(WindowPeak::power) }
                ?.let { retained -> observation(retained, binWidth) }
        }.sortedWith(compareByDescending<P6ModalObservation> { it.supportingWindowCount }.thenBy { it.frequencyHz })
    }

    private fun observation(peaks: List<WindowPeak>, binWidthHz: Double): P6ModalObservation {
        val totalPower = peaks.sumOf { it.power }.coerceAtLeast(1e-12)
        val frequency = peaks.sumOf { it.frequencyHz * it.power } / totalPower
        val spread = sqrt(peaks.sumOf { it.power * (it.frequencyHz - frequency) * (it.frequencyHz - frequency) } / totalPower)
        val frequencyHalfWidth = max(binWidthHz, spread + binWidthHz)
        val damping = dampingFit(peaks)
        return P6ModalObservation(
            observationId = "audio_mode_${peaks.first().timeUs}_${frequency.toInt()}",
            lowerTimeUs = peaks.first().timeUs,
            upperTimeUs = peaks.last().timeUs,
            frequencyHz = frequency,
            lowerFrequencyHz = max(0.0, frequency - frequencyHalfWidth),
            upperFrequencyHz = frequency + frequencyHalfWidth,
            dampingPerSecond = damping?.first,
            dampingStandardDeviationPerSecond = damping?.second,
            supportingWindowCount = peaks.size,
            diagnostics = buildList {
                add("PERSISTENT_SPECTRAL_COMPONENT_SOURCE_UNRESOLVED")
                add("FREQUENCY_INTERVAL_INCLUDES_WINDOW_AND_TRACK_SPREAD")
                if (damping == null) add("DAMPING_WITHHELD_NONDECAYING_OR_INSUFFICIENT_RINGDOWN")
                else add("DAMPING_CONDITIONAL_ON_SINGLE_EXPONENTIAL_ENVELOPE")
                add("MODAL_MASS_AND_WHOLE_OBJECT_MASS_NOT_IDENTIFIABLE_FROM_COMPONENT_ALONE")
            },
        )
    }

    private fun dampingFit(peaks: List<WindowPeak>): Pair<Double, Double>? {
        if (peaks.size < 4) return null
        val origin = peaks.first().timeUs
        val times = peaks.map { (it.timeUs - origin) / 1_000_000.0 }
        val logs = peaks.map { ln(it.power.coerceAtLeast(1e-18)) / 2.0 }
        val meanT = times.average()
        val meanY = logs.average()
        val denominator = times.sumOf { (it - meanT) * (it - meanT) }
        if (denominator <= 1e-12) return null
        val slope = times.indices.sumOf { (times[it] - meanT) * (logs[it] - meanY) } / denominator
        if (!slope.isFinite() || slope >= -1e-9) return null
        val intercept = meanY - slope * meanT
        val residual = times.indices.sumOf { (logs[it] - intercept - slope * times[it]) * (logs[it] - intercept - slope * times[it]) }
        val sigma = sqrt(residual / max(1.0, peaks.size - 2.0) / denominator)
        return (-slope) to sigma
    }

    private fun spectrum(input: DoubleArray): DoubleArray {
        val real = DoubleArray(input.size) { index -> input[index] * (0.5 - 0.5 * cos(2.0 * PI * index / (input.size - 1))) }
        val imaginary = DoubleArray(input.size)
        var reverse = 0
        for (index in 1 until input.size) {
            var bit = input.size shr 1
            while (reverse and bit != 0) { reverse = reverse xor bit; bit = bit shr 1 }
            reverse = reverse xor bit
            if (index < reverse) {
                val r = real[index]; real[index] = real[reverse]; real[reverse] = r
                val im = imaginary[index]; imaginary[index] = imaginary[reverse]; imaginary[reverse] = im
            }
        }
        var length = 2
        while (length <= input.size) {
            val angle = -2.0 * PI / length
            val wLengthReal = cos(angle)
            val wLengthImaginary = sin(angle)
            for (start in 0 until input.size step length) {
                var wReal = 1.0
                var wImaginary = 0.0
                for (offset in 0 until length / 2) {
                    val even = start + offset
                    val odd = even + length / 2
                    val oddReal = real[odd] * wReal - imaginary[odd] * wImaginary
                    val oddImaginary = real[odd] * wImaginary + imaginary[odd] * wReal
                    val evenReal = real[even]
                    val evenImaginary = imaginary[even]
                    real[even] = evenReal + oddReal; imaginary[even] = evenImaginary + oddImaginary
                    real[odd] = evenReal - oddReal; imaginary[odd] = evenImaginary - oddImaginary
                    val nextReal = wReal * wLengthReal - wImaginary * wLengthImaginary
                    wImaginary = wReal * wLengthImaginary + wImaginary * wLengthReal
                    wReal = nextReal
                }
            }
            length = length shl 1
        }
        return DoubleArray(input.size) { real[it] * real[it] + imaginary[it] * imaginary[it] }
    }

    private fun median(values: List<Double>): Double = values.sorted().let { it[it.size / 2] }

    private data class WindowPeak(val timeUs: Long, val frequencyHz: Double, val power: Double)

    private companion object {
        const val MINIMUM_PEAK_TO_MEDIAN_POWER = 8.0
        const val MINIMUM_SUPPORTING_WINDOWS = 3
    }
}
