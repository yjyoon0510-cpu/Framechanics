package org.framechanics.app.lategate

import java.nio.ByteBuffer
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate5.BodyVelocityChange
import org.framechanics.app.gate5.GeneralImpulseInference
import org.framechanics.app.gate5.MechanicsIdentifiability
import org.framechanics.app.gate5.MechanicsObservation
import org.framechanics.app.gate5.MechanicsResult
import org.framechanics.app.gate5.MetricVelocity
import org.framechanics.app.gate6.AcousticObservationAnalyzer
import org.framechanics.app.gate6.AcousticObservationResult
import org.framechanics.app.gate7.GlobalInferenceStatus
import org.framechanics.app.gate7.RatioObservation
import org.framechanics.app.gate7.SharedBodyInference
import org.framechanics.app.gate7.SharedRatioResult
import org.framechanics.app.gate8.AbsoluteMassAnchor
import org.framechanics.app.gate8.MassMaterialIdentifiability
import org.framechanics.app.gate8.MassRatioEvidence
import org.framechanics.app.gate8.MassStatus
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.framechanics.app.lineage.ScientificLineageValidator
import org.framechanics.app.uncertainty.LinearityAuditConfiguration
import org.json.JSONArray
import org.json.JSONObject

data class Gate5LineageRequest(
    val identityTopologyId: String,
    val eventId: String,
    val metricKinematicsEvidenceId: String,
    val metricScaleEvidenceId: String,
    val cameraCalibrationEvidenceId: String,
    val clockRelationEvidenceId: String,
    val contactIsolationEvidenceId: String,
    val purpose: LineageAdmissionPurpose,
    /** Explicit scientific adequacy requirement; absent means linearized propagation is not authorized. */
    val linearityAuditConfiguration: LinearityAuditConfiguration?,
)

data class Gate6LineageRequest(
    val pcmEvidenceId: String,
    val samples: DoubleArray,
    val purpose: LineageAdmissionPurpose,
)

data class Gate7LineageRequest(val gate5ResultNodeIds: List<String>)

data class Gate8LineageRequest(
    val gate7ResultNodeId: String?,
    val absoluteMassAnchorEvidenceId: String?,
    val acousticComponentNodeIds: List<String> = emptyList(),
    val acousticAssociationNodeIds: List<String> = emptyList(),
    val purpose: LineageAdmissionPurpose,
)

/** A persistable result can only be created by the executor after computation and lineage checks. */
class LineageBoundScientificResult private constructor(
    val stage: LateGateStage,
    val resultType: String,
    val resultPayloadJson: String,
    val resultNodeId: String,
    val context: ScientificLineageContext,
    val unitSemantics: String,
    val clockSemantics: String,
    val identifiability: Gate3Identifiability,
    val warnings: List<String>,
) {
    companion object {
        internal fun verified(
            stage: LateGateStage, type: String, payload: String, nodeId: String, context: ScientificLineageContext,
            units: String, clocks: String, identifiability: Gate3Identifiability, warnings: List<String>,
        ) = LineageBoundScientificResult(stage, type, payload, nodeId, context, units, clocks, identifiability, warnings)
    }
}

