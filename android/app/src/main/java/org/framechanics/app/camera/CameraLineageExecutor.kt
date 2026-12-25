package org.framechanics.app.camera

import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.framechanics.app.lineage.ScientificLineageValidator
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.uncertainty.HypothesisResolutionStatus
import org.framechanics.app.uncertainty.UncertaintyScope
import org.json.JSONArray
import org.json.JSONObject

const val CAMERA_STATE_HYPOTHESIS_SCHEMA = "org.framechanics.camera_state_hypothesis_product"
const val CAMERA_STATE_HYPOTHESIS_VERSION = "1.0.0"
const val CAMERA_INVERSE_PRODUCT_SCHEMA = "org.framechanics.camera_inverse_hypothesis_product"
const val CAMERA_INVERSE_PRODUCT_VERSION = "2.0.0"

data class CameraLineageRequest(
    val motionFieldEvidenceId: String,
    val cameraCalibrationEvidenceId: String,
    val clockRelationEvidenceId: String,
    val adequacyRequirement: CameraModelAdequacyRequirement,
    val purpose: LineageAdmissionPurpose,
)

data class CameraInverseLineageRequest(
    val motionFieldEvidenceId: String,
    val cameraCalibrationEvidenceId: String,
    val clockRelationEvidenceId: String,
    val configuration: CameraInverseConfiguration = CameraInverseConfiguration(),
    val purpose: LineageAdmissionPurpose,
)

class LineageBoundCameraProduct private constructor(
    val productJson: String,
    val resultNodeId: String,
    val context: ScientificLineageContext,
    val identifiability: Gate3Identifiability,
    val diagnostics: List<String>,
) {
    companion object {
        internal fun verified(json: String, nodeId: String, context: ScientificLineageContext, identifiability: Gate3Identifiability, diagnostics: List<String>) =
            LineageBoundCameraProduct(json, nodeId, context, identifiability, diagnostics)
    }
}

