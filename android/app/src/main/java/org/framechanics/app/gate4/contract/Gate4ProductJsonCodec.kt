package org.framechanics.app.gate4.contract

import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.contract.Gate3ValidationStatus
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.json.JSONArray
import org.json.JSONObject

object Gate4ProductJsonCodec {
    fun encode(value: EventContactGraphProduct): String = json(value).toString(2)

    fun decode(text: String): EventContactGraphProduct {
        val root = JSONObject(text)
        require(root.getString("schema_name") == GATE4_PRODUCT_SCHEMA_NAME)
        require(root.getString("schema_version").substringBefore('.') == GATE4_PRODUCT_SCHEMA_VERSION.substringBefore('.'))
        return EventContactGraphProduct(
            root.getString("schema_name"), root.getString("schema_version"), root.getString("algorithm_id"), root.getString("algorithm_version"),
            source(root.getJSONObject("source")), configuration(root.getJSONObject("configuration")),
            root.array("events").objects(::event), root.array("identity_topologies").objects(::topology), root.array("diagnostics").strings(),
            Gate4ValidationStatus.valueOf(root.getString("validation_status")),
        )
    }

    private fun json(value: EventContactGraphProduct) = JSONObject()
        .put("schema_name", value.schemaName).put("schema_version", value.schemaVersion)
        .put("algorithm_id", value.algorithmId).put("algorithm_version", value.algorithmVersion)
        .put("source", json(value.source)).put("configuration", json(value.configuration))
        .put("events", value.events.array(::json)).put("identity_topologies", value.identityTopologies.array(::json)).put("diagnostics", value.diagnostics.array())
        .put("validation_status", value.validationStatus.name)

    private fun json(value: Gate4SourceRef) = JSONObject()
        .put("session_id", value.sessionId).put("gate1_manifest_sha256", value.gate1ManifestSha256)
        .put("gate2_observation_index_sha256", value.gate2ObservationIndexSha256)
        .put("gate3_schema_name", value.gate3SchemaName).put("gate3_schema_version", value.gate3SchemaVersion)
        .put("gate3_algorithm_id", value.gate3AlgorithmId).put("gate3_algorithm_version", value.gate3AlgorithmVersion)
        .put("gate3_validation_status", value.gate3ValidationStatus.name)

    private fun source(value: JSONObject) = Gate4SourceRef(
        value.getString("session_id"), value.getString("gate1_manifest_sha256"), value.getString("gate2_observation_index_sha256"),
        value.getString("gate3_schema_name"), value.getString("gate3_schema_version"), value.getString("gate3_algorithm_id"),
        value.getString("gate3_algorithm_version"), Gate3ValidationStatus.valueOf(value.getString("gate3_validation_status")),
    )

    private fun json(value: Gate4AnalysisConfiguration) = JSONObject()
        .put("minimum_velocity_change_px_per_second", value.minimumVelocityChangePxPerSecond)
        .put("temporal_clustering_us", value.temporalClusteringUs).put("ordering_resolution_us", value.orderingResolutionUs)
        .put("near_pass_distance_multiplier", value.nearPassDistanceMultiplier).put("deterministic_seed", value.deterministicSeed)

    private fun configuration(value: JSONObject) = Gate4AnalysisConfiguration(
        value.getDouble("minimum_velocity_change_px_per_second"), value.getLong("temporal_clustering_us"),
        value.getLong("ordering_resolution_us"), value.getDouble("near_pass_distance_multiplier"), value.getLong("deterministic_seed"),
    )

    private fun json(value: EventHypothesis) = JSONObject()
        .put("event_hypothesis_id", value.eventHypothesisId).put("start_presentation_time_us", value.startPresentationTimeUs)
        .put("end_presentation_time_us", value.endPresentationTimeUs).put("supporting_body_state_refs", value.supportingBodyStateRefs.array())
        .put("participant_alternatives", value.participantAlternatives.alternativeArray { alternative -> alternative.array(::json) })
        .put("cause_hypotheses", value.causeHypotheses.array(::json)).put("contact_hyperedges", value.contactHyperedges.array(::json))
        .put("ordering_status", value.orderingStatus.name).put("identifiability", value.identifiability.name)
        .put("weight_semantics", value.weightSemantics.name).put("diagnostics", value.diagnostics.array())
        .put("supporting_identity_topology_ids", value.supportingIdentityTopologyIds.array())
        .put("topology_participant_alternatives", value.topologyParticipantAlternatives.array(::json))

