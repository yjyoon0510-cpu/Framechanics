package org.framechanics.app.gate6

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sqrt

enum class AcousticSourceAlternative { VISUAL_EVENT_CANDIDATE, SUPPORT_OR_ROOM_CANDIDATE, UNRELATED_ENVIRONMENT_CANDIDATE }
data class AcousticTransient(val sampleIndex: Int, val relativeEnergy: Double, val sourceAlternatives: List<AcousticSourceAlternative>)
data class AcousticModeCandidate(val frequencyHz: Double, val dampingPerSecond: Double?, val amplitudeUnit: String, val sourceAlternatives: List<AcousticSourceAlternative>)
data class AcousticObservationResult(val transients: List<AcousticTransient>, val modes: List<AcousticModeCandidate>, val diagnostics: List<String>)

class AcousticObservationAnalyzer {
    fun analyze(samples: DoubleArray, sampleRateHz: Int): AcousticObservationResult {
        require(sampleRateHz > 0)
        if (samples.size < 32) return AcousticObservationResult(emptyList(), emptyList(), listOf("INSUFFICIENT_AUDIO_SUPPORT"))
        val blocks = samples.asList().chunked(32).map { chunk -> sqrt(chunk.sumOf { it * it } / chunk.size) }
        val baseline = blocks.sorted()[blocks.size / 2].coerceAtLeast(1e-12)
        val transients = blocks.mapIndexedNotNull { index, energy ->
            if (energy > baseline * 3.0) AcousticTransient(index * 32, energy / baseline, alternatives()) else null
        }
        // This is deliberately a bounded local diagnostic rather than a full acoustic model.
        // A fixed upper window avoids turning a long phone recording into an unbounded O(n^2)
        // reference DFT while retaining native sample units and a reproducible bin width.
        val n = Integer.highestOneBit(samples.size).coerceAtLeast(32).coerceAtMost(2_048)
        val window = samples.copyOf(n)
        val powers = (1 until n / 2).map { bin ->
            val real = window.indices.sumOf { index -> window[index] * cos(2.0 * PI * bin * index / n) }
            val imag = window.indices.sumOf { index -> -window[index] * kotlin.math.sin(2.0 * PI * bin * index / n) }
            bin to real * real + imag * imag
        }
        val total = powers.sumOf { it.second }.coerceAtLeast(1e-20)
        val localPeaks = powers.filterIndexed { index, (_, power) ->
            val before = powers.getOrNull(index - 1)?.second ?: Double.NEGATIVE_INFINITY
            val after = powers.getOrNull(index + 1)?.second ?: Double.NEGATIVE_INFINITY
            power >= before && power > after
        }.sortedByDescending { it.second }
        // Retain a small mixture of independently supported components.  The thresholds are
        // explicitly spectral-observation thresholds, not probabilities of a body or contact.
        val supportedPeaks = localPeaks.take(8).filter { (_, power) -> power / total >= 0.02 }
        // A whole-window decay can describe one isolated component only. Assigning the same RMS
        // decay to every peak in a mixture would manufacture per-mode damping measurements.
        val isolatedDamping = if (supportedPeaks.size == 1) damping(samples, sampleRateHz) else null
        val modes = supportedPeaks.map { (bin, _) ->
            AcousticModeCandidate(bin.toDouble() * sampleRateHz / n, isolatedDamping, "NORMALIZED_PCM_OR_SAMPLE_CODE", alternatives())
        }
        return AcousticObservationResult(transients, modes, buildList {
            add("AMPLITUDE_NOT_CALIBRATED_PRESSURE")
            add("MODAL_CANDIDATES_ARE_LOCAL_UNCALIBRATED_SPECTRAL_OBSERVATIONS")
            if (supportedPeaks.size > 1) add("PER_COMPONENT_DAMPING_NOT_IDENTIFIABLE_IN_SPECTRAL_MIXTURE")
            if (modes.isEmpty()) add("NO_STABLE_MODAL_CANDIDATE")
        })
    }
    private fun damping(samples: DoubleArray, sampleRateHz: Int): Double? {
        val size = samples.size / 4
        if (size < 8) return null
        val early = sqrt(samples.take(size).sumOf { it * it } / size).coerceAtLeast(1e-12)
        val late = sqrt(samples.takeLast(size).sumOf { it * it } / size).coerceAtLeast(1e-12)
        val duration = (samples.size - size).toDouble() / sampleRateHz
        return if (late >= early || duration <= 0.0) null else ln(early / late) / duration
    }
    private fun alternatives() = listOf(AcousticSourceAlternative.VISUAL_EVENT_CANDIDATE, AcousticSourceAlternative.SUPPORT_OR_ROOM_CANDIDATE, AcousticSourceAlternative.UNRELATED_ENVIRONMENT_CANDIDATE)
}
