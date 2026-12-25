package org.framechanics.app.p23

import android.graphics.ImageFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.contract.ObservationQualityLevel
import org.framechanics.app.gate3.visual.GrayFrame
import org.framechanics.app.gate3.visual.SparseFeatureTracker
import org.framechanics.app.gate3.visual.StridedLumaSampler
import org.framechanics.app.gate3.visual.TrackingFrameInput
import java.io.File

/**
 * Bounded full-clip MediaCodec feature extraction for the P23 fallback. The source MP4 is read
 * only and all retained positions use decoder-provided PTS; decoder order is never a time model.
 */
class P23FullClipMotionExtractor(
    private val maximumFrames: Int = 360,
    private val assembler: P23DominantMotionAssembler = P23DominantMotionAssembler(),
) {
    init { require(maximumFrames >= 24) }

    fun extract(media: File): P23DominantMotionResult {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(media.absolutePath)
            val videoTrack = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return withheld("P23_NO_DECODABLE_VIDEO_TRACK")
            val inputFormat = extractor.getTrackFormat(videoTrack)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return withheld("P23_VIDEO_MIME_MISSING")
            extractor.selectTrack(videoTrack)
            val requested = MediaFormat(inputFormat).also {
                it.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            }
            val decoder = MediaCodec.createDecoderByType(mime).also { it.configure(requested, null, null, 0); it.start() }
            codec = decoder
            val trackingConfiguration = P23TrackingCore.configuration()
            val tracker = SparseFeatureTracker(trackingConfiguration)
            val session = tracker.newStreamingSession()
            val info = MediaCodec.BufferInfo()
            var sequence = 0L
            var accepted = 0
            var inputDone = false
            var outputDone = false
            var idle = 0
            while (!outputDone && accepted < maximumFrames) {
                var progressed = false
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val input = requireNotNull(decoder.getInputBuffer(inputIndex)).also { it.clear() }
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, extractor.sampleFlags)
                            extractor.advance()
                        }
                        progressed = true
                    }
                }
                when (val outputIndex = decoder.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> progressed = true
                    in 0..Int.MAX_VALUE -> {
                        progressed = true
                        if (info.size > 0) decoder.getOutputImage(outputIndex)?.use { image ->
                            check(image.format == ImageFormat.YUV_420_888)
                            val crop = image.cropRect
                            val plane = image.planes.first()
                            val gray = StridedLumaSampler.sample(
                                plane.buffer,
                                crop.left,
                                crop.top,
                                crop.width(),
                                crop.height(),
                                plane.rowStride,
                                plane.pixelStride,
                                trackingConfiguration.maximumAnalysisWidthPx,
                                trackingConfiguration.maximumAnalysisHeightPx,
                            )
                            session.accept(TrackingFrameInput(
                                frame(sequence++, info.presentationTimeUs, crop.width(), crop.height(), gray),
                                gray,
                            ))
                            accepted += 1
                        }
                        outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
                idle = if (progressed) 0 else idle + 1
                check(idle < MAXIMUM_IDLE_ITERATIONS) { "P23 full-clip decoder made no progress" }
            }
            val tracked = session.finish()
            val result = P23TrackingCore.reconstruct(tracked, assembler)
            return result.copy(diagnostics = result.diagnostics + listOf(
                "P23_FULL_CLIP_MEDIACODEC_FEATURE_FLOW",
                "P23_DECODED_FRAMES=$accepted",
                "P23_FEATURE_LINKS=${tracked.links.size}",
            ))
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun withheld(reason: String) = P23DominantMotionResult(null, null, null, null, listOf(reason, "P23_DOMINANT_MOTION_REGION_WITHHELD"))

    private fun frame(sequence: Long, pts: Long, sourceWidth: Int, sourceHeight: Int, gray: GrayFrame) = DecodedFrameObservation(
        decodedFrameId = "p23_frame_$sequence",
        decoderSequenceIndex = sequence,
        decoderPresentationTimeUs = pts,
        gate2SampleIds = emptyList(),
        sampleIdentityStatus = DecodedSampleIdentityStatus.UNMATCHED_DECODER_PTS,
        sourceWidthPx = sourceWidth,
        sourceHeightPx = sourceHeight,
        analysisWidthPx = gray.width,
        analysisHeightPx = gray.height,
        sourceToAnalysisScaleX = gray.width.toDouble() / sourceWidth,
        sourceToAnalysisScaleY = gray.height.toDouble() / sourceHeight,
        qualityLevel = ObservationQualityLevel.DEGRADED,
        blurScore = 0.0,
        qualityFlags = listOf("P23_FULL_CLIP_EXACT_CODEC_PTS", "P23_NO_GATE2_FRAME_ASSOCIATION"),
    )

    private companion object {
        const val DEQUEUE_TIMEOUT_US = 10_000L
        const val MAXIMUM_IDLE_ITERATIONS = 1_000
    }
}
