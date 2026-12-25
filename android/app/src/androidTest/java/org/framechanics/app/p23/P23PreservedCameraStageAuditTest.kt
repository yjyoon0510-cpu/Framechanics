package org.framechanics.app.p23

import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.contract.Gate3AnalysisConfiguration
import org.framechanics.app.gate3.contract.ObservationQualityLevel
import org.framechanics.app.gate3.visual.GrayFrame
import org.framechanics.app.gate3.visual.SparseFeatureTracker
import org.framechanics.app.gate3.visual.TrackingFrameInput
import org.framechanics.app.storage.AndroidSessionEnvironment
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Test-only stage audit for the hash-bound bottle development clip. It invokes
 * the same MediaCodec, GrayFrame, SparseFeatureTracker, and P23 assembler as
 * production, but writes no product analysis and provides no annotation or
 * physical claim to production. The cache JSON is an inspection artifact used
 * to find the first stage that loses early visual motion.
 */
@RunWith(AndroidJUnit4::class)
class P23PreservedCameraStageAuditTest {
    @Test
    fun preservedBottleStageAuditRetainsPreselectionEvidence() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = AndroidSessionEnvironment.selectStorage(context).sessionsRoot
        val video = File(File(File(root, "session_$SESSION_ID"), "raw"), "video_primary.mp4")
        assertTrue("The preserved Camera2 video must remain present", video.isFile)
        assertTrue(
            "The stage audit must bind the original recording bytes",
            IntegrityVerifier.sha256(video).equals(EXPECTED_VIDEO_SHA256, ignoreCase = true),
        )

