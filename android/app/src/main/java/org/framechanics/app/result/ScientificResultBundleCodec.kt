package org.framechanics.app.result

import org.json.JSONArray
import org.json.JSONObject

const val SCIENTIFIC_EXECUTION_TRACE_SCHEMA = "org.framechanics.result.scientific_execution_trace"
const val SCIENTIFIC_EXECUTION_TRACE_VERSION = "1.0.0"

object ScientificResultBundleCodec {
    fun encode(value: ScientificResultBundle): String = json(value).toString(2)

    /** Shared strict representation for a terminal non-result trace. */
    fun encodeTrace(value: ScientificExecutionTrace): String = JSONObject()
        .put("schema_name", SCIENTIFIC_EXECUTION_TRACE_SCHEMA)
        .put("schema_version", SCIENTIFIC_EXECUTION_TRACE_VERSION)
        .put("trace", json(value)).toString(2)

    fun decodeTrace(text: String): ScientificExecutionTrace {
        val root = JSONObject(text)
        require(root.getString("schema_name") == SCIENTIFIC_EXECUTION_TRACE_SCHEMA) { "TRACE_SCHEMA_MISMATCH" }
        require(root.getString("schema_version") == SCIENTIFIC_EXECUTION_TRACE_VERSION) { "TRACE_VERSION_MISMATCH" }
        return trace(root.getJSONObject("trace"))
    }

    fun decode(text: String): ScientificResultBundle {
        val root = JSONObject(text)
        require(root.getString("schema_name") == SCIENTIFIC_RESULT_BUNDLE_SCHEMA) { "RESULT_SCHEMA_MISMATCH" }
        require(root.getString("schema_version") == SCIENTIFIC_RESULT_BUNDLE_VERSION) { "RESULT_VERSION_MISMATCH" }
        return ScientificResultBundle(root.getString("source_gate8_root_node_id"), root.getString("source_gate8_root_sha256"),
            root.getJSONArray("entries").objects().map(::entry), root.getString("status"), root.getJSONArray("diagnostics").strings(),
            root.getLong("runtime_nanos"), root.getJSONArray("deterministic_summary").strings(),
            root.getJSONObject("target_availability").let { availability -> ProductScientificTarget.entries.associateWith { target ->
                ScientificTargetAvailability.valueOf(availability.getString(target.name)) } },
            root.getJSONArray("audit_diagnostics").strings(), root.optJSONObject("execution_trace")?.let(::trace),
            root.getString("schema_name"), root.getString("schema_version"), root.getString("coordinator_id"), root.getString("coordinator_version"))
    }

    private fun json(value: ScientificResultBundle) = JSONObject().put("schema_name", value.schemaName).put("schema_version", value.schemaVersion)
        .put("coordinator_id", value.coordinatorId).put("coordinator_version", value.coordinatorVersion)
        .put("source_gate8_root_node_id", value.sourceGate8RootNodeId).put("source_gate8_root_sha256", value.sourceGate8RootSha256)
        .put("status", value.status).put("diagnostics", jsonArray(value.diagnostics)).put("runtime_nanos", value.runtimeNanos)
        .put("deterministic_summary", jsonArray(value.deterministicSummary)).put("audit_diagnostics", jsonArray(value.auditDiagnostics))
        .put("target_availability", JSONObject(value.targetAvailability.entries.associate { it.key.name to it.value.name }))
        .put("entries", jsonArray(value.entries.map(::json))).put("execution_trace", value.executionTrace?.let(::json))

    private fun json(value: ScientificResultEntry) = JSONObject().put("entry_id", value.entryId).put("kind", value.kind.name)
        .put("quantity", value.quantity).put("target", value.target.name).put("target_body_ids", jsonArray(value.targetBodyIds))
        .put("global_hypothesis_id", value.globalHypothesisId).put("identity_topology_id", value.identityTopologyId)
        .put("result_class", value.resultClass).put("value", value.value).put("unit", value.unit)
        .put("standard_deviation", value.standardDeviation).put("interval_minimum", value.interval95?.start)
        .put("interval_maximum", value.interval95?.endInclusive).put("relative_values", JSONObject(value.relativeValues.toSortedMap()))
        .put("equation", value.equation).put("ordering", value.ordering).put("identifiability", value.identifiability)
        .put("assumptions", jsonArray(value.assumptions)).put("warnings_or_refusal_reasons", jsonArray(value.warningsOrRefusalReasons))
        .put("source_gate8_result_node_id", value.sourceGate8ResultNodeId).put("source_gate8_root_sha256", value.sourceGate8RootSha256)
        .put("strength", value.strength.name).put("availability", value.availability.name).put("condition_set", json(value.conditionSet))
        .put("uncertainty", json(value.uncertainty)).put("gauges", jsonArray(value.gauges)).put("dependency_node_ids", jsonArray(value.dependencyNodeIds))
        .put("source_scientific_node_ids", jsonArray(value.sourceScientificNodeIds)).put("validation_status", value.validationStatus)
        .put("source_algorithm_id", value.sourceAlgorithmId).put("source_algorithm_version", value.sourceAlgorithmVersion)
        .put("derivation_sha256", value.derivationSha256).put("exhaustive_hypothesis_coverage", value.exhaustiveHypothesisCoverage)

