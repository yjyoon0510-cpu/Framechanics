package org.framechanics.app.lineage

import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.json.JSONArray
import org.json.JSONObject

object ScientificLineageCodec {
    fun encode(graph: ScientificLineageGraph): String = json(graph).toString(2)

    fun decode(text: String): ScientificLineageGraph {
        val root = JSONObject(text)
        val graph = ScientificLineageGraph(
            root.getString("graph_id"), root.getString("session_id"), root.getString("gate4_product_sha256"),
            root.array("nodes").objects(::node), root.array("edges").objects(::edge),
            root.getString("schema_name"), root.getString("schema_version"),
            root.optJSONArray("execution_records")?.objects(::executionRecord).orEmpty(),
        )
        ScientificLineageValidator.requireValid(graph)
        return graph
    }

    private fun json(graph: ScientificLineageGraph) = JSONObject()
        .put("schema_name", graph.schemaName).put("schema_version", graph.schemaVersion)
        .put("graph_id", graph.graphId).put("session_id", graph.sessionId).put("gate4_product_sha256", graph.gate4ProductSha256)
        .put("nodes", graph.nodes.sortedBy { it.nodeId }.array(::json)).put("edges", graph.edges.sortedWith(compareBy<ScientificLineageEdge> { it.fromNodeId }.thenBy { it.toNodeId }.thenBy { it.kind.name }).array(::json))
        .also { if (graph.schemaVersion != "1.0.0" || graph.executionRecords.isNotEmpty()) it.put("execution_records", graph.executionRecords.sortedWith(compareBy<ScientificExecutionRecord> { it.nodeId }.thenBy { it.executionId }).array(::json)) }

    private fun json(value: ScientificLineageNode) = JSONObject()
        .put("node_id", value.nodeId).put("node_kind", value.nodeKind.name).put("schema_name", value.schemaName).put("schema_version", value.schemaVersion)
        .put("producing_gate", value.producingGate.name).put("producing_algorithm_id", value.producingAlgorithmId).put("producing_algorithm_version", value.producingAlgorithmVersion)
        .put("source_node_ids", value.sourceNodeIds).put("body_ids", value.bodyIds).put("event_ids", value.eventIds)
        .put("unit", value.unit ?: JSONObject.NULL).put("coordinate_frame_id", value.coordinateFrameId ?: JSONObject.NULL).put("clock_domain_id", value.clockDomainId ?: JSONObject.NULL)
        .put("calibration_node_ids", value.calibrationNodeIds).put("dependency_group_ids", value.dependencyGroupIds)
        .put("identifiability", value.identifiability.name).put("assumptions", value.assumptions).put("validation_status", value.validationStatus)
        .put("evidence_class", value.evidenceClass.name).put("payload", JSONObject(value.payloadJson)).put("payload_sha256", value.payloadSha256).put("derivation_sha256", value.derivationSha256)
        .also { if (value.canonicalScientificPayloadJson != null) it.put("canonical_scientific_payload", JSONObject(value.canonicalScientificPayloadJson)) }
        .also { if (value.canonicalScientificPayloadSha256 != null) it.put("canonical_scientific_payload_sha256", value.canonicalScientificPayloadSha256) }
        .also { if (!value.canonicalScientificPayloadMaterialized) it.put("canonical_scientific_payload_materialized", false) }

    private fun node(value: JSONObject) = ScientificLineageNode(
        value.getString("node_id"), LineageNodeKind.valueOf(value.getString("node_kind")), value.getString("schema_name"), value.getString("schema_version"),
        LineageGate.valueOf(value.getString("producing_gate")), value.getString("producing_algorithm_id"), value.getString("producing_algorithm_version"),
        value.strings("source_node_ids"), value.strings("body_ids"), value.strings("event_ids"), value.nullableString("unit"), value.nullableString("coordinate_frame_id"), value.nullableString("clock_domain_id"),
        value.strings("calibration_node_ids"), value.strings("dependency_group_ids"), Gate3Identifiability.valueOf(value.getString("identifiability")), value.strings("assumptions"),
        value.getString("validation_status"), EvidenceClass.valueOf(value.getString("evidence_class")), value.getJSONObject("payload").toString(), value.getString("payload_sha256"), value.getString("derivation_sha256"),
        value.optJSONObject("canonical_scientific_payload")?.toString(), value.optString("canonical_scientific_payload_sha256").ifBlank { null },
        value.optBoolean("canonical_scientific_payload_materialized", true),
    )

    private fun json(value: ScientificExecutionRecord) = JSONObject()
        .put("node_id", value.nodeId).put("execution_id", value.executionId).put("created_at_epoch_ms", value.createdAtEpochMs)
        .put("elapsed_nanos", value.elapsedNanos).put("telemetry", JSONObject(value.telemetryJson)).put("telemetry_sha256", value.telemetrySha256)

    private fun executionRecord(value: JSONObject) = ScientificExecutionRecord(
        value.getString("node_id"), value.getString("execution_id"), value.getLong("created_at_epoch_ms"), value.getLong("elapsed_nanos"),
        value.getJSONObject("telemetry").toString(), value.getString("telemetry_sha256"),
    )

    private fun json(value: ScientificLineageEdge) = JSONObject().put("from_node_id", value.fromNodeId).put("to_node_id", value.toNodeId).put("kind", value.kind.name)
    private fun edge(value: JSONObject) = ScientificLineageEdge(value.getString("from_node_id"), value.getString("to_node_id"), LineageEdgeKind.valueOf(value.getString("kind")))

    private fun <T> List<T>.array(mapper: (T) -> JSONObject): JSONArray = JSONArray().also { out -> forEach { out.put(mapper(it)) } }
    private fun JSONObject.array(name: String): JSONArray = getJSONArray(name)
    private fun <T> JSONArray.objects(mapper: (JSONObject) -> T): List<T> = (0 until length()).map { mapper(getJSONObject(it)) }
    private fun JSONObject.strings(name: String): List<String> = getJSONArray(name).let { a -> (0 until a.length()).map(a::getString) }
    private fun JSONObject.nullableString(name: String): String? = if (has(name) && !isNull(name)) getString(name) else null
}
