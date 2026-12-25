package org.framechanics.app.gate2.media

import org.framechanics.app.gate2.contract.DecodeCheck
import org.framechanics.app.gate2.contract.DerivedArtifactRef
import org.framechanics.app.gate2.contract.MissingEvidence
import org.framechanics.app.gate2.contract.MissingEvidenceReason
import org.framechanics.app.gate2.contract.VideoTrackIndex
import org.framechanics.app.gate2.diagnostics.SequenceDiagnosticsAccumulator
import org.framechanics.app.gate2.storage.DerivedJsonLinesWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max

enum class VideoSourceFailureCode {
    CORRUPT_OR_TRUNCATED_MEDIA,
    NO_VIDEO_TRACK,
    UNSUPPORTED_VIDEO_TRACK,
    SAMPLE_EXTRACTION_FAILED,
}

class VideoSourceException(
    val code: VideoSourceFailureCode,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

data class VideoTrackMetadata(
    val trackIndex: Int,
    val mimeType: String,
    val codedWidthPx: Int?,
    val codedHeightPx: Int?,
    val cropLeftPx: Int?,
    val cropTopPx: Int?,
    val cropRightPx: Int?,
    val cropBottomPx: Int?,
    val durationUs: Long?,
    val nominalFrameRate: Int?,
    val additionalVideoTrackCount: Int = 0,
)

data class ContainerSample(
    val traversalIndex: Long,
    val presentationTimeUs: Long,
    val sizeBytes: Long?,
    val flags: Int,
    val isSyncSample: Boolean,
    val isEncrypted: Boolean,
    val isPartialFrame: Boolean,
)

data class VideoSourceResult(
    val metadata: VideoTrackMetadata,
    val sampleCount: Long,
)

fun interface VideoSampleSource {
    @Throws(VideoSourceException::class)
    fun inspect(file: File, consumer: (ContainerSample) -> Unit): VideoSourceResult
}

fun interface StrategicDecodeValidator {
    fun validate(file: File, indexedSamples: List<IndexedSampleLocator>): List<DecodeCheck>
}

data class IndexedSampleLocator(
    val sampleIndex: Long,
    val presentationTimeUs: Long,
    val isSyncSample: Boolean,
)

data class VideoSampleIndexingResult(
    val index: VideoTrackIndex,
    val presentationTimesUs: LongArray,
)

class VideoSampleIndexer(
    private val sampleSource: VideoSampleSource,
    private val decodeValidator: StrategicDecodeValidator? = null,
) {
    fun index(
        file: File,
        streamId: String,
        codecDescription: String?,
        containerClockDomainId: String,
        writer: DerivedJsonLinesWriter,
    ): VideoSampleIndexingResult {
        val diagnostics = SequenceDiagnosticsAccumulator(VIDEO_GAP_THRESHOLD_US)
        val timestamps = LongArrayBuilder()
        val syncSamplesForDecode = mutableListOf<IndexedSampleLocator>()
        var previous: ContainerSample? = null
        var keyframes = 0L
        var observedInterval: Long? = null
        var variableIntervals = false

        fun emit(sample: ContainerSample, next: ContainerSample?) {
            val delta = next?.presentationTimeUs?.minus(sample.presentationTimeUs)
            val duration = delta?.takeIf { it > 0 }
            writer.write(
                JSONObject()
                    .put("record_type", "VIDEO_SAMPLE_OBSERVATION")
                    .put("stream_id", streamId)
                    .put("sample_id", "${streamId}_sample_${sample.traversalIndex}")
                    .put("track_index", JSONObject.NULL)
                    .put("track_identity_status", "REFER_TO_STREAM_ID_AND_TOP_LEVEL_TRACK_INDEX")
                    .put("container_sample_index", sample.traversalIndex)
                    .put("extractor_traversal_order", sample.traversalIndex)
                    .put("presentation_order", JSONObject.NULL)
                    .put("presentation_order_status", "NOT_EXPOSED_AS_DISTINCT_PLATFORM_FIELD")
                    .put("presentation_time_native_value", sample.presentationTimeUs)
                    .put("presentation_time_native_unit", "MICROSECOND")
                    .put("presentation_time_semantics", "MEDIAEXTRACTOR_SAMPLE_PRESENTATION_TIME")
                    .put("clock_domain_id", containerClockDomainId)
                    .put("decode_order", JSONObject.NULL)
                    .put("decode_time", JSONObject.NULL)
                    .put("composition_offset", JSONObject.NULL)
                    .put("duration_us", duration ?: JSONObject.NULL)
                    .put(
                        "duration_semantics",
                        if (duration != null) "DERIVED_NEXT_TRAVERSAL_SAMPLE_PTS_DELTA" else "UNAVAILABLE",
                    )
                    .put("sample_size_bytes", sample.sizeBytes ?: JSONObject.NULL)
                    .put("is_sync_sample", sample.isSyncSample)
                    .put("is_encrypted", sample.isEncrypted)
                    .put("is_partial_frame", sample.isPartialFrame)
                    .put("platform_sample_flags", sample.flags)
                    .put("decode_test_status", "NOT_TESTED_IN_SAMPLE_STREAM"),
            )
        }

        val sourceResult = sampleSource.inspect(file) { sample ->
            require(sample.traversalIndex >= 0) { "Negative sample index" }
            diagnostics.observe(sample.presentationTimeUs)
            timestamps.add(sample.presentationTimeUs)
            if (sample.isSyncSample) {
                keyframes += 1
                if (syncSamplesForDecode.size < STRATEGIC_SYNC_SAMPLE_LIMIT) {
                    syncSamplesForDecode += IndexedSampleLocator(
                        sample.traversalIndex,
                        sample.presentationTimeUs,
                        true,
                    )
                }
            }
            previous?.let { prior ->
                val interval = sample.presentationTimeUs - prior.presentationTimeUs
                if (interval > 0) {
                    if (observedInterval == null) observedInterval = interval
                    else if (interval != observedInterval) variableIntervals = true
                }
                emit(prior, sample)
            }
            previous = sample
        }
        previous?.let { emit(it, null) }
        val samplesArtifact = writer.finish()
        val sampleTimes = timestamps.toArray()
        val selectedForDecode = selectStrategicSamples(sampleTimes, syncSamplesForDecode)
        val decodeChecks = decodeValidator?.validate(file, selectedForDecode).orEmpty()
        val metadata = sourceResult.metadata
        val displayWidth = displayExtent(metadata.cropLeftPx, metadata.cropRightPx)
        val displayHeight = displayExtent(metadata.cropTopPx, metadata.cropBottomPx)
        val missing = mutableListOf(
            MissingEvidence(
                "video.original_timescale",
                MissingEvidenceReason.PLATFORM_API_NOT_EXPOSED,
                "MediaExtractor exposes sample presentation time in microseconds, not the original MP4 track timescale",
            ),
            MissingEvidence(
                "video.samples.decode_time",
                MissingEvidenceReason.PLATFORM_API_NOT_EXPOSED,
                "MediaExtractor does not expose MP4 decode timestamps",
            ),
            MissingEvidence(
                "video.samples.decode_order",
                MissingEvidenceReason.PLATFORM_API_NOT_EXPOSED,
                "Extractor traversal is retained separately and is not relabeled as decode order",
            ),
            MissingEvidence(
                "video.samples.composition_offset",
                MissingEvidenceReason.PLATFORM_API_NOT_EXPOSED,
                "No composition-offset field is exposed by MediaExtractor",
            ),
        )
        if (displayWidth == null || displayHeight == null) {
            missing += MissingEvidence(
                "video.display_resolution",
                MissingEvidenceReason.METADATA_NOT_REPORTED,
                "No complete crop rectangle was exposed; coded dimensions remain available",
            )
        }
        if (decodeValidator == null) {
            missing += MissingEvidence(
                "video.decode_validation",
                MissingEvidenceReason.NOT_RECORDED,
                "No decode validator was supplied for this indexing run",
            )
        }
        val snapshot = diagnostics.snapshot()
        val index = VideoTrackIndex(
            streamId = streamId,
            trackIndex = metadata.trackIndex,
            mimeType = metadata.mimeType,
            presentationClockDomainId = containerClockDomainId,
            codecDescription = codecDescription,
            codedWidthPx = metadata.codedWidthPx,
            codedHeightPx = metadata.codedHeightPx,
            displayWidthPx = displayWidth,
            displayHeightPx = displayHeight,
            durationUs = metadata.durationUs,
            originalTimescale = null,
            sampleCount = sourceResult.sampleCount,
            firstPresentationTimeUs = snapshot.firstTimestamp,
            lastPresentationTimeUs = snapshot.lastTimestamp,
            keyframeCount = keyframes,
            presentationDiagnostics = snapshot,
            variableFrameIntervalsObserved = variableIntervals,
            samplesArtifact = samplesArtifact,
            decodeChecks = decodeChecks,
            missingEvidence = missing,
        )
        return VideoSampleIndexingResult(index, sampleTimes)
    }

    private fun selectStrategicSamples(
        times: LongArray,
        syncSamples: List<IndexedSampleLocator>,
    ): List<IndexedSampleLocator> {
        if (times.isEmpty()) return emptyList()
        val desired = linkedSetOf(0, minOf(1, times.lastIndex), times.lastIndex / 2,
            max(0, times.lastIndex - 1), times.lastIndex)
        val base = desired.map { index -> IndexedSampleLocator(index.toLong(), times[index], false) }
        return (syncSamples + base).distinctBy { it.sampleIndex to it.presentationTimeUs }
    }

    private fun displayExtent(start: Int?, endInclusive: Int?): Int? =
        if (start != null && endInclusive != null && endInclusive >= start) endInclusive - start + 1 else null

    private class LongArrayBuilder {
        private var values = LongArray(1_024)
        private var size = 0

        fun add(value: Long) {
            if (size == values.size) values = values.copyOf(values.size * 2)
            values[size++] = value
        }

        fun toArray(): LongArray = values.copyOf(size)
    }

    companion object {
        const val VIDEO_GAP_THRESHOLD_US = 250_000L
        private const val STRATEGIC_SYNC_SAMPLE_LIMIT = 2
    }
}
