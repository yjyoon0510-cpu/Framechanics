package org.framechanics.app.worldstate

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt
import java.security.MessageDigest
import org.framechanics.app.camera.CameraAlternativeForPerception
import org.framechanics.app.camera.CameraConditionedObservationHypothesis
import org.framechanics.app.camera.CameraMotionModelKind
import org.framechanics.app.camera.CameraPerceptionHandoff
import org.framechanics.app.camera.Vector2
import org.framechanics.app.uncertainty.DiscreteHypothesisCoordinator
import org.framechanics.app.uncertainty.DiscreteWeightSemantics
import org.framechanics.app.uncertainty.ScientificHypothesisAlternative
import org.framechanics.app.uncertainty.ScientificHypothesisSet
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bounded delayed-hypothesis graph over camera-conditioned local observations. This is an
 * image-domain latent-body model, not semantic detection and not physical trajectory inference.
 */
object WorldStateInference {
    fun infer(handoff: CameraPerceptionHandoff, configuration: WorldStateConfiguration): CameraConditionedWorldState {
        val started = System.nanoTime()
        val invalid = validate(handoff, configuration)
        if (invalid.isNotEmpty()) return emptyResult(handoff, configuration, WorldStateStatus.INVALID_INPUT, invalid, started)
        if (handoff.observations.isEmpty()) return emptyResult(handoff, configuration, WorldStateStatus.INSUFFICIENT_DATA, listOf("INSUFFICIENT_VISUAL_FEATURES"), started)
        val observations = handoff.observations.mapIndexed(::toObservation)
        // Raw fragment IDs are evidence-provenance references.  They must not choose the
        // scientific order in which bounded topology/role alternatives are enumerated.
        val fragments = observations.groupBy(LocalVisualObservation::trackFragmentId).entries
            .sortedBy { fragmentScientificKey(it.value) }
            .map { (id, rows) -> toFragment(id, rows) }
        val supported = fragments.filter { it.orderedObservationIds.size >= configuration.minimumObservationsPerTrackFragment }
        if (supported.isEmpty()) return emptyResult(handoff, configuration, WorldStateStatus.INSUFFICIENT_DATA,
            listOf("NO_TRACK_FRAGMENT_MEETS_DECLARED_SUPPORT", "TRACK_LOSS_IS_NOT_BODY_DEATH"), started, observations, fragments)
        val observationById = observations.associateBy(LocalVisualObservation::observationId)
        val rayTransform = RayTransform.parse(handoff.calibratedRayTransformPayloadJson)
        val initialBodies = supported.mapIndexed { index, fragment ->
            bodyFromFragment("body_segment_${index.toString().padStart(4, '0')}", fragment, observationById, handoff, rayTransform, configuration)
        }
        val mergeAwareBodies = markSplitMerge(initialBodies, configuration)
        val links = buildIdentityLinks(mergeAwareBodies, configuration)
        val bodies = addGapPredictions(mergeAwareBodies, links)
        val topologyGeneration = generateTopologies(bodies, links, handoff, configuration)
        val roleGeneration = generateWorldAlternatives(bodies, topologyGeneration.retained, handoff, configuration)
        // Pruned candidates can be numerous even though their retained
        // scientific classes are bounded. Preserve exact class/count/provenance
        // accounting without serializing a separate copy of the same
        // stage/class/lineage explanation for every discarded representative.
        val allPruning = compactPruning(topologyGeneration.pruned + roleGeneration.pruned)
        val semanticCoverage = mergeCoverage(configuration.maximumWorldHypotheses, topologyGeneration.coverage, roleGeneration.coverage)
        val topologies = markPermutationSymmetry(topologyGeneration.retained)
        val alternatives = roleGeneration.retained.map { alternative ->
            val topology = topologies.single { it.topologyId == alternative.identityTopologyId }
            alternative.copy(identifiability = when {
                topology.identifiability == WorldIdentifiability.NOT_IDENTIFIABLE -> WorldIdentifiability.NOT_IDENTIFIABLE
                alternative.bodySegmentIdsTreatedAsBodies.size != bodies.size -> WorldIdentifiability.MODEL_DEPENDENT
                else -> WorldIdentifiability.WEAKLY_IDENTIFIABLE
            })
        }
        // Validate discrete semantics centrally; relative scores can never resolve this mixture.
        val coordination = if (alternatives.isEmpty()) null else DiscreteHypothesisCoordinator.coordinate(ScientificHypothesisSet(
            "world_state:${handoff.sourceCameraProductNodeId}", alternatives.map { alternative -> ScientificHypothesisAlternative(
                alternative.worldHypothesisId, alternative.cameraModelKind.name, alternative.identityTopologyId, alternative.relativeScore,
                null, alternative.dependencyGroupIds, alternative.lineageNodeIds, emptyList(), true,
            ) }, DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, false, null,
        ))
        val counts = alternatives.groupBy { it.bodyCount to it.cameraHypothesisId }.map { (key, values) ->
            BodyCountAlternative(key.first, key.second, values.map { it.identityTopologyId }.distinct().sorted(), values.maxOf { it.relativeScore },
                WorldWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
                if (alternatives.map { it.bodyCount }.distinct().size == 1) WorldIdentifiability.WEAKLY_IDENTIFIABLE else WorldIdentifiability.NOT_IDENTIFIABLE)
        }.sortedWith(compareBy(BodyCountAlternative::count, BodyCountAlternative::cameraHypothesisId))
        val minCount = counts.minOfOrNull(BodyCountAlternative::count) ?: 0
        val maxCount = counts.maxOfOrNull(BodyCountAlternative::count) ?: bodies.size
        val modelInadequate = handoff.cameraAlternatives.any { it.modelKind in setOf(CameraMotionModelKind.MODEL_INADEQUATE, CameraMotionModelKind.UNKNOWN_VENDOR_STABILIZATION) }
        val status = when {
            alternatives.isEmpty() -> WorldStateStatus.INSUFFICIENT_DATA
            !semanticCoverage.coverageComplete -> WorldStateStatus.RESOURCE_LIMITED
            modelInadequate && alternatives.all { it.cameraModelKind in setOf(CameraMotionModelKind.MODEL_INADEQUATE, CameraMotionModelKind.UNKNOWN_VENDOR_STABILIZATION) } -> WorldStateStatus.MODEL_INADEQUATE
            else -> WorldStateStatus.BOUNDED_MIXTURE
        }
        val runtime = System.nanoTime() - started
        return CameraConditionedWorldState(
            status, observations, handoff.jointLocalizationCovariancePx2, fragments, bodies, links, topologies,
            minCount, maxCount, if (minCount == maxCount) WorldIdentifiability.WEAKLY_IDENTIFIABLE else WorldIdentifiability.NOT_IDENTIFIABLE,
            counts, alternatives, allPruning,
            buildList {
                add("BODIES_ARE_LATENT_ROLE_ALTERNATIVES_NOT_DETECTIONS")
                add("ALL_CAMERA_HYPOTHESES_PRESERVED")
                add("CAMERA_RESIDUALS_NOT_SILENTLY_CLASSIFIED_AS_BODIES")
                add("PROJECTED_OVERLAP_HAS_NO_CONTACT_SEMANTICS")
                add("RELATIVE_SCORES_ARE_NOT_PROBABILITIES")
                add("TRACK_LOSS_IS_NOT_BODY_DEATH")
                if (coordination != null) addAll(coordination.diagnostics)
                if (modelInadequate) add("CAMERA_MODEL_INADEQUACY_PROPAGATED")
                if (minCount != maxCount) add("BODY_COUNT_UNCERTAIN")
                if (topologies.any { it.identifiability == WorldIdentifiability.NOT_IDENTIFIABLE }) add("IDENTITY_NOT_IDENTIFIABLE")
                if (!semanticCoverage.coverageComplete) {
                    add("RESOURCE_LIMITED")
                    add("INCOMPLETE_HYPOTHESIS_COVERAGE")
                    add("RETAINED_WORLD_ALTERNATIVES_ARE_NONEXHAUSTIVE_REPRESENTATIVES")
                }
            }.distinct(),
            WorldStatePerformance(observations.size, fragments.size, bodies.size, roleGeneration.generated + topologyGeneration.generated,
                alternatives.size, allPruning.sumOf(WorldHypothesisPruningRecord::representedCandidateCount),
                estimateBytes(observations.size, fragments.size, bodies.size, alternatives.size), runtime),
            handoff.timingReferencePayloadJson, handoff.rollingShutterState, handoff.exposureBlurState,
            handoff.dependencyGroupIds, (handoff.provenanceNodeIds + handoff.sourceCameraProductNodeId).distinct(),
            semanticCoverage = semanticCoverage,
        )
    }

