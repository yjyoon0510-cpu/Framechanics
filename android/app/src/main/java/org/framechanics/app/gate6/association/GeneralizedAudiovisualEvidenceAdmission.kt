package org.framechanics.app.gate6.association

import java.io.File
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.json.JSONArray
import org.json.JSONObject

internal object GeneralizedAudiovisualEvidenceAdmission {
    fun admit(boundary: GeneralizedAudiovisualAssociationInput, clockFile: File, propagationFile: File,
        purpose: LineageAdmissionPurpose): AdmittedAudiovisualAssociationEvidence {
        val clockBytes = exactBytes(clockFile, "AUDIOVISUAL_CLOCK_EVIDENCE")
        val propagationBytes = exactBytes(propagationFile, "AUDIOVISUAL_PROPAGATION_EVIDENCE")
        val clockRoot = JSONObject(clockBytes.toString(Charsets.UTF_8))
        val propagationRoot = JSONObject(propagationBytes.toString(Charsets.UTF_8))
        requireSchema(clockRoot, GENERALIZED_AV_CLOCK_EVIDENCE_SCHEMA, "CLOCK")
        requireSchema(propagationRoot, GENERALIZED_AV_PROPAGATION_EVIDENCE_SCHEMA, "PROPAGATION")
        val session = boundary.lineageContext.graph.sessionId
        require(clockRoot.getString("session_id") == session && propagationRoot.getString("session_id") == session) { "AUDIOVISUAL_EVIDENCE_SESSION_MISMATCH" }
        require(clockRoot.getString("source_acoustic_node_id") == boundary.sourceAcousticNodeId &&
            propagationRoot.getString("source_acoustic_node_id") == boundary.sourceAcousticNodeId) { "AUDIOVISUAL_EVIDENCE_ACOUSTIC_ROOT_MISMATCH" }
        val clockClass = EvidenceClass.valueOf(clockRoot.getString("evidence_class"))
        val propagationClass = EvidenceClass.valueOf(propagationRoot.getString("evidence_class"))
        val clockSources = clockRoot.getJSONArray("source_evidence_node_ids").strings()
        val propagationSources = propagationRoot.getJSONArray("source_evidence_node_ids").strings()
        if (purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE) {
            require(clockClass == EvidenceClass.PHYSICAL_MEASUREMENT && propagationClass == EvidenceClass.PHYSICAL_MEASUREMENT) { "SYNTHETIC_AUDIOVISUAL_EVIDENCE_NOT_PHYSICAL" }
            require(clockSources.isNotEmpty() && propagationSources.isNotEmpty()) { "CALLER_CREATED_AUDIOVISUAL_EVIDENCE_NOT_PHYSICAL" }
            val nodes = boundary.lineageContext.graph.nodes.associateBy { it.nodeId }
            val admittedClock = clockSources.map { nodes[it] ?: throw IllegalArgumentException("AUDIOVISUAL_CLOCK_SOURCE_NOT_ADMITTED") }
            val admittedPropagation = propagationSources.map { nodes[it] ?: throw IllegalArgumentException("AUDIOVISUAL_PROPAGATION_SOURCE_NOT_ADMITTED") }
            require(admittedClock.all { it.evidenceClass == EvidenceClass.PHYSICAL_MEASUREMENT } && admittedClock.any { it.nodeKind == LineageNodeKind.CLOCK_RELATION }) {
                "AUDIOVISUAL_CLOCK_PHYSICAL_LINEAGE_INCOMPLETE"
            }
            require(admittedPropagation.all { it.evidenceClass == EvidenceClass.PHYSICAL_MEASUREMENT } && admittedPropagation.any {
                it.nodeKind in setOf(LineageNodeKind.METRIC_SCALE_CALIBRATION, LineageNodeKind.CAMERA_CALIBRATION, LineageNodeKind.INDEXED_OBSERVATION)
            }) { "AUDIOVISUAL_PROPAGATION_PHYSICAL_LINEAGE_INCOMPLETE" }
        }
        val clockDependencies = dependencies(clockRoot)
        val propagationDependencies = dependencies(propagationRoot)
        val visualClock = clockRoot.getString("visual_clock_domain_id")
        val audioClock = clockRoot.getString("audio_clock_domain_id")
        require(visualClock.isNotBlank() && audioClock == boundary.audioClockDomainId) { "AUDIOVISUAL_CLOCK_DOMAIN_SCOPE_MISMATCH" }
        val clocks = clockRoot.getJSONArray("hypotheses").objects().map { row ->
            val kind = AudiovisualClockRelationKind.valueOf(row.getString("kind"))
            val offset = row.nullableDouble("offset_seconds"); val drift = row.nullableDouble("drift_fraction")
            val offsetSigma = row.nullableDouble("offset_standard_deviation_seconds"); val driftSigma = row.nullableDouble("drift_standard_deviation")
            require(listOfNotNull(offset, drift, offsetSigma, driftSigma, row.getDouble("relative_score")).all { it.isFinite() } &&
                listOfNotNull(offsetSigma, driftSigma).all { it >= 0.0 } && row.getDouble("relative_score") >= 0.0) { "AUDIOVISUAL_CLOCK_NUMERICS_INVALID" }
            if (kind == AudiovisualClockRelationKind.AFFINE_MEASURED) require(offset != null && drift != null && offsetSigma != null && driftSigma != null) { "AFFINE_CLOCK_PARAMETERS_MISSING" }
            if (kind == AudiovisualClockRelationKind.IDENTICAL_DOMAIN) require(visualClock == audioClock && (offset ?: 0.0) == 0.0 && (drift ?: 0.0) == 0.0) { "IDENTICAL_CLOCK_DOMAIN_CONTRADICTION" }
            if (kind == AudiovisualClockRelationKind.DOCUMENTED_COMPARABLE) require(offset == null && drift == null) { "COMPARABLE_CLOCK_CANNOT_CLAIM_MAPPING" }
            val validity = row.nullableDouble("valid_visual_start_seconds")?.let { start -> start..requireNotNull(row.nullableDouble("valid_visual_end_seconds")) }
            validity?.let { require(it.start <= it.endInclusive) { "CLOCK_VALIDITY_INTERVAL_INVALID" } }
            AudiovisualClockHypothesis(row.getString("hypothesis_id"), kind, offset, drift, offsetSigma, driftSigma, validity,
                ClockResetState.valueOf(row.getString("reset_state")), row.getBoolean("independently_calibrated"), row.getDouble("relative_score"),
                (clockDependencies + row.optJSONArray("dependency_group_ids").orEmptyStrings()).distinct(), row.optJSONArray("diagnostics").orEmptyStrings())
        }
        require(clocks.isNotEmpty() && clocks.map { it.hypothesisId }.distinct().size == clocks.size) { "AUDIOVISUAL_CLOCK_HYPOTHESES_INVALID" }
        val propagationHypotheses = propagationRoot.getJSONArray("propagation_hypotheses").objects().map { row ->
            val delay = row.optionalRange("delay_min_seconds", "delay_max_seconds")
            val distance = row.optionalRange("distance_min_metres", "distance_max_metres")
            val speed = row.optionalRange("sound_speed_min_metres_per_second", "sound_speed_max_metres_per_second")
            if (distance != null || speed != null) require(distance != null && speed != null && distance.start >= 0.0 && speed.start > 0.0) { "PROPAGATION_GEOMETRY_OR_SOUND_SPEED_INVALID" }
            if (distance != null && speed != null && delay != null) require(delay.start <= distance.start / speed.endInclusive && delay.endInclusive >= distance.endInclusive / speed.start) {
                "PROPAGATION_DELAY_DOES_NOT_ENCLOSE_DISTANCE_OVER_SPEED"
            }
            val roles = row.getJSONArray("source_roles").strings().map(AudiovisualSourceRole::valueOf)
            require(roles.isNotEmpty() && row.getDouble("relative_score").let { it.isFinite() && it >= 0.0 }) { "PROPAGATION_HYPOTHESIS_INVALID" }
            AcousticPropagationHypothesis(row.getString("hypothesis_id"), delay, distance, speed, row.getString("microphone_location_state"),
                row.getJSONArray("source_locations").strings(), roles, row.getBoolean("independently_calibrated"),
                ScientificIdentifiabilityStatus.valueOf(row.getString("identifiability")), row.getDouble("relative_score"),
                (propagationDependencies + row.optJSONArray("dependency_group_ids").orEmptyStrings()).distinct(),
                row.optJSONArray("assumptions").orEmptyStrings(), row.optJSONArray("diagnostics").orEmptyStrings())
        }
        val emissionHypotheses = propagationRoot.getJSONArray("emission_hypotheses").objects().map { row ->
            val kind = EmissionDelayKind.valueOf(row.getString("kind")); val delay = row.optionalRange("delay_min_seconds", "delay_max_seconds")
            if (kind == EmissionDelayKind.NO_ACOUSTIC_EMISSION) require(delay == null) { "NO_EMISSION_CANNOT_HAVE_DELAY" }
            if (kind !in setOf(EmissionDelayKind.NO_ACOUSTIC_EMISSION, EmissionDelayKind.NOT_IDENTIFIABLE)) require(delay != null) { "EMISSION_DELAY_INTERVAL_MISSING" }
            AcousticEmissionHypothesis(row.getString("hypothesis_id"), kind, delay, row.getBoolean("independently_calibrated"),
                row.getDouble("relative_score"), (propagationDependencies + row.optJSONArray("dependency_group_ids").orEmptyStrings()).distinct(),
                row.optJSONArray("diagnostics").orEmptyStrings())
        }
        require(propagationHypotheses.isNotEmpty() && emissionHypotheses.isNotEmpty() &&
            emissionHypotheses.any { it.kind == EmissionDelayKind.NO_ACOUSTIC_EMISSION }) { "PROPAGATION_OR_NO_EMISSION_HYPOTHESES_INCOMPLETE" }
        val clock = AudiovisualClockEvidence(clockRoot.getString("evidence_id"), session, boundary.sourceAcousticNodeId, visualClock, audioClock, clocks,
            clockSources, clockDependencies, clockClass, clockRoot.getString("validation_status"), clockFile.canonicalPath, ScientificLineageDigests.sha256(clockBytes))
        val propagation = AcousticPropagationEvidence(propagationRoot.getString("evidence_id"), session, boundary.sourceAcousticNodeId,
            propagationHypotheses, emissionHypotheses, propagationSources, propagationDependencies, propagationClass,
            propagationRoot.getString("validation_status"), propagationFile.canonicalPath, ScientificLineageDigests.sha256(propagationBytes))
        val eventIds = JSONArray(boundary.visualEventTimingAlternativesJson).objects().map { it.getString("event_hypothesis_id") }.toSet()
        val eventNodes = boundary.lineageContext.graph.nodes.filter { it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS && it.eventIds.any(eventIds::contains) }
        require(eventNodes.flatMap { it.eventIds }.containsAll(eventIds)) { "AUDIOVISUAL_COMPLETE_VISUAL_EVENT_LINEAGE_MISSING" }
        require(eventNodes.all { it.clockDomainId == visualClock }) { "AUDIOVISUAL_VISUAL_CLOCK_SCOPE_MISMATCH" }
        val visual = JSONArray(eventNodes.sortedBy { it.nodeId }.map { JSONObject().put("lineage_node_id", it.nodeId).put("payload", JSONObject(it.payloadJson)) }).toString()
        val clockPayload = JSONObject(clockRoot.toString()).put("artifact_sha256", clock.artifactSha256).toString()
        val propagationPayload = JSONObject(propagationRoot.toString()).put("artifact_sha256", propagation.artifactSha256).toString()
        val clockNode = ScientificLineageFactory.node(clock.evidenceId, LineageNodeKind.AUDIOVISUAL_CLOCK_RELATION_EVIDENCE, LineageGate.GATE6,
            "org.framechanics.gate6.audiovisual_evidence_admission", "1.0.0", listOf(boundary.sourceAcousticNodeId) + clockSources, emptyList(), eventIds.toList(),
            "second", "audiovisual_clock_mapping", audioClock, clockSources, clockDependencies, Gate3Identifiability.NOT_IDENTIFIABLE,
            listOf("NO_IMPLICIT_SYNCHRONIZATION", "OFFSET_DRIFT_REQUIRE_TYPED_EVIDENCE"), clock.validationStatus, clockClass, clockPayload)
        val propagationNode = ScientificLineageFactory.node(propagation.evidenceId, LineageNodeKind.ACOUSTIC_PROPAGATION_EVIDENCE, LineageGate.GATE6,
            "org.framechanics.gate6.audiovisual_evidence_admission", "1.0.0", listOf(boundary.sourceAcousticNodeId) + propagationSources, emptyList(), eventIds.toList(),
            "second", "source_to_microphone_path", audioClock, propagationSources, propagationDependencies, Gate3Identifiability.NOT_IDENTIFIABLE,
            listOf("SOURCE_LOCATION_NOT_BODY_COM", "MICROPHONE_NOT_CAMERA_CENTER", "SOUND_SPEED_NOT_EXACT"), propagation.validationStatus, propagationClass, propagationPayload)
        val edges = listOf(clockNode, propagationNode).flatMap { node -> node.sourceNodeIds.map { ScientificLineageEdge(it, node.nodeId,
            if (it == boundary.sourceAcousticNodeId) LineageEdgeKind.DERIVED_FROM else LineageEdgeKind.SUPPORTED_BY) } }
        val context = boundary.lineageContext.appendAll(listOf(clockNode, propagationNode), edges)
        return AdmittedAudiovisualAssociationEvidence.verified(boundary, clock, propagation, visual, context)
    }

