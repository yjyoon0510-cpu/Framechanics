package org.framechanics.app.lineage

import java.io.File
import java.security.MessageDigest
import java.nio.charset.StandardCharsets
import java.util.UUID
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate4.contract.EventContactGraphProduct
import org.json.JSONArray
import org.json.JSONObject

const val SCIENTIFIC_LINEAGE_SCHEMA = "org.framechanics.scientific_lineage_graph"
const val SCIENTIFIC_LINEAGE_VERSION = "1.1.0"
const val TYPED_EVIDENCE_SCHEMA = "org.framechanics.typed_scientific_evidence"
const val TYPED_EVIDENCE_VERSION = "1.0.0"

enum class LineageGate { GATE1, GATE2, GATE3, GATE4, GATE5, GATE6, GATE7, GATE8 }
enum class LineageNodeKind {
    RAW_ARTIFACT, INDEXED_OBSERVATION, GATE3_BODY_OBSERVATION_PRODUCT, IDENTITY_TOPOLOGY, EVENT_HYPOTHESIS,
    METRIC_SCALE_CALIBRATION, CAMERA_CALIBRATION, CLOCK_RELATION, SYNCHRONIZATION_ASSOCIATION, ABSOLUTE_MASS_ANCHOR,
    CONTACT_ISOLATION_EVIDENCE, METRIC_KINEMATICS_OBSERVATION, PCM_OBSERVATION,
    ACOUSTIC_COMPONENT_OBSERVATION, ACOUSTIC_SOURCE_ASSOCIATION,
    CAMERA_MOTION_FIELD_OBSERVATION, CAMERA_STATE_HYPOTHESIS,
    LOCAL_VISUAL_OBSERVATION, LOCAL_TRACK_FRAGMENT, ANONYMOUS_BODY_HYPOTHESIS, WORLD_IDENTITY_TOPOLOGY, WORLD_STATE_HYPOTHESIS,
    EVENT_CHANGE_EVIDENCE, GENERALIZED_EVENT_HYPOTHESIS, GENERALIZED_EVENT_MIXTURE,
    GENERALIZED_MECHANICS_EVIDENCE, GENERALIZED_MECHANICS_HYPOTHESIS, GENERALIZED_MECHANICS_MIXTURE,
    GENERALIZED_PCM_EVIDENCE, ACOUSTIC_PREPROCESSING, ACOUSTIC_WINDOW_OBSERVATION,
    ACOUSTIC_TRANSIENT_HYPOTHESIS, ACOUSTIC_SPECTRAL_COMPONENT, ACOUSTIC_MODAL_CANDIDATE_FINGERPRINT,
    GENERALIZED_ACOUSTIC_MIXTURE, AUDIOVISUAL_CLOCK_RELATION_EVIDENCE, ACOUSTIC_PROPAGATION_EVIDENCE,
    AUDIOVISUAL_ASSOCIATION_HYPOTHESIS, GENERALIZED_AUDIOVISUAL_ASSOCIATION_MIXTURE,
    MODAL_VIBRATION_ASSOCIATION_BOUNDARY, VISUAL_VIBRATION_EVIDENCE, STRUCTURAL_GEOMETRY_EVIDENCE,
    STRUCTURAL_BOUNDARY_EVIDENCE, STRUCTURAL_MODE_HYPOTHESIS, GENERALIZED_MODAL_VIBRATION_MIXTURE,
    GLOBAL_LATENT_REGISTRY, GLOBAL_FACTOR, GLOBAL_DEPENDENCY_GRAPH, GLOBAL_SHARED_LATENT_HYPOTHESIS,
    GENERALIZED_GLOBAL_SHARED_LATENT_MIXTURE, MASS_MATERIAL_INFERENCE_BOUNDARY,
    MECHANICS_RESULT, SHARED_BODY_RESULT, MASS_MATERIAL_RESULT, DEPENDENCY_GROUP,
}
enum class LineageEdgeKind { DERIVED_FROM, SUPPORTED_BY, CALIBRATED_BY, CONDITIONAL_ON, APPLIES_TO_TOPOLOGY, APPLIES_TO_EVENT, SHARES_DEPENDENCY_WITH }
enum class EvidenceClass { PHYSICAL_MEASUREMENT, DERIVED_OBSERVATION, MODEL_ASSUMPTION, SYNTHETIC_TEST }
enum class EvidenceArtifactKind { METRIC_SCALE, CAMERA_CALIBRATION, CLOCK_RELATION, SYNCHRONIZATION_ASSOCIATION, ABSOLUTE_MASS_ANCHOR, CONTACT_ISOLATION, METRIC_KINEMATICS, PCM_OBSERVATION, CAMERA_MOTION_FIELD }
enum class LineageAdmissionPurpose { PHYSICAL_INFERENCE, ANALYTIC_OR_SYNTHETIC_TEST }
enum class LineageIntegrityStatus { VERIFIED, INVALID }

data class ScientificLineageNode(
    val nodeId: String,
    val nodeKind: LineageNodeKind,
    val schemaName: String,
    val schemaVersion: String,
    val producingGate: LineageGate,
    val producingAlgorithmId: String,
    val producingAlgorithmVersion: String,
    val sourceNodeIds: List<String>,
    val bodyIds: List<String>,
    val eventIds: List<String>,
    val unit: String?,
    val coordinateFrameId: String?,
    val clockDomainId: String?,
    val calibrationNodeIds: List<String>,
    val dependencyGroupIds: List<String>,
    val identifiability: Gate3Identifiability,
    val assumptions: List<String>,
    val validationStatus: String,
    val evidenceClass: EvidenceClass,
    /** Canonical language-neutral scientific input/result payload. */
    val payloadJson: String,
    val payloadSha256: String,
    val derivationSha256: String,
    val canonicalScientificPayloadJson: String? = null,
    val canonicalScientificPayloadSha256: String? = null,
    /** False only when a bounded producer retains the exact payload plus its canonical digest, not a duplicate canonical payload. */
    val canonicalScientificPayloadMaterialized: Boolean = true,
)

data class ScientificLineageEdge(val fromNodeId: String, val toNodeId: String, val kind: LineageEdgeKind)

data class ScientificExecutionRecord(
    val nodeId: String,
    val executionId: String,
    val createdAtEpochMs: Long,
    val elapsedNanos: Long,
    val telemetryJson: String,
    val telemetrySha256: String,
)

data class ScientificLineageGraph(
    val graphId: String,
    val sessionId: String,
    val gate4ProductSha256: String,
    val nodes: List<ScientificLineageNode>,
    val edges: List<ScientificLineageEdge>,
    val schemaName: String = SCIENTIFIC_LINEAGE_SCHEMA,
    val schemaVersion: String = SCIENTIFIC_LINEAGE_VERSION,
    val executionRecords: List<ScientificExecutionRecord> = emptyList(),
)