object LineageScientificExecutor {
    fun gate5(context: ScientificLineageContext, request: Gate5LineageRequest): LineageBoundScientificResult {
        val topology = context.graph.nodes.singleOrNull { it.nodeId == "topology:${request.identityTopologyId}" && it.nodeKind == LineageNodeKind.IDENTITY_TOPOLOGY }
            ?: return gate5Refusal(context, request.eventId, emptyList(), "IDENTITY_TOPOLOGY_NOT_ADMITTED")
        val event = context.graph.nodes.singleOrNull { it.nodeId == "event:${request.eventId}" && it.nodeKind == LineageNodeKind.EVENT_HYPOTHESIS }
            ?: return gate5Refusal(context, request.eventId, topology.bodyIds, "EVENT_NOT_ADMITTED")
        if (topology.identifiability in setOf(Gate3Identifiability.NOT_IDENTIFIABLE, Gate3Identifiability.INSUFFICIENT_DATA)) {
            return gate5Refusal(context, request.eventId, topology.bodyIds, "BODY_SPECIFIC_INFERENCE_REFUSED_IDENTITY_${topology.identifiability.name}")
        }
        val ids = listOf(request.metricKinematicsEvidenceId, request.metricScaleEvidenceId, request.cameraCalibrationEvidenceId, request.clockRelationEvidenceId, request.contactIsolationEvidenceId)
        val evidence = ids.mapNotNull(context.admittedEvidence::get)
        if (evidence.size != ids.size) return gate5Refusal(context, request.eventId, topology.bodyIds, "REQUIRED_TYPED_EVIDENCE_NOT_ADMITTED")
        if (request.purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE && evidence.any { it.artifact.evidenceClass != EvidenceClass.PHYSICAL_MEASUREMENT }) {
            return gate5Refusal(context, request.eventId, topology.bodyIds, "SYNTHETIC_OR_ASSUMED_EVIDENCE_NOT_PHYSICAL")
        }
        val byKind = evidence.associateBy { it.artifact.kind }
        val requiredKinds = setOf(EvidenceArtifactKind.METRIC_KINEMATICS, EvidenceArtifactKind.METRIC_SCALE, EvidenceArtifactKind.CAMERA_CALIBRATION, EvidenceArtifactKind.CLOCK_RELATION, EvidenceArtifactKind.CONTACT_ISOLATION)
        if (!byKind.keys.containsAll(requiredKinds)) return gate5Refusal(context, request.eventId, topology.bodyIds, "TYPED_EVIDENCE_KIND_MISMATCH")
        if (evidence.any { request.eventId !in it.artifact.eventIds && it.artifact.kind in setOf(EvidenceArtifactKind.METRIC_KINEMATICS, EvidenceArtifactKind.CONTACT_ISOLATION) }) {
            return gate5Refusal(context, request.eventId, topology.bodyIds, "EVIDENCE_EVENT_SCOPE_MISMATCH")
        }
        val scale = requireNotNull(byKind[EvidenceArtifactKind.METRIC_SCALE]).artifact
        val camera = requireNotNull(byKind[EvidenceArtifactKind.CAMERA_CALIBRATION]).artifact
        if (!scale.cameraId.isNullOrBlank() && scale.cameraId != camera.cameraId) return gate5Refusal(context, request.eventId, topology.bodyIds, "CALIBRATION_CAMERA_SCOPE_MISMATCH")
        val contact = requireNotNull(byKind[EvidenceArtifactKind.CONTACT_ISOLATION]).artifact
        val contactPayload = JSONObject(contact.payloadJson)
        if (contactPayload.getString("identity_topology_id") != request.identityTopologyId) return gate5Refusal(context, request.eventId, topology.bodyIds, "CONTACT_IDENTITY_TOPOLOGY_MISMATCH")
        val isolated = contactPayload.getString("participant_completeness") == "ESTABLISHED" &&
            !contactPayload.getBoolean("unresolved_additional_contacts") &&
            contactPayload.getString("external_impulse_alternatives") == "EXCLUDED_BY_EVIDENCE" &&
            contactPayload.getString("support_interaction_status") == "EXCLUDED_BY_EVIDENCE" &&
            contactPayload.optString("contact_hypothesis_status") == "ESTABLISHED"
        val kinematics = requireNotNull(byKind[EvidenceArtifactKind.METRIC_KINEMATICS]).artifact
        val payload = JSONObject(kinematics.payloadJson)
        val rows = payload.getJSONArray("changes")
        val changes = (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            BodyVelocityChange(row.getString("body_id"), MetricVelocity(row.getDouble("before_m_per_s"), row.optNullableDouble("before_sigma_m_per_s"), row.optNullableString("before_dependency_group_id") ?: row.optNullableString("dependency_group_id")), MetricVelocity(row.getDouble("after_m_per_s"), row.optNullableDouble("after_sigma_m_per_s"), row.optNullableString("after_dependency_group_id") ?: row.optNullableString("dependency_group_id")))
        }
        if (changes.map { it.bodyId }.toSet() != kinematics.bodyIds.toSet() || !topology.bodyIds.containsAll(changes.map { it.bodyId }) || contact.bodyIds.toSet() != changes.map { it.bodyId }.toSet()) return gate5Refusal(context, request.eventId, topology.bodyIds, "KINEMATICS_OR_CONTACT_BODY_SCOPE_MISMATCH")
        val observation = MechanicsObservation(changes, payload.getDouble("time_interval_seconds"), true, !isolated, payload.optBoolean("rotation_observed", false), payload.optBoolean("simultaneous_participants", false))
        val preliminaryResult = GeneralImpulseInference().infer(observation)
        val uncertainty = preliminaryResult.massRatioFirstOverSecond?.let { ratio ->
            analyzeGate5LineageUncertainty(kinematics, ratio, request.linearityAuditConfiguration)
        } ?: Gate5LineageUncertaintyResult(null, JSONObject().put("status", "NOT_APPLICABLE").put("diagnostics", listOf("MASS_RATIO_NOT_AVAILABLE")), listOf("MASS_RATIO_NOT_AVAILABLE"))
        val result = preliminaryResult.copy(
            massRatioStandardDeviation = uncertainty.standardDeviation,
            diagnostics = preliminaryResult.diagnostics.filterNot { it in setOf("MASS_RATIO_LINEARIZED_UNCERTAINTY_PROPAGATED", "MASS_RATIO_UNCERTAINTY_NOT_QUANTIFIED") } +
                if (uncertainty.standardDeviation != null) listOf("MASS_RATIO_LINEAGE_BOUND_UNCERTAINTY_PROPAGATED") else listOf("MASS_RATIO_LINEAGE_BOUND_UNCERTAINTY_REFUSED"),
        )
        val warnings = (result.diagnostics + uncertainty.diagnostics + if (!isolated) listOf("CONTACT_OR_ISOLATION_REMAINS_CONDITIONAL") else emptyList()).distinct()
        return bind(
            context, LateGateStage.GATE5, LineageNodeKind.MECHANICS_RESULT, "org.framechanics.gate5.mechanics_result.v3", mechanicsPayload(result, uncertainty.payload),
            listOf(event.nodeId, topology.nodeId) + evidence.map { it.artifact.evidenceId }, changes.map { it.bodyId }, listOf(request.eventId), "metre_per_second", kinematics.coordinateFrameId, kinematics.sourceClockDomainId,
            listOf(scale.evidenceId, camera.evidenceId, requireNotNull(byKind[EvidenceArtifactKind.CLOCK_RELATION]).artifact.evidenceId), evidence.flatMap { it.artifact.dependencyGroupIds }.distinct(),
            mechanicsIdentifiability(result), if (isolated) emptyList() else listOf("CONDITIONAL_CONTACT_OR_ISOLATION_MODEL"), warnings,
        )
    }