/** Initial camera-hypothesis execution from exact admitted image-motion evidence. */
object CameraLineageExecutor {
    fun execute(context: ScientificLineageContext, request: CameraLineageRequest): LineageBoundCameraProduct {
        val motion = context.admittedEvidence[request.motionFieldEvidenceId]
            ?: return refusal(context, "CAMERA_MOTION_FIELD_NOT_ADMITTED")
        val calibration = context.admittedEvidence[request.cameraCalibrationEvidenceId]
            ?: return refusal(context, "CAMERA_CALIBRATION_NOT_ADMITTED")
        val clock = context.admittedEvidence[request.clockRelationEvidenceId]
            ?: return refusal(context, "CAMERA_CLOCK_RELATION_NOT_ADMITTED")
        if (motion.artifact.kind != EvidenceArtifactKind.CAMERA_MOTION_FIELD || calibration.artifact.kind != EvidenceArtifactKind.CAMERA_CALIBRATION || clock.artifact.kind != EvidenceArtifactKind.CLOCK_RELATION) return refusal(context, "CAMERA_TYPED_EVIDENCE_KIND_MISMATCH")
        val evidence = listOf(motion, calibration, clock)
        if (request.purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE && evidence.any { it.artifact.evidenceClass != EvidenceClass.PHYSICAL_MEASUREMENT }) return refusal(context, "SYNTHETIC_OR_DERIVED_CAMERA_EVIDENCE_NOT_PHYSICAL")
        if (motion.artifact.cameraId != calibration.artifact.cameraId) return refusal(context, "CAMERA_MODULE_CALIBRATION_SCOPE_MISMATCH")
        val motionPayload = JSONObject(motion.artifact.payloadJson)
        val calibrationPayload = JSONObject(calibration.artifact.payloadJson)
        if (motionPayload.getString("camera_configuration_id") != calibrationPayload.getString("camera_configuration_id")) return refusal(context, "CAMERA_CONFIGURATION_CALIBRATION_SCOPE_MISMATCH")
        if (motion.artifact.sourceClockDomainId != clock.artifact.sourceClockDomainId) return refusal(context, "CAMERA_CLOCK_SCOPE_MISMATCH")
        val rows = motionPayload.getJSONArray("observations")
        val observations = (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            MotionFieldObservation(
                row.getString("observation_id"), Vector2(row.getDouble("dx_px"), row.getDouble("dy_px")), row.getDouble("standard_deviation_px"),
                if (row.has("relative_inverse_depth") && !row.isNull("relative_inverse_depth")) row.getDouble("relative_inverse_depth") else null,
                row.getBoolean("selected_as_background_under_hypothesis"), row.getJSONArray("dependency_group_ids").strings(), row.getJSONArray("lineage_node_ids").strings(),
            )
        }
        val analysis = CameraSceneMotionDiagnostic.evaluate(observations, request.adequacyRequirement)
        val identifiability = when (analysis.status) {
            SceneMotionDiagnosticStatus.DEPTH_DEPENDENT_PARALLAX_SUPPORTED -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
            SceneMotionDiagnosticStatus.STATIC_OR_TRANSLATION_IMAGE_MODEL_ADEQUATE,
            SceneMotionDiagnosticStatus.PLANAR_MODEL_CONDITIONAL,
            SceneMotionDiagnosticStatus.COMPETING_CAMERA_EXPLANATIONS_NOT_IDENTIFIABLE,
            SceneMotionDiagnosticStatus.MODEL_INADEQUATE -> Gate3Identifiability.NOT_IDENTIFIABLE
            SceneMotionDiagnosticStatus.INSUFFICIENT_GLOBAL_SCENE_SUPPORT,
            SceneMotionDiagnosticStatus.INVALID_INPUT -> Gate3Identifiability.INSUFFICIENT_DATA
        }
        val product = JSONObject()
            .put("schema_name", CAMERA_STATE_HYPOTHESIS_SCHEMA).put("schema_version", CAMERA_STATE_HYPOTHESIS_VERSION)
            .put("session_id", context.graph.sessionId).put("camera_module_id", motion.artifact.cameraId)
            .put("camera_configuration_id", motionPayload.getString("camera_configuration_id"))
            .put("source_gate1_node_ids", context.graph.nodes.filter { it.producingGate == LineageGate.GATE1 }.map { it.nodeId })
            .put("source_gate2_node_ids", context.graph.nodes.filter { it.producingGate == LineageGate.GATE2 }.map { it.nodeId })
            .put("motion_observation_node_id", motion.artifact.evidenceId).put("calibration_node_id", calibration.artifact.evidenceId).put("clock_relation_node_id", clock.artifact.evidenceId)
            .put("presentation_times_us", motionPayload.getJSONArray("presentation_times_us"))
            .put("camera_hypotheses", analysis.candidateModels.map { model -> JSONObject().put("hypothesis_id", "camera_model:${model.name}").put("model_kind", model.name).put("weight_semantics", "UNWEIGHTED_SET").put("continuous_state_status", "NOT_INFERRED_BY_VERSION_1_MOTION_DIAGNOSTIC") })
            .put("model_quality", analysis.status.name).put("constant_flow_normalized_rms", analysis.constantFlowNormalizedRms ?: JSONObject.NULL)
            .put("parallax_flow_normalized_rms", analysis.parallaxFlowNormalizedRms ?: JSONObject.NULL).put("relative_inverse_depth_span", analysis.relativeInverseDepthSpan ?: JSONObject.NULL)
            .put("depth_scale_gauges", listOf("METRIC_TRANSLATION_REQUIRES_INDEPENDENT_SCALE_DEPTH_ANCHOR"))
            .put("rolling_shutter_exposure_state", motionPayload.optJSONObject("rolling_shutter_exposure_state") ?: JSONObject().put("status", "INSUFFICIENT_DATA"))
            .put("intrinsics_distortion_state", calibrationPayload)
            .put("identifiability", identifiability.name).put("diagnostics", analysis.diagnostics)
            .put("dependency_group_ids", evidence.flatMap { it.artifact.dependencyGroupIds }.distinct())
            .put("algorithm_id", "org.framechanics.camera.motion_field_hypothesis_diagnostic").put("algorithm_version", "1.0.0")
        return bind(context, product, evidence.map { it.artifact.evidenceId }, evidence.flatMap { it.artifact.dependencyGroupIds }.distinct(), listOf(calibration.artifact.evidenceId, clock.artifact.evidenceId), identifiability, analysis.diagnostics)
    }