    private fun validate(handoff: CameraPerceptionHandoff, configuration: WorldStateConfiguration): List<String> = buildList {
        if (handoff.sourceCameraProductNodeId.isBlank() || handoff.sourceCameraProductSha256.isBlank()) add("CAMERA_HANDOFF_LINEAGE_MISSING")
        // A lineage-bound v2 camera refusal deliberately has neither numeric camera alternatives
        // nor camera-conditioned observations.  That is insufficient physical evidence, not a
        // malformed world request.  If observations are present, however, omitting their camera
        // alternatives remains invalid because it would invite an implicit camera correction.
        if (handoff.cameraAlternatives.isEmpty() && handoff.observations.isNotEmpty()) add("CAMERA_HYPOTHESES_MISSING")
        if (handoff.observations.map { it.observationId }.toSet().size != handoff.observations.size) add("DUPLICATE_CAMERA_OBSERVATION_ID")
        if (handoff.cameraAlternatives.map { it.hypothesisId }.toSet().size != handoff.cameraAlternatives.size) add("DUPLICATE_CAMERA_HYPOTHESIS_ID")
        if (configuration.maximumWorldHypotheses < handoff.cameraAlternatives.size) add("WORLD_HYPOTHESIS_LIMIT_CANNOT_PRESERVE_EVERY_CAMERA_ALTERNATIVE")
        if (handoff.observations.size > configuration.maximumWorkingObservations) add("OBSERVATION_RESOURCE_LIMIT_EXCEEDED")
        if (configuration.maximumWorldHypotheses < 2 || configuration.maximumIdentityTopologiesPerCamera < 2 || configuration.minimumObservationsPerTrackFragment < 1 ||
            configuration.maximumReconnectionGapUs < 0 || !configuration.associationSquaredMahalanobisLimit.isFinite() || configuration.associationSquaredMahalanobisLimit <= 0.0 || configuration.maximumWorkingObservations < 1) add("INVALID_WORLD_STATE_CONFIGURATION")
        val dimension = handoff.observations.size * 2
        if (handoff.jointLocalizationCovariancePx2.size != dimension || handoff.jointLocalizationCovariancePx2.any { it.size != dimension }) add("LOCALIZATION_COVARIANCE_SHAPE_MISMATCH")
        if (handoff.observations.any { it.dependencyGroupIds.isEmpty() || it.lineageNodeIds.isEmpty() || it.toPresentationTimeUs <= it.fromPresentationTimeUs }) add("OBSERVATION_TIMING_DEPENDENCY_OR_LINEAGE_INVALID")
        if (handoff.cameraAlternatives.any { it.weightSemantics != "RELATIVE_SCORE_NOT_PROBABILITY" }) add("UNSUPPORTED_CAMERA_WEIGHT_SEMANTICS")
    }.distinct()

    private fun toObservation(index: Int, source: CameraConditionedObservationHypothesis) = LocalVisualObservation(
        source.observationId, VisualEvidenceKind.SPARSE_FEATURE_DISPLACEMENT, source.trackFragmentId, source.fromPresentationTimeUs, source.toPresentationTimeUs,
        source.fromSensorPixel, source.toSensorPixel, listOf(2 * index, 2 * index + 1), null, null, null, source.blurExtentPx,
        when {
            source.appearanceCorrespondenceAmbiguous -> VisualQuality.CORRESPONDENCE_AMBIGUOUS
            (source.blurExtentPx ?: 0.0) > 0.0 -> VisualQuality.DEGRADED_BLUR
            else -> VisualQuality.GOOD
        },
        source.relativeInverseDepth, source.inverseDepthIsMetric, source.staticSceneMembershipHypothesis, source.dependencyGroupIds, source.lineageNodeIds,
    )

    private fun toFragment(id: String, rows: List<LocalVisualObservation>): LocalTrackFragment {
        val sorted = rows.sortedWith(compareBy(LocalVisualObservation::fromPresentationTimeUs, LocalVisualObservation::toPresentationTimeUs)
            .thenBy(::observationScientificKey))
        val velocities = sorted.map { row ->
            val dt = (row.toPresentationTimeUs - row.fromPresentationTimeUs) / 1_000_000.0
            Vector2((row.toSensorPixel.x - row.fromSensorPixel.x) / dt, (row.toSensorPixel.y - row.fromSensorPixel.y) / dt)
        }
        return LocalTrackFragment(id, sorted.map { it.observationId }, sorted.first().fromPresentationTimeUs, sorted.last().toPresentationTimeUs,
            Vector2(velocities.map { it.x }.sorted()[velocities.size / 2], velocities.map { it.y }.sorted()[velocities.size / 2]),
            listOf(TerminationAlternative.EVIDENCE_LOST, TerminationAlternative.FULLY_OCCLUDED, TerminationAlternative.EXITED_FRAME, TerminationAlternative.RECORDING_ENDED),
            when {
                sorted.any { it.quality == VisualQuality.CORRESPONDENCE_AMBIGUOUS } -> VisualQuality.CORRESPONDENCE_AMBIGUOUS
                sorted.any { it.quality != VisualQuality.GOOD } -> VisualQuality.DEGRADED_BLUR
                else -> VisualQuality.GOOD
            },
            sorted.flatMap { it.dependencyGroupIds }.distinct(), sorted.flatMap { it.lineageNodeIds }.distinct())
    }

    private fun bodyFromFragment(
        id: String, fragment: LocalTrackFragment, observations: Map<String, LocalVisualObservation>, handoff: CameraPerceptionHandoff,
        rayTransform: RayTransform?, configuration: WorldStateConfiguration,
    ): AnonymousBodyWorldHypothesis {
        val rows = fragment.orderedObservationIds.map { requireNotNull(observations[it]) }
        val states = handoff.cameraAlternatives.flatMap { camera -> rows.map { row -> state(camera, row, handoff, rayTransform, configuration) } }
        val roles = aggregateRoles(states, rows)
        val hasMultipleMotions = states.mapNotNull { it.residualImageVelocityPxPerSecond }.let { velocities ->
            velocities.zipWithNext().any { (a, b) -> abs(a.x - b.x) + abs(a.y - b.y) > 0.0 }
        }
        return AnonymousBodyWorldHypothesis(
            id, listOf(fragment.trackFragmentId), rows.map { it.observationId }, fragment.firstPresentationTimeUs, fragment.lastPresentationTimeUs, states, roles,
            listOf(BirthAlternative.ENTERED_FRAME, BirthAlternative.NEWLY_VISIBLE, BirthAlternative.NEWLY_MOVING, BirthAlternative.PREVIOUSLY_UNRESOLVED, BirthAlternative.OBSERVATION_FRAGMENT, BirthAlternative.UNKNOWN_ORIGIN),
            fragment.terminationAlternatives, if (hasMultipleMotions) DeformationState.DEFORMATION_VERSUS_MULTIPLE_BODIES_UNRESOLVED else DeformationState.NOT_OBSERVABLE,
            if (roles.count { it.role in bodyRoles } == 1 && roles.none { it.role in nuisanceRoles }) WorldIdentifiability.WEAKLY_IDENTIFIABLE else WorldIdentifiability.NOT_IDENTIFIABLE,
            fragment.dependencyGroupIds, fragment.lineageNodeIds,
        )
    }