    fun gate6(context: ScientificLineageContext, request: Gate6LineageRequest): LineageBoundScientificResult {
        val evidence = context.admittedEvidence[request.pcmEvidenceId]
            ?: return acousticRefusal(context, "PCM_EVIDENCE_NOT_ADMITTED")
        if (evidence.artifact.kind != EvidenceArtifactKind.PCM_OBSERVATION) return acousticRefusal(context, "PCM_EVIDENCE_KIND_MISMATCH")
        if (request.purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE && evidence.artifact.evidenceClass != EvidenceClass.PHYSICAL_MEASUREMENT) return acousticRefusal(context, "SYNTHETIC_PCM_NOT_PHYSICAL")
        val payload = JSONObject(evidence.artifact.payloadJson)
        if (payload.getString("samples_sha256") != samplesDigest(request.samples)) return acousticRefusal(context, "PCM_SAMPLE_DIGEST_MISMATCH")
        val result = AcousticObservationAnalyzer().analyze(request.samples, payload.getInt("sample_rate_hz"))
        return bind(context, LateGateStage.GATE6, LineageNodeKind.ACOUSTIC_COMPONENT_OBSERVATION, "org.framechanics.gate6.acoustic_observation_result.v2", acousticPayload(result),
            listOf(evidence.artifact.evidenceId), emptyList(), evidence.artifact.eventIds, evidence.artifact.unit, evidence.artifact.coordinateFrameId, evidence.artifact.sourceClockDomainId,
            emptyList(), evidence.artifact.dependencyGroupIds, if (result.modes.isEmpty()) Gate3Identifiability.INSUFFICIENT_DATA else Gate3Identifiability.NOT_IDENTIFIABLE,
            listOf("SPECTRAL_COMPONENT_NOT_BODY_MODE", "NO_AUDIOVISUAL_ASSOCIATION"), result.diagnostics + "ACOUSTIC_COMPONENT_UNASSOCIATED")
    }

