package org.framechanics.app.p23

import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.contract.ObservationQualityLevel
import org.framechanics.app.gate3.visual.GrayFrame
import org.framechanics.app.gate3.visual.SparseFeatureTracker
import org.framechanics.app.gate3.visual.TrackingFrameInput
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream

/** P23's actual pure tracking/region core on JPEG-derived luma; no annotation access. */
class Davis2017P23RegionBenchmarkTest {
    @Test
    fun exportEligibleAnonymousRegionSamples() {
        val lumaDirectory = System.getenv("FRAMECHANICS_DAVIS_LUMA_DIR")
        val sequence = System.getenv("FRAMECHANICS_DAVIS_SEQUENCE")
        val outputPath = System.getenv("FRAMECHANICS_DAVIS_P23_OUTPUT")
        assumeTrue("External P23 benchmark is opt-in",
            lumaDirectory != null && sequence != null && outputPath != null)
        require(sequence!!.matches(Regex("[a-z0-9-]+")))
        val frames = requireNotNull(File(lumaDirectory!!, sequence).listFiles())
            .filter { it.name.matches(Regex("[0-9]{5}\\.gray")) }.sortedBy { it.name }
        assertTrue("No JPEG-derived luma frames", frames.isNotEmpty())
        val session = SparseFeatureTracker(P23TrackingCore.configuration()).newStreamingSession()
        var sourceWidth = 0
        var sourceHeight = 0
        var analysisWidth = 0
        var analysisHeight = 0
        frames.forEachIndexed { index, file ->
            require(file.name == "${index.toString().padStart(5, '0')}.gray")
            val gray = DataInputStream(FileInputStream(file)).use { input ->
                sourceWidth = input.readInt()
                sourceHeight = input.readInt()
                analysisWidth = input.readInt()
                analysisHeight = input.readInt()
                val pixels = ByteArray(analysisWidth * analysisHeight)
                input.readFully(pixels)
                require(input.read() == -1)
                GrayFrame(analysisWidth, analysisHeight, pixels)
            }
            val frame = DecodedFrameObservation(
                decodedFrameId = "p23_frame_$index",
                decoderSequenceIndex = index.toLong(),
                decoderPresentationTimeUs = index * 33_333L,
                gate2SampleIds = emptyList(),
                sampleIdentityStatus = DecodedSampleIdentityStatus.UNMATCHED_DECODER_PTS,
                sourceWidthPx = sourceWidth,
                sourceHeightPx = sourceHeight,
                analysisWidthPx = gray.width,
                analysisHeightPx = gray.height,
                sourceToAnalysisScaleX = gray.width.toDouble() / sourceWidth,
                sourceToAnalysisScaleY = gray.height.toDouble() / sourceHeight,
                qualityLevel = ObservationQualityLevel.DEGRADED,
                blurScore = 0.0,
                qualityFlags = listOf("P23_FULL_CLIP_EXACT_CODEC_PTS", "P23_NO_GATE2_FRAME_ASSOCIATION"),
            )
            session.accept(TrackingFrameInput(frame, gray))
        }
        val tracked = session.finish()
        val featurePoints = JSONArray()
        tracked.featureObservations.forEach { feature ->
            val frame = (feature.presentationTimeUs / 33_333L).toInt()
            require(feature.presentationTimeUs == frame * 33_333L)
            featurePoints.put(JSONObject()
                .put("frame", frame)
                .put("tracklet_id", feature.trackletId)
                .put("x_analysis_px", feature.xPx)
                .put("y_analysis_px", feature.yPx))
        }
        var stageAudit: P23AssemblyStageAudit? = null
        val result = P23TrackingCore.reconstruct(tracked,
            P23DominantMotionAssembler(auditSink = { stageAudit = it }))
        val stages = requireNotNull(stageAudit)
        val residualFrameSummaries = JSONArray()
        val outlierFeaturePoints = JSONArray()
        stages.frameResiduals.forEach { audit ->
            val frame = (audit.presentationTimeUs / 33_333L).toInt()
            require(audit.presentationTimeUs == frame * 33_333L)
            residualFrameSummaries.put(JSONObject()
                .put("frame", frame)
                .put("model_status", audit.modelStatus)
                .put("input_link_count", audit.inputLinkCount)
                .put("median_residual_px", audit.medianResidualPx)
                .put("outlier_threshold_px", audit.outlierThresholdPx)
                .put("outlier_link_count", audit.featureResiduals.count { it.aboveOutlierThreshold }))
            audit.featureResiduals.filter { it.aboveOutlierThreshold }.forEach { residual ->
                outlierFeaturePoints.put(JSONObject()
                    .put("frame", frame)
                    .put("tracklet_id", residual.trackletId)
                    .put("x_analysis_px", residual.toXPx)
                    .put("y_analysis_px", residual.toYPx)
                    .put("residual_px", residual.residualPx))
            }
        }
        val residualRegions = JSONArray()
        stages.residualRegions.forEach { region ->
            val frame = (region.presentationTimeUs / 33_333L).toInt()
            require(region.presentationTimeUs == frame * 33_333L)
            residualRegions.put(JSONObject()
                .put("frame", frame)
                .put("x_analysis_px", region.centerXPx)
                .put("y_analysis_px", region.centerYPx)
                .put("supporting_feature_count", region.supportingFeatureCount))
        }
        val assembledStates = JSONArray()
        stages.assembledTracks.forEach { track ->
            track.samples.forEach { sample ->
                val frame = (sample.presentationTimeUs / 33_333L).toInt()
                require(sample.presentationTimeUs == frame * 33_333L)
                assembledStates.put(JSONObject()
                    .put("frame", frame)
                    .put("region_id", track.trackId)
                    .put("x_analysis_px", sample.centerXPx)
                    .put("y_analysis_px", sample.centerYPx))
            }
        }
        val states = JSONArray()
        result.anonymousCandidates.forEach { candidate ->
            candidate.track.samples.forEach { sample ->
                val frame = (sample.presentationTimeUs / 33_333L).toInt()
                require(sample.presentationTimeUs == frame * 33_333L)
                states.put(JSONObject()
                    .put("frame", frame)
                    .put("region_id", candidate.track.trackId)
                    .put("x_analysis_px", sample.centerXPx)
                    .put("y_analysis_px", sample.centerYPx)
                    .put("localization_radius_px", sample.localizationRadiusPx)
                    .put("supporting_feature_count", sample.supportingFeatureCount))
            }
        }
        val output = JSONObject()
            .put("schema_name", "org.framechanics.validation.davis2017_p23_eligible_regions")
            .put("sequence", sequence)
            .put("frame_count", frames.size)
            .put("source_width", sourceWidth)
            .put("source_height", sourceHeight)
            .put("analysis_width", analysisWidth)
            .put("analysis_height", analysisHeight)
            .put("feature_observation_count", tracked.featureObservations.size)
            .put("feature_link_count", tracked.links.size)
            .put("feature_points", featurePoints)
            .put("outlier_feature_points", outlierFeaturePoints)
            .put("frame_residual_summaries", residualFrameSummaries)
            .put("eligible_region_count", result.anonymousCandidates.size)
            .put("residual_region_count", stages.residualRegions.size)
            .put("assembled_track_count", stages.assembledTracks.size)
            .put("eligible_track_count_before_axis_fit", stages.eligibleTrackIdsBeforeAxisFit.size)
            .put("eligible_track_ids_before_axis_fit", JSONArray(stages.eligibleTrackIdsBeforeAxisFit))
            .put("residual_regions_before_association", residualRegions)
            .put("assembled_track_states_before_eligibility", assembledStates)
            .put("diagnostics", JSONArray(result.diagnostics))
            .put("region_samples", states)
            .put("timing_semantics", "SYNTHETIC_33333_US_PER_FRAME_NOT_SOURCE_TIME")
        File(outputPath!!).also { requireNotNull(it.parentFile).mkdirs() }.writeText(output.toString(2))
    }
}
