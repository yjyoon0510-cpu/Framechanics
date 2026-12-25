package org.framechanics.app.gate4.worldstate

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.framechanics.app.uncertainty.DiscreteHypothesisCoordinator
import org.framechanics.app.uncertainty.DiscreteWeightSemantics
import org.framechanics.app.uncertainty.ScientificHypothesisAlternative
import org.framechanics.app.uncertainty.ScientificHypothesisSet

/** Covariance-aware image-domain change hypotheses. This layer proposes causes, not contact. */
object GeneralizedEventInference {
    fun infer(input: WorldStateEventInput, configuration: GeneralizedEventConfiguration): GeneralizedGate4Product {
        val started = System.nanoTime()
        val invalid = validate(input, configuration)
        if (invalid.isNotEmpty()) return empty(input, GeneralizedGate4Status.INVALID_INPUT, invalid, started)
        val stateCount = input.bodies.sumOf { it.states.size }
        if (stateCount == 0) return empty(input, GeneralizedGate4Status.INSUFFICIENT_DATA, listOf("INSUFFICIENT_PRE_POST_STATE"), started)
        val observationById = input.observations.associateBy(EventInputObservation::observationId)
        val bodyById = input.bodies.associateBy(EventInputBody::bodySegmentId)
        val topologyById = input.identityTopologies.associateBy(GeneralizedEventTopology::topologyId)
        val generated = mutableListOf<Pair<GeneralizedEventWorldAlternative, WorldScopedEventHypothesis>>()
        val worldDiagnostics = mutableMapOf<String, MutableList<String>>()

        input.worldAlternatives.forEach { world ->
            val topology = requireNotNull(topologyById[world.identityTopologyId])
            val atoms = buildAtoms(world, input, observationById, configuration)
            val clusters = cluster(atoms, configuration)
            clusters.forEachIndexed { index, values ->
                generated += world to event("event:${world.worldHypothesisId}:$index", world, topology, values, bodyById, input, configuration)
            }
            val diagnostics = worldDiagnostics.getOrPut(world.worldHypothesisId) { mutableListOf() }
            if (clusters.isEmpty()) diagnostics += "NO_CHANGE_POINT_SUPPORTED_NO_EVENT_RETAINED"
            if (world.modelAdequacy == "MODEL_INADEQUATE") diagnostics += "UPSTREAM_MODEL_INADEQUACY_PROPAGATED"
            if (world.bodySegmentIds.isEmpty()) diagnostics += "ZERO_BODY_WORLD_ALTERNATIVE_RETAINED"
        }

        val locallyPruned = mutableListOf<EventPruningRecord>()
        val afterLocal = generated.groupBy { it.first.worldHypothesisId }.values.flatMap { values ->
            val ranked = values.sortedWith(compareByDescending<Pair<GeneralizedEventWorldAlternative, WorldScopedEventHypothesis>> { eventRank(it.second) }
                .thenBy { it.second.eventHypothesisId })
            locallyPruned += ranked.drop(configuration.maximumEventsPerWorldHypothesis).mapIndexed { index, value ->
                EventPruningRecord(value.second.eventHypothesisId, configuration.maximumEventsPerWorldHypothesis + index + 1, eventRank(value.second),
                    "DETERMINISTIC_PER_WORLD_EVENT_LIMIT_RELATIVE_SCORE_NOT_PROBABILITY", value.second.lineageNodeIds)
            }
            ranked.take(configuration.maximumEventsPerWorldHypothesis)
        }
        val globallyRanked = afterLocal.sortedWith(compareByDescending<Pair<GeneralizedEventWorldAlternative, WorldScopedEventHypothesis>> { eventRank(it.second) }
            .thenBy { it.second.eventHypothesisId })
        val retainedPairs = globallyRanked.take(configuration.maximumEventHypotheses)
        val globalPruned = globallyRanked.drop(configuration.maximumEventHypotheses).mapIndexed { index, value ->
            EventPruningRecord(value.second.eventHypothesisId, configuration.maximumEventHypotheses + index + 1, eventRank(value.second),
                "DETERMINISTIC_GLOBAL_EVENT_LIMIT_WORLD_MIXTURES_REMAIN_REPRESENTED", value.second.lineageNodeIds)
        }
        val retainedByWorld = retainedPairs.groupBy { it.first.worldHypothesisId }.mapValues { entry -> entry.value.map { it.second } }
        val mixtures = input.worldAlternatives.map { world ->
            val events = retainedByWorld[world.worldHypothesisId].orEmpty().sortedWith(compareBy({ it.timing.earliestPlausibleOnsetUs }, { it.eventHypothesisId }))
            val baseline = listOf(EventPresenceAlternative(EventPresenceKind.NO_EVENT, 1.0, EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
                emptyList(), listOf("NO_EVENT_IS_FIRST_CLASS", "CANDIDATE_INTERVAL_IS_NOT_PROOF_OF_EVENT")))
            val topology = requireNotNull(topologyById[world.identityTopologyId])
            WorldEventMixture(
                world.worldHypothesisId, world.cameraHypothesisId, world.identityTopologyId, world.bodyCount, world.bodySegmentIds, world.nuisanceSegmentIds,
                0, events.size, baseline, events, orderingAlternatives(events, configuration),
                if (events.isEmpty() && world.modelAdequacy != "MODEL_INADEQUATE") EventIdentifiability.WEAKLY_IDENTIFIABLE else EventIdentifiability.NOT_IDENTIFIABLE,
                world.relativeScore, EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
                (worldDiagnostics[world.worldHypothesisId].orEmpty() + buildList {
                    add("WORLD_CAMERA_TOPOLOGY_COUNT_SCOPE_PRESERVED")
                    if (topology.identifiability == "NOT_IDENTIFIABLE") add("IDENTITY_TOPOLOGY_NOT_IDENTIFIABLE")
                    if (world.nuisanceSegmentIds.isNotEmpty()) add("BODY_NUISANCE_ASSIGNMENT_CONDITIONAL")
                    if (events.size < generated.count { it.first.worldHypothesisId == world.worldHypothesisId }) add("EVENT_HYPOTHESES_PRUNED_WITH_PROVENANCE")
                }).distinct(),
            )
        }
        val allPruning = locallyPruned + globalPruned
        val allInadequate = input.worldAlternatives.all { it.modelAdequacy == "MODEL_INADEQUATE" }
        val status = when {
            allInadequate -> GeneralizedGate4Status.MODEL_INADEQUATE
            mixtures.all { it.events.isEmpty() } -> GeneralizedGate4Status.BOUNDED_MIXTURE
            else -> GeneralizedGate4Status.NOT_IDENTIFIABLE
        }
        val runtime = System.nanoTime() - started
        return GeneralizedGate4Product(
            status, input.sourceWorldStateNodeId, input.sourceWorldStateSha256, mixtures, allPruning,
            buildList {
                add("NO_EVENT_RETAINED_FOR_EVERY_WORLD_HYPOTHESIS")
                add("PROJECTED_OVERLAP_NEVER_ESTABLISHES_PHYSICAL_INTERACTION")
                add("EVENT_CAUSES_ARE_RELATIVE_ALTERNATIVES_NOT_PROBABILITIES")
                add("NO_GATE5_MECHANICS_QUANTITIES_OR_ACOUSTIC_EVENT_LEAKAGE")
                add("ALL_WORLD_CAMERA_TOPOLOGY_COUNT_ROLE_ALTERNATIVES_PRESERVED")
                if (allInadequate) add("MODEL_INADEQUATE")
            },
            GeneralizedGate4Performance(input.worldAlternatives.size, stateCount, generated.size, retainedPairs.size, allPruning.size,
                estimateBytes(input.worldAlternatives.size, stateCount, retainedPairs.size), runtime),
            input.dependencyGroupIds, listOf(input.sourceWorldStateNodeId),
        )
    }

