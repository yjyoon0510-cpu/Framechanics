package org.framechanics.app.gate5.worldstate

import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.framechanics.app.uncertainty.CorrelatedUncertaintyBlock
import org.framechanics.app.uncertainty.UncertainComponent
import org.framechanics.app.uncertainty.UncertaintyContractStatus
import org.framechanics.app.uncertainty.UncertaintyContractValidator
import org.framechanics.app.uncertainty.UncertaintyScope
import org.json.JSONArray
import org.json.JSONObject

object GeneralizedMechanicsEvidenceAdmission {
    fun admit(input: GeneralizedMechanicsInput, files: List<File>, purpose: LineageAdmissionPurpose): GeneralizedMechanicsInput {
        require(files.isNotEmpty()) { "GENERALIZED_MECHANICS_EVIDENCE_MISSING" }
        var context = input.lineageContext
        val admitted = files.map { file ->
            require(file.isFile) { "GENERALIZED_MECHANICS_EVIDENCE_FILE_MISSING" }
            val artifact = decode(file)
            require(artifact.sourceGeneralizedGate4NodeId == input.sourceGeneralizedGate4NodeId) { "GENERALIZED_MECHANICS_SOURCE_ROOT_MISMATCH" }
            require(artifact.eventHypothesisId in input.mechanicsAdmissibility.map { it.eventHypothesisId }) { "GENERALIZED_MECHANICS_EVENT_NOT_IN_HANDOFF" }
            val record = input.mechanicsAdmissibility.single { it.eventHypothesisId == artifact.eventHypothesisId }
            require(record.worldHypothesisId == artifact.worldHypothesisId && record.cameraHypothesisId == artifact.cameraHypothesisId &&
                record.identityTopologyId == artifact.identityTopologyId) { "GENERALIZED_MECHANICS_EVENT_SCOPE_MISMATCH" }
            val root = context.graph.nodes.singleOrNull { it.nodeId == input.sourceGeneralizedGate4NodeId && it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_MIXTURE }
                ?: throw IllegalArgumentException("GENERALIZED_MECHANICS_SOURCE_ROOT_NOT_ADMITTED")
            val event = context.graph.nodes.singleOrNull { it.nodeId == artifact.sourceEventNodeId && it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS && artifact.eventHypothesisId in it.eventIds }
                ?: throw IllegalArgumentException("GENERALIZED_MECHANICS_SOURCE_EVENT_NOT_ADMITTED")
            require(root.payloadSha256 == input.sourceGeneralizedGate4Sha256) { "GENERALIZED_MECHANICS_SOURCE_DIGEST_MISMATCH" }
            require(artifact.bodies.map { it.bodyId }.toSet().all(event.bodyIds::contains)) { "GENERALIZED_MECHANICS_BODY_SCOPE_MISMATCH" }
            require(artifact.sessionId == context.graph.sessionId) { "GENERALIZED_MECHANICS_SESSION_MISMATCH" }
            if (purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE) {
                require(artifact.evidenceClass == MechanicsEvidenceClass.PHYSICAL_MEASUREMENT) { "SYNTHETIC_MECHANICS_EVIDENCE_NOT_PHYSICAL" }
                require(artifact.sourceEvidenceNodeIds.isNotEmpty()) { "CALLER_CREATED_MECHANICS_EVIDENCE_NOT_PHYSICAL" }
                val physicalSources = artifact.sourceEvidenceNodeIds.map { sourceId -> context.graph.nodes.singleOrNull { it.nodeId == sourceId }
                    ?: throw IllegalArgumentException("MECHANICS_PHYSICAL_SOURCE_NOT_ADMITTED") }
                require(physicalSources.all { source -> source.evidenceClass == EvidenceClass.PHYSICAL_MEASUREMENT &&
                    source.nodeKind in setOf(LineageNodeKind.METRIC_KINEMATICS_OBSERVATION, LineageNodeKind.METRIC_SCALE_CALIBRATION,
                        LineageNodeKind.CAMERA_CALIBRATION, LineageNodeKind.CLOCK_RELATION, LineageNodeKind.CONTACT_ISOLATION_EVIDENCE) }) {
                    "MECHANICS_PHYSICAL_SOURCE_CLASS_OR_KIND_INVALID"
                }
                require(physicalSources.any { it.nodeKind == LineageNodeKind.METRIC_KINEMATICS_OBSERVATION } &&
                    physicalSources.any { it.nodeKind == LineageNodeKind.METRIC_SCALE_CALIBRATION } &&
                    physicalSources.any { it.nodeKind == LineageNodeKind.CONTACT_ISOLATION_EVIDENCE }) {
                    "MECHANICS_PHYSICAL_KINEMATICS_SCALE_CONTACT_LINEAGE_INCOMPLETE"
                }
                require(physicalSources.filter { it.bodyIds.isNotEmpty() }.all { it.bodyIds.all(artifact.bodies.map { body -> body.bodyId }.toSet()::contains) } &&
                    physicalSources.filter { it.eventIds.isNotEmpty() }.all { artifact.eventHypothesisId in it.eventIds }) {
                    "MECHANICS_PHYSICAL_SOURCE_SCOPE_MISMATCH"
                }
            }
            validate(artifact)
            val payload = JSONObject(file.readText()).put("artifact_sha256", artifact.artifactSha256).toString()
            val node = ScientificLineageFactory.node(
                artifact.evidenceId, LineageNodeKind.GENERALIZED_MECHANICS_EVIDENCE, LineageGate.GATE5,
                "org.framechanics.generalized_mechanics_evidence_admission", "1.0.0", listOf(root.nodeId, event.nodeId) + artifact.sourceEvidenceNodeIds,
                artifact.bodies.map { it.bodyId }, listOf(artifact.eventHypothesisId), "SI_TYPED", artifact.coordinateFrameId,
                artifact.clockDomainId, emptyList(), artifact.dependencyGroupIds, Gate3Identifiability.NOT_IDENTIFIABLE,
                artifact.assumptions + "CONDITIONAL_MECHANICS_EVIDENCE_DOES_NOT_RESOLVE_EVENT_EXISTENCE",
                artifact.validationStatus, if (artifact.evidenceClass == MechanicsEvidenceClass.PHYSICAL_MEASUREMENT) EvidenceClass.PHYSICAL_MEASUREMENT else EvidenceClass.SYNTHETIC_TEST,
                payload,
            )
            context = context.append(node, listOf(
                ScientificLineageEdge(root.nodeId, node.nodeId, LineageEdgeKind.DERIVED_FROM),
                ScientificLineageEdge(event.nodeId, node.nodeId, LineageEdgeKind.APPLIES_TO_EVENT),
            ) + artifact.sourceEvidenceNodeIds.map { ScientificLineageEdge(it, node.nodeId, LineageEdgeKind.SUPPORTED_BY) })
            artifact
        }
        require((input.mechanicsEvidence + admitted).map { it.evidenceId }.distinct().size == input.mechanicsEvidence.size + admitted.size) {
            "DUPLICATE_GENERALIZED_MECHANICS_EVIDENCE_ID"
        }
        (input.mechanicsEvidence + admitted).groupBy { it.eventHypothesisId }.values.forEach { eventEvidence ->
            eventEvidence.forEachIndexed { index, first -> eventEvidence.drop(index + 1).forEach { second ->
                require(first.dependencyGroupIds.intersect(second.dependencyGroupIds.toSet()).isEmpty()) {
                    "DUPLICATE_DEPENDENCY_EVIDENCE_FOR_EVENT"
                }
            } }
        }
        return GeneralizedMechanicsInput.verified(
            input.sourceGeneralizedGate4NodeId, input.sourceGeneralizedGate4Sha256, input.canonicalEventProductJson,
            input.mechanicsAdmissibility, GeneralizedMechanicsAdmissionStatus.ADMISSIBLE_EVENT_HYPOTHESES_RETAINED,
            (input.diagnostics - "NO_MECHANICS_INFERENCE_AUTHORIZED") + listOf(
                "CONDITIONAL_MECHANICS_EVIDENCE_ADMITTED",
                "GATE4_NO_EVENT_AND_REFUSAL_REMAIN_FIRST_CLASS",
            ), input.mechanicsEvidence + admitted, context,
        )
    }