data class TypedEvidenceArtifact(
    val evidenceId: String,
    val kind: EvidenceArtifactKind,
    val sessionId: String,
    val cameraId: String?,
    val sceneOrExperimentScopeId: String,
    val applicableStartTimeUs: Long?,
    val applicableEndTimeUs: Long?,
    val bodyIds: List<String>,
    val eventIds: List<String>,
    val sourceIds: List<String>,
    val unit: String?,
    val coordinateFrameId: String?,
    val sourceClockDomainId: String?,
    val targetClockDomainId: String?,
    val uncertaintyValue: Double?,
    val uncertaintyUnit: String?,
    val method: String,
    val provenance: String,
    val dependencyGroupIds: List<String>,
    val evidenceClass: EvidenceClass,
    val validationStatus: String,
    val payloadJson: String,
    val schemaName: String = TYPED_EVIDENCE_SCHEMA,
    val schemaVersion: String = TYPED_EVIDENCE_VERSION,
)

/** Language-neutral typed payload profiles used inside [TypedEvidenceArtifact]. */
data class MetricScaleCalibrationEvidence(
    val sourceMeasurementId: String,
    val metresPerNativeUnit: Double,
    val standardUncertaintyMetresPerNativeUnit: Double,
    val applicableSessionId: String,
    val applicableCameraId: String?,
    val applicableSceneId: String,
    val artifactSha256: String,
)
data class CameraCalibrationEvidence(
    val cameraId: String,
    val cameraConfigurationId: String,
    val coordinateFrameId: String,
    val intrinsicsAndDistortionPayloadJson: String,
    val uncertaintyPayloadJson: String,
    val applicableSessionIds: List<String>,
    val artifactSha256: String,
)
data class ClockRelationCalibrationEvidence(
    val sourceClockDomainId: String,
    val targetClockDomainId: String,
    val offsetSeconds: Double,
    val driftFraction: Double,
    val uncertaintySeconds: Double,
    val applicableStartTimeUs: Long,
    val applicableEndTimeUs: Long,
    val artifactSha256: String,
)
data class AbsoluteMassAnchorEvidence(
    val bodyId: String,
    val kilograms: Double,
    val standardDeviationKg: Double,
    val measurementMethod: String,
    val calibrationProvenance: String,
    val applicableSessionId: String,
    val experimentScopeId: String,
    val artifactSha256: String,
)
data class ContactIsolationLineageEvidence(
    val eventId: String,
    val identityTopologyId: String,
    val participantIds: List<String>,
    val contactHypothesisId: String,
    val participantCompleteness: String,
    val unresolvedAdditionalContacts: Boolean,
    val supportInteractionStatus: String,
    val externalImpulseAlternativeStatus: String,
    val contactGeometryEvidenceId: String?,
    val prePostObservationIds: List<String>,
    val conditionalModelAssumptions: List<String>,
)
data class AcousticSourceAssociationEvidence(
    val associationId: String,
    val pcmObservationNodeId: String,
    val acousticComponentNodeId: String,
    val candidateVisualEventNodeIds: List<String>,
    val clockRelationNodeId: String,
    val propagationDelayModelNodeId: String,
    val sourceAlternatives: List<String>,
    val supportRoomBodyAlternatives: List<String>,
    val identityTopologyIds: List<String>,
    val uncertaintyNodeId: String,
    val identifiability: Gate3Identifiability,
)

/** Cannot be manufactured by ordinary downstream constructors; admission verifies exact bytes. */
class AdmittedEvidenceArtifact private constructor(
    val artifact: TypedEvidenceArtifact,
    val artifactSha256: String,
    val artifactFile: File,
) {
    companion object {
        internal fun verified(artifact: TypedEvidenceArtifact, digest: String, file: File) = AdmittedEvidenceArtifact(artifact, digest, file)
    }
}

class ScientificLineageContext private constructor(
    val graph: ScientificLineageGraph,
    internal val admittedEvidence: Map<String, AdmittedEvidenceArtifact>,
) {
    fun withEvidence(evidence: AdmittedEvidenceArtifact): ScientificLineageContext {
        require(evidence.artifact.sessionId == graph.sessionId) { "EVIDENCE_SESSION_MISMATCH" }
        require(evidence.artifact.evidenceId !in admittedEvidence) { "DUPLICATE_EVIDENCE_ID" }
        val graphNodeIds = graph.nodes.map { it.nodeId }.toSet()
        require(evidence.artifact.sourceIds.isNotEmpty()) { "EVIDENCE_SOURCE_MISSING" }
        require(evidence.artifact.sourceIds.all(graphNodeIds::contains)) { "EVIDENCE_SOURCE_NOT_ADMITTED" }
        val dependencyNodes = evidence.artifact.dependencyGroupIds.filter { id -> graph.nodes.none { it.nodeId == id } }.map { id ->
            ScientificLineageFactory.node(
                id, LineageNodeKind.DEPENDENCY_GROUP, LineageGate.GATE4, "org.framechanics.dependency_group", "1.0.0",
                emptyList(), emptyList(), emptyList(), null, null, null, emptyList(), emptyList(),
                Gate3Identifiability.NOT_IDENTIFIABLE, emptyList(), "IMPLEMENTED", evidence.artifact.evidenceClass,
                JSONObject().put("dependency_group_id", id).toString(),
            )
        }
        val node = evidence.toNode()
        val edges = buildList {
            addAll(graph.edges)
            evidence.artifact.sourceIds.forEach { add(ScientificLineageEdge(it, node.nodeId, LineageEdgeKind.DERIVED_FROM)) }
            evidence.artifact.dependencyGroupIds.forEach { add(ScientificLineageEdge(it, node.nodeId, LineageEdgeKind.SHARES_DEPENDENCY_WITH)) }
        }
        return ScientificLineageContext(
            graph.copy(nodes = graph.nodes + dependencyNodes + node, edges = edges),
            admittedEvidence + (evidence.artifact.evidenceId to evidence),
        ).also { ScientificLineageValidator.requireValidIncremental(it.graph, dependencyNodes + node) }
    }

    internal fun append(node: ScientificLineageNode, edges: List<ScientificLineageEdge>, executionRecord: ScientificExecutionRecord? = null): ScientificLineageContext =
        ScientificLineageContext(graph.copy(nodes = graph.nodes + node, edges = graph.edges + edges,
            executionRecords = graph.executionRecords + listOfNotNull(executionRecord)), admittedEvidence)
            .also { ScientificLineageValidator.requireValidIncremental(it.graph, listOf(node), listOfNotNull(executionRecord)) }

    /** Appends one already-constructed derived subgraph and validates the complete graph once. */
    internal fun appendAll(nodes: List<ScientificLineageNode>, edges: List<ScientificLineageEdge>, executionRecords: List<ScientificExecutionRecord> = emptyList()): ScientificLineageContext {
        require(nodes.map { it.nodeId }.distinct().size == nodes.size) { "DUPLICATE_BATCH_LINEAGE_NODE" }
        return ScientificLineageContext(graph.copy(nodes = graph.nodes + nodes, edges = graph.edges + edges,
            executionRecords = graph.executionRecords + executionRecords), admittedEvidence)
            .also { ScientificLineageValidator.requireValidIncremental(it.graph, nodes, executionRecords) }
    }

    companion object {
        internal fun initial(graph: ScientificLineageGraph) = ScientificLineageContext(graph, emptyMap())
    }
}

