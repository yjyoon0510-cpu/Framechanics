package org.framechanics.app.gate6.generalized

import java.io.File
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.json.JSONArray
import org.json.JSONObject

internal object GeneralizedAcousticLineageExecutor {
    fun execute(input: AdmittedGeneralizedPcmInput, configuration: GeneralizedAcousticConfiguration): LineageBoundGeneralizedAcousticProduct {
        val pcm = input.pcm
        require(ScientificLineageDigests.sha256(File(pcm.pcmCanonicalPath).readBytes()) == pcm.pcmSha256) { "GENERALIZED_PCM_BYTES_CHANGED" }
        require(ScientificLineageDigests.sha256(File(pcm.evidenceCanonicalPath).readBytes()) == pcm.evidenceSha256) { "GENERALIZED_PCM_EVIDENCE_FILE_CHANGED" }
        val evidenceNode = input.lineageContext.graph.nodes.singleOrNull { it.nodeId == pcm.evidenceId && it.nodeKind == LineageNodeKind.GENERALIZED_PCM_EVIDENCE }
            ?: throw IllegalArgumentException("GENERALIZED_PCM_EVIDENCE_NODE_NOT_ADMITTED")
        require(JSONObject(evidenceNode.payloadJson).getString("pcm_sha256") == pcm.pcmSha256) { "GENERALIZED_PCM_LINEAGE_DIGEST_MISMATCH" }
        val product = GeneralizedLocalAcousticInference.infer(input, configuration)
        val derivedNodes = mutableListOf<org.framechanics.app.lineage.ScientificLineageNode>()
        val derivedEdges = mutableListOf<ScientificLineageEdge>()
        val preprocessingNodes = product.preprocessing.associate { record ->
            val payload = record.toJson().toString()
            val nodeId = ScientificLineageFactory.semanticId("acoustic_preprocessing", payload)
            val node = ScientificLineageFactory.node(
                nodeId, LineageNodeKind.ACOUSTIC_PREPROCESSING, LineageGate.GATE6, GENERALIZED_GATE6_ALGORITHM_ID,
                GENERALIZED_GATE6_ALGORITHM_VERSION, listOf(evidenceNode.nodeId), emptyList(), emptyList(), "digital_sample_code",
                "microphone_channel_${record.channelIndex}", pcm.clockDomainId, emptyList(), record.dependencyGroupIds,
                Gate3Identifiability.NOT_IDENTIFIABLE, listOf("PREPROCESSING_PRESERVES_UNCALIBRATED_AMPLITUDE_SEMANTICS"),
                product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload,
            )
            derivedNodes += node
            derivedEdges += ScientificLineageEdge(evidenceNode.nodeId, nodeId, LineageEdgeKind.DERIVED_FROM)
            record.preprocessingId to nodeId
        }
        val windowNodes = product.preprocessing.associate { record ->
            val payload = JSONObject().put("preprocessing_id", record.preprocessingId).put("channel_index", record.channelIndex)
                .put("start_frame_inclusive", record.startFrameInclusive).put("end_frame_exclusive", record.endFrameExclusive)
                .put("clock_domain_id", pcm.clockDomainId).put("no_visual_event_association", true).toString()
            val id = ScientificLineageFactory.semanticId("acoustic_window", payload)
            val source = requireNotNull(preprocessingNodes[record.preprocessingId])
            val node = ScientificLineageFactory.node(id, LineageNodeKind.ACOUSTIC_WINDOW_OBSERVATION, LineageGate.GATE6,
                GENERALIZED_GATE6_ALGORITHM_ID, GENERALIZED_GATE6_ALGORITHM_VERSION, listOf(source), emptyList(), emptyList(),
                "digital_sample_code", "microphone_channel_${record.channelIndex}", pcm.clockDomainId, emptyList(), record.dependencyGroupIds,
                Gate3Identifiability.NOT_IDENTIFIABLE, listOf("EXACT_SAMPLE_WINDOW", "NO_EVENT_BODY_CONTACT_SEMANTICS"), product.validationStatus,
                EvidenceClass.DERIVED_OBSERVATION, payload)
            derivedNodes += node
            derivedEdges += ScientificLineageEdge(source, id, LineageEdgeKind.DERIVED_FROM)
            record.preprocessingId to id
        }
        val transientNodes = product.transients.associate { transient ->
            val payload = transient.toJson().toString(); val id = ScientificLineageFactory.semanticId("acoustic_transient", payload)
            val sourceRecord = product.preprocessing.singleOrNull { record ->
                record.preprocessingId.startsWith(
                    "preprocess:transient_scan:c${transient.channelIndex}:n${transient.support.endFrameExclusive - transient.support.startFrameInclusive}:f${transient.support.startFrameInclusive}:"
                )
            } ?: throw IllegalArgumentException("ACOUSTIC_TRANSIENT_WINDOW_LINEAGE_MISSING")
            val source = requireNotNull(windowNodes[sourceRecord.preprocessingId])
            val node = ScientificLineageFactory.node(id, LineageNodeKind.ACOUSTIC_TRANSIENT_HYPOTHESIS, LineageGate.GATE6,
                GENERALIZED_GATE6_ALGORITHM_ID, GENERALIZED_GATE6_ALGORITHM_VERSION, listOf(source), emptyList(), emptyList(),
                "digital_sample_code_rms_proxy", "microphone_channel_${transient.channelIndex}", pcm.clockDomainId, emptyList(), transient.dependencyGroupIds,
                transient.identifiability.toGate3(), listOf("TRANSIENT_NOT_IMPACT", "ONSET_INTERVAL_NOT_EXACT_CONTACT_TIME"), product.validationStatus,
                EvidenceClass.DERIVED_OBSERVATION, payload)
            derivedNodes += node
            derivedEdges += ScientificLineageEdge(source, id, LineageEdgeKind.DERIVED_FROM)
            transient.transientId to id
        }
        val componentNodes = product.components.associate { component ->
            val payload = component.toJson().toString(); val id = ScientificLineageFactory.semanticId("acoustic_component", payload)
            val source = product.preprocessing.singleOrNull { record ->
                record.preprocessingId.startsWith("preprocess:acoustic_window:") &&
                    "acoustic_window:c${record.channelIndex}:n${record.specification.windowSizeFrames}:f${record.startFrameInclusive}:" in component.windowId
            }
                ?.let { windowNodes[it.preprocessingId] }
                ?: throw IllegalArgumentException("ACOUSTIC_COMPONENT_WINDOW_LINEAGE_MISSING")
            val node = ScientificLineageFactory.node(id, LineageNodeKind.ACOUSTIC_SPECTRAL_COMPONENT, LineageGate.GATE6,
                GENERALIZED_GATE6_ALGORITHM_ID, GENERALIZED_GATE6_ALGORITHM_VERSION, listOf(source), emptyList(), emptyList(), "hertz",
                "microphone_channel_${component.channelIndex}", pcm.clockDomainId, emptyList(), component.dependencyGroupIds,
                component.identifiability.toGate3(), listOf("SPECTRAL_COMPONENT_NOT_BODY_MODE", "SOURCE_UNRESOLVED"), product.validationStatus,
                EvidenceClass.DERIVED_OBSERVATION, payload)
            derivedNodes += node
            derivedEdges += ScientificLineageEdge(source, id, LineageEdgeKind.DERIVED_FROM)
            component.componentId to id
        }
        val fingerprintNodes = product.fingerprints.associate { fingerprint ->
            val payload = fingerprint.toJson().toString(); val id = ScientificLineageFactory.semanticId("acoustic_fingerprint", payload)
            val sources = fingerprint.componentIds.mapNotNull(componentNodes::get)
            val node = ScientificLineageFactory.node(id, LineageNodeKind.ACOUSTIC_MODAL_CANDIDATE_FINGERPRINT, LineageGate.GATE6,
                GENERALIZED_GATE6_ALGORITHM_ID, GENERALIZED_GATE6_ALGORITHM_VERSION, sources, emptyList(), emptyList(), "hertz",
                "microphone_channel_mixture", pcm.clockDomainId, emptyList(), fingerprint.dependencyGroupIds,
                fingerprint.bodyAssociationStatus.toGate3(), listOf("OBSERVED_CANDIDATE_NOT_BODY_MATERIAL_OR_MASS_FINGERPRINT"), product.validationStatus,
                EvidenceClass.DERIVED_OBSERVATION, payload)
            derivedNodes += node
            derivedEdges += sources.map { ScientificLineageEdge(it, id, LineageEdgeKind.DERIVED_FROM) }
            fingerprint.fingerprintId to id
        }
        val payload = product.toJson(configuration).toString()
        val resultId = ScientificLineageFactory.semanticId("generalized_acoustic", payload)
        val sources = (listOf(evidenceNode.nodeId) + transientNodes.values + componentNodes.values + fingerprintNodes.values).distinct()
        val root = ScientificLineageFactory.node(resultId, LineageNodeKind.GENERALIZED_ACOUSTIC_MIXTURE, LineageGate.GATE6,
            GENERALIZED_GATE6_ALGORITHM_ID, GENERALIZED_GATE6_ALGORITHM_VERSION, sources, emptyList(), emptyList(),
            "mixed_digital_sample_code_and_hertz", "microphone_channel_mixture", pcm.clockDomainId, emptyList(), product.dependencyGroupIds,
            product.identifiability.toGate3(), listOf("NO_VISUAL_EVENT_BODY_CONTACT_MATERIAL_OR_MASS_ASSOCIATION", "SOURCE_MIXTURE_RETAINED"),
            product.validationStatus, EvidenceClass.DERIVED_OBSERVATION, payload)
        derivedNodes += root
        derivedEdges += sources.map { ScientificLineageEdge(it, resultId, LineageEdgeKind.DERIVED_FROM) }
        val context = input.lineageContext.appendAll(derivedNodes, derivedEdges, listOf(
            org.framechanics.app.lineage.ScientificExecutionRecordFactory.create(resultId, product.performance.runtimeNanoseconds)))
        return LineageBoundGeneralizedAcousticProduct.verified(root.payloadJson, resultId, product, pcm, context)
    }
}