    /**
     * Version-2 accepted inverse path. The problem is constructed only here from exact admitted
     * evidence; callers cannot attach a pose or a precomputed inverse result.
     */
    fun executeInverse(context: ScientificLineageContext, request: CameraInverseLineageRequest): LineageBoundCameraProduct {
        val motion = context.admittedEvidence[request.motionFieldEvidenceId]
            ?: return refusal(context, "CAMERA_MOTION_FIELD_NOT_ADMITTED")
        val calibration = context.admittedEvidence[request.cameraCalibrationEvidenceId]
            ?: return refusal(context, "CAMERA_CALIBRATION_NOT_ADMITTED")
        val clock = context.admittedEvidence[request.clockRelationEvidenceId]
            ?: return refusal(context, "CAMERA_CLOCK_RELATION_NOT_ADMITTED")
        val evidence = listOf(motion, calibration, clock)
        if (evidence.any { ScientificLineageDigests.sha256(it.artifactFile.readBytes()) != it.artifactSha256 }) return refusal(context, "ADMITTED_CAMERA_EVIDENCE_BYTES_CHANGED_AFTER_ADMISSION")
        if (motion.artifact.kind != EvidenceArtifactKind.CAMERA_MOTION_FIELD || calibration.artifact.kind != EvidenceArtifactKind.CAMERA_CALIBRATION || clock.artifact.kind != EvidenceArtifactKind.CLOCK_RELATION) return refusal(context, "CAMERA_TYPED_EVIDENCE_KIND_MISMATCH")
        if (request.purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE && evidence.any { it.artifact.evidenceClass != EvidenceClass.PHYSICAL_MEASUREMENT }) return refusal(context, "SYNTHETIC_OR_DERIVED_CAMERA_EVIDENCE_NOT_PHYSICAL")
        if (motion.artifact.cameraId != calibration.artifact.cameraId) return refusal(context, "CAMERA_MODULE_CALIBRATION_SCOPE_MISMATCH")
        if (motion.artifact.sourceClockDomainId != clock.artifact.sourceClockDomainId) return refusal(context, "CAMERA_CLOCK_SCOPE_MISMATCH")
        val parsed = runCatching {
            val motionPayload = JSONObject(motion.artifact.payloadJson)
            val calibrationPayload = JSONObject(calibration.artifact.payloadJson)
            require(motionPayload.optInt("inverse_payload_version", 1) >= 2) { "CAMERA_INVERSE_REQUIRES_VERSION_2_MOTION_EVIDENCE" }
            require(motionPayload.getString("camera_configuration_id") == calibrationPayload.getString("camera_configuration_id")) { "CAMERA_CONFIGURATION_CALIBRATION_SCOPE_MISMATCH" }
            val declaredPts = motionPayload.getJSONArray("presentation_times_us").longs().toSet()
            val rows = motionPayload.getJSONArray("observations")
            val observations = (0 until rows.length()).map { index ->
                val row = rows.getJSONObject(index)
                val rowLineage = row.getJSONArray("lineage_node_ids").strings()
                require(rowLineage.all { nodeId -> context.graph.nodes.any { it.nodeId == nodeId } }) { "CAMERA_OBSERVATION_LINEAGE_NODE_NOT_ADMITTED" }
                val fromPts = row.getLong("from_presentation_time_us"); val toPts = row.getLong("to_presentation_time_us")
                require(fromPts in declaredPts && toPts in declaredPts) { "CAMERA_OBSERVATION_PTS_ANCESTRY_MISMATCH" }
                CameraInverseObservation(
                    row.getString("observation_id"), row.getString("track_fragment_id"),
                    Vector2(row.getDouble("from_x_px"), row.getDouble("from_y_px")), Vector2(row.getDouble("to_x_px"), row.getDouble("to_y_px")),
                    fromPts, toPts, row.getDouble("from_sensor_row"), row.getDouble("to_sensor_row"),
                    row.nullableDouble("relative_inverse_depth"), row.optBoolean("inverse_depth_is_metric", false),
                    row.getBoolean("selected_as_background_under_hypothesis"), row.getJSONArray("dependency_group_ids").strings(), rowLineage,
                    row.nullableDouble("blur_extent_px"), row.optBoolean("appearance_correspondence_ambiguous", false),
                )
            }
            val joint = motionPayload.getJSONObject("joint_localization_covariance")
            val covariance = joint.getJSONArray("matrix").matrices()
            val intrinsicsJson = calibrationPayload.getJSONObject("intrinsics")
            val distortionJson = calibrationPayload.optJSONArray("distortion")
            val intrinsicsKnowledge = CalibrationKnowledge.valueOf(calibrationPayload.optString("intrinsics_knowledge", if (intrinsicsJson.has("fx_px")) "CALIBRATED" else "UNKNOWN"))
            val distortionKnowledge = CalibrationKnowledge.valueOf(calibrationPayload.optString("distortion_knowledge", if (distortionJson != null) "CALIBRATED" else "UNKNOWN"))
            val intrinsics = CameraIntrinsicsHypothesis(
                requireNotNull(motion.artifact.cameraId), motionPayload.getString("camera_configuration_id"),
                calibrationPayload.getInt("image_width_px"), calibrationPayload.getInt("image_height_px"),
                intrinsicsJson.nullableDouble("fx_px"), intrinsicsJson.nullableDouble("fy_px"), intrinsicsJson.nullableDouble("cx_px"), intrinsicsJson.nullableDouble("cy_px"),
                distortionJson?.let { values -> LensDistortion(values.getDouble(0), values.getDouble(1), values.getDouble(2), values.getDouble(3), if (values.length() > 4) values.getDouble(4) else 0.0) },
                intrinsicsKnowledge, distortionKnowledge, listOf(calibration.artifact.evidenceId),
            )
            val timingJson = motionPayload.getJSONObject("rolling_shutter_exposure_state")
            val timing = CameraInverseTiming(
                timingJson.nullableLong("rolling_shutter_skew_us"), timingJson.nullableInt("active_array_height_rows"), timingJson.nullableLong("exposure_duration_us"),
                CalibrationKnowledge.valueOf(timingJson.getString("readout_knowledge")), CalibrationKnowledge.valueOf(timingJson.getString("exposure_knowledge")),
                listOf(clock.artifact.evidenceId),
            )
            val stabilization = StabilizationKnowledge.valueOf(motionPayload.optString("stabilization_knowledge", "UNKNOWN_VENDOR_TRANSFORM"))
            val dependencies = evidence.flatMap { it.artifact.dependencyGroupIds }.distinct()
            val provenance = (evidence.map { it.artifact.evidenceId } + observations.flatMap { it.lineageNodeIds }).distinct()
            CameraInverseProblem(
                "${context.graph.sessionId}:${motion.artifact.evidenceId}", observations, covariance, intrinsics, timing, stabilization,
                UncertaintyScope(motion.artifact.sceneOrExperimentScopeId, emptyList(), emptyList(), requireNotNull(motion.artifact.coordinateFrameId), requireNotNull(motion.artifact.sourceClockDomainId)),
                joint.getJSONArray("dependency_group_ids").strings(), provenance,
            ) to dependencies
        }.getOrElse { error -> return refusal(context, error.message ?: "CAMERA_INVERSE_EVIDENCE_PARSE_FAILED") }
        val (problem, allDependencies) = parsed
        val inverse = CameraInverseInference.infer(problem, request.configuration)
        val identifiability = when (inverse.status) {
            CameraInverseStatus.INFERRED_CONDITIONALLY, CameraInverseStatus.MULTIPLE_HYPOTHESES -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
            CameraInverseStatus.NOT_IDENTIFIABLE, CameraInverseStatus.MODEL_INADEQUATE -> Gate3Identifiability.NOT_IDENTIFIABLE
            CameraInverseStatus.INSUFFICIENT_DATA, CameraInverseStatus.INVALID_INPUT, CameraInverseStatus.NUMERICAL_FAILURE -> Gate3Identifiability.INSUFFICIENT_DATA
        }
        val product = inverse.toJson(context.graph.sessionId, requireNotNull(motion.artifact.cameraId), problem.intrinsics.cameraConfigurationId,
            motion.artifact.evidenceId, calibration.artifact.evidenceId, clock.artifact.evidenceId)
            .put("camera_conditioned_observations", problem.observations.map { observation -> JSONObject()
                .put("observation_id", observation.observationId).put("track_fragment_id", observation.trackFragmentId)
                .put("from_sensor_pixel", listOf(observation.fromSensorPixel.x, observation.fromSensorPixel.y).jsonArray())
                .put("to_sensor_pixel", listOf(observation.toSensorPixel.x, observation.toSensorPixel.y).jsonArray())
                .put("from_presentation_time_us", observation.fromPresentationTimeUs).put("to_presentation_time_us", observation.toPresentationTimeUs)
                .put("relative_inverse_depth", observation.relativeInverseDepth ?: JSONObject.NULL)
                .put("inverse_depth_is_metric", observation.inverseDepthIsMetric)
                .put("static_scene_membership_hypothesis", observation.selectedAsStaticSceneUnderHypothesis)
                .put("dependency_group_ids", observation.dependencyGroupIds.jsonArray()).put("lineage_node_ids", observation.lineageNodeIds.jsonArray())
                .put("blur_extent_px", observation.blurExtentPx ?: JSONObject.NULL)
                .put("appearance_correspondence_ambiguous", observation.appearanceCorrespondenceAmbiguous) }.jsonArray())
            .put("joint_localization_covariance_px2", problem.jointLocalizationCovariancePx2.jsonArray())
            .put("calibrated_ray_transform", JSONObject()
                .put("fx_px", problem.intrinsics.fxPx ?: JSONObject.NULL).put("fy_px", problem.intrinsics.fyPx ?: JSONObject.NULL)
                .put("cx_px", problem.intrinsics.cxPx ?: JSONObject.NULL).put("cy_px", problem.intrinsics.cyPx ?: JSONObject.NULL)
                .put("intrinsics_knowledge", problem.intrinsics.intrinsicsKnowledge.name).put("distortion_knowledge", problem.intrinsics.distortionKnowledge.name)
                .put("distortion", problem.intrinsics.distortion?.let { listOf(it.k1, it.k2, it.p1, it.p2, it.k3).jsonArray() } ?: JSONObject.NULL)
                .put("calibration_node_ids", problem.intrinsics.calibrationNodeIds.jsonArray()))
            .put("timing_reference", JSONObject().put("clock_node_id", clock.artifact.evidenceId)
                .put("readout_knowledge", problem.timing.readoutKnowledge.name).put("rolling_shutter_skew_us", problem.timing.rollingShutterSkewUs ?: JSONObject.NULL)
                .put("exposure_knowledge", problem.timing.exposureKnowledge.name).put("exposure_duration_us", problem.timing.exposureDurationUs ?: JSONObject.NULL))
        return bindInverse(
            context, product, evidence.map { it.artifact.evidenceId }, allDependencies,
            listOf(calibration.artifact.evidenceId, clock.artifact.evidenceId), identifiability, inverse.diagnostics,
        )
    }