    private fun entry(root: JSONObject): ScientificResultEntry {
        val minimum = root.optNullableDouble("interval_minimum"); val maximum = root.optNullableDouble("interval_maximum")
        val relatives = root.getJSONObject("relative_values").let { objectValue -> objectValue.keys().asSequence().associateWith { objectValue.getDouble(it) } }
        return ScientificResultEntry(root.getString("entry_id"), ScientificResultEntryKind.valueOf(root.getString("kind")), root.getString("quantity"),
            root.getJSONArray("target_body_ids").strings(), root.getString("global_hypothesis_id"), root.getString("identity_topology_id"),
            root.getString("result_class"), root.optNullableDouble("value"), root.optNullableString("unit"), root.optNullableDouble("standard_deviation"),
            if (minimum != null && maximum != null) minimum..maximum else null, relatives, root.optNullableString("equation"), root.optNullableString("ordering"),
            root.getString("identifiability"), root.getJSONArray("assumptions").strings(), root.getJSONArray("warnings_or_refusal_reasons").strings(),
            root.optNullableString("source_gate8_result_node_id"), root.getString("source_gate8_root_sha256"),
            ProductScientificTarget.valueOf(root.getString("target")), ScientificResultStrength.valueOf(root.getString("strength")),
            ScientificTargetAvailability.valueOf(root.getString("availability")), condition(root.getJSONObject("condition_set")),
            uncertainty(root.getJSONObject("uncertainty")), root.getJSONArray("gauges").strings(), root.getJSONArray("dependency_node_ids").strings(),
            root.getJSONArray("source_scientific_node_ids").strings(), root.getString("validation_status"), root.getString("source_algorithm_id"),
            root.getString("source_algorithm_version"), root.getString("derivation_sha256"), root.getBoolean("exhaustive_hypothesis_coverage"))
    }

    private fun json(value: ScientificConditionSet) = JSONObject().put("world_hypothesis_id", value.worldHypothesisId)
        .put("camera_hypothesis_id", value.cameraHypothesisId).put("identity_topology_id", value.identityTopologyId)
        .put("event_hypothesis_ids", jsonArray(value.eventHypothesisIds)).put("mechanics_hypothesis_ids", jsonArray(value.mechanicsHypothesisIds))
        .put("audiovisual_association_ids", jsonArray(value.audiovisualAssociationIds)).put("modal_hypothesis_ids", jsonArray(value.modalHypothesisIds))
        .put("geometry_hypothesis_ids", jsonArray(value.geometryHypothesisIds)).put("boundary_hypothesis_ids", jsonArray(value.boundaryHypothesisIds))
        .put("global_hypothesis_id", value.globalHypothesisId)

    private fun condition(root: JSONObject) = ScientificConditionSet(root.optNullableString("world_hypothesis_id"),
        root.optNullableString("camera_hypothesis_id"), root.optNullableString("identity_topology_id"), root.getJSONArray("event_hypothesis_ids").strings(),
        root.getJSONArray("mechanics_hypothesis_ids").strings(), root.getJSONArray("audiovisual_association_ids").strings(),
        root.getJSONArray("modal_hypothesis_ids").strings(), root.getJSONArray("geometry_hypothesis_ids").strings(),
        root.getJSONArray("boundary_hypothesis_ids").strings(), root.optNullableString("global_hypothesis_id"))

    private fun json(value: ScientificUncertaintyPresentation) = JSONObject().put("kinds", jsonArray(value.kinds.map { it.name }))
        .put("standard_uncertainty", value.standardUncertainty).put("interval_minimum", value.intervalMinimum)
        .put("interval_maximum", value.intervalMaximum).put("covariance_reference_node_ids", jsonArray(value.covarianceReferenceNodeIds))
        .put("description", value.description)

    private fun uncertainty(root: JSONObject) = ScientificUncertaintyPresentation(root.getJSONArray("kinds").strings().map(ScientificUncertaintyKind::valueOf),
        root.optNullableDouble("standard_uncertainty"), root.optNullableDouble("interval_minimum"), root.optNullableDouble("interval_maximum"),
        root.getJSONArray("covariance_reference_node_ids").strings(), root.getString("description"))

