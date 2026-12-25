package org.framechanics.app.production

import java.io.File
import org.framechanics.app.gate2.contract.ObservationIndex
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.TypedEvidenceAdmission
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.framechanics.app.lineage.TypedEvidenceCodec
import org.json.JSONArray
import org.json.JSONObject

/** Raw/index-to-typed-evidence transport. It never selects a synchronization or invents calibration. */
internal object ProductionTypedCameraEvidence {
    data class Bound(val context: ScientificLineageContext, val clockIds: List<String>, val associationId: String?, val calibrationId: String?)

    fun bind(index: ObservationIndex, context: ScientificLineageContext, directory: File): Bound {
        require(index.sourceSession.sessionId == context.graph.sessionId) { "PRODUCTION_TYPED_EVIDENCE_SESSION_MISMATCH" }
        require(directory.exists() || directory.mkdirs()) { "PRODUCTION_TYPED_EVIDENCE_DIRECTORY_UNAVAILABLE" }
        var updated = context
        val orderedClockRelations = index.clockRelations.sortedBy(::clockScientificKey)
        val clockIdsByRelation = linkedMapOf<String, MutableList<String>>()
        val clockIds = orderedClockRelations.mapIndexed { n, relation ->
            val id = "production_clock_${n}"
            val payload = JSONObject().put("relation_state", relation.state.name).put("supporting_evidence", relation.evidence.sorted().jsonArray())
                .put("measured_offset_nanos", relation.measuredOffsetNanos ?: JSONObject.NULL).put("measured_drift_ppm", relation.measuredDriftPpm ?: JSONObject.NULL)
                .put("gate2_mapping_applied", relation.mappingApplied).put("mapping_applied", false).put("numeric_mapping_admitted", false)
            updated = admit(directory, TypedEvidenceArtifact(id, EvidenceArtifactKind.CLOCK_RELATION, context.graph.sessionId, null, "production_raw_session", null, null,
                emptyList(), emptyList(), emptyList(), "second", null,
                relation.leftClockDomainId, relation.rightClockDomainId, null, null, "gate2_clock_relation_transport", "admitted_gate2_clock_evidence", listOf("production_clock:${relation.leftClockDomainId}:${relation.rightClockDomainId}"), EvidenceClass.PHYSICAL_MEASUREMENT, "IMPLEMENTED", payload.toString()), updated).first
            clockIdsByRelation.getOrPut(clockRelationKey(relation.leftClockDomainId, relation.rightClockDomainId)) { mutableListOf() } += id
            id
        }
        val associationId = index.video?.presentationClockDomainId?.let { videoClock -> index.camera?.clockDomainId?.let { cameraClock ->
            val supportingClockIds = clockIdsByRelation[clockRelationKey(cameraClock, videoClock)].orEmpty()
            if (supportingClockIds.isEmpty()) return@let null
            val id = "production_camera2_mp4_association"
            val candidates = index.cameraMp4Association.candidates.map { candidate -> JSONObject()
                .put("camera_start_ordinal", candidate.cameraStartOrdinal).put("video_start_ordinal", candidate.videoStartOrdinal)
                .put("matched_observation_count", candidate.matchedObservationCount).put("ordinal_offset", candidate.ordinalOffset).put("relative_score", candidate.relativeScore)
                .put("interval_residual_rms_us", candidate.intervalResidualRmsUs).put("interval_residual_median_abs_us", candidate.intervalResidualMedianAbsUs)
                .put("unmatched_camera_ordinals", candidate.unmatchedCameraOrdinals.sorted().jsonArray()).put("unmatched_video_ordinals", candidate.unmatchedVideoOrdinals.sorted().jsonArray())
                .put("supporting_evidence", candidate.evidence.sorted().jsonArray()) }
                .sortedBy { it.toString() }
            val payload = JSONObject().put("association_status", index.cameraMp4Association.status.name).put("identifiability", index.cameraMp4Association.identifiability.name)
                .put("score_semantics", index.cameraMp4Association.scoreSemantics).put("candidates", candidates.jsonArray()).put("unmatched_camera_ordinals", index.cameraMp4Association.unmatchedCameraOrdinals.sorted().jsonArray())
                .put("unmatched_video_ordinals", index.cameraMp4Association.unmatchedVideoOrdinals.sorted().jsonArray()).put("supporting_evidence", index.cameraMp4Association.evidence.sorted().jsonArray())
                .put("missing_evidence_requirements", index.cameraMp4Association.missingEvidenceRequirements.sorted().jsonArray())
                .put("admissible_candidate_count", index.cameraMp4Association.admissibleCandidateCount)
                .put("hypothesis_coverage_status", index.cameraMp4Association.hypothesisCoverageStatus.name)
                .put("resource_status", if (index.cameraMp4Association.hypothesisCoverageStatus.name == "INCOMPLETE_HYPOTHESIS_COVERAGE") "RESOURCE_LIMITED" else "COMPLETE")
            updated = admit(directory, TypedEvidenceArtifact(id, EvidenceArtifactKind.SYNCHRONIZATION_ASSOCIATION, context.graph.sessionId, requireNotNull(index.camera).staticMetadata.cameraId, "production_raw_session", null, null,
                emptyList(), emptyList(), emptyList(), null, null, cameraClock, videoClock, null, null, "gate2_camera2_mp4_association_transport", "admitted_gate2_association_evidence",
                listOf("production_association:$cameraClock:$videoClock"), EvidenceClass.PHYSICAL_MEASUREMENT, "IMPLEMENTED", payload.toString()), updated, supportingClockIds).first
            id
        } }
        val calibrationId = index.camera?.staticMetadata?.cameraId?.takeIf { it.isNotBlank() }?.let { cameraId ->
            val camera = requireNotNull(index.camera); val id = "production_camera_calibration"
            val payload = JSONObject().put("availability", "NOT_MEASURED").put("camera_configuration_id", "RAW_METADATA_UNRESOLVED")
                .put("intrinsics_knowledge", "UNKNOWN").put("distortion_knowledge", "UNKNOWN")
                .put("reported_metadata", sortedObject(camera.staticMetadata.reportedValues)).put("sensor_orientation_degrees", camera.staticMetadata.sensorOrientationDegrees ?: JSONObject.NULL)
                .put("exposure_duration_min_nanos", camera.exposureDurationMinNanos ?: JSONObject.NULL).put("exposure_duration_max_nanos", camera.exposureDurationMaxNanos ?: JSONObject.NULL)
                .put("rolling_shutter_skew_min_nanos", camera.rollingShutterSkewMinNanos ?: JSONObject.NULL).put("rolling_shutter_skew_max_nanos", camera.rollingShutterSkewMaxNanos ?: JSONObject.NULL)
            updated = admit(directory, TypedEvidenceArtifact(id, EvidenceArtifactKind.CAMERA_CALIBRATION, context.graph.sessionId, cameraId, "production_raw_session", null, null,
                emptyList(), emptyList(), emptyList(), null, "camera_sensor_pixel", null, null, null, null, "gate2_camera_metadata_transport", "admitted_camera2_metadata",
                listOf("production_calibration:$cameraId"), EvidenceClass.PHYSICAL_MEASUREMENT, "IMPLEMENTED", payload.toString()), updated).first
            id
        }
        return Bound(updated, clockIds, associationId, calibrationId)
    }