    private fun decode(file: File): GeneralizedMechanicsEvidence {
        val bytes = file.readBytes()
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        require(root.getString("schema_name") == GENERALIZED_MECHANICS_EVIDENCE_SCHEMA && root.getString("schema_version") == GENERALIZED_MECHANICS_EVIDENCE_VERSION) {
            "UNSUPPORTED_GENERALIZED_MECHANICS_EVIDENCE"
        }
        val bodies = root.getJSONArray("bodies").objects().map { body -> MechanicsBodyState(
            body.getString("body_id"), body.vectorOrNull("position_before_m")?.toLength(), body.vectorOrNull("position_after_m")?.toLength(),
            body.vectorOrNull("linear_velocity_before_m_per_s")?.toVelocity(), body.vectorOrNull("linear_velocity_after_m_per_s")?.toVelocity(),
            body.vectorOrNull("angular_velocity_before_rad_per_s")?.toAngular(), body.vectorOrNull("angular_velocity_after_rad_per_s")?.toAngular(),
            body.arrayOrNull("orientation_before_quaternion_wxyz"), body.arrayOrNull("orientation_after_quaternion_wxyz"), body.doubleOrNull("mass_kg"),
            body.vectorOrNull("inertia_diagonal_kg_m2")?.let { InertiaDiagonalKilogramMetresSquared(it[0], it[1], it[2]) },
            body.getString("centre_of_mass_status"),
        ) }
        val contacts = root.getJSONArray("contacts").objects().map { contact -> MechanicsContactGeometry(
            contact.getString("contact_id"), contact.getString("participant_a_id"), contact.getString("participant_b_id"),
            contact.getBoolean("participant_b_is_environment"), contact.vectorOrNull("point_from_com_a_m")?.toLength(),
            contact.vectorOrNull("point_from_com_b_m")?.toLength(), contact.vectorOrNull("normal_a_to_b"),
            contact.getJSONArray("tangent_basis").arrays(), contact.getInt("possible_contact_location_count"),
            contact.getJSONArray("regimes").strings().map(MechanicsContactRegime::valueOf), contact.doubleOrNull("normal_standard_deviation_rad"),
            contact.doubleOrNull("point_standard_deviation_m"),
        ) }
        val scope = root.getJSONObject("model_scope")
        val covariance = root.getJSONObject("state_covariance")
        return GeneralizedMechanicsEvidence(
            root.getString("evidence_id"), root.getString("session_id"), root.getString("source_generalized_gate4_node_id"),
            root.getString("source_event_node_id"), root.getString("event_hypothesis_id"), root.getString("world_hypothesis_id"),
            root.getString("camera_hypothesis_id"), root.getString("identity_topology_id"), root.getString("coordinate_frame_id"),
            root.getString("clock_domain_id"), bodies, contacts, MechanicsModelScopeEvidence(
                MechanicsCompleteness.valueOf(scope.getString("participant_completeness")), MechanicsIsolationStatus.valueOf(scope.getString("isolation_status")),
                scope.getBoolean("unresolved_additional_contacts"), scope.getString("support_interaction_status"), scope.getString("external_impulse_status"),
                MechanicsDurationRegime.valueOf(scope.getString("duration_regime")), scope.getString("deformation_status"),
                scope.getString("event_ordering_status"), scope.getString("metric_scale_status"),
            ), MechanicsCovarianceBlock(covariance.getJSONArray("component_ids").strings(), covariance.getJSONArray("matrix").arrays(),
                covariance.getString("unit_semantics")), root.getJSONArray("source_evidence_node_ids").strings(), root.getJSONArray("dependency_group_ids").strings(), root.getJSONArray("assumptions").strings(),
            MechanicsEvidenceClass.valueOf(root.getString("evidence_class")), root.getString("validation_status"), ScientificLineageDigests.sha256(bytes), file.canonicalPath,
        )
    }

