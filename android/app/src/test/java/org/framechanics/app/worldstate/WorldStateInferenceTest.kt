package org.framechanics.app.worldstate

import org.framechanics.app.camera.CameraMotionModelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldStateInferenceTest {
    @Test fun `duplicate camera observation identity refuses before map construction`() {
        val source = WorldStateSyntheticFixture.handoff()
        val duplicate = source.observations[1].copy(observationId = source.observations[0].observationId)
        val handoff = org.framechanics.app.camera.CameraPerceptionHandoff.verified(
            source.sourceCameraProductNodeId, source.sourceCameraProductSha256,
            source.cameraAlternatives, source.observations.toMutableList().also { it[1] = duplicate },
            source.jointLocalizationCovariancePx2, source.depthParallaxState,
            source.rollingShutterState, source.exposureBlurState, source.modelStatus,
            source.timingReferencePayloadJson, source.calibratedRayTransformPayloadJson,
            source.dependencyGroupIds, source.provenanceNodeIds, source.lineageContext,
        )
        val result = WorldStateInference.infer(handoff, WorldStateSyntheticFixture.configuration())
        assertEquals(WorldStateStatus.INVALID_INPUT, result.status)
        assertTrue(result.diagnostics.contains("DUPLICATE_CAMERA_OBSERVATION_ID"))
    }

    @Test fun `streamed selector order is exactly equivalent to legacy semantic text order`() {
        val alternatives = listOf(
            listOf("body|10", "|role|A"),
            listOf("body|2", "|role|B"),
            listOf("body|10", "|role|C"),
        )
        val legacy = alternatives.sortedBy { it.joinToString("") }
        val streamed = alternatives.sortedWith { left, right ->
            WorldStateInference.compareSelectorChunksForTest(left, right, false).exactComparison
        }
        assertEquals(legacy, streamed)
    }

    @Test fun `forced selector fingerprint collision never collapses distinct scientific alternatives`() {
        val comparison = WorldStateInference.compareSelectorChunksForTest(
            listOf("body|observable=1"), listOf("body|observable=2"), forceFingerprintCollision = true,
        )
        assertEquals(comparison.firstFingerprint, comparison.secondFingerprint)
        assertNotEquals(0, comparison.exactComparison)
        assertNotEquals(comparison.firstSemanticDigest, comparison.secondSemanticDigest)
    }

    @Test fun `forced selector fingerprint collision preserves exact semantic duplicates`() {
        val comparison = WorldStateInference.compareSelectorChunksForTest(
            listOf("body|observable=1"), listOf("body|observable=1"), forceFingerprintCollision = true,
        )
        assertEquals(comparison.firstFingerprint, comparison.secondFingerprint)
        assertEquals(0, comparison.exactComparison)
        assertEquals(comparison.firstSemanticDigest, comparison.secondSemanticDigest)
    }

    @Test fun `anonymous two fragment label swap preserves world scientific alternatives`() {
        val specs = WorldStateSyntheticFixture.defaultSpecs()
        assertPermutationInvariant(specs, mapOf("track_a" to "fragment_z", "track_b" to "fragment_a", "track_scene" to "fragment_m"))
    }

    @Test fun `three fragment arbitrary permutation preserves body count and topology classes`() {
        val specs = WorldStateSyntheticFixture.defaultSpecs()
        assertPermutationInvariant(specs, mapOf("track_a" to "uuid_8d", "track_b" to "uuid_1a", "track_scene" to "uuid_4f"))
    }

    @Test fun `symmetric crossing label permutation retains both unresolved identity alternatives`() {
        val specs = symmetricOcclusionSpecs()
        assertPermutationInvariant(specs, specs.map { it.trackId }.distinct().associateWith { "swap_$it" })
        val result = infer(specs)
        assertTrue(result.identityTopologies.count { it.permutationSymmetryGroupId != null } >= 2)
        assertTrue(result.identityTopologies.filter { it.permutationSymmetryGroupId != null }.all { it.identifiability == WorldIdentifiability.NOT_IDENTIFIABLE })
    }

    @Test fun `occlusion reconnection alternatives transform equivariantly under label permutation`() {
        val specs = listOf(
            WorldTrackSpec("pre0", "pre", 0, 40_000, 100.0, 200.0, 102.0, 200.0),
            WorldTrackSpec("pre1", "pre", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0),
            WorldTrackSpec("post0", "post", 200_000, 240_000, 110.0, 200.0, 112.0, 200.0),
            WorldTrackSpec("post1", "post", 250_000, 290_000, 112.5, 200.0, 114.5, 200.0),
        )
        assertPermutationInvariant(specs, mapOf("pre" to "opaque_later", "post" to "opaque_earlier"))
    }

    @Test fun `split merge topology is independent of anonymous fragment labels`() {
        val specs = WorldStateSyntheticFixture.defaultSpecs().map { spec ->
            if (spec.trackId in setOf("track_a", "track_b")) spec.copy(toX = 270.0, toY = 220.0) else spec
        }
        assertPermutationInvariant(specs, mapOf("track_a" to "merge_9", "track_b" to "merge_1", "track_scene" to "merge_5"))
    }

    @Test fun `nuisance alternatives are independent of anonymous fragment labels`() {
        val specs = WorldStateSyntheticFixture.defaultSpecs()
        assertPermutationInvariant(specs, mapOf("track_a" to "nuisance_3", "track_b" to "nuisance_1", "track_scene" to "nuisance_2"))
    }

    @Test fun `identical semantic fragments remain an equivalence class under label and insertion changes`() {
        val specs = listOf(
            WorldTrackSpec("same_a", "one", 0, 40_000, 100.0, 200.0, 102.0, 200.0, staticSceneMembership = false),
            WorldTrackSpec("same_b", "two", 0, 40_000, 100.0, 200.0, 102.0, 200.0, staticSceneMembership = false),
        )
        val baseline = infer(specs)
        val permuted = infer(specs.reversed().map { value -> value.copy(trackId = if (value.trackId == "one") "uuid_b" else "uuid_a") })
        assertEquals("exact semantic fragment equivalence", scientificProjection(baseline), scientificProjection(permuted))
        assertTrue(baseline.bodyHypotheses.all { it.bodyExistenceIdentifiability == WorldIdentifiability.NOT_IDENTIFIABLE })
    }

    @Test fun `incidental UUID changes do not alter scientific alternatives`() {
        val specs = WorldStateSyntheticFixture.defaultSpecs()
        assertPermutationInvariant(specs, mapOf("track_a" to "7f1f4d0c", "track_b" to "01d9a6e2", "track_scene" to "a0000001"))
    }

    @Test fun `input insertion order reversal does not alter scientific alternatives`() {
        val specs = WorldStateSyntheticFixture.defaultSpecs()
        assertEquals("insertion-order scientific projection", scientificProjection(infer(specs)), scientificProjection(infer(specs.reversed())))
    }

    @Test fun `scientifically changed observable evidence remains distinguishable`() {
        val baseline = scientificProjection(infer(WorldStateSyntheticFixture.defaultSpecs()))
        val changed = scientificProjection(infer(WorldStateSyntheticFixture.defaultSpecs().map { spec ->
            if (spec.trackId == "track_a") spec.copy(toX = spec.toX + 70.0) else spec
        }))
        assertNotEquals(baseline, changed)
    }

    @Test fun `all camera hypotheses survive into joint world alternatives`() {
        val handoff = WorldStateSyntheticFixture.handoff()
        val result = WorldStateInference.infer(handoff, WorldStateSyntheticFixture.configuration(maximum = 64))
        assertEquals(handoff.cameraAlternatives.map { it.hypothesisId }.toSet(), result.worldAlternatives.map { it.cameraHypothesisId }.toSet())
        assertTrue(result.diagnostics.contains("ALL_CAMERA_HYPOTHESES_PRESERVED"))
        assertTrue(result.worldAlternatives.all { it.weightSemantics == WorldWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY })
    }

    @Test fun `features and track fragments remain evidence rather than bodies`() {
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration())
        assertEquals(6, result.observations.size)
        assertEquals(3, result.trackFragments.size)
        assertEquals(3, result.bodyHypotheses.size)
        assertTrue(result.bodyHypotheses.all { body -> body.roleAlternatives.any { it.role == AnonymousRole.ANONYMOUS_BODY_CANDIDATE } })
        assertTrue(result.bodyHypotheses.all { body -> body.roleAlternatives.any { it.role in setOf(AnonymousRole.BACKGROUND_STRUCTURE, AnonymousRole.NUISANCE_MOTION) } })
        assertTrue(result.diagnostics.contains("BODIES_ARE_LATENT_ROLE_ALTERNATIVES_NOT_DETECTIONS"))
    }

    @Test fun `body count is open and role ambiguity creates an interval including zero`() {
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration(maximum = 64))
        assertEquals(0, result.bodyCountMinimum)
        assertTrue(result.bodyCountMaximum >= 1)
        assertEquals(WorldIdentifiability.NOT_IDENTIFIABLE, result.bodyCountIdentifiability)
        assertTrue(result.bodyCountAlternatives.map { it.count }.distinct().size > 1)
    }

    @Test fun `stationary support remains both body and background candidate`() {
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration())
        val stationary = result.bodyHypotheses.single { "track_scene" in it.supportingTrackFragmentIds }
        assertTrue(stationary.roleAlternatives.any { it.role == AnonymousRole.STATIONARY_BODY_CANDIDATE })
        assertTrue(stationary.roleAlternatives.any { it.role == AnonymousRole.BACKGROUND_STRUCTURE })
        assertEquals(WorldIdentifiability.NOT_IDENTIFIABLE, stationary.bodyExistenceIdentifiability)
    }

    @Test fun `existence visibility and observation are distinct`() {
        val specs = listOf(
            WorldTrackSpec("pre0", "pre", 0, 40_000, 100.0, 200.0, 102.0, 200.0),
            WorldTrackSpec("pre1", "pre", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0),
            WorldTrackSpec("post0", "post", 200_000, 240_000, 110.0, 200.0, 112.0, 200.0),
            WorldTrackSpec("post1", "post", 250_000, 290_000, 112.5, 200.0, 114.5, 200.0),
            WorldTrackSpec("s0", "scene", 0, 40_000, 300.0, 100.0, 300.0, 100.0),
            WorldTrackSpec("s1", "scene", 250_000, 290_000, 300.0, 100.0, 300.0, 100.0),
        )
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(specs), WorldStateSyntheticFixture.configuration(maximum = 64))
        val predicted = result.bodyHypotheses.flatMap { it.conditionalStates }.filter { it.stateEvidenceSemantics == StateEvidenceSemantics.OCCLUSION_PREDICTION }
        assertTrue(predicted.isNotEmpty())
        assertTrue(predicted.all { !it.locationObserved && it.visibility == WorldVisibility.FULLY_OCCLUDED && it.supportingObservationIds.isEmpty() })
        assertTrue(predicted.all { it.existence == ExistenceEvidence.BODY_EXISTS_CONDITIONALLY })
    }

    @Test fun `occlusion prediction covariance increases with the unobserved gap`() {
        fun predictedVariance(postStartUs: Long): Double {
            val firstPostEndX = 104.5 + 50.0 * (postStartUs - 90_000L) / 1_000_000.0
            val specs = listOf(
                WorldTrackSpec("pre0", "pre", 0, 40_000, 100.0, 200.0, 102.0, 200.0),
                WorldTrackSpec("pre1", "pre", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0),
                WorldTrackSpec("post0", "post", postStartUs, postStartUs + 40_000, firstPostEndX - 2.0, 200.0, firstPostEndX, 200.0),
                WorldTrackSpec("post1", "post", postStartUs + 50_000, postStartUs + 90_000, firstPostEndX + 0.5, 200.0, firstPostEndX + 2.5, 200.0),
                WorldTrackSpec("s0", "scene", 0, 40_000, 300.0, 100.0, 300.0, 100.0),
                WorldTrackSpec("s1", "scene", postStartUs + 50_000, postStartUs + 90_000, 300.0, 100.0, 300.0, 100.0),
            )
            return WorldStateInference.infer(
                WorldStateSyntheticFixture.handoff(specs),
                WorldStateSyntheticFixture.configuration(maximum = 64, gapUs = 600_000),
            ).bodyHypotheses.flatMap { it.conditionalStates }
                .first { it.stateEvidenceSemantics == StateEvidenceSemantics.OCCLUSION_PREDICTION }
                .locationCovariancePx2!![0][0]
        }
        assertTrue(predictedVariance(400_000) > predictedVariance(200_000))
    }

    @Test fun `reconnection compares end timestamp states to end timestamp positions`() {
        val specs = listOf(
            WorldTrackSpec("pre0", "pre", 0, 40_000, 100.0, 200.0, 116.0, 200.0),
            WorldTrackSpec("pre1", "pre", 50_000, 90_000, 120.0, 200.0, 136.0, 200.0),
            // The successor state is observed at 240 ms, not at its 200 ms interval start.
            // At 400 px/s its endpoint is the propagated 90 -> 240 ms state.
            WorldTrackSpec("post0", "post", 200_000, 240_000, 180.0, 200.0, 196.0, 200.0),
            WorldTrackSpec("post1", "post", 250_000, 290_000, 200.0, 200.0, 216.0, 200.0),
            WorldTrackSpec("scene0", "scene", 0, 40_000, 300.0, 100.0, 300.0, 100.0),
            WorldTrackSpec("scene1", "scene", 250_000, 290_000, 300.0, 100.0, 300.0, 100.0),
        )
        val result = WorldStateInference.infer(
            WorldStateSyntheticFixture.handoff(specs),
            WorldStateSyntheticFixture.configuration(maximum = 64, gapUs = 600_000),
        )
        assertTrue(result.identityLinks.any { it.gapUs == 150_000L && it.squaredMahalanobisResidual!! < 1e-9 })
    }

    @Test fun `projected merge is explicit and has no contact meaning`() {
        val specs = WorldStateSyntheticFixture.defaultSpecs().map { spec ->
            if (spec.trackId in setOf("track_a", "track_b")) spec.copy(toX = 270.0, toY = 220.0) else spec
        }
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(specs), WorldStateSyntheticFixture.configuration(maximum = 64))
        val merged = result.bodyHypotheses.flatMap { it.conditionalStates }.filter { it.visibility == WorldVisibility.MERGED_OBSERVATION }
        assertTrue(merged.isNotEmpty())
        assertTrue(merged.flatMap { it.diagnostics }.contains("PROJECTED_MERGE_IS_NOT_PHYSICAL_CONTACT"))
        assertFalse(result.diagnostics.any { it.contains("COLLISION") || it.contains("CONTACT_ESTABLISHED") })
    }

    @Test fun `symmetric occlusion retains both identity permutations as not identifiable`() {
        val specs = listOf(
            WorldTrackSpec("pa0", "pre_a", 0, 40_000, 100.0, 200.0, 102.0, 200.0),
            WorldTrackSpec("pa1", "pre_a", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0),
            WorldTrackSpec("pb0", "pre_b", 0, 40_000, 100.0, 200.0, 102.0, 200.0),
            WorldTrackSpec("pb1", "pre_b", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0),
            WorldTrackSpec("px0", "post_x", 200_000, 240_000, 108.0, 200.0, 110.0, 200.0),
            WorldTrackSpec("px1", "post_x", 250_000, 290_000, 110.5, 200.0, 112.5, 200.0),
            WorldTrackSpec("py0", "post_y", 200_000, 240_000, 108.0, 200.0, 110.0, 200.0),
            WorldTrackSpec("py1", "post_y", 250_000, 290_000, 110.5, 200.0, 112.5, 200.0),
        )
        val result = WorldStateInference.infer(
            WorldStateSyntheticFixture.handoff(specs),
            WorldStateSyntheticFixture.configuration(maximum = 128, topologies = 32),
        )
        val symmetric = result.identityTopologies.filter { it.permutationSymmetryGroupId != null }
        assertTrue(symmetric.size >= 2)
        assertTrue(symmetric.all { it.identifiability == WorldIdentifiability.NOT_IDENTIFIABLE })
        assertTrue(symmetric.groupBy { it.permutationSymmetryGroupId }.any { it.value.size >= 2 })
        assertTrue(result.diagnostics.contains("IDENTITY_NOT_IDENTIFIABLE"))
    }

    @Test fun `non-discriminative appearance prevents motion extrapolation from hard-rejecting occlusion permutations`() {
        val ambiguous = true
        val specs = listOf(
            WorldTrackSpec("pre_a", "pre_a", 0, 40_000, 100.0, 200.0, 116.0, 200.0, staticSceneMembership = false, appearanceCorrespondenceAmbiguous = ambiguous),
            WorldTrackSpec("pre_b", "pre_b", 0, 40_000, 500.0, 200.0, 484.0, 200.0, staticSceneMembership = false, appearanceCorrespondenceAmbiguous = ambiguous),
            WorldTrackSpec("post_a", "post_a", 230_000, 340_000, 192.0, 200.0, 236.0, 200.0, staticSceneMembership = false, appearanceCorrespondenceAmbiguous = ambiguous),
            WorldTrackSpec("post_b", "post_b", 230_000, 340_000, 408.0, 200.0, 364.0, 200.0, staticSceneMembership = false, appearanceCorrespondenceAmbiguous = ambiguous),
            WorldTrackSpec("scene0", "scene", 0, 40_000, 320.0, 80.0, 320.0, 80.0),
            WorldTrackSpec("scene1", "scene", 50_000, 90_000, 320.0, 80.0, 320.0, 80.0),
            WorldTrackSpec("scene2", "scene", 100_000, 140_000, 320.0, 80.0, 320.0, 80.0),
            WorldTrackSpec("scene3", "scene", 230_000, 270_000, 320.0, 80.0, 320.0, 80.0),
        )
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(specs),
            WorldStateSyntheticFixture.configuration(maximum = 64, topologies = 16))
        val bodyFragments = result.bodyHypotheses.associate { body -> body.bodySegmentId to body.supportingTrackFragmentIds.single() }
        fun partition(topology: IdentityTopologyAlternative) = topology.segmentToAnonymousBodyId.entries
            .filter { bodyFragments[it.key] != "scene" }
            .groupBy({ it.value }, { requireNotNull(bodyFragments[it.key]) })
            .values.map { it.sorted() }.sortedBy { it.joinToString(",") }
        val partitions = result.identityTopologies.map(::partition)
        assertTrue(partitions.contains(listOf(listOf("post_a", "pre_a"), listOf("post_b", "pre_b"))))
        assertTrue(partitions.contains(listOf(listOf("post_a", "pre_b"), listOf("post_b", "pre_a"))))
        assertTrue(result.identityLinks.any { "APPEARANCE_CORRESPONDENCE_AMBIGUOUS" in it.evidence })
        assertTrue(result.identityTopologies.any { it.identifiability == WorldIdentifiability.NOT_IDENTIFIABLE })
    }

    @Test fun `camera inadequacy does not force residuals to become bodies`() {
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration(maximum = 64))
        val inadequate = result.worldAlternatives.filter { it.cameraModelKind in setOf(CameraMotionModelKind.MODEL_INADEQUATE, CameraMotionModelKind.UNKNOWN_VENDOR_STABILIZATION) }
        if (inadequate.isNotEmpty()) {
            assertTrue(result.bodyHypotheses.flatMap { it.roleAlternatives }.any { it.role == AnonymousRole.UNRESOLVED_MOVING_REGION })
            assertTrue(result.diagnostics.contains("CAMERA_MODEL_INADEQUACY_PROPAGATED"))
        }
        assertTrue(result.diagnostics.contains("CAMERA_RESIDUALS_NOT_SILENTLY_CLASSIFIED_AS_BODIES"))
    }

    @Test fun `deterministic pruning preserves one world alternative for every camera model`() {
        val handoff = WorldStateSyntheticFixture.handoff()
        val config = WorldStateSyntheticFixture.configuration(maximum = handoff.cameraAlternatives.size, topologies = 2)
        val first = WorldStateInference.infer(handoff, config)
        val second = WorldStateInference.infer(handoff, config)
        assertEquals(first.worldAlternatives.map { it.worldHypothesisId }, second.worldAlternatives.map { it.worldHypothesisId })
        assertEquals(handoff.cameraAlternatives.map { it.hypothesisId }.toSet(), first.worldAlternatives.map { it.cameraHypothesisId }.toSet())
        assertTrue(first.pruningRecords.isNotEmpty())
        assertTrue(first.pruningRecords.all {
            it.reason in setOf("SEMANTIC_COVERAGE_RESOURCE_CAP", "EXACT_SEMANTIC_DUPLICATE_COLLAPSED") &&
                it.scoreSemantics == WorldWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY && it.semanticSignature.isNotBlank()
        })
    }

    @Test fun `five body candidate support remains resource bounded`() {
        val specs = (0 until 5).flatMap { body -> listOf(
            WorldTrackSpec("b${body}_0", "b$body", 0, 40_000, 80.0 + body * 90.0, 100.0 + body * 20.0, 82.0 + body * 90.0, 100.0 + body * 20.0),
            WorldTrackSpec("b${body}_1", "b$body", 50_000, 90_000, 82.5 + body * 90.0, 100.0 + body * 20.0, 84.5 + body * 90.0, 100.0 + body * 20.0),
        ) }
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(specs), WorldStateSyntheticFixture.configuration(maximum = 20))
        assertEquals(5, result.bodyHypotheses.size)
        assertTrue(result.worldAlternatives.size <= 20)
        assertTrue(result.performance.estimatedStateBytes in 1 until 16L * 1024L * 1024L)
        assertTrue(result.performance.runtimeNanos in 1 until 2_000_000_000L)
        assertTrue(result.performance.prunedHypothesisCount > 0)
        assertEquals(result.performance.prunedHypothesisCount,
            result.pruningRecords.sumOf { it.representedCandidateCount })
        assertTrue(result.pruningRecords.all { it.representedCandidateCount > 0 })
    }

    @Test fun `bounded body association coverage retains every generated body count class or declares incomplete coverage`() {
        val specs = (0 until 5).flatMap { body -> listOf(
            WorldTrackSpec("many${body}_0", "many$body", 0, 40_000, 80.0 + body * 80.0, 120.0, 82.0 + body * 80.0, 120.0, staticSceneMembership = false),
            WorldTrackSpec("many${body}_1", "many$body", 50_000, 90_000, 82.5 + body * 80.0, 120.0, 84.5 + body * 80.0, 120.0, staticSceneMembership = false),
        ) } + listOf(
            // Three stationary supports admit the camera alternatives; they
            // are separate from the five moving association alternatives.
            WorldTrackSpec("many_scene_a0", "many_scene_a", 0, 40_000, 120.0, 60.0, 120.0, 60.0, staticSceneMembership = true),
            WorldTrackSpec("many_scene_a1", "many_scene_a", 50_000, 90_000, 120.0, 60.0, 120.0, 60.0, staticSceneMembership = true),
            WorldTrackSpec("many_scene_b0", "many_scene_b", 0, 40_000, 320.0, 80.0, 320.0, 80.0, staticSceneMembership = true),
            WorldTrackSpec("many_scene_b1", "many_scene_b", 50_000, 90_000, 320.0, 80.0, 320.0, 80.0, staticSceneMembership = true),
            WorldTrackSpec("many_scene_c0", "many_scene_c", 0, 40_000, 520.0, 60.0, 520.0, 60.0, staticSceneMembership = true),
            WorldTrackSpec("many_scene_c1", "many_scene_c", 50_000, 90_000, 520.0, 60.0, 520.0, 60.0, staticSceneMembership = true),
        )
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(specs), WorldStateSyntheticFixture.configuration(maximum = 20, topologies = 8))
        val allGeneratedBodyCountsRetained = (0..8).all { count -> result.worldAlternatives.any { it.bodyCount == count } }
        assertEquals(WorldStateStatus.RESOURCE_LIMITED, result.status)
        assertFalse(result.semanticCoverage.coverageComplete)
        assertTrue(allGeneratedBodyCountsRetained || !result.semanticCoverage.coverageComplete)
        assertTrue(result.diagnostics.contains("INCOMPLETE_HYPOTHESIS_COVERAGE"))
        assertTrue(result.semanticCoverage.generatedSemanticClasses.contains("WORLD_BODY_COUNT:5"))
        assertTrue("body-count five is either retained or explicitly pruned", result.semanticCoverage.retainedSemanticClasses.contains("WORLD_BODY_COUNT:5") ||
            result.semanticCoverage.prunedSemanticClasses.contains("WORLD_BODY_COUNT:5"))
    }

    @Test fun `bounded reconnection coverage retains representative reconnection classes with explicit provenance`() {
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(symmetricOcclusionSpecs()),
            WorldStateSyntheticFixture.configuration(maximum = 20, topologies = 8, gapUs = 600_000))
        val reconnectionCounts = result.worldAlternatives.map { world ->
            result.identityTopologies.single { it.topologyId == world.identityTopologyId }.selectedIdentityLinkIds.size
        }.toSet()
        assertTrue(0 in reconnectionCounts)
        assertTrue(reconnectionCounts.any { it > 0 })
        assertTrue(result.semanticCoverage.retainedSemanticClasses.any { it.startsWith("WORLD_RECONNECTION:PRESENT") })
        assertTrue(result.pruningRecords.all { it.semanticSignature.isNotBlank() && it.semanticClasses.isNotEmpty() })
    }

    @Test fun `bounded coverage retains a complete body association for an admitted reconnection topology`() {
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(symmetricOcclusionSpecs()),
            WorldStateSyntheticFixture.configuration(maximum = 20, topologies = 8, gapUs = 600_000))
        val topologies = result.identityTopologies.associateBy { it.topologyId }
        assertTrue(result.worldAlternatives.any { world ->
            val topology = requireNotNull(topologies[world.identityTopologyId])
            val connectedGroups = topology.segmentToAnonymousBodyId.entries.groupBy({ it.value }, { it.key }).values.filter { it.size > 1 }
            connectedGroups.isNotEmpty() && connectedGroups.all { group -> group.all { it in world.bodySegmentIdsTreatedAsBodies } }
        })
        assertTrue(result.semanticCoverage.retainedSemanticClasses.contains("ROLE_RECONNECTION:COMPLETE_BODY_ASSOCIATION"))
    }

    @Test fun `exact semantic duplicate provenance does not consume coverage slots`() {
        val specs = listOf(
            WorldTrackSpec("same0", "same", 0, 40_000, 100.0, 200.0, 102.0, 200.0, staticSceneMembership = false),
            WorldTrackSpec("same1", "same", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0, staticSceneMembership = false),
        )
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(specs), WorldStateSyntheticFixture.configuration(maximum = 32))
        assertTrue(result.semanticCoverage.generatedSemanticClasses.containsAll(result.semanticCoverage.retainedSemanticClasses))
        assertTrue(result.pruningRecords.filter { it.reason == "EXACT_SEMANTIC_DUPLICATE_COLLAPSED" }.all { it.deterministicRank == 0 })
    }

    @Test fun `coverage provenance is anonymous label and insertion order invariant`() {
        val specs = WorldStateSyntheticFixture.defaultSpecs()
        val first = infer(specs)
        val relabeled = infer(specs.reversed().map { value -> value.copy(trackId = "opaque_${value.trackId}") })
        assertEquals(first.semanticCoverage, relabeled.semanticCoverage)
        assertEquals(first.pruningRecords.map { it.reason to it.semanticClasses }, relabeled.pruningRecords.map { it.reason to it.semanticClasses })
    }

    @Test fun `sufficient budget reports complete semantic coverage`() {
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration(maximum = 128, topologies = 32))
        assertEquals(WorldStateStatus.BOUNDED_MIXTURE, result.status)
        assertTrue(result.semanticCoverage.coverageComplete)
        assertFalse(result.diagnostics.contains("INCOMPLETE_HYPOTHESIS_COVERAGE"))
    }

    @Test fun `inadequate reconnection evidence is not preserved merely for coverage`() {
        val specs = listOf(
            WorldTrackSpec("pre0", "pre", 0, 40_000, 100.0, 200.0, 102.0, 200.0),
            WorldTrackSpec("pre1", "pre", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0),
            WorldTrackSpec("post0", "post", 900_000, 940_000, 110.0, 200.0, 112.0, 200.0),
            WorldTrackSpec("post1", "post", 950_000, 990_000, 112.5, 200.0, 114.5, 200.0),
        )
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(specs),
            WorldStateSyntheticFixture.configuration(maximum = 64, topologies = 16, gapUs = 200_000))
        assertTrue(result.identityLinks.isEmpty())
        assertTrue(result.identityTopologies.all { it.selectedIdentityLinkIds.isEmpty() })
    }

    @Test fun `insufficient local support refuses fake bodies`() {
        val result = WorldStateInference.infer(WorldStateSyntheticFixture.handoff(), WorldStateSyntheticFixture.configuration(minimumObservations = 3))
        assertEquals(WorldStateStatus.INSUFFICIENT_DATA, result.status)
        assertTrue(result.bodyHypotheses.isEmpty())
        assertTrue(result.diagnostics.contains("NO_TRACK_FRAGMENT_MEETS_DECLARED_SUPPORT"))
    }

    @Test fun `no semantic class or later gate physics exists in world contracts`() {
        val names = CameraConditionedWorldState::class.java.declaredFields.map { it.name }.joinToString(" ").lowercase()
        assertFalse(names.contains("classlabel"))
        assertFalse(names.contains("mass"))
        assertFalse(names.contains("contact"))
        assertFalse(names.contains("collision"))
        assertNotEquals("probability", WorldWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY.name.lowercase())
    }

    private fun infer(specs: List<WorldTrackSpec>) = WorldStateInference.infer(
        WorldStateSyntheticFixture.handoff(specs), WorldStateSyntheticFixture.configuration(maximum = 128, topologies = 32),
    )

    private fun assertPermutationInvariant(specs: List<WorldTrackSpec>, rename: Map<String, String>) {
        val baseline = infer(specs)
        val relabeled = infer(specs.map { value -> value.copy(trackId = requireNotNull(rename[value.trackId])) })
        assertEquals("anonymous label scientific projection", scientificProjection(baseline), scientificProjection(relabeled))
    }

    /**
     * Removes raw observation/fragment/body identifiers while retaining the observable support,
     * topology partition, role partition, scores, and uncertainty-bearing state semantics.
     */
    private fun scientificProjection(result: CameraConditionedWorldState): List<String> {
        val bodyKeys = result.bodyHypotheses.associate { body -> body.bodySegmentId to bodyScientificKey(body) }
        val topologyKeys = result.identityTopologies.associate { topology ->
            topology.topologyId to topology.segmentToAnonymousBodyId.entries.groupBy({ it.value }, { requireNotNull(bodyKeys[it.key]) }).values
                .map { group -> group.sorted().joinToString("+") }.sorted().joinToString("/")
        }
        return result.worldAlternatives.map { world -> listOf(
            world.cameraHypothesisId,
            world.cameraModelKind.name,
            world.bodyCount.toString(),
            requireNotNull(topologyKeys[world.identityTopologyId]),
            world.bodySegmentIdsTreatedAsBodies.map { requireNotNull(bodyKeys[it]) }.sorted().joinToString(","),
            world.bodySegmentIdsTreatedAsNuisance.map { requireNotNull(bodyKeys[it]) }.sorted().joinToString(","),
            scientificNumber(world.relativeScore),
            world.identifiability.name,
            world.modelAdequacy,
        ).joinToString("|") }.sorted() + listOf("coverage:${result.semanticCoverage.coverageComplete}:${result.semanticCoverage.retainedSemanticClasses.joinToString(",")}")
    }

    private fun bodyScientificKey(body: AnonymousBodyWorldHypothesis): String = buildList {
        add(body.firstPresentationTimeUs.toString()); add(body.lastPresentationTimeUs.toString()); add(body.deformationState.name)
        add(body.roleAlternatives.sortedBy { it.role.name }.joinToString(",") { "${it.role.name}:${scientificNumber(it.relativeScore)}" })
        add(body.conditionalStates.sortedWith(compareBy(ConditionalBodyState::cameraHypothesisId, ConditionalBodyState::presentationTimeUs)).joinToString(";") { state ->
            listOf(state.cameraHypothesisId, state.presentationTimeUs, state.existence.name, state.visibility.name, state.locationObserved,
                scientificNumber(state.centerSensorPixel?.x), scientificNumber(state.centerSensorPixel?.y),
                state.locationCovariancePx2?.flatten()?.joinToString(",") { scientificNumber(it) },
                scientificNumber(state.residualImageVelocityPxPerSecond?.x), scientificNumber(state.residualImageVelocityPxPerSecond?.y),
                state.stateEvidenceSemantics.name, state.depthState.name, scientificNumber(state.relativeInverseDepth)).joinToString(":")
        })
    }.joinToString("|")

    private fun scientificNumber(value: Double?): String = value?.let { (kotlin.math.round(it * 1_000_000_000.0) / 1_000_000_000.0).toString() } ?: "null"

    private fun symmetricOcclusionSpecs() = listOf(
        WorldTrackSpec("pa0", "pre_a", 0, 40_000, 100.0, 200.0, 102.0, 200.0),
        WorldTrackSpec("pa1", "pre_a", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0),
        WorldTrackSpec("pb0", "pre_b", 0, 40_000, 100.0, 200.0, 102.0, 200.0),
        WorldTrackSpec("pb1", "pre_b", 50_000, 90_000, 102.5, 200.0, 104.5, 200.0),
        WorldTrackSpec("px0", "post_x", 200_000, 240_000, 108.0, 200.0, 110.0, 200.0),
        WorldTrackSpec("px1", "post_x", 250_000, 290_000, 110.5, 200.0, 112.5, 200.0),
        WorldTrackSpec("py0", "post_y", 200_000, 240_000, 108.0, 200.0, 110.0, 200.0),
        WorldTrackSpec("py1", "post_y", 250_000, 290_000, 110.5, 200.0, 112.5, 200.0),
    )
}
