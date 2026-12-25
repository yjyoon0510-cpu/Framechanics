package org.framechanics.app.gate4

import org.framechanics.app.gate3.contract.AnonymousBodyHypothesis
import org.framechanics.app.gate3.contract.AnonymousBodyObservationProduct
import org.framechanics.app.gate3.contract.BodyStateObservation
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.GlobalMotionQuality
import org.framechanics.app.gate3.contract.VisibilityState
import org.framechanics.app.gate3.ingest.Gate3SourceAdmission
import org.framechanics.app.gate3.ingest.Gate3SourceReader
import org.framechanics.app.gate4.contract.CandidateContactHyperedge
import org.framechanics.app.gate4.contract.EventCause
import org.framechanics.app.gate4.contract.EventCauseHypothesis
import org.framechanics.app.gate4.contract.EventContactGraphProduct
import org.framechanics.app.gate4.contract.EventHypothesis
import org.framechanics.app.gate4.contract.EventOrderingStatus
import org.framechanics.app.gate4.contract.EventParticipantHypothesis
import org.framechanics.app.gate4.contract.EventParticipantKind
import org.framechanics.app.gate4.contract.Gate4AnalysisConfiguration
import org.framechanics.app.gate4.contract.Gate4SourceRef
import org.framechanics.app.gate4.contract.Gate4ValidationStatus
import org.framechanics.app.gate4.contract.Gate4IdentityTopology
import org.framechanics.app.gate4.contract.TopologyParticipantAlternative
import org.framechanics.app.gate4.storage.Gate4DerivedStore
import org.framechanics.app.gate4.storage.Gate4DerivedRun
import java.io.File
import kotlin.math.hypot

/**
 * Conservative image-space candidate-event builder. It emits competing causes rather than a
 * contact decision; mechanics is intentionally deferred to Gate 5.
 */
