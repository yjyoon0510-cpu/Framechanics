package org.framechanics.app.gate3

import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.contract.ObservationQualityLevel
import org.framechanics.app.gate3.contract.VisibilityState
import org.framechanics.app.gate3.hypothesis.AnonymousBodyHypothesisEngine
import org.framechanics.app.gate3.motion.MotionEvidenceBuilder
import org.framechanics.app.gate3.visual.GrayFrame
import org.framechanics.app.gate3.visual.SparseFeatureTracker
import org.framechanics.app.gate3.visual.TrackingFrameInput
import org.framechanics.app.gate3.visual.blurScore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Local external-data benchmark. Indexed masks are never loaded by this runner. */
class Davis2017ExternalBenchmarkTest {
    @Test
    fun exportAnonymousBodyStatesFromJpegsOnly() {
        val lumaDirectory = System.getenv("FRAMECHANICS_DAVIS_LUMA_DIR")
        val sequence = System.getenv("FRAMECHANICS_DAVIS_SEQUENCE")
        val outputPath = System.getenv("FRAMECHANICS_DAVIS_OUTPUT")
        assumeTrue("External benchmark is opt-in", lumaDirectory != null && sequence != null && outputPath != null)
        require(sequence!!.matches(Regex("[a-z0-9-]+")))
        val configuration = Gate3AnonymousBodyAnalyzer.defaultConfiguration()
        val frames = mutableListOf<DecodedFrameObservation>()
        val session = SparseFeatureTracker(configuration).newStreamingSession()
        val files = requireNotNull(File(lumaDirectory!!, sequence).listFiles())
            .filter { it.name.matches(Regex("[0-9]{5}\\.gray")) }.sortedBy { it.name }
        assertTrue("No derived JPEG luma frames", files.isNotEmpty())
        files.forEachIndexed { index, file ->
                require(file.name == "${index.toString().padStart(5, '0')}.gray")
                val decoded = DataInputStream(FileInputStream(file)).use { input ->
                    val sourceWidth = input.readInt()
                    val sourceHeight = input.readInt()
                    val width = input.readInt()
                    val height = input.readInt()
                    require(sourceWidth > 0 && sourceHeight > 0 && width > 0 && height > 0)
                    val pixels = ByteArray(width * height)
                    input.readFully(pixels)
                    require(input.read() == -1)
                    LumaFrame(sourceWidth, sourceHeight, GrayFrame(width, height, pixels))
                }
                val gray = decoded.gray
                val width = gray.width
                val height = gray.height
                val blur = blurScore(gray)
                val frame = DecodedFrameObservation(
                    decodedFrameId = "decoded_frame_${index.toString().padStart(6, '0')}",
                    decoderSequenceIndex = index.toLong(),
                    decoderPresentationTimeUs = index * 1_000_000L,
                    gate2SampleIds = listOf("external_frame_$index"),
                    sampleIdentityStatus = DecodedSampleIdentityStatus.EXACT_PTS_UNIQUE,
                    sourceWidthPx = decoded.sourceWidth,
                    sourceHeightPx = decoded.sourceHeight,
                    analysisWidthPx = width,
                    analysisHeightPx = height,
                    sourceToAnalysisScaleX = width.toDouble() / decoded.sourceWidth,
                    sourceToAnalysisScaleY = height.toDouble() / decoded.sourceHeight,
                    qualityLevel = when {
                        blur < 0.008 -> ObservationQualityLevel.POOR
                        blur < 0.025 -> ObservationQualityLevel.DEGRADED
                        else -> ObservationQualityLevel.GOOD
                    },
                    blurScore = blur,
                    qualityFlags = if (blur < 0.025) listOf("LOW_SPATIAL_DETAIL_OR_BLUR") else emptyList(),
                )
                frames += frame
                session.accept(TrackingFrameInput(frame, gray))
        }
        val tracking = session.finish()
        val motion = MotionEvidenceBuilder().build(frames, tracking.links)
        val bodies = AnonymousBodyHypothesisEngine(configuration).build(frames, motion.motionGroups, tracking.tracklets)
        val features = JSONArray()
        tracking.featureObservations.forEach { feature ->
            features.put(JSONObject()
                .put("frame", feature.decodedFrameId.removePrefix("decoded_frame_").toInt())
                .put("tracklet_id", feature.trackletId)
                .put("x_analysis_px", feature.xPx)
                .put("y_analysis_px", feature.yPx))
        }
        val groups = JSONArray()
        motion.motionGroups.forEach { group ->
            groups.put(JSONObject()
                .put("frame", group.decodedFrameId.removePrefix("decoded_frame_").toInt())
                .put("group_id", group.motionGroupId)
                .put("x_analysis_px", group.centerXPx)
                .put("y_analysis_px", group.centerYPx)
                .put("supporting_tracklet_count", group.supportingTrackletIds.size)
                .put("supporting_tracklet_ids", JSONArray(group.supportingTrackletIds))
                .put("roles", JSONArray(group.sourceRoleScores.keys.map { it.name })))
        }
        val global = JSONArray()
        motion.globalMotion.forEach { evidence ->
            global.put(JSONObject()
                .put("to_frame", evidence.toDecodedFrameId.removePrefix("decoded_frame_").toInt())
                .put("quality", evidence.quality.name)
                .put("applied_to_residual_motion", evidence.appliedToResidualMotion)
                .put("translation_x_analysis_px", evidence.translationXPx)
                .put("translation_y_analysis_px", evidence.translationYPx))
        }
        val states = JSONArray()
        bodies.bodies.forEach { body ->
            body.bodyStates.filter { it.visibilityState == VisibilityState.VISIBLE && it.locationObserved &&
                it.centerXPx != null && it.centerYPx != null }.forEach { state ->
                states.put(JSONObject()
                    .put("frame", state.decodedFrameId.removePrefix("decoded_frame_").toInt())
                    .put("body_id", body.bodyHypothesisId)
                    .put("x_analysis_px", state.centerXPx)
                    .put("y_analysis_px", state.centerYPx))
            }
        }
        val output = JSONObject()
            .put("schema_name", "org.framechanics.validation.davis2017_jpeg_only_body_states")
            .put("sequence", sequence)
            .put("frame_count", frames.size)
            .put("source_width", frames.first().sourceWidthPx)
            .put("source_height", frames.first().sourceHeightPx)
            .put("analysis_width", frames.first().analysisWidthPx)
            .put("analysis_height", frames.first().analysisHeightPx)
            .put("feature_observation_count", tracking.featureObservations.size)
            .put("tracklet_count", tracking.tracklets.size)
            .put("motion_group_count", motion.motionGroups.size)
            .put("body_hypothesis_count", bodies.bodies.size)
            .put("feature_points", features)
            .put("motion_groups", groups)
            .put("global_motion", global)
            .put("body_states", states)
            .put("timing_semantics", "SYNTHETIC_FRAME_INDEX_ONLY_NOT_PHYSICAL_SECONDS")
        File(outputPath!!).also { requireNotNull(it.parentFile).mkdirs() }.writeText(output.toString(2))
    }

    private data class LumaFrame(val sourceWidth: Int, val sourceHeight: Int, val gray: GrayFrame)
}