    private data class Atom(val evidence: EventChangeEvidence, val timing: EventTimeInterval, val score: Double)

    private fun validate(input: WorldStateEventInput, config: GeneralizedEventConfiguration): List<String> = buildList {
        if (input.sourceWorldStateNodeId.isBlank() || input.sourceWorldStateSha256.isBlank()) add("WORLD_STATE_LINEAGE_MISSING")
        if (input.worldAlternatives.isEmpty() || input.identityTopologies.isEmpty()) add("WORLD_STATE_ALTERNATIVES_MISSING")
        if (input.observations.map { it.observationId }.toSet().size != input.observations.size) add("DUPLICATE_EVENT_INPUT_OBSERVATION_ID")
        if (input.bodies.map { it.bodySegmentId }.toSet().size != input.bodies.size) add("DUPLICATE_EVENT_INPUT_BODY_ID")
        if (input.identityTopologies.map { it.topologyId }.toSet().size != input.identityTopologies.size) add("DUPLICATE_EVENT_INPUT_TOPOLOGY_ID")
        if (input.worldAlternatives.map { it.worldHypothesisId }.toSet().size != input.worldAlternatives.size) add("DUPLICATE_EVENT_INPUT_WORLD_ID")
        if (input.bodies.sumOf { it.states.size } > config.maximumWorkingStates) add("EVENT_STATE_RESOURCE_LIMIT_EXCEEDED")
        if (config.maximumEventHypotheses < 1 || config.maximumEventsPerWorldHypothesis < 1 || config.minimumObservedVelocityStates < 2 ||
            !config.changeSquaredMahalanobisLimit.isFinite() || config.changeSquaredMahalanobisLimit <= 0.0 || config.simultaneityToleranceUs < 0 ||
            config.maximumCandidateGapUs <= 0 || config.prolongedMinimumDurationUs <= 0 || config.maximumWorkingStates < 1) add("INVALID_GENERALIZED_EVENT_CONFIGURATION")
        if (input.worldAlternatives.any { world -> input.identityTopologies.none { it.topologyId == world.identityTopologyId && it.cameraHypothesisId == world.cameraHypothesisId } })
            add("WORLD_TOPOLOGY_CAMERA_SCOPE_MISMATCH")
    }.distinct()

