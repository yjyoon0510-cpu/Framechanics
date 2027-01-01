package org.framechanics.app.p6

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P7IdentifiableMeasurementEngineTest {
    private val engine = P7IdentifiableMeasurementEngine()

    @Test
    fun `variable PTS oracle recovers image velocities restitution and auxiliary feature ratio`() {
        val result = analyze(P7SyntheticAudiovisualOracle.isolatedTwoBody())

        assertClose(10.0, value(result, "body_a_pre_velocity_x"), 1e-8)
        assertClose(4.0, value(result, "body_a_post_velocity_x"), 1e-8)
        assertClose(-2.0, value(result, "body_b_pre_velocity_x"), 1e-8)
        assertClose(10.0, value(result, "body_b_post_velocity_x"), 1e-8)
        assertClose(0.5, value(result, "coefficient_of_restitution_body_a_body_b"), 1e-8)
        assertClose(P7SyntheticAudiovisualOracle.MASS_RATIO_A_OVER_B, value(result, "opposing_feature_velocity_change_ratio_body_a_over_body_b"), 1e-8)
        assertNull(measurement(result, "relative_mass_ratio_body_a_over_body_b"))
        assertEquals(1, result.hypotheses.size)
        assertTrue(result.hypotheses.single().participantTrackIds == listOf("body_a", "body_b"))
    }

    @Test
    fun `common timestamp shift preserves inferred physical conclusions`() {
        val shifted = 7_000_000L
        val baseline = analyze(P7SyntheticAudiovisualOracle.isolatedTwoBody())
        val translated = analyze(
            P7SyntheticAudiovisualOracle.isolatedTwoBody(timestampOffsetUs = shifted),
            P7SyntheticAudiovisualOracle.candidate(timestampOffsetUs = shifted),
        )

        assertClose(value(baseline, "coefficient_of_restitution_body_a_body_b"), value(translated, "coefficient_of_restitution_body_a_body_b"), 1e-10)
        assertClose(value(baseline, "opposing_feature_velocity_change_ratio_body_a_over_body_b"), value(translated, "opposing_feature_velocity_change_ratio_body_a_over_body_b"), 1e-10)
    }

    @Test
    fun `declared audio video offset shifts event fit while retaining the conservative interval`() {
        val audioTimeShiftUs = 120_000L
        val result = analyze(
            P7SyntheticAudiovisualOracle.isolatedTwoBody(),
            P7SyntheticAudiovisualOracle.candidate(timestampOffsetUs = audioTimeShiftUs).copy(
                videoTimeOffsetLowerUs = -140_000L,
                videoTimeOffsetUpperUs = -100_000L,
            ),
        )

        assertClose(10.0, value(result, "body_a_pre_velocity_x"), 1e-8)
        val interval = requireNotNull(measurement(result, "interaction_time_interval"))
        assertTrue(requireNotNull(interval.lower) <= 1.0)
        assertTrue(requireNotNull(interval.upper) >= 1.0)
    }

    @Test
    fun `uniform spatial scale scales pixels but preserves scale cancelling quantities`() {
        val baseline = analyze(P7SyntheticAudiovisualOracle.isolatedTwoBody())
        val scaled = analyze(P7SyntheticAudiovisualOracle.isolatedTwoBody(spatialScale = 3.0))

        assertClose(value(baseline, "body_a_pre_velocity_x") * 3.0, value(scaled, "body_a_pre_velocity_x"), 1e-8)
        assertClose(value(baseline, "coefficient_of_restitution_body_a_body_b"), value(scaled, "coefficient_of_restitution_body_a_body_b"), 1e-10)
        assertClose(value(baseline, "opposing_feature_velocity_change_ratio_body_a_over_body_b"), value(scaled, "opposing_feature_velocity_change_ratio_body_a_over_body_b"), 1e-10)
    }

    @Test
    fun `known common camera translation is compensated from individual image velocities`() {
        val translated = analyze(
            P7SyntheticAudiovisualOracle.isolatedTwoBody(cameraVelocityX = 30.0),
            camera = P7CameraTranslation(30.0, 0.0, 0.0, "oracle_camera"),
        )

        assertClose(10.0, value(translated, "body_a_pre_velocity_x"), 1e-8)
        assertClose(0.5, value(translated, "coefficient_of_restitution_body_a_body_b"), 1e-8)
    }

    @Test
    fun `missing audio degrades to visual observations without suppressing them`() {
        val result = engine.analyze(
            input(P7SyntheticAudiovisualOracle.isolatedTwoBody(), acoustic = false).copy(
                acousticCandidates = emptyList(),
            ),
        )

        assertNotNull(measurement(result, "body_a_pre_velocity_x")?.value)
        assertEquals("INSUFFICIENT_DATA", measurement(result, "audio_event_time")?.status)
        assertTrue("NO_AUDIO_CANDIDATE_VISUAL_ONLY_PATH_USED" in result.diagnostics)
    }

    @Test
    fun `incompatible velocity changes withhold relative mass ratio`() {
        val observations = P7SyntheticAudiovisualOracle.isolatedTwoBody().map { point ->
            if (point.trackId == "body_b" && point.presentationTimeUs > P7SyntheticAudiovisualOracle.EVENT_US) point.copy(xPx = 10.0 - 5.0 * ((point.presentationTimeUs - P7SyntheticAudiovisualOracle.EVENT_US) / 1_000_000.0)) else point
        }
        val result = analyze(observations)

        assertNull(measurement(result, "relative_mass_ratio_body_a_over_body_b"))
        assertTrue(result.hypotheses.single().diagnostics.contains("RELATIVE_MASS_RATIO_WITHHELD_COMMON_IMPULSE_INCOMPATIBLE"))
    }

    @Test
    fun `ambiguous third trajectory retains alternatives and id permutation does not choose a winner`() {
        val third = P7SyntheticAudiovisualOracle.isolatedTwoBody("body_c", "body_d").filter { it.trackId == "body_c" }
        val result = analyze(P7SyntheticAudiovisualOracle.isolatedTwoBody() + third)

        assertTrue(result.hypotheses.size >= 2)
        assertTrue(result.hypotheses.all { it.alternativesRetained == result.hypotheses.size })
        assertTrue(result.hypotheses.any { it.participantTrackIds.contains("body_c") })
    }

    @Test
    fun `input observation ordering cannot choose a scientific alternative`() {
        val observations = P7SyntheticAudiovisualOracle.isolatedTwoBody() +
            P7SyntheticAudiovisualOracle.isolatedTwoBody("body_c", "body_d").filter { it.trackId == "body_c" }
        val forward = analyze(observations)
        val reverse = analyze(observations.reversed())

        assertEquals(
            forward.hypotheses.map { it.hypothesisId to it.participantTrackIds },
            reverse.hypotheses.map { it.hypothesisId to it.participantTrackIds },
        )
    }

    @Test
    fun `feature tracklets retain image velocity but cannot fabricate a two body mechanics claim`() {
        val result = analyze(P7SyntheticAudiovisualOracle.isolatedTwoBody().map { it.copy(evidenceKind = P7TrackEvidenceKind.FEATURE_TRACKLET) })

        assertNotNull(measurement(result, "body_a_pre_velocity_x")?.value)
        assertTrue(result.hypotheses.isNotEmpty())
        assertTrue(result.hypotheses.all { it.sourceStatus == "FEATURE_TRACKLET_MOTION_COINCIDENCE_NOT_OBJECT_OR_CONTACT" })
        assertTrue(result.hypotheses.all { "FEATURE_TRACKLET_NOT_PROMOTED_TO_ANONYMOUS_BODY" in it.diagnostics })
        assertNull(measurement(result, "coefficient_of_restitution_body_a_body_b"))
    }

    @Test
    fun `insufficient visible pre post samples fail closed under occlusion`() {
        val obscured = P7SyntheticAudiovisualOracle.isolatedTwoBody().map { observation ->
            if (observation.presentationTimeUs == 790_000L || observation.presentationTimeUs == 1_215_000L) observation.copy(visible = false) else observation
        }
        val result = analyze(obscured)

        assertTrue(result.hypotheses.isEmpty())
        assertEquals("INSUFFICIENT_DATA", measurement(result, "image_plane_velocity")?.status)
    }

    private fun analyze(observations: List<P7TrackObservation>, candidate: P7TemporalCandidate = P7SyntheticAudiovisualOracle.candidate(), camera: P7CameraTranslation? = null) =
        engine.analyze(input(observations, candidate = candidate, camera = camera))

    private fun input(observations: List<P7TrackObservation>, candidate: P7TemporalCandidate = P7SyntheticAudiovisualOracle.candidate(), acoustic: Boolean = true, camera: P7CameraTranslation? = null) =
        P7AnalysisInput(
            provenance = P6MediaProvenance.IMPORTED_MEDIA,
            acousticQuality = P6AcousticQuality(8_000, 1, 16_000, 0, 0.0, 0.001, emptyList()),
            acousticCandidates = if (acoustic) listOf(P6AcousticTransient("audio_event", P7SyntheticAudiovisualOracle.EVENT_US, 980_000L, 1_020_000L, 0.8, 25.0, 0.6, 0.4, 0.2, false, 900.0, emptyList())) else emptyList(),
            temporalCandidates = listOf(candidate),
            observations = observations,
            cameraTranslation = camera,
            maximumTimingUncertaintyUs = 20_000L,
        )

    private fun measurement(result: P6AnalysisResult, name: String) = result.measurements.firstOrNull { it.name == name }
    private fun value(result: P6AnalysisResult, name: String): Double = requireNotNull(measurement(result, name)?.value)
    private fun assertClose(expected: Double, actual: Double, tolerance: Double) = assertEquals(expected, actual, tolerance)
}