    private fun exactBytes(file: File, label: String): ByteArray { require(file.isFile) { "${label}_FILE_MISSING" }; return file.readBytes() }
    private fun requireSchema(root: JSONObject, schema: String, label: String) = require(root.getString("schema_name") == schema && root.getString("schema_version") == GENERALIZED_AV_VERSION) { "UNSUPPORTED_${label}_EVIDENCE" }
    private fun dependencies(root: JSONObject) = root.getJSONArray("dependency_group_ids").strings().also { require(it.isNotEmpty() && it.none(String::isBlank) && it.distinct().size == it.size) { "AUDIOVISUAL_EVIDENCE_DEPENDENCIES_INVALID" } }
}

private fun JSONArray.strings() = (0 until length()).map(::getString)
private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
private fun JSONArray?.orEmptyStrings() = if (this == null) emptyList() else strings()
private fun JSONObject.nullableDouble(name: String) = if (!has(name) || isNull(name)) null else getDouble(name)
private fun JSONObject.optionalRange(minimum: String, maximum: String): ClosedFloatingPointRange<Double>? {
    val low = nullableDouble(minimum); val high = nullableDouble(maximum)
    require((low == null) == (high == null)) { "INCOMPLETE_INTERVAL_$minimum" }
    if (low == null) return null
    require(low.isFinite() && high!!.isFinite() && low <= high) { "INVALID_INTERVAL_$minimum" }
    return low..high
}