    private fun refusal(context: ScientificLineageContext, reason: String): LineageBoundCameraProduct {
        val source = context.graph.nodes.firstOrNull { it.producingGate == LineageGate.GATE2 } ?: context.graph.nodes.first()
        // A refusal is still a scientific camera result.  Emit the frozen v2 envelope so the
        // anonymous world layer can preserve its inadequacy rather than treating it as a
        // production implementation crash.  In particular, do not invent a 0 covariance for
        // uncalibrated Gate 3 localization intervals: no numeric observations are supplied.
        val product = JSONObject()
            .put("schema_name", CAMERA_INVERSE_PRODUCT_SCHEMA).put("schema_version", CAMERA_INVERSE_PRODUCT_VERSION)
            .put("session_id", context.graph.sessionId).put("camera_module_id", JSONObject.NULL).put("camera_configuration_id", JSONObject.NULL)
            .put("motion_observation_node_id", JSONObject.NULL).put("calibration_node_id", JSONObject.NULL).put("clock_relation_node_id", JSONObject.NULL)
            .put("algorithm_id", CAMERA_INVERSE_ALGORITHM_ID).put("algorithm_version", CAMERA_INVERSE_ALGORITHM_VERSION)
            .put("status", "INSUFFICIENT_DATA").put("depth_parallax_state", "INSUFFICIENT_DATA")
            .put("rolling_shutter_state", "INSUFFICIENT_DATA").put("exposure_blur_state", "INSUFFICIENT_DATA")
            .put("calibration_state", "UNAVAILABLE").put("residual_observation_ids", JSONArray())
            .put("dependency_group_ids", source.dependencyGroupIds.jsonArray()).put("provenance_node_ids", listOf(source.nodeId).jsonArray())
            .put("diagnostics", listOf(reason).jsonArray()).put("discrete_coordination", JSONObject()
                .put("status", HypothesisResolutionStatus.INVALID.name).put("weight_semantics", "RELATIVE_SCORE_NOT_PROBABILITY")
                .put("resolved_hypothesis_id", JSONObject.NULL).put("shared_dependency_group_ids", source.dependencyGroupIds.jsonArray()).put("diagnostics", listOf(reason).jsonArray()))
            .put("camera_hypotheses", JSONArray()).put("camera_conditioned_observations", JSONArray())
            .put("joint_localization_covariance_px2", JSONArray())
            .put("timing_reference", JSONObject().put("status", "UNAVAILABLE").put("reason", reason))
            .put("calibrated_ray_transform", JSONObject().put("status", "UNAVAILABLE").put("reason", reason))
        return bindInverse(context, product, listOf(source.nodeId), source.dependencyGroupIds, emptyList(), Gate3Identifiability.INSUFFICIENT_DATA, listOf(reason))
    }

