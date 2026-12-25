package org.framechanics.app.camera

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.lategate.LateGateSourceReader
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.SyntheticLineageEvidence
import org.framechanics.app.lineage.TypedEvidenceAdmission
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.framechanics.app.lineage.TypedEvidenceCodec
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraLineageExecutorTest {
    @Test fun `camera product binds exact Gate 1 Gate 2 motion timing calibration and dependencies`() {
        val fixture = fixture()
        val result = CameraLineageExecutor.execute(withEvidence(fixture), request())
        val product = JSONObject(result.productJson)
        val node = result.context.graph.nodes.single { it.nodeId == result.resultNodeId }
        assertEquals(CAMERA_STATE_HYPOTHESIS_SCHEMA, product.getString("schema_name"))
        assertEquals("DEPTH_DEPENDENT_PARALLAX_SUPPORTED", product.getString("model_quality"))
        assertEquals(Gate3Identifiability.WEAKLY_IDENTIFIABLE, result.identifiability)
        assertTrue(product.getJSONArray("source_gate1_node_ids").length() > 0)
        assertTrue(product.getJSONArray("source_gate2_node_ids").length() > 0)
        assertEquals(setOf("motion", "camera_calibration", "camera_clock"), node.sourceNodeIds.toSet())
        assertTrue(node.dependencyGroupIds.containsAll(listOf("dep_motion", "dep_feature_rows", "dep_calibration", "dep_clock")))
        assertTrue(result.context.graph.nodes.map { it.producingGate }.containsAll(listOf(LineageGate.GATE1, LineageGate.GATE2, LineageGate.GATE3)))
    }

    @Test fun `synthetic camera evidence cannot be promoted through physical purpose`() {
        val fixture = fixture()
        val result = CameraLineageExecutor.execute(withEvidence(fixture), request().copy(purpose = LineageAdmissionPurpose.PHYSICAL_INFERENCE))
        assertEquals(Gate3Identifiability.INSUFFICIENT_DATA, result.identifiability)
        assertTrue(result.diagnostics.contains("SYNTHETIC_OR_DERIVED_CAMERA_EVIDENCE_NOT_PHYSICAL"))
    }

    @Test fun `camera module mismatch refuses calibration reuse`() {
        val fixture = fixture()
        var context = fixture.source.lineageContext
        context = context.withEvidence(admit(motion(fixture.root)))
        context = context.withEvidence(admit(calibration(fixture.root, cameraId = "telephoto")))
        context = context.withEvidence(admit(clock(fixture.root)))
        val result = CameraLineageExecutor.execute(context, request())
        assertTrue(result.diagnostics.contains("CAMERA_MODULE_CALIBRATION_SCOPE_MISMATCH"))
    }

    @Test fun `ordinary callers cannot construct accepted camera products`() {
        assertTrue(LineageBoundCameraProduct::class.java.declaredConstructors.filter { java.lang.reflect.Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
        assertFalse(CameraLineageExecutor::class.java.methods.any { method -> method.parameterTypes.any { it == ContinuousCameraState::class.java } })
    }

    private data class Fixture(val root: File, val source: org.framechanics.app.lategate.AdmittedLateGateSource)
    private fun fixture(): Fixture {
        val root = Files.createTempDirectory("camera-lineage").toFile()
        val event = File(root, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct())) }
        return Fixture(root, LateGateSourceReader.admit(event))
    }
    private fun withEvidence(fixture: Fixture): ScientificLineageContext {
        var context = fixture.source.lineageContext
        listOf(motion(fixture.root), calibration(fixture.root), clock(fixture.root)).forEach { context = context.withEvidence(admit(it)) }
        return context
    }
    private fun request() = CameraLineageRequest("motion", "camera_calibration", "camera_clock", CameraModelAdequacyRequirement(3, 0.2, 1.0, 0.25), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
    private fun admit(file: File) = TypedEvidenceAdmission.admit(file, SyntheticLineageEvidence.SESSION, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)

    private fun motion(root: File): File {
        val observations = JSONArray()
        listOf(0.2, 0.4, 0.8, 1.0).forEachIndexed { index, depth -> observations.put(JSONObject()
            .put("observation_id", "feature_$index").put("dx_px", 2.0 + 8.0 * depth).put("dy_px", 0.0).put("standard_deviation_px", 0.1)
            .put("relative_inverse_depth", depth).put("selected_as_background_under_hypothesis", true)
            .put("dependency_group_ids", listOf("dep_feature_rows")).put("lineage_node_ids", listOf("gate2_index:g2"))) }
        val payload = JSONObject().put("camera_configuration_id", "wide_640x480").put("observations", observations)
            .put("presentation_times_us", listOf(0, 41_237, 107_991)).put("rolling_shutter_exposure_state", JSONObject().put("status", "METADATA_AVAILABLE").put("skew_us", 20_000).put("exposure_us", 10_000))
        return write(root, "motion", EvidenceArtifactKind.CAMERA_MOTION_FIELD, "wide", "pixel", "image", "camera_clock", listOf("dep_motion", "dep_feature_rows"), payload)
    }
    private fun calibration(root: File, cameraId: String = "wide"): File = write(
        root, "camera_calibration", EvidenceArtifactKind.CAMERA_CALIBRATION, cameraId, null, "camera_norm", null, listOf("dep_calibration"),
        JSONObject().put("camera_configuration_id", "wide_640x480").put("intrinsics", JSONObject().put("fx_px", 500.0).put("fy_px", 500.0).put("cx_px", 320.0).put("cy_px", 240.0)).put("distortion", JSONArray(listOf(0.0, 0.0, 0.0, 0.0))),
    )
    private fun clock(root: File): File = write(
        root, "camera_clock", EvidenceArtifactKind.CLOCK_RELATION, null, "second", null, "camera_clock", listOf("dep_clock"),
        JSONObject().put("relation_state", "DOCUMENTED_COMPARABLE").put("offset_seconds", 0.0).put("drift_fraction", 0.0), targetClock = "gate2_mp4_pts_us",
    )
    private fun write(root: File, id: String, kind: EvidenceArtifactKind, cameraId: String?, unit: String?, frame: String?, sourceClock: String?, dependencies: List<String>, payload: JSONObject, targetClock: String? = null): File {
        val artifact = TypedEvidenceArtifact(id, kind, SyntheticLineageEvidence.SESSION, cameraId, "synthetic_camera_scene", 0, 200_000, emptyList(), emptyList(), listOf("gate2_index:g2"), unit, frame, sourceClock, targetClock, 0.1, unit, "synthetic_camera_reference", "TEST_ONLY_NOT_PHYSICAL", dependencies, EvidenceClass.SYNTHETIC_TEST, "ANALYTICALLY_VERIFIED", payload.toString())
        return File(root, "$id.json").also { it.writeText(TypedEvidenceCodec.encode(artifact)) }
    }
}