    private fun buildAtoms(
        world: GeneralizedEventWorldAlternative, input: WorldStateEventInput, observations: Map<String, EventInputObservation>,
        config: GeneralizedEventConfiguration,
    ): List<Atom> {
        val atoms = mutableListOf<Atom>()
        input.bodies.forEach { body ->
            val states = body.states.filter { it.cameraHypothesisId == world.cameraHypothesisId }.sortedBy { it.presentationTimeUs }
            val observed = states.filter { it.locationObserved && it.residualImageVelocityPxPerSecond?.size == 2 && it.supportingObservationIds.size == 1 }
            if (observed.size >= config.minimumObservedVelocityStates) observed.zipWithNext().forEachIndexed { index, (pre, post) ->
                val gap = post.presentationTimeUs - pre.presentationTimeUs
                if (gap <= 0 || gap > config.maximumCandidateGapUs) return@forEachIndexed
                val preObservation = observations[pre.supportingObservationIds.single()] ?: return@forEachIndexed
                val postObservation = observations[post.supportingObservationIds.single()] ?: return@forEachIndexed
                val covariance = deltaVelocityCovariance(preObservation, postObservation, input)
                val preVelocity = requireNotNull(pre.residualImageVelocityPxPerSecond)
                val postVelocity = requireNotNull(post.residualImageVelocityPxPerSecond)
                val delta = listOf(postVelocity[0] - preVelocity[0], postVelocity[1] - preVelocity[1])
                val squared = GeneralizedEventNumerics.squaredMahalanobis(delta, covariance)
                if (squared != null && squared > config.changeSquaredMahalanobisLimit) {
                    val evidence = EventChangeEvidence(
                        "change:${world.worldHypothesisId}:${body.bodySegmentId}:$index", EventEvidenceKind.NORMALIZED_MOTION_CHANGE, body.bodySegmentId,
                        world.cameraHypothesisId, pre.presentationTimeUs, post.presentationTimeUs, delta, covariance, squared,
                        relativeMotion(pre, post), (pre.supportingObservationIds + post.supportingObservationIds).distinct(), input.dependencyGroupIds,
                        listOf(input.sourceWorldStateNodeId), listOf("UNCERTAINTY_NORMALIZED_IMAGE_VELOCITY_CHANGE", "CHANGE_POINT_IS_NOT_PHYSICAL_CAUSE"),
                    )
                    atoms += Atom(evidence, timing(preObservation, postObservation, input, false), squared / config.changeSquaredMahalanobisLimit)
                }
            }
            states.filter { state -> state.visibility in visibilityStates }.forEachIndexed { index, state ->
                val supporting = state.supportingObservationIds.mapNotNull(observations::get)
                val interval = if (supporting.isNotEmpty()) timing(supporting.first(), supporting.last(), input, true) else timingAround(state.presentationTimeUs, input)
                val kind = if (state.visibility in setOf("MERGED_OBSERVATION", "SPLIT_OBSERVATION")) EventEvidenceKind.PROJECTED_MERGE_OR_SPLIT else EventEvidenceKind.VISIBILITY_TRANSITION
                atoms += Atom(EventChangeEvidence(
                    "visibility:${world.worldHypothesisId}:${body.bodySegmentId}:$index", kind, body.bodySegmentId, world.cameraHypothesisId,
                    null, state.presentationTimeUs, null, state.locationCovariancePx2, null, RelativeMotionRelation.NOT_IDENTIFIABLE,
                    state.supportingObservationIds, input.dependencyGroupIds, listOf(input.sourceWorldStateNodeId),
                    state.diagnostics + listOf("VISIBILITY_CHANGE_IS_NOT_PHYSICAL_INTERACTION", "TRACK_LOSS_IS_NOT_BODY_DEATH"),
                ), interval, 0.75)
            }
        }
        if (world.modelAdequacy == "MODEL_INADEQUATE") {
            val pts = input.observations.flatMap { listOf(it.fromPresentationTimeUs, it.toPresentationTimeUs) }
            val center = if (pts.isEmpty()) 0L else (pts.min() + pts.max()) / 2
            atoms += Atom(EventChangeEvidence("inadequacy:${world.worldHypothesisId}", EventEvidenceKind.MODEL_INADEQUACY, null, world.cameraHypothesisId,
                null, null, null, null, null, RelativeMotionRelation.NOT_IDENTIFIABLE, emptyList(), input.dependencyGroupIds,
                listOf(input.sourceWorldStateNodeId), listOf("UPSTREAM_CAMERA_OR_WORLD_MODEL_INADEQUATE", "DO_NOT_FORCE_CLOSEST_EVENT_CLASS")), timingAround(center, input), 1.0)
        }
        return atoms.sortedWith(compareBy({ it.timing.earliestPlausibleOnsetUs }, { it.evidence.evidenceId }))
    }

