package org.framechanics.app.gate6.association

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import org.framechanics.app.identifiability.DeclaredGaugeDirection
import org.framechanics.app.identifiability.LinearizedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.LinearizedParameter
import org.framechanics.app.identifiability.LinearizedTarget
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.identifiability.SensitivityObservation
import org.framechanics.app.uncertainty.DiscreteHypothesisCoordinator
import org.framechanics.app.uncertainty.DiscreteWeightSemantics
import org.framechanics.app.uncertainty.ScientificHypothesisAlternative
import org.framechanics.app.uncertainty.ScientificHypothesisSet
import org.json.JSONArray
import org.json.JSONObject

internal object GeneralizedAudiovisualAssociationInference {
    private data class VisualEvent(val id: String, val world: String, val camera: String, val topology: String,
        val onset: ClosedFloatingPointRange<Double>?, val dependencies: List<String>, val lineageNodeId: String, val modelAdequacy: String)
    private data class Transient(val id: String, val onset: ClosedFloatingPointRange<Double>?, val sigmaSeconds: Double?,
        val dependencies: List<String>, val sourceRoles: List<AudiovisualSourceRole>)

    fun infer(input: AdmittedAudiovisualAssociationEvidence, config: AudiovisualAssociationConfiguration): GeneralizedAudiovisualAssociationProduct {
        val started = System.nanoTime()
        require(config.maximumCandidateEdges > 0 && config.maximumTopologies > 1 && config.maximumEdgesPerTopology > 0 &&
            config.maximumWorkingHypotheses >= config.maximumTopologies && config.nullBranchRelativeScore.isFinite() && config.nullBranchRelativeScore >= 0.0) {
            "AUDIOVISUAL_RESOURCE_CONFIGURATION_INVALID"
        }
        val events = parseEvents(input.visualEventEvidenceJson)
        val transients = parseTransients(input.boundary.acousticTransientEvidenceJson)
        val gauges = timingGauges(input)
        val generated = mutableListOf<AudiovisualAssociationEdge>()
        var considered = 0
        hypotheses@ for (clock in input.clock.hypotheses) for (propagation in input.propagation.propagationHypotheses) for (emission in input.propagation.emissionHypotheses) {
            if (emission.kind == EmissionDelayKind.NO_ACOUSTIC_EMISSION) continue
            for (event in events) for (transient in transients) {
                if (considered >= config.maximumWorkingHypotheses) break@hypotheses
                considered++
                generated += edge(event, transient, clock, propagation, emission, gauges)
            }
        }
        val retainedEdges = retainEdges(generated, config.maximumCandidateEdges)
        val compatible = retainedEdges.filter(AudiovisualAssociationEdge::temporallyCompatible)
        val topologyCandidates = mutableListOf<AudiovisualAssociationTopology>()
        input.clock.hypotheses.forEach { clock ->
            topologyCandidates += topology("topology:null:${clock.hypothesisId}", emptyList(), events, transients, clock.hypothesisId,
                config.nullBranchRelativeScore, AudiovisualTopologyStatus.ALL_NULL, listOf("VISUAL_EVENT_WITH_NO_IDENTIFIABLE_ACOUSTIC_COUNTERPART", "ACOUSTIC_TRANSIENT_WITH_NO_IDENTIFIABLE_VISUAL_SOURCE"))
        }
        compatible.forEach { candidate ->
            topologyCandidates += topology("topology:edge:${candidate.edgeId}", listOf(candidate), events, transients, candidate.clockHypothesisId,
                candidate.relativeScore, if (candidate.identifiability == ScientificIdentifiabilityStatus.IDENTIFIABLE) AudiovisualTopologyStatus.ASSOCIATED_CONDITIONALLY else AudiovisualTopologyStatus.NOT_IDENTIFIABLE,
                listOf("SINGLE_EDGE_TOPOLOGY_DOES_NOT_FORCE_OTHER_EVENTS_OR_TRANSIENTS"))
        }
        compatible.groupBy { it.clockHypothesisId to it.visualEventIds.single() }.values.filter { it.map(AudiovisualAssociationEdge::acousticTransientIds).flatten().distinct().size > 1 }
            .forEach { group -> topologyCandidates += topology("topology:one_to_many:${group.first().clockHypothesisId}:${group.first().visualEventIds.single()}",
                group.sortedByDescending { it.relativeScore }.take(config.maximumEdgesPerTopology), events, transients, group.first().clockHypothesisId,
                group.map { it.relativeScore }.average(), AudiovisualTopologyStatus.MULTIPLE_ASSOCIATIONS, listOf("ONE_VISUAL_EVENT_TO_MULTIPLE_ACOUSTIC_TRANSIENTS")) }
        compatible.groupBy { it.clockHypothesisId to it.acousticTransientIds.single() }.values.filter { it.map(AudiovisualAssociationEdge::visualEventIds).flatten().distinct().size > 1 }
            .forEach { group -> topologyCandidates += topology("topology:many_to_one:${group.first().clockHypothesisId}:${group.first().acousticTransientIds.single()}",
                group.sortedByDescending { it.relativeScore }.take(config.maximumEdgesPerTopology), events, transients, group.first().clockHypothesisId,
                group.map { it.relativeScore }.average(), AudiovisualTopologyStatus.MULTIPLE_ASSOCIATIONS, listOf("MULTIPLE_VISUAL_EVENTS_TO_ONE_UNRESOLVED_TRANSIENT")) }
        input.clock.hypotheses.forEach { clock ->
            val group = compatible.filter { it.clockHypothesisId == clock.hypothesisId }.sortedByDescending { it.relativeScore }.take(config.maximumEdgesPerTopology)
            if (group.size > 1) topologyCandidates += topology("topology:many_to_many:${clock.hypothesisId}", group, events, transients, clock.hypothesisId,
                group.map { it.relativeScore }.average(), AudiovisualTopologyStatus.MULTIPLE_ASSOCIATIONS, listOf("BOUNDED_MANY_TO_MANY_ALTERNATIVE"))
        }
        val distinctTopologies = topologyCandidates.distinctBy { it.edgeIds.sorted() to it.clockHypothesisId }
        val retainedTopologies = retainTopologies(distinctTopologies, input.clock.hypotheses.map { it.hypothesisId }, config.maximumTopologies)
        val retainedIds = retainedTopologies.map { it.topologyId }.toSet()
        val pruning = distinctTopologies.filter { it.topologyId !in retainedIds }.sortedByDescending { it.relativeScore }.mapIndexed { index, value ->
            AudiovisualPruningRecord(value.topologyId, index + 1, value.relativeScore, "DETERMINISTIC_RESOURCE_BOUND_NULL_AND_CLOCK_ALTERNATIVES_PROTECTED")
        }
        val coordination = DiscreteHypothesisCoordinator.coordinate(ScientificHypothesisSet("audiovisual_association_topologies",
            retainedTopologies.map { value -> ScientificHypothesisAlternative(value.topologyId, value.status.name, value.clockHypothesisId ?: "NO_CLOCK_SELECTION",
                value.relativeScore, null, value.dependencyGroupIds, value.edgeIds, value.diagnostics, true) },
            DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, true, null))
        val missingTiming = (events.isNotEmpty() && events.all { it.onset == null }) ||
            (transients.isNotEmpty() && transients.all { it.onset == null })
        val inadequate = input.clock.hypotheses.all { it.kind == AudiovisualClockRelationKind.UNSUPPORTED || it.resetState == ClockResetState.RESET_ESTABLISHED }
        val clockUnknown = input.clock.hypotheses.all { it.kind == AudiovisualClockRelationKind.NOT_IDENTIFIABLE }
        val ambiguous = retainedTopologies.count { it.edgeIds.isNotEmpty() } != 1 || retainedTopologies.any { it.status != AudiovisualTopologyStatus.ASSOCIATED_CONDITIONALLY }
        val status = when {
            inadequate -> AudiovisualAssociationStatus.MODEL_INADEQUATE
            events.isEmpty() && transients.isEmpty() -> AudiovisualAssociationStatus.INSUFFICIENT_DATA
            events.isEmpty() -> AudiovisualAssociationStatus.NO_VISUAL_SOURCE_SUPPORTED
            transients.isEmpty() -> AudiovisualAssociationStatus.NO_ACOUSTIC_COUNTERPART_SUPPORTED
            missingTiming -> AudiovisualAssociationStatus.INSUFFICIENT_DATA
            clockUnknown -> AudiovisualAssociationStatus.CLOCK_RELATION_NOT_IDENTIFIABLE
            compatible.isEmpty() -> AudiovisualAssociationStatus.ASSOCIATION_NOT_IDENTIFIABLE
            ambiguous -> AudiovisualAssociationStatus.MULTIPLE_ASSOCIATIONS
            else -> AudiovisualAssociationStatus.BOUNDED_MIXTURE
        }
        val dependencies = (input.clock.dependencyGroupIds + input.propagation.dependencyGroupIds + events.flatMap { it.dependencies } + transients.flatMap { it.dependencies }).distinct()
        val visualRoot = input.context.graph.nodes.single { it.nodeKind == org.framechanics.app.lineage.LineageNodeKind.GENERALIZED_EVENT_MIXTURE }
        return GeneralizedAudiovisualAssociationProduct(visualRoot.nodeId, visualRoot.payloadSha256,
            input.boundary.sourceAcousticNodeId, input.boundary.sourceAcousticSha256,
            input.clock.evidenceId, input.propagation.evidenceId, input.clock.hypotheses, input.propagation.propagationHypotheses,
            input.propagation.emissionHypotheses, status, retainedEdges, retainedTopologies, gauges, pruning,
            if (status == AudiovisualAssociationStatus.BOUNDED_MIXTURE) ScientificIdentifiabilityStatus.IDENTIFIABLE
            else if (status == AudiovisualAssociationStatus.INSUFFICIENT_DATA) ScientificIdentifiabilityStatus.INSUFFICIENT_DATA
            else ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            if (inadequate) "INADEQUATE" else "ADEQUATE_CONDITIONALLY",
            AudiovisualAssociationPerformance(events.size, transients.size, input.clock.hypotheses.size, generated.size, retainedEdges.size,
                distinctTopologies.size, retainedTopologies.size, pruning.size,
                retainedEdges.size * 720L + retainedTopologies.size * 640L + input.clock.hypotheses.size * 320L, System.nanoTime() - started),
            dependencies, listOf("NO_NEAREST_EVENT_MATCHING", "NO_IMPLICIT_CLOCK_SYNCHRONIZATION", "NO_MECHANICS_OR_MATERIAL_ASSOCIATION_AUTHORITY",
                "EVENT_PARTICIPANT_NOT_ACOUSTIC_SOURCE", "NULL_AND_UNRELATED_BRANCHES_FIRST_CLASS", "RELATIVE_SCORES_NOT_PROBABILITIES") + coordination.diagnostics)
    }

