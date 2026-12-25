package org.framechanics.app.gate4.worldstate

import org.framechanics.app.worldstate.WorldStateLineageExecutor
import org.framechanics.app.worldstate.WorldStateSyntheticFixture
import org.framechanics.app.worldstate.WorldStateToGate4HandoffFactory
import org.framechanics.app.worldstate.WorldTrackSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneralizedEventInferenceTest {
    @Test fun `duplicate world observation identity refuses before event association`() {
        val source = input(changeSpecs())
        val observations = source.observations.toMutableList()
        observations[1] = observations[1].copy(observationId = observations[0].observationId)
        val duplicate = WorldStateEventInput.verified(
            source.sourceWorldStateNodeId, source.sourceWorldStateSha256,
            source.canonicalWorldStatePayloadJson, source.worldAlternatives,
            source.identityTopologies, observations, source.bodies,
            source.jointLocalizationCovariancePx2, source.timing,
            source.bodyCountMinimum, source.bodyCountMaximum, source.worldStateStatus,
            source.worldCoverage, source.diagnostics, source.dependencyGroupIds,
            source.lineageContext,
        )
        val result = GeneralizedEventInference.infer(duplicate, configuration())
        assertEquals(GeneralizedGate4Status.INVALID_INPUT, result.status)
        assertTrue(result.diagnostics.contains("DUPLICATE_EVENT_INPUT_OBSERVATION_ID"))
    }

    @Test fun `every world camera topology count and role alternative survives with no event`() {
        val input = input(changeSpecs())
        val result = GeneralizedEventInference.infer(input, configuration())
        assertEquals(input.worldAlternatives.map { it.worldHypothesisId }.toSet(), result.worldMixtures.map { it.worldHypothesisId }.toSet())
        assertEquals(input.worldAlternatives.map { it.cameraHypothesisId }.toSet(), result.worldMixtures.map { it.cameraHypothesisId }.toSet())
        assertEquals(input.worldAlternatives.map { it.identityTopologyId }.toSet(), result.worldMixtures.map { it.identityTopologyId }.toSet())
        assertTrue(result.worldMixtures.all { mixture -> mixture.baselinePresenceAlternatives.any { it.presence == EventPresenceKind.NO_EVENT } })
        assertTrue(result.diagnostics.contains("ALL_WORLD_CAMERA_TOPOLOGY_COUNT_ROLE_ALTERNATIVES_PRESERVED"))
    }

    @Test fun `smooth motion does not create an uncertainty normalized change event`() {
        val smooth = (0 until 4).map { index -> WorldTrackSpec("s$index", "smooth", index * 50_000L, index * 50_000L + 40_000L,
            100.0 + index * 2.5, 200.0, 102.0 + index * 2.5, 200.0, staticSceneMembership = false) }
        val input = input(smooth)
        val result = GeneralizedEventInference.infer(input, configuration())
        val adequate = result.worldMixtures.filter { mixture ->
            input.worldAlternatives.single { it.worldHypothesisId == mixture.worldHypothesisId }.modelAdequacy != "MODEL_INADEQUATE"
        }
        assertTrue(adequate.flatMap { it.events }.flatMap { it.evidence }.none { it.evidenceKind == EventEvidenceKind.NORMALIZED_MOTION_CHANGE })
        assertTrue(adequate.all { it.eventCountMinimum == 0 })
    }

    @Test fun `motion change yields interval and competing no event external and environment causes`() {
        val result = GeneralizedEventInference.infer(input(changeSpecs()), configuration())
        val event = result.worldMixtures.flatMap { it.events }.first { candidate ->
            candidate.evidence.any { it.evidenceKind == EventEvidenceKind.NORMALIZED_MOTION_CHANGE } &&
                candidate.participantAlternatives.any { it.participantKinds.contains(EventParticipantKind.ENVIRONMENT_OR_SUPPORT) }
        }
        assertTrue(event.timing.latestPlausibleOnsetUs > event.timing.earliestPlausibleOnsetUs)
        assertTrue(event.timing.exposureDurationUs != null)
        assertTrue(event.presenceAlternatives.map { it.presence }.containsAll(listOf(EventPresenceKind.NO_EVENT, EventPresenceKind.EVENT_CANDIDATE)))
        assertTrue(event.causeAlternatives.any { it.cause == EventCauseKind.NO_PHYSICAL_INTERACTION_SUPPORTED })
        assertTrue(event.causeAlternatives.any { it.cause == EventCauseKind.EXTERNAL_IMPULSE_OR_FORCE_CANDIDATE })
        assertTrue(event.participantAlternatives.any { it.participantKinds.contains(EventParticipantKind.ENVIRONMENT_OR_SUPPORT) })
        assertEquals(EventIdentifiability.NOT_IDENTIFIABLE, event.identifiability)
    }

    @Test fun `projected merge remains visibility evidence and never creates a physical interaction rule`() {
        val specs = listOf(
            WorldTrackSpec("a0", "a", 0, 40_000, 100.0, 200.0, 102.0, 200.0, staticSceneMembership = false),
            WorldTrackSpec("a1", "a", 50_000, 90_000, 102.5, 200.0, 105.0, 200.0, staticSceneMembership = false),
            WorldTrackSpec("b0", "b", 0, 40_000, 110.0, 200.0, 108.0, 200.0, staticSceneMembership = false),
            WorldTrackSpec("b1", "b", 50_000, 90_000, 107.5, 200.0, 105.0, 200.0, staticSceneMembership = false),
        )
        val events = GeneralizedEventInference.infer(input(specs), configuration()).worldMixtures.flatMap { it.events }
            .filter { event -> event.evidence.any { it.evidenceKind == EventEvidenceKind.PROJECTED_MERGE_OR_SPLIT } }
        assertTrue(events.isNotEmpty())
        assertTrue(events.all { event -> event.causeAlternatives.any { it.cause == EventCauseKind.NO_PHYSICAL_INTERACTION_SUPPORTED } })
        assertTrue(events.all { event -> event.causeAlternatives.none { it.cause in setOf(EventCauseKind.BODY_BODY_INTERACTION_CANDIDATE, EventCauseKind.MULTI_BODY_INTERACTION_CANDIDATE) } })
        assertTrue(events.all { it.diagnostics.contains("PROJECTED_OVERLAP_NOT_PHYSICAL_INTERACTION") })
    }

    @Test fun `three simultaneous body changes retain joint and hidden participant alternatives`() {
        val specs = (0 until 3).flatMap { body -> changeSpecs("b$body", 100.0 + body * 100.0, 100.0 + body * 20.0) }
        val result = GeneralizedEventInference.infer(input(specs, maximumWorlds = 256), configuration(maximumEvents = 512))
        val joint = result.worldMixtures.flatMap { it.events }.first { event ->
            event.causeAlternatives.any { it.cause == EventCauseKind.MULTI_BODY_INTERACTION_CANDIDATE }
        }
        assertTrue(joint.participantAlternatives.any { it.participantKinds.count { kind -> kind == EventParticipantKind.BODY } >= 3 })
        assertTrue(joint.participantAlternatives.any { it.participantKinds.contains(EventParticipantKind.UNOBSERVED_PARTICIPANT) })
        assertTrue(joint.ordering in setOf(EventOrdering.SIMULTANEOUS_OR_OVERLAPPING, EventOrdering.UNRESOLVED))
        assertTrue(joint.diagnostics.contains("PAIRWISE_CHRONOLOGY_NOT_INVENTED"))
    }

    @Test fun `repeated nearby changes retain prolonged rather than forced impulse regime`() {
        val specs = listOf(
            WorldTrackSpec("p0", "p", 0, 40_000, 100.0, 100.0, 102.0, 100.0, staticSceneMembership = false),
            WorldTrackSpec("p1", "p", 50_000, 90_000, 102.5, 100.0, 110.5, 100.0, staticSceneMembership = false),
            WorldTrackSpec("p2", "p", 100_000, 140_000, 111.0, 100.0, 125.0, 100.0, staticSceneMembership = false),
        )
        val events = GeneralizedEventInference.infer(input(specs), configuration(prolongedUs = 40_000)).worldMixtures.flatMap { it.events }
        val prolonged = events.first { it.durationRegime == EventDurationRegime.PROLONGED_CANDIDATE }
        assertTrue(prolonged.causeAlternatives.any { it.cause == EventCauseKind.PROLONGED_INTERACTION_CANDIDATE })
        assertTrue(prolonged.causeAlternatives.any { it.cause == EventCauseKind.SLIDING_OR_ROLLING_TRANSITION_CANDIDATE })
    }

    @Test fun `model inadequacy is explicit and no closest physical class is forced`() {
        val input = input(changeSpecs())
        val result = GeneralizedEventInference.infer(input, configuration())
        val inadequateWorlds = input.worldAlternatives.filter { it.modelAdequacy == "MODEL_INADEQUATE" }.map { it.worldHypothesisId }.toSet()
        if (inadequateWorlds.isNotEmpty()) {
            val events = result.worldMixtures.filter { it.worldHypothesisId in inadequateWorlds }.flatMap { it.events }
            assertTrue(events.any { event -> event.presenceAlternatives.any { it.presence == EventPresenceKind.MODEL_INADEQUATE } })
            assertTrue(events.any { event -> event.causeAlternatives.any { it.cause == EventCauseKind.MODEL_INADEQUATE } })
        }
    }

    @Test fun `separate retained event intervals serialize their world scoped order`() {
        val early = changeSpecs("early", 100.0, 100.0)
        val late = changeSpecs("late", 200.0, 200.0).map { value -> value.copy(
            observationId = "late_${value.observationId}",
            fromPtsUs = value.fromPtsUs + 700_000,
            toPtsUs = value.toPtsUs + 700_000,
        ) }
        val mixtures = GeneralizedEventInference.infer(input(early + late, maximumWorlds = 256), configuration(maximumEvents = 512)).worldMixtures
        val ordering = mixtures.flatMap { it.orderingAlternatives }
        assertTrue(ordering.any { it.ordering == EventOrdering.RESOLVED_SEPARATE_INTERVALS })
        assertTrue(ordering.all { it.weightSemantics == EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY })
    }

    @Test fun `event pruning is deterministic bounded and provenance bearing`() {
        val input = input((0 until 5).flatMap { body -> changeSpecs("q$body", 80.0 + 90.0 * body, 60.0 + 30.0 * body) }, maximumWorlds = 256)
        val config = configuration(maximumEvents = 3, eventsPerWorld = 1)
        val first = GeneralizedEventInference.infer(input, config)
        val second = GeneralizedEventInference.infer(input, config)
        assertEquals(first.worldMixtures.flatMap { it.events }.map { it.eventHypothesisId }, second.worldMixtures.flatMap { it.events }.map { it.eventHypothesisId })
        assertTrue(first.performance.retainedEventHypothesisCount <= 3)
        assertTrue(first.pruningRecords.isNotEmpty())
        assertTrue(first.pruningRecords.all { it.reason.startsWith("DETERMINISTIC_") })
        assertEquals(input.worldAlternatives.size, first.worldMixtures.size)
    }

    @Test fun `near zero change irregular timing and weak support do not become precise events`() {
        val specs = listOf(
            WorldTrackSpec("n0", "n", 0, 37_000, 100.0, 100.0, 100.001, 100.0, staticSceneMembership = false),
            WorldTrackSpec("n1", "n", 83_000, 151_000, 100.002, 100.0, 100.004, 100.0, staticSceneMembership = false),
        )
        val events = GeneralizedEventInference.infer(input(specs), configuration()).worldMixtures.flatMap { it.events }
        assertTrue(events.flatMap { it.evidence }.none { it.evidenceKind == EventEvidenceKind.NORMALIZED_MOTION_CHANGE })
        assertTrue(events.all { it.identifiability != EventIdentifiability.WEAKLY_IDENTIFIABLE })
    }

    @Test fun `contracts contain no Gate 5 mechanics quantities`() {
        val fields = (GeneralizedGate4Product::class.java.declaredFields + WorldScopedEventHypothesis::class.java.declaredFields).map { it.name.lowercase() }
        listOf("mass", "restitution", "frictioncoefficient", "contactforce", "momentum").forEach { forbidden -> assertFalse(fields.any { it.contains(forbidden) }) }
        assertEquals(EventWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, EventWeightSemantics.valueOf("RELATIVE_SCORE_NOT_PROBABILITY"))
    }

    private fun input(specs: List<WorldTrackSpec>, maximumWorlds: Int = 128): WorldStateEventInput {
        val admittedSpecs = specs + sceneSupport()
        val accepted = WorldStateLineageExecutor.execute(WorldStateSyntheticFixture.handoff(admittedSpecs), WorldStateSyntheticFixture.configuration(maximum = maximumWorlds, topologies = 32))
        return WorldStateEventInputAdmission.admit(WorldStateToGate4HandoffFactory.fromAcceptedProduct(accepted))
    }

    private fun sceneSupport() = (0 until 4).map { index -> WorldTrackSpec("scene_event_$index", "scene_event", index * 50_000L,
        index * 50_000L + 40_000L, 300.0, 80.0, 300.0, 80.0, staticSceneMembership = true) }

    private fun changeSpecs(track: String = "body", x: Double = 100.0, y: Double = 200.0) = listOf(
        WorldTrackSpec("${track}0", track, 0, 40_000, x, y, x + 2.0, y, staticSceneMembership = false),
        WorldTrackSpec("${track}1", track, 50_000, 90_000, x + 2.5, y, x + 4.5, y, staticSceneMembership = false),
        WorldTrackSpec("${track}2", track, 100_000, 140_000, x + 5.0, y, x + 15.0, y, staticSceneMembership = false),
    )

    private fun configuration(maximumEvents: Int = 256, eventsPerWorld: Int = 8, prolongedUs: Long = 120_000) = GeneralizedEventConfiguration(
        maximumEvents, eventsPerWorld, 2, 9.210340371976184, 50_000, 500_000, prolongedUs, 100_000,
    )
}