    private fun cluster(atoms: List<Atom>, config: GeneralizedEventConfiguration): List<List<Atom>> {
        val result = mutableListOf<MutableList<Atom>>()
        atoms.forEach { atom ->
            val current = result.lastOrNull()
            if (current == null || atom.timing.earliestPlausibleOnsetUs > current.maxOf { it.timing.latestPlausibleOnsetUs } + config.simultaneityToleranceUs)
                result += mutableListOf(atom) else current += atom
        }
        return result
    }

    private fun event(
        id: String, world: GeneralizedEventWorldAlternative, topology: GeneralizedEventTopology, atoms: List<Atom>, bodies: Map<String, EventInputBody>,
        input: WorldStateEventInput, config: GeneralizedEventConfiguration,
    ): WorldScopedEventHypothesis {
        val evidence = atoms.map(Atom::evidence)
        val bodySegments = evidence.mapNotNull(EventChangeEvidence::bodySegmentId).distinct()
        val physicalSegments = bodySegments.filter { it in world.bodySegmentIds }
        val nuisanceSegments = bodySegments.filter { it in world.nuisanceSegmentIds }
        val participantBodyIds = physicalSegments.mapNotNull(topology.segmentToAnonymousBodyId::get).distinct().sorted()
        val earliest = atoms.minOf { it.timing.earliestPlausibleOnsetUs }
        val latest = atoms.maxOf { it.timing.latestPlausibleOnsetUs }
        val timing = EventTimeInterval(earliest, latest, atoms.minOf { it.timing.minimumDurationUs },
            max(atoms.maxOf { it.timing.maximumDurationUs }, latest - earliest), evidence.flatMap { it.supportingObservationIds }.take(1),
            evidence.flatMap { it.supportingObservationIds }.takeLast(1), input.timing.exposureDurationUs, input.timing.rollingShutterSkewUs,
            "INTERVAL_CENSORED_BY_PTS_EXPOSURE_AND_READOUT", atoms.any { it.timing.missingObservationSupport })
        val prolonged = latest - earliest >= config.prolongedMinimumDurationUs || atoms.groupBy { it.evidence.bodySegmentId }.any { it.key != null && it.value.size > 1 }
        val duration = when {
            evidence.all { it.evidenceKind == EventEvidenceKind.MODEL_INADEQUACY } -> EventDurationRegime.NOT_APPLICABLE
            prolonged -> EventDurationRegime.PROLONGED_CANDIDATE
            evidence.any { it.evidenceKind != EventEvidenceKind.NORMALIZED_MOTION_CHANGE } -> EventDurationRegime.UNRESOLVED_DURATION
            else -> EventDurationRegime.BRIEF_OR_IMPULSIVE_CANDIDATE
        }
        val participants = participantAlternatives(id, participantBodyIds, nuisanceSegments, evidence)
        val causes = causeAlternatives(participantBodyIds, nuisanceSegments, evidence, bodies, duration)
        val presence = buildList {
            add(EventPresenceAlternative(EventPresenceKind.NO_EVENT, 1.0, EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
                evidence.map { it.evidenceId }, listOf("SMOOTH_HIDDEN_OR_ARTIFACT_EXPLANATION_REMAINS")))
            if (evidence.any { it.evidenceKind == EventEvidenceKind.MODEL_INADEQUACY }) add(EventPresenceAlternative(EventPresenceKind.MODEL_INADEQUATE, 1.0,
                EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, evidence.map { it.evidenceId }, listOf("NO_EVENT_CLASS_FORCED")))
            else add(EventPresenceAlternative(EventPresenceKind.EVENT_CANDIDATE, max(0.5, atoms.maxOf(Atom::score)),
                EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, evidence.map { it.evidenceId }, listOf("LATENT_EVENT_CANDIDATE_NOT_CONFIRMED_INTERACTION")))
        }
        val coordination = DiscreteHypothesisCoordinator.coordinate(ScientificHypothesisSet(
            "presence:$id", presence.mapIndexed { index, value -> ScientificHypothesisAlternative("$id:presence:$index", value.presence.name,
                world.identityTopologyId, value.relativeScore, null, input.dependencyGroupIds, listOf(input.sourceWorldStateNodeId), emptyList(), true) },
            DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, false, null,
        ))
        val ordering = when {
            atoms.size <= 1 -> EventOrdering.NOT_APPLICABLE
            latest - earliest <= config.simultaneityToleranceUs -> EventOrdering.SIMULTANEOUS_OR_OVERLAPPING
            else -> EventOrdering.UNRESOLVED
        }
        return WorldScopedEventHypothesis(
            id, world.worldHypothesisId, world.cameraHypothesisId, world.identityTopologyId, timing, evidence, presence, participants, causes, duration, ordering,
            EventIdentifiability.NOT_IDENTIFIABLE, world.modelAdequacy, input.dependencyGroupIds, listOf(input.sourceWorldStateNodeId),
            (listOf("NO_PHYSICAL_INTERACTION_ESTABLISHED", "EVENT_CAUSE_REMAINS_DISCRETE") + coordination.diagnostics + buildList {
                if (nuisanceSegments.isNotEmpty()) add("NUISANCE_BODY_STATUS_CONDITIONAL")
                if (topology.identifiability == "NOT_IDENTIFIABLE") add("PARTICIPANTS_IDENTITY_CONDITIONAL")
                if (ordering != EventOrdering.NOT_APPLICABLE) add("PAIRWISE_CHRONOLOGY_NOT_INVENTED")
                if (evidence.any { it.evidenceKind == EventEvidenceKind.PROJECTED_MERGE_OR_SPLIT }) add("PROJECTED_OVERLAP_NOT_PHYSICAL_INTERACTION")
            }).distinct(),
        )
    }

