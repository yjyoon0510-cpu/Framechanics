package org.framechanics.app.p6

import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.storage.AtomicManifestWriter
import org.framechanics.app.storage.IntegrityCheckStatus
import org.framechanics.app.storage.IntegrityVerifier
import org.framechanics.app.storage.SessionFiles
import org.framechanics.app.storage.SessionStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

data class P6StoredAnalysis(val file: File, val digest: String, val presentation: P6ProductPresentation)
data class P6HistoryEntry(
    val sessionId: String,
    val persistedAtEpochMillis: Long,
    val presentation: P6ProductPresentation,
)

/** Result persistence bound to immutable raw-session artifact hashes. */
class P6AnalysisStore(
    private val wallTimeMillis: () -> Long = System::currentTimeMillis,
) {
    fun persist(files: SessionFiles, manifest: SessionManifest, result: P6AnalysisResult): P6StoredAnalysis {
        require(manifest.lifecycleState == SessionLifecycleState.FINALIZED) { "Only finalized sessions are analyzable" }
        require(SessionStore.hasSafeManifestBinding(manifest, files)) { "Unsafe or ambiguous raw session identity" }
        val verification = SessionStore(files.sessionDirectory.parentFile ?: error("Session root unavailable")).verify(manifest, files)
        require(verification.all { it.status == IntegrityCheckStatus.VERIFIED }) { "Raw session integrity verification failed" }
        val root = File(requireNotNull(files.sessionDirectory.parentFile), ROOT_DIRECTORY)
        require(files.sessionDirectory.canonicalFile.parentFile == requireNotNull(files.sessionDirectory.parentFile).canonicalFile)
        require(root.canonicalFile.parentFile == requireNotNull(files.sessionDirectory.parentFile).canonicalFile) { "Derived root left the sessions root" }
        val analysisDirectory = requireNotNull(IntegrityVerifier.resolveRelative(root, manifest.sessionId)) { "Unsafe analysis path" }
        require(analysisDirectory.canonicalFile.parentFile == root.canonicalFile) { "Analysis path left the derived root" }
        if (!analysisDirectory.exists() && !analysisDirectory.mkdirs()) error("Cannot create P6 analysis directory")
        val resultFile = File(analysisDirectory, RESULT_FILE)
        val json = encode(files, manifest, result, wallTimeMillis(), nextPersistenceOrder(root))
        AtomicManifestWriter.write(resultFile, json.toByteArray(StandardCharsets.UTF_8))
        val digest = IntegrityVerifier.sha256(resultFile)
        AtomicManifestWriter.write(File(analysisDirectory, DIGEST_FILE), digest.toByteArray(StandardCharsets.US_ASCII))
        return P6StoredAnalysis(resultFile, digest, P6ProductPresentation.from(result, persisted = true))
    }

    fun restoreLatest(sessionsRoot: File): P6ProductPresentation? {
        val analyses = File(sessionsRoot, ROOT_DIRECTORY).listFiles()
            ?.filter { it.isDirectory && SessionStore.isSafeSessionId(it.name) && it.canonicalFile.parentFile == File(sessionsRoot, ROOT_DIRECTORY).canonicalFile }
            ?.mapNotNull { analysisDirectory ->
                File(analysisDirectory, RESULT_FILE).takeIf(File::isFile)?.let { result ->
                    val parsed = runCatching { JSONObject(result.readText(StandardCharsets.UTF_8)) }.getOrNull()
                    val persistedAt = parsed?.optLong(PERSISTED_AT_EPOCH_MILLIS, result.lastModified())
                        ?: result.lastModified()
                    val persistenceOrder = parsed?.optLong(PERSISTENCE_ORDER, -1L)?.takeIf { it >= 0L }
                    PersistedAnalysisCandidate(analysisDirectory.name, result, persistenceOrder, persistedAt)
                }
            }
            ?.sortedWith(compareByDescending<PersistedAnalysisCandidate> { it.persistenceOrder ?: Long.MIN_VALUE }
                .thenByDescending { it.persistedAtEpochMillis }
                .thenByDescending { it.result.lastModified() })
            .orEmpty()
        for ((sessionId, result) in analyses) {
            val session = File(sessionsRoot, sessionId)
            if (!session.isDirectory) {
                return P6ProductPresentation("Saved analysis unavailable", "The associated raw session cannot be read safely.", false)
            }
            val digestFile = File(result.parentFile, DIGEST_FILE)
            if (!result.isFile || !digestFile.isFile) continue
            val expected = digestFile.readText(StandardCharsets.US_ASCII).trim()
            if (!IntegrityVerifier.sha256(result).equals(expected, ignoreCase = true)) {
                return P6ProductPresentation("Saved analysis unavailable", "The saved P6 result failed integrity verification.", false)
            }
            val parsed = runCatching { JSONObject(result.readText(StandardCharsets.UTF_8)) }.getOrElse {
                return P6ProductPresentation("Saved analysis unavailable", "The saved P6 result cannot be read safely.", false)
            }
            if (parsed.optString("session_id") != sessionId) {
                return P6ProductPresentation("Saved analysis unavailable", "The saved analysis session identity does not match its directory.", false)
            }
            val manifestFile = File(session, SessionStore.MANIFEST_FILE)
            val manifest = runCatching { org.framechanics.app.contract.ManifestJsonCodec.decode(manifestFile.readText(StandardCharsets.UTF_8)) }.getOrElse {
                return P6ProductPresentation("Saved analysis unavailable", "The associated raw session cannot be read safely.", false)
            }
            val files = SessionFiles(session, File(session, "raw"), File(session, "metadata"), manifestFile)
            if (!SessionStore.hasSafeManifestBinding(manifest, files) || session.canonicalFile.parentFile != sessionsRoot.canonicalFile) {
                return P6ProductPresentation("Saved analysis unavailable", "The associated raw session identity is unsafe.", false)
            }
            val verified = SessionStore(sessionsRoot).verify(manifest, files).all { it.status == IntegrityCheckStatus.VERIFIED }
            if (!verified || !rawBindingMatches(parsed, manifest, manifestFile)) {
                return P6ProductPresentation("Saved analysis unavailable", "The raw session no longer matches the saved P6 analysis.", false)
            }
            return P6ProductPresentation(
                headline = parsed.getString("headline"),
                detail = parsed.getString("detail"),
                persistedAudit = true,
            )
        }
        return null
    }

    /**
     * Lists only integrity-verified locally persisted analyses. A bad historical record remains
     * on disk for audit, but it is never rendered as a valid result or allowed to replace capture.
     */
    fun listHistory(sessionsRoot: File): List<P6HistoryEntry> = File(sessionsRoot, ROOT_DIRECTORY).listFiles()
        ?.filter { it.isDirectory && SessionStore.isSafeSessionId(it.name) && it.canonicalFile.parentFile == File(sessionsRoot, ROOT_DIRECTORY).canonicalFile }
        ?.mapNotNull { analysisDirectory ->
            val result = File(analysisDirectory, RESULT_FILE)
            val digestFile = File(analysisDirectory, DIGEST_FILE)
            if (!result.isFile || !digestFile.isFile) return@mapNotNull null
            val expected = runCatching { digestFile.readText(StandardCharsets.US_ASCII).trim() }.getOrNull()
                ?: return@mapNotNull null
            if (!IntegrityVerifier.sha256(result).equals(expected, ignoreCase = true)) return@mapNotNull null
            val parsed = runCatching { JSONObject(result.readText(StandardCharsets.UTF_8)) }.getOrNull()
                ?: return@mapNotNull null
            val sessionId = parsed.optString("session_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!SessionStore.isSafeSessionId(sessionId) || sessionId != analysisDirectory.name) return@mapNotNull null
            val session = File(sessionsRoot, sessionId)
            if (session.canonicalFile.parentFile != sessionsRoot.canonicalFile) return@mapNotNull null
            val manifestFile = File(session, SessionStore.MANIFEST_FILE)
            val manifest = runCatching { org.framechanics.app.contract.ManifestJsonCodec.decode(manifestFile.readText(StandardCharsets.UTF_8)) }.getOrNull()
                ?: return@mapNotNull null
            val files = SessionFiles(session, File(session, "raw"), File(session, "metadata"), manifestFile)
            if (!SessionStore.hasSafeManifestBinding(manifest, files)) return@mapNotNull null
            if (!session.isDirectory || !SessionStore(sessionsRoot).verify(manifest, files).all { it.status == IntegrityCheckStatus.VERIFIED }) return@mapNotNull null
            if (!rawBindingMatches(parsed, manifest, manifestFile)) return@mapNotNull null
            P6HistoryEntry(
                sessionId = sessionId,
                persistedAtEpochMillis = parsed.optLong(PERSISTED_AT_EPOCH_MILLIS, result.lastModified()),
                presentation = P6ProductPresentation(parsed.getString("headline"), parsed.getString("detail"), true),
            )
        }
        ?.sortedByDescending { it.persistedAtEpochMillis }
        .orEmpty()

    private fun encode(
        files: SessionFiles,
        manifest: SessionManifest,
        result: P6AnalysisResult,
        persistedAtEpochMillis: Long,
        persistenceOrder: Long,
    ): String {
        val presentation = P6ProductPresentation.from(result, persisted = true)
        return JSONObject()
            .put("schema_version", "p11_persisted_analysis_1.0.0")
            .put("analysis_schema_version", result.schemaVersion)
            .put("session_id", manifest.sessionId)
            .put(PERSISTED_AT_EPOCH_MILLIS, persistedAtEpochMillis)
            .put(PERSISTENCE_ORDER, persistenceOrder)
            .put("raw_manifest_sha256", IntegrityVerifier.sha256(files.manifestFile))
            .put("raw_artifacts", JSONArray().also { artifacts ->
                manifest.artifacts.forEach { artifact ->
                    artifacts.put(JSONObject().put("artifact_id", artifact.artifactId).put("sha256", artifact.sha256).put("byte_length", artifact.byteLength))
                }
            })
            .put("headline", presentation.headline)
            .put("detail", presentation.detail)
            .put("provenance", result.provenance.name)
            .put("acoustic_quality", JSONObject()
                .put("sample_rate_hz", result.acousticQuality.sampleRateHz)
                .put("channel_count", result.acousticQuality.channelCount)
                .put("analyzed_frame_count", result.acousticQuality.analyzedFrameCount)
                .put("discontinuity_count", result.acousticQuality.discontinuityCount)
                .put("clipped_fraction", result.acousticQuality.clippedFraction)
                .put("background_rms", result.acousticQuality.backgroundRms)
                .put("diagnostics", JSONArray(result.acousticQuality.diagnostics)))
            .put("audio_rms_timeline", result.rmsTimeline?.let(::rmsTimelineJson) ?: JSONObject.NULL)
            .put("acoustic_candidates", JSONArray().also { candidates -> result.acousticCandidates.forEach { candidates.put(candidateJson(it)) } })
            .put("acoustic_modal_observations", JSONArray().also { observations -> result.modalObservations.forEach { observations.put(modalObservationJson(it)) } })
            .put("visual_oscillation_observations", JSONArray().also { observations -> result.visualOscillationObservations.forEach { observations.put(visualOscillationJson(it)) } })
            .put("audio_visual_modal_compatibilities", JSONArray().also { values -> result.modalCompatibilities.forEach { values.put(modalCompatibilityJson(it)) } })
            .put("interaction_hypotheses", JSONArray().also { hypotheses -> result.hypotheses.forEach { hypotheses.put(hypothesisJson(it)) } })
            .put("measurements", JSONArray().also { values -> result.measurements.forEach { values.put(measurementJson(it)) } })
            .put("trajectories", JSONArray().also { trajectories -> result.trajectories.forEach { trajectories.put(trajectoryJson(it)) } })
            .put("withheld", JSONArray(result.withheld))
            .put("diagnostics", JSONArray(result.diagnostics))
            .toString(2)
    }

    private fun rawBindingMatches(root: JSONObject, manifest: SessionManifest, manifestFile: File): Boolean {
        val expectedManifestHash = root.optString("raw_manifest_sha256")
        if (expectedManifestHash.isBlank() || !IntegrityVerifier.sha256(manifestFile).equals(expectedManifestHash, ignoreCase = true)) return false
        val expected = root.optJSONArray("raw_artifacts") ?: return false
        if (expected.length() != manifest.artifacts.size) return false
        return (0 until expected.length()).all { index ->
            val bound = expected.getJSONObject(index)
            val current = manifest.artifacts.firstOrNull { it.artifactId == bound.getString("artifact_id") }
            current != null && current.sha256.equals(bound.optString("sha256"), ignoreCase = true) && current.byteLength == bound.optLong("byte_length")
        }
    }

    private fun rmsTimelineJson(value: P6RmsTimeline): JSONObject = JSONObject()
        .put("method", "nonoverlapping_pcm_channel_mean_square_bins")
        .put("bin_width_us", value.binWidthUs)
        .put("timeline_origin", value.timelineOrigin)
        .put("sample_rate_hz", value.sampleRateHz)
        .put("channel_count", value.channelCount)
        .put("decoded_frame_count", value.decodedFrameCount)
        .put("first_sample_time_us", value.firstSampleTimeUs)
        .put("last_sample_end_time_us", value.lastSampleEndTimeUs)
        .put("amplitude_unit", "normalized_sample_full_scale")
        .put("waveform_truncated", value.waveformTruncated)
        .put("equal_maximum_bin_count", value.equalMaximumBinCount)
        .put("maximum_bins_truncated", value.maximumBinsTruncated)
        .put("maximum_bins", JSONArray().also { bins -> value.maximumBins.forEach { bins.put(rmsBinJson(it)) } })
        .put("maximum_bin", value.maximumBin?.let(::rmsBinJson) ?: JSONObject.NULL)
        .put("bins", JSONArray().also { bins -> value.bins.forEach { bins.put(rmsBinJson(it)) } })
        .put("diagnostics", JSONArray(value.diagnostics))

    private fun rmsBinJson(value: P6RmsBin) = JSONObject()
        .put("start_time_us", value.startTimeUs)
        .put("end_time_us", value.endTimeUs)
        .put("rms_full_scale", value.rmsFullScale)
        .put("sample_frame_count", value.sampleFrameCount)
        .put("partial_window", value.partialWindow)

    private fun nextPersistenceOrder(root: File): Long {
        val maximum = root.listFiles()
            ?.filter(File::isDirectory)
            ?.mapNotNull { directory ->
                val result = File(directory, RESULT_FILE)
                if (!result.isFile) return@mapNotNull null
                runCatching { JSONObject(result.readText(StandardCharsets.UTF_8)).optLong(PERSISTENCE_ORDER, -1L) }
                    .getOrNull()
                    ?.takeIf { it >= 0L && it < Long.MAX_VALUE }
            }
            ?.maxOrNull() ?: 0L
        return maximum + 1L
    }

    private fun candidateJson(value: P6AcousticTransient) = JSONObject()
        .put("candidate_id", value.candidateId).put("center_time_us", value.centerTimeUs)
        .put("lower_time_us", value.lowerTimeUs).put("upper_time_us", value.upperTimeUs)
        .put("coarse_center_time_us", value.coarseCenterTimeUs)
        .put("refined_onset_time_us", value.refinedOnsetTimeUs)
        .put("refinement_uncertainty_us", value.refinementUncertaintyUs)
        .put("relative_support", value.relativeSupport).put("local_snr_db", value.localSnrDb)
        .put("clipped", value.clipped).put("diagnostics", JSONArray(value.diagnostics))

    private fun modalObservationJson(value: P6ModalObservation) = JSONObject()
        .put("observation_id", value.observationId).put("lower_time_us", value.lowerTimeUs).put("upper_time_us", value.upperTimeUs)
        .put("frequency_hz", value.frequencyHz).put("lower_frequency_hz", value.lowerFrequencyHz).put("upper_frequency_hz", value.upperFrequencyHz)
        .put("damping_per_second", value.dampingPerSecond).put("damping_standard_deviation_per_second", value.dampingStandardDeviationPerSecond)
        .put("supporting_window_count", value.supportingWindowCount).put("diagnostics", JSONArray(value.diagnostics))

    private fun visualOscillationJson(value: P6VisualOscillationObservation) = JSONObject()
        .put("observation_id", value.observationId).put("body_candidate_id", value.bodyCandidateId)
        .put("lower_time_us", value.lowerTimeUs).put("upper_time_us", value.upperTimeUs)
        .put("frequency_hz", value.frequencyHz).put("lower_frequency_hz", value.lowerFrequencyHz).put("upper_frequency_hz", value.upperFrequencyHz)
        .put("amplitude_px", value.amplitudePx).put("supporting_sample_count", value.supportingSampleCount).put("diagnostics", JSONArray(value.diagnostics))

    private fun modalCompatibilityJson(value: P6AudioVisualModalCompatibility) = JSONObject()
        .put("compatibility_id", value.compatibilityId).put("acoustic_observation_id", value.acousticObservationId)
        .put("visual_observation_id", value.visualObservationId).put("lower_time_us", value.lowerTimeUs).put("upper_time_us", value.upperTimeUs).put("lower_frequency_hz", value.lowerFrequencyHz)
        .put("upper_frequency_hz", value.upperFrequencyHz).put("diagnostics", JSONArray(value.diagnostics))

    private fun hypothesisJson(value: P6InteractionHypothesis) = JSONObject()
        .put("hypothesis_id", value.hypothesisId).put("lower_time_us", value.lowerTimeUs)
        .put("upper_time_us", value.upperTimeUs).put("acoustic_candidate_id", value.acousticCandidateId)
        .put("participant_track_ids", JSONArray(value.participantTrackIds)).put("relative_support", value.relativeSupport)
        .put("support_level", value.supportLevel.name).put("source_status", value.sourceStatus)
        .put("alternatives_retained", value.alternativesRetained).put("diagnostics", JSONArray(value.diagnostics))

    private fun measurementJson(value: P6Measurement) = JSONObject()
        .put("name", value.name).put("value", value.value).put("unit", value.unit)
        .put("lower", value.lower).put("upper", value.upper).put("status", value.status)
        .put("reason", value.reason).put("provenance_ids", JSONArray(value.provenanceIds))

    private fun trajectoryJson(value: P6Trajectory) = JSONObject()
        .put("track_id", value.trackId).put("coordinate_system", value.coordinateSystem)
        .put("diagnostics", JSONArray(value.diagnostics))
        .put("samples", JSONArray().also { samples -> value.samples.forEach { sample ->
            samples.put(JSONObject().put("presentation_time_us", sample.presentationTimeUs).put("x_px", sample.xPx).put("y_px", sample.yPx).put("localization_radius_px", sample.localizationRadiusPx).put("visible", sample.visible))
        } })

    private companion object {
        const val PERSISTED_AT_EPOCH_MILLIS = "persisted_at_epoch_millis"
        const val PERSISTENCE_ORDER = "persistence_order"
        const val ROOT_DIRECTORY = "p6_analysis"
        const val RESULT_FILE = "analysis.json"
        const val DIGEST_FILE = "analysis.sha256"
    }

    private data class PersistedAnalysisCandidate(
        val sessionId: String,
        val result: File,
        val persistenceOrder: Long?,
        val persistedAtEpochMillis: Long,
    )
}
