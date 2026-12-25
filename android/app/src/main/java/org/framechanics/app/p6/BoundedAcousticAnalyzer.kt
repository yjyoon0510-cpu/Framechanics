package org.framechanics.app.p6

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Streaming, bounded-memory transient observation extractor. A candidate is deliberately
 * source-unresolved: it is never promoted to a collision/contact by this component.
 */
class BoundedAcousticAnalyzer(
    private val windowFrames: Int = 512,
    private val hopFrames: Int = 128,
    private val maximumCandidates: Int = 12,
) {
    init {
        require(windowFrames >= 64 && hopFrames in 1..windowFrames)
        require(maximumCandidates >= 1)
    }

    fun analyze(chunks: Sequence<P6PcmChunk>): Pair<P6AcousticQuality, List<P6AcousticTransient>> =
        analyzeWithRmsTimeline(chunks).let { it.quality to it.transients }

    fun analyzeWithRmsTimeline(chunks: Sequence<P6PcmChunk>): P6AcousticAnalysis {
        var rate: Int? = null
        var channels: Int? = null
        var expectedNextUs: Long? = null
        var discontinuities = 0
        var totalFrames = 0L
        var clippedFrames = 0L
        var sumSquares = 0.0
        val ring = DoubleArray(windowFrames)
        var ringCount = 0
        var ringWrite = 0
        var frameOrdinal = 0L
        var lastFeatureAtUs: Long? = null
        val baseline = ArrayDeque<Double>()
        val history = ArrayDeque<Feature>()
        val retained = mutableListOf<P6AcousticTransient>()
        var previousBands: DoubleArray? = null
        val rmsTimeline = P6RmsTimelineAccumulator()

        fun reset() {
            ringCount = 0; ringWrite = 0; baseline.clear(); history.clear(); previousBands = null
        }
        fun processWindow(centerUs: Long) {
            val samples = DoubleArray(windowFrames) { index -> ring[(ringWrite + index) % windowFrames] }
            val feature = feature(samples, previousBands, rate ?: return)
            previousBands = feature.bands
            val noise = median(baseline).coerceAtLeast(1e-6)
            val snr = 20.0 * ln((feature.rms + 1e-9) / noise) / ln(10.0)
            val threshold = noise * 2.0
            val plausible = feature.rms >= threshold && (feature.attack > noise * 0.8 || feature.flux > 0.12)
            history.addLast(feature.copy(centerUs = centerUs, snrDb = snr, plausible = plausible))
            if (history.size >= 3) {
                val values = history.toList()
                val middle = values[values.lastIndex - 1]
                if (middle.plausible && middle.rms >= values[values.lastIndex - 2].rms && middle.rms >= values.last().rms) {
                    retain(retained, transient(middle, rate ?: return), maximumCandidates)
                }
                while (history.size > 3) history.removeFirst()
            }
            if (!plausible) {
                baseline.addLast(feature.rms)
                while (baseline.size > 31) baseline.removeFirst()
            } else if (baseline.isEmpty()) {
                baseline.addLast(feature.rms * 0.25)
            }
            lastFeatureAtUs = centerUs
        }

        chunks.forEach { chunk ->
            if (rate == null) { rate = chunk.sampleRateHz; channels = chunk.channelCount }
            if (chunk.sampleRateHz != rate || chunk.channelCount != channels) {
                discontinuities += 1; reset(); rate = chunk.sampleRateHz; channels = chunk.channelCount; expectedNextUs = null
            }
            val expected = expectedNextUs
            if (expected != null && abs(chunk.startPresentationTimeUs - expected) > max(2L, 2_000_000L / chunk.sampleRateHz)) {
                discontinuities += 1; reset()
            }
            var source = 0
            repeat(chunk.frameCount) { frame ->
                var mono = 0.0
                var channelMeanSquare = 0.0
                var anyChannelClipped = false
                repeat(chunk.channelCount) { channel ->
                    val sample = chunk.interleavedSamples[source + channel] / 32768.0
                    mono += sample
                    channelMeanSquare += sample * sample
                    if (abs(sample) >= 0.999) anyChannelClipped = true
                }
                source += chunk.channelCount
                mono /= chunk.channelCount
                channelMeanSquare /= chunk.channelCount
                rmsTimeline.observe(
                    chunk.startPresentationTimeUs + frame.toLong() * 1_000_000L / chunk.sampleRateHz,
                    channelMeanSquare,
                    chunk.sampleRateHz,
                    chunk.channelCount,
                )
                if (anyChannelClipped) clippedFrames += 1
                sumSquares += mono * mono; totalFrames += 1
                ring[ringWrite] = mono; ringWrite = (ringWrite + 1) % windowFrames; ringCount = min(windowFrames, ringCount + 1)
                frameOrdinal += 1
                if (ringCount == windowFrames && (frameOrdinal - windowFrames) % hopFrames == 0L) {
                    val startUs = chunk.startPresentationTimeUs + (
                        (frame.toLong() - windowFrames.toLong() / 2L) * 1_000_000L / chunk.sampleRateHz
                    )
                    processWindow(startUs)
                }
            }
            expectedNextUs = chunk.startPresentationTimeUs + chunk.frameCount * 1_000_000L / chunk.sampleRateHz
        }
        val quality = P6AcousticQuality(
            sampleRateHz = rate,
            channelCount = channels,
            analyzedFrameCount = totalFrames,
            discontinuityCount = discontinuities,
            clippedFraction = if (totalFrames == 0L) 0.0 else clippedFrames.toDouble() / totalFrames,
            backgroundRms = median(baseline).takeIf { it > 0.0 },
            diagnostics = buildList {
                if (totalFrames == 0L) add("NO_DECODABLE_AUDIO_SAMPLES")
                if (discontinuities > 0) add("AUDIO_TIMESTAMP_DISCONTINUITY_OBSERVED")
                if (totalFrames > 0 && clippedFrames.toDouble() / totalFrames > 0.001) add("CLIPPING_OR_LIMITING_POSSIBLE")
                if (lastFeatureAtUs == null) add("INSUFFICIENT_AUDIO_FOR_TRANSIENT_WINDOW")
            },
        )
        return P6AcousticAnalysis(quality, retained.sortedBy { it.centerTimeUs }, rmsTimeline.finish())
    }

    private data class Feature(
        val centerUs: Long = 0,
        val rms: Double,
        val attack: Double,
        val flux: Double,
        val crest: Double,
        val maximumDerivativeIndex: Int,
        val clipped: Boolean,
        val bandwidthHz: Double,
        val bands: DoubleArray,
        val snrDb: Double = Double.NEGATIVE_INFINITY,
        val plausible: Boolean = false,
    )

    private fun feature(samples: DoubleArray, previous: DoubleArray?, rate: Int): Feature {
        val mean = samples.average()
        var sum = 0.0; var maxAbs = 0.0; var derivative = 0.0; var clipped = false
        var maximumDerivative = 0.0; var maximumDerivativeIndex = 0
        samples.forEachIndexed { index, value ->
            sum += value * value; maxAbs = max(maxAbs, abs(value)); if (abs(value) >= 0.999) clipped = true
            if (index > 0) {
                val difference = abs(value - samples[index - 1])
                derivative += difference
                if (difference > maximumDerivative) { maximumDerivative = difference; maximumDerivativeIndex = index }
            }
        }
        val bands = DoubleArray(12) { band -> goertzelPower(samples, rate, (band + 1) * rate / 26.0) }
        val total = bands.sum().coerceAtLeast(1e-12)
        val centroid = bands.indices.sumOf { index -> bands[index] * (index + 1) }.toDouble() / total
        val flux = previous?.indices?.sumOf { index -> max(0.0, bands[index] - previous[index]) } ?: 0.0
        return Feature(
            rms = sqrt(sum / samples.size), attack = derivative / (samples.size - 1).coerceAtLeast(1),
            flux = flux / total, crest = maxAbs / sqrt(sum / samples.size).coerceAtLeast(1e-9), clipped = clipped,
            bandwidthHz = centroid / bands.size * rate / 2.0, bands = bands, maximumDerivativeIndex = maximumDerivativeIndex,
        )
    }

    private fun goertzelPower(samples: DoubleArray, rate: Int, frequencyHz: Double): Double {
        val coefficient = 2.0 * cos(2.0 * Math.PI * frequencyHz / rate)
        var previous = 0.0; var previous2 = 0.0
        samples.forEach { sample -> val current = sample + coefficient * previous - previous2; previous2 = previous; previous = current }
        return max(0.0, previous2 * previous2 + previous * previous - coefficient * previous * previous2)
    }

    private fun transient(feature: Feature, rate: Int): P6AcousticTransient {
        val coarseCenter = feature.centerUs
        val refinedOnset = coarseCenter + (feature.maximumDerivativeIndex - windowFrames / 2).toLong() * 1_000_000L / rate
        val disagreement = abs(refinedOnset - coarseCenter)
        val baseUncertainty = (windowFrames * 1_000_000L / rate) / 2 + if (feature.snrDb < 12.0) windowFrames * 1_000_000L / rate else 0L
        val uncertainty = max(baseUncertainty, disagreement + 1_000_000L / rate)
        val support = (min(1.0, max(0.0, feature.snrDb / 24.0)) * 0.45 + min(1.0, feature.flux * 3.0) * 0.35 + min(1.0, feature.attack * 20.0) * 0.20)
        return P6AcousticTransient(
            candidateId = "acoustic_$refinedOnset", centerTimeUs = refinedOnset,
            lowerTimeUs = refinedOnset - uncertainty, upperTimeUs = refinedOnset + uncertainty,
            relativeSupport = support, localSnrDb = feature.snrDb, broadbandRise = feature.rms,
            spectralFlux = feature.flux, attackSharpness = feature.attack, clipped = feature.clipped,
            bandwidthHz = feature.bandwidthHz,
            diagnostics = buildList {
                add("SOURCE_UNRESOLVED_TRANSIENT_CANDIDATE")
                add("PCM_LOCAL_DERIVATIVE_ONSET_REFINEMENT")
                if (feature.clipped) add("CLIPPED_AMPLITUDE_NOT_QUANTITATIVE")
            },
            coarseCenterTimeUs = coarseCenter,
            refinedOnsetTimeUs = refinedOnset,
            refinementUncertaintyUs = uncertainty,
        )
    }

    private fun retain(values: MutableList<P6AcousticTransient>, candidate: P6AcousticTransient, limit: Int) {
        val nearby = values.indexOfFirst { abs(it.centerTimeUs - candidate.centerTimeUs) < 80_000L }
        if (nearby >= 0) { if (candidate.relativeSupport > values[nearby].relativeSupport) values[nearby] = candidate; return }
        values += candidate
        while (values.size > limit) {
            val ordered = values.sortedBy { it.centerTimeUs }
            val closestPair = ordered.zipWithNext().minWithOrNull(
                compareBy<Pair<P6AcousticTransient, P6AcousticTransient>> { abs(it.second.centerTimeUs - it.first.centerTimeUs) }
                    .thenBy { min(it.first.relativeSupport, it.second.relativeSupport) },
            ) ?: break
            val (left, right) = closestPair
            // Resource pruning first removes one member of the densest temporal neighborhood,
            // rather than silently deleting an isolated, lower-amplitude alternative elsewhere.
            val discard = if (left.relativeSupport <= right.relativeSupport) left else right
            values.remove(discard)
        }
    }

    private fun median(values: Collection<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted(); return sorted[sorted.size / 2]
    }
}