    private fun admit(directory: File, artifact: TypedEvidenceArtifact, context: ScientificLineageContext, additionalSources: List<String> = emptyList()): Pair<ScientificLineageContext, String> {
        // Source IDs must be existing production roots; do not trust an externally serialized artifact.
        val root = context.graph.nodes.firstOrNull { it.nodeId.startsWith("gate2_index:") }?.nodeId ?: error("PRODUCTION_GATE2_LINEAGE_MISSING")
        val normalized = artifact.copy(sourceIds = (listOf(root) + additionalSources).distinct().sorted())
        val file = File(directory, "${normalized.evidenceId}.json")
        file.writeText(TypedEvidenceCodec.encode(normalized))
        val admitted = TypedEvidenceAdmission.admit(file, context.graph.sessionId, LineageAdmissionPurpose.PHYSICAL_INFERENCE)
        return context.withEvidence(admitted) to normalized.evidenceId
    }

    private fun clockRelationKey(left: String, right: String): String = listOf(left, right).sorted().joinToString("\u0000")

    private fun clockScientificKey(relation: org.framechanics.app.gate2.contract.ClockRelationEvidence): String = JSONObject()
        .put("left", relation.leftClockDomainId).put("right", relation.rightClockDomainId).put("state", relation.state.name)
        .put("evidence", relation.evidence.sorted()).put("offset", relation.measuredOffsetNanos ?: JSONObject.NULL)
        .put("drift", relation.measuredDriftPpm ?: JSONObject.NULL).put("gate2_mapping_applied", relation.mappingApplied).toString()

    private fun sortedObject(values: Map<String, String>): JSONObject = JSONObject().also { target ->
        values.keys.sorted().forEach { key -> target.put(key, values.getValue(key)) }
    }

    private fun Collection<Any?>.jsonArray(): JSONArray = JSONArray().also { target -> forEach(target::put) }
}
