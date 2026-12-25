package org.framechanics.app.worldstate

import java.io.File
import java.nio.file.Files
import org.framechanics.app.camera.CameraInverseLineageRequest
import org.framechanics.app.camera.CameraLineageExecutor
import org.framechanics.app.camera.CameraPerceptionHandoff
import org.framechanics.app.camera.CameraPerceptionHandoffFactory
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.lategate.LateGateSourceReader
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.SyntheticLineageEvidence
import org.framechanics.app.lineage.TypedEvidenceAdmission
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.framechanics.app.lineage.TypedEvidenceCodec
import org.json.JSONArray
import org.json.JSONObject

internal data class WorldTrackSpec(
    val observationId: String,
    val trackId: String,
    val fromPtsUs: Long,
    val toPtsUs: Long,
    val fromX: Double,
    val fromY: Double,
    val toX: Double,
    val toY: Double,
    val inverseDepth: Double? = 0.5,
    val staticSceneMembership: Boolean = true,
    val blurExtentPx: Double? = null,
    val appearanceCorrespondenceAmbiguous: Boolean = false,
)

internal object WorldStateSyntheticFixture {
    fun handoff(specs: List<WorldTrackSpec> = defaultSpecs()): CameraPerceptionHandoff {
        val root = Files.createTempDirectory("world-state-fixture").toFile()
        val event = File(root, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct())) }
        var context = LateGateSourceReader.admit(event).lineageContext
        val motion = motion(root, specs); val calibration = calibration(root); val clock = clock(root)
        listOf(motion, calibration, clock).forEach { file ->
            context = context.withEvidence(TypedEvidenceAdmission.admit(file, SyntheticLineageEvidence.SESSION, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST))
        }
        val product = CameraLineageExecutor.executeInverse(context, CameraInverseLineageRequest("world_motion", "world_calibration", "world_clock",
            purpose = LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST))
        return CameraPerceptionHandoffFactory.fromAcceptedProduct(product)
    }

    fun defaultSpecs(): List<WorldTrackSpec> = listOf(
        WorldTrackSpec("a0", "track_a", 0, 40_000, 120.0, 180.0, 122.0, 180.0, 0.25),
        WorldTrackSpec("a1", "track_a", 50_000, 90_000, 122.5, 180.0, 124.5, 180.0, 0.25),
        WorldTrackSpec("b0", "track_b", 0, 40_000, 420.0, 260.0, 418.0, 260.0, 0.75),
        WorldTrackSpec("b1", "track_b", 50_000, 90_000, 417.5, 260.0, 415.5, 260.0, 0.75),
        WorldTrackSpec("scene0", "track_scene", 0, 40_000, 250.0, 100.0, 250.0, 100.0, 0.4),
        WorldTrackSpec("scene1", "track_scene", 50_000, 90_000, 250.0, 100.0, 250.0, 100.0, 0.4),
    )

    fun configuration(maximum: Int = 32, topologies: Int = 8, minimumObservations: Int = 1, gapUs: Long = 500_000) =
        WorldStateConfiguration(maximum, topologies, minimumObservations, gapUs, 9.210340371976184, 10_000)

    private fun motion(root: File, specs: List<WorldTrackSpec>): File {
        val rows = JSONArray(); val pts = mutableSetOf<Long>()
        specs.forEach { spec ->
            pts += spec.fromPtsUs; pts += spec.toPtsUs
            rows.put(JSONObject().put("observation_id", spec.observationId).put("track_fragment_id", spec.trackId)
                .put("dx_px", spec.toX - spec.fromX).put("dy_px", spec.toY - spec.fromY).put("standard_deviation_px", 0.5)
                .put("from_x_px", spec.fromX).put("from_y_px", spec.fromY).put("to_x_px", spec.toX).put("to_y_px", spec.toY)
                .put("from_presentation_time_us", spec.fromPtsUs).put("to_presentation_time_us", spec.toPtsUs)
                .put("from_sensor_row", spec.fromY).put("to_sensor_row", spec.toY)
                .put("relative_inverse_depth", spec.inverseDepth ?: JSONObject.NULL).put("inverse_depth_is_metric", false)
                .put("selected_as_background_under_hypothesis", spec.staticSceneMembership)
                .put("dependency_group_ids", listOf("dep_tracks", "dep_frame")).put("lineage_node_ids", listOf("gate2_index:g2"))
                .put("blur_extent_px", spec.blurExtentPx ?: JSONObject.NULL)
                .put("appearance_correspondence_ambiguous", spec.appearanceCorrespondenceAmbiguous))
        }
        val dimension = specs.size * 2
        val covariance = List(dimension) { row -> List(dimension) { column -> when {
            row == column -> 0.25
            row / 2 == column / 2 -> 0.02
            else -> 0.0
        } } }
        val payload = JSONObject().put("inverse_payload_version", 2).put("camera_configuration_id", "wide_640x480")
            .put("observations", rows).put("presentation_times_us", pts.sorted())
            .put("joint_localization_covariance", JSONObject().put("covariance_unit", "pixel_squared")
                .put("component_ids", specs.flatMap { listOf("${it.observationId}:du_px", "${it.observationId}:dv_px") })
                .put("matrix", covariance).put("dependency_group_ids", listOf("dep_covariance", "dep_tracks", "dep_frame")))
            .put("rolling_shutter_exposure_state", JSONObject().put("readout_knowledge", "CALIBRATED").put("exposure_knowledge", "CALIBRATED")
                .put("rolling_shutter_skew_us", 0).put("active_array_height_rows", 480).put("exposure_duration_us", 8_000))
            .put("stabilization_knowledge", "KNOWN_NONE")
        return write(root, "world_motion", EvidenceArtifactKind.CAMERA_MOTION_FIELD, "wide", "pixel", "camera_sensor_pixel", "camera_clock",
            listOf("dep_tracks", "dep_frame", "dep_covariance"), payload)
    }
    private fun calibration(root: File) = write(root, "world_calibration", EvidenceArtifactKind.CAMERA_CALIBRATION, "wide", null, "camera_sensor_pixel", null,
        listOf("dep_calibration"), JSONObject().put("camera_configuration_id", "wide_640x480").put("image_width_px", 640).put("image_height_px", 480)
            .put("intrinsics_knowledge", "CALIBRATED").put("distortion_knowledge", "CALIBRATED")
            .put("intrinsics", JSONObject().put("fx_px", 500.0).put("fy_px", 500.0).put("cx_px", 320.0).put("cy_px", 240.0))
            .put("distortion", JSONArray(listOf(0.0, 0.0, 0.0, 0.0, 0.0))))
    private fun clock(root: File) = write(root, "world_clock", EvidenceArtifactKind.CLOCK_RELATION, null, "second", null, "camera_clock", listOf("dep_clock"),
        JSONObject().put("relation_state", "DOCUMENTED_COMPARABLE").put("numeric_mapping_admitted", true)
            .put("offset_seconds", 0.0).put("drift_fraction", 0.0), "gate2_mp4_pts_us")
    private fun write(root: File, id: String, kind: EvidenceArtifactKind, cameraId: String?, unit: String?, frame: String?, sourceClock: String?, dependencies: List<String>, payload: JSONObject, targetClock: String? = null): File {
        val artifact = TypedEvidenceArtifact(id, kind, SyntheticLineageEvidence.SESSION, cameraId, "synthetic_world_state", 0, 2_000_000, emptyList(), emptyList(), listOf("gate2_index:g2"),
            unit, frame, sourceClock, targetClock, 0.5, unit, "independent_world_state_fixture", "TEST_ONLY_NOT_PHYSICAL", dependencies,
            EvidenceClass.SYNTHETIC_TEST, "SYNTHETICALLY_VERIFIED", payload.toString())
        return File(root, "$id.json").also { it.writeText(TypedEvidenceCodec.encode(artifact)) }
    }
}
