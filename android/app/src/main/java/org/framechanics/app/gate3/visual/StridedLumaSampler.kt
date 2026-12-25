package org.framechanics.app.gate3.visual

import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Copies only the luma samples that [GrayFrame.downsample] would retain. The
 * decoder crop and both plane strides are part of the observation mapping.
 */
internal object StridedLumaSampler {
    fun sample(
        plane: ByteBuffer,
        cropLeft: Int,
        cropTop: Int,
        cropWidth: Int,
        cropHeight: Int,
        rowStride: Int,
        pixelStride: Int,
        maximumWidth: Int,
        maximumHeight: Int,
    ): GrayFrame {
        require(cropLeft >= 0 && cropTop >= 0 && cropWidth > 0 && cropHeight > 0)
        require(rowStride > 0 && pixelStride > 0 && maximumWidth > 0 && maximumHeight > 0)
        val last = (cropTop.toLong() + cropHeight - 1L) * rowStride +
            (cropLeft.toLong() + cropWidth - 1L) * pixelStride
        require(last < plane.limit()) { "Decoded luma crop exceeds its plane buffer" }

        val scale = min(1.0, min(maximumWidth.toDouble() / cropWidth, maximumHeight.toDouble() / cropHeight))
        val targetWidth = max(1, (cropWidth * scale).roundToInt())
        val targetHeight = max(1, (cropHeight * scale).roundToInt())
        val output = ByteArray(targetWidth * targetHeight)
        val source = plane.duplicate()
        for (y in 0 until targetHeight) {
            val sourceY = if (scale >= 1.0) y else min(cropHeight - 1, ((y + 0.5) / scale).toInt())
            val row = (cropTop + sourceY) * rowStride
            for (x in 0 until targetWidth) {
                val sourceX = if (scale >= 1.0) x else min(cropWidth - 1, ((x + 0.5) / scale).toInt())
                output[y * targetWidth + x] = source.get(row + (cropLeft + sourceX) * pixelStride)
            }
        }
        return GrayFrame(targetWidth, targetHeight, output)
    }
}