class Gate4EventGraphAnalyzer(
    private val configuration: Gate4AnalysisConfiguration = Gate4AnalysisConfiguration(),
) {
    data class PersistedResult(val run: Gate4DerivedRun, val productFile: File, val product: EventContactGraphProduct)

    fun analyzeAndWrite(
        gate1SessionDirectory: File,
        gate2RunDirectory: File,
        gate3RunDirectory: File,
        gate3ProductFile: File,
        store: Gate4DerivedStore,
    ): PersistedResult {
        val admitted = when (val admission = Gate3SourceReader.admit(gate1SessionDirectory, gate2RunDirectory)) {
            is Gate3SourceAdmission.Accepted -> admission.source
            is Gate3SourceAdmission.Rejected -> throw IllegalArgumentException("Gate 4 source rejected: ${admission.failure.message}")
        }
        require(gate3ProductFile.canonicalFile.toPath().startsWith(gate3RunDirectory.canonicalFile.toPath())) { "Gate 3 product must belong to its derived run" }
        val input = org.framechanics.app.gate3.contract.Gate3ProductJsonCodec.decode(gate3ProductFile.readText())
        require(input.source.sessionId == admitted.gate1.manifest.sessionId) { "Gate 3 product session does not match admitted source" }
        require(input.source.gate1ManifestSha256 == admitted.gate1.manifestSha256) { "Gate 3 product Gate 1 digest mismatch" }
        require(input.source.gate2ObservationIndexSha256 == admitted.gate2ObservationIndexSha256) { "Gate 3 product Gate 2 digest mismatch" }
        val run = store.createRun(gate1SessionDirectory, gate2RunDirectory, gate3RunDirectory, input.source.sessionId)
        val product = analyze(input)
        val file = store.writeProduct(run, product)
        return PersistedResult(run, file, product)
    }

    fun analyze(input: AnonymousBodyObservationProduct): EventContactGraphProduct {
        val events = mutableListOf<EventHypothesis>()
        val atoms = input.bodyHypotheses.flatMap(::changeAtoms)
        val clustered = atoms.sortedBy { it.timeUs }.fold(mutableListOf<MutableList<Atom>>()) { groups, atom ->
            if (groups.lastOrNull()?.lastOrNull()?.let { atom.timeUs - it.timeUs <= configuration.temporalClusteringUs } == true) {
                groups.last() += atom
            } else {
                groups += mutableListOf(atom)
            }
            groups
        }
        clustered.forEachIndexed { index, cluster ->
            events += eventForCluster("event_%03d".format(index), cluster, input)
        }
        nearPassEvents(input, events.size).forEach(events::add)
        val diagnostics = buildList {
            if (input.bodyHypotheses.isEmpty()) add("INSUFFICIENT_DATA_NO_BODY_HYPOTHESES")
            if (input.bodyHypotheses.any { body -> body.bodyStates.none { it.locationObserved } }) {
                add("INSUFFICIENT_DATA_NO_OBSERVED_BODY_LOCATION")
            }
            if (input.bodyHypotheses.any { body -> body.bodyStates.groupBy { it.presentationTimeUs }.any { it.value.size > 1 } }) {
                add("INSUFFICIENT_DATA_DUPLICATE_OR_UNRESOLVED_PRESENTATION_TIME")
            }
            if (input.globalMotion.any { it.quality == GlobalMotionQuality.POOR }) add("CAMERA_MODEL_LIMITATION_PROPAGATED")
            if (upstreamGlobalIdentityAmbiguous(input)) add("UPSTREAM_GLOBAL_IDENTITY_TOPOLOGY_AMBIGUITY_PROPAGATED")
            add("ALL_EVENT_CAUSE_SCORES_ARE_RELATIVE")
            add("IMAGE_OVERLAP_AND_CROSSING_DO_NOT_ESTABLISH_CONTACT")
        }
        return EventContactGraphProduct(
            source = Gate4SourceRef(
                input.source.sessionId,
                input.source.gate1ManifestSha256,
                input.source.gate2ObservationIndexSha256,
                input.schemaName,
                input.schemaVersion,
                input.algorithmId,
                input.algorithmVersion,
                input.validationStatus,
            ),
            configuration = configuration,
            events = events.sortedWith(compareBy<EventHypothesis> { it.startPresentationTimeUs }.thenBy { it.eventHypothesisId }),
            identityTopologies = identityTopologies(input),
            diagnostics = diagnostics,
            validationStatus = Gate4ValidationStatus.IMPLEMENTED_PENDING_PHYSICAL_VALIDATION,
        )
    }

    /**
     * Conservative deterministic accounting used by the registered host-envelope test.  It is
     * intentionally an estimate, not a JVM heap measurement: the latter includes unrelated GC,
     * class loading, and test-runner allocations.  The estimate reserves storage for one atom and
     * support reference per input state plus pairwise near-pass scratch and emitted events.
     */
    fun estimateAdditionalWorkingMemoryBytes(input: AnonymousBodyObservationProduct): Long {
        val stateCount = input.bodyHypotheses.sumOf { it.bodyStates.size }.toLong()
        val bodyCount = input.bodyHypotheses.size.toLong()
        return stateCount * 256L + bodyCount * bodyCount * 512L + 4_096L
    }

    private fun changeAtoms(body: AnonymousBodyHypothesis): List<Atom> {
        val states = body.bodyStates.sortedBy { it.presentationTimeUs }
        val atoms = mutableListOf<Atom>()
        for (index in states.indices) {
            val state = states[index]
            if (!state.locationObserved || state.visibilityState != VisibilityState.VISIBLE) {
                atoms += Atom(body, index, state.presentationTimeUs, AtomKind.VISIBILITY_CHANGE)
            }
            if (index in 1 until states.lastIndex) {
                val previous = states[index - 1]
                val following = states[index + 1]
                val before = velocity(previous, state)
                val after = velocity(state, following)
                if (before != null && after != null && hypot(before.first - after.first, before.second - after.second) >= configuration.minimumVelocityChangePxPerSecond) {
                    atoms += Atom(body, index, state.presentationTimeUs, AtomKind.MOTION_DISCONTINUITY)
                }
            }
        }
        return atoms
    }

    private fun eventForCluster(id: String, atoms: List<Atom>, input: AnonymousBodyObservationProduct): EventHypothesis {
        val bodies = atoms.map { it.body }.distinctBy { it.bodyHypothesisId }
        val start = atoms.minOf { supportWindow(it).first }
        val end = atoms.maxOf { supportWindow(it).second }
        // The reported event interval includes each atom's support window.  It must not be
        // used to decide whether the underlying observations are temporally resolvable.
        // Doing so would turn a resolvable pair of samples into an artificial ordering
        // ambiguity merely because both need neighbouring samples to estimate velocity.
        val atomTimeSpanUs = atoms.maxOf { it.timeUs } - atoms.minOf { it.timeUs }
        val orderingUnresolved = bodies.size >= 3 ||
            (atoms.size > 1 && atomTimeSpanUs <= configuration.orderingResolutionUs)
        val refs = atoms.flatMap { atom -> supportStates(atom).map { stateRef(atom.body, it) } }.distinct()
        val hasVisibility = atoms.any { it.kind == AtomKind.VISIBILITY_CHANGE }
        val participantSet = bodies.map { EventParticipantHypothesis(it.bodyHypothesisId, EventParticipantKind.BODY, "participant") }
        val alternatives = mutableListOf(participantSet)
        if (bodies.size == 1) alternatives += participantSet + EventParticipantHypothesis("environment_unresolved", EventParticipantKind.ENVIRONMENT, "support_or_environment")
        alternatives += participantSet + EventParticipantHypothesis("external_unresolved", EventParticipantKind.UNRESOLVED_EXTERNAL, "unresolved_external_or_common_cause")
        val causes = mutableListOf<EventCauseHypothesis>()
        when {
            hasVisibility -> {
                causes += EventCauseHypothesis(EventCause.OCCLUSION_OR_TRACKING_ARTIFACT, 1.0, listOf("visibility_state_transition"))
                causes += EventCauseHypothesis(EventCause.NO_PHYSICAL_CONTACT_SUPPORTED, 0.9, listOf("visibility_loss_is_not_contact"))
            }
            bodies.size >= 3 -> {
                causes += EventCauseHypothesis(EventCause.JOINT_MULTIBODY_CONTACT_CANDIDATE, 1.0, listOf("multiple_state_changes_within_timing_resolution"))
                causes += EventCauseHypothesis(EventCause.EXTERNAL_OR_COMMON_CAUSE, 0.9, listOf("common_external_cause_competes"))
                causes += EventCauseHypothesis(EventCause.UNRESOLVED, 0.8, listOf("pairwise_order_not_invented"))
            }
            bodies.size == 2 -> {
                causes += EventCauseHypothesis(EventCause.BODY_BODY_CONTACT_CANDIDATE, 1.0, listOf("two_body_motion_discontinuity"))
                causes += EventCauseHypothesis(EventCause.EXTERNAL_OR_COMMON_CAUSE, 0.9, listOf("external_or_camera_cause_competes"))
                causes += EventCauseHypothesis(EventCause.OCCLUSION_OR_TRACKING_ARTIFACT, 0.8, listOf("tracking_explanation_competes"))
                if (input.globalMotion.any { it.quality == GlobalMotionQuality.POOR }) {
                    causes += EventCauseHypothesis(EventCause.CAMERA_MODEL_ERROR, 0.8, listOf("global_motion_model_poor"))
                }
            }
            else -> {
                causes += EventCauseHypothesis(EventCause.BODY_ENVIRONMENT_CONTACT_CANDIDATE, 1.0, listOf("single_body_motion_discontinuity"))
                causes += EventCauseHypothesis(EventCause.EXTERNAL_OR_COMMON_CAUSE, 0.9, listOf("external_force_competes"))
                if (input.globalMotion.any { it.quality == GlobalMotionQuality.POOR }) causes += EventCauseHypothesis(EventCause.CAMERA_MODEL_ERROR, 0.8, listOf("global_motion_model_poor"))
            }
        }
        val contact = when {
            bodies.size >= 3 && !hasVisibility -> listOf(CandidateContactHyperedge("$id:joint", bodies.map { it.bodyHypothesisId }, "UNRESOLVED_JOINT_CONTACT_CANDIDATE", false, "IMAGE_SPACE_ONLY_NO_CONTACT_ESTABLISHMENT"))
            bodies.size == 2 && !hasVisibility -> listOf(CandidateContactHyperedge("$id:pair", bodies.map { it.bodyHypothesisId }, "UNRESOLVED_PAIR_CONTACT_CANDIDATE", false, "IMAGE_SPACE_ONLY_NO_CONTACT_ESTABLISHMENT"))
            else -> emptyList()
        }
        val ambiguous = bodies.any { it.identityIdentifiability == Gate3Identifiability.NOT_IDENTIFIABLE } || upstreamGlobalIdentityAmbiguous(input) || bodies.size >= 3 || hasVisibility
        val topologyAlternatives = topologyParticipants(input, participantSet)
        return EventHypothesis(
            id, start, end, refs, alternatives, causes, contact,
            if (orderingUnresolved) EventOrderingStatus.UNRESOLVED_SIMULTANEOUS_OR_ORDER else EventOrderingStatus.NOT_APPLICABLE,
            if (ambiguous || orderingUnresolved) Gate3Identifiability.NOT_IDENTIFIABLE else Gate3Identifiability.WEAKLY_IDENTIFIABLE,
            Gate3WeightSemantics.RELATIVE_SCORE,
            listOf("EVENT_TIME_IS_INTERVAL", "NO_MECHANICS_PARAMETER_ESTIMATED"),
            topologyAlternatives.map { it.topologyId }.distinct().sorted(),
            topologyAlternatives,
        )
    }

    private fun nearPassEvents(input: AnonymousBodyObservationProduct, startIndex: Int): List<EventHypothesis> {
        val candidates = mutableListOf<EventHypothesis>()
        input.bodyHypotheses.sortedBy { it.bodyHypothesisId }.forEachIndexed { leftIndex, left ->
            input.bodyHypotheses.drop(leftIndex + 1).sortedBy { it.bodyHypothesisId }.forEach { right ->
                val matches = left.bodyStates.filter { it.locationObserved }.mapNotNull { l ->
                    right.bodyStates.firstOrNull { it.decodedFrameId == l.decodedFrameId && it.locationObserved }?.let { l to it }
                }
                val closest = matches.mapNotNull { (l, r) ->
                    val distance = if (l.centerXPx == null || l.centerYPx == null || r.centerXPx == null || r.centerYPx == null) null else hypot(l.centerXPx - r.centerXPx, l.centerYPx - r.centerYPx)
                    distance?.let { Triple(l, r, it) }
                }.minByOrNull { it.third } ?: return@forEach
                val radius = ((closest.first.inferredExtentRadiusPx ?: 0.0) + (closest.second.inferredExtentRadiusPx ?: 0.0)) * configuration.nearPassDistanceMultiplier
                if (closest.third <= radius && !hasClusteredDiscontinuity(left, right)) {
                    val interval = pairSupportInterval(left, right, closest.first.decodedFrameId)
                    val participants = listOf(EventParticipantHypothesis(left.bodyHypothesisId, EventParticipantKind.BODY, "near_pass"), EventParticipantHypothesis(right.bodyHypothesisId, EventParticipantKind.BODY, "near_pass"))
                    val topologyAlternatives = topologyParticipants(input, participants)
                    candidates += EventHypothesis(
                        "event_%03d".format(startIndex + candidates.size), interval.first, interval.second,
                        listOf(stateRef(left, closest.first), stateRef(right, closest.second)),
                        listOf(participants),
                        listOf(EventCauseHypothesis(EventCause.NO_PHYSICAL_CONTACT_SUPPORTED, 1.0, listOf("projected_proximity_or_overlap_without_discontinuity"))),
                        emptyList(), EventOrderingStatus.NOT_APPLICABLE,
                        if (upstreamGlobalIdentityAmbiguous(input)) Gate3Identifiability.NOT_IDENTIFIABLE else Gate3Identifiability.WEAKLY_IDENTIFIABLE,
                        Gate3WeightSemantics.RELATIVE_SCORE, listOf("PROJECTED_GEOMETRY_IS_NOT_CONTACT"),
                        topologyAlternatives.map { it.topologyId }.distinct().sorted(), topologyAlternatives,
                    )
                }
            }
        }
        return candidates
    }

    private fun hasClusteredDiscontinuity(left: AnonymousBodyHypothesis, right: AnonymousBodyHypothesis): Boolean =
        changeAtoms(left).any { leftAtom -> changeAtoms(right).any { rightAtom -> kotlin.math.abs(leftAtom.timeUs - rightAtom.timeUs) <= configuration.temporalClusteringUs } }

    private fun upstreamGlobalIdentityAmbiguous(input: AnonymousBodyObservationProduct): Boolean {
        val alternatives = input.globalIdentityHypotheses
        if (alternatives.any { it.identifiability == Gate3Identifiability.NOT_IDENTIFIABLE }) return true
        return alternatives.map { it.selectedIdentityLinkIds.sorted() to it.unassignedBodyHypothesisIds.sorted() }.distinct().size > 1
    }

    private fun identityTopologies(input: AnonymousBodyObservationProduct): List<Gate4IdentityTopology> {
        if (input.bodyHypotheses.isEmpty()) return emptyList()
        val bodyIds = input.bodyHypotheses.map { it.bodyHypothesisId }.toSet()
        val linksById = input.identityLinkCandidates.associateBy { it.identityLinkId }
        val hypotheses = input.globalIdentityHypotheses.ifEmpty {
            listOf(org.framechanics.app.gate3.contract.GlobalIdentityHypothesis(
                "topology_unresolved_default", emptyList(), bodyIds.sorted(), 0.0,
                Gate3WeightSemantics.UNWEIGHTED_SET,
                if (input.bodyHypotheses.any { it.identityIdentifiability == Gate3Identifiability.NOT_IDENTIFIABLE }) Gate3Identifiability.NOT_IDENTIFIABLE else Gate3Identifiability.INSUFFICIENT_DATA,
            ))
        }
        return hypotheses.map { topology ->
            val mapping = topology.bodyIdentityMapping.ifEmpty {
                deriveTopologyMapping(topology.globalIdentityHypothesisId, bodyIds, topology.selectedIdentityLinkIds.mapNotNull(linksById::get))
            }
            val supporting = topology.supportingObservationIds.ifEmpty {
                input.bodyHypotheses.filter { it.bodyHypothesisId in mapping }.flatMap { body ->
                    body.supportingTrackletIds + body.supportingMotionGroupIds + body.bodyStates.map { stateRef(body, it) }
                }.distinct().sorted()
            }
            Gate4IdentityTopology(
                topology.globalIdentityHypothesisId, mapping, topology.selectedIdentityLinkIds,
                topology.unassignedBodyHypothesisIds, supporting, topology.relativeScore,
                topology.weightSemantics, topology.identifiability,
                topology.pruningProvenance.ifEmpty { input.pruningDiagnostics.map { "${it.hypothesisId}:${it.reason}:${it.deterministicRank}" }.distinct().sorted() },
                topology.dependencyGroupIds.ifEmpty { listOf("gate3_identity:${topology.globalIdentityHypothesisId}") },
            )
        }.sortedBy { it.topologyId }
    }

    private fun topologyParticipants(
        input: AnonymousBodyObservationProduct,
        participants: List<EventParticipantHypothesis>,
    ): List<TopologyParticipantAlternative> = identityTopologies(input).map { topology ->
        TopologyParticipantAlternative(topology.topologyId, participants.map { participant ->
            if (participant.kind == EventParticipantKind.BODY) participant.copy(participantId = topology.bodyIdentityMapping[participant.participantId] ?: participant.participantId)
            else participant
        })
    }

    private fun deriveTopologyMapping(
        topologyId: String,
        bodyIds: Set<String>,
        links: List<org.framechanics.app.gate3.contract.IdentityLinkCandidate>,
    ): Map<String, String> {
        val adjacency = bodyIds.associateWith { mutableSetOf<String>() }
        links.forEach { link ->
            adjacency.getValue(link.predecessorBodyHypothesisId) += link.successorBodyHypothesisId
            adjacency.getValue(link.successorBodyHypothesisId) += link.predecessorBodyHypothesisId
        }
        val remaining = bodyIds.toMutableSet()
        val components = mutableListOf<List<String>>()
        while (remaining.isNotEmpty()) {
            val pending = java.util.ArrayDeque<String>().apply { add(remaining.min()) }
            val component = mutableSetOf<String>()
            while (pending.isNotEmpty()) {
                val current = pending.removeFirst()
                if (!component.add(current)) continue
                adjacency.getValue(current).sorted().forEach(pending::addLast)
            }
            remaining.removeAll(component)
            components += component.sorted()
        }
        return components.sortedBy { it.first() }.flatMapIndexed { index, component ->
            component.map { it to "$topologyId:body_%03d".format(index) }
        }.toMap()
    }

    private fun pairSupportInterval(left: AnonymousBodyHypothesis, right: AnonymousBodyHypothesis, decodedFrameId: String): Pair<Long, Long> {
        val times = listOf(left, right).flatMap { body ->
            val states = body.bodyStates.sortedBy { it.presentationTimeUs }
            val index = states.indexOfFirst { it.decodedFrameId == decodedFrameId }
            listOfNotNull(states.getOrNull(index - 1), states.getOrNull(index), states.getOrNull(index + 1)).map { it.presentationTimeUs }
        }
        return Pair(times.min(), times.max())
    }

    private fun velocity(a: BodyStateObservation, b: BodyStateObservation): Pair<Double, Double>? {
        val dt = (b.presentationTimeUs - a.presentationTimeUs) / 1_000_000.0
        if (dt <= 0.0 || !a.locationObserved || !b.locationObserved || a.centerXPx == null || a.centerYPx == null || b.centerXPx == null || b.centerYPx == null) return null
        return Pair((b.centerXPx - a.centerXPx) / dt, (b.centerYPx - a.centerYPx) / dt)
    }

    private fun stateRef(body: AnonymousBodyHypothesis, state: BodyStateObservation): String =
        "${body.bodyHypothesisId}:${state.decodedFrameId}:${state.presentationTimeUs}"

    private fun supportWindow(atom: Atom): Pair<Long, Long> {
        val states = atom.body.bodyStates.sortedBy { it.presentationTimeUs }
        return Pair(states.getOrElse(atom.index - 1) { states.first() }.presentationTimeUs, states.getOrElse(atom.index + 1) { states.last() }.presentationTimeUs)
    }

    private fun supportStates(atom: Atom): List<BodyStateObservation> {
        val states = atom.body.bodyStates.sortedBy { it.presentationTimeUs }
        return listOfNotNull(states.getOrNull(atom.index - 1), states.getOrNull(atom.index), states.getOrNull(atom.index + 1)).distinct()
    }

    private enum class AtomKind { MOTION_DISCONTINUITY, VISIBILITY_CHANGE }
    private data class Atom(val body: AnonymousBodyHypothesis, val index: Int, val timeUs: Long, val kind: AtomKind)
}