class GeneralizedAcousticToAudiovisualHandoff private constructor(
    val schemaName: String, val schemaVersion: String, val sourceAcousticNodeId: String, val sourceAcousticSha256: String,
    val transientEvidenceJson: String, val componentTemporalSupportJson: String, val audioClockDomainId: String,
    val diagnostics: List<String>, internal val lineageContext: ScientificLineageContext,
) {
    companion object { internal fun verified(node: String, digest: String, transients: String, components: String, clock: String, diagnostics: List<String>, context: ScientificLineageContext) =
        GeneralizedAcousticToAudiovisualHandoff(GENERALIZED_ACOUSTIC_TO_AV_SCHEMA, GENERALIZED_ACOUSTIC_HANDOFF_VERSION, node, digest, transients, components, clock, diagnostics, context) }
}

class GeneralizedAcousticToModalHandoff private constructor(
    val schemaName: String, val schemaVersion: String, val sourceAcousticNodeId: String, val sourceAcousticSha256: String,
    val modalCandidateEvidenceJson: String, val diagnostics: List<String>, internal val lineageContext: ScientificLineageContext,
) {
    companion object { internal fun verified(node: String, digest: String, payload: String, diagnostics: List<String>, context: ScientificLineageContext) =
        GeneralizedAcousticToModalHandoff(GENERALIZED_ACOUSTIC_TO_MODAL_SCHEMA, GENERALIZED_ACOUSTIC_HANDOFF_VERSION, node, digest, payload, diagnostics, context) }
}

