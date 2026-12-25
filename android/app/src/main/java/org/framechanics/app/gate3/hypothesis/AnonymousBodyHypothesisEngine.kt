package org.framechanics.app.gate3.hypothesis

import org.framechanics.app.gate3.contract.AnonymousBodyHypothesis
import org.framechanics.app.gate3.contract.BodyBirthReason
import org.framechanics.app.gate3.contract.BodyStateObservation
import org.framechanics.app.gate3.contract.BodyTerminationReason
import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.Gate3AnalysisConfiguration
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.GlobalIdentityHypothesis
import org.framechanics.app.gate3.contract.IdentityLinkCandidate
import org.framechanics.app.gate3.contract.MotionGroupObservation
import org.framechanics.app.gate3.contract.MotionSourceRole
import org.framechanics.app.gate3.contract.PruningDiagnostic
import org.framechanics.app.gate3.contract.Tracklet
import org.framechanics.app.gate3.contract.VisibilityState
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

data class BodyHypothesisOutput(
    val bodies: List<AnonymousBodyHypothesis>,
    val identityLinks: List<IdentityLinkCandidate>,
    val globalIdentityHypotheses: List<GlobalIdentityHypothesis>,
    val bodyCountMinimum: Int,
    val bodyCountMaximum: Int,
    val bodyCountIdentifiability: Gate3Identifiability,
    val pruningDiagnostics: List<PruningDiagnostic>,
)

class AnonymousBodyHypothesisEngine(private val configuration: Gate3AnalysisConfiguration) {
    private data class Segment(
        val id: String,
        val groups: List<MotionGroupObservation>,
    )

    private data class WorkingGlobalHypothesis(
        val linkIds: List<String>,
        val predecessors: Set<String>,
        val successors: Set<String>,
        val score: Double,
    )

    fun build(
        frames: List<DecodedFrameObservation>,
        motionGroups: List<MotionGroupObservation>,
        tracklets: List<Tracklet>,
    ): BodyHypothesisOutput {
        val frameOrder = frames.withIndex().associate { it.value.decodedFrameId to it.index }
        val trackletById = tracklets.associateBy { it.trackletId }
        val moving = motionGroups.filter { group ->
            val roles = group.sourceRoleScores
            roles.containsKey(MotionSourceRole.ANONYMOUS_BODY_CANDIDATE) &&
                group.supportingTrackletIds.size >= MINIMUM_BODY_SUPPORT_TRACKLETS
        }
        val segments = buildSegments(moving, frameOrder).filter {
            it.groups.map { group -> group.decodedFrameId }.distinct().size >= MINIMUM_BODY_SUPPORT_FRAMES
        }
        val initialBodies = segments.mapIndexed { index, segment ->
            segmentToBody("body_hypothesis_$index", segment, frames, frameOrder, trackletById)
        }
        val links = buildIdentityLinks(initialBodies, frames, frameOrder)
        val (global, pruned) = buildGlobalHypotheses(initialBodies, links)
        val candidateCounts = links.groupingBy { it.predecessorBodyHypothesisId }.eachCount()
        val incomingCounts = links.groupingBy { it.successorBodyHypothesisId }.eachCount()
        val ambiguousBodyIds = buildSet {
            candidateCounts.filterValues { it > 1 }.keys.forEach(::add)
            incomingCounts.filterValues { it > 1 }.keys.forEach(::add)
        }
        val linkedBodyIds = links.flatMap { listOf(it.predecessorBodyHypothesisId, it.successorBodyHypothesisId) }.toSet()
        val bodies = initialBodies.map { body ->
            val competitors = links.filter {
                it.predecessorBodyHypothesisId == body.bodyHypothesisId ||
                    it.successorBodyHypothesisId == body.bodyHypothesisId
            }.flatMap { listOf(it.predecessorBodyHypothesisId, it.successorBodyHypothesisId) }
                .filter { it != body.bodyHypothesisId }.distinct().sorted()
            val identifiability = when {
                body.bodyHypothesisId in ambiguousBodyIds -> Gate3Identifiability.NOT_IDENTIFIABLE
                body.bodyHypothesisId in linkedBodyIds -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
                else -> Gate3Identifiability.IDENTIFIABLE
            }
            val gapStates = predictedGapStates(body, links, initialBodies, frames, frameOrder)
            body.copy(
                bodyStates = (body.bodyStates + gapStates).distinctBy { it.decodedFrameId }.sortedBy { it.presentationTimeUs },
                identityIdentifiability = identifiability,
                competingBodyHypothesisIds = competitors,
                terminationReason = when {
                    links.any { it.predecessorBodyHypothesisId == body.bodyHypothesisId } ->
                        BodyTerminationReason.FULLY_OCCLUDED
                    body.terminationReason == BodyTerminationReason.ACTIVE_AT_RECORDING_END ->
                        BodyTerminationReason.RECORDING_ENDED
                    else -> body.terminationReason
                },
            )
        }
        val bounds = bodyCountBounds(bodies, frames)
        return BodyHypothesisOutput(
            bodies = bodies,
            identityLinks = links,
            globalIdentityHypotheses = global,
            bodyCountMinimum = bounds.first,
            bodyCountMaximum = bounds.second,
            bodyCountIdentifiability = if (bounds.second == 0) {
                Gate3Identifiability.INSUFFICIENT_DATA
            } else {
                Gate3Identifiability.NOT_IDENTIFIABLE
            },
            pruningDiagnostics = pruned,
        )
    }