    private fun bind(
        context: ScientificLineageContext, product: JSONObject, sources: List<String>, dependencies: List<String>, calibrations: List<String>,
        identifiability: Gate3Identifiability, diagnostics: List<String>,
    ): LineageBoundCameraProduct {
        require(sources.all { source -> context.graph.nodes.any { it.nodeId == source } })
        val text = product.toString()
        val nodeId = ScientificLineageFactory.semanticId("camera_state", text)
        val node = ScientificLineageFactory.node(
            nodeId, LineageNodeKind.CAMERA_STATE_HYPOTHESIS, LineageGate.GATE3, "org.framechanics.camera.lineage_executor", "1.0.0",
            sources, emptyList(), emptyList(), "pixel_and_dimensionless_geometry", "camera_image", null, calibrations, dependencies, identifiability,
            listOf("BACKGROUND_MEMBERSHIP_HYPOTHESIS_CONDITIONAL", "NO_METRIC_TRANSLATION_WITHOUT_SCALE_DEPTH_ANCHOR", "DIGITAL_STABILIZATION_REMAINS_NUISANCE_WHEN_UNKNOWN"),
            "ANALYTICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION, text,
        )
        val edges = sources.map { source -> ScientificLineageEdge(source, nodeId, if (source in calibrations) LineageEdgeKind.CALIBRATED_BY else LineageEdgeKind.DERIVED_FROM) }
        val updated = context.append(node, edges)
        ScientificLineageValidator.requireValid(updated.graph)
        return LineageBoundCameraProduct.verified(text, nodeId, updated, identifiability, diagnostics)
    }

