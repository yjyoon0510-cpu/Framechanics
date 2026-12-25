package org.framechanics.app.gate6.generalized

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate6.association.GeneralizedAudiovisualHandoffFactory
import org.framechanics.app.gate6.modal.AdmittedModalVibrationEvidence
import org.framechanics.app.gate6.modal.GENERALIZED_MODAL_VERSION
import org.framechanics.app.gate6.modal.GENERALIZED_STRUCTURAL_BOUNDARY_EVIDENCE_SCHEMA
import org.framechanics.app.gate6.modal.GENERALIZED_STRUCTURAL_GEOMETRY_EVIDENCE_SCHEMA
import org.framechanics.app.gate6.modal.GENERALIZED_VISUAL_VIBRATION_EVIDENCE_SCHEMA
import org.framechanics.app.gate6.modal.GeneralizedModalConfiguration
import org.framechanics.app.gate6.modal.GeneralizedModalEvidenceAdmission
import org.framechanics.app.gate6.modal.GeneralizedModalLineageExecutor
import org.framechanics.app.gate6.modal.GeneralizedModalVibrationInputAdmission
import org.framechanics.app.gate6.modal.LineageBoundGeneralizedModalProduct
import org.framechanics.app.gate6.modal.StructuralBoundaryKind
import org.framechanics.app.gate6.modal.StructuralGeometryScaleStatus
import org.framechanics.app.gate6.modal.StructuralResponseKind
import org.framechanics.app.gate6.modal.VisualMotionAlternative
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageNodeKind
import org.json.JSONArray
import org.json.JSONObject

internal data class ModalFixtureOptions(
    val frequencyScale: Double = 1.0,
    val frequencyOffsetHz: Double = 0.0,
    val motionAlternatives: List<VisualMotionAlternative> = listOf(VisualMotionAlternative.STRUCTURAL_DEFORMATION_CANDIDATE,
        VisualMotionAlternative.RIGID_ROTATION, VisualMotionAlternative.CAMERA_RESIDUAL, VisualMotionAlternative.TRACKING_ARTIFACT),
    val responseAlternatives: List<StructuralResponseKind> = listOf(StructuralResponseKind.LINEAR_MODAL_MODEL,
        StructuralResponseKind.FREE_RESPONSE, StructuralResponseKind.FORCED_RESPONSE),
    val shapeFamilies: List<String> = listOf("GENERIC_PARTIAL", "BEAM_LIKE"),
    val scaleStatus: StructuralGeometryScaleStatus = StructuralGeometryScaleStatus.RELATIVE_ONLY,
    val dimensionUnit: String = "relative_length",
    val metricAnchorNodeId: String? = null,
    val boundaryKinds: List<StructuralBoundaryKind> = listOf(StructuralBoundaryKind.FREE_FREE, StructuralBoundaryKind.UNKNOWN_BOUNDARY),
    val exposureSeconds: ClosedFloatingPointRange<Double> = 0.001..0.002,
    val aliasIntervals: List<ClosedFloatingPointRange<Double>> = emptyList(),
    val observedShapeSamples: Int = 3,
    val evidenceClass: EvidenceClass = EvidenceClass.SYNTHETIC_TEST,
    val sourceIds: List<String>? = null,
    val sessionOverride: String? = null,
    val bodyOverride: String? = null,
    val topologyOverride: String? = null,
    val cameraOverride: String? = null,
    val covariance: List<List<Double>> = listOf(listOf(.01, .002), listOf(.002, .02)),
    val dependencies: List<String> = listOf("dep_modal_camera", "dep_modal_tracking"),
    /** Validation-only prefix; omitted by ordinary fixture callers. */
    val stableEvidencePrefix: String? = null,
)

internal object GeneralizedModalSyntheticFixture {
    data class EvidenceFiles(val visual: File, val geometry: File, val boundary: File)

