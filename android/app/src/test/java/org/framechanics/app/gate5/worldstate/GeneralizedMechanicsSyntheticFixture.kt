package org.framechanics.app.gate5.worldstate

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate4.worldstate.GeneralizedEventConfiguration
import org.framechanics.app.gate4.worldstate.GeneralizedEventLineageExecutor
import org.framechanics.app.gate4.worldstate.GeneralizedGate4ToGate5HandoffFactory
import org.framechanics.app.gate4.worldstate.MechanicsAdmissibilityRecord
import org.framechanics.app.gate4.worldstate.WorldStateEventInputAdmission
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.worldstate.WorldStateLineageExecutor
import org.framechanics.app.worldstate.WorldStateSyntheticFixture
import org.framechanics.app.worldstate.WorldStateToGate4HandoffFactory
import org.framechanics.app.worldstate.WorldTrackSpec
import org.json.JSONArray
import org.json.JSONObject

internal data class GeneralizedMechanicsBase(
    val input: GeneralizedMechanicsInput,
    val record: MechanicsAdmissibilityRecord,
    val sourceEventNodeId: String,
    val bodyIds: List<String>,
)

internal data class MechanicsEvidenceOptions(
    val bodyCount: Int = 2,
    val externalImpulseStatus: String = "EXCLUDED_BY_EVIDENCE",
    val isolationStatus: MechanicsIsolationStatus = MechanicsIsolationStatus.ESTABLISHED_CONDITIONALLY,
    val completeness: MechanicsCompleteness = MechanicsCompleteness.COMPLETE_CONDITIONALLY,
    val unresolvedAdditionalContacts: Boolean = false,
    val supportStatus: String = "EXCLUDED_BY_EVIDENCE",
    val duration: MechanicsDurationRegime = MechanicsDurationRegime.BRIEF_IMPULSIVE,
    val deformationStatus: String = "EXCLUDED_BY_EVIDENCE",
    val orderingStatus: String = "RESOLVED_SEPARATE_INTERVALS",
    val metricScaleStatus: String = "ESTABLISHED",
    val contactCount: Int = 1,
    val normalResolved: Boolean = true,
    val contactLocationCount: Int = 1,
    val regimes: List<MechanicsContactRegime> = listOf(MechanicsContactRegime.SLIDING, MechanicsContactRegime.STICKING),
    val nearZeroChange: Boolean = false,
    val unbalanced: Boolean = false,
    val knownMass: Boolean = false,
    val knownInertia: Boolean = false,
    val angularChange: Boolean = false,
    val geometryUncertainty: Double = 0.0,
    val sigma: Double = 0.01,
    val correlated: Boolean = false,
    val evidenceClass: MechanicsEvidenceClass = MechanicsEvidenceClass.SYNTHETIC_TEST,
    val sessionOverride: String? = null,
    val sourceRootOverride: String? = null,
    /** Validation fixtures may provide a stable opaque evidence identity for independent repeats. */
    val stableEvidenceId: String? = null,
)