object TypedEvidenceCodec {
    fun encode(value: TypedEvidenceArtifact): String = json(value).toString(2)
    fun decode(text: String): TypedEvidenceArtifact {
        val root = JSONObject(text)
        require(root.getString("schema_name") == TYPED_EVIDENCE_SCHEMA)
        require(root.getString("schema_version").substringBefore('.') == TYPED_EVIDENCE_VERSION.substringBefore('.'))
        return TypedEvidenceArtifact(
            root.getString("evidence_id"), EvidenceArtifactKind.valueOf(root.getString("kind")), root.getString("session_id"), root.nullableString("camera_id"),
            root.getString("scene_or_experiment_scope_id"), root.nullableLong("applicable_start_time_us"), root.nullableLong("applicable_end_time_us"),
            root.strings("body_ids"), root.strings("event_ids"), root.strings("source_ids"), root.nullableString("unit"), root.nullableString("coordinate_frame_id"),
            root.nullableString("source_clock_domain_id"), root.nullableString("target_clock_domain_id"), root.nullableDouble("uncertainty_value"), root.nullableString("uncertainty_unit"),
            root.getString("method"), root.getString("provenance"), root.strings("dependency_group_ids"), EvidenceClass.valueOf(root.getString("evidence_class")),
            root.getString("validation_status"), root.getJSONObject("payload").toString(), root.getString("schema_name"), root.getString("schema_version"),
        )
    }
    private fun json(value: TypedEvidenceArtifact) = JSONObject()
        .put("schema_name", value.schemaName).put("schema_version", value.schemaVersion).put("evidence_id", value.evidenceId).put("kind", value.kind.name)
        .put("session_id", value.sessionId).putNullable("camera_id", value.cameraId).put("scene_or_experiment_scope_id", value.sceneOrExperimentScopeId)
        .putNullable("applicable_start_time_us", value.applicableStartTimeUs).putNullable("applicable_end_time_us", value.applicableEndTimeUs)
        .put("body_ids", value.bodyIds.jsonArray()).put("event_ids", value.eventIds.jsonArray()).put("source_ids", value.sourceIds.jsonArray()).putNullable("unit", value.unit)
        .putNullable("coordinate_frame_id", value.coordinateFrameId).putNullable("source_clock_domain_id", value.sourceClockDomainId)
        .putNullable("target_clock_domain_id", value.targetClockDomainId).putNullable("uncertainty_value", value.uncertaintyValue)
        .putNullable("uncertainty_unit", value.uncertaintyUnit).put("method", value.method).put("provenance", value.provenance)
        .put("dependency_group_ids", value.dependencyGroupIds.jsonArray()).put("evidence_class", value.evidenceClass.name)
        .put("validation_status", value.validationStatus).put("payload", JSONObject(value.payloadJson))
}

private fun Collection<Any?>.jsonArray(): JSONArray = JSONArray().also { target -> forEach(target::put) }

object TypedEvidenceAdmission {
    fun admit(file: File, sessionId: String, purpose: LineageAdmissionPurpose): AdmittedEvidenceArtifact {
        require(file.isFile) { "EVIDENCE_ARTIFACT_MISSING" }
        val artifact = TypedEvidenceCodec.decode(file.readText())
        require(artifact.sessionId == sessionId) { "EVIDENCE_SESSION_MISMATCH" }
        require(artifact.evidenceId.isNotBlank() && artifact.sceneOrExperimentScopeId.isNotBlank()) { "EVIDENCE_SCOPE_MISSING" }
        require(artifact.method.isNotBlank() && artifact.provenance.isNotBlank()) { "EVIDENCE_PROVENANCE_MISSING" }
        require(artifact.dependencyGroupIds.isNotEmpty() && artifact.dependencyGroupIds.none(String::isBlank)) { "EVIDENCE_DEPENDENCY_MISSING" }
        if (purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE) require(artifact.evidenceClass == EvidenceClass.PHYSICAL_MEASUREMENT) { "SYNTHETIC_OR_ASSUMED_EVIDENCE_NOT_PHYSICAL" }
        validateTypedPayload(artifact)
        return AdmittedEvidenceArtifact.verified(artifact, ScientificLineageDigests.sha256(file.readBytes()), file.canonicalFile)
    }

