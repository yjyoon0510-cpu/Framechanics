package org.framechanics.app.p6

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.contract.Gate3AnalysisConfiguration
import org.framechanics.app.gate3.contract.ObservationQualityLevel
import org.framechanics.app.gate3.visual.GrayFrame
import org.framechanics.app.gate3.visual.SparseFeatureTracker
import org.framechanics.app.gate3.visual.StridedLumaSampler
import org.framechanics.app.gate3.visual.TrackingFrameInput
import java.io.File

/**
 * Exact-codec-PTS, bounded-window visual extractor. Its output is deliberately feature-tracklet
 * evidence, never a claim that a point feature is an entire physical body.
 */
class P7BoundedVisualTrackletExtractor(
    private val maximumFramesPerWindow: Int = 96,
) {
    fun extract(media: File, windows: List<P7FocusedWindow>): List<P7TrackObservation> =
        windows.flatMap { window -> decodeWindow(media, window) }.sortedBy { it.presentationTimeUs }

    private fun decodeWindow(media: File, window: P7FocusedWindow): List<P7TrackObservation> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(media.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return emptyList()
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            extractor.selectTrack(track)
            extractor.seekTo(window.lowerTimeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val requested = MediaFormat(format).also { it.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) }
            val decoder = MediaCodec.createDecoderByType(mime).also { it.configure(requested, null, null, 0); it.start() }
            codec = decoder
            val tracker = SparseFeatureTracker(configuration())
            val session = tracker.newStreamingSession()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var sequence = 0L
            var accepted = 0
            var idle = 0
            while (!outputDone && accepted < maximumFramesPerWindow) {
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
                        if (info.size > 0 && info.presentationTimeUs in window.lowerTimeUs..window.upperTimeUs) {
                            val image = decoder.getOutputImage(outputIndex)
                            if (image != null) image.use { decoded ->
                                val crop = decoded.cropRect
                                val plane = decoded.planes.first()
                                val gray = StridedLumaSampler.sample(
                                    plane = plane.buffer,
                                    cropLeft = crop.left,
                                    cropTop = crop.top,
                                    cropWidth = crop.width(),
                                    cropHeight = crop.height(),
                                    rowStride = plane.rowStride,
                                    pixelStride = plane.pixelStride,
                                    maximumWidth = MAXIMUM_ANALYSIS_WIDTH_PX,
                                    maximumHeight = MAXIMUM_ANALYSIS_HEIGHT_PX,
                                )
                                session.accept(
                                    TrackingFrameInput(
                                        frame(sequence++, info.presentationTimeUs, gray, crop.width(), crop.height()),
                                        gray,
                                    ),
                                )
                                accepted += 1
                            }
                        }
                        outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || info.presentationTimeUs > window.upperTimeUs
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
                idle = if (progressed) 0 else idle + 1
                check(idle < MAXIMUM_IDLE_ITERATIONS) { "Window decoder made no progress" }
            }
            return session.finish().featureObservations.map {
                P7TrackObservation(
                    trackId = "${window.windowId}_${it.trackletId}",
                    presentationTimeUs = it.presentationTimeUs,
                    xPx = it.xPx,
                    yPx = it.yPx,
                    localizationRadiusPx = it.localizationIntervalRadiusPx,
                    evidenceKind = P7TrackEvidenceKind.FEATURE_TRACKLET,
                )
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun frame(sequence: Long, pts: Long, gray: GrayFrame, sourceWidthPx: Int, sourceHeightPx: Int) = DecodedFrameObservation(
        decodedFrameId = "p7_frame_$sequence",
        decoderSequenceIndex = sequence,
        decoderPresentationTimeUs = pts,
        gate2SampleIds = emptyList(),
        sampleIdentityStatus = DecodedSampleIdentityStatus.UNMATCHED_DECODER_PTS,
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
        analysisWidthPx = gray.width,
        analysisHeightPx = gray.height,
        sourceToAnalysisScaleX = gray.width.toDouble() / sourceWidthPx,
        sourceToAnalysisScaleY = gray.height.toDouble() / sourceHeightPx,
        qualityLevel = ObservationQualityLevel.DEGRADED,
        blurScore = 0.0,
        qualityFlags = listOf("P7_WINDOWED_EXACT_CODEC_PTS", "NO_GATE2_SAMPLE_ASSOCIATION_FOR_IMPORTED_MEDIA"),
    )

    private fun configuration() = Gate3AnalysisConfiguration(
        maximumAnalysisWidthPx = MAXIMUM_ANALYSIS_WIDTH_PX,
        maximumAnalysisHeightPx = MAXIMUM_ANALYSIS_HEIGHT_PX,
        maximumFeatureCount = 32,
        pyramidLevels = 3,
        patchRadiusPx = 3,
        searchRadiusPerLevelPx = 3,
        minimumTrackLength = 3,
        maximumOcclusionFrames = 4,
        maximumGlobalHypotheses = 1,
        deterministicSeed = 7_202_610_06L,
    )

    private companion object {
        const val MAXIMUM_ANALYSIS_WIDTH_PX = 320
        const val MAXIMUM_ANALYSIS_HEIGHT_PX = 180
        const val DEQUEUE_TIMEOUT_US = 10_000L
        const val MAXIMUM_IDLE_ITERATIONS = 1_000
    }
}