internal object GeneralizedMechanicsSyntheticFixture {
    fun base(bodyCount: Int = 2, contiguousObservationSupport: Boolean = false): GeneralizedMechanicsBase {
        require(bodyCount in 1..3)
        val moving = (0 until bodyCount).flatMap { body ->
            val x = 100.0 + 100.0 * body
            listOf(
                WorldTrackSpec("m${body}_0", "mechanics_body_$body", 0, if (contiguousObservationSupport) 50_000 else 40_000, x, 100.0, x + 2.0, 100.0, staticSceneMembership = false),
                WorldTrackSpec("m${body}_1", "mechanics_body_$body", 50_000, if (contiguousObservationSupport) 100_000 else 90_000, x + 2.5, 100.0, x + 4.5, 100.0, staticSceneMembership = false),
                WorldTrackSpec("m${body}_2", "mechanics_body_$body", 100_000, if (contiguousObservationSupport) 150_000 else 140_000, x + 5.0, 100.0, x + 15.0, 100.0, staticSceneMembership = false),
            )
        }
        val scene = (0 until 4).map { index -> WorldTrackSpec("mechanics_scene_$index", "mechanics_scene", index * 50_000L,
            index * 50_000L + 40_000L, 350.0, 80.0, 350.0, 80.0, staticSceneMembership = true) }
        val world = WorldStateLineageExecutor.execute(WorldStateSyntheticFixture.handoff(moving + scene),
            WorldStateSyntheticFixture.configuration(maximum = 256, topologies = 64))
        val eventInput = WorldStateEventInputAdmission.admit(WorldStateToGate4HandoffFactory.fromAcceptedProduct(world))
        val gate4 = GeneralizedEventLineageExecutor.execute(eventInput,
            GeneralizedEventConfiguration(512, 16, 2, 9.210340371976184, 50_000, 500_000, 120_000, 200_000))
        val handoff = GeneralizedGate4ToGate5HandoffFactory.fromAcceptedProduct(gate4)
        val input = GeneralizedMechanicsInputAdmission.admit(handoff)
        val candidate = handoff.mechanicsAdmissibility.firstNotNullOfOrNull { record ->
            val node = input.lineageContext.graph.nodes.singleOrNull { it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS && record.eventHypothesisId in it.eventIds }
            if (node != null && node.bodyIds.size == bodyCount) Triple(record, node.nodeId, node.bodyIds.sorted()) else null
        } ?: error("NO_${bodyCount}_BODY_GENERALIZED_EVENT_FOR_MECHANICS_FIXTURE")
        return GeneralizedMechanicsBase(input, candidate.first, candidate.second, candidate.third)
    }