    private fun state(
        camera: CameraAlternativeForPerception, row: LocalVisualObservation, handoff: CameraPerceptionHandoff, rayTransform: RayTransform?, configuration: WorldStateConfiguration,
    ): ConditionalBodyState {
        val dt = (row.toPresentationTimeUs - row.fromPresentationTimeUs) / 1_000_000.0
        val observedVelocity = Vector2((row.toSensorPixel.x - row.fromSensorPixel.x) / dt, (row.toSensorPixel.y - row.fromSensorPixel.y) / dt)
        val predicted = rayTransform?.predict(camera, row, dt)
        val residual = predicted?.let { Vector2(observedVelocity.x - it.x, observedVelocity.y - it.y) }
        val covariance = covarianceFor(row, handoff)
        val residualDisplacement = residual?.let { Vector2(it.x * dt, it.y * dt) }
        val mahalanobis = residualDisplacement?.let { squaredMahalanobis(it, covariance) }
        val visibility = when {
            camera.modelKind in setOf(CameraMotionModelKind.MODEL_INADEQUATE, CameraMotionModelKind.UNKNOWN_VENDOR_STABILIZATION) -> WorldVisibility.VISIBILITY_NOT_IDENTIFIABLE
            mahalanobis == null -> WorldVisibility.IDENTITY_AMBIGUOUS
            else -> WorldVisibility.VISIBLE
        }
        return ConditionalBodyState(camera.hypothesisId, row.toPresentationTimeUs, ExistenceEvidence.BODY_EXISTENCE_NOT_IDENTIFIABLE, visibility, true,
            row.toSensorPixel, covariance, residual, StateEvidenceSemantics.DIRECT_IMAGE_OBSERVATION,
            when {
                row.relativeInverseDepth == null -> DepthEvidenceState.UNKNOWN_DEPTH
                row.inverseDepthIsMetric -> DepthEvidenceState.METRIC_DEPTH_CONDITIONAL
                else -> DepthEvidenceState.RELATIVE_DEPTH_LAYER
            }, row.relativeInverseDepth, listOf(row.observationId),
            buildList {
                add("LOCATION_IS_IMAGE_OBSERVATION_NOT_WORLD_POSITION")
                if (row.quality == VisualQuality.CORRESPONDENCE_AMBIGUOUS) add("APPEARANCE_CORRESPONDENCE_AMBIGUOUS")
                if (predicted == null) add("CAMERA_CONDITIONAL_RESIDUAL_NOT_IDENTIFIABLE")
                if (mahalanobis != null && mahalanobis <= configuration.associationSquaredMahalanobisLimit) add("RESIDUAL_COMPATIBLE_WITH_CAMERA_OR_STATIONARY_SCENE")
                if (mahalanobis != null && mahalanobis > configuration.associationSquaredMahalanobisLimit) add("RESIDUAL_INCOMPATIBLE_WITH_THIS_CAMERA_STATIC_SCENE_MODEL")
            })
    }

    private fun aggregateRoles(states: List<ConditionalBodyState>, rows: List<LocalVisualObservation>): List<RelativeRoleAlternative> {
        val unresolved = states.any { it.residualImageVelocityPxPerSecond == null || it.visibility == WorldVisibility.VISIBILITY_NOT_IDENTIFIABLE }
        val staticMembership = rows.all(LocalVisualObservation::staticSceneMembershipHypothesis)
        return buildList {
            if (staticMembership) {
                add(RelativeRoleAlternative(AnonymousRole.DOMINANT_SCENE, 1.0, listOf("STATIC_SCENE_MEMBERSHIP_CONDITIONAL")))
                add(RelativeRoleAlternative(AnonymousRole.BACKGROUND_STRUCTURE, 1.0, listOf("CAMERA_CONDITIONED_LOW_RESIDUAL_POSSIBLE")))
            }
            add(RelativeRoleAlternative(AnonymousRole.ANONYMOUS_BODY_CANDIDATE, if (staticMembership) 0.5 else 1.0, listOf("PHYSICAL_BODY_REMAINS_LATENT_ALTERNATIVE")))
            add(RelativeRoleAlternative(AnonymousRole.STATIONARY_BODY_CANDIDATE, if (staticMembership) 0.5 else 1.0, listOf("MOTION_NOT_REQUIRED_FOR_EXISTENCE")))
            add(RelativeRoleAlternative(AnonymousRole.NUISANCE_MOTION, 1.0, listOf("COHERENT_MOTION_NOT_SUFFICIENT_FOR_BODY")))
            add(RelativeRoleAlternative(AnonymousRole.TRANSIENT_ARTIFACT, 0.5, listOf("CORRESPONDENCE_OR_COMPRESSION_ALTERNATIVE")))
            if (unresolved) add(RelativeRoleAlternative(AnonymousRole.UNRESOLVED_MOVING_REGION, 1.0, listOf("CAMERA_BODY_PARALLAX_STABILIZATION_OR_MODEL_AMBIGUITY")))
        }
    }

    private fun markSplitMerge(bodies: List<AnonymousBodyWorldHypothesis>, configuration: WorldStateConfiguration): List<AnonymousBodyWorldHypothesis> = bodies.map { body ->
        body.copy(conditionalStates = body.conditionalStates.map { state ->
            if (!state.locationObserved || state.centerSensorPixel == null || state.locationCovariancePx2 == null) return@map state
            val overlapping = bodies.filter { other -> other.bodySegmentId != body.bodySegmentId }.flatMap { it.conditionalStates }.any { other ->
                if (!other.locationObserved || other.cameraHypothesisId != state.cameraHypothesisId || other.presentationTimeUs != state.presentationTimeUs || other.centerSensorPixel == null || other.locationCovariancePx2 == null) false
                else squaredMahalanobis(Vector2(other.centerSensorPixel.x - state.centerSensorPixel.x, other.centerSensorPixel.y - state.centerSensorPixel.y),
                    addCovariance(state.locationCovariancePx2, other.locationCovariancePx2, 0L))?.let { it <= configuration.associationSquaredMahalanobisLimit } == true
            }
            if (overlapping) state.copy(visibility = WorldVisibility.MERGED_OBSERVATION,
                diagnostics = state.diagnostics + listOf("SEVERAL_BODY_SEGMENTS_MAY_SUPPORT_ONE_PROJECTED_OBSERVATION", "PROJECTED_MERGE_IS_NOT_PHYSICAL_CONTACT")) else state
        })
    }

    private fun addGapPredictions(bodies: List<AnonymousBodyWorldHypothesis>, links: List<IdentityLinkAlternative>): List<AnonymousBodyWorldHypothesis> = bodies.map { body ->
        val outgoing = links.filter { it.predecessorSegmentId == body.bodySegmentId }
        val predictions = outgoing.mapNotNull { link ->
            val source = body.conditionalStates.filter { it.locationObserved && link.linkId.endsWith(it.cameraHypothesisId) }.maxByOrNull { it.presentationTimeUs } ?: return@mapNotNull null
            val center = source.centerSensorPixel ?: return@mapNotNull null
            val velocity = source.residualImageVelocityPxPerSecond ?: return@mapNotNull null
            val covariance = source.locationCovariancePx2 ?: return@mapNotNull null
            val halfGapSeconds = link.gapUs / 2_000_000.0
            val grown = List(2) { row -> List(2) { column ->
                covariance[row][column] + abs(covariance[row][column]) * (1.0 + halfGapSeconds * halfGapSeconds)
            } }
            ConditionalBodyState(source.cameraHypothesisId, source.presentationTimeUs + link.gapUs / 2, ExistenceEvidence.BODY_EXISTS_CONDITIONALLY,
                WorldVisibility.FULLY_OCCLUDED, false, Vector2(center.x + velocity.x * halfGapSeconds, center.y + velocity.y * halfGapSeconds), grown,
                velocity, StateEvidenceSemantics.OCCLUSION_PREDICTION, source.depthState, source.relativeInverseDepth, emptyList(),
                listOf("NO_VISIBLE_MEASUREMENT_DURING_OCCLUSION", "PREDICTION_UNCERTAINTY_GROWS_WITH_GAP", "OCCLUSION_EXIT_AND_EVIDENCE_LOSS_REMAIN_ALTERNATIVES"))
        }
        body.copy(conditionalStates = (body.conditionalStates + predictions).sortedWith(compareBy(ConditionalBodyState::cameraHypothesisId, ConditionalBodyState::presentationTimeUs)))
    }

    private fun covarianceFor(row: LocalVisualObservation, handoff: CameraPerceptionHandoff): List<List<Double>> {
        val i = row.covarianceComponentIndices
        return listOf(listOf(handoff.jointLocalizationCovariancePx2[i[0]][i[0]], handoff.jointLocalizationCovariancePx2[i[0]][i[1]]),
            listOf(handoff.jointLocalizationCovariancePx2[i[1]][i[0]], handoff.jointLocalizationCovariancePx2[i[1]][i[1]]))
    }

    private fun squaredMahalanobis(value: Vector2, covariance: List<List<Double>>): Double? {
        val determinant = covariance[0][0] * covariance[1][1] - covariance[0][1] * covariance[1][0]
        if (!determinant.isFinite() || determinant <= 0.0) return null
        val inverse00 = covariance[1][1] / determinant; val inverse01 = -covariance[0][1] / determinant; val inverse11 = covariance[0][0] / determinant
        return value.x * (inverse00 * value.x + inverse01 * value.y) + value.y * (inverse01 * value.x + inverse11 * value.y)
    }

    private data class Generation<T>(
        val retained: List<T>,
        val pruned: List<WorldHypothesisPruningRecord>,
        val generated: Int,
        val coverage: WorldSemanticCoverage,
    )

