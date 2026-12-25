package org.framechanics.app.p6

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.storage.IntegrityVerifier
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads real locally preserved audio without loading an entire recording into memory. */
class P6AudioEvidenceReader {
    data class ReadResult(val chunks: Sequence<P6PcmChunk>, val diagnostics: List<String>)

    fun read(sessionDirectory: File, manifest: SessionManifest): ReadResult {
        val audio = manifest.audio
        if (audio.availability !in setOf(StreamAvailability.CAPTURED, StreamAvailability.PARTIAL)) {
            return ReadResult(emptySequence(), listOf("NO_CAPTURED_AUDIO_STREAM"))
        }
        val artifact = manifest.artifacts.firstOrNull { it.artifactId == audio.artifactId }
            ?: return ReadResult(emptySequence(), listOf("AUDIO_ARTIFACT_REFERENCE_MISSING"))
        val file = IntegrityVerifier.resolveRelative(sessionDirectory, artifact.relativePath)
            ?: return ReadResult(emptySequence(), listOf("AUDIO_ARTIFACT_PATH_INVALID"))
        if (!file.isFile) return ReadResult(emptySequence(), listOf("AUDIO_ARTIFACT_MISSING"))
        return if (audio.encoding == "PCM_SIGNED_16" && audio.byteOrder == "LITTLE_ENDIAN") {
            val rate = audio.configuredSampleRateHz
            val channels = audio.channelCount
            if (rate == null || channels == null || rate <= 0 || channels <= 0) {
                ReadResult(emptySequence(), listOf("PCM_AUDIO_CONFIGURATION_INCOMPLETE"))
            } else {
                ReadResult(
                    chunks = pcmChunks(file, rate, channels),
                    diagnostics = listOf("PCM_AUDIO_STREAMED_FROM_PRESERVED_RAW_ARTIFACT", "PCM_TO_VIDEO_CLOCK_RELATION_NOT_CALIBRATED"),
                )
            }
        } else {
            ReadResult(
                chunks = containerAudioChunks(file),
                diagnostics = listOf("CONTAINER_AUDIO_DECODED_STREAMING_FROM_PRESERVED_IMPORTED_ARTIFACT"),
            )
        }
    }

    private fun pcmChunks(file: File, sampleRateHz: Int, channelCount: Int): Sequence<P6PcmChunk> = sequence {
        val bytesPerFrame = channelCount * 2
        val buffer = ByteArray(PACKET_FRAMES * bytesPerFrame)
        var framePosition = 0L
        file.inputStream().buffered().use { input ->
            while (true) {
                var count = 0
                while (count < buffer.size) {
                    val read = input.read(buffer, count, buffer.size - count)
                    if (read < 0) break
                    count += read
                }
                val usable = count - (count % bytesPerFrame)
                if (usable > 0) {
                    val samples = ShortArray(usable / 2)
                    ByteBuffer.wrap(buffer, 0, usable).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
                    yield(P6PcmChunk(framePosition * 1_000_000L / sampleRateHz, sampleRateHz, channelCount, samples))
                    framePosition += usable / bytesPerFrame
                }
                if (count < buffer.size) break
            }
        }
    }

    private fun containerAudioChunks(file: File): Sequence<P6PcmChunk> = sequence {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).string(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@sequence
            val inputFormat = extractor.getTrackFormat(track)
            val mime = inputFormat.string(MediaFormat.KEY_MIME) ?: return@sequence
            extractor.selectTrack(track)
            val decoder = MediaCodec.createDecoderByType(mime).also { it.configure(inputFormat, null, null, 0); it.start() }
            codec = decoder
            val info = MediaCodec.BufferInfo()
            var inputFinished = false
            var outputFinished = false
            var outputRate = inputFormat.integer(MediaFormat.KEY_SAMPLE_RATE) ?: return@sequence
            var outputChannels = inputFormat.integer(MediaFormat.KEY_CHANNEL_COUNT) ?: return@sequence
            while (!outputFinished) {
                if (!inputFinished) {
                    val index = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (index >= 0) {
                        val input = requireNotNull(decoder.getInputBuffer(index))
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputFinished = true
                        } else {
                            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, extractor.sampleFlags)
                            extractor.advance()
                        }
                    }
                }
                when (val index = decoder.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val format = decoder.outputFormat
                        outputRate = format.integer(MediaFormat.KEY_SAMPLE_RATE) ?: outputRate
                        outputChannels = format.integer(MediaFormat.KEY_CHANNEL_COUNT) ?: outputChannels
                        val encoding = format.integer(MediaFormat.KEY_PCM_ENCODING) ?: android.media.AudioFormat.ENCODING_PCM_16BIT
                        require(encoding == android.media.AudioFormat.ENCODING_PCM_16BIT) { "Decoder emitted unsupported PCM encoding $encoding" }
                    }
                    in 0..Int.MAX_VALUE -> {
                        if (info.size > 0) {
                            val output = requireNotNull(decoder.getOutputBuffer(index)).duplicate()
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            val bytes = ByteArray(info.size)
                            output.get(bytes)
                            val samples = ShortArray(bytes.size / 2)
                            ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).asShortBuffer().get(samples)
                            if (samples.size % outputChannels != 0) {
                                throw IllegalStateException("Decoder emitted non-frame-aligned PCM")
                            }
                            yield(P6PcmChunk(info.presentationTimeUs, outputRate, outputChannels, samples))
                        }
                        decoder.releaseOutputBuffer(index, false)
                        outputFinished = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    }
                }
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun MediaFormat.string(key: String): String? = if (containsKey(key)) getString(key) else null
    private fun MediaFormat.integer(key: String): Int? = if (containsKey(key)) getInteger(key) else null

    private companion object {
        const val PACKET_FRAMES = 4_096
        const val DEQUEUE_TIMEOUT_US = 10_000L
    }
}