    private fun validateTypedPayload(value: TypedEvidenceArtifact) {
        val payload = JSONObject(value.payloadJson)
        when (value.kind) {
            EvidenceArtifactKind.METRIC_SCALE -> {
                require(value.unit == "metre" && value.uncertaintyValue?.let { it.isFinite() && it >= 0.0 } == true)
                require(payload.getDouble("metres_per_native_unit").let { it.isFinite() && it > 0.0 })
                require(payload.getString("source_measurement_id").isNotBlank())
            }
            EvidenceArtifactKind.CAMERA_CALIBRATION -> {
                require(!value.cameraId.isNullOrBlank() && value.coordinateFrameId?.isNotBlank() == true)
                require(payload.has("intrinsics") || payload.getString("availability") == "NOT_MEASURED")
            }
            EvidenceArtifactKind.CLOCK_RELATION -> {
                require(!value.sourceClockDomainId.isNullOrBlank() && !value.targetClockDomainId.isNullOrBlank())
                require(payload.getString("relation_state").isNotBlank())
                if (payload.optBoolean("numeric_mapping_admitted", false)) require(payload.has("offset_seconds") && payload.has("drift_fraction"))
            }
            EvidenceArtifactKind.SYNCHRONIZATION_ASSOCIATION -> {
                require(!value.sourceClockDomainId.isNullOrBlank() && !value.targetClockDomainId.isNullOrBlank())
                require(payload.getString("association_status").isNotBlank() && payload.getString("identifiability").isNotBlank())
                require(payload.getString("score_semantics") == "RELATIVE_SCORE_NOT_PROBABILITY")
                require(payload.getJSONArray("candidates").length() >= 0)
            }
            EvidenceArtifactKind.ABSOLUTE_MASS_ANCHOR -> {
                require(value.bodyIds.size == 1 && value.unit == "kilogram")
                require(payload.getDouble("kilograms").let { it.isFinite() && it > 0.0 })
                require(payload.getDouble("standard_deviation_kg").let { it.isFinite() && it > 0.0 })
                require(payload.getString("measurement_method").isNotBlank())
            }
            EvidenceArtifactKind.CONTACT_ISOLATION -> {
                require(value.eventIds.size == 1 && value.bodyIds.isNotEmpty())
                require(payload.getString("identity_topology_id").isNotBlank())
                require(payload.getString("contact_hypothesis_id").isNotBlank())
                require(payload.has("participant_completeness") && payload.has("unresolved_additional_contacts") && payload.has("external_impulse_alternatives"))
                require(payload.getString("support_interaction_status").isNotBlank())
                require(payload.getJSONArray("pre_post_observation_ids").length() >= 2)
            }
            EvidenceArtifactKind.METRIC_KINEMATICS -> {
                require(value.eventIds.size == 1 && value.bodyIds.isNotEmpty() && value.unit == "metre_per_second")
                val changes = payload.getJSONArray("changes")
                require(changes.length() == value.bodyIds.size)
                val componentIds = mutableListOf<String>()
                for (index in 0 until changes.length()) {
                    val row = changes.getJSONObject(index)
                    val bodyId = row.getString("body_id")
                    require(bodyId in value.bodyIds)
                    componentIds += "$bodyId:before_m_per_s"
                    componentIds += "$bodyId:after_m_per_s"
                    listOf("before_m_per_s", "after_m_per_s").forEach { require(row.getDouble(it).isFinite()) }
                    listOf("before_sigma_m_per_s", "after_sigma_m_per_s").forEach { name -> if (row.has(name) && !row.isNull(name)) require(row.getDouble(name).let { it.isFinite() && it >= 0.0 }) }
                    listOf("before_dependency_group_id", "after_dependency_group_id", "dependency_group_id").forEach { name ->
                        if (row.has(name) && !row.isNull(name)) require(row.getString(name).isNotBlank() && row.getString(name) in value.dependencyGroupIds) { "KINEMATICS_COMPONENT_DEPENDENCY_NOT_IN_LINEAGE" }
                    }
                }
                if (payload.has("joint_covariance")) {
                    val joint = payload.getJSONObject("joint_covariance")
                    require(joint.getString("covariance_unit") == "metre_per_second_squared")
                    require((0 until joint.getJSONArray("component_ids").length()).map(joint.getJSONArray("component_ids")::getString) == componentIds)
                    val matrix = joint.getJSONArray("matrix")
                    require(matrix.length() == componentIds.size)
                    for (row in 0 until matrix.length()) {
                        val values = matrix.getJSONArray(row)
                        require(values.length() == componentIds.size && (0 until values.length()).all { values.getDouble(it).isFinite() })
                    }
                }
            }
            EvidenceArtifactKind.PCM_OBSERVATION -> {
                require(value.unit in setOf("sample_code", "normalized_full_scale"))
                require(payload.getInt("sample_rate_hz") > 0 && payload.getString("samples_sha256").isNotBlank())
            }
            EvidenceArtifactKind.CAMERA_MOTION_FIELD -> {
                require(!value.cameraId.isNullOrBlank() && value.unit == "pixel" && !value.coordinateFrameId.isNullOrBlank() && !value.sourceClockDomainId.isNullOrBlank())
                require(payload.getString("camera_configuration_id").isNotBlank())
                val observations = payload.getJSONArray("observations")
                require(observations.length() >= 1)
                for (index in 0 until observations.length()) {
                    val row = observations.getJSONObject(index)
                    require(row.getString("observation_id").isNotBlank())
                    require(row.getDouble("dx_px").isFinite() && row.getDouble("dy_px").isFinite())
                    require(row.getDouble("standard_deviation_px").let { it.isFinite() && it > 0.0 })
                    val dependencies = row.getJSONArray("dependency_group_ids").let { values -> (0 until values.length()).map(values::getString) }
                    require(dependencies.isNotEmpty() && dependencies.all { it in value.dependencyGroupIds }) { "CAMERA_OBSERVATION_DEPENDENCY_NOT_IN_LINEAGE" }
                    require(row.getJSONArray("lineage_node_ids").length() > 0)
                }
                require(payload.has("presentation_times_us") && payload.getJSONArray("presentation_times_us").length() >= 1)
                if (payload.optInt("inverse_payload_version", 1) >= 2) {
                    val presentationTimes = payload.getJSONArray("presentation_times_us").let { values -> (0 until values.length()).map(values::getLong).toSet() }
                    val componentIds = mutableListOf<String>()
                    for (index in 0 until observations.length()) {
                        val row = observations.getJSONObject(index)
                        require(row.getString("track_fragment_id").isNotBlank())
                        listOf("from_x_px", "from_y_px", "to_x_px", "to_y_px", "from_sensor_row", "to_sensor_row").forEach { name -> require(row.getDouble(name).isFinite()) }
                        val fromPts = row.getLong("from_presentation_time_us")
                        val toPts = row.getLong("to_presentation_time_us")
                        require(toPts > fromPts && fromPts in presentationTimes && toPts in presentationTimes) { "CAMERA_OBSERVATION_PTS_ANCESTRY_MISMATCH" }
                        if (row.has("relative_inverse_depth") && !row.isNull("relative_inverse_depth")) require(row.getDouble("relative_inverse_depth").let { it.isFinite() && it > 0.0 })
                        componentIds += "${row.getString("observation_id")}:du_px"
                        componentIds += "${row.getString("observation_id")}:dv_px"
                    }
                    val joint = payload.getJSONObject("joint_localization_covariance")
                    require(joint.getString("covariance_unit") == "pixel_squared")
                    val declaredComponents = joint.getJSONArray("component_ids").let { values -> (0 until values.length()).map(values::getString) }
                    require(declaredComponents == componentIds) { "CAMERA_COVARIANCE_COMPONENT_ORDER_MISMATCH" }
                    val matrix = joint.getJSONArray("matrix")
                    require(matrix.length() == componentIds.size)
                    for (row in 0 until matrix.length()) {
                        val values = matrix.getJSONArray(row)
                        require(values.length() == componentIds.size && (0 until values.length()).all { values.getDouble(it).isFinite() })
                        for (column in 0 until matrix.length()) require(kotlin.math.abs(values.getDouble(column) - matrix.getJSONArray(column).getDouble(row)) <= 32.0 * Math.ulp(kotlin.math.max(1.0, kotlin.math.abs(values.getDouble(column))))) { "CAMERA_COVARIANCE_NOT_SYMMETRIC" }
                    }
                    val covarianceDependencies = joint.getJSONArray("dependency_group_ids").let { values -> (0 until values.length()).map(values::getString) }
                    require(covarianceDependencies.isNotEmpty() && covarianceDependencies.all { it in value.dependencyGroupIds }) { "CAMERA_COVARIANCE_DEPENDENCY_NOT_IN_LINEAGE" }
                    val timing = payload.getJSONObject("rolling_shutter_exposure_state")
                    require(timing.getString("readout_knowledge") in setOf("CALIBRATED", "PARTIALLY_KNOWN", "UNKNOWN"))
                    require(timing.getString("exposure_knowledge") in setOf("CALIBRATED", "PARTIALLY_KNOWN", "UNKNOWN"))
                }
            }
        }
    }
}