    fun evidence(base: GeneralizedMechanicsBase, options: MechanicsEvidenceOptions = MechanicsEvidenceOptions()): File {
        require(options.bodyCount == base.bodyIds.size)
        val root = JSONObject().put("schema_name", GENERALIZED_MECHANICS_EVIDENCE_SCHEMA).put("schema_version", GENERALIZED_MECHANICS_EVIDENCE_VERSION)
            .put("evidence_id", options.stableEvidenceId ?: "mechanics_evidence_${System.nanoTime()}").put("session_id", options.sessionOverride ?: base.input.lineageContext.graph.sessionId)
            .put("source_generalized_gate4_node_id", options.sourceRootOverride ?: base.input.sourceGeneralizedGate4NodeId)
            .put("source_event_node_id", base.sourceEventNodeId).put("event_hypothesis_id", base.record.eventHypothesisId)
            .put("world_hypothesis_id", base.record.worldHypothesisId).put("camera_hypothesis_id", base.record.cameraHypothesisId)
            .put("identity_topology_id", base.record.identityTopologyId).put("coordinate_frame_id", "synthetic_metric_world")
            .put("clock_domain_id", "synthetic_experiment_clock").put("dependency_group_ids", listOf("dep_mechanics_state", "dep_mechanics_geometry"))
            .put("source_evidence_node_ids", emptyList<String>())
            .put("assumptions", listOf("SYNTHETIC_ANALYTIC_CASE", "GATE4_EVENT_EXISTENCE_REMAINS_CONDITIONAL"))
            .put("evidence_class", options.evidenceClass.name).put("validation_status", "ANALYTICALLY_VERIFIED")
        val bodies = JSONArray()
        base.bodyIds.forEachIndexed { index, bodyId ->
            val before = when (index) { 0 -> listOf(1.0, 0.0, 0.0); else -> listOf(0.0, 0.0, 0.0) }
            val after = when {
                options.nearZeroChange && index == 0 -> listOf(0.9999, 0.0, 0.0)
                options.nearZeroChange -> listOf(0.0001 / (base.bodyIds.size - 1).coerceAtLeast(1), 0.0, 0.0)
                index == 0 -> listOf(0.0, 0.2, 0.0)
                options.unbalanced -> listOf(1.0, 1.0, 0.0)
                else -> listOf(1.0 / (base.bodyIds.size - 1).coerceAtLeast(1), -0.2 / (base.bodyIds.size - 1).coerceAtLeast(1), 0.0)
            }
            bodies.put(JSONObject().put("body_id", bodyId).put("position_before_m", listOf(index.toDouble(), 0.0, 0.0))
                .put("position_after_m", listOf(index.toDouble(), 0.0, 0.0)).put("linear_velocity_before_m_per_s", before)
                .put("linear_velocity_after_m_per_s", after).put("angular_velocity_before_rad_per_s", listOf(0.0, 0.0, 0.0))
                .put("angular_velocity_after_rad_per_s", if (options.angularChange && index == 0) listOf(0.0, 0.0, 1.0) else listOf(0.0, 0.0, 0.0))
                .put("orientation_before_quaternion_wxyz", listOf(1.0, 0.0, 0.0, 0.0)).put("orientation_after_quaternion_wxyz", listOf(1.0, 0.0, 0.0, 0.0))
                .put("mass_kg", if (options.knownMass) 2.0 else JSONObject.NULL)
                .put("inertia_diagonal_kg_m2", if (options.knownInertia) listOf(0.5, 0.5, 0.5) else JSONObject.NULL)
                .put("centre_of_mass_status", "ESTABLISHED_CONDITIONALLY"))
        }
        root.put("bodies", bodies)
        val contacts = JSONArray()
        repeat(options.contactCount) { index ->
            val aIndex = index.coerceAtMost(base.bodyIds.lastIndex)
            val bIndex = (index + 1).coerceAtMost(base.bodyIds.lastIndex)
            contacts.put(JSONObject().put("contact_id", "contact_$index").put("participant_a_id", base.bodyIds[aIndex])
                .put("participant_b_id", if (base.bodyIds.size == 1) "environment" else base.bodyIds[bIndex])
                .put("participant_b_is_environment", base.bodyIds.size == 1).put("point_from_com_a_m", listOf(0.5, 0.0, 0.0))
                .put("point_from_com_b_m", if (base.bodyIds.size == 1) JSONObject.NULL else listOf(-0.5, 0.0, 0.0))
                .put("normal_a_to_b", if (options.normalResolved) listOf(1.0, 0.0, 0.0) else JSONObject.NULL)
                .put("tangent_basis", listOf(listOf(0.0, 1.0, 0.0), listOf(0.0, 0.0, 1.0)))
                .put("possible_contact_location_count", options.contactLocationCount).put("regimes", options.regimes.map { it.name })
                .put("normal_standard_deviation_rad", options.geometryUncertainty).put("point_standard_deviation_m", options.geometryUncertainty))
        }
        root.put("contacts", contacts)
        root.put("model_scope", JSONObject().put("participant_completeness", options.completeness.name).put("isolation_status", options.isolationStatus.name)
            .put("unresolved_additional_contacts", options.unresolvedAdditionalContacts).put("support_interaction_status", options.supportStatus)
            .put("external_impulse_status", options.externalImpulseStatus).put("duration_regime", options.duration.name)
            .put("deformation_status", options.deformationStatus).put("event_ordering_status", options.orderingStatus)
            .put("metric_scale_status", options.metricScaleStatus))
        val componentIds = mutableListOf<String>()
        base.bodyIds.forEach { bodyId -> listOf("linear_before", "linear_after", "angular_before", "angular_after").forEach { name ->
            "xyz".forEach { axis -> componentIds += "$bodyId:$name:$axis" }
        } }
        val variance = options.sigma * options.sigma
        val matrix = List(componentIds.size) { row -> MutableList(componentIds.size) { column -> if (row == column) variance else 0.0 } }
        if (options.correlated && componentIds.size >= 18) {
            val firstAfterX = componentIds.indexOf("${base.bodyIds[0]}:linear_after:x")
            val secondAfterX = componentIds.indexOf("${base.bodyIds[1]}:linear_after:x")
            matrix[firstAfterX][secondAfterX] = 0.5 * variance; matrix[secondAfterX][firstAfterX] = 0.5 * variance
        }
        root.put("state_covariance", JSONObject().put("component_ids", componentIds).put("matrix", matrix)
            .put("unit_semantics", "ORDERED_COMPONENT_PRODUCT_UNITS"))
        val directory = Files.createTempDirectory("generalized-mechanics-evidence").toFile()
        return File(directory, "evidence.json").also { it.writeText(root.toString(2)) }
    }

    fun configuration() = GeneralizedMechanicsConfiguration(16, 512, 256, 256, 9.210340371976184, 3.0, 0.1, 0.25)
}
