package org.framechanics.app.camera

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.lategate.LateGateSourceReader
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.ScientificLineageContext
import org.framechanics.app.lineage.SyntheticLineageEvidence
import org.framechanics.app.lineage.TypedEvidenceAdmission
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.framechanics.app.lineage.TypedEvidenceCodec
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraInverseLineageTest {
    @Test fun `inverse product is computed inside lineage from exact covariance PTS and calibration`() {
        val fixture = fixture()
        val result = CameraLineageExecutor.executeInverse(withEvidence(fixture), request())
        val product = JSONObject(result.productJson)
        assertEquals(CAMERA_INVERSE_PRODUCT_SCHEMA, product.getString("schema_name"))
        assertEquals(CAMERA_INVERSE_PRODUCT_VERSION, product.getString("schema_version"))
        assertEquals(CAMERA_INVERSE_ALGORITHM_ID, product.getString("algorithm_id"))
        assertTrue(product.getJSONArray("camera_hypotheses").length() >= 3)
        assertEquals("RELATIVE_SCORE_NOT_PROBABILITY", product.getJSONObject("discrete_coordination").getString("weight_semantics"))
        val node = result.context.graph.nodes.single { it.nodeId == result.resultNodeId }
        assertEquals(setOf("inverse_motion", "inverse_calibration", "inverse_clock"), node.sourceNodeIds.toSet())
        assertTrue(node.dependencyGroupIds.containsAll(listOf("dep_track", "dep_frame", "dep_covariance", "dep_calibration", "dep_clock")))
        assertEquals("SYNTHETICALLY_VERIFIED", node.validationStatus)
    }

    @Test fun `altering admitted localization bytes after admission invalidates execution`() {
        val fixture = fixture()
        var context = fixture.source.lineageContext
        val motionFile = richMotion(fixture.root)
        context = context.withEvidence(admit(motionFile))
        context = context.withEvidence(admit(calibration(fixture.root)))
        context = context.withEvidence(admit(clock(fixture.root)))
        motionFile.writeText(motionFile.readText() + "\n")
        val result = CameraLineageExecutor.executeInverse(context, request())
        assertEquals(Gate3Identifiability.INSUFFICIENT_DATA, result.identifiability)
        assertTrue(result.diagnostics.contains("ADMITTED_CAMERA_EVIDENCE_BYTES_CHANGED_AFTER_ADMISSION"))
    }

    @Test fun `mismatched PTS ancestry and missing covariance dependency fail admission`() {
        val fixture = fixture()
        val badPts = richMotion(fixture.root, id = "bad_pts", mutate = { payload ->
            payload.getJSONArray("observations").getJSONObject(0).put("to_presentation_time_us", 99_999L)
        })
        assertThrows(IllegalArgumentException::class.java) { admit(badPts) }
        val badDependency = richMotion(fixture.root, id = "bad_dependency", mutate = { payload ->
            payload.getJSONObject("joint_localization_covariance").put("dependency_group_ids", arrayOfJson("not_declared"))
        })
        assertThrows(IllegalArgumentException::class.java) { admit(badDependency) }
    }

    @Test fun `wrong session calibration cannot enter camera inverse context`() {
        val fixture = fixture()
        val original = TypedEvidenceCodec.decode(calibration(fixture.root).readText())
        val wrong = File(fixture.root, "wrong_session.json").also { it.writeText(TypedEvidenceCodec.encode(original.copy(evidenceId = "wrong", sessionId = "another_session"))) }
        val admitted = TypedEvidenceAdmission.admit(wrong, "another_session", LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        assertThrows(IllegalArgumentException::class.java) { fixture.source.lineageContext.withEvidence(admitted) }
    }

    @Test fun `callers cannot supply pose or construct accepted inverse result`() {
        assertFalse(CameraLineageExecutor::class.java.methods.single { it.name == "executeInverse" }.parameterTypes.any { it == CameraInverseResult::class.java || it == ContinuousCameraState::class.java })
        assertTrue(LineageBoundCameraProduct::class.java.declaredConstructors.filter { java.lang.reflect.Modifier.isPublic(it.modifiers) }.all { it.isSynthetic })
    }

    @Test fun `perception handoff preserves alternatives covariance timing and raw conditioned observations`() {
        val accepted = CameraLineageExecutor.executeInverse(withEvidence(fixture()), request())
        val handoff = CameraPerceptionHandoffFactory.fromAcceptedProduct(accepted)
        assertTrue(handoff.cameraAlternatives.size >= 3)
        assertTrue(handoff.cameraAlternatives.all { it.weightSemantics == "RELATIVE_SCORE_NOT_PROBABILITY" })
        assertEquals(handoff.observations.size * 2, handoff.jointLocalizationCovariancePx2.size)
        assertTrue(handoff.observations.all { it.toPresentationTimeUs > it.fromPresentationTimeUs })
        assertTrue(handoff.timingReferencePayloadJson.contains("readout_knowledge"))
        assertTrue(handoff.calibratedRayTransformPayloadJson.contains("calibration_node_ids"))
        assertTrue(handoff.lineageContext.graph.nodes.any { it.nodeId == handoff.sourceCameraProductNodeId })
        assertFalse(CameraPerceptionHandoff::class.java.declaredConstructors.any { java.lang.reflect.Modifier.isPublic(it.modifiers) && !it.isSynthetic })
    }

    @Test fun `inverse v2 product writes populated handoff collections as arrays without changing dependencies`() {
        val accepted = CameraLineageExecutor.executeInverse(withEvidence(fixture()), request())
        val product = JSONObject(accepted.productJson)
        assertArray(product, "camera_hypotheses"); assertArray(product, "camera_conditioned_observations")
        assertArray(product, "joint_localization_covariance_px2"); assertArray(product, "dependency_group_ids")
        assertArray(product, "provenance_node_ids"); assertArray(product, "diagnostics")
        val coordination = product.getJSONObject("discrete_coordination")
        assertArray(coordination, "shared_dependency_group_ids"); assertArray(coordination, "diagnostics")
        val model = product.getJSONArray("camera_hypotheses").getJSONObject(0)
        listOf("parameters", "gauges", "unresolved_quantities", "assumptions", "identifiability", "null_directions", "diagnostics").forEach { assertArray(model, it) }
        if (!model.isNull("continuous_covariance")) assertArray(model, "continuous_covariance")
        val observation = product.getJSONArray("camera_conditioned_observations").getJSONObject(0)
        listOf("from_sensor_pixel", "to_sensor_pixel", "dependency_group_ids", "lineage_node_ids").forEach { assertArray(observation, it) }
        val dependencies = product.getJSONArray("dependency_group_ids").strings()
        assertEquals(listOf("dep_covariance", "dep_track", "dep_frame"), dependencies)
        val handoff = CameraPerceptionHandoffFactory.fromAcceptedProduct(accepted)
        assertEquals(dependencies, handoff.dependencyGroupIds)
        assertEquals(observation.getJSONArray("dependency_group_ids").strings(), handoff.observations.first().dependencyGroupIds)
        assertEquals(observation.getJSONArray("lineage_node_ids").strings(), handoff.observations.first().lineageNodeIds)
    }

    private data class Fixture(val root: File, val source: org.framechanics.app.lategate.AdmittedLateGateSource)
    private fun fixture(): Fixture {
        val root = Files.createTempDirectory("camera-inverse-lineage").toFile()
        val event = File(root, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct())) }
        return Fixture(root, LateGateSourceReader.admit(event))
    }
    private fun withEvidence(fixture: Fixture): ScientificLineageContext {
        var context = fixture.source.lineageContext
        listOf(richMotion(fixture.root), calibration(fixture.root), clock(fixture.root)).forEach { context = context.withEvidence(admit(it)) }
        return context
    }
    private fun request() = CameraInverseLineageRequest("inverse_motion", "inverse_calibration", "inverse_clock", purpose = LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
    private fun admit(file: File) = TypedEvidenceAdmission.admit(file, SyntheticLineageEvidence.SESSION, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)

    private fun richMotion(root: File, id: String = "inverse_motion", mutate: (JSONObject) -> Unit = {}): File {
        val rays = listOf(-0.4 to -0.3, -0.1 to -0.35, 0.3 to -0.25, 0.45 to 0.0, -0.35 to 0.2, 0.0 to 0.05, 0.25 to 0.25, 0.4 to 0.35)
        val observations = JSONArray()
        val pts = mutableSetOf<Long>()
        rays.forEachIndexed { index, (x, y) ->
            val start = index * 100_000L; val end = start + 40_000L; pts += start; pts += end
            val vx = -(0.02) * (1.0 + x * x)
            val vy = -(0.02) * x * y
            observations.put(JSONObject().put("observation_id", "feature_$index").put("track_fragment_id", "track_$index")
                .put("dx_px", vx * 0.04 * 500.0).put("dy_px", vy * 0.04 * 500.0).put("standard_deviation_px", 0.2)
                .put("from_x_px", 500.0 * x + 320.0).put("from_y_px", 500.0 * y + 240.0)
                .put("to_x_px", 500.0 * (x + vx * 0.04) + 320.0).put("to_y_px", 500.0 * (y + vy * 0.04) + 240.0)
                .put("from_presentation_time_us", start).put("to_presentation_time_us", end)
                .put("from_sensor_row", 500.0 * y + 240.0).put("to_sensor_row", 500.0 * (y + vy * 0.04) + 240.0)
                .put("relative_inverse_depth", 0.2 + index * 0.1).put("inverse_depth_is_metric", false)
                .put("selected_as_background_under_hypothesis", true).put("dependency_group_ids", arrayOfJson("dep_track", "dep_frame"))
                .put("lineage_node_ids", arrayOfJson("gate2_index:g2")))
        }
        val dimension = rays.size * 2
        val covariance = List(dimension) { row -> List(dimension) { column -> if (row == column) 0.04 else if (row / 2 == column / 2) 0.005 else 0.0 } }
        val payload = JSONObject().put("inverse_payload_version", 2).put("camera_configuration_id", "wide_640x480")
            .put("observations", observations).put("presentation_times_us", pts.sorted().jsonArray())
            .put("joint_localization_covariance", JSONObject().put("covariance_unit", "pixel_squared")
                .put("component_ids", rays.indices.flatMap { listOf("feature_$it:du_px", "feature_$it:dv_px") }.jsonArray())
                .put("matrix", covariance.jsonArray()).put("dependency_group_ids", arrayOfJson("dep_covariance", "dep_track", "dep_frame")))
            .put("rolling_shutter_exposure_state", JSONObject().put("readout_knowledge", "CALIBRATED").put("exposure_knowledge", "CALIBRATED")
                .put("rolling_shutter_skew_us", 0).put("active_array_height_rows", 480).put("exposure_duration_us", 8_000))
            .put("stabilization_knowledge", "KNOWN_NONE")
        mutate(payload)
        return write(root, id, EvidenceArtifactKind.CAMERA_MOTION_FIELD, "wide", "pixel", "camera_sensor_pixel", "camera_clock",
            listOf("dep_track", "dep_frame", "dep_covariance"), payload)
    }
    private fun calibration(root: File): File = write(root, "inverse_calibration", EvidenceArtifactKind.CAMERA_CALIBRATION, "wide", null, "camera_sensor_pixel", null,
        listOf("dep_calibration"), JSONObject().put("camera_configuration_id", "wide_640x480").put("image_width_px", 640).put("image_height_px", 480)
            .put("intrinsics_knowledge", "CALIBRATED").put("distortion_knowledge", "CALIBRATED")
            .put("intrinsics", JSONObject().put("fx_px", 500.0).put("fy_px", 500.0).put("cx_px", 320.0).put("cy_px", 240.0))
            .put("distortion", JSONArray(listOf(0.0, 0.0, 0.0, 0.0, 0.0))))
    private fun clock(root: File): File = write(root, "inverse_clock", EvidenceArtifactKind.CLOCK_RELATION, null, "second", null, "camera_clock", listOf("dep_clock"),
        JSONObject().put("relation_state", "DOCUMENTED_COMPARABLE").put("offset_seconds", 0.0).put("drift_fraction", 0.0), "gate2_mp4_pts_us")
    private fun write(root: File, id: String, kind: EvidenceArtifactKind, cameraId: String?, unit: String?, frame: String?, sourceClock: String?, dependencies: List<String>, payload: JSONObject, targetClock: String? = null): File {
        val artifact = TypedEvidenceArtifact(id, kind, SyntheticLineageEvidence.SESSION, cameraId, "synthetic_camera_inverse", 0, 1_000_000, emptyList(), emptyList(), listOf("gate2_index:g2"), unit, frame, sourceClock, targetClock, 0.2, unit,
            "independent_synthetic_camera_generator", "TEST_ONLY_NOT_PHYSICAL", dependencies, EvidenceClass.SYNTHETIC_TEST, "SYNTHETICALLY_VERIFIED", payload.toString())
        return File(root, "$id.json").also { it.writeText(TypedEvidenceCodec.encode(artifact)) }
    }

    private fun assertArray(value: JSONObject, field: String) = assertTrue("$field must be a JSON array", value.get(field) is JSONArray)
    private fun JSONArray.strings() = (0 until length()).map(::getString)
    private fun arrayOfJson(vararg values: String) = values.toList().jsonArray()
    private fun Collection<*>.jsonArray(): JSONArray = JSONArray().also { target -> forEach { value -> target.put(if (value is Collection<*>) value.jsonArray() else value) } }
}
