package org.framechanics.app.gate2.media

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import org.framechanics.app.gate2.contract.DecodeCheck
import org.framechanics.app.gate2.contract.DecodeCheckStatus
import java.io.File

class AndroidMediaExtractorSampleSource : VideoSampleSource {
    override fun inspect(file: File, consumer: (ContainerSample) -> Unit): VideoSourceResult {
        val extractor = MediaExtractor()
        try {
            try {
                extractor.setDataSource(file.absolutePath)
            } catch (error: Throwable) {
                throw VideoSourceException(
                    VideoSourceFailureCode.CORRUPT_OR_TRUNCATED_MEDIA,
                    "MediaExtractor could not open ${file.name}: ${error.message}",
                    error,
                )
            }
            val videoTracks = (0 until extractor.trackCount).mapNotNull { trackIndex ->
                val format = extractor.getTrackFormat(trackIndex)
                val mime = format.stringOrNull(MediaFormat.KEY_MIME)
                if (mime?.startsWith("video/") == true) trackIndex to format else null
            }
            if (videoTracks.isEmpty()) {
                throw VideoSourceException(
                    VideoSourceFailureCode.NO_VIDEO_TRACK,
                    "Container has no video track",
                )
            }
            val (trackIndex, format) = videoTracks.first()
            val mime = format.stringOrNull(MediaFormat.KEY_MIME)
                ?: throw VideoSourceException(
                    VideoSourceFailureCode.UNSUPPORTED_VIDEO_TRACK,
                    "Selected video track has no MIME type",
                )
            val metadata = VideoTrackMetadata(
                trackIndex = trackIndex,
                mimeType = mime,
                codedWidthPx = format.intOrNull(MediaFormat.KEY_WIDTH),
                codedHeightPx = format.intOrNull(MediaFormat.KEY_HEIGHT),
                cropLeftPx = format.intOrNull(MediaFormat.KEY_CROP_LEFT),
                cropTopPx = format.intOrNull(MediaFormat.KEY_CROP_TOP),
                cropRightPx = format.intOrNull(MediaFormat.KEY_CROP_RIGHT),
                cropBottomPx = format.intOrNull(MediaFormat.KEY_CROP_BOTTOM),
                durationUs = format.longOrNull(MediaFormat.KEY_DURATION),
                nominalFrameRate = format.intOrNull(MediaFormat.KEY_FRAME_RATE),
                additionalVideoTrackCount = videoTracks.size - 1,
            )
            extractor.selectTrack(trackIndex)
            var sampleIndex = 0L
            while (true) {
                val currentTrack = extractor.sampleTrackIndex
                if (currentTrack < 0) break
                if (currentTrack != trackIndex) {
                    if (!extractor.advance()) break
                    continue
                }
                val presentationTimeUs = extractor.sampleTime
                if (presentationTimeUs < 0) break
                val flags = extractor.sampleFlags
                consumer(
                    ContainerSample(
                        traversalIndex = sampleIndex,
                        presentationTimeUs = presentationTimeUs,
                        sizeBytes = extractor.sampleSize.takeIf { it >= 0 },
                        flags = flags,
                        isSyncSample = flags and MediaExtractor.SAMPLE_FLAG_SYNC != 0,
                        isEncrypted = flags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED != 0,
                        isPartialFrame = flags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME != 0,
                    ),
                )
                sampleIndex += 1
                if (!extractor.advance()) break
            }
            return VideoSourceResult(metadata, sampleIndex)
        } catch (error: VideoSourceException) {
            throw error
        } catch (error: Throwable) {
            throw VideoSourceException(
                VideoSourceFailureCode.SAMPLE_EXTRACTION_FAILED,
                "MP4 sample extraction failed: ${error.message ?: error.javaClass.simpleName}",
                error,
            )
        } finally {
            extractor.release()
        }
    }

    private fun MediaFormat.stringOrNull(key: String): String? =
        if (containsKey(key)) runCatching { getString(key) }.getOrNull() else null

    private fun MediaFormat.intOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private fun MediaFormat.longOrNull(key: String): Long? =
        if (containsKey(key)) runCatching { getLong(key) }.getOrNull() else null
}

class AndroidStrategicDecodeValidator : StrategicDecodeValidator {
    override fun validate(file: File, indexedSamples: List<IndexedSampleLocator>): List<DecodeCheck> {
        if (indexedSamples.isEmpty()) return emptyList()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            indexedSamples.mapIndexed { checkIndex, sample ->
                val result = runCatching {
                    retriever.getFrameAtTime(
                        sample.presentationTimeUs,
                        if (sample.isSyncSample) {
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        } else {
                            MediaMetadataRetriever.OPTION_CLOSEST
                        },
                    )
                }
                val bitmap = result.getOrNull()
                val status = if (bitmap != null) DecodeCheckStatus.DECODED else DecodeCheckStatus.FAILED
                bitmap?.recycle()
                DecodeCheck(
                    checkId = "decode_check_$checkIndex",
                    strategy = if (sample.isSyncSample) {
                        "ANDROID_MEDIA_METADATA_RETRIEVER_CLOSEST_SYNC_TO_INDEXED_PTS"
                    } else {
                        "ANDROID_MEDIA_METADATA_RETRIEVER_CLOSEST_FRAME_TO_INDEXED_PTS"
                    },
                    requestedSampleIndex = sample.sampleIndex,
                    requestedPresentationTimeUs = sample.presentationTimeUs,
                    status = status,
                    detail = result.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
                        ?: "Retriever may return a nearby frame; this is decode evidence, not exact sample correspondence",
                )
            }
        } catch (error: Throwable) {
            indexedSamples.mapIndexed { index, sample ->
                DecodeCheck(
                    checkId = "decode_check_$index",
                    strategy = "ANDROID_MEDIA_METADATA_RETRIEVER_OPEN",
                    requestedSampleIndex = sample.sampleIndex,
                    requestedPresentationTimeUs = sample.presentationTimeUs,
                    status = DecodeCheckStatus.FAILED,
                    detail = error.message ?: error.javaClass.simpleName,
                )
            }
        } finally {
            retriever.release()
        }
    }
}