        val audit = decodeAndAudit(video)
        assertTrue("The bounded production decoder must produce observations", audit.getInt("decoded_frame_count") >= 24)
        assertTrue("The production sparse tracker must expose actual links", audit.getInt("feature_link_count") > 0)
        assertNotNull("The audit must serialize an eligible-candidate array", audit.optJSONArray("eligible_candidates"))
        File(context.cacheDir, AUDIT_FILE_NAME).writeText(audit.toString(2))
    }

    private fun decodeAndAudit(media: File): JSONObject {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(media.absolutePath)
            val videoTrack = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("no decodable video track")
            val inputFormat = extractor.getTrackFormat(videoTrack)
            val mime = requireNotNull(inputFormat.getString(MediaFormat.KEY_MIME))
            extractor.selectTrack(videoTrack)
            val requested = MediaFormat(inputFormat).also {
                it.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            }
            val decoder = MediaCodec.createDecoderByType(mime).also { it.configure(requested, null, null, 0); it.start() }
            codec = decoder
            val tracker = SparseFeatureTracker(configuration())
            val session = tracker.newStreamingSession()
            val info = MediaCodec.BufferInfo()
            var sequence = 0L
            var accepted = 0
            var inputDone = false
            var outputDone = false
            var idle = 0
            while (!outputDone && accepted < MAXIMUM_FRAMES) {
                var progressed = false
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val input = requireNotNull(decoder.getInputBuffer(inputIndex)).also { it.clear() }
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, extractor.sampleFlags)
                            extractor.advance()
                        }
                        progressed = true
                    }
                }
                when (val outputIndex = decoder.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> progressed = true
                    in 0..Int.MAX_VALUE -> {
                        progressed = true
                        if (info.size > 0) decoder.getOutputImage(outputIndex)?.use { image ->
                            val gray = image.copyLuma()
                            val observation = DecodedFrameObservation(
                                decodedFrameId = "p23_audit_frame_$sequence",
                                decoderSequenceIndex = sequence++,
                                decoderPresentationTimeUs = info.presentationTimeUs,
                                gate2SampleIds = emptyList(),
                                sampleIdentityStatus = DecodedSampleIdentityStatus.UNMATCHED_DECODER_PTS,
                                sourceWidthPx = gray.width,
                                sourceHeightPx = gray.height,
                                analysisWidthPx = gray.width,
                                analysisHeightPx = gray.height,
                                sourceToAnalysisScaleX = 1.0,
                                sourceToAnalysisScaleY = 1.0,
                                qualityLevel = ObservationQualityLevel.DEGRADED,
                                blurScore = 0.0,
                                qualityFlags = listOf("P26_STAGE_AUDIT_EXACT_CODEC_PTS"),
                            )
                            session.accept(TrackingFrameInput(observation, gray))
                            accepted += 1
                        }
                        outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
                idle = if (progressed) 0 else idle + 1
                check(idle < MAXIMUM_IDLE_ITERATIONS) { "stage-audit decoder made no progress" }
            }
            val tracked = session.finish()
            val radii = tracked.featureObservations.associate { it.featureObservationId to it.localizationIntervalRadiusPx }
            val links = tracked.links.map { link ->
                P23FeatureLink(
                    link.fromPresentationTimeUs,
                    link.toPresentationTimeUs,
                    link.fromXPx,
                    link.fromYPx,
                    link.toXPx,
                    link.toYPx,
                    radii[link.toFeatureObservationId] ?: 4.0,
                    link.trackletId,
                )
            }
            // The installed P26 production assembler remains the authority for
            // selection.  The test-local mirror exposes intermediate values and
            // must exactly reproduce that public result before any audit JSON is
            // written; no modified production code or evaluator annotation runs.
            val reconstructed = P23DominantMotionAssembler().reconstruct(links)
            val stages = P26StageAuditMirror.reconstruct(links)
            val equivalence = requireProductionEquivalence(stages, reconstructed)
            check(stages.selectedTrackId == reconstructed.track?.trackId) {
                "test-local stage mirror diverged from installed P26 final selection"
            }
            val linkBuckets = links.groupingBy { it.toPresentationTimeUs / BUCKET_US }.eachCount().toSortedMap()
            val exactLinkCounts = links.groupingBy { it.toPresentationTimeUs }.eachCount().toSortedMap()
            return JSONObject()
                .put("schema_version", "p27_feature_attribution_audit_1.0.0")
                .put("raw_video_sha256", EXPECTED_VIDEO_SHA256)
                .put("decoded_frame_count", accepted)
                .put("feature_observation_count", tracked.featureObservations.size)
                .put("feature_link_count", links.size)
                .put("feature_observations", JSONArray().apply {
                    // Admission evidence is intentionally serialized separately from
                    // links.  A feature may be admitted yet fail the next patch-track
                    // update; collapsing the two would make first-stage attribution
                    // impossible.  This remains evaluator-only output.
                    tracked.featureObservations.forEach { observation ->
                        put(JSONObject()
                            .put("feature_observation_id", observation.featureObservationId)
                            .put("tracklet_id", observation.trackletId)
                            .put("presentation_time_us", observation.presentationTimeUs)
                            .put("x_px", observation.xPx)
                            .put("y_px", observation.yPx)
                            .put("localization_radius_px", observation.localizationIntervalRadiusPx)
                            .put("trackability_score", observation.trackabilityScore)
                            .put("patch_residual", observation.patchResidual ?: JSONObject.NULL)
                            .put("reverse_error_px", observation.reverseErrorPx ?: JSONObject.NULL)
                            .put("quality_flags", JSONArray(observation.qualityFlags)))
                    }
                })
                .put("feature_links_by_native_pts_bucket", JSONObject().apply {
                    linkBuckets.forEach { (bucket, count) -> put((bucket * BUCKET_US).toString(), count) }
                })
                .put("feature_links_by_exact_native_pts", JSONObject().apply {
                    exactLinkCounts.forEach { (timeUs, count) -> put(timeUs.toString(), count) }
                })
                .put("feature_links", JSONArray().apply {
                    // Coordinates are test-only derived observations from the same production
                    // tracker.  They make annotation-afterward attrition scoring possible;
                    // evaluator annotations never enter this decoding, tracking, or assembly.
                    links.forEach { link ->
                        put(JSONObject()
                            .put("tracklet_id", link.trackletId)
                            .put("from_presentation_time_us", link.fromPresentationTimeUs)
                            .put("to_presentation_time_us", link.toPresentationTimeUs)
                            .put("from_x_px", link.fromXPx)
                            .put("from_y_px", link.fromYPx)
                            .put("to_x_px", link.toXPx)
                            .put("to_y_px", link.toYPx)
                            .put("localization_radius_px", link.localizationRadiusPx))
                    }
                })
                .put("residual_regions_before_association", JSONArray().apply {
                    stages.residualRegions.forEach { region ->
                        put(JSONObject()
                            .put("presentation_time_us", region.presentationTimeUs)
                            .put("center_x_px", region.centerXPx)
                            .put("center_y_px", region.centerYPx)
                            .put("radius_px", region.radiusPx)
                            .put("supporting_feature_count", region.supportingFeatureCount))
                    }
                })
                .put("assembled_tracks_before_eligibility", JSONArray().apply {
                    stages.assembledTracks.forEach { track -> put(trackJson(track)) }
                })
                .put("selected_track_id", reconstructed.track?.trackId ?: JSONObject.NULL)
                .put("eligible_candidates", JSONArray().apply {
                    stages.eligible.forEach { candidate ->
                        put(trackJson(candidate.track)
                            .put("selection_score", selectionScore(candidate.track))
                            .put("displacement_px", candidate.displacementPx))
                    }
                })
                .put("production_mirror_equivalence", equivalence)
                .put("assembly_diagnostics", JSONArray(reconstructed.diagnostics))
                .put("boundary", "Stage diagnostics only; no evaluator annotation, body identity, or physical inference is used.")
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun trackJson(track: P23DominantMotionTrack): JSONObject = JSONObject()
        .put("track_id", track.trackId)
        .put("sample_count", track.samples.size)
        .put("start_pts_us", track.samples.minOfOrNull { it.presentationTimeUs } ?: JSONObject.NULL)
        .put("end_pts_us", track.samples.maxOfOrNull { it.presentationTimeUs } ?: JSONObject.NULL)
        .put("diagnostics", JSONArray(track.diagnostics))
        .put("samples", JSONArray().apply {
            track.samples.forEach { sample ->
                put(JSONObject()
                    .put("presentation_time_us", sample.presentationTimeUs)
                    .put("center_x_px", sample.centerXPx)
                    .put("center_y_px", sample.centerYPx)
                    .put("localization_radius_px", sample.localizationRadiusPx)
                    .put("supporting_feature_count", sample.supportingFeatureCount))
            }
        })

    private fun selectionScore(track: P23DominantMotionTrack): Double {
        val displacement = track.samples.zipWithNext().sumOf { (first, second) ->
            hypot(second.centerXPx - first.centerXPx, second.centerYPx - first.centerYPx)
        }
        return track.samples.sumOf { it.supportingFeatureCount.toDouble() } * maxOf(1.0, displacement)
    }

    /** Rejects the audit rather than serializing mirror-only stage data. */
    private fun requireProductionEquivalence(
        mirror: P26StageAuditMirror.Result,
        production: P23DominantMotionResult,
    ): JSONObject {
        val productionCandidates = production.anonymousCandidates
        check(mirror.eligible.size == productionCandidates.size) {
            "test-local stage mirror candidate count diverged from installed P26 production"
        }
        val compared = JSONArray()
        mirror.eligible.zip(productionCandidates).forEachIndexed { index, (expected, actual) ->
            check(expected.track.trackId == actual.track.trackId) {
                "candidate $index id diverged between mirror and production"
            }
            check(expected.track.diagnostics == actual.track.diagnostics) {
                "candidate ${expected.track.trackId} diagnostics diverged"
            }
            check(expected.track.samples.size == actual.track.samples.size) {
                "candidate ${expected.track.trackId} sample count diverged"
            }
            expected.track.samples.zip(actual.track.samples).forEachIndexed { sampleIndex, (left, right) ->
                check(left.presentationTimeUs == right.presentationTimeUs &&
                    left.supportingFeatureCount == right.supportingFeatureCount &&
                    same(left.centerXPx, right.centerXPx) &&
                    same(left.centerYPx, right.centerYPx) &&
                    same(left.localizationRadiusPx, right.localizationRadiusPx)
                ) { "candidate ${expected.track.trackId} sample $sampleIndex diverged" }
            }
            check(same(expected.displacementPx, actual.displacementPx) &&
                same(expected.velocityX.velocityPxPerSecond, actual.velocityX.velocityPxPerSecond) &&
                same(expected.velocityX.lower, actual.velocityX.lower) &&
                same(expected.velocityX.upper, actual.velocityX.upper) &&
                same(expected.velocityY.velocityPxPerSecond, actual.velocityY.velocityPxPerSecond) &&
                same(expected.velocityY.lower, actual.velocityY.lower) &&
                same(expected.velocityY.upper, actual.velocityY.upper)
            ) { "candidate ${expected.track.trackId} fitted numerical fields diverged" }
            val mirrorScore = selectionScore(expected.track)
            val productionScore = selectionScore(actual.track)
            check(same(mirrorScore, productionScore)) {
                "candidate ${expected.track.trackId} ranking score diverged"
            }
            compared.put(JSONObject()
                .put("track_id", actual.track.trackId)
                .put("sample_count", actual.track.samples.size)
                .put("production_selection_score", productionScore)
                .put("mirror_selection_score", mirrorScore)
                .put("fitted_fields_equal", true))
        }
        val productionRanking = productionCandidates
            .map { it.track.trackId to selectionScore(it.track) }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
        val mirrorRanking = mirror.eligible
            .map { it.track.trackId to selectionScore(it.track) }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
        check(productionRanking == mirrorRanking) {
            "test-local stage mirror ranking diverged from production candidates"
        }
        return JSONObject()
            .put("passed", true)
            .put("candidate_count", productionCandidates.size)
            .put("candidate_order_equal", true)
            .put("samples_fits_displacements_equal", true)
            .put("selection_scores_equal", true)
            .put("ranking_equal", true)
            .put("selected_winner_equal", true)
            .put("candidate_comparisons", compared)
    }

    private fun same(left: Double, right: Double): Boolean = left == right || kotlin.math.abs(left - right) <= 1e-9

    private fun configuration() = Gate3AnalysisConfiguration(
        maximumAnalysisWidthPx = 320,
        maximumAnalysisHeightPx = 180,
        maximumFeatureCount = 64,
        pyramidLevels = 3,
        patchRadiusPx = 3,
        searchRadiusPerLevelPx = 4,
        minimumTrackLength = 3,
        maximumOcclusionFrames = 4,
        maximumGlobalHypotheses = 1,
        deterministicSeed = 7_202_610_23L,
    )

    private fun Image.copyLuma(): GrayFrame {
        check(format == ImageFormat.YUV_420_888)
        val crop = cropRect
        val plane = planes.first()
        val buffer = plane.buffer.duplicate()
        val out = ByteArray(crop.width() * crop.height())
        for (y in 0 until crop.height()) for (x in 0 until crop.width()) {
            out[y * crop.width() + x] = buffer.get((crop.top + y) * plane.rowStride + (crop.left + x) * plane.pixelStride)
        }
        return GrayFrame(crop.width(), crop.height(), out)
    }

    private companion object {
        const val SESSION_ID = "0edab460-f594-4bf1-aff2-94c655844ed8"
        const val EXPECTED_VIDEO_SHA256 = "620EC7E3D392E09ABF731D637FE0936051AB894AE338423D1B42019279CB5BFD"
        const val AUDIT_FILE_NAME = "p26_stage_audit.json"
        const val BUCKET_US = 200_000L
        const val MAXIMUM_FRAMES = 360
        const val DEQUEUE_TIMEOUT_US = 10_000L
        const val MAXIMUM_IDLE_ITERATIONS = 1_000
    }
}