    private fun edge(event: VisualEvent, transient: Transient, clock: AudiovisualClockHypothesis, propagation: AcousticPropagationHypothesis,
        emission: AcousticEmissionHypothesis, gauges: List<AudiovisualTimingGauge>): AudiovisualAssociationEdge {
        val mapped = map(event.onset, clock)
        val predicted = if (mapped != null && propagation.delaySeconds != null && emission.delaySeconds != null)
            (mapped.start + propagation.delaySeconds.start + emission.delaySeconds.start)..
                (mapped.endInclusive + propagation.delaySeconds.endInclusive + emission.delaySeconds.endInclusive) else null
        val compatible = when {
            clock.kind == AudiovisualClockRelationKind.UNSUPPORTED || clock.resetState == ClockResetState.RESET_ESTABLISHED -> false
            predicted == null || transient.onset == null -> clock.kind in setOf(AudiovisualClockRelationKind.DOCUMENTED_COMPARABLE, AudiovisualClockRelationKind.NOT_IDENTIFIABLE)
            else -> overlaps(predicted, transient.onset)
        }
        val uncertainty = combinedUncertainty(event.onset, transient, clock, propagation.delaySeconds, emission.delaySeconds)
        val overlapFraction = if (predicted != null && transient.onset != null && compatible) {
            val intersection = max(0.0, min(predicted.endInclusive, transient.onset.endInclusive) - max(predicted.start, transient.onset.start))
            val union = max(predicted.endInclusive, transient.onset.endInclusive) - min(predicted.start, transient.onset.start)
            if (union <= 0.0) 1.0 else intersection / union
        } else if (compatible) .25 else 0.0
        val score = (0.25 + 0.75 * overlapFraction) * clock.relativeScore * propagation.relativeScore * emission.relativeScore
        val individual = clock.independentlyCalibrated && propagation.independentlyCalibrated && emission.independentlyCalibrated &&
            gauges.all { it.individualStatus == ScientificIdentifiabilityStatus.IDENTIFIABLE }
        val id = "av_edge:${event.id}:${transient.id}:${clock.hypothesisId}:${propagation.hypothesisId}:${emission.hypothesisId}"
        return AudiovisualAssociationEdge(id, listOf(event.id), listOf(transient.id), clock.hypothesisId, propagation.hypothesisId, emission.hypothesisId,
            predicted, transient.onset, uncertainty, compatible, (transient.sourceRoles + propagation.sourceRoles + AudiovisualSourceRole.UNRELATED_SOURCE).distinct(),
            score, if (compatible && individual) ScientificIdentifiabilityStatus.IDENTIFIABLE else ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            (event.dependencies + transient.dependencies + clock.dependencyGroupIds + propagation.dependencyGroupIds + emission.dependencyGroupIds).distinct(),
            buildList { add("TEMPORAL_COMPATIBILITY_USES_MAPPED_INTERVAL_AND_EXPLICIT_DELAYS_NOT_NEAREST_CENTRE"); add("SOURCE_ROLE_REMAINS_ALTERNATIVE")
                if (!compatible) add("TIMING_OR_CLOCK_MODEL_INCOMPATIBLE"); if (!individual) add("CLOCK_PROPAGATION_EMISSION_INDIVIDUAL_TERMS_NOT_IDENTIFIABLE") })
    }