    private fun buildIdentityLinks(bodies: List<AnonymousBodyWorldHypothesis>, configuration: WorldStateConfiguration): List<IdentityLinkAlternative> {
        val links = mutableListOf<IdentityLinkAlternative>()
        val bodiesById = bodies.associateBy(AnonymousBodyWorldHypothesis::bodySegmentId)
        bodies.forEach { predecessor -> bodies.forEach { successor ->
            if (predecessor.bodySegmentId == successor.bodySegmentId || successor.firstPresentationTimeUs <= predecessor.lastPresentationTimeUs) return@forEach
            val pre = predecessor.conditionalStates.filter { it.locationObserved }.maxByOrNull { it.presentationTimeUs } ?: return@forEach
            val post = successor.conditionalStates.filter { it.locationObserved && it.cameraHypothesisId == pre.cameraHypothesisId }.minByOrNull { it.presentationTimeUs } ?: return@forEach
            // Conditional states are located at the *end* of their observation interval.  The
            // association propagation interval must use those same timestamps; mixing a
            // successor fragment's start time with its end-position tests a different state
            // and can silently remove valid occlusion reconnections.
            val gap = post.presentationTimeUs - pre.presentationTimeUs
            if (gap <= 0L || gap > configuration.maximumReconnectionGapUs) return@forEach
            val velocity = pre.residualImageVelocityPxPerSecond ?: return@forEach
            val expected = Vector2(requireNotNull(pre.centerSensorPixel).x + velocity.x * gap / 1_000_000.0, pre.centerSensorPixel.y + velocity.y * gap / 1_000_000.0)
            val delta = Vector2(requireNotNull(post.centerSensorPixel).x - expected.x, post.centerSensorPixel.y - expected.y)
            val covariance = addCovariance(requireNotNull(pre.locationCovariancePx2), requireNotNull(post.locationCovariancePx2), gap)
            val distance = squaredMahalanobis(delta, covariance)
            val continuityCompatible = distance != null && distance <= configuration.associationSquaredMahalanobisLimit
            val appearanceAmbiguous = predecessor.conditionalStates.any { "APPEARANCE_CORRESPONDENCE_AMBIGUOUS" in it.diagnostics } &&
                successor.conditionalStates.any { "APPEARANCE_CORRESPONDENCE_AMBIGUOUS" in it.diagnostics }
            // A motion extrapolation is an association likelihood, not a physical law. During a
            // bounded gap, non-discriminative appearance evidence prevents it from acting as a
            // hard identity exclusion. The admitted alternative remains explicitly unresolved.
            if (continuityCompatible || (appearanceAmbiguous && distance != null)) links += IdentityLinkAlternative(
                "identity_link:${predecessor.bodySegmentId}:${successor.bodySegmentId}:${pre.cameraHypothesisId}", predecessor.bodySegmentId, successor.bodySegmentId,
                gap, distance, if (continuityCompatible) exp(-0.5 * distance) else 0.0,
                if (continuityCompatible) listOf("CAMERA_CONDITIONED_POSITION_AND_VELOCITY_CONTINUITY", "OCCLUSION_LOSS_EXIT_CAUSES_REMAIN_ALTERNATIVES")
                else listOf("APPEARANCE_CORRESPONDENCE_AMBIGUOUS", "MOTION_EXTRAPOLATION_DOES_NOT_EXCLUDE_UNOBSERVED_OCCLUSION_ASSOCIATION"))
        } }
        return links.sortedWith(compareBy<IdentityLinkAlternative> { link -> bodyScientificKey(requireNotNull(bodiesById[link.predecessorSegmentId])) }
            .thenBy { link -> bodyScientificKey(requireNotNull(bodiesById[link.successorSegmentId])) }
            .thenBy(IdentityLinkAlternative::gapUs).thenBy { it.squaredMahalanobisResidual ?: Double.POSITIVE_INFINITY }
            .thenBy { it.linkId.substringAfterLast(':') })
    }

    private fun addCovariance(a: List<List<Double>>, b: List<List<Double>>, gapUs: Long): List<List<Double>> {
        val gapSeconds = gapUs / 1_000_000.0
        // Constant-velocity prediction using displacement covariance as a conservative velocity
        // source; uncertainty never shrinks through an unobserved interval.
        val growth = 1.0 + gapSeconds * gapSeconds
        return List(2) { row -> List(2) { column -> a[row][column] + b[row][column] + abs(a[row][column]) * growth } }
    }

    private fun generateTopologies(
        bodies: List<AnonymousBodyWorldHypothesis>, links: List<IdentityLinkAlternative>, handoff: CameraPerceptionHandoff, configuration: WorldStateConfiguration,
    ): Generation<IdentityTopologyAlternative> {
        val generated = mutableListOf<IdentityTopologyAlternative>()
        val retained = mutableListOf<IdentityTopologyAlternative>()
        val pruned = mutableListOf<WorldHypothesisPruningRecord>()
        val coverages = mutableListOf<WorldSemanticCoverage>()
        val bodiesById = bodies.associateBy(AnonymousBodyWorldHypothesis::bodySegmentId)
        val selectors = SelectorCatalog(bodiesById)
        handoff.cameraAlternatives.forEach { camera ->
            val cameraGenerated = mutableListOf<IdentityTopologyAlternative>()
            val cameraLinks = links.filter { it.linkId.endsWith(camera.hypothesisId) }
            val matchings = mutableListOf<List<IdentityLinkAlternative>>()
            fun visit(index: Int, chosen: List<IdentityLinkAlternative>, usedPre: Set<String>, usedPost: Set<String>) {
                if (index == cameraLinks.size) { matchings += chosen; return }
                visit(index + 1, chosen, usedPre, usedPost)
                val link = cameraLinks[index]
                if (link.predecessorSegmentId !in usedPre && link.successorSegmentId !in usedPost) visit(index + 1, chosen + link, usedPre + link.predecessorSegmentId, usedPost + link.successorSegmentId)
            }
            visit(0, emptyList(), emptySet(), emptySet())
            // Equal canonical link semantics can still be distinct unresolved identity
            // permutations.  Canonical ordering is allowed; collapsing that ambiguity is not.
            matchings.sortedWith { left, right -> selectors.matching(left).compareExact(selectors.matching(right)) }.forEachIndexed { index, selected ->
                val mapping = connectedIdentityMapping(bodies.map { it.bodySegmentId }, selected)
                cameraGenerated += IdentityTopologyAlternative(
                    "topology:${camera.hypothesisId}:$index", camera.hypothesisId, mapping, selected.map { it.linkId }.sorted(), mapping.values.distinct().size,
                    camera.relativeEvidenceScore * selected.fold(1.0) { score, link -> score * link.relativeScore }, WorldWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
                    if (matchings.size > 1) WorldIdentifiability.NOT_IDENTIFIABLE else WorldIdentifiability.WEAKLY_IDENTIFIABLE, null,
                    if (selected.isEmpty()) listOf("NO_RECONNECTION", "EXIT_LOSS_OCCLUSION_NOT_RESOLVED") else listOf("FULLY_OCCLUDED", "EVIDENCE_LOST", "EXIT_REENTRY"),
                    handoff.dependencyGroupIds, (handoff.provenanceNodeIds + handoff.sourceCameraProductNodeId).distinct())
            }
            generated += cameraGenerated
            val cameraPruned = selectSemanticCoverage(
                "IDENTITY_TOPOLOGY", cameraGenerated, configuration.maximumIdentityTopologiesPerCamera,
                { it.relativeScore }, { selectors.topology(it) }, { it.topologyId }, { it.lineageNodeIds },
                { topologyCoverageClasses(it, bodiesById) },
            )
            retained += cameraPruned.retained
            pruned += cameraPruned.pruned
            coverages += cameraPruned.coverage
        }
        return Generation(retained, pruned, generated.size, mergeCoverage(configuration.maximumIdentityTopologiesPerCamera, *coverages.toTypedArray()))
    }

    private fun connectedIdentityMapping(ids: List<String>, links: List<IdentityLinkAlternative>): Map<String, String> {
        val parent = ids.associateWith { it }.toMutableMap()
        val canonicalPosition = ids.withIndex().associate { it.value to it.index }
        fun find(id: String): String { val p = requireNotNull(parent[id]); if (p != id) parent[id] = find(p); return requireNotNull(parent[id]) }
        links.forEach { link ->
            val a = find(link.predecessorSegmentId); val b = find(link.successorSegmentId)
            if (a != b) {
                if (requireNotNull(canonicalPosition[a]) <= requireNotNull(canonicalPosition[b])) parent[b] = a else parent[a] = b
            }
        }
        val roots = ids.map(::find).distinct().withIndex().associate { it.value to "anonymous_body_${it.index.toString().padStart(4, '0')}" }
        return ids.associateWith { requireNotNull(roots[find(it)]) }
    }