    private fun buildSegments(
        groups: List<MotionGroupObservation>,
        frameOrder: Map<String, Int>,
    ): List<Segment> {
        if (groups.isEmpty()) return emptyList()
        val sorted = groups.sortedWith(compareBy<MotionGroupObservation> { frameOrder[it.decodedFrameId] ?: Int.MAX_VALUE }
            .thenBy { it.motionGroupId })
        val parent = IntArray(sorted.size) { it }
        fun find(index: Int): Int {
            if (parent[index] != index) parent[index] = find(parent[index])
            return parent[index]
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[max(ra, rb)] = minOf(ra, rb)
        }
        for (a in sorted.indices) for (b in a + 1 until sorted.size) {
            val orderA = frameOrder[sorted[a].decodedFrameId] ?: continue
            val orderB = frameOrder[sorted[b].decodedFrameId] ?: continue
            if (orderB - orderA > 1) break
            if (orderB <= orderA) continue
            val shared = sorted[a].supportingTrackletIds.toSet().intersect(sorted[b].supportingTrackletIds.toSet()).size
            val spatial = hypot(sorted[a].centerXPx - sorted[b].centerXPx, sorted[a].centerYPx - sorted[b].centerYPx)
            val motion = hypot(
                sorted[a].residualMotionXPx - sorted[b].residualMotionXPx,
                sorted[a].residualMotionYPx - sorted[b].residualMotionYPx,
            )
            if (shared >= 2 && spatial <= MAXIMUM_CONSECUTIVE_GROUP_DISTANCE_PX && motion <= 3.0) union(a, b)
        }
        return sorted.indices.groupBy(::find).toSortedMap().values.mapIndexed { index, indices ->
            Segment("body_segment_$index", indices.map { sorted[it] })
        }
    }