    private fun participantAlternatives(
        eventId: String, bodyIds: List<String>, nuisanceSegments: List<String>, evidence: List<EventChangeEvidence>,
    ): List<EventParticipantAlternative> = buildList {
        val ids = evidence.map(EventChangeEvidence::evidenceId)
        if (bodyIds.isEmpty()) add(EventParticipantAlternative("$eventId:none", emptyList(), emptyList(), ParticipantCompleteness.NOT_APPLICABLE, 1.0,
            EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ids))
        else {
            add(EventParticipantAlternative("$eventId:visible", bodyIds, List(bodyIds.size) { EventParticipantKind.BODY },
                ParticipantCompleteness.COMPLETE_UNDER_WORLD_HYPOTHESIS, 1.0, EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ids))
            add(EventParticipantAlternative("$eventId:environment", bodyIds + "environment_or_support_unresolved",
                List(bodyIds.size) { EventParticipantKind.BODY } + EventParticipantKind.ENVIRONMENT_OR_SUPPORT,
                ParticipantCompleteness.POSSIBLY_MISSING_PARTICIPANT, 0.9, EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ids))
            add(EventParticipantAlternative("$eventId:hidden", bodyIds + "unobserved_participant",
                List(bodyIds.size) { EventParticipantKind.BODY } + EventParticipantKind.UNOBSERVED_PARTICIPANT,
                ParticipantCompleteness.POSSIBLY_MISSING_PARTICIPANT, 0.9, EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ids))
        }
        if (nuisanceSegments.isNotEmpty()) add(EventParticipantAlternative("$eventId:nuisance", nuisanceSegments, List(nuisanceSegments.size) { EventParticipantKind.NONE },
            ParticipantCompleteness.NOT_IDENTIFIABLE, 1.0, EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ids))
    }