    private fun markPermutationSymmetry(values: List<IdentityTopologyAlternative>): List<IdentityTopologyAlternative> {
        val groups = values.groupBy { it.cameraHypothesisId to canonicalTopologyShape(it) }
        return values.map { value ->
            val peers = groups[value.cameraHypothesisId to canonicalTopologyShape(value)].orEmpty()
            if (peers.size > 1 && peers.any { abs(it.relativeScore - value.relativeScore) <= 16.0 * Math.ulp(max(1.0, abs(value.relativeScore))) })
                value.copy(identifiability = WorldIdentifiability.NOT_IDENTIFIABLE, permutationSymmetryGroupId = "permutation:${value.cameraHypothesisId}:${canonicalTopologyShape(value)}") else value
        }
    }
    private fun canonicalTopologyShape(value: IdentityTopologyAlternative) = value.segmentToAnonymousBodyId.values.groupingBy { it }.eachCount().values.sorted().joinToString("-")

    /** Canonical scientific content only: raw observation/fragment/lineage IDs are excluded. */
    /**
     * Semantic comparison deliberately excludes sub-nanopixel floating-point
     * execution noise.  The 1e-9 pixel / score quantum is far below the
     * observation covariance represented by this contract, so it cannot turn
     * a measurement distinction into an equivalence class.
     */
    private fun semanticNumber(value: Double?): String = value?.let {
        (kotlin.math.round(it * 1_000_000_000.0) / 1_000_000_000.0).toString()
    } ?: "null"

    private fun semanticCovariance(value: List<List<Double>>?): String =
        value?.flatten()?.joinToString(",", transform = ::semanticNumber) ?: "null"

    /** Compact persisted provenance; selector equality remains exact and never digest-only. */
    private fun semanticDigest(value: String): String = "sha256:" + MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { byte -> "%02x".format(byte) }

    /**
     * A bounded selector node stores only local emission structure and fixed-width digests.
     * Its lazy legacy stream exists exclusively for exact collision-safe comparison; it is
     * never retained as one recursively concatenated string.
     */
    private class ScientificSelector(
        private val domain: String,
        private val chunks: () -> Sequence<String>,
        private val testFingerprintOverride: String? = null,
    ) {
        val fingerprint: String by lazy { testFingerprintOverride ?: digest(includeDomain = true) }
        val semanticDigest: String by lazy { "sha256:" + digest(includeDomain = false) }

        fun compareExact(other: ScientificSelector): Int {
            val left = CharacterStream(chunks().iterator())
            val right = CharacterStream(other.chunks().iterator())
            while (true) {
                val a = left.next(); val b = right.next()
                if (a == null || b == null) return when {
                    a == null && b == null -> 0
                    a == null -> -1
                    else -> 1
                }
                if (a != b) return a.compareTo(b)
            }
        }

        fun stream(): Sequence<String> = chunks()

        private fun digest(includeDomain: Boolean): String {
            val value = MessageDigest.getInstance("SHA-256")
            if (includeDomain) value.update(("gate3_selector:$domain\u0000").toByteArray(Charsets.UTF_8))
            chunks().forEach { value.update(it.toByteArray(Charsets.UTF_8)) }
            return value.digest().joinToString("") { "%02x".format(it) }
        }
    }

    private class CharacterStream(private val chunks: Iterator<String>) {
        private var current = ""
        private var index = 0
        fun next(): Char? {
            while (index >= current.length) {
                if (!chunks.hasNext()) return null
                current = chunks.next(); index = 0
            }
            return current[index++]
        }
    }

    private fun selector(domain: String, emit: suspend SequenceScope<String>.() -> Unit): ScientificSelector =
        ScientificSelector(domain, { sequence(emit) })

    /** A leaf selector may retain bounded local tokens, but never a recursively joined selector key. */
    private fun fixedSelector(domain: String, chunks: List<String>): ScientificSelector =
        ScientificSelector(domain, { chunks.asSequence() })

    /** Test-only proof that a fingerprint collision cannot become semantic equality or ordering. */
    internal data class SelectorTestComparison(
        val firstFingerprint: String,
        val secondFingerprint: String,
        val exactComparison: Int,
        val firstSemanticDigest: String,
        val secondSemanticDigest: String,
    )

    internal fun compareSelectorChunksForTest(
        first: List<String>, second: List<String>, forceFingerprintCollision: Boolean,
    ): SelectorTestComparison {
        val forced = if (forceFingerprintCollision) "forced-test-collision" else null
        val left = ScientificSelector("selector_test", { first.asSequence() }, forced)
        val right = ScientificSelector("selector_test", { second.asSequence() }, forced)
        return SelectorTestComparison(left.fingerprint, right.fingerprint, left.compareExact(right), left.semanticDigest, right.semanticDigest)
    }

    private val selectorOrder = Comparator<ScientificSelector> { left, right -> left.compareExact(right) }

    /** Raw IDs index cached objects only; they are never emitted or used to order scientific alternatives. */
    private class SelectorCatalog(private val bodies: Map<String, AnonymousBodyWorldHypothesis>) {
        private val bodyCache = mutableMapOf<String, ScientificSelector>()
        private val topologyCache = mutableMapOf<String, ScientificSelector>()
        // These maps are lookup-only. Their raw-ID keys are never emitted, compared, or used
        // to select a scientific alternative.
        private val roleCache = mutableMapOf<Pair<List<String>, List<String>>, ScientificSelector>()

        fun body(id: String): ScientificSelector = bodyCache.getOrPut(id) { bodySelector(requireNotNull(bodies[id])) }

        fun link(value: IdentityLinkAlternative): ScientificSelector {
            val predecessor = body(value.predecessorSegmentId)
            val successor = body(value.successorSegmentId)
            return selector("identity_link") {
            yieldAll(predecessor.stream()); yield("|")
            yieldAll(successor.stream()); yield("|")
            yield(value.gapUs.toString()); yield("|"); yield(semanticNumber(value.squaredMahalanobisResidual)); yield("|"); yield(semanticNumber(value.relativeScore))
            }
        }

        fun matching(values: List<IdentityLinkAlternative>): ScientificSelector {
            val ordered = values.map(::link).sortedWith(selectorOrder)
            return joined("identity_matching", ordered, ";")
        }

        fun topology(value: IdentityTopologyAlternative): ScientificSelector = topologyCache.getOrPut(value.topologyId) {
            val partitions = value.segmentToAnonymousBodyId.entries.groupBy({ it.value }, { body(it.key) }).values.map { group ->
                joined("topology_partition", group.sortedWith(selectorOrder), "+")
            }.sortedWith(selectorOrder)
            val partitionSelector = joined("topology_partitions", partitions, "/")
            selector("topology") {
                yield(value.cameraHypothesisId); yield("|"); yieldAll(partitionSelector.stream()); yield("|")
                yield(value.selectedIdentityLinkIds.size.toString()); yield("|"); yield(value.count.toString()); yield("|")
                yield(semanticNumber(value.relativeScore)); yield("|"); yield(value.identifiability.name)
            }
        }

        fun role(bodyIds: List<String>, nuisanceIds: List<String>): ScientificSelector = roleCache.getOrPut(
            bodyIds.sorted() to nuisanceIds.sorted(),
        ) {
            val bodySelector = joined("role_bodies", bodyIds.map(::body).sortedWith(selectorOrder), ";")
            val nuisanceSelector = joined("role_nuisance", nuisanceIds.map(::body).sortedWith(selectorOrder), ";")
            selector("role_choice") {
                yieldAll(bodySelector.stream()); yield("|")
                yieldAll(nuisanceSelector.stream())
            }
        }

        fun world(value: CameraConditionedWorldAlternative, topologies: Map<String, IdentityTopologyAlternative>): ScientificSelector {
            val topology = topology(requireNotNull(topologies[value.identityTopologyId]))
            val role = role(value.bodySegmentIdsTreatedAsBodies, value.bodySegmentIdsTreatedAsNuisance)
            return selector("world") {
                yield(value.cameraHypothesisId); yield("|"); yield(value.cameraModelKind.name); yield("|")
                yieldAll(topology.stream()); yield("|")
                yield(value.bodyCount.toString()); yield("|"); yieldAll(role.stream()); yield("|")
                yield(value.modelAdequacy)
            }
        }

