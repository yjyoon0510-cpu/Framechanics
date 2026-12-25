package org.framechanics.app.lineage

import java.io.File
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.contract.Gate3ValidationStatus
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate4.contract.EventCause
import org.framechanics.app.gate4.contract.EventCauseHypothesis
import org.framechanics.app.gate4.contract.EventContactGraphProduct
import org.framechanics.app.gate4.contract.EventHypothesis
import org.framechanics.app.gate4.contract.EventOrderingStatus
import org.framechanics.app.gate4.contract.EventParticipantHypothesis
import org.framechanics.app.gate4.contract.EventParticipantKind
import org.framechanics.app.gate4.contract.Gate4AnalysisConfiguration
import org.framechanics.app.gate4.contract.Gate4IdentityTopology
import org.framechanics.app.gate4.contract.Gate4SourceRef
import org.framechanics.app.gate4.contract.Gate4ValidationStatus
import org.framechanics.app.gate4.contract.TopologyParticipantAlternative
import org.framechanics.app.lategate.LineageScientificExecutor
import org.json.JSONArray
import org.json.JSONObject

/** Explicitly synthetic test-only evidence; never admissible for PHYSICAL_INFERENCE. */
object SyntheticLineageEvidence {
    const val SESSION = "synthetic_session"
    const val TOPOLOGY = "topology_a"
    const val EVENT = "event_a"
    const val BODY_A = "topology_a:body_000"
    const val BODY_B = "topology_a:body_001"

    fun eventProduct(identity: Gate3Identifiability = Gate3Identifiability.IDENTIFIABLE): EventContactGraphProduct {
        val participants = listOf(EventParticipantHypothesis(BODY_A, EventParticipantKind.BODY, "participant"), EventParticipantHypothesis(BODY_B, EventParticipantKind.BODY, "participant"))
        return EventContactGraphProduct(
            source = Gate4SourceRef(SESSION, "g1", "g2", "g3", "1.0.0", "synthetic", "1.0.0", Gate3ValidationStatus.SYNTHETICALLY_VERIFIED),
            configuration = Gate4AnalysisConfiguration(),
            events = listOf(EventHypothesis(EVENT, 0, 100_000, listOf("segment_a:frame_0:0", "segment_b:frame_1:100000"), listOf(participants),
                listOf(EventCauseHypothesis(EventCause.BODY_BODY_CONTACT_CANDIDATE, 1.0, listOf("synthetic_candidate"))), emptyList(), EventOrderingStatus.NOT_APPLICABLE,
                identity, Gate3WeightSemantics.RELATIVE_SCORE, listOf("CONTACT_NOT_ESTABLISHED"), listOf(TOPOLOGY), listOf(TopologyParticipantAlternative(TOPOLOGY, participants)))),
            identityTopologies = listOf(Gate4IdentityTopology(TOPOLOGY, mapOf("segment_a" to BODY_A, "segment_b" to BODY_B), emptyList(), emptyList(), listOf("segment_a:frame_0:0", "segment_b:frame_1:100000"), 1.0, Gate3WeightSemantics.RELATIVE_SCORE, identity, emptyList(), listOf("dep_identity"))),
            diagnostics = listOf("SYNTHETIC_TEST_ONLY"), validationStatus = Gate4ValidationStatus.IMPLEMENTED_PENDING_PHYSICAL_VALIDATION,
        )
    }

    fun metricScale(root: File, cameraId: String = "camera_0") = write(root, "scale", EvidenceArtifactKind.METRIC_SCALE, cameraId, emptyList(), listOf(EVENT), "metre", "world", null,
        JSONObject().put("metres_per_native_unit", 0.01).put("source_measurement_id", "synthetic_ruler"))

    fun camera(root: File, cameraId: String = "camera_0") = write(root, "camera", EvidenceArtifactKind.CAMERA_CALIBRATION, cameraId, emptyList(), listOf(EVENT), null, "camera_frame", null,
        JSONObject().put("availability", "NOT_MEASURED").put("intrinsics", JSONObject().put("fx", 1.0)).put("distortion", JSONArray()))

    fun clock(root: File) = write(root, "clock", EvidenceArtifactKind.CLOCK_RELATION, null, emptyList(), listOf(EVENT), "second", null, "gate2_mp4_pts_us",
        JSONObject().put("relation_state", "DOCUMENTED_COMPARABLE").put("numeric_mapping_admitted", true)
            .put("offset_seconds", 0.0).put("drift_fraction", 0.0), targetClock = "experiment_clock")