    private fun causeAlternatives(
        participantIds: List<String>, nuisanceSegments: List<String>, evidence: List<EventChangeEvidence>, bodies: Map<String, EventInputBody>, duration: EventDurationRegime,
    ): List<EventCauseAlternative> = buildList {
        val ids = evidence.map(EventChangeEvidence::evidenceId)
        fun addCause(cause: EventCauseKind, score: Double, vararg assumptions: String) = add(EventCauseAlternative(cause, score,
            EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ids, assumptions.toList()))
        addCause(EventCauseKind.NO_PHYSICAL_INTERACTION_SUPPORTED, 1.0, "NO_EVENT_OR_ARTIFACT_REMAINS")
        if (evidence.any { it.evidenceKind == EventEvidenceKind.NORMALIZED_MOTION_CHANGE }) {
            when (participantIds.size) {
                1 -> addCause(EventCauseKind.BODY_ENVIRONMENT_INTERACTION_CANDIDATE, 1.0, "ENVIRONMENT_GEOMETRY_UNRESOLVED")
                2 -> addCause(EventCauseKind.BODY_BODY_INTERACTION_CANDIDATE, 1.0, "PROJECTED_CHANGE_ONLY")
                else -> if (participantIds.size >= 3) addCause(EventCauseKind.MULTI_BODY_INTERACTION_CANDIDATE, 1.0, "PAIRWISE_DECOMPOSITION_NOT_ASSUMED")
            }
            addCause(EventCauseKind.EXTERNAL_IMPULSE_OR_FORCE_CANDIDATE, 0.9, "MISSING_OR_UNOBSERVED_CAUSE_ALLOWED")
            addCause(EventCauseKind.SUPPORT_CONSTRAINT_CHANGE, 0.8, "SUPPORT_NOT_SEMANTICALLY_IDENTIFIED")
        }
        if (evidence.any { it.evidenceKind in setOf(EventEvidenceKind.VISIBILITY_TRANSITION, EventEvidenceKind.PROJECTED_MERGE_OR_SPLIT) }) {
            addCause(EventCauseKind.VISIBILITY_OR_OCCLUSION_ARTIFACT, 1.0, "VISIBILITY_EVIDENCE_ONLY")
            addCause(EventCauseKind.TRACKING_OR_IDENTITY_ARTIFACT, 0.9, "TRACK_DISCONTINUITY_NOT_BODY_EVENT")
        }
        if (evidence.any { it.evidenceKind == EventEvidenceKind.MODEL_INADEQUACY }) addCause(EventCauseKind.MODEL_INADEQUATE, 1.0, "NO_SUPPORTED_CAUSE_MODEL")
        addCause(EventCauseKind.CAMERA_MODEL_ARTIFACT, 0.8, "CAMERA_CONDITIONAL_EVENT")
        addCause(EventCauseKind.DEPTH_OR_PARALLAX_ARTIFACT, 0.8, "DEPTH_NOT_METRIC_OR_RESOLVED")
        if (nuisanceSegments.isNotEmpty()) addCause(EventCauseKind.NUISANCE_MOTION_EXPLANATION, 1.0, "BODY_ROLE_NOT_ESTABLISHED")
        if (duration == EventDurationRegime.PROLONGED_CANDIDATE) {
            addCause(EventCauseKind.PROLONGED_INTERACTION_CANDIDATE, 1.0, "INSTANTANEOUS_IMPULSE_NOT_ASSUMED")
            addCause(EventCauseKind.SLIDING_OR_ROLLING_TRANSITION_CANDIDATE, 0.7, "REGIME_NOT_RESOLVED")
        }
        val deformed = evidence.mapNotNull(EventChangeEvidence::bodySegmentId).mapNotNull(bodies::get).any { it.deformationState != "NOT_OBSERVABLE" }
        if (deformed) addCause(EventCauseKind.DEFORMATION_INTERVAL_CANDIDATE, 0.9, "DEFORMATION_VERSUS_MULTIPLE_BODIES_UNRESOLVED")
        if (evidence.size > 1) addCause(EventCauseKind.SIMULTANEOUS_OR_OVERLAPPING_EVENTS, 0.9, "ORDER_OR_EVENT_COUNT_UNRESOLVED")
        if (evidence.size > 1) addCause(EventCauseKind.EVENT_ORDER_UNRESOLVED, 0.9, "TEMPORAL_SUPPORT_DOES_NOT_ESTABLISH_PAIRWISE_CHRONOLOGY")
        addCause(EventCauseKind.CAUSE_NOT_IDENTIFIABLE, 1.0, "RELATIVE_SCORES_NOT_PROBABILITIES")
    }.distinctBy(EventCauseAlternative::cause)

