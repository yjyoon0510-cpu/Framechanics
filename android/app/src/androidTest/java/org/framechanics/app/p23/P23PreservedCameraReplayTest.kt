package org.framechanics.app.p23

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.p6.P6ProductSubmitController
import org.framechanics.app.storage.AndroidSessionEnvironment
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Development replay of the preserved Camera2 bottle recording.  It calls the same production
 * submit controller as the UI after first binding the exact original bytes by SHA-256. It copies
 * only immutable raw-session inputs into a new test session so a fresh production result cannot
 * be confused with, altered, or silently read from the historical P24 terminal trace. The test
 * deliberately does not assert a physical outcome: a scientific refusal remains valid evidence.
 */
@RunWith(AndroidJUnit4::class)
class P23PreservedCameraReplayTest {
    @Test
    fun preservedBottleRecordingReplaysThroughProductionControllerAndPersists() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = AndroidSessionEnvironment.selectStorage(context).sessionsRoot
        val original = File(root, "session_$SESSION_ID")
        val video = File(original, "raw/video_primary.mp4")
        assertTrue("The preserved Camera2 session must remain available", video.isFile)
        assertTrue(
            "The preserved Camera2 video bytes must match the bound SHA-256",
            IntegrityVerifier.sha256(video).equals(EXPECTED_VIDEO_SHA256, ignoreCase = true),
        )

        val session = freshReplaySession(root, original)
        val presentation = P6ProductSubmitController().submit(session)
        assertTrue("The production terminal result must be integrity persisted", presentation.persistedAudit)

        val analysis = File(File(File(root, "p6_analysis"), session.name), "analysis.json")
        assertTrue("The persisted terminal trace must exist", analysis.isFile)
        val result = JSONObject(analysis.readText())
        val diagnostics = result.getJSONArray("diagnostics").let { values ->
            (0 until values.length()).map { values.getString(it) }
        }
        assertTrue("The replay must persist its P27 bounded anonymous-hypothesis contract", result.optString("analysis_schema_version").startsWith("p27_"))
        assertTrue(
            "The replay must preserve P26 temporal association diagnostics",
            diagnostics.contains("P26_PTS_PREDICTED_ONE_TO_ONE_REGION_ASSOCIATION"),
        )
        val retention = diagnostics.firstOrNull { it.startsWith("P27_BOUNDED_ANONYMOUS_CANDIDATE_RETENTION=") }
        assertNotNull("The replay must disclose candidate retention", retention)
        val (retained, eligible) = requireNotNull(retention)
            .substringAfter('=')
            .split('/')
            .map(String::toInt)
        assertTrue("Multiple competing anonymous regions must remain", eligible >= 2)
        assertEquals("The replay must not silently select only the dominant candidate", eligible, retained)
        val trajectories = result.getJSONArray("trajectories")
        assertEquals("Every retained candidate must appear in the persisted result", retained, trajectories.length())
        assertTrue(
            "Every persisted trajectory must retain its anonymous P23 region identity",
            (0 until trajectories.length()).all {
                trajectories.getJSONObject(it).getString("track_id").matches(Regex("p23_region_[0-9]+"))
            },
        )
        assertNotNull("The replayed result must restore from its durable trace", P6ProductSubmitController.restoreLatest(root))
    }

    private fun freshReplaySession(root: File, original: File): File {
        val replayId = "session_p27_replay_${System.currentTimeMillis()}"
        val target = File(root, replayId)
        assertTrue("A fresh replay destination must be created", target.mkdir())
        assertTrue("Raw replay inputs must copy without altering the preserved session", File(original, "raw").copyRecursively(File(target, "raw")))
        assertTrue("Metadata replay inputs must copy without altering the preserved session", File(original, "metadata").copyRecursively(File(target, "metadata")))
        val manifest = ManifestJsonCodec.decode(File(original, "manifest.json").readText())
        File(target, "manifest.json").writeText(ManifestJsonCodec.encode(manifest.copy(sessionId = replayId)))
        return target
    }

    private companion object {
        const val SESSION_ID = "0edab460-f594-4bf1-aff2-94c655844ed8"
        const val EXPECTED_VIDEO_SHA256 = "620EC7E3D392E09ABF731D637FE0936051AB894AE338423D1B42019279CB5BFD"
    }
}
