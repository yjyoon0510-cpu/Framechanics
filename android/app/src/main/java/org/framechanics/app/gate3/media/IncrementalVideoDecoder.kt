package org.framechanics.app.gate3.media

import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.ingest.Gate2VideoSampleRef
import org.framechanics.app.gate3.visual.GrayFrame
import java.io.File
import kotlin.math.max

data class DecodedGrayFrame(
    val decoderSequenceIndex: Long,
    val presentationTimeUs: Long,
    val sourceWidthPx: Int,
    val sourceHeightPx: Int,
    val gray: GrayFrame,
)

data class VideoDecodeSummary(
    val decoderName: String,
    val inputMimeType: String,
    val declaredWidthPx: Int,
    val declaredHeightPx: Int,
    val declaredRotationDegrees: Int?,
    val decodedFrameCount: Int,
    val reachedEndOfStream: Boolean,
    val maximumEstimatedDecoderOutputBytes: Long,
)

fun interface IncrementalVideoDecoder {
    /** Frames are valid only during [onFrame]; callers must copy anything they retain. */
    fun decode(videoFile: File, maximumFrames: Int, onFrame: (DecodedGrayFrame) -> Unit): VideoDecodeSummary
}

data class SampleIdentityMatch(
    val status: DecodedSampleIdentityStatus,
    val gate2SampleIds: List<String>,
)

class ExactPresentationTimeMatcher(samples: List<Gate2VideoSampleRef>) {
    private val samplesByPresentationTime = samples.groupBy { it.presentationTimeUs }

    fun match(decoderPresentationTimeUs: Long): SampleIdentityMatch {
        val matches = samplesByPresentationTime[decoderPresentationTimeUs].orEmpty()
            .sortedWith(compareBy<Gate2VideoSampleRef> { it.containerSampleIndex }.thenBy { it.sampleId })
        return SampleIdentityMatch(
            status = when (matches.size) {
                0 -> DecodedSampleIdentityStatus.UNMATCHED_DECODER_PTS
                1 -> DecodedSampleIdentityStatus.EXACT_PTS_UNIQUE
                else -> DecodedSampleIdentityStatus.AMBIGUOUS_DUPLICATE_PTS
            },
            gate2SampleIds = matches.map { it.sampleId },
        )
    }
}

/**
 * Incremental decoder for Gate 3. It retains one output luma plane at a time and never materializes
 * the full recording. Output identity is the codec's presentation timestamp, not decoder ordinal.
 */
class AndroidIncrementalVideoDecoder : IncrementalVideoDecoder {
    override fun decode(
        videoFile: File,
        maximumFrames: Int,
        onFrame: (DecodedGrayFrame) -> Unit,
    ): VideoDecodeSummary {
        require(videoFile.isFile) { "Video file does not exist" }
        require(maximumFrames > 0) { "maximumFrames must be positive" }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(videoFile.absolutePath)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("No video track is present")
            val sourceFormat = extractor.getTrackFormat(trackIndex)
            val mime = requireNotNull(sourceFormat.getString(MediaFormat.KEY_MIME))
            val declaredWidth = sourceFormat.getInteger(MediaFormat.KEY_WIDTH)
            val declaredHeight = sourceFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val rotation = sourceFormat.optionalInteger(MediaFormat.KEY_ROTATION)
            extractor.selectTrack(trackIndex)

            val requestedFormat = MediaFormat(sourceFormat)
            requestedFormat.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )
            codec = MediaCodec.createDecoderByType(mime)
            val decoderName = codec.name
            codec.configure(requestedFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputEnded = false
            var outputEnded = false
            var decodedCount = 0
            var sequenceIndex = 0L
            var maximumOutputBytes = 0L
            var idleIterations = 0
            while (!outputEnded && decodedCount < maximumFrames) {
                var progressed = false
                if (!inputEnded) {
                    val inputIndex = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val input = requireNotNull(codec.getInputBuffer(inputIndex))
                        input.clear()
                        val sampleSize = extractor.readSampleData(input, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEnded = true
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, extractor.sampleFlags)
                            extractor.advance()
                        }
                        progressed = true
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
                when {
                    outputIndex >= 0 -> {
                        progressed = true
                        val isCodecConfiguration = bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (!isCodecConfiguration && bufferInfo.size > 0 && decodedCount < maximumFrames) {
                            val image = codec.getOutputImage(outputIndex)
                                ?: error("Decoder did not expose a flexible YUV output image")
                            image.use { decodedImage ->
                                val gray = decodedImage.copyLumaPlane()
                                maximumOutputBytes = max(maximumOutputBytes, gray.pixels.size.toLong())
                                onFrame(
                                    DecodedGrayFrame(
                                        decoderSequenceIndex = sequenceIndex++,
                                        presentationTimeUs = bufferInfo.presentationTimeUs,
                                        sourceWidthPx = gray.width,
                                        sourceHeightPx = gray.height,
                                        gray = gray,
                                    ),
                                )
                                decodedCount += 1
                            }
                        }
                        outputEnded = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(outputIndex, false)
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> progressed = true
                }
                idleIterations = if (progressed) 0 else idleIterations + 1
                check(idleIterations < MAXIMUM_IDLE_ITERATIONS) { "Decoder made no progress" }
            }
            return VideoDecodeSummary(
                decoderName = decoderName,
                inputMimeType = mime,
                declaredWidthPx = declaredWidth,
                declaredHeightPx = declaredHeight,
                declaredRotationDegrees = rotation,
                decodedFrameCount = decodedCount,
                reachedEndOfStream = outputEnded,
                maximumEstimatedDecoderOutputBytes = maximumOutputBytes,
            )
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
                // A configure/start failure leaves no running codec to stop.
            }
            codec?.release()
            extractor.release()
        }
    }

    private fun Image.copyLumaPlane(): GrayFrame {
        check(format == ImageFormat.YUV_420_888) { "Expected YUV_420_888 output, received $format" }
        val crop = cropRect
        val width = crop.width()
        val height = crop.height()
        check(width > 0 && height > 0) { "Decoder returned an empty crop rectangle" }
        val plane = planes.first()
        val buffer = plane.buffer.duplicate()
        val output = ByteArray(width * height)
        for (y in 0 until height) {
            val rowStart = (crop.top + y) * plane.rowStride + crop.left * plane.pixelStride
            for (x in 0 until width) {
                output[y * width + x] = buffer.get(rowStart + x * plane.pixelStride)
            }
        }
        return GrayFrame(width, height, output)
    }

    private fun MediaFormat.optionalInteger(key: String): Int? =
        if (containsKey(key)) getInteger(key) else null

    companion object {
        private const val DEQUEUE_TIMEOUT_US = 10_000L
        private const val MAXIMUM_IDLE_ITERATIONS = 1_000
    }
}