object GeneralizedAcousticHandoffFactory {
    internal fun toAudiovisual(value: LineageBoundGeneralizedAcousticProduct): GeneralizedAcousticToAudiovisualHandoff {
        val root = exactRoot(value)
        val payload = JSONArray(value.product.transients.map { transient -> JSONObject().put("transient_id", transient.transientId)
            .put("channel_index", transient.channelIndex).put("support", transient.support.toJson()).put("onset_interval", transient.onsetInterval.toJson())
            .put("source_alternatives", transient.sourceAlternatives.map(Enum<*>::name)).put("identifiability", transient.identifiability.name)
            .put("dependency_group_ids", transient.dependencyGroupIds) })
        val components = JSONArray(value.product.components.map { component -> JSONObject().put("component_id", component.componentId)
            .put("channel_index", component.channelIndex).put("temporal_support", component.temporalSupport.toJson())
            .put("source_alternatives", component.sourceAlternatives.map(Enum<*>::name)).put("identifiability", component.identifiability.name)
            .put("dependency_group_ids", component.dependencyGroupIds) })
        return GeneralizedAcousticToAudiovisualHandoff.verified(root.nodeId, root.payloadSha256, payload.toString(), components.toString(), value.evidence.clockDomainId,
            listOf("NO_SELECTED_VISUAL_EVENT", "NO_NEAREST_EVENT_MATCHING", "PROPAGATION_DELAY_AND_CLOCK_MAPPING_REQUIRED", "SOURCE_ALTERNATIVES_RETAINED"), value.context)
    }