object ScientificLineageAdmission {
    /**
     * Production entrypoint.  It creates only the immutable raw/index/Gate 3 ancestry; typed
     * camera evidence must subsequently be admitted against these exact nodes.  This deliberately
     * has no route for callers to seed poses, body coordinates, events, or calibration values.
     */
    fun fromProductionRaw(
        sessionId: String,
        manifestSha256: String,
        observationIndexSha256: String,
        gate3ProductSha256: String,
        gate3AlgorithmId: String,
        gate3AlgorithmVersion: String,
        gate3ValidationStatus: String,
        gate3DependencyGroupIds: List<String>,
    ): ScientificLineageContext {
        require(sessionId.isNotBlank() && manifestSha256.isNotBlank() && observationIndexSha256.isNotBlank() && gate3ProductSha256.isNotBlank())
        val gate1Id = "gate1_manifest:$manifestSha256"
        val gate2Id = "gate2_index:$observationIndexSha256"
        val gate3Id = "gate3_product:$gate3ProductSha256"
        val gate1 = ScientificLineageFactory.node(gate1Id, LineageNodeKind.RAW_ARTIFACT, LineageGate.GATE1, "org.framechanics.capture", "1.0.0",
            emptyList(), emptyList(), emptyList(), null, null, null, emptyList(), emptyList(), Gate3Identifiability.IDENTIFIABLE, emptyList(), "IMPLEMENTED", EvidenceClass.PHYSICAL_MEASUREMENT,
            JSONObject().put("manifest_sha256", manifestSha256).toString())
        val gate2 = ScientificLineageFactory.node(gate2Id, LineageNodeKind.INDEXED_OBSERVATION, LineageGate.GATE2, "org.framechanics.gate2.observation_index", "1.0.0",
            listOf(gate1Id), emptyList(), emptyList(), "microsecond", "encoded_video", "gate2_mp4_pts_us", emptyList(), emptyList(), Gate3Identifiability.IDENTIFIABLE,
            listOf("ACTUAL_PRESENTATION_TIMES"), "IMPLEMENTED", EvidenceClass.DERIVED_OBSERVATION, JSONObject().put("observation_index_sha256", observationIndexSha256).toString())
        val gate3 = ScientificLineageFactory.node(gate3Id, LineageNodeKind.GATE3_BODY_OBSERVATION_PRODUCT, LineageGate.GATE3, gate3AlgorithmId, gate3AlgorithmVersion,
            listOf(gate2Id), emptyList(), emptyList(), "pixel", "gate3_image", "gate2_mp4_pts_us", emptyList(), gate3DependencyGroupIds.distinct(), Gate3Identifiability.WEAKLY_IDENTIFIABLE,
            listOf("ANONYMOUS_VISUAL_OBSERVATIONS", "NO_SEMANTIC_BODY_CLASS"), gate3ValidationStatus, EvidenceClass.DERIVED_OBSERVATION,
            JSONObject().put("gate3_product_sha256", gate3ProductSha256).toString())
        return ScientificLineageContext.initial(ScientificLineageGraph("lineage:production:$gate3ProductSha256", sessionId, gate3ProductSha256,
            listOf(gate1, gate2, gate3), listOf(ScientificLineageEdge(gate1Id, gate2Id, LineageEdgeKind.DERIVED_FROM), ScientificLineageEdge(gate2Id, gate3Id, LineageEdgeKind.DERIVED_FROM))))
            .also { ScientificLineageValidator.requireValid(it.graph) }
    }

