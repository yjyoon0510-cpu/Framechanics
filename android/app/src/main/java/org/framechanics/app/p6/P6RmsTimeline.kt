package org.framechanics.app.p6

import kotlin.math.sqrt
import kotlin.math.abs

/** A 10 ms decoded-PCM measurement. Amplitude is normalized sample full scale, not Pa or dB SPL. */
data class P6RmsBin(
    val startTimeUs: Long,
    val endTimeUs: Long,
    val rmsFullScale: Double,
    val sampleFrameCount: Long,
    val partialWindow: Boolean = false,
)

/**
 * Bounded, audio-time-indexed RMS timeline. The strongest interval is maintained over the entire
 * decoded stream even if the persisted waveform reaches its explicit bin limit.
 */
data class P6RmsTimeline(
    val binWidthUs: Long,
    val timelineOrigin: String,
    val sampleRateHz: Int?,
    val channelCount: Int?,
    val decodedFrameCount: Long,
    val firstSampleTimeUs: Long?,
    val lastSampleEndTimeUs: Long?,
    val bins: List<P6RmsBin>,
    val maximumBin: P6RmsBin?,
    val equalMaximumBinCount: Int,
    val waveformTruncated: Boolean,
    val diagnostics: List<String>,
    val maximumBins: List<P6RmsBin> = maximumBin?.let { listOf(it) }.orEmpty(),
    val maximumBinsTruncated: Boolean = false,
) {
    companion object {
        const val BIN_WIDTH_US = 10_000L
        const val MAXIMUM_STORED_BINS = 60_000
    }
}

/** Accumulates channel-mean-square samples without retaining decoded PCM. */
internal class P6RmsTimelineAccumulator(
    private val maximumStoredBins: Int = P6RmsTimeline.MAXIMUM_STORED_BINS,
) {
    init { require(maximumStoredBins > 0) }

    private val bins = ArrayList<P6RmsBin>(minOf(maximumStoredBins, 4096))
    private val diagnostics = linkedSetOf<String>()
    private var currentIndex: Long? = null
    private var sumSquares = 0.0
    private var sampleFrames = 0L
    private var peak: P6RmsBin? = null
    private var tiedMaxima = 0
    private val maximumBins = mutableListOf<P6RmsBin>()
    private var maximumBinsTruncated = false
    private var frameCount = 0L
    private var truncated = false
    private var rate: Int? = null
    private var channels: Int? = null
    private var firstUs: Long? = null
    private var lastEndUs: Long? = null

    fun observe(timeUs: Long, channelMeanSquare: Double, sampleRateHz: Int, channelCount: Int) {
        require(channelMeanSquare.isFinite() && channelMeanSquare >= 0.0)
        if (rate == null) rate = sampleRateHz
        if (channels == null) channels = channelCount
        if (rate != sampleRateHz || channels != channelCount) {
            if (rate != sampleRateHz) diagnostics += "AUDIO_SAMPLE_RATE_CHANGED"
            if (channels != channelCount) diagnostics += "AUDIO_CHANNEL_COUNT_CHANGED"
            flush()
            currentIndex = null
            rate = sampleRateHz
            channels = channelCount
        }
        val index = Math.floorDiv(timeUs, P6RmsTimeline.BIN_WIDTH_US)
        val active = currentIndex
        if (active != null && index != active) {
            flush()
            if (index < active) diagnostics += "AUDIO_PTS_REORDERED_RMS_SEGMENTED"
            else if (index > active + 1L) diagnostics += "AUDIO_PTS_GAP_RMS_BINS_ABSENT"
        }
        currentIndex = index
        sumSquares += channelMeanSquare
        sampleFrames += 1L
        frameCount += 1L
        if (firstUs == null || timeUs < firstUs!!) firstUs = timeUs
        val endUs = timeUs + 1_000_000L / sampleRateHz
        if (lastEndUs == null || endUs > lastEndUs!!) lastEndUs = endUs
    }

    fun finish(): P6RmsTimeline {
        flush()
        val notes = diagnostics.toMutableList()
        if (frameCount == 0L) notes += "NO_DECODABLE_AUDIO_SAMPLES"
        if (truncated) notes += "RMS_WAVEFORM_BIN_LIMIT_REACHED"
        return P6RmsTimeline(
            binWidthUs = P6RmsTimeline.BIN_WIDTH_US,
            timelineOrigin = "audio_stream_time_zero",
            sampleRateHz = rate.takeUnless { "AUDIO_SAMPLE_RATE_CHANGED" in diagnostics },
            channelCount = channels.takeUnless { "AUDIO_CHANNEL_COUNT_CHANGED" in diagnostics },
            decodedFrameCount = frameCount,
            firstSampleTimeUs = firstUs,
            lastSampleEndTimeUs = lastEndUs,
            bins = bins.toList(),
            maximumBin = peak,
            equalMaximumBinCount = tiedMaxima,
            waveformTruncated = truncated,
            diagnostics = notes,
            maximumBins = maximumBins.toList(),
            maximumBinsTruncated = maximumBinsTruncated,
        )
    }

    private fun flush() {
        val index = currentIndex ?: return
        if (sampleFrames == 0L) return
        val bin = P6RmsBin(
            startTimeUs = index * P6RmsTimeline.BIN_WIDTH_US,
            endTimeUs = (index + 1L) * P6RmsTimeline.BIN_WIDTH_US,
            rmsFullScale = sqrt(sumSquares / sampleFrames),
            sampleFrameCount = sampleFrames,
            partialWindow = abs(sampleFrames - (requireNotNull(rate) * P6RmsTimeline.BIN_WIDTH_US / 1_000_000.0)) > 1.0,
        )
        if (peak == null || bin.rmsFullScale > peak!!.rmsFullScale + 1e-12) {
            peak = bin
            tiedMaxima = 1
            maximumBins.clear()
            maximumBinsTruncated = false
            maximumBins += bin
        } else if (kotlin.math.abs(bin.rmsFullScale - peak!!.rmsFullScale) <= 1e-12) {
            tiedMaxima += 1
            if (maximumBins.size < MAXIMUM_TIED_MAXIMA_RETAINED) maximumBins += bin else maximumBinsTruncated = true
        }
        if (bins.size < maximumStoredBins) bins += bin else truncated = true
        sumSquares = 0.0
        sampleFrames = 0L
    }

    private companion object { const val MAXIMUM_TIED_MAXIMA_RETAINED = 8 }
}
