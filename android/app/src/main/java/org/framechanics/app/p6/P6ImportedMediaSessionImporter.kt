package org.framechanics.app.p6

import android.content.ContentResolver
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import org.framechanics.app.contract.AbsenceReason
import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.AudioStreamRecord
import org.framechanics.app.contract.ClockDomainRecord
import org.framechanics.app.contract.MissingField
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.SessionMediaProvenance
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.storage.AndroidSessionEnvironment
import org.framechanics.app.storage.SessionFiles
import org.framechanics.app.storage.SessionStore
import java.io.File
import java.io.IOException

data class P6ImportedSession(
    val files: SessionFiles,
    val manifest: SessionManifest,
)

/**
 * Copies picker-selected media into the app's local, integrity-sealed session store. The
 * original content URI is intentionally not treated as raw-session authority after copying.
 */
class P6ImportedMediaSessionImporter(private val context: Context) {
    private val storage = AndroidSessionEnvironment.selectStorage(context)
    private val store = SessionStore(storage.sessionsRoot)

    @Throws(IOException::class)
    fun import(uri: Uri): P6ImportedSession {
        val (files, created) = store.create(AndroidSessionEnvironment.deviceProvenance(), storage.description)
        var manifest = created.copy(
            mediaProvenance = SessionMediaProvenance.IMPORTED_MEDIA,
            warnings = created.warnings + storage.warnings + "IMPORTED_MEDIA_COPIED_TO_LOCAL_IMMUTABLE_SESSION",
        )
        manifest = store.transition(files, manifest, SessionLifecycleState.RECORDING)
        try {
            val raw = store.createArtifactFile(files, "raw/imported_media")
            context.contentResolver.openInputStream(uri)?.use { input ->
                raw.outputStream().buffered().use { output -> input.copyTo(output, COPY_BUFFER_BYTES) }
            } ?: throw IOException("Selected media could not be opened")
            val inspection = inspect(raw)
            val artifact = store.finalizeArtifact(
                files,
                ArtifactRecord(
                    artifactId = "imported_media",
                    role = "RAW",
                    type = "ENCODED_VIDEO",
                    relativePath = "raw/imported_media",
                    mediaType = context.contentResolver.getType(uri) ?: "application/octet-stream",
                    format = "IMPORTED_CONTAINER",
                    state = ArtifactState.OPEN,
                    createdBy = "SYSTEM_DOCUMENT_PICKER_COPY",
                ),
            )
            if (artifact.state != ArtifactState.FINALIZED) {
                throw IOException("Imported media could not be integrity-finalized: ${artifact.error}")
            }
            manifest = manifest.copy(
                clockDomains = listOf(
                    ClockDomainRecord(
                        clockDomainId = "imported_container_pts_us",
                        source = "MediaExtractor sample presentation timestamps",
                        nativeUnit = "MICROSECOND",
                        timestampSemantics = "Container sample presentation timestamp; relation to physical capture clock unknown",
                        monotonic = true,
                        uncertainty = "CONTAINER_PRESENTATION_TIMESTAMPS_NOT_INDEPENDENTLY_CALIBRATED",
                    ),
                ),
                artifacts = listOf(artifact),
                video = VideoStreamRecord(
                    availability = StreamAvailability.CAPTURED,
                    artifactId = artifact.artifactId,
                    configuredWidth = inspection.videoWidth,
                    configuredHeight = inspection.videoHeight,
                    codec = inspection.videoMime,
                    container = "IMPORTED_CONTAINER",
                    containerTimestampClockDomainId = "imported_container_pts_us",
                    missingFields = listOf(
                        MissingField("camera_capture_metadata", AbsenceReason.NOT_RECORDED, "Media originated outside Camera2 capture"),
                    ),
                ),
                audio = inspection.audio?.let { audio ->
                    AudioStreamRecord(
                        availability = StreamAvailability.CAPTURED,
                        artifactId = artifact.artifactId,
                        selectedSource = "IMPORTED_CONTAINER_AUDIO",
                        processingStatus = "COMPRESSED_CONTAINER_AUDIO_REQUIRES_DECODE",
                        configuredSampleRateHz = audio.sampleRateHz,
                        channelCount = audio.channelCount,
                        encoding = audio.mime,
                        timestampClockDomainId = "imported_container_pts_us",
                    )
                } ?: AudioStreamRecord(
                    availability = StreamAvailability.ABSENT,
                    missingFields = listOf(MissingField("embedded_audio", AbsenceReason.NOT_RECORDED, "Imported container has no audio track")),
                ),
            )
            manifest = store.transition(files, manifest, SessionLifecycleState.FINALIZING)
            manifest = store.transition(files, manifest, SessionLifecycleState.FINALIZED)
            return P6ImportedSession(files, manifest)
        } catch (failure: Throwable) {
            val terminal = runCatching { store.transition(files, manifest, SessionLifecycleState.FAILED) }.getOrNull()
            if (terminal == null) {
                runCatching { store.writeManifest(files, manifest.copy(errors = manifest.errors + "IMPORT_FAILED: ${failure.message}")) }
            }
            throw IOException("Unable to import selected media: ${failure.message ?: failure.javaClass.simpleName}", failure)
        }
    }

    private fun inspect(file: File): ImportedMediaInspection {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var video: MediaFormat? = null
            var audio: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.string(MediaFormat.KEY_MIME)
                when {
                    mime?.startsWith("video/") == true && video == null -> video = format
                    mime?.startsWith("audio/") == true && audio == null -> audio = format
                }
            }
            val selectedVideo = video ?: throw IOException("Selected media contains no readable video track")
            return ImportedMediaInspection(
                videoMime = selectedVideo.string(MediaFormat.KEY_MIME),
                videoWidth = selectedVideo.integer(MediaFormat.KEY_WIDTH),
                videoHeight = selectedVideo.integer(MediaFormat.KEY_HEIGHT),
                audio = audio?.let { format ->
                    ImportedAudioTrack(format.string(MediaFormat.KEY_MIME), format.integer(MediaFormat.KEY_SAMPLE_RATE), format.integer(MediaFormat.KEY_CHANNEL_COUNT))
                },
            )
        } finally {
            extractor.release()
        }
    }

    private fun MediaFormat.string(key: String): String? = if (containsKey(key)) getString(key) else null
    private fun MediaFormat.integer(key: String): Int? = if (containsKey(key)) getInteger(key) else null

    private data class ImportedMediaInspection(
        val videoMime: String?,
        val videoWidth: Int?,
        val videoHeight: Int?,
        val audio: ImportedAudioTrack?,
    )

    private data class ImportedAudioTrack(val mime: String?, val sampleRateHz: Int?, val channelCount: Int?)

    private companion object {
        const val COPY_BUFFER_BYTES = 64 * 1024
    }
}