    fun admitted(options: ModalFixtureOptions = ModalFixtureOptions()): AdmittedModalVibrationEvidence {
        val association = GeneralizedAudiovisualSyntheticFixture.execute(AudiovisualFixtureOptions(
            stableEvidencePrefix = options.stableEvidencePrefix?.let { "${it}_av" },
        ))
        val modalBoundary = GeneralizedModalVibrationInputAdmission.admit(GeneralizedAudiovisualHandoffFactory.toModal(association))
        val files = evidenceFiles(modalBoundary.eventAcousticCandidateJson, association, options)
        return GeneralizedModalEvidenceAdmission.admit(modalBoundary, files.visual, files.geometry, files.boundary,
            LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
    }

    fun execute(options: ModalFixtureOptions = ModalFixtureOptions(), config: GeneralizedModalConfiguration = configuration()): LineageBoundGeneralizedModalProduct =
        GeneralizedModalLineageExecutor.execute(admitted(options), config)

    fun configuration(maximumCandidates: Int = 64) = GeneralizedModalConfiguration(maximumCandidates, 4096, 6, 4, 2..4)

    fun evidenceFiles(candidateJson: String, association: org.framechanics.app.gate6.association.LineageBoundAudiovisualAssociationProduct,
        options: ModalFixtureOptions): EvidenceFiles {
        val directory = Files.createTempDirectory("generalized-modal-evidence").toFile()
        val eventNode = association.context.graph.nodes.first { it.nodeKind == LineageNodeKind.GENERALIZED_EVENT_HYPOTHESIS }
        val eventPayload = JSONObject(eventNode.payloadJson)
        val body = options.bodyOverride ?: eventNode.bodyIds.firstOrNull()
            ?: association.context.graph.nodes.flatMap { it.bodyIds }.first()
        val topology = options.topologyOverride ?: eventPayload.getString("identity_topology_id")
        val camera = options.cameraOverride ?: eventPayload.getString("camera_hypothesis_id")
        val components = JSONObject(candidateJson).getJSONArray("acoustic_component_candidates")
        val component = components.getJSONObject(0)
        val acousticInterval = component.getJSONArray("frequency_interval_hz")
        val centre = component.getDouble("frequency_hz") * options.frequencyScale + options.frequencyOffsetHz
        val halfWidth = maxOf(0.25, (acousticInterval.getDouble(1) - acousticInterval.getDouble(0)) * .5)
        val defaultSources = options.sourceIds ?: listOf(eventNode.nodeId)
        val session = options.sessionOverride ?: association.context.graph.sessionId
        val samples = JSONArray()
        repeat(3) { index -> samples.put(JSONObject().put("feature_id", "feature_$index").put("image_x", index * 10.0).put("image_y", index * 4.0)
            .put("relative_displacement_real", if (index < options.observedShapeSamples) if (index == 1) -1.0 else 1.0 else 0.0)
            .put("relative_displacement_imaginary", if (index < options.observedShapeSamples) index * .1 else 0.0)
            .put("covariance", options.covariance).put("observed", index < options.observedShapeSamples)) }
        val observation = JSONObject().put("observation_id", "visual_mode_001").put("candidate_body_ids", listOf(body))
            .put("identity_topology_id", topology).put("camera_hypothesis_id", camera)
            .put("start_presentation_time_us", 0L).put("end_presentation_time_us", 1_000_000L)
            .put("frequency_min_hz", centre - halfWidth).put("frequency_max_hz", centre + halfWidth)
            .put("frequency_standard_deviation_hz", halfWidth / 2.0).put("sampling_rate_hz", 240.0)
            .put("exposure_min_seconds", options.exposureSeconds.start).put("exposure_max_seconds", options.exposureSeconds.endInclusive)
            .put("rolling_readout_min_seconds", 0.0).put("rolling_readout_max_seconds", 0.004)
            .put("amplitude_image_units", .2).put("phase_radians", .1).put("mode_shape_samples", samples)
            .put("motion_alternatives", options.motionAlternatives.map(Enum<*>::name))
            .put("response_alternatives", options.responseAlternatives.map(Enum<*>::name))
            .put("alias_frequency_intervals_hz", options.aliasIntervals.map { listOf(it.start, it.endInclusive) })
            .put("dependency_group_ids", options.dependencies).put("diagnostics", listOf("SYNTHETIC_CAMERA_CONDITIONED_FEATURE_EVIDENCE"))
        val visual = JSONObject().put("schema_name", GENERALIZED_VISUAL_VIBRATION_EVIDENCE_SCHEMA).put("schema_version", GENERALIZED_MODAL_VERSION)
            .put("evidence_id", options.stableEvidencePrefix?.let { "${it}_visual" } ?: "visual_vibration_${System.nanoTime()}").put("session_id", session)
            .put("source_association_node_id", association.resultNodeId).put("coordinate_frame_id", "analysis_image_px")
            .put("clock_domain_id", "gate2_mp4_pts_us").put("observations", JSONArray().put(observation))
            .put("source_evidence_node_ids", defaultSources).put("dependency_group_ids", options.dependencies)
            .put("evidence_class", options.evidenceClass.name).put("validation_status", "SYNTHETICALLY_VERIFIED")
        val dimension = JSONObject().put("quantity", "length").put("minimum", 1.0).put("maximum", 1.1)
            .put("unit", options.dimensionUnit).put("coordinate_frame_id", "body_relative_geometry")
            .put("metric_anchor_node_id", options.metricAnchorNodeId ?: JSONObject.NULL)
        val geometryHypothesis = JSONObject().put("hypothesis_id", "geometry_001").put("candidate_body_ids", listOf(body))
            .put("identity_topology_ids", listOf(topology)).put("shape_family_alternatives", options.shapeFamilies)
            .put("dimensions", JSONArray().put(dimension)).put("scale_status", options.scaleStatus.name).put("relative_score", 1.0)
            .put("dependency_group_ids", options.dependencies).put("assumptions", listOf("PARTIAL_GEOMETRY_ONLY"))
        val geometry = JSONObject().put("schema_name", GENERALIZED_STRUCTURAL_GEOMETRY_EVIDENCE_SCHEMA).put("schema_version", GENERALIZED_MODAL_VERSION)
            .put("evidence_id", options.stableEvidencePrefix?.let { "${it}_geometry" } ?: "geometry_${System.nanoTime()}").put("session_id", session).put("source_association_node_id", association.resultNodeId)
            .put("hypotheses", JSONArray().put(geometryHypothesis)).put("source_evidence_node_ids", defaultSources)
            .put("dependency_group_ids", options.dependencies).put("evidence_class", options.evidenceClass.name).put("validation_status", "SYNTHETICALLY_VERIFIED")
        val boundaries = JSONArray()
        // Fixture evidence is a set of boundary alternatives.  Canonicalize its encoding so
        // changing enumeration order does not change which physical alternative owns an ID.
        // Duplicates deliberately remain representable for dependent-evidence validation.
        options.boundaryKinds.sortedBy { it.name }.forEachIndexed { index, kind -> boundaries.put(JSONObject().put("hypothesis_id", "boundary_$index")
            .put("kind", kind.name).put("candidate_body_ids", listOf(body)).put("identity_topology_ids", listOf(topology))
            .put("support_candidate_ids", if (kind == StructuralBoundaryKind.FREE_FREE) emptyList<String>() else listOf("support_unknown"))
            .put("start_presentation_time_us", 0L).put("end_presentation_time_us", 1_000_000L).put("relative_score", 1.0)
            .put("directly_known", false).put("dependency_group_ids", options.dependencies).put("assumptions", listOf("LATENT_BOUNDARY_HYPOTHESIS"))) }
        val boundary = JSONObject().put("schema_name", GENERALIZED_STRUCTURAL_BOUNDARY_EVIDENCE_SCHEMA).put("schema_version", GENERALIZED_MODAL_VERSION)
            .put("evidence_id", options.stableEvidencePrefix?.let { "${it}_boundary" } ?: "boundary_${System.nanoTime()}").put("session_id", session).put("source_association_node_id", association.resultNodeId)
            .put("hypotheses", boundaries).put("source_evidence_node_ids", defaultSources).put("dependency_group_ids", options.dependencies)
            .put("evidence_class", options.evidenceClass.name).put("validation_status", "SYNTHETICALLY_VERIFIED")
        return EvidenceFiles(File(directory, "visual.json").also { it.writeText(visual.toString(2)) },
            File(directory, "geometry.json").also { it.writeText(geometry.toString(2)) },
            File(directory, "boundary.json").also { it.writeText(boundary.toString(2)) })
    }
}
