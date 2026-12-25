package org.framechanics.app.p6

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.storage.AndroidSessionEnvironment
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Optional device control. The source is copied; its raw bytes and earlier result stay intact. */
@RunWith(AndroidJUnit4::class)
class P7NearBlackCaptureAdmissionInstrumentedTest {
    @Test fun darkCaptureKeepsAudioButWithholdsImageMotion() {
        val arguments = InstrumentationRegistry.getArguments()
        val sourceSessionId = arguments.getString("source_session_id")
        val expectedVideoHash = arguments.getString("source_video_sha256")
        assumeNotNull(sourceSessionId, expectedVideoHash)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = AndroidSessionEnvironment.selectStorage(context).sessionsRoot
        val source = File(root, requireNotNull(sourceSessionId))
        val sourceVideo = File(source, "raw/video_primary.mp4")
        assertTrue(sourceVideo.isFile)
        assertEquals(requireNotNull(expectedVideoHash).uppercase(), IntegrityVerifier.sha256(sourceVideo).uppercase())

        val replayId = "session_rc2_low_light_replay_${System.currentTimeMillis()}"
        val replay = File(root, replayId)
        assertTrue(replay.mkdir())
        assertTrue(File(source, "raw").copyRecursively(File(replay, "raw")))
        assertTrue(File(source, "metadata").copyRecursively(File(replay, "metadata")))
        val manifest = ManifestJsonCodec.decode(File(source, "manifest.json").readText())
        File(replay, "manifest.json").writeText(ManifestJsonCodec.encode(manifest.copy(sessionId = replayId)))

        val presentation = P6ProductSubmitController().submit(replay)
        assertTrue(presentation.persistedAudit)
        val analysis = JSONObject(File(File(File(root, "p6_analysis"), replayId), "analysis.json").readText())
        val measurements = analysis.getJSONArray("measurements")
        assertTrue((0 until measurements.length()).none { index ->
            val measurement = measurements.getJSONObject(index)
            measurement.optString("unit") == "px/s" && !measurement.isNull("value")
        })
        assertEquals(0, analysis.getJSONArray("trajectories").length())
        val withheld = analysis.getJSONArray("withheld")
        assertTrue((0 until withheld.length()).any { withheld.getString(it) == "IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT" })
        assertTrue(presentation.detail.contains("Image motion unavailable"))
        assertEquals(requireNotNull(expectedVideoHash).uppercase(), IntegrityVerifier.sha256(sourceVideo).uppercase())
    }
}