    fun gate7(context: ScientificLineageContext, request: Gate7LineageRequest): LineageBoundScientificResult {
        val nodes = request.gate5ResultNodeIds.mapNotNull { id -> context.graph.nodes.singleOrNull { it.nodeId == id && it.nodeKind == LineageNodeKind.MECHANICS_RESULT } }
        if (nodes.size != request.gate5ResultNodeIds.size || nodes.isEmpty()) return sharedRefusal(context, "GATE5_RATIO_LINEAGE_NOT_ADMITTED")
        val dependencyOverlap = nodes.indices.any { left -> nodes.indices.any { right -> left < right && nodes[left].dependencyGroupIds.intersect(nodes[right].dependencyGroupIds.toSet()).isNotEmpty() } }
        val observations = nodes.mapNotNull { node ->
            val payload = JSONObject(node.payloadJson)
            val value = payload.optNullableDouble("mass_ratio_first_over_second") ?: return@mapNotNull null
            val sigma = payload.optNullableDouble("mass_ratio_standard_deviation") ?: return@mapNotNull null
            val topologyId = node.sourceNodeIds.singleOrNull { it.startsWith("topology:") }?.removePrefix("topology:") ?: return@mapNotNull null
            val dependency = if (dependencyOverlap) "shared_dependency_overlap" else "dependency_set:${ScientificLineageDigests.sha256(node.dependencyGroupIds.sorted().joinToString("|").toByteArray())}"
            RatioObservation(node.eventIds.single(), topologyId, value, sigma, dependency)
        }
        val result = SharedBodyInference().combine(observations)
        val bodies = nodes.flatMap { it.bodyIds }.distinct()
        val events = nodes.flatMap { it.eventIds }.distinct()
        return bind(context, LateGateStage.GATE7, LineageNodeKind.SHARED_BODY_RESULT, "org.framechanics.gate7.shared_ratio_result.v2", sharedPayload(result),
            nodes.map { it.nodeId }, bodies, events, "dimensionless_ratio", null, null, emptyList(), nodes.flatMap { it.dependencyGroupIds }.distinct(),
            result.status.toIdentifiability(), emptyList(), result.diagnostics)
    }

    fun gate8(context: ScientificLineageContext, request: Gate8LineageRequest): LineageBoundScientificResult {
        val source = request.gate7ResultNodeId?.let { id -> context.graph.nodes.singleOrNull { it.nodeId == id && it.nodeKind == LineageNodeKind.SHARED_BODY_RESULT } }
        val anchorEvidence = request.absoluteMassAnchorEvidenceId?.let(context.admittedEvidence::get)
        if (request.absoluteMassAnchorEvidenceId != null && (anchorEvidence == null || anchorEvidence.artifact.kind != EvidenceArtifactKind.ABSOLUTE_MASS_ANCHOR)) return massRefusal(context, "ABSOLUTE_MASS_ANCHOR_NOT_ADMITTED")
        if (request.purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE && anchorEvidence?.artifact?.evidenceClass != EvidenceClass.PHYSICAL_MEASUREMENT) return massRefusal(context, "SYNTHETIC_OR_CALLER_CREATED_ANCHOR_NOT_PHYSICAL")
        val acousticNodes = request.acousticComponentNodeIds.mapNotNull { id -> context.graph.nodes.singleOrNull { it.nodeId == id && it.nodeKind == LineageNodeKind.ACOUSTIC_COMPONENT_OBSERVATION } }
        val associationNodes = request.acousticAssociationNodeIds.mapNotNull { id -> context.graph.nodes.singleOrNull { it.nodeId == id && it.nodeKind == LineageNodeKind.ACOUSTIC_SOURCE_ASSOCIATION } }
        val acousticUnassociated = acousticNodes.isNotEmpty() && (associationNodes.isEmpty() || associationNodes.any { it.identifiability != Gate3Identifiability.IDENTIFIABLE })
        val ratio = source?.let { node ->
            val payload = JSONObject(node.payloadJson)
            val value = payload.optNullableDouble("value") ?: return@let null
            val sigma = payload.optNullableDouble("standard_deviation") ?: return@let null
            if (node.bodyIds.size != 2) return@let null
            MassRatioEvidence(node.bodyIds[0], node.bodyIds[1], value, sigma, node.dependencyGroupIds.singleOrNull())
        }
        val anchor = anchorEvidence?.artifact?.let { artifact ->
            val payload = JSONObject(artifact.payloadJson)
            AbsoluteMassAnchor(artifact.bodyIds.single(), payload.getDouble("kilograms"), payload.getDouble("standard_deviation_kg"), true, artifact.dependencyGroupIds.singleOrNull())
        }
        val result = MassMaterialIdentifiability().infer(ratio, anchor, emptyList())
        val warnings = result.diagnostics + if (acousticUnassociated) listOf("UNASSOCIATED_SPECTRAL_COMPONENT_NOT_ADMITTED_AS_BODY_OR_MATERIAL_EVIDENCE") else emptyList()
        val sources = listOfNotNull(source?.nodeId, anchorEvidence?.artifact?.evidenceId) + acousticNodes.map { it.nodeId } + associationNodes.map { it.nodeId }
        val bodies = (source?.bodyIds.orEmpty() + anchorEvidence?.artifact?.bodyIds.orEmpty()).distinct()
        val events = (source?.eventIds.orEmpty() + anchorEvidence?.artifact?.eventIds.orEmpty()).distinct()
        if (bodies.isEmpty() || events.isEmpty()) return massRefusal(context, "MASS_RESULT_BODY_OR_EVENT_SCOPE_MISSING")
        return bind(context, LateGateStage.GATE8, LineageNodeKind.MASS_MATERIAL_RESULT, "org.framechanics.gate8.mass_identifiability_result.v2", massPayload(result), sources, bodies, events,
            "kilogram_or_dimensionless_ratio", null, null, listOfNotNull(anchorEvidence?.artifact?.evidenceId), (source?.dependencyGroupIds.orEmpty() + anchorEvidence?.artifact?.dependencyGroupIds.orEmpty()).distinct(),
            result.status.toIdentifiability(), if (acousticUnassociated) listOf("ACOUSTIC_SOURCE_UNRESOLVED") else emptyList(), warnings)
    }