/**
 * Test-only, byte-for-byte algorithmic mirror of P26's residual-region and
 * association stages. It exposes intermediate observations that the shipped
 * P26 API intentionally does not serialize. [P23DominantMotionAssembler] is
 * run independently above and its public candidates/selection must match this
 * mirror before evidence is emitted.
 */
private object P26StageAuditMirror {
    data class ResidualRegion(
        val presentationTimeUs: Long,
        val centerXPx: Double,
        val centerYPx: Double,
        val radiusPx: Double,
        val supportingFeatureCount: Int,
    )

    data class Result(
        val residualRegions: List<ResidualRegion>,
        val assembledTracks: List<P23DominantMotionTrack>,
        val eligible: List<P23AnonymousMotionCandidate>,
        val selectedTrackId: String?,
    )

    private const val MINIMUM_FEATURES_PER_REGION = 3
    private const val MINIMUM_SAMPLES = 4
    private const val MAXIMUM_GAP_US = 180_000L
    private const val CLUSTER_RADIUS_PX = 24.0

    fun reconstruct(links: List<P23FeatureLink>): Result {
        val regions = links.groupBy { it.fromPresentationTimeUs to it.toPresentationTimeUs }
            .toSortedMap(compareBy<Pair<Long, Long>> { it.first }.thenBy { it.second })
            .flatMap { (times, grouped) -> residualRegions(times.second, grouped) }
        val tracks = assemble(regions)
        val publicTracks = tracks.map { it.toPublic() }
        val eligible = publicTracks.filter { track ->
            "P23_REGION_ASSOCIATION_NEAR_TIE" !in track.diagnostics &&
                track.samples.size >= MINIMUM_SAMPLES &&
                track.samples.last().presentationTimeUs - track.samples.first().presentationTimeUs >= 80_000L &&
                displacement(track.samples) >= max(8.0, track.samples.map { it.localizationRadiusPx }.average() * 2.0)
        }.sortedWith(compareByDescending<P23DominantMotionTrack> { score(it) }.thenBy { it.trackId })
            .mapNotNull { track ->
                val x = fit(track.samples, true) ?: return@mapNotNull null
                val y = fit(track.samples, false) ?: return@mapNotNull null
                P23AnonymousMotionCandidate(track, x, y, displacement(track.samples))
            }
        val selected = eligible.firstOrNull()
        val runnerUp = eligible.getOrNull(1)
        val selectedTrackId = if (selected != null &&
            (runnerUp == null || score(runnerUp.track) < score(selected.track) * 0.75)
        ) selected.track.trackId else null
        return Result(
            residualRegions = regions.map { ResidualRegion(it.timeUs, it.centerX, it.centerY, it.radiusPx, it.links.size) },
            assembledTracks = publicTracks,
            eligible = eligible,
            selectedTrackId = selectedTrackId,
        )
    }

