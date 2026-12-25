package org.framechanics.app.p6

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.File
import kotlin.math.abs

/**
 * Bounded coarse motion observation around already-retained acoustic candidate windows.
 * It does not segment bodies or infer world coordinates; track IDs therefore remain empty.
 */
class P6VisualMotionProbe {
    fun observe(media: File, candidates: List<P6AcousticTransient>): List<P6VisualMotionEvidence> {
        if (candidates.isEmpty()) return emptyList()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(media.absolutePath)
            candidates.mapNotNull { candidate -> observeCandidate(retriever, candidate) }
        } finally {
            retriever.release()
        }
    }

    private fun observeCandidate(
        retriever: MediaMetadataRetriever,
        candidate: P6AcousticTransient,
    ): P6VisualMotionEvidence? {
        val before = frame(retriever, candidate.centerTimeUs - WINDOW_US)
        val center = frame(retriever, candidate.centerTimeUs)
        val after = frame(retriever, candidate.centerTimeUs + WINDOW_US)
        try {
            if (before == null || center == null || after == null) return null
            val earlyDifference = difference(before, center)
            val lateDifference = difference(center, after)
            return P6VisualMotionEvidence(
                centerTimeUs = candidate.centerTimeUs,
                supportWindowUs = WINDOW_US,
                trackIds = emptyList(),
                preVelocityPxPerSecond = emptyMap(),
                postVelocityPxPerSecond = emptyMap(),
                changeStrength = ((earlyDifference + lateDifference) / 2.0).coerceIn(0.0, 1.0),
                diagnostics = listOf(
                    "COARSE_IMAGE_SPACE_MOTION_OBSERVATION",
                    "NO_BODY_SEGMENTATION_OR_IDENTITY_ASSIGNED",
                    "RETRIEVER_FRAME_TIME_MAY_BE_NEARBY_NOT_EXACT",
                ),
            )
        } finally {
            before?.recycle()
            center?.recycle()
            after?.recycle()
        }
    }

    private fun frame(retriever: MediaMetadataRetriever, timeUs: Long): Bitmap? =
        retriever.getFrameAtTime(timeUs.coerceAtLeast(0L), MediaMetadataRetriever.OPTION_CLOSEST)

    private fun difference(left: Bitmap, right: Bitmap): Double {
        val width = minOf(left.width, right.width)
        val height = minOf(left.height, right.height)
        if (width <= 0 || height <= 0) return 0.0
        var total = 0.0
        var count = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val a = left.getPixel(x, y)
                val b = right.getPixel(x, y)
                total += abs(((a shr 16) and 0xff) - ((b shr 16) and 0xff)) / 255.0
                total += abs(((a shr 8) and 0xff) - ((b shr 8) and 0xff)) / 255.0
                total += abs((a and 0xff) - (b and 0xff)) / 255.0
                count += 3
                x += SAMPLE_STEP_PX
            }
            y += SAMPLE_STEP_PX
        }
        return if (count == 0) 0.0 else total / count
    }

    private companion object {
        const val WINDOW_US = 50_000L
        const val SAMPLE_STEP_PX = 16
    }
}