    internal fun toModal(value: LineageBoundGeneralizedAcousticProduct): GeneralizedAcousticToModalHandoff {
        val root = exactRoot(value)
        val payload = JSONObject().put("components", value.product.components.map { component -> JSONObject()
            .put("component_id", component.componentId).put("frequency_hz", component.frequencyHz)
            .put("frequency_interval_hz", listOf(component.frequencyIntervalHz.start, component.frequencyIntervalHz.endInclusive))
            .put("damping", component.damping.toJson()).put("source_alternatives", component.sourceAlternatives.map(Enum<*>::name))
            .put("dependency_group_ids", component.dependencyGroupIds).put("body_association", "ABSENT_UNRESOLVED") })
            .put("fingerprints", value.product.fingerprints.map(AcousticModalCandidateFingerprint::toJson))
        return GeneralizedAcousticToModalHandoff.verified(root.nodeId, root.payloadSha256, payload.toString(),
            listOf("NO_BODY_ASSOCIATION", "NO_MATERIAL_OR_MASS_INFERENCE", "SUPPORT_ROOM_DEVICE_ALTERNATIVES_RETAINED", "NO_GLOBAL_POOLING"), value.context)
    }

    private fun exactRoot(value: LineageBoundGeneralizedAcousticProduct) = value.context.graph.nodes.singleOrNull { it.nodeId == value.resultNodeId }
        ?.also { require(it.nodeKind == LineageNodeKind.GENERALIZED_ACOUSTIC_MIXTURE && it.payloadJson == value.productJson &&
            it.payloadSha256 == ScientificLineageDigests.sha256(value.productJson.toByteArray())) { "GENERALIZED_ACOUSTIC_RESULT_INTEGRITY_FAILURE" } }
        ?: throw IllegalArgumentException("GENERALIZED_ACOUSTIC_RESULT_NOT_ADMITTED")
}

private fun GeneralizedLocalAcousticProduct.toJson(config: GeneralizedAcousticConfiguration) = JSONObject()
    .put("schema_name", schemaName).put("schema_version", schemaVersion).put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion)
    .put("validation_status", validationStatus).put("source_mechanics_node_id", sourceMechanicsNodeId).put("source_mechanics_sha256", sourceMechanicsSha256)
    .put("pcm_evidence_id", pcmEvidenceId).put("pcm_artifact_id", pcmArtifactId).put("pcm_sha256", pcmSha256).put("status", status.name)
    .put("configuration", config.toJson()).put("preprocessing", preprocessing.map(AcousticPreprocessingRecord::toJson))
    .put("processing_diagnostics", processingDiagnostics.toJson()).put("transients", transients.map(AcousticTransientCandidate::toJson))
    .put("components", components.map(AcousticSpectralComponentCandidate::toJson)).put("component_count_alternatives", componentCountAlternatives.map(AcousticComponentCountAlternative::toJson))
    .put("fingerprints", fingerprints.map(AcousticModalCandidateFingerprint::toJson)).put("source_alternatives", sourceAlternatives.map(Enum<*>::name))
    .put("identifiability", identifiability.name).put("model_adequacy", modelAdequacy.name).put("performance", performance.toJson())
    .put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics).put("lineage_node_ids", lineageNodeIds)