    private fun topology(id: String, edges: List<AudiovisualAssociationEdge>, events: List<VisualEvent>, transients: List<Transient>, clock: String?, score: Double,
        status: AudiovisualTopologyStatus, diagnostics: List<String>): AudiovisualAssociationTopology {
        val matchedEvents = edges.flatMap { it.visualEventIds }.toSet(); val matchedTransients = edges.flatMap { it.acousticTransientIds }.toSet()
        val unmatchedEvents = events.map { it.id }.filterNot(matchedEvents::contains); val unmatchedTransients = transients.map { it.id }.filterNot(matchedTransients::contains)
        return AudiovisualAssociationTopology(id, edges.map { it.edgeId }, unmatchedEvents, unmatchedTransients, unmatchedTransients, clock, status, score,
            AudiovisualWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, edges.flatMap { it.dependencyGroupIds }.distinct(), diagnostics + buildList {
                if (unmatchedEvents.isNotEmpty()) add("VISUAL_EVENT_WITH_NO_IDENTIFIABLE_ACOUSTIC_COUNTERPART")
                if (unmatchedTransients.isNotEmpty()) add("ACOUSTIC_TRANSIENT_WITH_NO_IDENTIFIABLE_VISUAL_SOURCE")
                if (unmatchedTransients.isNotEmpty()) add("UNRELATED_OFFSCREEN_SPEECH_MUSIC_SUPPORT_OR_HIDDEN_SOURCE_RETAINED")
            })
    }