    fun fromGate4(product: EventContactGraphProduct, gate4ProductSha256: String): ScientificLineageContext {
        require(gate4ProductSha256.isNotBlank())
        val gate1Id = "gate1_manifest:${product.source.gate1ManifestSha256}"
        val gate2Id = "gate2_index:${product.source.gate2ObservationIndexSha256}"
        val gate3Id = "gate3_product:${product.source.gate3SchemaName}:${product.source.gate3SchemaVersion}"
        val rootId = "gate4_product:$gate4ProductSha256"
        val gate1 = ScientificLineageFactory.node(gate1Id, LineageNodeKind.RAW_ARTIFACT, LineageGate.GATE1, "org.framechanics.capture", "1.0.0", emptyList(), emptyList(), emptyList(), null, null, null, emptyList(), emptyList(), Gate3Identifiability.IDENTIFIABLE, emptyList(), "IMPLEMENTED", EvidenceClass.PHYSICAL_MEASUREMENT, JSONObject().put("manifest_sha256", product.source.gate1ManifestSha256).toString())
        val gate2 = ScientificLineageFactory.node(gate2Id, LineageNodeKind.INDEXED_OBSERVATION, LineageGate.GATE2, "org.framechanics.gate2.observation_index", "1.0.0", listOf(gate1Id), emptyList(), emptyList(), "microsecond", "encoded_video", "gate2_mp4_pts_us", emptyList(), emptyList(), Gate3Identifiability.IDENTIFIABLE, emptyList(), "IMPLEMENTED", EvidenceClass.DERIVED_OBSERVATION, JSONObject().put("observation_index_sha256", product.source.gate2ObservationIndexSha256).toString())
        val gate3 = ScientificLineageFactory.node(gate3Id, LineageNodeKind.GATE3_BODY_OBSERVATION_PRODUCT, LineageGate.GATE3, product.source.gate3AlgorithmId, product.source.gate3AlgorithmVersion, listOf(gate2Id), product.identityTopologies.flatMap { it.bodyIdentityMapping.values }.distinct(), emptyList(), "pixel", "gate3_image", "gate2_mp4_pts_us", emptyList(), product.identityTopologies.flatMap { it.dependencyGroupIds }.distinct(), if (product.identityTopologies.any { it.identifiability == Gate3Identifiability.NOT_IDENTIFIABLE }) Gate3Identifiability.NOT_IDENTIFIABLE else Gate3Identifiability.WEAKLY_IDENTIFIABLE, emptyList(), product.source.gate3ValidationStatus.name, EvidenceClass.DERIVED_OBSERVATION, JSONObject().put("schema_name", product.source.gate3SchemaName).put("schema_version", product.source.gate3SchemaVersion).toString())
        val root = ScientificLineageFactory.node(
            rootId, LineageNodeKind.INDEXED_OBSERVATION, LineageGate.GATE4, product.algorithmId, product.algorithmVersion,
            listOf(gate3Id), emptyList(), product.events.map { it.eventHypothesisId }, null, "gate3_image", "gate2_mp4_pts_us", emptyList(), emptyList(),
            if (product.events.any { it.identifiability == Gate3Identifiability.NOT_IDENTIFIABLE }) Gate3Identifiability.NOT_IDENTIFIABLE else Gate3Identifiability.WEAKLY_IDENTIFIABLE,
            listOf("IMAGE_SPACE_EVENT_GRAPH_NO_PHYSICAL_CONTACT_ESTABLISHMENT"), product.validationStatus.name, EvidenceClass.DERIVED_OBSERVATION,
            JSONObject().put("gate4_product_sha256", gate4ProductSha256).put("schema_name", product.schemaName).put("schema_version", product.schemaVersion).toString(),
        )
        val topologyNodes = product.identityTopologies.map { topology ->
            ScientificLineageFactory.node(
                "topology:${topology.topologyId}", LineageNodeKind.IDENTITY_TOPOLOGY, LineageGate.GATE3, product.source.gate3AlgorithmId, product.source.gate3AlgorithmVersion,
                listOf(gate3Id), topology.bodyIdentityMapping.values.distinct().sorted(), emptyList(), null, "gate3_image", "gate2_mp4_pts_us", emptyList(), topology.dependencyGroupIds,
                topology.identifiability, emptyList(), product.source.gate3ValidationStatus.name, EvidenceClass.DERIVED_OBSERVATION,
                JSONObject().put("topology_id", topology.topologyId).put("body_identity_mapping", JSONObject(topology.bodyIdentityMapping)).put("selected_identity_link_ids", topology.selectedIdentityLinkIds).put("supporting_observation_ids", topology.supportingObservationIds).put("relative_weight", topology.relativeWeight).put("weight_semantics", topology.weightSemantics.name).put("pruning_provenance", topology.pruningProvenance).toString(),
            )
        }
        val eventNodes = product.events.map { event ->
            ScientificLineageFactory.node(
                "event:${event.eventHypothesisId}", LineageNodeKind.EVENT_HYPOTHESIS, LineageGate.GATE4, product.algorithmId, product.algorithmVersion,
                listOf(rootId) + event.supportingIdentityTopologyIds.map { "topology:$it" }, event.topologyParticipantAlternatives.flatMap { it.participants }.map { it.participantId }.filterNot { it.contains("unresolved") }.distinct().sorted(),
                listOf(event.eventHypothesisId), "microsecond", "gate3_image", "gate2_mp4_pts_us", emptyList(),
                event.supportingIdentityTopologyIds.flatMap { id -> product.identityTopologies.singleOrNull { it.topologyId == id }?.dependencyGroupIds.orEmpty() }.distinct().sorted(),
                event.identifiability, listOf("EVENT_TIME_IS_INTERVAL", "CONTACT_NOT_ESTABLISHED"), product.validationStatus.name, EvidenceClass.DERIVED_OBSERVATION,
                JSONObject().put("event_hypothesis_id", event.eventHypothesisId).put("start_presentation_time_us", event.startPresentationTimeUs).put("end_presentation_time_us", event.endPresentationTimeUs).put("supporting_identity_topology_ids", event.supportingIdentityTopologyIds).put("causes", event.causeHypotheses.map { it.cause.name }).put("contact_established", event.contactHyperedges.any { it.isPhysicalContactEstablished }).toString(),
            )
        }
        val nodes = listOf(gate1, gate2, gate3, root) + topologyNodes + eventNodes
        val edges = buildList {
            add(ScientificLineageEdge(gate1Id, gate2Id, LineageEdgeKind.DERIVED_FROM))
            add(ScientificLineageEdge(gate2Id, gate3Id, LineageEdgeKind.DERIVED_FROM))
            add(ScientificLineageEdge(gate3Id, rootId, LineageEdgeKind.DERIVED_FROM))
            topologyNodes.forEach { add(ScientificLineageEdge(gate3Id, it.nodeId, LineageEdgeKind.DERIVED_FROM)) }
            eventNodes.forEach { eventNode -> eventNode.sourceNodeIds.forEach { source -> add(ScientificLineageEdge(source, eventNode.nodeId, if (source.startsWith("topology:")) LineageEdgeKind.APPLIES_TO_TOPOLOGY else LineageEdgeKind.DERIVED_FROM)) } }
        }
        return ScientificLineageContext.initial(ScientificLineageGraph("lineage:$gate4ProductSha256", product.source.sessionId, gate4ProductSha256, nodes, edges)).also { ScientificLineageValidator.requireValid(it.graph) }
    }
}


object ScientificLineageFactory {
    fun semanticId(prefix: String, payloadJson: String): String =
        "$prefix:${ScientificCanonicalJson.scientificDigest(payloadJson).take(24)}"

    fun semanticId(prefix: String, payload: JSONObject): String =
        "$prefix:${ScientificCanonicalJson.scientificDigest(payload).take(24)}"

    fun node(
        id: String, kind: LineageNodeKind, gate: LineageGate, algorithm: String, algorithmVersion: String,
        sources: List<String>, bodies: List<String>, events: List<String>, unit: String?, frame: String?, clock: String?,
        calibrations: List<String>, dependencies: List<String>, identifiability: Gate3Identifiability, assumptions: List<String>,
        validation: String, evidenceClass: EvidenceClass, payloadJson: String, schemaVersion: String = SCIENTIFIC_LINEAGE_VERSION,
        materializeCanonicalScientificPayload: Boolean = true,
    ): ScientificLineageNode {
        require(schemaVersion.substringBefore('.') == SCIENTIFIC_LINEAGE_VERSION.substringBefore('.')) { "UNSUPPORTED_LINEAGE_NODE_SCHEMA" }
        val historical = schemaVersion == "1.0.0"
        // Preserve the producer's exact canonical product representation for handoff integrity.
        // A separately sorted/filtered representation below defines scientific identity.
        val payload = JSONObject(payloadJson).toString()
        val payloadDigest = ScientificLineageDigests.sha256(payload.toByteArray())
        val scientificPayload = if (historical || !materializeCanonicalScientificPayload) null else ScientificCanonicalJson.scientific(payload)
        val scientificPayloadDigest = if (historical) null else scientificPayload?.let { ScientificLineageDigests.sha256(it.toByteArray(StandardCharsets.UTF_8)) }
            ?: ScientificCanonicalJson.scientificDigest(payload)
        val orderedSources = if (historical) sources.distinct() else sources.distinct().sorted()
        val orderedBodies = if (historical) bodies.distinct() else bodies.distinct().sorted()
        val orderedEvents = if (historical) events.distinct() else events.distinct().sorted()
        val orderedCalibrations = if (historical) calibrations.distinct() else calibrations.distinct().sorted()
        val orderedDependencies = if (historical) dependencies.distinct() else dependencies.distinct().sorted()
        val orderedAssumptions = if (historical) assumptions else assumptions.distinct().sorted()
        val basis = JSONObject().put("node_id", id).put("kind", kind.name).put("gate", gate.name).put("algorithm", algorithm).put("algorithm_version", algorithmVersion)
            .put("sources", sources.distinct().sorted()).put("bodies", bodies.distinct().sorted()).put("events", events.distinct().sorted()).put("unit", unit ?: JSONObject.NULL)
            .put("frame", frame ?: JSONObject.NULL).put("clock", clock ?: JSONObject.NULL).put("calibrations", calibrations.distinct().sorted()).put("dependencies", dependencies.distinct().sorted())
            .put("identifiability", identifiability.name).put("assumptions", orderedAssumptions).put("validation", validation).put("evidence_class", evidenceClass.name)
            .put(if (historical) "payload_sha256" else "canonical_scientific_payload_sha256", scientificPayloadDigest ?: payloadDigest)
            .also { if (!historical) it.put("node_schema_version", schemaVersion) }
        val derivation = ScientificLineageDigests.sha256((if (historical) basis.toString() else ScientificCanonicalJson.exact(basis.toString())).toByteArray())
        return ScientificLineageNode(id, kind, "org.framechanics.lineage_node", schemaVersion, gate, algorithm, algorithmVersion,
            orderedSources, orderedBodies, orderedEvents, unit, frame, clock, orderedCalibrations, orderedDependencies,
            identifiability, orderedAssumptions, validation, evidenceClass, payload, payloadDigest, derivation,
            scientificPayload, scientificPayloadDigest, materializeCanonicalScientificPayload)
    }
}