    private fun validate(value: GeneralizedMechanicsEvidence) {
        require(value.evidenceId.isNotBlank() && value.coordinateFrameId.isNotBlank() && value.clockDomainId.isNotBlank()) { "GENERALIZED_MECHANICS_EVIDENCE_SCOPE_MISSING" }
        require(value.dependencyGroupIds.isNotEmpty() && value.dependencyGroupIds.none(String::isBlank)) { "GENERALIZED_MECHANICS_DEPENDENCY_MISSING" }
        require(value.bodies.isNotEmpty() && value.bodies.map { it.bodyId }.distinct().size == value.bodies.size) { "GENERALIZED_MECHANICS_BODY_ID_INVALID" }
        require(value.modelScope.metricScaleStatus in setOf("ESTABLISHED", "SCALE_FREE_ONLY", "NOT_ESTABLISHED")) { "GENERALIZED_MECHANICS_SCALE_STATUS_INVALID" }
        value.bodies.forEach { body ->
            require(listOfNotNull(body.positionBeforeMetres, body.positionAfterMetres).all { it.finite() })
            require(listOfNotNull(body.linearVelocityBefore, body.linearVelocityAfter).all { it.finite() })
            require(listOfNotNull(body.angularVelocityBefore, body.angularVelocityAfter).all { it.finite() })
            require(body.massKilograms?.let { it.isFinite() && it > 0.0 } != false) { "NONPOSITIVE_OR_NONFINITE_MASS_EVIDENCE" }
            require(body.inertiaDiagonal?.let { it.finitePositive() } != false) { "INVALID_INERTIA_EVIDENCE" }
            listOfNotNull(body.orientationBeforeQuaternionWxyz, body.orientationAfterQuaternionWxyz).forEach { quaternion ->
                require(quaternion.size == 4 && quaternion.all(Double::isFinite) && abs(sqrt(quaternion.sumOf { it * it }) - 1.0) <= numericalTolerance) {
                    "INVALID_ORIENTATION_QUATERNION"
                }
            }
        }
        value.contacts.forEach { contact ->
            require(contact.contactId.isNotBlank() && contact.participantAId in value.bodies.map { it.bodyId }) { "CONTACT_SCOPE_INVALID" }
            require(contact.participantBIsEnvironment || contact.participantBId in value.bodies.map { it.bodyId }) { "CONTACT_PARTICIPANT_INVALID" }
            require(contact.possibleContactLocationCount >= 1 && contact.regimes.isNotEmpty()) { "CONTACT_ALTERNATIVE_MISSING" }
            contact.normalAtoB?.let { normal -> require(normal.size == 3 && normal.all(Double::isFinite) && abs(sqrt(normal.sumOf { it * it }) - 1.0) <= numericalTolerance) { "CONTACT_NORMAL_NOT_UNIT" } }
            require(contact.tangentBasis.all { it.size == 3 && it.all(Double::isFinite) }) { "CONTACT_TANGENT_INVALID" }
            require(contact.normalStandardDeviationRadians?.let { it.isFinite() && it >= 0.0 } != false)
            require(contact.pointStandardDeviationMetres?.let { it.isFinite() && it >= 0.0 } != false)
        }
        val components = mechanicsStateComponents(value.bodies)
        require(value.stateCovariance.componentIds == components.map { it.first } && value.stateCovariance.unitSemantics == "ORDERED_COMPONENT_PRODUCT_UNITS") {
            "GENERALIZED_MECHANICS_COVARIANCE_COMPONENT_MISMATCH"
        }
        val block = CorrelatedUncertaintyBlock(
            value.evidenceId, components.map { (id, scalar) -> UncertainComponent(id, scalar.first, scalar.second, scalar.first.let { abs(it).coerceAtLeast(1.0) },
                UncertaintyScope(value.sessionId, value.bodies.map { it.bodyId }, listOf(value.eventHypothesisId), value.coordinateFrameId, value.clockDomainId)) },
            value.stateCovariance.covariance, value.dependencyGroupIds, listOf(value.sourceEventNodeId),
        )
        require(UncertaintyContractValidator.validate(block).status == UncertaintyContractStatus.VALID) { "GENERALIZED_MECHANICS_COVARIANCE_INVALID" }
    }
}