private fun GeneralizedAcousticConfiguration.toJson() = JSONObject().put("window_sizes_frames", windowSizesFrames).put("overlap_fraction", overlapFraction)
    .put("maximum_windows_per_scale_per_channel", maximumWindowsPerScalePerChannel).put("maximum_components_per_window", maximumComponentsPerWindow)
    .put("maximum_total_components", maximumTotalComponents).put("maximum_transients", maximumTransients)
    .put("minimum_peak_to_median_power_ratio", minimumPeakToMedianPowerRatio).put("minimum_peak_fraction_of_window_power", minimumPeakFractionOfWindowPower)
    .put("clipping_fraction", clippingFraction).put("near_clipping_fraction", nearClippingFraction).put("transient_mad_multiplier", transientMadMultiplier)
    .put("transient_minimum_median_ratio", transientMinimumMedianRatio).put("minimum_damping_fit_r_squared", minimumDampingFitRSquared)
    .put("minimum_damping_segments", minimumDampingSegments).put("minimum_damping_observation_seconds", minimumDampingObservationSeconds)
    .put("maximum_q_relative_linear_uncertainty", maximumQRelativeLinearUncertainty)
    .put("sample_rate_relative_standard_uncertainty", sampleRateRelativeStandardUncertainty)
    .put("maximum_transient_scan_frames", maximumTransientScanFrames)

private fun AcousticPreprocessingRecord.toJson() = JSONObject().put("preprocessing_id", preprocessingId).put("channel_index", channelIndex)
    .put("start_frame_inclusive", startFrameInclusive).put("end_frame_exclusive", endFrameExclusive).put("specification", JSONObject()
        .put("window_size_frames", specification.windowSizeFrames).put("hop_size_frames", specification.hopSizeFrames).put("function", specification.function.name)
        .put("dc_removal", specification.dcRemoval).put("detrending", specification.detrending).put("zero_padding_factor", specification.zeroPaddingFactor))
    .put("transformations", transformations).put("preserves_digital_amplitude_semantics", preservesDigitalAmplitudeSemantics)
    .put("dependency_group_ids", dependencyGroupIds)
private fun AcousticProcessingDiagnostics.toJson() = JSONObject().put("clipped_sample_count", clippedSampleCount).put("near_clipped_sample_count", nearClippedSampleCount)
    .put("silent_window_count", silentWindowCount).put("possible_gain_change_window_count", possibleGainChangeWindowCount)
    .put("missing_timestamp_coverage", missingTimestampCoverage).put("diagnostics", diagnostics)
    .put("transient_scan_coverage_complete", transientScanCoverageComplete).put("transient_scanned_frame_count", transientScannedFrameCount)
private fun AcousticTimeInterval.toJson() = JSONObject().put("start_frame_inclusive", startFrameInclusive).put("end_frame_exclusive", endFrameExclusive)
    .put("start_time_nanoseconds", startTimeNanoseconds ?: JSONObject.NULL).put("end_time_nanoseconds", endTimeNanoseconds ?: JSONObject.NULL)
    .put("clock_domain_id", clockDomainId).put("standard_uncertainty_nanoseconds", standardUncertaintyNanoseconds ?: JSONObject.NULL)
private fun AcousticTransientCandidate.toJson() = JSONObject().put("transient_id", transientId).put("channel_index", channelIndex).put("support", support.toJson())
    .put("onset_interval", onsetInterval.toJson()).put("duration_frames_interval", listOf(durationFramesInterval.first, durationFramesInterval.last))
    .put("rms_sample_code", rmsSampleCode).put("amplitude_semantics", amplitudeSemantics.name).put("broadband_evidence", broadbandEvidence)
    .put("source_alternatives", sourceAlternatives.map(Enum<*>::name)).put("identifiability", identifiability.name)
    .put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)