    internal fun json(value: ScientificExecutionTrace) = JSONObject().put("execution_id", value.executionId).put("session_id", value.sessionId)
        .put("overall_status", value.overallStatus.name).put("failure_categories", jsonArray(value.failureCategories.map { it.name }))
        .put("incomplete_hypothesis_coverage", value.incompleteHypothesisCoverage).put("total_elapsed_nanos", value.totalElapsedNanos)
        .put("estimated_peak_working_bytes", value.estimatedPeakWorkingBytes).put("records", jsonArray(value.records.map(::json)))

    internal fun trace(root: JSONObject) = ScientificExecutionTrace(root.getString("execution_id"), root.getString("session_id"),
        root.getJSONArray("records").objects().map(::record), ScientificStageStatus.valueOf(root.getString("overall_status")),
        root.getJSONArray("failure_categories").strings().map(ScientificFailureCategory::valueOf), root.getBoolean("incomplete_hypothesis_coverage"),
        root.getLong("total_elapsed_nanos"), root.getLong("estimated_peak_working_bytes"))

    private fun json(value: ScientificStageRecord) = JSONObject().put("stage", value.stage.name).put("status", value.status.name)
        .put("failure_category", value.failureCategory.name).put("source_node_ids", jsonArray(value.sourceNodeIds)).put("result_node_ids", jsonArray(value.resultNodeIds))
        .put("diagnostics", jsonArray(value.diagnostics)).put("validation_status", value.validationStatus).put("resources", json(value.resources))
        .put("pruning", value.pruning?.let(::json))

    private fun record(root: JSONObject) = ScientificStageRecord(ScientificStageId.valueOf(root.getString("stage")),
        ScientificStageStatus.valueOf(root.getString("status")), ScientificFailureCategory.valueOf(root.getString("failure_category")),
        root.getJSONArray("source_node_ids").strings(), root.getJSONArray("result_node_ids").strings(), root.getJSONArray("diagnostics").strings(),
        root.getString("validation_status"), resources(root.getJSONObject("resources")), root.optJSONObject("pruning")?.let(::pruning))

    private fun json(value: ScientificStageResources) = JSONObject().put("decoded_or_visited_frame_count", value.decodedOrVisitedFrameCount)
        .put("pcm_frame_count", value.pcmFrameCount).put("camera_hypothesis_count", value.cameraHypothesisCount)
        .put("world_hypothesis_count", value.worldHypothesisCount).put("event_hypothesis_count", value.eventHypothesisCount)
        .put("mechanics_hypothesis_count", value.mechanicsHypothesisCount).put("acoustic_component_count", value.acousticComponentCount)
        .put("audiovisual_topology_count", value.audiovisualTopologyCount).put("modal_hypothesis_count", value.modalHypothesisCount)
        .put("global_hypothesis_count", value.globalHypothesisCount).put("target_result_count", value.targetResultCount)
        .put("estimated_peak_working_bytes", value.estimatedPeakWorkingBytes).put("elapsed_nanos", value.elapsedNanos)

    private fun resources(root: JSONObject) = ScientificStageResources(root.getLong("decoded_or_visited_frame_count"), root.getLong("pcm_frame_count"),
        root.getInt("camera_hypothesis_count"), root.getInt("world_hypothesis_count"), root.getInt("event_hypothesis_count"),
        root.getInt("mechanics_hypothesis_count"), root.getInt("acoustic_component_count"), root.getInt("audiovisual_topology_count"),
        root.getInt("modal_hypothesis_count"), root.getInt("global_hypothesis_count"), root.getInt("target_result_count"),
        root.getLong("estimated_peak_working_bytes"), root.getLong("elapsed_nanos"))

    private fun json(value: ScientificPruningAccounting) = JSONObject().put("stage", value.stage.name).put("generated_count", value.generatedCount)
        .put("retained_count", value.retainedCount).put("pruned_count", value.prunedCount).put("reasons", jsonArray(value.reasons))
        .put("score_semantics", value.scoreSemantics).put("exhaustive_coverage_established", value.exhaustiveCoverageEstablished)

    private fun pruning(root: JSONObject) = ScientificPruningAccounting(ScientificStageId.valueOf(root.getString("stage")),
        root.getInt("generated_count"), root.getInt("retained_count"), root.getInt("pruned_count"), root.getJSONArray("reasons").strings(),
        root.getString("score_semantics"), root.getBoolean("exhaustive_coverage_established"))

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun jsonArray(values: Iterable<Any?>) = JSONArray().apply { values.forEach { put(it) } }
    private fun JSONObject.optNullableString(key: String) = if (!has(key) || isNull(key)) null else getString(key)
    private fun JSONObject.optNullableDouble(key: String) = if (!has(key) || isNull(key)) null else getDouble(key)
}
