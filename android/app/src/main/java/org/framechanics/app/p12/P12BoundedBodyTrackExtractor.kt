package org.framechanics.app.p12

import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import org.framechanics.app.gate3.visual.GrayFrame
import org.framechanics.app.gate3.visual.StridedLumaSampler
import org.framechanics.app.p6.P7FocusedWindow
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/** Decodes bounded windows only; it never replaces or alters the preserved source artifact. */
class P12BoundedBodyTrackExtractor(
    private val maximumFramesPerWindow: Int = 120,
    private val lumaDifferenceThreshold: Int = 20,
    private val minimumRegionPixels: Int = 12,
) {
    fun extract(media: File, windows: List<P7FocusedWindow>): P12BodyReconstruction {
        val requests = windows.map { window ->
            P12DecodeRequest(media.canonicalPath, FIRST_VIDEO_TRACK, window.lowerTimeUs, window.upperTimeUs, maximumFramesPerWindow, lumaDifferenceThreshold, minimumRegionPixels) to window
        }
        // Multiple hypotheses may reuse one exact decode request; distinct intervals, streams, or
        // processing configurations remain separate observations.
        val decoded = P12DecodeRequestPlanner.distinct(requests)
            .map { (_, window) -> decodeWindow(media, window) }
        // Focused windows can overlap. A presentation timestamp from the same immutable media
        // source is one observation, not independent duplicate body evidence. Assemble identity
        // once over the ordered unique PTS observations so an identity may retain its lawful
        // pre/post evidence across a window boundary.
        val mergedFrames = P12FrameObservationMerger.merge(decoded.flatMap { it.frames })
        val regionTracks = P12BodyTrackAssembler().assemble(mergedFrames, "p12_region_")
        val bodies = P12CoherentBoundaryBodyAssembler().assemble(regionTracks, "p12_body_")
        val foreground = P12TemporalForegroundReconstruction.reconstruct(
            decoded.flatMap { it.grayFrames }, lumaDifferenceThreshold, minimumRegionPixels,
        )
        // Foreground proposals do not erase independent inter-frame evidence. Persistent change
        // regions outside every foreground body remain unresolved alternative participants.
        val unexplained = foreground?.let { proposal -> unexplainedChangeTracks(regionTracks, proposal.tracks) }.orEmpty()
        return P12BodyReconstruction(
            tracks = foreground?.tracks?.plus(unexplained) ?: bodies.bodies + bodies.unpairedEvidence,
            globalChangeFractions = mergedFrames.map { it.globalChangeFraction },
            diagnostics = decoded.flatMap { it.diagnostics }.distinct() + foreground?.diagnostics.orEmpty() +
                listOf(
                    "P12_OVERLAPPING_WINDOW_PTS_OBSERVATIONS_DEDUPLICATED",
                    "P12_ANALYZED_RASTER=320x180",
                    "P12_COHERENT_BOUNDARY_BODIES=${bodies.bodies.size}",
                    "P12_UNPAIRED_MOTION_REGION_ALTERNATIVES=${bodies.unpairedEvidence.size}",
                    "P12_FOREGROUND_UNEXPLAINED_CHANGE_ALTERNATIVES=${unexplained.size}",
                    if (foreground == null) "P12_INTERFRAME_BOUNDARY_RECONSTRUCTION_SELECTED" else "P12_TEMPORAL_FOREGROUND_RECONSTRUCTION_SELECTED",
                ),
        )
    }

    private fun unexplainedChangeTracks(changeTracks: List<P12BodyTrack>, foreground: List<P12BodyTrack>): List<P12BodyTrack> =
        changeTracks.filter { change ->
            val explained = change.samples.count { sample ->
                foreground.any { body -> body.samples.any { candidate ->
                    candidate.presentationTimeUs == sample.presentationTimeUs &&
                        abs(candidate.centerXPx - sample.centerXPx) <= (candidate.widthPx + sample.widthPx) / 2.0 + max(candidate.localizationRadiusPx, sample.localizationRadiusPx) &&
                        abs(candidate.centerYPx - sample.centerYPx) <= (candidate.heightPx + sample.heightPx) / 2.0 + max(candidate.localizationRadiusPx, sample.localizationRadiusPx)
                } }
            }
            explained * 5 < change.samples.size * 3
        }.map { it.copy(identityStatus = P12BodyIdentityStatus.AMBIGUOUS_ASSOCIATION,
            diagnostics = (it.diagnostics + "CHANGE_REGION_NOT_EXPLAINED_BY_TEMPORAL_FOREGROUND").distinct()) }

    private fun decodeWindow(media: File, window: P7FocusedWindow): P12DecodedWindow {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(media.absolutePath)
            val videoTrack = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return P12DecodedWindow(emptyList(), listOf("P12_NO_DECODABLE_VIDEO_TRACK"), emptyList())
            val inputFormat = extractor.getTrackFormat(videoTrack)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return P12DecodedWindow(emptyList(), listOf("P12_VIDEO_MIME_MISSING"), emptyList())
            extractor.selectTrack(videoTrack)
            extractor.seekTo(window.lowerTimeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val requested = MediaFormat(inputFormat).also { it.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) }
            val decoder = MediaCodec.createDecoderByType(mime).also { it.configure(requested, null, null, 0); it.start() }
            codec = decoder
            val regionExtractor = P12MotionRegionExtractor(lumaDifferenceThreshold, minimumRegionPixels)
            val frames = mutableListOf<P12FrameRegions>()
            val grayFrames = mutableListOf<P12TemporalForegroundReconstruction.Observation>()
            val info = MediaCodec.BufferInfo()
            var previous: GrayFrame? = null
            var inputDone = false
            var outputDone = false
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
                            decoder.getOutputImage(outputIndex)?.use { image ->
                                val current = image.sampleLuma()
                                previous?.let { frames += regionExtractor.regions(it, current, info.presentationTimeUs) }
                                grayFrames += P12TemporalForegroundReconstruction.Observation(info.presentationTimeUs, current)
                                previous = current
                                accepted += 1
                            }
                        }
                        outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || info.presentationTimeUs > window.upperTimeUs
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
                idle = if (progressed) 0 else idle + 1
                check(idle < MAXIMUM_IDLE_ITERATIONS) { "P12 window decoder made no progress" }
            }
            return P12DecodedWindow(
                frames = frames,
                diagnostics = listOf(
                    "P12_WINDOWED_CODEC_PTS_MOTION_REGIONS",
                    "P12_MOTION_REGIONS_ARE_BODY_CANDIDATE_EVIDENCE_NOT_CONTACT",
                    "P12_SHADOW_REFLECTION_DEFORMATION_AND_ROTATION_ALTERNATIVES_NOT_EXCLUDED",
                ) + window.diagnostics,
                grayFrames = grayFrames,
            )
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun Image.sampleLuma(): GrayFrame {
        check(format == ImageFormat.YUV_420_888)
        val crop = cropRect
        val plane = planes.first()
        return StridedLumaSampler.sample(
            plane.buffer,
            crop.left,
            crop.top,
            crop.width(),
            crop.height(),
            plane.rowStride,
            plane.pixelStride,
            320,
            180,
        )
    }

    private companion object {
        const val DEQUEUE_TIMEOUT_US = 10_000L
        const val MAXIMUM_IDLE_ITERATIONS = 1_000
        const val FIRST_VIDEO_TRACK = "FIRST_VIDEO_TRACK"
    }
}

