package org.framechanics.app.production

import org.framechanics.app.camera.CameraInverseLineageRequest
import org.framechanics.app.camera.CameraLineageExecutor
import org.framechanics.app.camera.CameraPerceptionHandoffFactory
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.ScientificLineageAdmission
import org.framechanics.app.worldstate.WorldStateConfiguration
import org.framechanics.app.worldstate.WorldStateLineageExecutor
import org.framechanics.app.worldstate.WorldStateStatus
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionCameraNonnumericBridgeTest {
    @Test fun `missing production camera calibration and clock enter v2 handoff without numeric fabrication`() {
        val context = ScientificLineageAdmission.fromProductionRaw(
            sessionId = "production_session", manifestSha256 = "manifest_digest", observationIndexSha256 = "index_digest",
            gate3ProductSha256 = "gate3_digest", gate3AlgorithmId = "org.framechanics.gate3.sparse_tracklets",
            gate3AlgorithmVersion = "1.0.0", gate3ValidationStatus = "IMPLEMENTED",
            gate3DependencyGroupIds = listOf("production_raw:shared", "production_index:shared"),
        )
        val camera = CameraLineageExecutor.executeInverse(context, CameraInverseLineageRequest(
            "absent_motion", "absent_calibration", "absent_clock", purpose = LineageAdmissionPurpose.PHYSICAL_INFERENCE,
        ))
        val payload = JSONObject(camera.productJson)
        assertEquals("org.framechanics.camera_inverse_hypothesis_product", payload.getString("schema_name"))
        assertEquals("INSUFFICIENT_DATA", payload.getString("status"))
        assertEquals(0, payload.getJSONArray("camera_conditioned_observations").length())
        assertEquals(0, payload.getJSONArray("joint_localization_covariance_px2").length())
        listOf("dependency_group_ids", "provenance_node_ids", "diagnostics").forEach { field -> assertTrue("$field must be a JSON array", payload.get(field) is JSONArray) }
        val coordination = payload.getJSONObject("discrete_coordination")
        listOf("shared_dependency_group_ids", "diagnostics").forEach { field -> assertTrue("$field must be a JSON array", coordination.get(field) is JSONArray) }
        assertEquals(0, payload.getJSONArray("dependency_group_ids").length())
        assertTrue(camera.diagnostics.contains("CAMERA_MOTION_FIELD_NOT_ADMITTED"))

        val handoff = CameraPerceptionHandoffFactory.fromAcceptedProduct(camera)
        assertEquals(0, handoff.observations.size)
        assertEquals(0, handoff.jointLocalizationCovariancePx2.size)
        assertEquals(emptyList<String>(), handoff.dependencyGroupIds)
        val world = WorldStateLineageExecutor.execute(handoff, WorldStateConfiguration(32, 16, 3, 500_000, 9.21, 1_024))
        assertEquals(WorldStateStatus.INSUFFICIENT_DATA, world.status)
        assertTrue(world.diagnostics.isNotEmpty())
    }
}