    private fun bindInverse(
        context: ScientificLineageContext, product: JSONObject, sources: List<String>, dependencies: List<String>, calibrations: List<String>,
        identifiability: Gate3Identifiability, diagnostics: List<String>,
    ): LineageBoundCameraProduct {
        require(sources.all { source -> context.graph.nodes.any { it.nodeId == source } })
        val text = product.toString()
        val nodeId = ScientificLineageFactory.semanticId("camera_inverse", text)
        val node = ScientificLineageFactory.node(
            nodeId, LineageNodeKind.CAMERA_STATE_HYPOTHESIS, LineageGate.GATE3, CAMERA_INVERSE_ALGORITHM_ID, CAMERA_INVERSE_ALGORITHM_VERSION,
            sources, emptyList(), emptyList(), "normalized_image_rate_and_conditional_scene_units", "camera_sensor_pixel", null, calibrations, dependencies,
            identifiability,
            listOf("STATIC_SCENE_MEMBERSHIP_HYPOTHESIS_CONDITIONAL", "NO_NOMINAL_FPS", "RELATIVE_MODEL_SCORES_NOT_PROBABILITIES", "NO_METRIC_TRANSLATION_WITHOUT_METRIC_DEPTH_OR_SCALE"),
            "SYNTHETICALLY_VERIFIED", EvidenceClass.DERIVED_OBSERVATION, text,
        )
        val edges = sources.map { source -> ScientificLineageEdge(source, nodeId, if (source in calibrations) LineageEdgeKind.CALIBRATED_BY else LineageEdgeKind.DERIVED_FROM) }
        val updated = context.append(node, edges)
        ScientificLineageValidator.requireValid(updated.graph)
        return LineageBoundCameraProduct.verified(text, nodeId, updated, identifiability, diagnostics)
    }
}

