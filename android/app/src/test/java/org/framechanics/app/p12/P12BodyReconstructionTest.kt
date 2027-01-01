package org.framechanics.app.p12

import org.framechanics.app.gate3.visual.GrayFrame
import org.framechanics.app.p6.P7TemporalCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P12BodyReconstructionTest {
    @Test fun `temporal background retains moving identities and withholds merged pixels`() {
        val observations = (0 until 36).map { index ->
            val left = if (index <= 18) 4 + 3 * index else 58 - 3 * (index - 18)
            val right = if (index <= 18) 112 - 3 * index else 58 + 3 * (index - 18)
            val pixels = ByteArray(128 * 32) { 20 }
            for (y in 12..14) for (x in left until left + 3) pixels[y * 128 + x] = 110.toByte()
            for (y in 12..14) for (x in right until right + 3) pixels[y * 128 + x] = 190.toByte()
            P12TemporalForegroundReconstruction.Observation(index * 33_333L, GrayFrame(128, 32, pixels))
        }
        val result = P12TemporalForegroundReconstruction.reconstruct(observations, 20, 4)
        assertNotNull(result)
        val tracks = requireNotNull(result).tracks
        assertEquals(2, tracks.size)
        assertTrue(tracks.all { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS })
        assertTrue(tracks.any { track -> track.samples.none { it.presentationTimeUs == 18 * 33_333L } })
        assertTrue(tracks[0].samples.first().centerXPx < tracks[1].samples.first().centerXPx)
        assertTrue(tracks[0].samples.last().centerXPx < tracks[1].samples.last().centerXPx)
    }

    @Test fun `temporal background cannot select a convenient pair from three persistent movers`() {
        val observations = (0 until 36).map { index ->
            val pixels = ByteArray(128 * 32) { 20 }
            listOf(4 + index to 100, 50 + index to 160, 90 + index to 220).forEach { (left, code) ->
                for (y in 12..14) for (x in left until left + 3) pixels[y * 128 + x] = code.toByte()
            }
            P12TemporalForegroundReconstruction.Observation(index * 33_333L, GrayFrame(128, 32, pixels))
        }
        assertEquals(null, P12TemporalForegroundReconstruction.reconstruct(observations, 20, 4))
    }

    @Test fun `slow bright mover does not become a stationary background ghost`() {
        val observations = (0 until 90).map { index ->
            val left = if (index < 36) 44 + index else 80 - (index - 36) / 2
            val right = if (index < 36) 100 - index / 3 else 88 + (index - 36) / 6
            val pixels = ByteArray(128 * 32) { 20 }
            for (y in 12..18) for (x in left until left + 7) pixels[y * 128 + x] = 110.toByte()
            for (y in 12..18) for (x in right until right + 7) pixels[y * 128 + x] = 190.toByte()
            P12TemporalForegroundReconstruction.Observation(index * 33_333L, GrayFrame(128, 32, pixels))
        }
        val result = P12TemporalForegroundReconstruction.reconstruct(observations, 20, 4)
        assertNotNull(result)
        assertEquals(2, requireNotNull(result).tracks.size)
        assertTrue(result.tracks.all { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS && it.visibleSampleCount >= 72 })
    }

    @Test fun `visual change locator follows observed slopes without audio timing`() {
        val tracks = listOf(
            track("left", 100.0, 20.0),
            track("right", -60.0, 100.0),
        ).map { original ->
            val samples = (0..30).map { index ->
                val t = index * 100_000L
                val seconds = (t - 1_500_000L) / 1_000_000.0
                val pre = if (original.bodyId == "left") 100.0 else -60.0
                val post = if (original.bodyId == "left") 20.0 else 100.0
                val x = (if (original.bodyId == "left") 0.0 else 80.0) + (if (seconds < 0) pre else post) * seconds
                P12BodySample(t, x, 10.0, 8, 8, 64, 0.5)
            }
            original.copy(samples = samples)
        }
        val interval = P12VisualChangeLocator.locate(tracks)
        assertNotNull(interval)
        assertTrue(requireNotNull(interval).lowerTimeUs <= 1_500_000L)
        assertTrue(interval.upperTimeUs >= 1_500_000L)
        assertEquals(null, interval.acousticCandidateId)
    }

    @Test fun `identical decode requests execute once while distinct evidence remains separate`() {
        val identical = request()
        val distinctInterval = identical.copy(upperTimeUs = 2_000L)
        val distinctConfiguration = identical.copy(lumaDifferenceThreshold = 21)
        val planned = P12DecodeRequestPlanner.distinct(listOf(identical to "first", identical to "duplicate", distinctInterval to "interval", distinctConfiguration to "configuration"))

        assertEquals(3, planned.size)
        assertEquals(listOf("first", "configuration", "interval"), planned.map { it.second })
    }

    @Test fun `overlapping focused windows retain one observation per decoded PTS`() {
        val sparse = P12FrameRegions(1_000L, listOf(region(1_000L, 10, 10)), 0.01)
        val complete = P12FrameRegions(1_000L, listOf(region(1_000L, 10, 10), region(1_000L, 40, 10)), 0.01)
        val later = P12FrameRegions(1_040L, listOf(region(1_040L, 11, 10), region(1_040L, 41, 10)), 0.01)

        val merged = P12FrameObservationMerger.merge(listOf(sparse, complete, later))

        assertEquals(listOf(1_000L, 1_040L), merged.map { it.presentationTimeUs })
        assertEquals(2, merged.first().regions.size)
    }

    @Test fun `motion regions retain two spatially separate observed regions`() {
        val previous = frame(emptyList())
        val current = frame(listOf(2 to 2, 20 to 10))
        val regions = P12MotionRegionExtractor(lumaDifferenceThreshold = 10, minimumRegionPixels = 4)
            .regions(previous, current, 1_000L)

        assertEquals(2, regions.regions.size)
        assertTrue(regions.regions.all { it.activePixelCount >= 4 })
    }

    @Test fun `one to one region association yields persistent anonymous bodies`() {
        val frames = listOf(0L, 50_000L, 100_000L).mapIndexed { index, time ->
            P12FrameRegions(time, listOf(region(time, 10 + index, 10), region(time, 40 + index, 20)), 0.0)
        }
        val tracks = P12BodyTrackAssembler().assemble(frames, "window")

        assertEquals(2, tracks.size)
        assertTrue(tracks.all { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS && it.visibleSampleCount == 3 })
    }

    @Test fun `PTS velocity prediction preserves anonymous identities through a crossing`() {
        val frames = listOf(
            P12FrameRegions(0L, listOf(region(0L, 10, 10), region(0L, 40, 10)), 0.0),
            P12FrameRegions(50_000L, listOf(region(50_000L, 20, 10), region(50_000L, 30, 10)), 0.0),
            P12FrameRegions(100_000L, listOf(region(100_000L, 20, 10), region(100_000L, 30, 10)), 0.0),
        )

        val tracks = P12BodyTrackAssembler().assemble(frames, "cross")

        assertEquals(2, tracks.size)
        assertEquals(listOf(11.5, 21.5, 31.5), tracks[0].samples.map { it.centerXPx })
        assertEquals(listOf(41.5, 31.5, 21.5), tracks[1].samples.map { it.centerXPx })
        assertTrue(tracks.all { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS })
    }

    @Test fun `sequential independent ratios yield scale-free three-body mass graph`() {
        val graph = P12RelativeMassGraphSolver.solve(listOf(
            P12MassRatioConstraint("body_a", "body_b", 2.0, 0.02, "event_one", listOf("event_one")),
            P12MassRatioConstraint("body_b", "body_c", 3.0, 0.02, "event_two", listOf("event_two")),
        ))

        assertTrue(graph.admitted)
        assertEquals("body_a", graph.anchorBodyId)
        assertEquals(0.5, graph.normalizedMasses.single { it.bodyId == "body_b" }.ratioToAnchor, 1e-9)
        assertEquals(1.0 / 6.0, graph.normalizedMasses.single { it.bodyId == "body_c" }.ratioToAnchor, 1e-9)
    }

    @Test fun `inconsistent sequential constraints are withheld rather than regularized`() {
        val graph = P12RelativeMassGraphSolver.solve(listOf(
            P12MassRatioConstraint("body_a", "body_b", 2.0, 0.01, "event_one", listOf("event_one")),
            P12MassRatioConstraint("body_b", "body_c", 3.0, 0.01, "event_two", listOf("event_two")),
            P12MassRatioConstraint("body_a", "body_c", 1.0, 0.01, "event_three", listOf("event_three")),
        ))

        assertFalse(graph.admitted)
        assertTrue(graph.diagnostics.contains("P12_MASS_GRAPH_CONSTRAINTS_INCONSISTENT"))
    }

    @Test fun `reused dependency group withholds sequential mass graph`() {
        val graph = P12RelativeMassGraphSolver.solve(listOf(
            P12MassRatioConstraint("body_a", "body_b", 2.0, 0.02, "shared", listOf("shared")),
            P12MassRatioConstraint("body_b", "body_c", 3.0, 0.02, "shared", listOf("shared")),
        ))

        assertFalse(graph.admitted)
        assertTrue(graph.diagnostics.contains("P12_MASS_GRAPH_DEPENDENCY_GROUPS_NOT_INDEPENDENT"))
    }

    @Test fun `disconnected mass constraints remain non-identifiable`() {
        val graph = P12RelativeMassGraphSolver.solve(listOf(
            P12MassRatioConstraint("body_a", "body_b", 2.0, 0.02, "event_one", listOf("event_one")),
            P12MassRatioConstraint("body_c", "body_d", 3.0, 0.02, "event_two", listOf("event_two")),
        ))

        assertFalse(graph.admitted)
        assertTrue(graph.diagnostics.contains("P12_MASS_GRAPH_DISCONNECTED_COMPONENTS"))
    }

    @Test fun `unprovenanced graph constraint is withheld rather than treated as evidence`() {
        val graph = P12RelativeMassGraphSolver.solve(listOf(
            P12MassRatioConstraint("body_a", "body_b", 2.0, 0.02, "event_one", emptyList()),
            P12MassRatioConstraint("body_b", "body_c", 3.0, 0.02, "event_two", listOf("event_two")),
        ))

        assertFalse(graph.admitted)
        assertTrue(graph.diagnostics.contains("P12_MASS_GRAPH_INVALID_CONSTRAINT"))
    }

    @Test fun `coherent paired change boundaries reconstruct two anonymous bodies`() {
        val raw = listOf(
            boundaryTrack("a_left", -12.0, 10.0, 4.0),
            boundaryTrack("a_right", 12.0, 10.0, 4.0),
            boundaryTrack("b_left", 88.0, -2.0, 10.0),
            boundaryTrack("b_right", 112.0, -2.0, 10.0),
        )

        val assembly = P12CoherentBoundaryBodyAssembler().assemble(raw, "body_")

        assertEquals(2, assembly.bodies.size)
        assertTrue(assembly.unpairedEvidence.isEmpty())
        assertTrue(assembly.bodies.all { it.identityStatus == P12BodyIdentityStatus.CONTINUOUS && it.visibleSampleCount == 6 })
        assertEquals(-3.0, assembly.bodies.first().samples.first().centerXPx, 1e-9)
        assertEquals(100.6, assembly.bodies.last().samples.first().centerXPx, 1e-9)
    }

    @Test fun `two body vector momentum fit reports ratio with conditional interval`() {
        val result = P12RelativeMassEngine().analyze(
            P12RelativeMassInput(
                tracks = listOf(track("a", 100.0, 40.0), track("b", -20.0, 100.0)),
                temporalCandidates = listOf(P7TemporalCandidate("impact", 980_000L, 1_020_000L, "audio", 0.8)),
                stationaryCameraSupported = true,
                audioVideoClockComparable = true,
            ),
        )
        val ratio = result.measurements.firstOrNull { it.name == "relative_mass_ratio_a_over_b" }

        assertNotNull(ratio)
        assertEquals(2.0, requireNotNull(ratio?.value), 1e-7)
        assertEquals("MODEL_DEPENDENT", ratio?.status)
        assertTrue(requireNotNull(ratio?.lower) <= 2.0 && requireNotNull(ratio?.upper) >= 2.0)
        assertTrue(requireNotNull(ratio?.upper) - requireNotNull(ratio?.lower) > 0.1)
    }

    @Test fun `observed stationary target and stopped striker retain a ratio`() {
        val result = P12RelativeMassEngine().analyze(P12RelativeMassInput(
            listOf(track("a", 60.0, 0.0), track("b", 0.0, 120.0)),
            listOf(P7TemporalCandidate("impact", 980_000L, 1_020_000L, null)), true, false,
        ))
        val ratio = result.measurements.single { it.name == "relative_mass_ratio_a_over_b" }
        assertEquals(2.0, requireNotNull(ratio.value), 1e-5)
        assertTrue(requireNotNull(ratio.lower) < 2.0 && requireNotNull(ratio.upper) > 2.0)
        assertEquals("NOT_IDENTIFIABLE", result.measurements.single { it.name == "absolute_mass" }.status)
    }

    @Test fun `weak candidate refusal reason survives product fallback diagnostics`() {
        val result = P12RelativeMassEngine().analyze(P12RelativeMassInput(
            listOf(track("a", 10.0, 4.0), track("b", -2.0, 10.0)),
            listOf(P7TemporalCandidate("impact", 980_000L, 1_020_000L, null)), true, false,
        ))
        assertTrue(result.measurements.any { it.name.startsWith("relative_mass_ratio_") && it.value == null })
        assertTrue(result.diagnostics.any { it.contains("VELOCITY_CHANGE_DEGENERATE_RELATIVE_TO_FIT_UNCERTAINTY") })
    }

    @Test fun `anisotropic oblique changes retain a bounded ratio while nonisolated change refuses`() {
        val a = vectorTrack("a", 80.0, 30.0, 40.0, 10.0)
        val b = vectorTrack("b", -20.0, -10.0, 0.0, 0.0)
        val interval = listOf(P7TemporalCandidate("impact", 980_000L, 1_020_000L, null))
        val result = P12RelativeMassEngine().analyze(P12RelativeMassInput(listOf(a, b), interval, true, false))
        val ratio = result.measurements.single { it.name == "relative_mass_ratio_a_over_b" }
        assertEquals(0.5, requireNotNull(ratio.value), 1e-5)
        assertTrue(requireNotNull(ratio.lower) < 0.5 && requireNotNull(ratio.upper) > 0.5)
        val incompatible = P12RelativeMassEngine().analyze(P12RelativeMassInput(
            listOf(a, vectorTrack("b", -20.0, -10.0, -40.0, -20.0)), interval, true, false,
        ))
        assertEquals(null, incompatible.measurements.single { it.name == "relative_mass_ratio_a_over_b" }.value)
    }

    @Test fun `video timing remains eligible when camera audio clock is unresolved`() {
        val base = listOf(track("a", 100.0, 40.0), track("b", -20.0, 100.0))
        val videoOnly = P12RelativeMassEngine().analyze(P12RelativeMassInput(base, listOf(P7TemporalCandidate("visual_impact", 980_000L, 1_020_000L, null)), true, false))
        val noComparableTiming = P12RelativeMassEngine().analyze(P12RelativeMassInput(base, listOf(P7TemporalCandidate("audio_impact", 980_000L, 1_020_000L, "audio")), true, false))
        val extra = P12RelativeMassEngine().analyze(P12RelativeMassInput(base + track("c", 1.0, 1.0), listOf(P7TemporalCandidate("impact", 980_000L, 1_020_000L, "audio")), true, true))

        assertTrue(videoOnly.measurements.any { it.name == "relative_mass_ratio_a_over_b" && it.value != null })
        assertTrue(videoOnly.diagnostics.contains("P12_VISUAL_ONLY_INTERVAL_USED_AUDIO_NOT_COMPARABLE_OR_ABSENT"))
        assertTrue(noComparableTiming.diagnostics.contains("VIDEO_INTERACTION_INTERVAL_REQUIRED_AUDIO_CLOCK_UNRESOLVED"))
        assertTrue(extra.diagnostics.contains("THIRD_BODY_OR_EXTRA_MOTION_REGION_UNRESOLVED"))
        assertFalse(noComparableTiming.measurements.any { it.value != null })
    }

    @Test fun `disjoint observation windows do not create a false third participant`() {
        val nearEvent = listOf(track("a", 100.0, 40.0), track("b", -20.0, 100.0))
        val later = track("later", 1.0, 1.0).copy(samples = track("later", 1.0, 1.0).samples.map { it.copy(presentationTimeUs = it.presentationTimeUs + 2_000_000L) })
        val result = P12RelativeMassEngine().analyze(
            P12RelativeMassInput(nearEvent + later, listOf(P7TemporalCandidate("impact", 980_000L, 1_020_000L, "audio", 0.8)), true, true),
        )

        assertTrue(result.measurements.any { it.name == "relative_mass_ratio_a_over_b" && it.value != null })
    }

    private fun frame(squares: List<Pair<Int, Int>>): GrayFrame {
        val pixels = ByteArray(32 * 24)
        squares.forEach { (left, top) ->
            for (y in top until top + 4) for (x in left until left + 4) pixels[y * 32 + x] = 100
        }
        return GrayFrame(32, 24, pixels)
    }

    private fun region(time: Long, x: Int, y: Int) = P12MotionRegion(time, x + 1.5, y + 1.5, x, y, x + 3, y + 3, 16)

    private fun track(id: String, preVelocity: Double, postVelocity: Double): P12BodyTrack {
        val samples = listOf(700_000L, 800_000L, 900_000L, 1_100_000L, 1_200_000L, 1_300_000L).map { time ->
            val seconds = (time - 1_000_000L) / 1_000_000.0
            val x = if (time < 1_000_000L) preVelocity * seconds else postVelocity * seconds
            P12BodySample(time, x, 0.0, 8, 8, 64, 0.01)
        }
        return P12BodyTrack(id, samples, P12BodyIdentityStatus.CONTINUOUS, emptyList())
    }

    private fun vectorTrack(id: String, preX: Double, preY: Double, postX: Double, postY: Double): P12BodyTrack {
        val samples = listOf(700_000L, 800_000L, 900_000L, 1_100_000L, 1_200_000L, 1_300_000L).map { time ->
            val seconds = (time - 1_000_000L) / 1_000_000.0
            P12BodySample(time, (if (time < 1_000_000L) preX else postX) * seconds,
                (if (time < 1_000_000L) preY else postY) * seconds, 8, 8, 64, 0.01)
        }
        return P12BodyTrack(id, samples, P12BodyIdentityStatus.CONTINUOUS, emptyList())
    }

    private fun boundaryTrack(id: String, offset: Double, preVelocity: Double, postVelocity: Double): P12BodyTrack {
        val samples = listOf(700_000L, 800_000L, 950_000L, 1_050_000L, 1_200_000L, 1_300_000L).map { time ->
            val seconds = (time - 1_000_000L) / 1_000_000.0
            val x = offset + if (time < 1_000_000L) preVelocity * seconds else postVelocity * seconds
            P12BodySample(time, x, 40.0, 2, 24, 48, 0.75)
        }
        // A boundary strip may terminate when its difference signal disappears. The paired
        // body is continuous only when its common PTS observations themselves are continuous.
        return P12BodyTrack(id, samples, P12BodyIdentityStatus.OCCLUDED_OR_LOST, emptyList())
    }

    private fun request() = P12DecodeRequest("/fixture.mp4", "FIRST_VIDEO_TRACK", 1_000L, 1_500L, 120, 20, 12)
}