    private fun event(value: JSONObject) = EventHypothesis(
        value.getString("event_hypothesis_id"), value.getLong("start_presentation_time_us"), value.getLong("end_presentation_time_us"),
        value.array("supporting_body_state_refs").strings(), value.array("participant_alternatives").objects { it.array("items").objects(::participant) },
        value.array("cause_hypotheses").objects(::cause), value.array("contact_hyperedges").objects(::contact),
        EventOrderingStatus.valueOf(value.getString("ordering_status")), Gate3Identifiability.valueOf(value.getString("identifiability")),
        Gate3WeightSemantics.valueOf(value.getString("weight_semantics")), value.array("diagnostics").strings(),
        value.array("supporting_identity_topology_ids").strings(), value.array("topology_participant_alternatives").objects(::topologyParticipants),
    )

    private fun json(value: Gate4IdentityTopology) = JSONObject()
        .put("topology_id", value.topologyId)
        .put("body_identity_mapping", JSONObject(value.bodyIdentityMapping))
        .put("selected_identity_link_ids", value.selectedIdentityLinkIds.array())
        .put("unassigned_body_hypothesis_ids", value.unassignedBodyHypothesisIds.array())
        .put("supporting_observation_ids", value.supportingObservationIds.array())
        .put("relative_weight", value.relativeWeight)
        .put("weight_semantics", value.weightSemantics.name)
        .put("identifiability", value.identifiability.name)
        .put("pruning_provenance", value.pruningProvenance.array())
        .put("dependency_group_ids", value.dependencyGroupIds.array())

    private fun topology(value: JSONObject) = Gate4IdentityTopology(
        value.getString("topology_id"), value.getJSONObject("body_identity_mapping").let { mapping -> mapping.keys().asSequence().associateWith { mapping.getString(it) } },
        value.array("selected_identity_link_ids").strings(), value.array("unassigned_body_hypothesis_ids").strings(),
        value.array("supporting_observation_ids").strings(), value.getDouble("relative_weight"),
        Gate3WeightSemantics.valueOf(value.getString("weight_semantics")), Gate3Identifiability.valueOf(value.getString("identifiability")),
        value.array("pruning_provenance").strings(), value.array("dependency_group_ids").strings(),
    )

    private fun json(value: TopologyParticipantAlternative) = JSONObject()
        .put("topology_id", value.topologyId).put("participants", value.participants.array(::json))
    private fun topologyParticipants(value: JSONObject) = TopologyParticipantAlternative(
        value.getString("topology_id"), value.array("participants").objects(::participant),
    )

    // Alternatives are wrapped so the JSON representation preserves nested-list meaning explicitly.
    private fun <T> List<T>.array(mapper: (T) -> JSONObject): JSONArray = JSONArray().also { output -> forEach { output.put(mapper(it)) } }
    private fun List<String>.array(): JSONArray = JSONArray().also { output -> forEach(output::put) }
    private fun List<List<EventParticipantHypothesis>>.alternativeArray(mapper: (List<EventParticipantHypothesis>) -> JSONArray): JSONArray = JSONArray().also { output ->
        forEach { output.put(JSONObject().put("items", mapper(it))) }
    }

    private fun json(value: EventParticipantHypothesis) = JSONObject()
        .put("participant_id", value.participantId).put("kind", value.kind.name).put("role", value.role)
    private fun participant(value: JSONObject) = EventParticipantHypothesis(value.getString("participant_id"), EventParticipantKind.valueOf(value.getString("kind")), value.getString("role"))
    private fun json(value: EventCauseHypothesis) = JSONObject().put("cause", value.cause.name).put("relative_score", value.relativeScore).put("evidence", value.evidence.array())
    private fun cause(value: JSONObject) = EventCauseHypothesis(EventCause.valueOf(value.getString("cause")), value.getDouble("relative_score"), value.array("evidence").strings())
    private fun json(value: CandidateContactHyperedge) = JSONObject().put("contact_hypothesis_id", value.contactHypothesisId).put("participant_ids", value.participantIds.array()).put("candidate_law", value.candidateLaw).put("is_physical_contact_established", value.isPhysicalContactEstablished).put("absence_reason", value.absenceReason)
    private fun contact(value: JSONObject) = CandidateContactHyperedge(value.getString("contact_hypothesis_id"), value.array("participant_ids").strings(), value.getString("candidate_law"), value.getBoolean("is_physical_contact_established"), value.getString("absence_reason"))
    private fun JSONObject.array(name: String): JSONArray = getJSONArray(name)
    private fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)
    private fun <T> JSONArray.objects(mapper: (JSONObject) -> T): List<T> = (0 until length()).map { mapper(getJSONObject(it)) }
}