private fun JSONArray.strings() = (0 until length()).map(::getString)
private fun JSONArray.longs() = (0 until length()).map(::getLong)
private fun JSONArray.matrices() = (0 until length()).map { row -> getJSONArray(row).let { values -> (0 until values.length()).map(values::getDouble) } }
private fun JSONObject.nullableDouble(name: String) = if (has(name) && !isNull(name)) getDouble(name) else null
private fun JSONObject.nullableLong(name: String) = if (has(name) && !isNull(name)) getLong(name) else null
private fun JSONObject.nullableInt(name: String) = if (has(name) && !isNull(name)) getInt(name) else null
private fun Collection<*>.jsonArray(): JSONArray = JSONArray().also { target -> forEach { value -> target.put(if (value is Collection<*>) value.jsonArray() else value) } }

private fun CameraInverseResult.toJson(
    sessionId: String, cameraId: String, cameraConfigurationId: String, motionId: String, calibrationId: String, clockId: String,
): JSONObject = JSONObject()
    .put("schema_name", CAMERA_INVERSE_PRODUCT_SCHEMA).put("schema_version", CAMERA_INVERSE_PRODUCT_VERSION)
    .put("session_id", sessionId).put("camera_module_id", cameraId).put("camera_configuration_id", cameraConfigurationId)
    .put("motion_observation_node_id", motionId).put("calibration_node_id", calibrationId).put("clock_relation_node_id", clockId)
    .put("algorithm_id", algorithmId).put("algorithm_version", algorithmVersion).put("status", status.name)
    .put("depth_parallax_state", depthParallaxState).put("rolling_shutter_state", rollingShutterState).put("exposure_blur_state", exposureBlurState)
    .put("calibration_state", calibrationState).put("residual_observation_ids", residualObservationIds.jsonArray())
    .put("dependency_group_ids", dependencyGroupIds.jsonArray()).put("provenance_node_ids", provenanceNodeIds.jsonArray()).put("diagnostics", diagnostics.jsonArray())
    .put("discrete_coordination", JSONObject()
        .put("status", coordination?.status?.name ?: HypothesisResolutionStatus.INVALID.name)
        .put("weight_semantics", "RELATIVE_SCORE_NOT_PROBABILITY")
        .put("resolved_hypothesis_id", coordination?.resolvedHypothesisId ?: JSONObject.NULL)
        .put("shared_dependency_group_ids", coordination?.sharedDependencyGroupIds.orEmpty().jsonArray())
        .put("diagnostics", coordination?.diagnostics.orEmpty().jsonArray()))
    .put("camera_hypotheses", models.map { model -> JSONObject()
        .put("hypothesis_id", model.hypothesisId).put("model_kind", model.modelKind.name).put("parameterization", model.parameterization.name)
        .put("relative_evidence_score", model.relativeEvidenceScore).put("weight_semantics", "RELATIVE_SCORE_NOT_PROBABILITY")
        .put("information_criterion", model.informationCriterion?.takeIf(Double::isFinite) ?: JSONObject.NULL)
        .put("parameters", model.parameters.map { parameter -> JSONObject().put("parameter_id", parameter.parameterId)
            .put("value", parameter.value ?: JSONObject.NULL).put("standard_deviation", parameter.standardDeviation ?: JSONObject.NULL)
            .put("unit", parameter.unit).put("identifiability", parameter.identifiability.name).put("diagnostics", parameter.diagnostics.jsonArray()) }.jsonArray())
        .put("continuous_covariance", model.covariance?.jsonArray() ?: JSONObject.NULL)
        .put("gauges", model.gauges.jsonArray()).put("unresolved_quantities", model.unresolvedQuantities.jsonArray()).put("assumptions", model.assumptions.jsonArray())
        .put("residual_diagnostics", JSONObject().put("covariance_whitening_status", model.residuals.covarianceWhiteningStatus)
            .put("whitened_rms", model.residuals.whitenedResidualRms ?: JSONObject.NULL).put("robust_objective", model.residuals.robustObjective ?: JSONObject.NULL)
            .put("downweighted_modes", model.residuals.effectiveDownweightedModes).put("exact_constraint_residual", model.residuals.exactCovarianceConstraintResidual ?: JSONObject.NULL)
            .put("degrees_of_freedom", model.residuals.residualDegreesOfFreedom).put("diagnostics", model.residuals.diagnostics.jsonArray()))
        .put("optimization", JSONObject().put("converged", model.optimization.converged).put("iterations", model.optimization.iterations)
            .put("bounded_iteration_limit", model.optimization.boundedIterationLimit).put("initialization", model.optimization.initialization)
            .put("conditioning", model.optimization.conditioning ?: JSONObject.NULL).put("diagnostics", model.optimization.diagnostics.jsonArray()))
        .put("identifiability", model.identifiabilityAudit?.analysis?.targets?.map { target -> JSONObject().put("target_id", target.targetId)
            .put("status", target.status.name).put("null_projection", target.normalizedNullProjection)
            .put("normalized_standard_deviation", target.normalizedStandardDeviation ?: JSONObject.NULL).put("diagnostics", target.diagnostics.jsonArray()) }.orEmpty().jsonArray())
        .put("null_directions", model.identifiabilityAudit?.analysis?.nullDirections?.map { it.dimensionlessComponents }.orEmpty().jsonArray())
        .put("diagnostics", model.diagnostics.jsonArray()) }.jsonArray())