    private fun residualRegions(timeUs: Long, links: List<P23FeatureLink>): List<Region> {
        if (links.size < MINIMUM_FEATURES_PER_REGION * 2) return emptyList()
        val model = robustAffine(links) ?: return emptyList()
        val residuals = links.map { link ->
            val predictedX = model.x[0] + model.x[1] * link.fromXPx + model.x[2] * link.fromYPx
            val predictedY = model.y[0] + model.y[1] * link.fromXPx + model.y[2] * link.fromYPx
            LinkResidual(link, (link.toXPx - link.fromXPx) - predictedX, (link.toYPx - link.fromYPx) - predictedY)
        }
        val median = median(residuals.map { it.residualPx })
        val outliers = residuals.filter { it.residualPx > max(2.5, median * 3.0) }
        if (outliers.size < MINIMUM_FEATURES_PER_REGION) return emptyList()
        val visited = BooleanArray(outliers.size)
        val regions = mutableListOf<Region>()
        outliers.indices.forEach { start ->
            if (visited[start]) return@forEach
            val component = mutableListOf<LinkResidual>()
            val queue = ArrayDeque<Int>()
            queue.addLast(start)
            visited[start] = true
            while (queue.isNotEmpty()) {
                val index = queue.removeFirst()
                val current = outliers[index]
                component += current
                outliers.indices.forEach { other ->
                    if (!visited[other] && hypot(current.link.toXPx - outliers[other].link.toXPx, current.link.toYPx - outliers[other].link.toYPx) <= CLUSTER_RADIUS_PX) {
                        visited[other] = true
                        queue.addLast(other)
                    }
                }
            }
            if (component.size >= MINIMUM_FEATURES_PER_REGION) regions += Region(timeUs, component)
        }
        return regions
    }