    private fun segmentToBody(
        bodyId: String,
        segment: Segment,
        frames: List<DecodedFrameObservation>,
        frameOrder: Map<String, Int>,
        tracklets: Map<String, Tracklet>,
    ): AnonymousBodyHypothesis {
        val groups = segment.groups.sortedBy { frameOrder[it.decodedFrameId] }
        val states = groups.groupBy { it.decodedFrameId }.values
            .sortedBy { sameFrame -> frameOrder[sameFrame.first().decodedFrameId] }
            .map { sameFrame ->
            val totalSupport = sameFrame.sumOf { it.supportingTrackletIds.size }.coerceAtLeast(1)
            val centerX = sameFrame.sumOf { it.centerXPx * it.supportingTrackletIds.size } / totalSupport
            val centerY = sameFrame.sumOf { it.centerYPx * it.supportingTrackletIds.size } / totalSupport
            val extent = sameFrame.maxOf {
                hypot(it.centerXPx - centerX, it.centerYPx - centerY) + it.extentRadiusPx
            }
            val coherence = sameFrame.sumOf { it.coherenceScore * it.supportingTrackletIds.size } / totalSupport
            val overlap = sameFrame.size > 1 || sameFrame.any { it.visualOverlapGroupIds.isNotEmpty() }
            val group = sameFrame.first()
            BodyStateObservation(
                decodedFrameId = group.decodedFrameId,
                presentationTimeUs = group.presentationTimeUs,
                visibilityState = if (overlap) VisibilityState.MERGED_OBSERVATION else VisibilityState.VISIBLE,
                locationObserved = true,
                centerXPx = centerX,
                centerYPx = centerY,
                inferredExtentRadiusPx = extent,
                locationIntervalRadiusPx = max(1.0, 1.0 / max(coherence, 0.1)),
                supportingMotionGroupIds = sameFrame.map { it.motionGroupId }.sorted(),
                stateSemantics = if (overlap) {
                    "OBSERVED_MOTION_GROUPS_MERGED_WITHIN_FRAME_MEMBERSHIP_AND_IDENTITY_ARE_NOT_RESOLVED"
                } else {
                    "OBSERVED_MOTION_GROUP_LOCATION_IN_ANALYSIS_IMAGE_COORDINATES"
                },
            )
        }
        val supportingTracklets = groups.flatMap { it.supportingTrackletIds }.distinct().sorted()
        val firstGroupOrder = frameOrder[groups.first().decodedFrameId] ?: 0
        val firstTime = groups.first().presentationTimeUs
        val priorSupport = supportingTracklets.any { (tracklets[it]?.firstPresentationTimeUs ?: firstTime) < firstTime }
        val firstState = states.first()
        val lastState = states.last()
        val lastFrame = frames.lastOrNull()
        val birth = when {
            nearBoundary(firstState, frames.firstOrNull()) -> BodyBirthReason.ENTERED_FRAME
            priorSupport -> BodyBirthReason.NEWLY_MOVING_PRIOR_STATIONARY_SUPPORT
            firstGroupOrder > 1 -> BodyBirthReason.NEWLY_OBSERVABLE_REGION
            else -> BodyBirthReason.UNCERTAIN_ORIGIN
        }
        val termination = when {
            lastFrame != null && lastState.decodedFrameId == lastFrame.decodedFrameId ->
                BodyTerminationReason.ACTIVE_AT_RECORDING_END
            nearBoundary(lastState, lastFrame) -> BodyTerminationReason.LEFT_FRAME
            else -> BodyTerminationReason.EVIDENCE_LOST
        }
        // Motion coherence measures agreement within a group; it is not evidence that the group is
        // a physical body rather than a shadow, reflection, parallax residual, or other nuisance.
        // Preserve the upstream role alternatives instead of manufacturing body confidence from
        // coherence.
        val roleScores = groups.flatMap { it.sourceRoleScores.keys }.distinct().associateWith { role ->
            groups.map { it.sourceRoleScores[role] ?: 0.0 }.average().coerceIn(0.0, 1.0)
        }
        val membership = roleScores[MotionSourceRole.ANONYMOUS_BODY_CANDIDATE] ?: 0.0
        return AnonymousBodyHypothesis(
            bodyHypothesisId = bodyId,
            supportingTrackletIds = supportingTracklets,
            supportingMotionGroupIds = groups.map { it.motionGroupId },
            firstPresentationTimeUs = groups.first().presentationTimeUs,
            lastPresentationTimeUs = groups.last().presentationTimeUs,
            bodyStates = states,
            birthReason = birth,
            terminationReason = termination,
            membershipScore = membership,
            membershipScoreSemantics = "RELATIVE_BODY_SUPPORT_SCORE_UNCALIBRATED",
            roleScores = roleScores,
            weightSemantics = Gate3WeightSemantics.RELATIVE_SCORE,
            identityIdentifiability = Gate3Identifiability.IDENTIFIABLE,
            competingBodyHypothesisIds = emptyList(),
        )
    }