        private fun bodySelector(body: AnonymousBodyWorldHypothesis): ScientificSelector {
            val stateText = body.conditionalStates.sortedWith(compareBy(ConditionalBodyState::cameraHypothesisId, ConditionalBodyState::presentationTimeUs))
                .joinToString(";") { state -> listOf(state.cameraHypothesisId, state.presentationTimeUs, state.existence.name, state.visibility.name, state.locationObserved,
                    semanticNumber(state.centerSensorPixel?.x), semanticNumber(state.centerSensorPixel?.y), semanticCovariance(state.locationCovariancePx2),
                    semanticNumber(state.residualImageVelocityPxPerSecond?.x), semanticNumber(state.residualImageVelocityPxPerSecond?.y),
                    state.stateEvidenceSemantics.name, state.depthState.name, semanticNumber(state.relativeInverseDepth),
                    state.diagnostics.contains("APPEARANCE_CORRESPONDENCE_AMBIGUOUS")).joinToString(":") }
            return fixedSelector("body", listOf(
                body.firstPresentationTimeUs.toString(), "|", body.lastPresentationTimeUs.toString(), "|", body.deformationState.name, "|",
                body.roleAlternatives.sortedBy { it.role.name }.joinToString(";") { "${it.role.name}:${semanticNumber(it.relativeScore)}" }, "|", stateText,
            ))
        }

        private fun joined(domain: String, values: List<ScientificSelector>, separator: String): ScientificSelector = selector(domain) {
            values.forEachIndexed { index, value -> if (index > 0) yield(separator); yieldAll(value.stream()) }
        }
    }

    private fun observationScientificKey(value: LocalVisualObservation): String = listOf(
        value.evidenceKind.name, value.fromPresentationTimeUs, value.toPresentationTimeUs,
        semanticNumber(value.fromSensorPixel.x), semanticNumber(value.fromSensorPixel.y), semanticNumber(value.toSensorPixel.x), semanticNumber(value.toSensorPixel.y),
        semanticNumber(value.scaleEvidence), semanticNumber(value.orientationEvidenceRadians), semanticNumber(value.blurExtentPx), value.quality.name,
        semanticNumber(value.relativeInverseDepth), value.inverseDepthIsMetric, value.staticSceneMembershipHypothesis,
    ).joinToString("|")

    private fun fragmentScientificKey(rows: List<LocalVisualObservation>): String = rows.map(::observationScientificKey).sorted().joinToString(";")

    private fun bodyScientificKey(body: AnonymousBodyWorldHypothesis): String = buildList {
        add(body.firstPresentationTimeUs.toString()); add(body.lastPresentationTimeUs.toString()); add(body.deformationState.name)
        add(body.roleAlternatives.sortedBy { it.role.name }.joinToString(";") { "${it.role.name}:${semanticNumber(it.relativeScore)}" })
        add(body.conditionalStates.sortedWith(compareBy(ConditionalBodyState::cameraHypothesisId, ConditionalBodyState::presentationTimeUs)).joinToString(";") { state ->
            listOf(state.cameraHypothesisId, state.presentationTimeUs, state.existence.name, state.visibility.name, state.locationObserved,
                semanticNumber(state.centerSensorPixel?.x), semanticNumber(state.centerSensorPixel?.y), semanticCovariance(state.locationCovariancePx2),
                semanticNumber(state.residualImageVelocityPxPerSecond?.x), semanticNumber(state.residualImageVelocityPxPerSecond?.y),
                state.stateEvidenceSemantics.name, state.depthState.name, semanticNumber(state.relativeInverseDepth),
                state.diagnostics.contains("APPEARANCE_CORRESPONDENCE_AMBIGUOUS")).joinToString(":")
        })
    }.joinToString("|")

    private fun identityMatchingScientificKey(links: List<IdentityLinkAlternative>, bodies: Map<String, AnonymousBodyWorldHypothesis>): String =
        links.map { link -> listOf(bodyScientificKey(requireNotNull(bodies[link.predecessorSegmentId])),
            bodyScientificKey(requireNotNull(bodies[link.successorSegmentId])), link.gapUs, semanticNumber(link.squaredMahalanobisResidual), semanticNumber(link.relativeScore)).joinToString("|") }
            .sorted().joinToString(";")

    private fun topologyScientificKey(topology: IdentityTopologyAlternative, bodies: Map<String, AnonymousBodyWorldHypothesis>): String {
        val partition = topology.segmentToAnonymousBodyId.entries.groupBy({ it.value }, { bodyScientificKey(requireNotNull(bodies[it.key])) }).values
            .map { it.sorted().joinToString("+") }.sorted().joinToString("/")
        val selected = topology.selectedIdentityLinkIds.size
        return listOf(topology.cameraHypothesisId, partition, selected, topology.count, semanticNumber(topology.relativeScore), topology.identifiability.name).joinToString("|")
    }

    private fun roleChoiceScientificKey(bodyIds: List<String>, nuisanceIds: List<String>, bodies: Map<String, AnonymousBodyWorldHypothesis>) = listOf(
        bodyIds.map { bodyScientificKey(requireNotNull(bodies[it])) }.sorted().joinToString(";"),
        nuisanceIds.map { bodyScientificKey(requireNotNull(bodies[it])) }.sorted().joinToString(";"),
    ).joinToString("|")

    private fun worldAlternativeScientificKey(value: CameraConditionedWorldAlternative, bodies: Map<String, AnonymousBodyWorldHypothesis>,
                                              topologies: Map<String, IdentityTopologyAlternative>) = listOf(
        value.cameraHypothesisId, value.cameraModelKind.name, topologyScientificKey(requireNotNull(topologies[value.identityTopologyId]), bodies),
        value.bodyCount, roleChoiceScientificKey(value.bodySegmentIdsTreatedAsBodies, value.bodySegmentIdsTreatedAsNuisance, bodies), value.modelAdequacy,
    ).joinToString("|")

    private fun generateWorldAlternatives(
        bodies: List<AnonymousBodyWorldHypothesis>, topologies: List<IdentityTopologyAlternative>, handoff: CameraPerceptionHandoff, configuration: WorldStateConfiguration,
    ): Generation<CameraConditionedWorldAlternative> {
        val generated = mutableListOf<CameraConditionedWorldAlternative>()
        val preliminaryPruning = mutableListOf<WorldHypothesisPruningRecord>()
        val preliminaryCoverage = mutableListOf<WorldSemanticCoverage>()
        val bodiesById = bodies.associateBy(AnonymousBodyWorldHypothesis::bodySegmentId)
        val topologiesById = topologies.associateBy(IdentityTopologyAlternative::topologyId)
        val selectors = SelectorCatalog(bodiesById)
        topologies.forEach { topology ->
            val camera = handoff.cameraAlternatives.single { it.hypothesisId == topology.cameraHypothesisId }
            data class RoleChoice(val bodyIds: List<String>, val nuisanceIds: List<String>, val score: Double)
            var choices = listOf(RoleChoice(emptyList(), emptyList(), topology.relativeScore))
            bodies.forEach { body ->
                val bodyScore = body.roleAlternatives.filter { it.role in bodyRoles }.maxOfOrNull { it.relativeScore } ?: 0.0
                val nuisanceScore = body.roleAlternatives.filter { it.role in nuisanceRoles }.maxOfOrNull { it.relativeScore } ?: 0.0
                val expanded = choices.flatMap { choice -> listOf(
                    choice.copy(bodyIds = choice.bodyIds + body.bodySegmentId, score = choice.score * bodyScore),
                    choice.copy(nuisanceIds = choice.nuisanceIds + body.bodySegmentId, score = choice.score * nuisanceScore),
                ) }
                val bounded = selectSemanticCoverage(
                    "ROLE_EXPANSION", expanded, configuration.maximumWorldHypotheses * 2,
                    // Preserve the historic selector bytes exactly: this score was formerly
                    // interpolated with Kotlin Double.toString(), not rounded semanticNumber.
                    { choice -> choice.score }, { choice -> selector("role_expansion") { yieldAll(selectors.role(choice.bodyIds, choice.nuisanceIds).stream()); yield("|"); yield(choice.score.toString()) } },
                    { choice -> "role_choice:${selectors.role(choice.bodyIds, choice.nuisanceIds).semanticDigest}" },
                    { topology.lineageNodeIds },
                    { choice -> roleCoverageClasses(choice.bodyIds, choice.nuisanceIds, topology, bodiesById, selectors) },
                )
                choices = bounded.retained
                preliminaryPruning += bounded.pruned
                preliminaryCoverage += bounded.coverage
            }
            choices.forEachIndexed { index, choice ->
                val count = choice.bodyIds.mapNotNull(topology.segmentToAnonymousBodyId::get).distinct().size
                generated += CameraConditionedWorldAlternative(
                    "world:${topology.topologyId}:$index", camera.hypothesisId, camera.modelKind, topology.topologyId, count,
                    choice.bodyIds.sorted(), choice.nuisanceIds.sorted(), choice.score, WorldWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
                    WorldIdentifiability.NOT_IDENTIFIABLE,
                    if (camera.modelKind == CameraMotionModelKind.MODEL_INADEQUATE) "MODEL_INADEQUATE" else "CAMERA_MODEL_CONDITIONAL",
                    handoff.dependencyGroupIds, (handoff.provenanceNodeIds + handoff.sourceCameraProductNodeId).distinct())
            }
        }
        val final = selectSemanticCoverage(
            "WORLD", generated, configuration.maximumWorldHypotheses,
            { it.relativeScore }, { selectors.world(it, topologiesById) }, { it.worldHypothesisId }, { it.lineageNodeIds },
            { worldCoverageClasses(it, requireNotNull(topologiesById[it.identityTopologyId]), bodiesById, selectors) },
        )
        return Generation(final.retained, preliminaryPruning + final.pruned, generated.size,
            mergeCoverage(configuration.maximumWorldHypotheses, final.coverage, *preliminaryCoverage.toTypedArray()))
    }