    private fun assemble(regions: List<Region>): List<MutableTrack> {
        val tracks = mutableListOf<MutableTrack>()
        var nextId = 0
        regions.groupBy { it.timeUs }.toSortedMap().forEach { (timeUs, frameRegions) ->
            val open = tracks.filter { it.samples.isNotEmpty() && timeUs - it.samples.last().presentationTimeUs <= MAXIMUM_GAP_US }
            data class Proposal(val track: MutableTrack, val regionIndex: Int, val residual: Double)
            val proposals = open.flatMap { track ->
                frameRegions.mapIndexedNotNull { index, region ->
                    val predicted = predict(track, timeUs)
                    val gate = max(CLUSTER_RADIUS_PX, track.samples.last().localizationRadiusPx + region.radiusPx + 8.0)
                    val distance = hypot(region.centerX - predicted.first, region.centerY - predicted.second)
                    Proposal(track, index, distance).takeIf { distance <= gate }
                }
            }.sortedWith(compareBy<Proposal> { it.residual }.thenBy { it.track.id }.thenBy { it.regionIndex })
            val assignedTracks = mutableSetOf<String>()
            val assignedRegions = mutableSetOf<Int>()
            proposals.forEach { proposal ->
                if (proposal.track.id in assignedTracks || proposal.regionIndex in assignedRegions) return@forEach
                val closeForTrack = proposals.filter { it.track == proposal.track && it.regionIndex !in assignedRegions }
                val closeForRegion = proposals.filter { it.regionIndex == proposal.regionIndex && it.track.id !in assignedTracks }
                if ((closeForTrack.getOrNull(1)?.residual ?: Double.POSITIVE_INFINITY) <= proposal.residual * 1.15 ||
                    (closeForRegion.getOrNull(1)?.residual ?: Double.POSITIVE_INFINITY) <= proposal.residual * 1.15
                ) proposal.track.ambiguous = true
                assignedTracks += proposal.track.id
                assignedRegions += proposal.regionIndex
                append(proposal.track, timeUs, frameRegions[proposal.regionIndex])
            }
            frameRegions.indices.filter { it !in assignedRegions }.forEach { index ->
                MutableTrack("p23_region_${nextId++}").also { track ->
                    append(track, timeUs, frameRegions[index])
                    tracks += track
                }
            }
        }
        return tracks
    }