    private fun buildIdentityLinks(
        bodies: List<AnonymousBodyHypothesis>,
        frames: List<DecodedFrameObservation>,
        frameOrder: Map<String, Int>,
    ): List<IdentityLinkCandidate> {
        val links = mutableListOf<IdentityLinkCandidate>()
        bodies.forEach { predecessor ->
            val last = predecessor.bodyStates.last()
            val lastOrder = frameOrder[last.decodedFrameId] ?: return@forEach
            val prior = predecessor.bodyStates.dropLast(1).lastOrNull()
            bodies.filter { successor -> successor.firstPresentationTimeUs > predecessor.lastPresentationTimeUs }
                .forEach { successor ->
                    val first = successor.bodyStates.first()
                    val firstOrder = frameOrder[first.decodedFrameId] ?: return@forEach
                    val gapFrames = firstOrder - lastOrder - 1
                    if (gapFrames !in 1..configuration.maximumOcclusionFrames) return@forEach
                    val timeGapSeconds = (first.presentationTimeUs - last.presentationTimeUs) / 1_000_000.0
                    val velocityX = prior?.let {
                        val dt = (last.presentationTimeUs - it.presentationTimeUs) / 1_000_000.0
                        if (dt > 0.0) (requireNotNull(last.centerXPx) - requireNotNull(it.centerXPx)) / dt else 0.0
                    } ?: 0.0
                    val velocityY = prior?.let {
                        val dt = (last.presentationTimeUs - it.presentationTimeUs) / 1_000_000.0
                        if (dt > 0.0) (requireNotNull(last.centerYPx) - requireNotNull(it.centerYPx)) / dt else 0.0
                    } ?: 0.0
                    val predictedX = requireNotNull(last.centerXPx) + velocityX * timeGapSeconds
                    val predictedY = requireNotNull(last.centerYPx) + velocityY * timeGapSeconds
                    val positionResidual = hypot(
                        requireNotNull(first.centerXPx) - predictedX,
                        requireNotNull(first.centerYPx) - predictedY,
                    )
                    val maximumResidual = max(20.0, (last.inferredExtentRadiusPx ?: 0.0) +
                        (first.inferredExtentRadiusPx ?: 0.0) + gapFrames * 8.0)
                    if (positionResidual > maximumResidual) return@forEach
                    val successorNext = successor.bodyStates.drop(1).firstOrNull()
                    val successorVx = successorNext?.let {
                        val dt = (it.presentationTimeUs - first.presentationTimeUs) / 1_000_000.0
                        if (dt > 0.0) (requireNotNull(it.centerXPx) - requireNotNull(first.centerXPx)) / dt else 0.0
                    } ?: velocityX
                    val successorVy = successorNext?.let {
                        val dt = (it.presentationTimeUs - first.presentationTimeUs) / 1_000_000.0
                        if (dt > 0.0) (requireNotNull(it.centerYPx) - requireNotNull(first.centerYPx)) / dt else 0.0
                    } ?: velocityY
                    val velocityResidual = hypot(successorVx - velocityX, successorVy - velocityY)
                    val scaleRatio = safeRatio(first.inferredExtentRadiusPx, last.inferredExtentRadiusPx)
                    val scalePenalty = scaleRatio?.let { abs(it - 1.0) } ?: 0.5
                    val score = 1.0 / (1.0 + positionResidual / maximumResidual + velocityResidual / 200.0 + scalePenalty)
                    links += IdentityLinkCandidate(
                        identityLinkId = "identity_link_${predecessor.bodyHypothesisId}_to_${successor.bodyHypothesisId}",
                        predecessorBodyHypothesisId = predecessor.bodyHypothesisId,
                        successorBodyHypothesisId = successor.bodyHypothesisId,
                        temporalGapUs = first.presentationTimeUs - last.presentationTimeUs,
                        predictedPositionResidualPx = positionResidual,
                        velocityContinuityResidualPxPerSecond = velocityResidual,
                        appearanceDissimilarityScore = null,
                        scaleChangeRatio = scaleRatio,
                        relativeScore = score,
                        evidence = listOf(
                            "Constant-image-velocity prediction with growing gap tolerance",
                            "Image-space extent consistency",
                            "No semantic, event, contact, or physics evidence used",
                        ),
                    )
                }
        }
        return links.sortedWith(compareByDescending<IdentityLinkCandidate> { it.relativeScore }.thenBy { it.identityLinkId })
    }

