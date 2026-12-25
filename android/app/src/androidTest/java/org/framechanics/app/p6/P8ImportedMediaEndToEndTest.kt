package org.framechanics.app.p6

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.contract.SessionMediaProvenance
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs

/**
 * Device-only P8 evidence.  Each test starts with an ordinary content URI, then exercises the
 * product importer, MediaExtractor/MediaCodec, bounded analysis, persistence, and restoration.
 * Fixture truth is generated outside the production estimator and is intentionally conservative:
 * only direct container timing and Tier-1 image-space observations are asserted.
 */
@RunWith(AndroidJUnit4::class)
class P8ImportedMediaEndToEndTest {
    @Test
    fun fixtureTransportPreflight() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val provider = targetContext.packageManager.resolveContentProvider(
            P8FixtureTransport.AUTHORITY,
            PackageManager.MATCH_ALL,
        )
        assertNotNull("Granted fixture authority must resolve in the target application", provider)
        requireNotNull(provider).also {
            assertEquals(P8FixtureTransport.PACKAGE_NAME, it.packageName)
            assertEquals(P8FixtureTransport.PROVIDER_CLASS, it.name)
            assertTrue(it.exported)
            assertTrue(it.grantUriPermissions)
        }

        val expected = assetBytes(P8FixtureTransport.CLEAR_SYNC_FIXTURE)
        val received = targetContext.contentResolver.openInputStream(
            P8FixtureTransport.uriFor(P8FixtureTransport.CLEAR_SYNC_FIXTURE),
        )?.use { it.readBytes() }
        assertNotNull("Fixture content URI must be readable", received)
        assertEquals(expected.size, requireNotNull(received).size)
        assertEquals(sha256(expected), sha256(received))
    }

    @Test
    fun clearSynchronizedImportProducesAudioBoundedFeatureMeasurementsAndRestores() {
        val run = analyze("av_e2e_1_clear_sync.mp4")
        val rms = run.analysis.getJSONObject("audio_rms_timeline")
        assertEquals(10_000L, rms.getLong("bin_width_us"))
        assertEquals("normalized_sample_full_scale", rms.getString("amplitude_unit"))
        assertTrue(rms.getJSONArray("bins").length() > 0)
        assertTrue(run.presentation.detail.contains("Audio RMS waveform"))
        val candidate = nearestAudio(run.analysis, 1_020_000L)
        assertNotNull("The real AAC decode must retain the known transient", candidate)
        assertTrue(abs(candidate!!.getLong("center_time_us") - 1_020_000L) <= 125_000L)
        assertTrue("Exact-codec-PTS feature tracks must yield Tier-1 px/s observations", velocityCount(run.analysis) > 0)
        val audioTimed = run.analysis.getJSONArray("interaction_hypotheses").objects().filter {
            !it.isNull("acoustic_candidate_id") && it.getLong("lower_time_us") <= 1_020_000L && it.getLong("upper_time_us") >= 1_020_000L
        }
        assertTrue("Audio must constrain a retained feature-motion timing interval", audioTimed.isNotEmpty())
        assertTrue(audioTimed.all { it.getString("source_status") == "FEATURE_TRACKLET_MOTION_COINCIDENCE_NOT_OBJECT_OR_CONTACT" })
        assertTrue(run.presentation.detail.contains("Feature tracklets"))
        assertRestores(run)
    }

    @Test
    fun louderDistractorIsRetainedWithoutBeingCollapsedIntoTheVisualEvent() {
        val run = analyze("av_e2e_2_distractor.mp4")
        val candidates = run.analysis.getJSONArray("acoustic_candidates")
        assertNotNull(nearestAudio(run.analysis, 450_000L))
        assertNotNull(nearestAudio(run.analysis, 1_020_000L))
        assertTrue("Audio alternatives remain source-unresolved", candidates.length() >= 2)
        assertTrue(run.analysis.getJSONArray("interaction_hypotheses").allStrings("source_status").all {
            it == "FEATURE_TRACKLET_MOTION_COINCIDENCE_NOT_OBJECT_OR_CONTACT"
        })
    }

    @Test
    fun visualOnlyContainerDegradesWithoutInventingAudio() {
        val run = analyze("av_e2e_4_visual_only.mp4")
        val rms = run.analysis.getJSONObject("audio_rms_timeline")
        assertEquals(0L, rms.getLong("decoded_frame_count"))
        assertTrue(rms.isNull("maximum_bin"))
        assertEquals(0, run.analysis.getJSONArray("acoustic_candidates").length())
        assertTrue(run.analysis.getJSONArray("diagnostics").strings().contains("NO_CAPTURED_AUDIO_STREAM"))
        assertTrue(run.analysis.getJSONArray("measurements").allStrings("unit").contains("px/s"))
        assertTrue(run.analysis.getJSONArray("interaction_hypotheses").objects().all { it.isNull("acoustic_candidate_id") })
    }

    @Test
    fun variableContainerPtsSurviveDemuxAndAmbiguousSceneRetainsAlternatives() {
        val variable = analyze("av_e2e_6_variable_pts.mp4")
        val pts = firstTrajectoryPts(variable.analysis)
        assertTrue("Actual nonuniform MediaCodec PTS, not nominal FPS, must reach the tracklet", pts.zipWithNext().map { it.second - it.first }.toSet().size > 1)
        val ambiguous = analyze("av_e2e_5_ambiguous_pairs.mp4")
        assertTrue("Multiple feature-motion alternatives must remain visible", ambiguous.analysis.getJSONArray("interaction_hypotheses").length() >= 2)
    }

    private fun analyze(name: String): AnalysisRun {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val imported = P6ImportedMediaSessionImporter(target).import(P8FixtureTransport.uriFor(name))
        assertEquals(SessionMediaProvenance.IMPORTED_MEDIA, imported.manifest.mediaProvenance)
        val artifact = imported.manifest.artifacts.single { it.artifactId == "imported_media" }
        assertEquals(assetSha256(name), requireNotNull(artifact.sha256).uppercase(Locale.ROOT))
        val presentation = P6ProductSubmitController().submit(imported.files.sessionDirectory)
        assertTrue("The product result must be integrity persisted", presentation.persistedAudit)
        val analysisFile = File(File(File(imported.files.sessionDirectory.parentFile, "p6_analysis"), imported.manifest.sessionId), "analysis.json")
        assertTrue(analysisFile.isFile)
        return AnalysisRun(imported, presentation, JSONObject(analysisFile.readText()))
    }

    private fun assertRestores(run: AnalysisRun) {
        val root = requireNotNull(run.imported.files.sessionDirectory.parentFile)
        val restored = P6ProductSubmitController.restoreLatest(root)
        assertNotNull(restored)
        assertTrue(requireNotNull(restored).persistedAudit)
        assertEquals(run.presentation.detail, restored.detail)
        assertTrue(restored.detail.contains("Audio RMS waveform"))
    }

    private fun assetSha256(name: String): String {
        return sha256(assetBytes(name))
    }

    private fun assetBytes(name: String): ByteArray = InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { it.readBytes() }
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }

    private fun nearestAudio(root: JSONObject, expectedUs: Long): JSONObject? = root.getJSONArray("acoustic_candidates").objects()
        .minByOrNull { abs(it.getLong("center_time_us") - expectedUs) }
        ?.takeIf { abs(it.getLong("center_time_us") - expectedUs) <= 125_000L }

    private fun velocityCount(root: JSONObject): Int = root.getJSONArray("measurements").objects().count { it.optString("unit") == "px/s" && !it.isNull("value") }
    private fun firstTrajectoryPts(root: JSONObject): List<Long> = root.getJSONArray("trajectories").getJSONObject(0).getJSONArray("samples").objects().map { it.getLong("presentation_time_us") }

    private data class AnalysisRun(val imported: P6ImportedSession, val presentation: P6ProductPresentation, val analysis: JSONObject)
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }
private fun JSONArray.allStrings(name: String): List<String> = objects().map { it.getString(name) }