internal data class P12DecodeRequest(
    val sourceMediaCanonicalPath: String,
    val streamSelection: String,
    val lowerTimeUs: Long,
    val upperTimeUs: Long,
    val maximumFrames: Int,
    val lumaDifferenceThreshold: Int,
    val minimumRegionPixels: Int,
)

internal object P12DecodeRequestPlanner {
    fun <T> distinct(requests: List<Pair<P12DecodeRequest, T>>): List<Pair<P12DecodeRequest, T>> =
        requests.sortedWith(compareBy<Pair<P12DecodeRequest, T>> { it.first.lowerTimeUs }.thenBy { it.first.upperTimeUs })
            .distinctBy { it.first }
}

internal data class P12DecodedWindow(
    val frames: List<P12FrameRegions>,
    val diagnostics: List<String>,
    val grayFrames: List<P12TemporalForegroundReconstruction.Observation>,
)

internal object P12FrameObservationMerger {
    /**
     * A PTS identifies the same decoded source frame across overlapping focused windows. Prefer
     * the extraction with more retained regions when a lower-boundary window has no predecessor
     * frame for its first difference; this is deterministic and never combines pixels from both.
     */
    fun merge(frames: List<P12FrameRegions>): List<P12FrameRegions> =
        frames.groupBy { it.presentationTimeUs }
            .toSortedMap()
            .map { (_, alternatives) -> alternatives.maxWith(compareBy<P12FrameRegions> { it.regions.size }.thenBy { it.globalChangeFraction }) }
}
