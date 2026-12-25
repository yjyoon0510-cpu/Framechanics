package org.framechanics.app.camera

import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONObject

data class CameraConditionedObservationHypothesis(
    val observationId: String,
    val trackFragmentId: String,
    val fromSensorPixel: Vector2,
    val toSensorPixel: Vector2,
    val fromPresentationTimeUs: Long,
    val toPresentationTimeUs: Long,
    val relativeInverseDepth: Double?,
    val inverseDepthIsMetric: Boolean,
    val staticSceneMembershipHypothesis: Boolean,
    val blurExtentPx: Double?,
    val appearanceCorrespondenceAmbiguous: Boolean = false,
    val dependencyGroupIds: List<String>,
    val lineageNodeIds: List<String>,
)

data class CameraAlternativeForPerception(
    val hypothesisId: String,
    val modelKind: CameraMotionModelKind,
    val relativeEvidenceScore: Double,
    val weightSemantics: String,
    val parameterization: String,
    val parameterPayloadJson: String,
    val covariancePayloadJson: String?,
    val gauges: List<String>,
    val unresolvedQuantities: List<String>,
    val residualDiagnosticsPayloadJson: String,
)

/**
 * The next world-state layer receives observations conditional on camera hypotheses. It does
 * not receive one falsely exact camera-corrected trajectory or a flattened mean camera pose.
 */
class CameraPerceptionHandoff private constructor(
    val sourceCameraProductNodeId: String,
    val sourceCameraProductSha256: String,
    val cameraAlternatives: List<CameraAlternativeForPerception>,
    val observations: List<CameraConditionedObservationHypothesis>,
    val jointLocalizationCovariancePx2: List<List<Double>>,
    val depthParallaxState: String,
    val rollingShutterState: String,
    val exposureBlurState: String,
    val modelStatus: String,
    val timingReferencePayloadJson: String,
    val calibratedRayTransformPayloadJson: String,
    val dependencyGroupIds: List<String>,
    val provenanceNodeIds: List<String>,
    internal val lineageContext: ScientificLineageContext,
) {
    companion object {
        internal fun verified(
            sourceNodeId: String, digest: String, alternatives: List<CameraAlternativeForPerception>, observations: List<CameraConditionedObservationHypothesis>,
            covariance: List<List<Double>>, depth: String, rolling: String, exposure: String, modelStatus: String, timing: String,
            calibratedRayTransform: String, dependencies: List<String>, provenance: List<String>, context: ScientificLineageContext,
        ) = CameraPerceptionHandoff(sourceNodeId, digest, alternatives, observations, covariance, depth, rolling, exposure, modelStatus, timing, calibratedRayTransform, dependencies, provenance, context)
    }
}

object CameraPerceptionHandoffFactory {
    fun fromAcceptedProduct(product: LineageBoundCameraProduct): CameraPerceptionHandoff {
        val node = product.context.graph.nodes.singleOrNull { it.nodeId == product.resultNodeId }
            ?: throw IllegalArgumentException("CAMERA_PRODUCT_NODE_NOT_IN_LINEAGE")
        require(node.nodeKind == LineageNodeKind.CAMERA_STATE_HYPOTHESIS) { "SOURCE_IS_NOT_CAMERA_HYPOTHESIS" }
        val canonicalProduct = JSONObject(product.productJson).toString()
        require(node.payloadJson == canonicalProduct && node.payloadSha256 == ScientificLineageDigests.sha256(canonicalProduct.toByteArray())) { "CAMERA_PRODUCT_PAYLOAD_NOT_EXACT_LINEAGE_RESULT" }
        val root = JSONObject(canonicalProduct)
        require(root.getString("schema_name") == CAMERA_INVERSE_PRODUCT_SCHEMA && root.getString("schema_version").substringBefore('.') == CAMERA_INVERSE_PRODUCT_VERSION.substringBefore('.')) { "CAMERA_HANDOFF_REQUIRES_INVERSE_V2_PRODUCT" }
        require(!root.has("camera_corrected_trajectory") && !root.has("averaged_camera_pose")) { "FLATTENED_CAMERA_TRAJECTORY_FORBIDDEN" }
        val alternativesJson = root.getJSONArray("camera_hypotheses")
        val alternatives = (0 until alternativesJson.length()).map { index ->
            val value = alternativesJson.getJSONObject(index)
            CameraAlternativeForPerception(
                value.getString("hypothesis_id"), CameraMotionModelKind.valueOf(value.getString("model_kind")), value.getDouble("relative_evidence_score"),
                value.getString("weight_semantics"), value.getString("parameterization"), value.getJSONArray("parameters").toString(),
                if (value.isNull("continuous_covariance")) null else value.getJSONArray("continuous_covariance").toString(),
                value.getJSONArray("gauges").stringsForHandoff(), value.getJSONArray("unresolved_quantities").stringsForHandoff(), value.getJSONObject("residual_diagnostics").toString(),
            )
        }
        val observationsJson = root.getJSONArray("camera_conditioned_observations")
        val observations = (0 until observationsJson.length()).map { index ->
            val value = observationsJson.getJSONObject(index)
            val from = value.getJSONArray("from_sensor_pixel"); val to = value.getJSONArray("to_sensor_pixel")
            CameraConditionedObservationHypothesis(
                value.getString("observation_id"), value.getString("track_fragment_id"), Vector2(from.getDouble(0), from.getDouble(1)), Vector2(to.getDouble(0), to.getDouble(1)),
                value.getLong("from_presentation_time_us"), value.getLong("to_presentation_time_us"),
                if (value.isNull("relative_inverse_depth")) null else value.getDouble("relative_inverse_depth"), value.getBoolean("inverse_depth_is_metric"),
                value.getBoolean("static_scene_membership_hypothesis"), if (value.isNull("blur_extent_px")) null else value.getDouble("blur_extent_px"),
                value.optBoolean("appearance_correspondence_ambiguous", false),
                value.getJSONArray("dependency_group_ids").stringsForHandoff(), value.getJSONArray("lineage_node_ids").stringsForHandoff(),
            )
        }
        val covarianceJson = root.getJSONArray("joint_localization_covariance_px2")
        val covariance = (0 until covarianceJson.length()).map { row -> covarianceJson.getJSONArray(row).let { values -> (0 until values.length()).map(values::getDouble) } }
        require(covariance.size == observations.size * 2 && covariance.all { it.size == observations.size * 2 }) { "CAMERA_HANDOFF_COVARIANCE_SHAPE_MISMATCH" }
        return CameraPerceptionHandoff.verified(
            node.nodeId, node.payloadSha256, alternatives, observations, covariance, root.getString("depth_parallax_state"), root.getString("rolling_shutter_state"),
            root.getString("exposure_blur_state"), root.getString("status"), root.getJSONObject("timing_reference").toString(),
            root.getJSONObject("calibrated_ray_transform").toString(), root.getJSONArray("dependency_group_ids").stringsForHandoff(), root.getJSONArray("provenance_node_ids").stringsForHandoff(), product.context,
        )
    }
}

private fun org.json.JSONArray.stringsForHandoff() = (0 until length()).map(::getString)