    fun contact(root: File, established: Boolean = true) = write(root, "contact", EvidenceArtifactKind.CONTACT_ISOLATION, null, listOf(BODY_A, BODY_B), listOf(EVENT), null, "world", "experiment_clock",
        JSONObject().put("identity_topology_id", TOPOLOGY).put("participant_completeness", if (established) "ESTABLISHED" else "UNRESOLVED")
            .put("unresolved_additional_contacts", !established).put("external_impulse_alternatives", if (established) "EXCLUDED_BY_EVIDENCE" else "RETAINED")
            .put("contact_hypothesis_status", if (established) "ESTABLISHED" else "CANDIDATE").put("contact_hypothesis_id", "synthetic_contact")
            .put("support_interaction_status", if (established) "EXCLUDED_BY_EVIDENCE" else "UNRESOLVED")
            .put("contact_geometry_evidence_id", JSONObject.NULL).put("pre_post_observation_ids", listOf("pre_state", "post_state")))

    fun kinematics(root: File, dependency: String = "dep_kinematics") = write(root, "kinematics_${dependency.replace(':', '_')}", EvidenceArtifactKind.METRIC_KINEMATICS, "camera_0", listOf(BODY_A, BODY_B), listOf(EVENT), "metre_per_second", "world", "experiment_clock",
        JSONObject().put("time_interval_seconds", 0.1).put("rotation_observed", false).put("simultaneous_participants", false).put("changes", JSONArray()
            .put(JSONObject().put("body_id", BODY_A).put("before_m_per_s", 1.0).put("after_m_per_s", 0.0).put("before_sigma_m_per_s", 0.1).put("after_sigma_m_per_s", 0.1).put("before_dependency_group_id", "${dependency}_a_before").put("after_dependency_group_id", "${dependency}_a_after"))
            .put(JSONObject().put("body_id", BODY_B).put("before_m_per_s", 0.0).put("after_m_per_s", 0.5).put("before_sigma_m_per_s", 0.1).put("after_sigma_m_per_s", 0.1).put("before_dependency_group_id", "${dependency}_b_before").put("after_dependency_group_id", "${dependency}_b_after"))), dependency = dependency,
        dependencies = listOf(dependency, "${dependency}_a_before", "${dependency}_a_after", "${dependency}_b_before", "${dependency}_b_after"))

    fun massAnchor(root: File, bodyId: String = BODY_A) = write(root, "mass_anchor", EvidenceArtifactKind.ABSOLUTE_MASS_ANCHOR, null, listOf(bodyId), listOf(EVENT), "kilogram", null, null,
        JSONObject().put("kilograms", 2.0).put("standard_deviation_kg", 0.05).put("measurement_method", "synthetic_reference_balance"), dependency = "dep_anchor")

    fun pcm(root: File, samples: DoubleArray): File = write(root, "pcm", EvidenceArtifactKind.PCM_OBSERVATION, null, emptyList(), listOf(EVENT), "normalized_full_scale", null, "audio_clock",
        JSONObject().put("sample_rate_hz", 1024).put("samples_sha256", LineageScientificExecutor.samplesDigest(samples)), dependency = "dep_pcm")

    private fun write(
        root: File, id: String, kind: EvidenceArtifactKind, cameraId: String?, bodyIds: List<String>, eventIds: List<String>, unit: String?, frame: String?, sourceClock: String?,
        payload: JSONObject, targetClock: String? = null, dependency: String = "dep_$id", dependencies: List<String> = listOf(dependency),
    ): File {
        val artifact = TypedEvidenceArtifact(id, kind, SESSION, cameraId, "synthetic_experiment", 0, 100_000, bodyIds, eventIds,
            listOf("event:$EVENT"), unit, frame, sourceClock, targetClock, 0.01, unit, "synthetic_test_builder", "TEST_ONLY_NOT_PHYSICAL", dependencies,
            EvidenceClass.SYNTHETIC_TEST, "ANALYTICALLY_VERIFIED", payload.toString())
        return File(root, "$id.json").also { it.writeText(TypedEvidenceCodec.encode(artifact)) }
    }
}