    private fun orderingAlternatives(events: List<WorldScopedEventHypothesis>, config: GeneralizedEventConfiguration): List<EventOrderAlternative> =
        events.indices.flatMap { firstIndex ->
            ((firstIndex + 1) until events.size).flatMap { secondIndex ->
                val first = events[firstIndex]
                val second = events[secondIndex]
                val separated = first.timing.latestPlausibleOnsetUs + config.simultaneityToleranceUs < second.timing.earliestPlausibleOnsetUs
                if (separated) listOf(EventOrderAlternative(
                    first.eventHypothesisId, second.eventHypothesisId, EventOrdering.RESOLVED_SEPARATE_INTERVALS, 1.0,
                    EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, listOf("INTERVALS_SEPARATED_BEYOND_TIMING_TOLERANCE"),
                )) else listOf(
                    EventOrderAlternative(first.eventHypothesisId, second.eventHypothesisId, EventOrdering.SIMULTANEOUS_OR_OVERLAPPING, 1.0,
                        EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, listOf("EVENT_WINDOWS_OVERLAP_WITHIN_TIMING_RESOLUTION")),
                    EventOrderAlternative(first.eventHypothesisId, second.eventHypothesisId, EventOrdering.UNRESOLVED, 0.9,
                        EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, listOf("SEQUENTIAL_ORDER_NOT_IDENTIFIABLE")),
                )
            }
        }

    private fun timing(pre: EventInputObservation, post: EventInputObservation, input: WorldStateEventInput, missing: Boolean): EventTimeInterval {
        val margin = ((input.timing.exposureDurationUs ?: 0L) + abs(input.timing.rollingShutterSkewUs ?: 0L)) / 2
        val earliest = (min(pre.toPresentationTimeUs, post.fromPresentationTimeUs) - margin).coerceAtLeast(0L)
        val latest = max(pre.toPresentationTimeUs, post.fromPresentationTimeUs) + margin
        return EventTimeInterval(earliest, latest, 0L, latest - earliest, listOf(pre.observationId), listOf(post.observationId),
            input.timing.exposureDurationUs, input.timing.rollingShutterSkewUs, "PTS_EXPOSURE_READOUT_INTERVAL", missing || post.fromPresentationTimeUs > pre.toPresentationTimeUs)
    }

    private fun timingAround(pts: Long, input: WorldStateEventInput): EventTimeInterval {
        val margin = max(1L, ((input.timing.exposureDurationUs ?: 0L) + abs(input.timing.rollingShutterSkewUs ?: 0L)) / 2)
        return EventTimeInterval((pts - margin).coerceAtLeast(0L), pts + margin, 0L, 2 * margin, emptyList(), emptyList(),
            input.timing.exposureDurationUs, input.timing.rollingShutterSkewUs, "MISSING_OBSERVATION_INTERVAL_EXPANDED_BY_EXPOSURE_READOUT", true)
    }