    fun refusals(context: ScientificLineageContext): List<LineageBoundScientificResult> = listOf(
        gate5Refusal(context, context.graph.nodes.firstOrNull { it.nodeKind == LineageNodeKind.EVENT_HYPOTHESIS }?.eventIds?.firstOrNull() ?: "event_unresolved", listOf("body_unresolved"), "NO_ADMITTED_METRIC_KINEMATICS_OR_CALIBRATION"),
        acousticRefusal(context, "NO_ADMITTED_PCM_OBSERVATION"), sharedRefusal(context, "NO_ADMITTED_SHARED_BODY_EVIDENCE"), massRefusal(context, "NO_ADMITTED_ABSOLUTE_MASS_ANCHOR"),
    )

    private fun bind(
        context: ScientificLineageContext, stage: LateGateStage, kind: LineageNodeKind, resultType: String, payload: JSONObject,
        sources: List<String>, bodies: List<String>, events: List<String>, unit: String?, frame: String?, clock: String?, calibrations: List<String>, dependencies: List<String>,
        identifiability: Gate3Identifiability, assumptions: List<String>, warnings: List<String>,
    ): LineageBoundScientificResult {
        require(sources.all { source -> context.graph.nodes.any { it.nodeId == source } }) { "RESULT_SOURCE_NOT_IN_LINEAGE" }
        val stageGate = LineageGate.valueOf(stage.name)
        val payloadText = payload.toString()
        val nodeId = ScientificLineageFactory.semanticId("${stage.name.lowercase()}_result", payloadText)
        val node = ScientificLineageFactory.node(nodeId, kind, stageGate, "org.framechanics.${stage.name.lowercase()}.lineage_executor", "1.0.0", sources, bodies, events, unit, frame, clock, calibrations, dependencies, identifiability, assumptions, "ANALYTICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION, payloadText)
        val edges = sources.map { source -> ScientificLineageEdge(source, nodeId, when {
            source in calibrations -> LineageEdgeKind.CALIBRATED_BY
            source.startsWith("topology:") -> LineageEdgeKind.APPLIES_TO_TOPOLOGY
            source.startsWith("event:") -> LineageEdgeKind.APPLIES_TO_EVENT
            else -> LineageEdgeKind.DERIVED_FROM
        }) }
        val updated = context.append(node, edges)
        ScientificLineageValidator.requireValid(updated.graph)
        return LineageBoundScientificResult.verified(stage, resultType, payloadText, nodeId, updated, unit ?: "UNITLESS_OR_REFUSAL", clock ?: "CLOCK_NOT_APPLICABLE_OR_UNRESOLVED", identifiability, warnings)
    }

    private fun gate5Refusal(context: ScientificLineageContext, eventId: String, bodies: List<String>, reason: String): LineageBoundScientificResult {
        val safeBodies = bodies.ifEmpty { listOf("body_unresolved") }
        val source = context.graph.nodes.firstOrNull { it.nodeKind == LineageNodeKind.EVENT_HYPOTHESIS && eventId in it.eventIds } ?: context.graph.nodes.first()
        val result = GeneralImpulseInference().infer(MechanicsObservation(emptyList(), null, false, true, false)).copy(diagnostics = listOf(reason))
        return bind(context, LateGateStage.GATE5, LineageNodeKind.MECHANICS_RESULT, "org.framechanics.gate5.mechanics_result.v2", mechanicsPayload(result), listOf(source.nodeId), safeBodies, listOf(eventId), "metre_per_second", null, null, emptyList(), source.dependencyGroupIds, Gate3Identifiability.INSUFFICIENT_DATA, emptyList(), result.diagnostics)
    }
    private fun acousticRefusal(context: ScientificLineageContext, reason: String) = bind(context, LateGateStage.GATE6, LineageNodeKind.ACOUSTIC_COMPONENT_OBSERVATION, "org.framechanics.gate6.acoustic_observation_result.v2", acousticPayload(AcousticObservationResult(emptyList(), emptyList(), listOf(reason))), listOf(context.graph.nodes.first().nodeId), emptyList(), emptyList(), "sample_code", null, null, emptyList(), emptyList(), Gate3Identifiability.INSUFFICIENT_DATA, listOf("NO_AUDIOVISUAL_ASSOCIATION"), listOf(reason))
    private fun sharedRefusal(context: ScientificLineageContext, reason: String): LineageBoundScientificResult {
        val source = context.graph.nodes.first()
        val result = SharedBodyInference().combine(emptyList()).copy(diagnostics = listOf(reason))
        return bind(context, LateGateStage.GATE7, LineageNodeKind.SHARED_BODY_RESULT, "org.framechanics.gate7.shared_ratio_result.v2", sharedPayload(result), listOf(source.nodeId), listOf("body_unresolved"), listOf("event_unresolved"), "dimensionless_ratio", null, null, emptyList(), emptyList(), Gate3Identifiability.INSUFFICIENT_DATA, emptyList(), listOf(reason))
    }
    private fun massRefusal(context: ScientificLineageContext, reason: String): LineageBoundScientificResult {
        val source = context.graph.nodes.first()
        val result = MassMaterialIdentifiability().infer(null, null, emptyList()).copy(diagnostics = listOf(reason))
        return bind(context, LateGateStage.GATE8, LineageNodeKind.MASS_MATERIAL_RESULT, "org.framechanics.gate8.mass_identifiability_result.v2", massPayload(result), listOf(source.nodeId), listOf("body_unresolved"), listOf("event_unresolved"), "kilogram_or_dimensionless_ratio", null, null, emptyList(), emptyList(), Gate3Identifiability.INSUFFICIENT_DATA, emptyList(), listOf(reason))
    }

    private fun mechanicsPayload(result: MechanicsResult, uncertainty: JSONObject? = null) = JSONObject().put("selected_models", result.selectedModels.map { it.name }).put("mass_ratio_first_over_second", result.massRatioFirstOverSecond ?: JSONObject.NULL).put("mass_ratio_numerator_body_id", result.massRatioNumeratorBodyId ?: JSONObject.NULL).put("mass_ratio_denominator_body_id", result.massRatioDenominatorBodyId ?: JSONObject.NULL).put("mass_ratio_standard_deviation", result.massRatioStandardDeviation ?: JSONObject.NULL).put("mass_ratio_uncertainty_analysis", uncertainty ?: JSONObject.NULL).put("impulse_per_mass_metres_per_second", JSONObject(result.impulsePerMassMetresPerSecond)).put("absolute_mass_identifiability", result.absoluteMassIdentifiability.name).put("restitution_identifiability", result.restitutionIdentifiability.name).put("rotational_identifiability", result.rotationalIdentifiability.name).put("diagnostics", result.diagnostics)
    private fun acousticPayload(result: AcousticObservationResult) = JSONObject().put("transients", JSONArray().also { out -> result.transients.forEach { out.put(JSONObject().put("sample_index", it.sampleIndex).put("relative_energy", it.relativeEnergy).put("source_alternatives", it.sourceAlternatives.map { a -> a.name })) } }).put("modes", JSONArray().also { out -> result.modes.forEach { out.put(JSONObject().put("frequency_hz", it.frequencyHz).put("damping_per_second", it.dampingPerSecond ?: JSONObject.NULL).put("amplitude_unit", it.amplitudeUnit).put("source_alternatives", it.sourceAlternatives.map { a -> a.name }).put("body_mode_association", JSONObject.NULL)) } }).put("diagnostics", result.diagnostics)
    private fun sharedPayload(result: SharedRatioResult) = JSONObject().put("value", result.value ?: JSONObject.NULL).put("standard_deviation", result.standardDeviation ?: JSONObject.NULL).put("status", result.status.name).put("held_out_prediction_status", result.heldOutPredictionStatus.name).put("topology_alternatives", JSONArray().also { out -> result.topologyAlternatives.forEach { out.put(JSONObject().put("identity_topology_id", it.identityTopologyId).put("value", it.value ?: JSONObject.NULL).put("standard_deviation", it.standardDeviation ?: JSONObject.NULL).put("status", it.status.name)) } }).put("diagnostics", result.diagnostics)
    private fun massPayload(result: org.framechanics.app.gate8.MassFusionResult) = JSONObject().put("status", result.status.name).put("mass_ratio", result.massRatio?.let { JSONObject().put("numerator_body_id", it.numeratorBodyId).put("denominator_body_id", it.denominatorBodyId).put("value", it.ratio).put("standard_deviation", it.standardDeviation).put("uncertainty_dependency_group_id", it.uncertaintyDependencyGroupId ?: JSONObject.NULL) } ?: JSONObject.NULL).put("absolute_mass_kg", result.absoluteMassKg ?: JSONObject.NULL).put("absolute_mass_body_id", result.absoluteMassBodyId ?: JSONObject.NULL).put("absolute_mass_standard_deviation_kg", result.absoluteMassStandardDeviationKg ?: JSONObject.NULL).put("absolute_masses_kg", JSONObject(result.absoluteMassesKg)).put("absolute_mass_standard_deviations_kg", JSONObject(result.absoluteMassStandardDeviationsKg)).put("diagnostics", result.diagnostics)

    private fun mechanicsIdentifiability(result: MechanicsResult) = when {
        listOf(result.absoluteMassIdentifiability, result.restitutionIdentifiability, result.rotationalIdentifiability).any { it == MechanicsIdentifiability.INSUFFICIENT_DATA } -> Gate3Identifiability.INSUFFICIENT_DATA
        listOf(result.absoluteMassIdentifiability, result.restitutionIdentifiability, result.rotationalIdentifiability).any { it != MechanicsIdentifiability.IDENTIFIABLE } -> Gate3Identifiability.NOT_IDENTIFIABLE
        else -> Gate3Identifiability.IDENTIFIABLE
    }
    private fun GlobalInferenceStatus.toIdentifiability() = when (this) { GlobalInferenceStatus.IDENTIFIABLE -> Gate3Identifiability.IDENTIFIABLE; GlobalInferenceStatus.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA; else -> Gate3Identifiability.NOT_IDENTIFIABLE }
    private fun MassStatus.toIdentifiability() = when (this) { MassStatus.ABSOLUTE_MASS_IDENTIFIABLE -> Gate3Identifiability.IDENTIFIABLE; MassStatus.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA; else -> Gate3Identifiability.NOT_IDENTIFIABLE }
    fun samplesDigest(samples: DoubleArray): String = ScientificLineageDigests.sha256(ByteBuffer.allocate(samples.size * 8).also { buffer -> samples.forEach(buffer::putDouble) }.array())
}

private fun JSONObject.optNullableDouble(name: String): Double? = if (has(name) && !isNull(name)) getDouble(name) else null
private fun JSONObject.optNullableString(name: String): String? = if (has(name) && !isNull(name)) getString(name) else null
