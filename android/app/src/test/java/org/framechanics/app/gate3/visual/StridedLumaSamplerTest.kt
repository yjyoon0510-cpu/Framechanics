package org.framechanics.app.gate3.visual

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.util.Random

class StridedLumaSamplerTest {
    @Test
    fun directSamplingMatchesFullCropThenProductionDownsampleAcrossLayouts() {
        val cases = listOf(
            Layout(1920, 1080, 0, 0, 1),
            Layout(1280, 720, 3, 2, 2),
            Layout(641, 359, 5, 4, 1),
            Layout(319, 181, 1, 3, 3),
            Layout(320, 180, 2, 1, 1),
            Layout(17, 11, 4, 2, 2),
        )
        cases.forEachIndexed { caseIndex, layout ->
            val rowStride = (layout.left + layout.width + 3) * layout.pixelStride + 7
            val bytes = ByteArray((layout.top + layout.height + 2) * rowStride)
            Random(23L + caseIndex).nextBytes(bytes)
            val buffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).also { it.position(9) }
            val full = ByteArray(layout.width * layout.height)
            for (y in 0 until layout.height) for (x in 0 until layout.width) {
                full[y * layout.width + x] = buffer.get(
                    (layout.top + y) * rowStride + (layout.left + x) * layout.pixelStride,
                )
            }
            val reference = GrayFrame(layout.width, layout.height, full).downsample(320, 180)
            val actual = StridedLumaSampler.sample(
                buffer, layout.left, layout.top, layout.width, layout.height,
                rowStride, layout.pixelStride, 320, 180,
            )
            assertEquals("width for case $caseIndex", reference.width, actual.width)
            assertEquals("height for case $caseIndex", reference.height, actual.height)
            assertArrayEquals("luma bytes for case $caseIndex", reference.pixels, actual.pixels)
        }
    }

    private data class Layout(
        val width: Int,
        val height: Int,
        val left: Int,
        val top: Int,
        val pixelStride: Int,
    )
}
