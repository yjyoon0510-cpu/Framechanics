package org.framechanics.app.p6

import org.framechanics.app.p23.P23AnonymousMotionCandidate
import org.framechanics.app.p23.P23AxisFit
import org.framechanics.app.p23.P23DominantMotionTrack
import org.framechanics.app.p23.P23MotionSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P6ProductPresentationTest {
    @Test fun `ordered two body result leads with comparison velocities and assumptions`() {
        val measurements = listOf(
            P6Measurement("relative_mass_ratio_left_0_over_right_0", 2.01, "dimensionless", 1.7, 2.4, "MODEL_DEPENDENT", "conditional", listOf("left_0", "right_0")),
            P6Measurement("left_0_pre_velocity_x", 75.0, "px/s", null, null, "MODEL_DEPENDENT", "fit", emptyList()),
            P6Measurement("left_0_post_velocity_x", 15.0, "px/s", null, null, "MODEL_DEPENDENT", "fit", emptyList()),
            P6Measurement("right_0_pre_velocity_x", -45.0, "px/s", null, null, "MODEL_DEPENDENT", "fit", emptyList()),
            P6Measurement("right_0_post_velocity_x", 75.0, "px/s", null, null, "MODEL_DEPENDENT", "fit", emptyList()),
        )
        val presentation = P6ProductPresentation.from(richResult().copy(measurements = measurements,
            diagnostics = richResult().diagnostics + "P12_RATIO_ORDER_INITIAL_LEFT_OVER_INITIAL_RIGHT"), true)
        val firstLine = presentation.detail.lineSequence().first()
        assertTrue(firstLine.startsWith("The initially left object appears heavier."))
        assertTrue(firstLine.contains("Initially left / initially right mass ratio: 2.010 [1.700, 2.400]"))
        assertTrue(firstLine.contains("left: +75.0 before, +15.0 after px/s"))
        assertTrue(firstLine.contains("right: -45.0 before, +75.0 after px/s"))
        assertTrue(firstLine.contains("common image scale"))
        val equal = P6ProductPresentation.from(richResult().copy(diagnostics = richResult().diagnostics + "P12_RATIO_ORDER_INITIAL_LEFT_OVER_INITIAL_RIGHT", measurements = measurements.map {
            if (it.name.startsWith("relative_mass_ratio_")) it.copy(value = 1.01, lower = 0.8, upper = 1.2) else it
        }), true)
        assertTrue(equal.detail.startsWith("The evidence does not distinguish which object is heavier."))
    }

    @Test
    fun `results screen keeps in progress separate from no selected analysis`() {
        assertEquals("Analysis in progress", P6ProductPresentation.resultsScreenText(null, analysisRunning = true))
        assertTrue(P6ProductPresentation.resultsScreenText(null, analysisRunning = false).contains("No completed local analysis"))
    }

    @Test
    fun `results screen restores the selected qualified presentation when idle`() {
        val presentation = P6ProductPresentation("Anonymous image-region motion (observed)", "Physical accuracy status: UNVALIDATED.", true)

        assertEquals(
            "Anonymous image-region motion (observed). Physical accuracy status: UNVALIDATED.",
            P6ProductPresentation.resultsScreenText(presentation, analysisRunning = false),
        )
    }

    @Test
    fun `audio visual presentation exposes Tier 1 values alternatives intervals and withholdings`() {
        val presentation = P6ProductPresentation.from(richResult(), persisted = true)

        assertEquals("Audio and visual evidence", presentation.headline)
        assertTrue(presentation.detail.contains("Acoustic event 1: 1.040 s-1.064 s"))
        assertTrue(presentation.detail.contains("Source unresolved"))
        assertTrue(presentation.detail.contains("Feature tracklets feature_a changed motion"))
        assertTrue(presentation.detail.contains("Feature tracklets are not physical-body identities"))
        assertTrue(presentation.detail.contains("Feature motion before the event (feature_a): 10.0 px/s"))
        assertTrue(presentation.detail.contains("Fitted interval: 9.50-10.5 px/s"))
        assertTrue(presentation.detail.contains("metric velocity requires a known physical scene scale"))
        assertFalse(presentation.detail.lowercase().contains("collision detected"))
        assertFalse(presentation.detail.lowercase().contains("contact detected"))
    }

    @Test
    fun `acoustic only presentation remains useful and does not call the event contact`() {
        val presentation = P6ProductPresentation.from(richResult().copy(hypotheses = emptyList(), measurements = emptyList()), persisted = true)

        assertEquals("Acoustic event - visual source unresolved", presentation.headline)
        assertTrue(presentation.detail.contains("Acoustic event 1"))
        assertTrue(presentation.detail.contains("No visual source, collision, or contact was established"))
    }

    @Test
    fun `source unresolved modal observation is shown without a mass claim`() {
        val presentation = P6ProductPresentation.from(
            richResult().copy(
                acousticCandidates = emptyList(),
                hypotheses = emptyList(),
                measurements = emptyList(),
                modalObservations = listOf(P6ModalObservation("audio_mode_1", 100_000L, 500_000L, 440.0, 420.0, 460.0, 3.0, 0.4, 6, listOf("PERSISTENT_SPECTRAL_COMPONENT_SOURCE_UNRESOLVED"))),
                withheld = listOf("MODAL_MASS_NOT_IDENTIFIABLE_WITHOUT_INDEPENDENT_STIFFNESS_SOURCE_AND_SCALE"),
            ),
            persisted = true,
        )

        assertEquals("Acoustic modal observations - source unresolved", presentation.headline)
        assertTrue(presentation.detail.contains("440 Hz"))
        assertTrue(presentation.detail.contains("not a mass measurement"))
    }

    @Test
    fun `no evidence presentation is distinct from an invalid evidence refusal`() {
        val presentation = P6ProductPresentation.from(
            P6AnalysisResult(
                provenance = P6MediaProvenance.IMPORTED_MEDIA,
                acousticQuality = P6AcousticQuality(null, null, 0, 0, 0.0, null, listOf("NO_DECODABLE_AUDIO_SAMPLES")),
                acousticCandidates = emptyList(), hypotheses = emptyList(), measurements = emptyList(), trajectories = emptyList(),
                withheld = emptyList(), diagnostics = listOf("NO_ACOUSTIC_TRANSIENT_CANDIDATE_RETAINED"),
            ),
            persisted = true,
        )

        assertEquals("No usable event evidence", presentation.headline)
        assertTrue(presentation.detail.contains("original local media remains preserved"))
        assertTrue(presentation.detail.contains("Audio RMS timeline unavailable"))
        assertFalse(presentation.detail.contains("strongest bin 0."))
    }

    @Test fun `rms display labels amplitude and strongest bin without claiming a contact`() {
        val timeline = P6RmsTimeline(
            10_000L, "audio_stream_time_zero", 48_000, 1, 480L, 0L, 10_000L,
            listOf(P6RmsBin(0L, 10_000L, 0.5, 480L)),
            P6RmsBin(0L, 10_000L, 0.5, 480L), 1, false, emptyList(),
        )
        val source = richResult()
        val presentation = P6ProductPresentation.from(
            source.copy(rmsTimeline = timeline, acousticQuality = source.acousticQuality.copy(clippedFraction = 0.25)),
            persisted = true,
        )
        assertTrue(presentation.detail.contains("each bar summarizes 10 ms bins; normalized sample full scale, not dB SPL"))
        assertTrue(presentation.detail.contains("strongest bin 0.000 s-0.010 s RMS 0.5000 full scale"))
        assertTrue(presentation.detail.contains("not an onset, contact, resonance, or source identification"))
        assertTrue(presentation.detail.contains("Clipped fraction: 25.0% of frames"))
        assertTrue(presentation.detail.contains("Audio and video share container PTS, but physical source/contact offset remains unresolved"))
    }

    @Test
    fun `conditional mass presentation binds anonymous numerator and denominator identities`() {
        val presentation = P6ProductPresentation.from(
            richResult().copy(
                schemaVersion = "p12_body_mass_analysis_1.0.0",
                measurements = listOf(
                    P6Measurement(
                        "relative_mass_ratio_p12_body_0_over_p12_body_1",
                        2.0,
                        "dimensionless",
                        1.5,
                        2.5,
                        "MODEL_DEPENDENT",
                        "Conditional on the isolated common image-plane impulse model.",
                        listOf("p12_body_0", "p12_body_1"),
                    ),
                ),
            ),
            persisted = true,
        )

        assertEquals("Experimental mass relationship (conditional)", presentation.headline)
        assertTrue(presentation.detail.contains("p12_body_0 / p12_body_1 = 2.00 : 1 [1.50, 2.50]"))
        assertTrue(presentation.detail.contains("left body ID is the numerator"))
        assertTrue(presentation.detail.contains("anonymous reconstructed candidates"))
        assertTrue(presentation.detail.contains("real-world physical accuracy is UNVALIDATED"))
        assertTrue(presentation.detail.contains("Physical accuracy status: UNVALIDATED"))
        assertTrue(presentation.detail.contains("isolated common image-plane impulse model"))
    }

    @Test fun `feature track ratio cannot appear as a physical mass result`() {
        val presentation = P6ProductPresentation.from(richResult().copy(
            schemaVersion = "p7_analysis_1.0.0",
            measurements = listOf(P6Measurement(
                "opposing_feature_velocity_change_ratio_feature_a_over_feature_b", 2.0,
                "dimensionless", 1.5, 2.5, "AUXILIARY_INFERENCE",
                "Feature tracks are not established physical bodies.", listOf("feature_a", "feature_b"),
            )),
        ), persisted = true)
        assertFalse(presentation.headline.contains("mass relationship"))
        assertTrue(presentation.detail.contains("Opposing feature-motion change ratio"))
        assertTrue(presentation.detail.contains("not a physical mass estimate"))
    }

    @Test
    fun `conditional wall impact presentation retains anonymous body and mass impulse limits`() {
        val presentation = P6ProductPresentation.from(
            richResult().copy(
                schemaVersion = "p22_wall_impact_analysis_1.0.0",
                measurements = listOf(
                    P6Measurement(
                        "effective_normal_restitution_p12_body_0",
                        0.5,
                        "dimensionless",
                        0.4,
                        0.6,
                        "MODEL_DEPENDENT",
                        "Conditional on a stationary passive environment and inferred image-plane normal.",
                        listOf("p12_body_0"),
                    ),
                ),
                withheld = listOf("ABSOLUTE_MASS_NOT_IDENTIFIABLE", "WALL_IMPACT_IMPULSE_NOT_IDENTIFIABLE"),
            ),
            persisted = true,
        )

        assertEquals("Experimental rebound estimate (conditional)", presentation.headline)
        assertTrue(presentation.detail.contains("Experimental image-plane restitution estimate (conditional)"))
        assertTrue(presentation.detail.contains("p12_body_0 = 0.500 [0.400, 0.600]"))
        assertTrue(presentation.detail.contains("anonymous reconstructed candidate"))
        assertTrue(presentation.detail.contains("real-world physical accuracy is UNVALIDATED"))
        assertTrue(presentation.detail.contains("Physical accuracy status: UNVALIDATED"))
        assertTrue(presentation.detail.contains("not a confirmed contact"))
        assertTrue(presentation.detail.contains("absolute mass is not identifiable"))
        assertTrue(presentation.detail.contains("impact impulse is not identifiable"))
    }

    @Test
    fun `dominant image motion presentation does not promote a region to a body or contact`() {
        val presentation = P6ProductPresentation.from(
            richResult().copy(
                schemaVersion = "p23_dominant_image_motion_1.0.0",
                measurements = listOf(
                    P6Measurement("dominant_motion_region_velocity_x", 120.0, "px/s", 100.0, 140.0, "WEAKLY_IDENTIFIABLE", "PTS-weighted anonymous region fit.", listOf("p23_region_0")),
                    P6Measurement("dominant_motion_region_velocity_y", -20.0, "px/s", -35.0, -5.0, "WEAKLY_IDENTIFIABLE", "PTS-weighted anonymous region fit.", listOf("p23_region_0")),
                ),
                withheld = listOf("ABSOLUTE_MASS_NOT_IDENTIFIABLE", "WALL_IMPACT_IMPULSE_NOT_IDENTIFIABLE", "P23_CONTACT_AND_RESTITUTION_WITHHELD"),
            ),
            persisted = true,
        )

        assertEquals("Anonymous image-region motion (observed)", presentation.headline)
        assertTrue(presentation.detail.lowercase().contains("dominant coherent image-motion region"))
        assertTrue(presentation.detail.contains("Dominant-region image velocity x: 120 px/s"))
        assertTrue(presentation.detail.contains("Real-object tracking accuracy is UNVALIDATED"))
        assertTrue(presentation.detail.contains("Physical accuracy status: UNVALIDATED"))
        assertFalse(presentation.detail.lowercase().contains("collision detected"))
        assertFalse(presentation.detail.lowercase().contains("wall contact detected"))
    }

    @Test
    fun `anonymous image motion hypotheses remain separate and do not claim bodies or contact`() {
        val presentation = P6ProductPresentation.from(
            richResult().copy(
                schemaVersion = "p24_anonymous_image_motion_hypotheses_1.0.0",
                measurements = listOf(
                    P6Measurement("anonymous_motion_region_velocity_x_candidate_00", 120.0, "px/s", 100.0, 140.0, "WEAKLY_IDENTIFIABLE", "PTS-weighted anonymous region fit.", listOf("candidate_00")),
                    P6Measurement("anonymous_motion_region_velocity_y_candidate_00", -20.0, "px/s", -35.0, -5.0, "WEAKLY_IDENTIFIABLE", "PTS-weighted anonymous region fit.", listOf("candidate_00")),
                    P6Measurement("anonymous_motion_region_velocity_x_candidate_01", -90.0, "px/s", -120.0, -60.0, "WEAKLY_IDENTIFIABLE", "PTS-weighted anonymous region fit.", listOf("candidate_01")),
                ),
                withheld = listOf("ABSOLUTE_MASS_NOT_IDENTIFIABLE", "P24_CONTACT_AND_RESTITUTION_WITHHELD", "P24_PHYSICAL_BODY_IDENTITY_UNRESOLVED"),
            ),
            persisted = true,
        )

        assertEquals("Anonymous image-motion hypotheses (observed)", presentation.headline)
        assertTrue(presentation.detail.contains("candidate_00"))
        assertTrue(presentation.detail.contains("candidate_01"))
        assertTrue(presentation.detail.lowercase().contains("not proven physical bodies"))
        assertFalse(presentation.detail.lowercase().contains("collision detected"))
        assertFalse(presentation.detail.lowercase().contains("wall contact detected"))
    }

    @Test
    fun `bounded retention preserves lower scored alternatives without promoting a winner`() {
        val candidates = (0 until 17).map(::candidate)

        val retained = retainAnonymousMotionHypotheses(candidates)

        assertEquals(16, retained.candidates.size)
        assertEquals(candidates.take(16).map { it.track.trackId }, retained.candidates.map { it.track.trackId })
        assertTrue(retained.truncated)
        assertTrue(retained.candidates.none { it.track.trackId == "candidate_16" })
    }

    private fun candidate(index: Int): P23AnonymousMotionCandidate {
        val id = "candidate_$index"
        val track = P23DominantMotionTrack(
            id,
            listOf(
                P23MotionSample(0L, index.toDouble(), 10.0, 1.0, 3),
                P23MotionSample(100_000L, index + 10.0, 10.0, 1.0, 3),
                P23MotionSample(200_000L, index + 20.0, 10.0, 1.0, 3),
                P23MotionSample(300_000L, index + 30.0, 10.0, 1.0, 3),
            ),
            listOf("TEST_ONLY_ANONYMOUS_CANDIDATE"),
        )
        return P23AnonymousMotionCandidate(track, P23AxisFit(100.0, 90.0, 110.0), P23AxisFit(0.0, -10.0, 10.0), 30.0)
    }

    private fun richResult(): P6AnalysisResult = P6AnalysisResult(
        provenance = P6MediaProvenance.IMPORTED_MEDIA,
        acousticQuality = P6AcousticQuality(8_000, 1, 24_000, 0, 0.0, 0.002, emptyList()),
        acousticCandidates = listOf(
            P6AcousticTransient("audio_1", 1_052_000L, 1_040_000L, 1_064_000L, 0.8, 18.0, 0.4, 0.3, 0.2, false, 800.0, listOf("SOURCE_UNRESOLVED_TRANSIENT_CANDIDATE"), 1_056_000L, 1_052_000L, 12_000L),
        ),
        hypotheses = listOf(
            P6InteractionHypothesis("feature_a_audio_1", 1_040_000L, 1_064_000L, "audio_1", listOf("feature_a"), 0.7, P6SupportLevel.MODERATE_SUPPORT, "FEATURE_TRACKLET_MOTION_COINCIDENCE_NOT_OBJECT_OR_CONTACT", 1, emptyList()),
        ),
        measurements = listOf(
            P6Measurement("interaction_time_interval", null, "s", 1.040, 1.064, "WEAKLY_IDENTIFIABLE", "Includes timing uncertainty.", listOf("audio_1")),
            P6Measurement("feature_a_pre_velocity_x", 10.0, "px/s", 9.5, 10.5, "WEAKLY_IDENTIFIABLE", "PTS fit.", listOf("feature_a")),
            P6Measurement("direction_change_feature_a", 0.7, "rad", null, null, "WEAKLY_IDENTIFIABLE", "Image-space only.", listOf("feature_a")),
        ),
        trajectories = emptyList(),
        withheld = listOf("METRIC_KINEMATICS_WITHHELD_WITHOUT_SCALE", "ABSOLUTE_MASS_NOT_IDENTIFIABLE"),
        diagnostics = emptyList(),
    )
}