private fun AcousticDampingCandidate.toJson() = JSONObject().put("decay_rate_per_second", decayRatePerSecond ?: JSONObject.NULL)
    .put("decay_rate_standard_deviation", decayRateStandardDeviation ?: JSONObject.NULL).put("quality_factor", qualityFactor ?: JSONObject.NULL)
    .put("quality_factor_standard_deviation", qualityFactorStandardDeviation ?: JSONObject.NULL)
    .put("quality_factor_uncertainty_method", qualityFactorUncertaintyMethod?.name ?: JSONObject.NULL).put("identifiability", identifiability.name)
    .put("model_adequacy", modelAdequacy.name).put("diagnostics", diagnostics)
private fun AcousticSpectralComponentCandidate.toJson() = JSONObject().put("component_id", componentId).put("window_id", windowId).put("channel_index", channelIndex)
    .put("temporal_support", temporalSupport.toJson()).put("frequency_hz", frequencyHz)
    .put("frequency_interval_hz", listOf(frequencyIntervalHz.start, frequencyIntervalHz.endInclusive)).put("frequency_standard_deviation_hz", frequencyStandardDeviationHz)
    .put("fft_bin_width_hz", fftBinWidthHz).put("interpolated_bin_offset", interpolatedBinOffset).put("linewidth_hz", linewidthHz ?: JSONObject.NULL)
    .put("amplitude_proxy_sample_code", amplitudeProxySampleCode).put("amplitude_semantics", amplitudeSemantics.name).put("phase_radians", phaseRadians ?: JSONObject.NULL)
    .put("damping", damping.toJson()).put("source_alternatives", sourceAlternatives.map(Enum<*>::name)).put("stationarity", stationarity.name)
    .put("identifiability", identifiability.name).put("model_adequacy", modelAdequacy.name).put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)
private fun AcousticComponentCountAlternative.toJson() = JSONObject().put("alternative_id", alternativeId).put("window_id", windowId)
    .put("component_count_interval", listOf(componentCount.first, componentCount.last)).put("status", status.name).put("relative_score", relativeScore)
    .put("weight_semantics", weightSemantics).put("diagnostics", diagnostics)
private fun AcousticModalCandidateFingerprint.toJson() = JSONObject().put("fingerprint_id", fingerprintId).put("component_ids", componentIds)
    .put("supporting_window_ids", supportingWindowIds).put("frequency_interval_hz", listOf(frequencyIntervalHz.start, frequencyIntervalHz.endInclusive))
    .put("frequency_estimate_hz", frequencyEstimateHz).put("damping_interval_per_second", dampingIntervalPerSecond?.let { listOf(it.start, it.endInclusive) } ?: JSONObject.NULL)
    .put("repeated_excitation_consistency", repeatedExcitationConsistency).put("source_alternatives", sourceAlternatives.map(Enum<*>::name))
    .put("body_association_status", bodyAssociationStatus.name).put("dependency_group_ids", dependencyGroupIds).put("diagnostics", diagnostics)
private fun GeneralizedAcousticPerformance.toJson() = JSONObject().put("pcm_frames_visited", pcmFramesVisited).put("analyzed_window_count", analyzedWindowCount)
    .put("generated_component_count", generatedComponentCount).put("retained_component_count", retainedComponentCount)
    .put("generated_transient_count", generatedTransientCount).put("retained_transient_count", retainedTransientCount)
    .put("estimated_peak_working_bytes", estimatedPeakWorkingBytes).put("transient_scan_window_count", transientScanWindowCount)
    .put("transient_scan_coverage_complete", transientScanCoverageComplete)

private fun org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.toGate3() = when (this) {
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.DIRECTLY_OBSERVED -> Gate3Identifiability.IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.IDENTIFIABLE -> Gate3Identifiability.IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.MODEL_DEPENDENT -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.AUXILIARY_INFERENCE -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    org.framechanics.app.identifiability.ScientificIdentifiabilityStatus.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA
}