    private fun deltaVelocityCovariance(a: EventInputObservation, b: EventInputObservation, input: WorldStateEventInput): List<List<Double>> {
        val dtA = (a.toPresentationTimeUs - a.fromPresentationTimeUs) / 1_000_000.0
        val dtB = (b.toPresentationTimeUs - b.fromPresentationTimeUs) / 1_000_000.0
        return List(2) { row -> List(2) { column ->
            val ai = a.covarianceComponentIndices[row]; val aj = a.covarianceComponentIndices[column]
            val bi = b.covarianceComponentIndices[row]; val bj = b.covarianceComponentIndices[column]
            input.jointLocalizationCovariancePx2[bi][bj] / (dtB * dtB) + input.jointLocalizationCovariancePx2[ai][aj] / (dtA * dtA) -
                input.jointLocalizationCovariancePx2[bi][aj] / (dtB * dtA) - input.jointLocalizationCovariancePx2[ai][bj] / (dtA * dtB)
        } }
    }

    private fun relativeMotion(pre: EventInputConditionalState, post: EventInputConditionalState): RelativeMotionRelation {
        val p = pre.centerSensorPixel ?: return RelativeMotionRelation.NOT_IDENTIFIABLE
        val q = post.centerSensorPixel ?: return RelativeMotionRelation.NOT_IDENTIFIABLE
        val v = post.residualImageVelocityPxPerSecond ?: return RelativeMotionRelation.NOT_IDENTIFIABLE
        val radial = (q[0] - p[0]) * v[0] + (q[1] - p[1]) * v[1]
        return when {
            !radial.isFinite() -> RelativeMotionRelation.NOT_IDENTIFIABLE
            radial < 0.0 -> RelativeMotionRelation.APPROACHING
            radial > 0.0 -> RelativeMotionRelation.SEPARATING
            else -> RelativeMotionRelation.TANGENTIAL_OR_STATIONARY
        }
    }

    private fun eventRank(event: WorldScopedEventHypothesis): Double = event.presenceAlternatives.maxOf(EventPresenceAlternative::relativeScore)
    private fun estimateBytes(worlds: Int, states: Int, events: Int) = worlds * 384L + states * 320L + events * 2_048L

    private fun empty(input: WorldStateEventInput, status: GeneralizedGate4Status, diagnostics: List<String>, started: Long) = GeneralizedGate4Product(
        status, input.sourceWorldStateNodeId, input.sourceWorldStateSha256, emptyList(), emptyList(), diagnostics,
        GeneralizedGate4Performance(input.worldAlternatives.size, input.bodies.sumOf { it.states.size }, 0, 0, 0, 0, System.nanoTime() - started),
        input.dependencyGroupIds, listOf(input.sourceWorldStateNodeId),
    )

    private val visibilityStates = setOf("PARTIALLY_OCCLUDED", "FULLY_OCCLUDED", "MERGED_OBSERVATION", "SPLIT_OBSERVATION", "IDENTITY_AMBIGUOUS", "LOST_OBSERVATION", "EXITED_FRAME", "VISIBILITY_NOT_IDENTIFIABLE")
}

internal object GeneralizedEventNumerics {
    fun squaredMahalanobis(value: List<Double>, covariance: List<List<Double>>): Double? {
        if (value.size != 2 || covariance.size != 2 || covariance.any { it.size != 2 } || value.any { !it.isFinite() } || covariance.flatten().any { !it.isFinite() }) return null
        val det = covariance[0][0] * covariance[1][1] - covariance[0][1] * covariance[1][0]
        if (covariance[0][0] <= 0.0 || covariance[1][1] <= 0.0 || det <= 64.0 * Math.ulp(max(1.0, abs(covariance[0][0] * covariance[1][1])))) return null
        val i00 = covariance[1][1] / det; val i01 = -covariance[0][1] / det; val i11 = covariance[0][0] / det
        val result = value[0] * (i00 * value[0] + i01 * value[1]) + value[1] * (i01 * value[0] + i11 * value[1])
        return result.takeIf { it.isFinite() && it >= 0.0 }
    }
}