    private fun retainEdges(edges: List<AudiovisualAssociationEdge>, maximum: Int): List<AudiovisualAssociationEdge> {
        if (edges.size <= maximum) return edges.sortedBy { it.edgeId }
        val protected = edges.groupBy { it.clockHypothesisId }.values.mapNotNull { it.maxWithOrNull(compareBy<AudiovisualAssociationEdge> { it.relativeScore }.thenByDescending { it.edgeId }) }
        return (protected + edges.sortedWith(compareByDescending<AudiovisualAssociationEdge> { it.temporallyCompatible }.thenByDescending { it.relativeScore }.thenBy { it.edgeId }))
            .distinctBy { it.edgeId }.take(maximum).sortedBy { it.edgeId }
    }

    private fun retainTopologies(values: List<AudiovisualAssociationTopology>, clockIds: List<String>, maximum: Int): List<AudiovisualAssociationTopology> {
        val protected = mutableListOf<AudiovisualAssociationTopology>()
        values.filter { it.status == AudiovisualTopologyStatus.ALL_NULL }.forEach { if (protected.size < maximum) protected += it }
        clockIds.forEach { clock -> values.filter { it.clockHypothesisId == clock && it.edgeIds.isNotEmpty() }.maxByOrNull { it.relativeScore }?.let { if (protected.size < maximum) protected += it } }
        return (protected + values.sortedWith(compareByDescending<AudiovisualAssociationTopology> { it.relativeScore }.thenBy { it.topologyId }))
            .distinctBy { it.topologyId }.take(maximum)
    }