    /**
     * One bounded-selection unit.  An unresolved identity-symmetry class is
     * atomic: retaining only an arbitrary member would turn an observed
     * ambiguity into false identity certainty.  Ordinary exact duplicates are
     * instead represented by one canonical member.
     */
    private data class SemanticCandidate<T>(val values: List<T>, val selector: ScientificSelector, val classes: List<String>)

    /**
     * Bounded selection is coverage-first and oracle-blind. Relative score is
     * preserved for provenance, never used as a scientific survival priority.
     */
    private fun <T> selectSemanticCoverage(
        stage: String, values: List<T>, maximum: Int, score: (T) -> Double, semanticSelector: (T) -> ScientificSelector,
        id: (T) -> String, lineage: (T) -> List<String>, classes: (T) -> Set<String>,
    ): Generation<T> {
        val comparisons = java.util.IdentityHashMap<ScientificSelector, java.util.IdentityHashMap<ScientificSelector, Int>>()
        fun compare(left: ScientificSelector, right: ScientificSelector): Int {
            if (left === right) return 0
            val cached = comparisons[left]?.get(right)
            if (cached != null) return cached
            val value = left.compareExact(right)
            comparisons.getOrPut(left) { java.util.IdentityHashMap() }[right] = value
            comparisons.getOrPut(right) { java.util.IdentityHashMap() }[left] = -value
            return value
        }
        val ordered = values.map { it to semanticSelector(it) }.sortedWith { left, right -> compare(left.second, right.second) }
        val duplicates = mutableListOf<WorldHypothesisPruningRecord>()
        val candidates = mutableListOf<SemanticCandidate<T>>()
        var index = 0
        while (index < ordered.size) {
            val selector = ordered[index].second
            val members = mutableListOf<T>()
            while (index < ordered.size && compare(selector, ordered[index].second) == 0) members += ordered[index++].first
            val classSet = classes(members.first()).sorted()
            val unresolvedIdentityClass = members.size > 1 && classSet.any {
                it == "TOPOLOGY_IDENTITY:NOT_IDENTIFIABLE" || it == "WORLD_IDENTITY:NOT_IDENTIFIABLE"
            }
            if (unresolvedIdentityClass) {
                // These candidates are label-equivariant but not redundant:
                // their simultaneous presence is the scientific statement.
                candidates += SemanticCandidate(members, selector, classSet)
            } else {
                val canonical = members.sortedBy { score(it) }.first()
                members.filterNot { it === canonical }.forEach { duplicate ->
                duplicates += WorldHypothesisPruningRecord(id(duplicate), 0, score(duplicate), WorldWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
                        "EXACT_SEMANTIC_DUPLICATE_COLLAPSED", lineage(duplicate), selector.semanticDigest, classes(duplicate).sorted(), stage)
                }
                candidates += SemanticCandidate(listOf(canonical), selector, classSet)
            }
        }
        val available = candidates.toMutableList()
        val retained = mutableListOf<SemanticCandidate<T>>()
        val covered = mutableSetOf<String>()
        var retainedCount = 0
        while (available.isNotEmpty() && retainedCount < maximum) {
            val fitting = available.filter { candidate -> retainedCount + candidate.values.size <= maximum }
            if (fitting.isEmpty()) break
            val next = fitting.sortedWith { left, right ->
                val coverageOrder = right.classes.count { it !in covered }.compareTo(left.classes.count { it !in covered })
                if (coverageOrder != 0) coverageOrder else compare(left.selector, right.selector)
            }.first()
            retained += next
            retainedCount += next.values.size
            covered += next.classes
            available.remove(next)
        }
        val capPruned = available.sortedWith { left, right -> compare(left.selector, right.selector) }.flatMapIndexed { index, candidate -> candidate.values.mapIndexed { memberIndex, member ->
            WorldHypothesisPruningRecord(id(member), retainedCount + index + memberIndex + 1, score(member), WorldWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
                "SEMANTIC_COVERAGE_RESOURCE_CAP", lineage(member), candidate.selector.semanticDigest, candidate.classes, stage)
        } }
        val generatedClasses = candidates.flatMap { it.classes }.distinct().sorted()
        val retainedClasses = retained.flatMap { it.classes }.distinct().sorted()
        return Generation(retained.flatMap { it.values }, duplicates + capPruned, values.size,
            WorldSemanticCoverage(maximum, generatedClasses, retainedClasses, capPruned.flatMap { it.semanticClasses }.distinct().sorted(),
                duplicates.map { it.semanticSignature }.distinct().sorted(), capPruned.isEmpty()))
    }

    /**
     * Provenance compaction never changes selection. It is applied only after
     * coverage-first retention and groups discarded entries with the same
     * stage, reason, coverage classes, and admitted lineage. The count and a
     * deterministic digest of all represented semantic signatures remain
     * explicit, so a bounded report cannot silently look exhaustive.
     */
    private fun compactPruning(records: List<WorldHypothesisPruningRecord>): List<WorldHypothesisPruningRecord> =
        records.groupBy { record -> listOf(
            record.stage, record.reason, record.semanticClasses.sorted().joinToString("|"),
            record.lineageNodeIds.sorted().joinToString("|"),
        ).joinToString(";") }.toSortedMap().values.map { group ->
            val ordered = group.sortedWith(compareBy(WorldHypothesisPruningRecord::deterministicRank)
                .thenBy(WorldHypothesisPruningRecord::semanticSignature).thenBy(WorldHypothesisPruningRecord::hypothesisId))
            val first = ordered.first()
            val signatures = ordered.map(WorldHypothesisPruningRecord::semanticSignature).sorted().joinToString("|")
            first.copy(
                hypothesisId = "pruning_summary:${first.stage}:${semanticDigest(signatures)}",
                deterministicRank = ordered.minOf(WorldHypothesisPruningRecord::deterministicRank),
                semanticSignature = "summary:${semanticDigest(signatures)}",
                representedCandidateCount = ordered.sumOf(WorldHypothesisPruningRecord::representedCandidateCount),
            )
        }

    private fun mergeCoverage(resourceCap: Int, vararg values: WorldSemanticCoverage): WorldSemanticCoverage = WorldSemanticCoverage(
        resourceCap,
        values.flatMap { it.generatedSemanticClasses }.distinct().sorted(),
        values.flatMap { it.retainedSemanticClasses }.distinct().sorted(),
        values.flatMap { it.prunedSemanticClasses }.distinct().sorted(),
        values.flatMap { it.duplicateCollapsedSemanticClasses }.distinct().sorted(),
        values.all { it.coverageComplete },
    )

    private fun topologyCoverageClasses(value: IdentityTopologyAlternative, bodies: Map<String, AnonymousBodyWorldHypothesis>): Set<String> = buildSet {
        add("TOPOLOGY_CAMERA:${value.cameraHypothesisId}")
        add("TOPOLOGY_BODY_COUNT:${value.count}")
        add("TOPOLOGY_RECONNECTION:${if (value.selectedIdentityLinkIds.isEmpty()) "NONE" else "PRESENT:${value.selectedIdentityLinkIds.size}"}")
        add("TOPOLOGY_IDENTITY:${value.identifiability.name}")
        if (value.identifiability == WorldIdentifiability.NOT_IDENTIFIABLE || value.permutationSymmetryGroupId != null) add("TOPOLOGY_SYMMETRY:NOT_IDENTIFIABLE")
        val splitMerge = value.segmentToAnonymousBodyId.keys.mapNotNull(bodies::get).flatMap { body -> body.conditionalStates.map { it.visibility } }
            .filter { it in setOf(WorldVisibility.MERGED_OBSERVATION, WorldVisibility.SPLIT_OBSERVATION) }.distinct().sortedBy { it.name }
        splitMerge.forEach { add("TOPOLOGY_SPLIT_MERGE:${it.name}") }
    }