    private fun predict(track: MutableTrack, timeUs: Long): Pair<Double, Double> {
        val last = track.samples.last()
        val previous = track.samples.dropLast(1).lastOrNull()
        if (previous == null) {
            val seconds = (timeUs - last.presentationTimeUs) / 1_000_000.0
            return if (seconds > 0.0 && track.lastObservedVelocityXPxPerSecond != null && track.lastObservedVelocityYPxPerSecond != null) {
                (last.centerXPx + requireNotNull(track.lastObservedVelocityXPxPerSecond) * seconds) to
                    (last.centerYPx + requireNotNull(track.lastObservedVelocityYPxPerSecond) * seconds)
            } else last.centerXPx to last.centerYPx
        }
        val dt = (last.presentationTimeUs - previous.presentationTimeUs) / 1_000_000.0
        val future = (timeUs - last.presentationTimeUs) / 1_000_000.0
        if (dt <= 0.0 || future < 0.0) return last.centerXPx to last.centerYPx
        return (last.centerXPx + (last.centerXPx - previous.centerXPx) / dt * future) to
            (last.centerYPx + (last.centerYPx - previous.centerYPx) / dt * future)
    }

    private fun append(track: MutableTrack, timeUs: Long, region: Region) {
        track.samples += P23MotionSample(timeUs, region.centerX, region.centerY, region.radiusPx, region.links.size)
        val dt = (region.timeUs - region.fromTimeUs) / 1_000_000.0
        if (dt > 0.0) {
            track.lastObservedVelocityXPxPerSecond = region.meanRawDeltaX / dt
            track.lastObservedVelocityYPxPerSecond = region.meanRawDeltaY / dt
        }
    }

