package org.framechanics.app.p6

import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionMediaProvenance
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.storage.SessionStore
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class P6AnalysisStoreTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun `persist refuses malicious or ambiguous manifest identity without writing derived files`() {
        val root = temporaryFolder.newFolder("unsafe_p6_sessions")
        val session = finalizedSession(root, "safe", 12.0)
        val artifact = session.manifest.artifacts.single()
        val store = P6AnalysisStore()
        for (unsafe in listOf("../escape", "session_other", "CON", "session_é/child")) {
            assertThrows(IllegalArgumentException::class.java) {
                store.persist(session.files, session.manifest.copy(sessionId = unsafe), result())
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.persist(session.files, session.manifest.copy(artifacts = listOf(artifact, artifact)), result())
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.persist(session.files, session.manifest.copy(artifacts = listOf(artifact, artifact.copy(artifactId = "other"))), result())
        }
        assertFalse(java.io.File(root.parentFile, "escape").exists())
        assertFalse(java.io.File(root, "p6_analysis").exists())
    }

    @Test
    fun `restore refuses a self-hashed result bound to a different session ID`() {
        val root = temporaryFolder.newFolder("mismatched_saved_session")
        val session = finalizedSession(root, "original", 12.0)
        val store = P6AnalysisStore()
        val saved = store.persist(session.files, session.manifest, result())
        val altered = JSONObject(saved.file.readText()).put("session_id", "session_other")
        saved.file.writeText(altered.toString(2))
        java.io.File(saved.file.parentFile, "analysis.sha256").writeText(IntegrityVerifier.sha256(saved.file))
        assertEquals("Saved analysis unavailable", store.restoreLatest(root)?.headline)
    }

    @Test
    fun `persisted result restores only while raw session hashes remain valid`() {
        val root = temporaryFolder.newFolder("sessions")
        val sessionStore = SessionStore(root, idGenerator = { "session_p6" }, wallTimeMillis = { 123L })
        val (files, created) = sessionStore.create(device(), "test")
        var manifest = sessionStore.transition(
            files,
            created.copy(mediaProvenance = SessionMediaProvenance.IMPORTED_MEDIA),
            SessionLifecycleState.RECORDING,
        )
        val raw = sessionStore.createArtifactFile(files, "raw/imported_media")
        raw.writeBytes(byteArrayOf(1, 2, 3, 4))
        val artifact = sessionStore.finalizeArtifact(
            files,
            ArtifactRecord("imported_media", type = "ENCODED_VIDEO", relativePath = "raw/imported_media", mediaType = "video/mp4", format = "IMPORTED_CONTAINER", createdBy = "test"),
        )
        manifest = manifest.copy(
            artifacts = listOf(artifact),
            video = VideoStreamRecord(artifactId = artifact.artifactId),
        )
        manifest = sessionStore.transition(files, manifest, SessionLifecycleState.FINALIZING)
        manifest = sessionStore.transition(files, manifest, SessionLifecycleState.FINALIZED)

        val stored = P6AnalysisStore().persist(files, manifest, result())
        assertTrue(stored.file.isFile)
        val persistedJson = stored.file.readText()
        assertTrue(persistedJson.contains("\"schema_version\": \"p11_persisted_analysis_1.0.0\""))
        assertTrue(persistedJson.contains("\"analysis_schema_version\": \"p6_analysis_1.0.0\""))
        assertTrue(persistedJson.contains("\"measurements\""))
        assertTrue(persistedJson.contains("\"acoustic_modal_observations\""))
        assertTrue(persistedJson.contains("\"visual_oscillation_observations\""))
        assertTrue(persistedJson.contains("\"audio_visual_modal_compatibilities\""))
        assertTrue(persistedJson.contains("\"audio_rms_timeline\""))
        assertTrue(persistedJson.contains("\"bin_width_us\": 10000"))
        assertTrue(persistedJson.contains("\"maximum_bins\""))
        assertTrue(persistedJson.contains("\"channel_count\": 1"))
        assertTrue(persistedJson.contains("\"clipped_fraction\""))
        assertTrue(stored.presentation.detail.contains("Audio RMS waveform"))
        assertTrue(persistedJson.contains("\"lower_time_us\": 100"))
        assertTrue(persistedJson.contains("\"upper_time_us\": 200"))
        assertTrue(persistedJson.contains("\"trajectories\""))
        val restored = P6AnalysisStore().restoreLatest(root)
        assertNotNull(restored)
        assertTrue(requireNotNull(restored).detail.contains("Audio RMS waveform"))

        raw.setWritable(true)
        raw.writeBytes(byteArrayOf(9, 9, 9, 9))
        val restoredAfterTamper = P6AnalysisStore().restoreLatest(root)
        assertEquals("Saved analysis unavailable", restoredAfterTamper?.headline)
    }

    @Test
    fun `restore selects the most recently persisted verified analysis rather than raw directory mtime`() {
        val root = temporaryFolder.newFolder("sessions")
        val older = finalizedSession(root, "older", 12.0)
        val newer = finalizedSession(root, "newer", 34.0)
        var persistedAt = 1_000L
        val store = P6AnalysisStore { persistedAt }
        val olderStored = store.persist(older.files, older.manifest, result(12.0))
        persistedAt = 2_000L
        val newerStored = store.persist(newer.files, newer.manifest, result(34.0))

        assertTrue(olderStored.file.setLastModified(3_000L))
        assertTrue(newerStored.file.setLastModified(1_000L))
        assertTrue(older.files.sessionDirectory.setLastModified(3_000L))
        assertTrue(newer.files.sessionDirectory.setLastModified(1_000L))

        val restored = requireNotNull(store.restoreLatest(root))
        assertEquals(newerStored.presentation.detail, restored.detail)
        assertTrue(restored.persistedAudit)
    }

    @Test
    fun `history exposes only raw-bound integrity-verified entries in newest-first order`() {
        val root = temporaryFolder.newFolder("history-sessions")
        val first = finalizedSession(root, "first", 12.0)
        val second = finalizedSession(root, "second", 34.0)
        var persistedAt = 1_000L
        val store = P6AnalysisStore { persistedAt }
        store.persist(first.files, first.manifest, result(12.0))
        persistedAt = 2_000L
        store.persist(second.files, second.manifest, result(34.0))

        val history = store.listHistory(root)
        assertEquals(listOf("session_second", "session_first"), history.map { it.sessionId })
        assertEquals(2_000L, history.first().persistedAtEpochMillis)
        assertTrue(history.first().presentation.detail.contains("Audio RMS waveform"))

        val firstRaw = java.io.File(first.files.sessionDirectory, "raw/imported_media")
        assertTrue(firstRaw.setWritable(true))
        firstRaw.writeBytes(byteArrayOf(99))
        assertEquals(listOf("session_second"), store.listHistory(root).map { it.sessionId })
    }

    private fun finalizedSession(root: java.io.File, id: String, velocity: Double): FinalizedSession {
        val sessionStore = SessionStore(root, idGenerator = { "session_$id" }, wallTimeMillis = { 123L })
        val (files, created) = sessionStore.create(device(), "test")
        var manifest = sessionStore.transition(
            files,
            created.copy(mediaProvenance = SessionMediaProvenance.IMPORTED_MEDIA),
            SessionLifecycleState.RECORDING,
        )
        val raw = sessionStore.createArtifactFile(files, "raw/imported_media")
        raw.writeBytes(byteArrayOf(velocity.toInt().toByte()))
        val artifact = sessionStore.finalizeArtifact(
            files,
            ArtifactRecord("imported_media", type = "ENCODED_VIDEO", relativePath = "raw/imported_media", mediaType = "video/mp4", format = "IMPORTED_CONTAINER", createdBy = "test"),
        )
        manifest = manifest.copy(
            artifacts = listOf(artifact),
            video = VideoStreamRecord(artifactId = artifact.artifactId),
        )
        manifest = sessionStore.transition(files, manifest, SessionLifecycleState.FINALIZING)
        manifest = sessionStore.transition(files, manifest, SessionLifecycleState.FINALIZED)
        return FinalizedSession(files, manifest)
    }

    private fun device() = DeviceProvenance("p6", 7, "debug", "test", "test", "test", "test", "1", 1)

    private fun result(velocity: Double = 12.0) = P6AnalysisResult(
        provenance = P6MediaProvenance.IMPORTED_MEDIA,
        acousticQuality = P6AcousticQuality(8_000, 1, 0, 0, 0.0, null, listOf("NO_DECODABLE_AUDIO_SAMPLES")),
        acousticCandidates = emptyList(),
        hypotheses = emptyList(),
        measurements = listOf(P6Measurement("track_a_pre_velocity_x", velocity, "px/s", velocity - 2.0, velocity + 2.0, "WEAKLY_IDENTIFIABLE", "PTS fit", listOf("track_a"))),
        trajectories = listOf(P6Trajectory("track_a", samples = listOf(P6TrajectorySample(100L, 1.0, 2.0, 0.5, true)))),
        withheld = listOf("ABSOLUTE_MASS_NOT_IDENTIFIABLE"),
        diagnostics = listOf("TEST"),
        modalObservations = listOf(P6ModalObservation("audio_mode", 100L, 200L, 5.0, 4.0, 6.0, null, null, 3, emptyList())),
        visualOscillationObservations = listOf(P6VisualOscillationObservation("visual_mode", "track_a", 100L, 200L, 5.0, 4.0, 6.0, 1.0, 3, emptyList())),
        modalCompatibilities = listOf(P6AudioVisualModalCompatibility("compatibility", "audio_mode", "visual_mode", 100L, 200L, 4.0, 6.0, emptyList())),
        rmsTimeline = P6RmsTimeline(
            10_000L, "audio_stream_time_zero", 8_000, 1, 80L, 0L, 10_000L,
            listOf(P6RmsBin(0L, 10_000L, 0.25, 80L)), P6RmsBin(0L, 10_000L, 0.25, 80L), 1, false, emptyList(),
        ),
    )

    private data class FinalizedSession(
        val files: org.framechanics.app.storage.SessionFiles,
        val manifest: org.framechanics.app.contract.SessionManifest,
    )
}