object ScientificExecutionRecordFactory {
    fun create(nodeId: String, elapsedNanos: Long, telemetryJson: String = "{}"): ScientificExecutionRecord {
        require(elapsedNanos >= 0L) { "NEGATIVE_EXECUTION_RUNTIME" }
        val telemetry = ScientificCanonicalJson.exact(telemetryJson)
        return ScientificExecutionRecord(nodeId, UUID.randomUUID().toString(), System.currentTimeMillis(), elapsedNanos,
            telemetry, ScientificLineageDigests.sha256(telemetry.toByteArray()))
    }
}

object ScientificLineageValidator {
    fun requireValid(graph: ScientificLineageGraph) {
        requireStructure(graph)
        validateNodes(graph.nodes)
        validateExecutionRecords(graph, graph.executionRecords)
    }

    internal fun requireValidIncremental(
        graph: ScientificLineageGraph,
        addedNodes: List<ScientificLineageNode>,
        addedExecutionRecords: List<ScientificExecutionRecord> = emptyList(),
    ) {
        requireStructure(graph)
        validateNodes(addedNodes)
        validateExecutionRecords(graph, addedExecutionRecords)
    }

    private fun requireStructure(graph: ScientificLineageGraph) {
        require(graph.schemaName == SCIENTIFIC_LINEAGE_SCHEMA && graph.schemaVersion.substringBefore('.') == SCIENTIFIC_LINEAGE_VERSION.substringBefore('.')) { "UNSUPPORTED_LINEAGE_SCHEMA" }
        require(graph.nodes.map { it.nodeId }.distinct().size == graph.nodes.size) { "DUPLICATE_LINEAGE_NODE" }
        val ids = graph.nodes.map { it.nodeId }.toSet()
        require(graph.nodes.all { node -> node.sourceNodeIds.all(ids::contains) && node.calibrationNodeIds.all(ids::contains) }) { "BROKEN_LINEAGE_REFERENCE" }
        require(graph.edges.all { it.fromNodeId in ids && it.toNodeId in ids }) { "BROKEN_LINEAGE_EDGE" }
        requireAcyclic(graph)
    }

    private fun validateNodes(nodes: List<ScientificLineageNode>) {
        nodes.forEach { node ->
            require(node.payloadSha256 == ScientificLineageDigests.sha256(JSONObject(node.payloadJson).toString().toByteArray())) { "LINEAGE_PAYLOAD_DIGEST_MISMATCH_${node.nodeId}" }
            val rebuilt = ScientificLineageFactory.node(node.nodeId, node.nodeKind, node.producingGate, node.producingAlgorithmId, node.producingAlgorithmVersion, node.sourceNodeIds, node.bodyIds, node.eventIds, node.unit, node.coordinateFrameId, node.clockDomainId, node.calibrationNodeIds, node.dependencyGroupIds, node.identifiability, node.assumptions, node.validationStatus, node.evidenceClass, node.payloadJson, node.schemaVersion, node.canonicalScientificPayloadMaterialized)
            require(rebuilt.canonicalScientificPayloadJson == node.canonicalScientificPayloadJson && rebuilt.canonicalScientificPayloadSha256 == node.canonicalScientificPayloadSha256) { "LINEAGE_CANONICAL_PAYLOAD_MISMATCH_${node.nodeId}" }
            require(rebuilt.derivationSha256 == node.derivationSha256) { "LINEAGE_DERIVATION_DIGEST_MISMATCH_${node.nodeId}" }
            if (node.nodeKind in setOf(LineageNodeKind.MECHANICS_RESULT, LineageNodeKind.SHARED_BODY_RESULT, LineageNodeKind.MASS_MATERIAL_RESULT)) require(node.sourceNodeIds.isNotEmpty() && node.bodyIds.isNotEmpty() && node.eventIds.isNotEmpty()) { "UNSCOPED_SCIENTIFIC_RESULT_${node.nodeId}" }
        }
    }

    private fun validateExecutionRecords(graph: ScientificLineageGraph, records: List<ScientificExecutionRecord>) {
        val ids = graph.nodes.map { it.nodeId }.toSet()
        records.forEach { record ->
            require(record.nodeId in ids && record.executionId.isNotBlank() && record.createdAtEpochMs >= 0L && record.elapsedNanos >= 0L) { "INVALID_EXECUTION_RECORD" }
            require(record.telemetrySha256 == ScientificLineageDigests.sha256(ScientificCanonicalJson.exact(record.telemetryJson).toByteArray())) { "EXECUTION_TELEMETRY_DIGEST_MISMATCH" }
        }
    }

    private fun requireAcyclic(graph: ScientificLineageGraph) {
        val derivationKinds = setOf(LineageEdgeKind.DERIVED_FROM, LineageEdgeKind.SUPPORTED_BY, LineageEdgeKind.CALIBRATED_BY, LineageEdgeKind.CONDITIONAL_ON)
        val outgoing = graph.edges.filter { it.kind in derivationKinds }.groupBy { it.fromNodeId }
        val visiting = mutableSetOf<String>(); val done = mutableSetOf<String>()
        fun visit(id: String) {
            require(id !in visiting) { "CYCLIC_SCIENTIFIC_LINEAGE" }
            if (id in done) return
            visiting += id; outgoing[id].orEmpty().forEach { visit(it.toNodeId) }; visiting -= id; done += id
        }
        graph.nodes.forEach { visit(it.nodeId) }
    }
}

