package org.framechanics.app.p6

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.File
import kotlin.math.abs

enum class P7VisualSignalStatus {
    NOT_NEAR_BLACK,
    NEAR_BLACK_UNINFORMATIVE,
    UNASSESSED,
}

data class P7VisualScanResult(
    val durationUs: Long?,
    val candidates: List<P7VisualScanCandidate>,
    val signalStatus: P7VisualSignalStatus,
    val maximumLumaP99Code: Int?,
    val assessedFrameCount: Int,
)

/** A deliberately narrow refusal: these code values cannot support motion from this decoder. */
internal object P7NearBlackScreen {
    const val MAXIMUM_UNINFORMATIVE_P99_CODE = 24
    private const val MINIMUM_ASSESSED_FRAMES = 4

    fun status(upperCodes: List<Int>): P7VisualSignalStatus = when {
        upperCodes.size < MINIMUM_ASSESSED_FRAMES -> P7VisualSignalStatus.UNASSESSED
        upperCodes.max() <= MAXIMUM_UNINFORMATIVE_P99_CODE -> P7VisualSignalStatus.NEAR_BLACK_UNINFORMATIVE
        else -> P7VisualSignalStatus.NOT_NEAR_BLACK
    }

    fun upperCode(histogram: IntArray, count: Int): Int {
        require(histogram.size == 256 && count > 0)
        val rank = (count * 99 + 99) / 100
        var seen = 0
        for (code in histogram.indices) {
            seen += histogram[code]
            if (seen >= rank) return code
        }
        return 255
    }
}

/**
 * Pass-one visual activity sampler for an imported container.  It retains neither decoded
 * frames nor a body claim: its only purpose is to nominate bounded pass-two windows when
 * decodable audio is missing or uninformative.
 *
 * Retriever timestamps are deliberately never emitted as trajectory PTS.  Pass two re-decodes
 * the nominated interval through MediaCodec and uses the decoder's presentation timestamps.
 */
class P7BoundedVisualActivitySampler(
    private val maximumSamplePairs: Int = 16,
    private val sampleWidthPx: Int = 160,
    private val sampleHeightPx: Int = 90,
) {
    init {
        require(maximumSamplePairs >= 2)
        require(sampleWidthPx > 0 && sampleHeightPx > 0)
    }

    fun scan(media: File): P7VisualScanResult {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(media.absolutePath)
            val durationUs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.times(1_000L)
            if (durationUs == null || durationUs <= 0L) return P7VisualScanResult(null, emptyList(), P7VisualSignalStatus.UNASSESSED, null, 0)
            val pairCount = maximumSamplePairs.coerceAtMost((durationUs / 80_000L).toInt().coerceAtLeast(2))
            val times = (0 until pairCount).map { index -> durationUs * index / (pairCount - 1) }
            val upperCodes = mutableListOf<Int>()
            val candidates = times.zipWithNext().mapNotNull { (leftTime, rightTime) ->
                val left = frame(retriever, leftTime)
                val right = frame(retriever, rightTime)
                try {
                    left?.let { upperCodes += upperLumaCode(it) }
                    right?.let { upperCodes += upperLumaCode(it) }
                    if (left == null || right == null) null else {
                        val support = difference(left, right)
                        // This is a bounded relative activity ranking, never a calibrated score.
                        if (support < MINIMUM_ACTIVITY) null else P7VisualScanCandidate(
                            candidateId = "visual_scan_${(leftTime + rightTime) / 2}",
                            centerTimeUs = (leftTime + rightTime) / 2,
                            relativeMotionSupport = support,
                            diagnostics = listOf(
                                "COARSE_RETRIEVER_VISUAL_ACTIVITY_ONLY",
                                "RETRIEVER_TIMESTAMP_NOT_USED_FOR_NUMERIC_TRAJECTORY",
                            ),
                        )
                    }
                } finally {
                    left?.recycle()
                    right?.recycle()
                }
            }.sortedByDescending { it.relativeMotionSupport }.take(MAXIMUM_VISUAL_CANDIDATES).sortedBy { it.centerTimeUs }
            P7VisualScanResult(durationUs, candidates, P7NearBlackScreen.status(upperCodes), upperCodes.maxOrNull(), upperCodes.size)
        } finally {
            retriever.release()
        }
    }

    private fun frame(retriever: MediaMetadataRetriever, timeUs: Long): Bitmap? =
        retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, sampleWidthPx, sampleHeightPx)

    private fun upperLumaCode(frame: Bitmap): Int {
        val histogram = IntArray(256)
        var count = 0
        for (y in 0 until frame.height step QUALITY_SAMPLE_STRIDE_PX) for (x in 0 until frame.width step QUALITY_SAMPLE_STRIDE_PX) {
            val pixel = frame.getPixel(x, y)
            val red = (pixel shr 16) and 0xff
            val green = (pixel shr 8) and 0xff
            val blue = pixel and 0xff
            val luma = (77 * red + 150 * green + 29 * blue + 128) shr 8
            histogram[luma] += 1
            count += 1
        }
        return P7NearBlackScreen.upperCode(histogram, count)
    }

    private fun difference(left: Bitmap, right: Bitmap): Double {
        val width = minOf(left.width, right.width)
        val height = minOf(left.height, right.height)
        if (width <= 0 || height <= 0) return 0.0
        var total = 0.0
        var count = 0
        for (y in 0 until height step SAMPLE_STRIDE_PX) for (x in 0 until width step SAMPLE_STRIDE_PX) {
            val a = left.getPixel(x, y)
            val b = right.getPixel(x, y)
            total += abs(((a shr 16) and 0xff) - ((b shr 16) and 0xff)) / 255.0
            total += abs(((a shr 8) and 0xff) - ((b shr 8) and 0xff)) / 255.0
            total += abs((a and 0xff) - (b and 0xff)) / 255.0
            count += 3
        }
        return if (count == 0) 0.0 else total / count
    }

    private companion object {
        const val SAMPLE_STRIDE_PX = 8
        const val QUALITY_SAMPLE_STRIDE_PX = 4
        const val MINIMUM_ACTIVITY = 0.015
        const val MAXIMUM_VISUAL_CANDIDATES = 6
    }
}