    private fun robustAffine(links: List<P23FeatureLink>): Affine? {
        val sampleCount = min(18, links.size)
        val candidates = (0 until sampleCount).map { index -> links[(index * links.size) / sampleCount] }.distinct()
        if (candidates.size < 3) return affine(links)
        var bestModel: Affine? = null
        var bestInliers: List<P23FeatureLink> = emptyList()
        var bestError = Double.POSITIVE_INFINITY
        for (first in 0 until candidates.size - 2) for (second in first + 1 until candidates.size - 1) for (third in second + 1 until candidates.size) {
            val model = affine(listOf(candidates[first], candidates[second], candidates[third])) ?: continue
            val inliers = links.filter { residual(it, model) <= 2.0 }
            val error = inliers.sumOf { residual(it, model) }
            if (inliers.size > bestInliers.size || (inliers.size == bestInliers.size && error < bestError)) {
                bestModel = model; bestInliers = inliers; bestError = error
            }
        }
        val consensus = bestInliers.takeIf { it.size >= MINIMUM_FEATURES_PER_REGION * 2 } ?: return bestModel
        return affine(consensus) ?: bestModel
    }

    private fun affine(links: List<P23FeatureLink>): Affine? {
        if (links.size < 3) return null
        val normal = Array(3) { DoubleArray(3) }
        val xRhs = DoubleArray(3)
        val yRhs = DoubleArray(3)
        links.forEach { link ->
            val row = doubleArrayOf(1.0, link.fromXPx, link.fromYPx)
            val dx = link.toXPx - link.fromXPx
            val dy = link.toYPx - link.fromYPx
            for (i in 0..2) for (j in 0..2) normal[i][j] += row[i] * row[j]
            for (i in 0..2) { xRhs[i] += row[i] * dx; yRhs[i] += row[i] * dy }
        }
        return Affine(solve(normal, xRhs) ?: return null, solve(normal, yRhs) ?: return null)
    }

    private fun solve(source: Array<DoubleArray>, rhsSource: DoubleArray): DoubleArray? {
        val matrix = Array(3) { row -> DoubleArray(4) { column -> if (column < 3) source[row][column] else rhsSource[row] } }
        for (column in 0..2) {
            val pivot = (column..2).maxByOrNull { row -> kotlin.math.abs(matrix[row][column]) } ?: return null
            if (kotlin.math.abs(matrix[pivot][column]) <= 1e-9) return null
            val swap = matrix[column]; matrix[column] = matrix[pivot]; matrix[pivot] = swap
            val divisor = matrix[column][column]
            for (index in column..3) matrix[column][index] /= divisor
            for (row in 0..2) if (row != column) {
                val factor = matrix[row][column]
                for (index in column..3) matrix[row][index] -= factor * matrix[column][index]
            }
        }
        return DoubleArray(3) { matrix[it][3] }
    }