    private fun roleCoverageClasses(bodyIds: List<String>, nuisanceIds: List<String>, topology: IdentityTopologyAlternative,
                                    bodies: Map<String, AnonymousBodyWorldHypothesis>, selectors: SelectorCatalog): Set<String> = buildSet {
        val bodyCount = bodyIds.mapNotNull(topology.segmentToAnonymousBodyId::get).distinct().size
        add("ROLE_BODY_COUNT:$bodyCount")
        add("ROLE_NUISANCE_COUNT:${nuisanceIds.size}")
        add("ROLE_ASSOCIATION:${selectors.topology(topology).semanticDigest}")
        val connectedGroups = topology.segmentToAnonymousBodyId.entries.groupBy({ it.value }, { it.key }).values
            .filter { it.size > 1 }
        when {
            connectedGroups.isEmpty() -> add("ROLE_RECONNECTION:NONE")
            connectedGroups.all { group -> group.all { it in bodyIds } } ->
                add("ROLE_RECONNECTION:COMPLETE_BODY_ASSOCIATION")
            else -> add("ROLE_RECONNECTION:PARTIAL_OR_NUISANCE_ASSOCIATION")
        }
    }

    private fun worldCoverageClasses(value: CameraConditionedWorldAlternative, topology: IdentityTopologyAlternative,
                                     bodies: Map<String, AnonymousBodyWorldHypothesis>, selectors: SelectorCatalog): Set<String> =
        roleCoverageClasses(value.bodySegmentIdsTreatedAsBodies, value.bodySegmentIdsTreatedAsNuisance, topology, bodies, selectors) + setOf(
            "WORLD_CAMERA:${value.cameraModelKind.name}", "WORLD_BODY_COUNT:${value.bodyCount}",
            "WORLD_IDENTITY:${topology.identifiability.name}",
            "WORLD_RECONNECTION:${if (topology.selectedIdentityLinkIds.isEmpty()) "NONE" else "PRESENT:${topology.selectedIdentityLinkIds.size}"}",
        )

    private fun estimateBytes(observations: Int, fragments: Int, bodies: Int, hypotheses: Int): Long =
        observations * 320L + fragments * 256L + bodies * 768L + hypotheses * 512L

    private fun emptyResult(
        handoff: CameraPerceptionHandoff, configuration: WorldStateConfiguration, status: WorldStateStatus, diagnostics: List<String>, started: Long,
        observations: List<LocalVisualObservation> = emptyList(), fragments: List<LocalTrackFragment> = emptyList(),
    ) = CameraConditionedWorldState(status, observations, handoff.jointLocalizationCovariancePx2, fragments, emptyList(), emptyList(), emptyList(), 0, 0,
        WorldIdentifiability.INSUFFICIENT_DATA, emptyList(), emptyList(), emptyList(), diagnostics,
        WorldStatePerformance(observations.size, fragments.size, 0, 0, 0, 0, estimateBytes(observations.size, fragments.size, 0, 0), System.nanoTime() - started),
        handoff.timingReferencePayloadJson, handoff.rollingShutterState, handoff.exposureBlurState,
        handoff.dependencyGroupIds, (handoff.provenanceNodeIds + handoff.sourceCameraProductNodeId).distinct())

    private val bodyRoles = setOf(AnonymousRole.ANONYMOUS_BODY_CANDIDATE, AnonymousRole.STATIONARY_BODY_CANDIDATE)
    private val nuisanceRoles = setOf(AnonymousRole.DOMINANT_SCENE, AnonymousRole.BACKGROUND_STRUCTURE, AnonymousRole.NUISANCE_MOTION, AnonymousRole.TRANSIENT_ARTIFACT,
        AnonymousRole.REFLECTION_LIKE, AnonymousRole.SHADOW_LIKE, AnonymousRole.UNRESOLVED_MOVING_REGION)

    private data class RayTransform(val fx: Double, val fy: Double, val cx: Double, val cy: Double, val distortion: List<Double>) {
        fun predict(camera: CameraAlternativeForPerception, row: LocalVisualObservation, dt: Double): Vector2? {
            if (camera.modelKind in setOf(CameraMotionModelKind.UNKNOWN_VENDOR_STABILIZATION, CameraMotionModelKind.MODEL_INADEQUATE, CameraMotionModelKind.MULTIPLE_MOTION_LAYERS, CameraMotionModelKind.INSUFFICIENT_GLOBAL_SCENE_SUPPORT)) return null
            val ray = undistort(Vector2((row.fromSensorPixel.x - cx) / fx, (row.fromSensorPixel.y - cy) / fy))
            val params = JSONArray(camera.parameterPayloadJson).let { values -> (0 until values.length()).associate { index ->
                val value = values.getJSONObject(index); value.getString("parameter_id") to if (value.isNull("value")) null else value.getDouble("value")
            } }
            fun p(name: String) = params.entries.firstOrNull { it.key == name || it.key.startsWith("${name}_times_") }?.value
            val normalized = when (camera.modelKind) {
                CameraMotionModelKind.STATIC_CAMERA -> Vector2(0.0, 0.0)
                CameraMotionModelKind.PURE_ROTATION -> {
                    val wx = p("omega_x") ?: return null; val wy = p("omega_y") ?: return null; val wz = p("omega_z") ?: return null
                    Vector2(ray.x * ray.y * wx - (1.0 + ray.x * ray.x) * wy + ray.y * wz,
                        (1.0 + ray.y * ray.y) * wx - ray.x * ray.y * wy - ray.x * wz)
                }
                CameraMotionModelKind.DEPTH_DEPENDENT_PARALLAX, CameraMotionModelKind.COMBINED_SIX_DOF -> {
                    val depth = row.relativeInverseDepth ?: return null
                    val tx = p("translation_x") ?: return null; val ty = p("translation_y") ?: return null; val tz = p("translation_z") ?: return null
                    var vx = (-tx + ray.x * tz) * depth; var vy = (-ty + ray.y * tz) * depth
                    if (camera.modelKind == CameraMotionModelKind.COMBINED_SIX_DOF) {
                        val wx = p("omega_x") ?: return null; val wy = p("omega_y") ?: return null; val wz = p("omega_z") ?: return null
                        vx += ray.x * ray.y * wx - (1.0 + ray.x * ray.x) * wy + ray.y * wz
                        vy += (1.0 + ray.y * ray.y) * wx - ray.x * ray.y * wy - ray.x * wz
                    }
                    Vector2(vx, vy)
                }
                CameraMotionModelKind.PLANAR_PROJECTIVE -> {
                    val h = (0 until 8).map { p("homography_rate_$it") ?: return null }
                    Vector2(h[0] + h[1] * ray.x + h[2] * ray.y - h[6] * ray.x * ray.x - h[7] * ray.x * ray.y,
                        h[3] + h[4] * ray.x + h[5] * ray.y - h[6] * ray.x * ray.y - h[7] * ray.y * ray.y)
                }
                else -> return null
            }
            return Vector2(normalized.x * fx, normalized.y * fy)
        }
        private fun undistort(value: Vector2): Vector2 {
            var estimate = value
            repeat(12) {
                val x = estimate.x; val y = estimate.y; val r2 = x * x + y * y
                val radial = 1.0 + distortion[0] * r2 + distortion[1] * r2 * r2 + distortion[4] * r2 * r2 * r2
                val projected = Vector2(x * radial + 2.0 * distortion[2] * x * y + distortion[3] * (r2 + 2.0 * x * x),
                    y * radial + distortion[2] * (r2 + 2.0 * y * y) + 2.0 * distortion[3] * x * y)
                estimate = Vector2(estimate.x + value.x - projected.x, estimate.y + value.y - projected.y)
            }
            return estimate
        }
        companion object {
            fun parse(json: String): RayTransform? = runCatching {
                val root = JSONObject(json)
                require(root.getString("intrinsics_knowledge") == "CALIBRATED" && root.getString("distortion_knowledge") == "CALIBRATED")
                val distortion = root.getJSONArray("distortion").let { values -> (0 until values.length()).map(values::getDouble) }
                require(distortion.size >= 5)
                RayTransform(root.getDouble("fx_px"), root.getDouble("fy_px"), root.getDouble("cx_px"), root.getDouble("cy_px"), distortion)
            }.getOrNull()
        }
    }
}