internal fun mechanicsStateComponents(bodies: List<MechanicsBodyState>): List<Pair<String, Pair<Double, String>>> = buildList {
    fun addVector(bodyId: String, name: String, values: List<Double>?, unit: String) {
        values?.forEachIndexed { index, value -> add("$bodyId:$name:${"xyz"[index]}" to (value to unit)) }
    }
    bodies.forEach { body ->
        addVector(body.bodyId, "linear_before", body.linearVelocityBefore?.values(), "metre_per_second")
        addVector(body.bodyId, "linear_after", body.linearVelocityAfter?.values(), "metre_per_second")
        addVector(body.bodyId, "angular_before", body.angularVelocityBefore?.values(), "radian_per_second")
        addVector(body.bodyId, "angular_after", body.angularVelocityAfter?.values(), "radian_per_second")
    }
}

private val numericalTolerance = 128.0 * sqrt(Math.ulp(1.0))
private fun LengthVectorMetres.finite() = listOf(x, y, z).all(Double::isFinite)
private fun LinearVelocityMetresPerSecond.finite() = listOf(x, y, z).all(Double::isFinite)
private fun AngularVelocityRadiansPerSecond.finite() = listOf(x, y, z).all(Double::isFinite)
private fun InertiaDiagonalKilogramMetresSquared.finitePositive() = listOf(xx, yy, zz).all { it.isFinite() && it > 0.0 }
internal fun LinearVelocityMetresPerSecond.values() = listOf(x, y, z)
internal fun AngularVelocityRadiansPerSecond.values() = listOf(x, y, z)
private fun List<Double>.toLength() = LengthVectorMetres(this[0], this[1], this[2])
private fun List<Double>.toVelocity() = LinearVelocityMetresPerSecond(this[0], this[1], this[2])
private fun List<Double>.toAngular() = AngularVelocityRadiansPerSecond(this[0], this[1], this[2])
private fun JSONObject.vectorOrNull(name: String): List<Double>? = arrayOrNull(name)?.also { require(it.size == 3) { "VECTOR3_REQUIRED_$name" } }
private fun JSONObject.arrayOrNull(name: String): List<Double>? = if (!has(name) || isNull(name)) null else getJSONArray(name).doubles()
private fun JSONObject.doubleOrNull(name: String): Double? = if (!has(name) || isNull(name)) null else getDouble(name)
private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
private fun JSONArray.strings() = (0 until length()).map(::getString)
private fun JSONArray.doubles() = (0 until length()).map(::getDouble)
private fun JSONArray.arrays() = (0 until length()).map { getJSONArray(it).doubles() }