    private fun timingGauges(input: AdmittedAudiovisualAssociationEvidence): List<AudiovisualTimingGauge> {
        val result = LinearizedIdentifiabilityAnalyzer().analyze(
            listOf(LinearizedParameter("clock_offset", 1.0), LinearizedParameter("propagation_delay", 1.0), LinearizedParameter("emission_delay", 1.0)),
            listOf(SensitivityObservation("observed_total_delay", 1.0, listOf(1.0, 1.0, 1.0))),
            listOf(LinearizedTarget("total_delay", listOf(1.0, 1.0, 1.0), 1.0, 3.0), LinearizedTarget("clock_offset", listOf(1.0, 0.0, 0.0), 1.0, 3.0)),
            listOf(DeclaredGaugeDirection("offset_vs_propagation", listOf(1.0, -1.0, 0.0)), DeclaredGaugeDirection("offset_vs_emission", listOf(1.0, 0.0, -1.0))))
        val independentlyBound = input.clock.hypotheses.all { it.independentlyCalibrated } && input.propagation.propagationHypotheses.all { it.independentlyCalibrated } &&
            input.propagation.emissionHypotheses.filter { it.kind != EmissionDelayKind.NO_ACOUSTIC_EMISSION }.all { it.independentlyCalibrated }
        return listOf(AudiovisualTimingGauge(listOf("clock_offset", "propagation_delay", "emission_delay"),
            result.nullDirections.map { it.dimensionlessComponents }, "clock_offset + propagation_delay + emission_delay",
            if (independentlyBound) ScientificIdentifiabilityStatus.IDENTIFIABLE else ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            result.diagnostics + result.declaredGaugeDiagnostics.map { "${it.gaugeId}:supported=${it.supportedBySensitivityModel}" }))
    }