object ScientificLineageDigests {
    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

object ScientificCanonicalJson {
    private val omittedScientificKeys = setOf(
        "execution_id", "created_at", "created_at_epoch_ms", "started_at", "finished_at",
        "runtime_nanos", "runtime_nanoseconds", "elapsed_nanos", "measured_elapsed_nanos",
        "wall_clock_nanos", "cpu_time_nanos", "cache_key",
    )

    fun exact(text: String): String = canonical(JSONObject(text), false).toString()
    fun scientific(text: String): String = canonical(JSONObject(text), true).toString()
    fun scientificDigest(text: String): String = scientificDigest(JSONObject(text))
    fun scientificDigest(value: JSONObject): String = CanonicalScientificDigestWriter().also { it.write(value) }.finish()

    private fun canonical(value: Any?, scientific: Boolean): Any = when (value) {
        is JSONObject -> JSONObject().also { output ->
            value.keys().asSequence().toList().sorted().forEach { key ->
                val lower = key.lowercase()
                val omit = scientific && (lower in omittedScientificKeys || lower.endsWith("sha256") || lower.endsWith("_digest") || lower == "digest")
                if (!omit) output.put(key, canonical(value.get(key), scientific))
            }
        }
        is JSONArray -> JSONArray().also { output -> for (index in 0 until value.length()) output.put(canonical(value.get(index), scientific)) }
        else -> value ?: JSONObject.NULL
    }
}

private class CanonicalScientificDigestWriter {
    private val digest = MessageDigest.getInstance("SHA-256")

    fun write(value: Any?) {
        when (value) {
            is JSONObject -> writeObject(value)
            is JSONArray -> writeArray(value)
            is Collection<*> -> writeCollection(value)
            is Map<*, *> -> writeObject(JSONObject(value))
            JSONObject.NULL, null -> token("null")
            is String -> token(JSONObject.quote(value))
            is Boolean -> token(if (value) "true" else "false")
            is Number -> token(JSONObject.numberToString(value))
            else -> throw IllegalArgumentException("UNSUPPORTED_CANONICAL_SCIENTIFIC_SCALAR_${value::class.java.name}")
        }
    }

    fun finish(): String = digest.digest().joinToString("") { "%02x".format(it) }

    private fun writeObject(value: JSONObject) {
        // Historic canonicalization inserts sorted keys into a fresh JSONObject, whose serializer
        // then uses its own deterministic internal-map iteration. Reproduce that exact key order
        // without retaining a deep canonical value copy.
        val historicalKeySkeleton = JSONObject()
        value.keys().asSequence().toList().sorted().forEach { key ->
            val lower = key.lowercase()
            val omit = lower in omittedScientificKeys || lower.endsWith("sha256") || lower.endsWith("_digest") || lower == "digest"
            if (!omit) historicalKeySkeleton.put(key, JSONObject.NULL)
        }
        token("{")
        var emitted = false
        historicalKeySkeleton.keys().asSequence().toList().forEach { key ->
            if (emitted) token(",")
            token(JSONObject.quote(key)); token(":"); write(value.get(key))
            emitted = true
        }
        token("}")
    }

    private fun writeArray(value: JSONArray) {
        token("[")
        for (index in 0 until value.length()) {
            if (index > 0) token(",")
            write(value.get(index))
        }
        token("]")
    }

    private fun writeCollection(value: Collection<*>) {
        token("[")
        value.forEachIndexed { index, item ->
            if (index > 0) token(",")
            write(item)
        }
        token("]")
    }

    private fun token(value: String) = digest.update(value.toByteArray(StandardCharsets.UTF_8))

    companion object {
        private val omittedScientificKeys = setOf(
            "execution_id", "created_at", "created_at_epoch_ms", "started_at", "finished_at",
            "runtime_nanos", "runtime_nanoseconds", "elapsed_nanos", "measured_elapsed_nanos",
            "wall_clock_nanos", "cpu_time_nanos", "cache_key",
        )
    }
}

private fun AdmittedEvidenceArtifact.toNode(): ScientificLineageNode {
    val value = artifact
    val kind = when (value.kind) {
        EvidenceArtifactKind.METRIC_SCALE -> LineageNodeKind.METRIC_SCALE_CALIBRATION
        EvidenceArtifactKind.CAMERA_CALIBRATION -> LineageNodeKind.CAMERA_CALIBRATION
        EvidenceArtifactKind.CLOCK_RELATION -> LineageNodeKind.CLOCK_RELATION
        EvidenceArtifactKind.SYNCHRONIZATION_ASSOCIATION -> LineageNodeKind.SYNCHRONIZATION_ASSOCIATION
        EvidenceArtifactKind.ABSOLUTE_MASS_ANCHOR -> LineageNodeKind.ABSOLUTE_MASS_ANCHOR
        EvidenceArtifactKind.CONTACT_ISOLATION -> LineageNodeKind.CONTACT_ISOLATION_EVIDENCE
        EvidenceArtifactKind.METRIC_KINEMATICS -> LineageNodeKind.METRIC_KINEMATICS_OBSERVATION
        EvidenceArtifactKind.PCM_OBSERVATION -> LineageNodeKind.PCM_OBSERVATION
        EvidenceArtifactKind.CAMERA_MOTION_FIELD -> LineageNodeKind.CAMERA_MOTION_FIELD_OBSERVATION
    }
    return ScientificLineageFactory.node(value.evidenceId, kind, LineageGate.GATE4, "org.framechanics.typed_evidence_admission", "1.0.0", value.sourceIds, value.bodyIds, value.eventIds, value.unit, value.coordinateFrameId, value.sourceClockDomainId, emptyList(), value.dependencyGroupIds, Gate3Identifiability.IDENTIFIABLE, emptyList(), value.validationStatus, value.evidenceClass, JSONObject(value.payloadJson).put("artifact_sha256", artifactSha256).put("method", value.method).put("provenance", value.provenance).put("camera_id", value.cameraId ?: JSONObject.NULL).put("scope", value.sceneOrExperimentScopeId).toString())
}

private fun JSONObject.putNullable(name: String, value: Any?): JSONObject = put(name, value ?: JSONObject.NULL)
private fun JSONObject.nullableString(name: String): String? = if (has(name) && !isNull(name)) getString(name) else null
private fun JSONObject.nullableLong(name: String): Long? = if (has(name) && !isNull(name)) getLong(name) else null
private fun JSONObject.nullableDouble(name: String): Double? = if (has(name) && !isNull(name)) getDouble(name) else null
private fun JSONObject.strings(name: String): List<String> = getJSONArray(name).let { a -> (0 until a.length()).map(a::getString) }