    private fun residual(link: P23FeatureLink, model: Affine): Double {
        val predictedX = model.x[0] + model.x[1] * link.fromXPx + model.x[2] * link.fromYPx
        val predictedY = model.y[0] + model.y[1] * link.fromXPx + model.y[2] * link.fromYPx
        return hypot((link.toXPx - link.fromXPx) - predictedX, (link.toYPx - link.fromYPx) - predictedY)
    }

    private fun fit(samples: List<P23MotionSample>, xAxis: Boolean): P23AxisFit? {
        val origin = samples.minOf { it.presentationTimeUs }
        val times = samples.map { (it.presentationTimeUs - origin) / 1_000_000.0 }
        val values = samples.map { if (xAxis) it.centerXPx else it.centerYPx }
        val weights = samples.map { 1.0 / max(1.0, it.localizationRadiusPx * it.localizationRadiusPx) }
        val weightSum = weights.sum()
        val meanTime = times.indices.sumOf { weights[it] * times[it] } / weightSum
        val meanValue = values.indices.sumOf { weights[it] * values[it] } / weightSum
        val denominator = times.indices.sumOf { weights[it] * (times[it] - meanTime) * (times[it] - meanTime) }
        if (denominator <= 1e-12) return null
        val slope = times.indices.sumOf { weights[it] * (times[it] - meanTime) * (values[it] - meanValue) } / denominator
        val intercept = meanValue - slope * meanTime
        val variance = times.indices.sumOf { weights[it] * (values[it] - intercept - slope * times[it]) * (values[it] - intercept - slope * times[it]) } / max(1.0, samples.size - 2.0)
        val sigma = sqrt(max(1e-12, variance / denominator))
        return P23AxisFit(slope, slope - 1.96 * sigma, slope + 1.96 * sigma)
    }

    private fun displacement(samples: List<P23MotionSample>): Double = samples.zipWithNext().sumOf { (a, b) -> hypot(b.centerXPx - a.centerXPx, b.centerYPx - a.centerYPx) }
    private fun score(track: P23DominantMotionTrack): Double = track.samples.sumOf { it.supportingFeatureCount.toDouble() } * max(1.0, displacement(track.samples))
    private fun median(values: List<Double>): Double = values.sorted().let { it[it.size / 2] }

    private data class MutableTrack(
        val id: String,
        val samples: MutableList<P23MotionSample> = mutableListOf(),
        var ambiguous: Boolean = false,
        var lastObservedVelocityXPxPerSecond: Double? = null,
        var lastObservedVelocityYPxPerSecond: Double? = null,
    ) {
        fun toPublic(): P23DominantMotionTrack = P23DominantMotionTrack(
            id,
            samples.toList(),
            buildList {
                add("P23_FEATURE_FLOW_RESIDUAL_REGION")
                add("P26_PTS_PREDICTED_ONE_TO_ONE_REGION_ASSOCIATION")
                if (ambiguous) add("P23_REGION_ASSOCIATION_NEAR_TIE")
            },
        )
    }
    private data class LinkResidual(val link: P23FeatureLink, val residualX: Double, val residualY: Double) {
        val residualPx: Double get() = hypot(residualX, residualY)
    }
    private data class Affine(val x: DoubleArray, val y: DoubleArray)
    private data class Region(val timeUs: Long, val links: List<LinkResidual>) {
        val fromTimeUs: Long get() = links.first().link.fromPresentationTimeUs
        val centerX: Double get() = links.map { it.link.toXPx }.average()
        val centerY: Double get() = links.map { it.link.toYPx }.average()
        val meanRawDeltaX: Double get() = links.map { it.link.toXPx - it.link.fromXPx }.average()
        val meanRawDeltaY: Double get() = links.map { it.link.toYPx - it.link.fromYPx }.average()
        val radiusPx: Double get() {
            val extent = links.maxOf { hypot(it.link.toXPx - centerX, it.link.toYPx - centerY) }
            return max(2.0, extent / sqrt(links.size.toDouble()) + links.map { it.link.localizationRadiusPx }.average())
        }
    }
}
