package org.framechanics.app.gate6.generalized

import java.io.File
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate6.mechanics.GeneralizedAcousticEventInput
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.framechanics.app.lineage.ScientificLineageValidator
import org.json.JSONObject

internal object GeneralizedPcmEvidenceAdmission {
    fun admit(
        boundary: GeneralizedAcousticEventInput,
        evidenceFile: File,
        purpose: LineageAdmissionPurpose,
    ): AdmittedGeneralizedPcmInput {
        require(evidenceFile.isFile) { "GENERALIZED_PCM_EVIDENCE_FILE_MISSING" }
        val evidenceBytes = evidenceFile.readBytes()
        val root = JSONObject(evidenceBytes.toString(Charsets.UTF_8))
        require(root.getString("schema_name") == GENERALIZED_PCM_EVIDENCE_SCHEMA && root.getString("schema_version") == GENERALIZED_PCM_EVIDENCE_VERSION) {
            "UNSUPPORTED_GENERALIZED_PCM_EVIDENCE"
        }
        require(root.getString("source_mechanics_node_id") == boundary.sourceMechanicsNodeId) { "PCM_MECHANICS_BOUNDARY_MISMATCH" }
        require(root.getString("session_id") == boundary.lineageContext.graph.sessionId) { "PCM_SESSION_MISMATCH" }
        val pcmFile = File(root.getString("pcm_canonical_path"))
        require(pcmFile.isFile) { "PCM_ARTIFACT_FILE_MISSING" }
        val actualPcmSha = ScientificLineageDigests.sha256(pcmFile.readBytes())
        require(actualPcmSha == root.getString("pcm_sha256")) { "PCM_ARTIFACT_DIGEST_MISMATCH" }
        val encoding = PcmEncoding.valueOf(root.getString("encoding"))
        val sampleRate = root.getInt("sample_rate_hz")
        val channels = root.getInt("channel_count")
        val frameCount = root.getLong("frame_count")
        require(sampleRate > 0 && channels in 1..8 && frameCount >= 0L) { "PCM_FORMAT_OR_EXTENT_INVALID" }
        require(pcmFile.length() == frameCount * channels * encoding.bytesPerSample) { "PCM_BYTE_EXTENT_MISMATCH" }
        val timestamps = root.getJSONArray("timestamps").let { values -> (0 until values.length()).map { index -> values.getJSONObject(index).let {
            AudioFrameTimestampEvidence(it.getLong("audio_frame_position"), it.getLong("capture_time_nanoseconds"), it.getLong("standard_uncertainty_nanoseconds"))
        } } }
        require(timestamps.zipWithNext().all { (a, b) -> b.audioFramePosition > a.audioFramePosition && b.captureTimeNanoseconds > a.captureTimeNanoseconds } &&
            timestamps.all { it.audioFramePosition in 0..frameCount && it.standardUncertaintyNanoseconds >= 0 }) { "PCM_TIMESTAMP_EVIDENCE_INVALID" }
        val processingJson = root.getJSONObject("processing")
        val processing = AudioProcessingEvidence(
            processingJson.getString("audio_source_mode"), processingJson.optString("device_id").takeIf(String::isNotBlank),
            processingJson.getString("automatic_gain_control_state"), processingJson.getString("noise_suppressor_state"),
            processingJson.getString("acoustic_echo_canceler_state"), processingJson.getJSONArray("other_effects").strings(),
        )
        require(listOf(processing.audioSourceMode, processing.automaticGainControlState, processing.noiseSuppressorState,
            processing.acousticEchoCancelerState).none(String::isBlank)) { "PCM_PROCESSING_PROVENANCE_INCOMPLETE" }
        val sourceIds = root.getJSONArray("source_evidence_node_ids").strings()
        val dependencies = root.getJSONArray("dependency_group_ids").strings()
        require(dependencies.isNotEmpty() && dependencies.none(String::isBlank) && dependencies.distinct().size == dependencies.size) { "PCM_DEPENDENCIES_INVALID" }
        val evidenceClass = GeneralizedPcmEvidenceClass.valueOf(root.getString("evidence_class"))
        if (purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE) {
            require(evidenceClass == GeneralizedPcmEvidenceClass.PHYSICAL_MEASUREMENT) { "SYNTHETIC_PCM_NOT_PHYSICAL" }
            require(sourceIds.isNotEmpty()) { "CALLER_CREATED_PCM_NOT_PHYSICAL" }
            val sources = sourceIds.map { id -> boundary.lineageContext.graph.nodes.singleOrNull { it.nodeId == id }
                ?: throw IllegalArgumentException("PCM_PHYSICAL_SOURCE_NOT_ADMITTED") }
            require(sources.all { it.evidenceClass == EvidenceClass.PHYSICAL_MEASUREMENT }) { "PCM_PHYSICAL_SOURCE_CLASS_INVALID" }
            require(sources.any { it.nodeKind == LineageNodeKind.PCM_OBSERVATION } &&
                sources.any { it.nodeKind == LineageNodeKind.INDEXED_OBSERVATION } &&
                sources.any { it.nodeKind == LineageNodeKind.CLOCK_RELATION }) {
                "PCM_PHYSICAL_ARTIFACT_TIMING_CLOCK_LINEAGE_INCOMPLETE"
            }
            val pcmNodes = sources.filter { it.nodeKind == LineageNodeKind.PCM_OBSERVATION }
            require(pcmNodes.any { node -> runCatching { JSONObject(node.payloadJson).let { payload ->
                payload.optString("samples_sha256") == actualPcmSha && payload.optInt("sample_rate_hz", -1) == sampleRate &&
                    payload.optInt("channel_count", -1) == channels
            } }.getOrDefault(false) }) {
                "PCM_PHYSICAL_SOURCE_DIGEST_SCOPE_MISMATCH"
            }
        }
        val evidence = GeneralizedPcmEvidence(
            root.getString("evidence_id"), root.getString("session_id"), root.getString("source_mechanics_node_id"),
            root.getString("pcm_artifact_id"), actualPcmSha, sampleRate, channels, encoding, frameCount,
            root.getString("clock_domain_id"), timestamps, processing, root.getInt("digital_minimum_code"), root.getInt("digital_maximum_code"),
            sourceIds, dependencies, root.getJSONArray("assumptions").strings(), evidenceClass, root.getString("validation_status"),
            pcmFile.canonicalPath, evidenceFile.canonicalPath, ScientificLineageDigests.sha256(evidenceBytes),
        )
        require(evidence.evidenceId.isNotBlank() && evidence.pcmArtifactId.isNotBlank() && evidence.clockDomainId.isNotBlank()) { "PCM_SCOPE_MISSING" }
        require(evidence.digitalMinimumCode == Short.MIN_VALUE.toInt() && evidence.digitalMaximumCode == Short.MAX_VALUE.toInt()) {
            "PCM_DIGITAL_CODE_RANGE_MISMATCH"
        }
        val sourceRoot = boundary.lineageContext.graph.nodes.singleOrNull { it.nodeId == boundary.sourceMechanicsNodeId }
            ?: throw IllegalArgumentException("PCM_MECHANICS_SOURCE_NOT_ADMITTED")
        require(sourceRoot.payloadSha256 == boundary.sourceMechanicsSha256) { "PCM_MECHANICS_SOURCE_DIGEST_MISMATCH" }
        val payload = JSONObject(root.toString()).put("evidence_sha256", evidence.evidenceSha256).toString()
        val node = ScientificLineageFactory.node(
            evidence.evidenceId, LineageNodeKind.GENERALIZED_PCM_EVIDENCE, LineageGate.GATE6,
            "org.framechanics.gate6.generalized_pcm_admission", "1.0.0", listOf(sourceRoot.nodeId) + sourceIds,
            emptyList(), emptyList(), "digital_sample_code", "microphone_channel", evidence.clockDomainId,
            sourceIds.filter { id -> boundary.lineageContext.graph.nodes.any { it.nodeId == id && it.nodeKind == LineageNodeKind.CLOCK_RELATION } },
            evidence.dependencyGroupIds, Gate3Identifiability.NOT_IDENTIFIABLE,
            evidence.assumptions + listOf("PCM_AMPLITUDE_NOT_PRESSURE", "NO_VISUAL_EVENT_OR_BODY_ASSOCIATION"),
            evidence.validationStatus, evidence.evidenceClass.toLineageClass(), payload,
        )
        val context = boundary.lineageContext.append(node, listOf(ScientificLineageEdge(sourceRoot.nodeId, node.nodeId, LineageEdgeKind.DERIVED_FROM)) +
            sourceIds.map { ScientificLineageEdge(it, node.nodeId, LineageEdgeKind.SUPPORTED_BY) })
        ScientificLineageValidator.requireValid(context.graph)
        return AdmittedGeneralizedPcmInput.verified(
            boundary.sourceMechanicsNodeId, boundary.sourceMechanicsSha256, boundary.eventTimingHypothesesJson, evidence,
            boundary.diagnostics + listOf("PCM_EVIDENCE_ADMITTED_WITHOUT_EVENT_ASSOCIATION", "DIGITAL_AMPLITUDE_SEMANTICS_PRESERVED"), context,
        )
    }
}

private fun org.json.JSONArray.strings() = (0 until length()).map(::getString)