    private fun buildGlobalHypotheses(
        bodies: List<AnonymousBodyHypothesis>,
        links: List<IdentityLinkCandidate>,
    ): Pair<List<GlobalIdentityHypothesis>, List<PruningDiagnostic>> {
        var beam = listOf(WorkingGlobalHypothesis(emptyList(), emptySet(), emptySet(), 0.0))
        val pruning = mutableListOf<PruningDiagnostic>()
        links.forEach { link ->
            val expanded = buildList {
                addAll(beam)
                beam.filter {
                    link.predecessorBodyHypothesisId !in it.predecessors &&
                        link.successorBodyHypothesisId !in it.successors
                }.forEach { hypothesis ->
                    add(
                        WorkingGlobalHypothesis(
                            hypothesis.linkIds + link.identityLinkId,
                            hypothesis.predecessors + link.predecessorBodyHypothesisId,
                            hypothesis.successors + link.successorBodyHypothesisId,
                            hypothesis.score + link.relativeScore,
                        ),
                    )
                }
            }.distinctBy { it.linkIds.sorted() }
                .sortedWith(
                    compareByDescending<WorkingGlobalHypothesis> { it.linkIds.size }
                        .thenByDescending { it.score }
                        .thenBy { it.linkIds.joinToString() },
                )
            val retainedLimit = max(configuration.maximumGlobalHypotheses * 4, 8)
            expanded.drop(retainedLimit).forEachIndexed { index, removed ->
                pruning += PruningDiagnostic(
                    hypothesisId = "working_identity_${removed.linkIds.sorted().joinToString("_")}",
                    reason = "DETERMINISTIC_BEAM_LIMIT_$retainedLimit",
                    relativeScore = removed.score,
                    deterministicRank = retainedLimit + index + 1,
                )
            }
            beam = expanded.take(retainedLimit)
        }
        val ranked = beam.sortedWith(
            compareByDescending<WorkingGlobalHypothesis> { it.linkIds.size }
                .thenByDescending { it.score }
                .thenBy { it.linkIds.joinToString() },
        )
        val kept = ranked.take(max(configuration.maximumGlobalHypotheses, 2))
        ranked.drop(kept.size).forEachIndexed { index, removed ->
            pruning += PruningDiagnostic(
                hypothesisId = "working_identity_${removed.linkIds.sorted().joinToString("_")}",
                reason = "FINAL_TOP_K_LIMIT_${configuration.maximumGlobalHypotheses}",
                relativeScore = removed.score,
                deterministicRank = kept.size + index + 1,
            )
        }
        val structurallyBranched = links.groupingBy { it.predecessorBodyHypothesisId }.eachCount().any { it.value > 1 } ||
            links.groupingBy { it.successorBodyHypothesisId }.eachCount().any { it.value > 1 }
        val closeScores = kept.size >= 2 &&
            abs(kept[0].score - kept[1].score) <= 0.10 * max(1.0, abs(kept[0].score))
        // Scores are deliberately uncalibrated. A structurally branched association cannot become
        // identifiable merely because the provisional constant-velocity score has a clear maximum.
        val ambiguous = structurallyBranched || closeScores
        val allBodyIds = bodies.map { it.bodyHypothesisId }.toSet()
        return kept.mapIndexed { index, hypothesis ->
            val assigned = links.filter { it.identityLinkId in hypothesis.linkIds }
                .flatMap { listOf(it.predecessorBodyHypothesisId, it.successorBodyHypothesisId) }.toSet()
            val topologyId = "global_identity_hypothesis_$index"
            val mapping = topologyMapping(topologyId, allBodyIds, links.filter { it.identityLinkId in hypothesis.linkIds })
            val supporting = bodies.filter { it.bodyHypothesisId in mapping }
                .flatMap { body -> body.supportingTrackletIds + body.supportingMotionGroupIds + body.bodyStates.map { "${body.bodyHypothesisId}:${it.decodedFrameId}:${it.presentationTimeUs}" } }
                .distinct().sorted()
            GlobalIdentityHypothesis(
                globalIdentityHypothesisId = topologyId,
                selectedIdentityLinkIds = hypothesis.linkIds.sorted(),
                unassignedBodyHypothesisIds = (allBodyIds - assigned).sorted(),
                relativeScore = hypothesis.score,
                weightSemantics = Gate3WeightSemantics.RELATIVE_SCORE,
                identifiability = when {
                    links.isEmpty() -> Gate3Identifiability.INSUFFICIENT_DATA
                    ambiguous -> Gate3Identifiability.NOT_IDENTIFIABLE
                    else -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
                },
                bodyIdentityMapping = mapping,
                supportingObservationIds = supporting,
                pruningProvenance = pruning.map { "${it.hypothesisId}:${it.reason}:${it.deterministicRank}" }.distinct().sorted(),
                dependencyGroupIds = listOf("gate3_identity:${topologyId}"),
            )
        } to pruning.distinctBy { it.hypothesisId to it.reason }.sortedBy { it.deterministicRank }
    }