    private fun parseEvents(json: String): List<VisualEvent> = JSONArray(json).let { rows -> (0 until rows.length()).map { index -> rows.getJSONObject(index).let { wrapper ->
        val payload = wrapper.getJSONObject("payload"); val timing = payload.getJSONObject("timing")
        val onset = if (timing.optBoolean("missing_observation_support")) null else timing.getLong("earliest_plausible_onset_us") / 1e6..timing.getLong("latest_plausible_onset_us") / 1e6
        VisualEvent(payload.getString("event_hypothesis_id"), payload.getString("world_hypothesis_id"), payload.getString("camera_hypothesis_id"),
            payload.getString("identity_topology_id"), onset, payload.getJSONArray("dependency_group_ids").strings(), wrapper.getString("lineage_node_id"), payload.getString("model_adequacy"))
    } } }

    private fun parseTransients(json: String): List<Transient> = JSONArray(json).let { rows -> (0 until rows.length()).map { index -> rows.getJSONObject(index).let { row ->
        val onset = row.getJSONObject("onset_interval"); val start = onset.nullableLong("start_time_nanoseconds"); val end = onset.nullableLong("end_time_nanoseconds")
        val interval = if (start == null || end == null) null else start / 1e9..end / 1e9
        val source = row.getJSONArray("source_alternatives").strings().mapNotNull { when {
            "SUPPORT" in it || "ROOM" in it -> AudiovisualSourceRole.SUPPORT_OR_ENVIRONMENT
            "UNRELATED" in it || "SPEECH" in it || "MUSIC" in it -> AudiovisualSourceRole.UNRELATED_SOURCE
            "BODY" in it -> AudiovisualSourceRole.BODY_CANDIDATE
            "NOT_IDENTIFIABLE" in it -> AudiovisualSourceRole.SOURCE_NOT_IDENTIFIABLE
            else -> null
        } }.distinct()
        Transient(row.getString("transient_id"), interval, onset.nullableLong("standard_uncertainty_nanoseconds")?.div(1e9),
            row.getJSONArray("dependency_group_ids").strings(), source)
    } } }

    private fun map(interval: ClosedFloatingPointRange<Double>?, clock: AudiovisualClockHypothesis): ClosedFloatingPointRange<Double>? {
        if (interval == null || clock.resetState == ClockResetState.RESET_ESTABLISHED) return null
        val offset: Double; val scale: Double
        when (clock.kind) {
            AudiovisualClockRelationKind.IDENTICAL_DOMAIN -> { offset = 0.0; scale = 1.0 }
            AudiovisualClockRelationKind.AFFINE_MEASURED -> { offset = clock.offsetSeconds ?: return null; scale = 1.0 + (clock.driftFraction ?: return null) }
            else -> return null
        }
        if (clock.validVisualTimeSeconds?.let { interval.start < it.start || interval.endInclusive > it.endInclusive } == true) return null
        val a = offset + scale * interval.start; val b = offset + scale * interval.endInclusive
        return min(a, b)..max(a, b)
    }

    private fun combinedUncertainty(event: ClosedFloatingPointRange<Double>?, transient: Transient, clock: AudiovisualClockHypothesis,
        propagation: ClosedFloatingPointRange<Double>?, emission: ClosedFloatingPointRange<Double>?): Double? {
        if (event == null) return null
        val terms = listOf((event.endInclusive - event.start) / sqrt(12.0), transient.sigmaSeconds,
            clock.offsetStandardDeviationSeconds, clock.driftStandardDeviation?.let { abs(event.endInclusive) * it },
            propagation?.let { (it.endInclusive - it.start) / sqrt(12.0) }, emission?.let { (it.endInclusive - it.start) / sqrt(12.0) }).filterNotNull()
        return sqrt(terms.sumOf { it.pow(2) })
    }
    private fun overlaps(a: ClosedFloatingPointRange<Double>, b: ClosedFloatingPointRange<Double>) = a.start <= b.endInclusive && b.start <= a.endInclusive
}

private fun JSONArray.strings() = (0 until length()).map(::getString)
private fun JSONObject.nullableLong(name: String) = if (!has(name) || isNull(name)) null else getLong(name)
