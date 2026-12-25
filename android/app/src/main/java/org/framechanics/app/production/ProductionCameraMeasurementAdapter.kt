package org.framechanics.app.production

import org.framechanics.app.camera.CameraInverseLineageRequest
import org.framechanics.app.camera.CameraLineageExecutor
import org.framechanics.app.camera.CameraPerceptionHandoffFactory
import org.framechanics.app.gate2.contract.ObservationIndex
import org.framechanics.app.gate3.contract.AnonymousBodyObservationProduct
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate2.ingest.AdmittedGate1Session
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.ScientificLineageAdmission
import org.framechanics.app.worldstate.WorldStateConfiguration
import org.framechanics.app.worldstate.WorldStateLineageExecutor
import java.io.File

/**
 * Production bridge for evidence that is real but not yet sufficient for numeric local-v2 camera
 * inversion.  Its sole input route is the admitted raw session plus its Gate 2/3 derivatives.
 * It records the raw alternatives in diagnostics and sends a typed v2 nonnumeric result to the
 * frozen handoff.  It never maps Camera2 timestamps to PTS or converts an interval radius into a
 * Gaussian covariance.
 */
internal object ProductionCameraMeasurementAdapter {
    data class Result(
        val camera: org.framechanics.app.camera.LineageBoundCameraProduct,
        val world: org.framechanics.app.worldstate.LineageBoundWorldStateProduct,
        val diagnostics: List<String>,
    )

    fun execute(session: AdmittedGate1Session, index: ObservationIndex, evidence: ProductionRawEvidence, gate3: AnonymousBodyObservationProduct): Result {
        val dependencies = buildList {
            add("production_raw:${evidence.rawRootDigest.take(24)}")
            add("production_index:${evidence.observationIndexSha256.take(24)}")
            evidence.gate3ProductSha256?.let { add("production_gate3:$it") }
        }
        val rawContext = ScientificLineageAdmission.fromProductionRaw(
            session.manifest.sessionId, session.manifestSha256, evidence.observationIndexSha256,
            requireNotNull(evidence.gate3ProductSha256), gate3.algorithmId, gate3.algorithmVersion,
            gate3.validationStatus.name, dependencies,
        )
        val typed = ProductionTypedCameraEvidence.bind(index, rawContext,
            File(requireNotNull(session.sessionDirectory.parentFile), "derived_scientific/typed_camera_evidence/${evidence.observationIndexSha256}"))
        val context = typed.context
        val diagnostics = buildList {
            add("CAMERA2_MP4_ASSOCIATION_${index.cameraMp4Association.status.name}_RETAINED")
            add("CAMERA2_MP4_IDENTIFIABILITY_${index.cameraMp4Association.identifiability.name}")
            add("CAMERA2_MP4_CANDIDATE_COUNT_${index.cameraMp4Association.candidates.size}")
            add("CAMERA2_MP4_ADMISSIBLE_CANDIDATE_COUNT_${index.cameraMp4Association.admissibleCandidateCount}")
            add("CAMERA2_MP4_HYPOTHESIS_COVERAGE_${index.cameraMp4Association.hypothesisCoverageStatus.name}")
            if (index.cameraMp4Association.hypothesisCoverageStatus.name == "INCOMPLETE_HYPOTHESIS_COVERAGE") {
                add("CAMERA2_MP4_RESOURCE_LIMITED_RETAINED_ALTERNATIVES_NOT_EXHAUSTIVE")
            }
            add("TYPED_CLOCK_ARTIFACT_COUNT_${typed.clockIds.size}")
            typed.associationId?.let { add("TYPED_ASSOCIATION_ARTIFACT_ADMITTED") }
            typed.calibrationId?.let { add("TYPED_CALIBRATION_ARTIFACT_ADMITTED") }
            index.clockRelations.forEach { add("CLOCK_${it.leftClockDomainId}_${it.rightClockDomainId}_${it.state.name}_NOT_PROMOTED") }
            if (index.camera == null) add("CAMERA2_METADATA_MISSING")
            else {
                add("CAMERA2_METADATA_RETAINED_NO_DEFAULT_INTRINSICS")
                if (index.camera.rollingShutterSkewMaxNanos == null) add("ROLLING_SHUTTER_TIMING_UNKNOWN")
            }
            if (index.sensors.isNotEmpty()) add("IMU_RETAINED_NOT_FUSED_WITHOUT_VIDEO_IMU_CLOCK_ASSOCIATION")
            if (gate3.tracklets.any { it.weightSemantics == Gate3WeightSemantics.RELATIVE_SCORE }) add("ANONYMOUS_IDENTITY_SCORES_REMAIN_RELATIVE")
            add("GATE3_LOCALIZATION_INTERVALS_NOT_CONVERTED_TO_COVARIANCE")
        }
        // Missing typed numeric motion/calibration/clock evidence intentionally produces the
        // lineage-bound v2 INSUFFICIENT_DATA result, not a legacy failure envelope.
        val camera = CameraLineageExecutor.executeInverse(context, CameraInverseLineageRequest(
            "production_motion_requires_calibrated_covariance", "production_calibration_requires_admitted_intrinsics",
            "production_clock_requires_admissible_mapping", purpose = LineageAdmissionPurpose.PHYSICAL_INFERENCE,
        ))
        val handoff = CameraPerceptionHandoffFactory.fromAcceptedProduct(camera)
        val world = WorldStateLineageExecutor.execute(handoff, WorldStateConfiguration(
            maximumWorldHypotheses = 32, maximumIdentityTopologiesPerCamera = 16,
            minimumObservationsPerTrackFragment = 3, maximumReconnectionGapUs = 500_000,
            associationSquaredMahalanobisLimit = 9.21, maximumWorkingObservations = 1_024,
        ))
        return Result(camera, world, diagnostics)
    }
}