    private fun topologyMapping(
        topologyId: String,
        bodyIds: Set<String>,
        selectedLinks: List<IdentityLinkCandidate>,
    ): Map<String, String> {
        val adjacency = bodyIds.associateWith { mutableSetOf<String>() }
        selectedLinks.forEach { link ->
            adjacency.getValue(link.predecessorBodyHypothesisId) += link.successorBodyHypothesisId
            adjacency.getValue(link.successorBodyHypothesisId) += link.predecessorBodyHypothesisId
        }
        val remaining = bodyIds.toMutableSet()
        val components = mutableListOf<List<String>>()
        while (remaining.isNotEmpty()) {
            val seed = remaining.min()
            val pending = ArrayDeque(listOf(seed))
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

    private fun predictedGapStates(
        body: AnonymousBodyHypothesis,
        links: List<IdentityLinkCandidate>,
        bodies: List<AnonymousBodyHypothesis>,
        frames: List<DecodedFrameObservation>,
        frameOrder: Map<String, Int>,
    ): List<BodyStateObservation> {
        val outgoing = links.filter { it.predecessorBodyHypothesisId == body.bodyHypothesisId }
        if (outgoing.isEmpty()) return emptyList()
        val successorStarts = outgoing.mapNotNull { link ->
            bodies.singleOrNull { it.bodyHypothesisId == link.successorBodyHypothesisId }?.bodyStates?.firstOrNull()
        }
        val last = body.bodyStates.last()
        val lastOrder = frameOrder[last.decodedFrameId] ?: return emptyList()
        val furthest = successorStarts.maxOfOrNull { frameOrder[it.decodedFrameId] ?: lastOrder } ?: lastOrder
        val prior = body.bodyStates.dropLast(1).lastOrNull()
        val vx = prior?.let {
            val dt = (last.presentationTimeUs - it.presentationTimeUs) / 1_000_000.0
            if (dt > 0.0) (requireNotNull(last.centerXPx) - requireNotNull(it.centerXPx)) / dt else 0.0
        } ?: 0.0
        val vy = prior?.let {
            val dt = (last.presentationTimeUs - it.presentationTimeUs) / 1_000_000.0
            if (dt > 0.0) (requireNotNull(last.centerYPx) - requireNotNull(it.centerYPx)) / dt else 0.0
        } ?: 0.0
        val ambiguous = outgoing.size > 1
        return (lastOrder + 1 until furthest).mapNotNull { index ->
            val frame = frames.getOrNull(index) ?: return@mapNotNull null
            val dt = (frame.decoderPresentationTimeUs - last.presentationTimeUs) / 1_000_000.0
            BodyStateObservation(
                decodedFrameId = frame.decodedFrameId,
                presentationTimeUs = frame.decoderPresentationTimeUs,
                visibilityState = if (ambiguous) VisibilityState.IDENTITY_AMBIGUOUS else VisibilityState.FULLY_OCCLUDED,
                locationObserved = false,
                centerXPx = requireNotNull(last.centerXPx) + vx * dt,
                centerYPx = requireNotNull(last.centerYPx) + vy * dt,
                inferredExtentRadiusPx = last.inferredExtentRadiusPx,
                locationIntervalRadiusPx = (last.locationIntervalRadiusPx ?: 1.0) + 1.5 * (index - lastOrder),
                supportingMotionGroupIds = emptyList(),
                stateSemantics = "INFERRED_CONSTANT_IMAGE_VELOCITY_PREDICTION_NOT_VISIBLE_MEASUREMENT",
            )
        }
    }

    private fun bodyCountBounds(
        bodies: List<AnonymousBodyHypothesis>,
        frames: List<DecodedFrameObservation>,
    ): Pair<Int, Int> {
        if (bodies.isEmpty()) return 0 to 0
        val candidatePerFrame = frames.map { frame ->
            bodies.count { body -> body.bodyStates.any { it.decodedFrameId == frame.decodedFrameId } }
        }
        val maximum = candidatePerFrame.maxOrNull() ?: 0
        val ambiguousExtra = bodies.count { it.identityIdentifiability == Gate3Identifiability.NOT_IDENTIFIABLE }
            .coerceAtMost(maximum)
        // Relative body/nuisance support cannot establish a positive physical-body lower bound.
        // The finite upper value counts only admitted visual candidates, not unseen scene bodies.
        return 0 to maximum + if (ambiguousExtra > 0) 1 else 0
    }

    private fun nearBoundary(state: BodyStateObservation, frame: DecodedFrameObservation?): Boolean {
        frame ?: return false
        val x = state.centerXPx ?: return false
        val y = state.centerYPx ?: return false
        val margin = max(5.0, state.inferredExtentRadiusPx ?: 0.0)
        return x <= margin || y <= margin || x >= frame.analysisWidthPx - margin || y >= frame.analysisHeightPx - margin
    }

    private fun safeRatio(a: Double?, b: Double?): Double? =
        if (a == null || b == null || b <= 1e-9) null else a / b

    companion object {
        private const val MINIMUM_BODY_SUPPORT_TRACKLETS = 3
        private const val MINIMUM_BODY_SUPPORT_FRAMES = 3
        private const val MAXIMUM_CONSECUTIVE_GROUP_DISTANCE_PX = 40.0
    }
}
