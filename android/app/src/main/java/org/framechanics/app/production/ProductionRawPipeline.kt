package org.framechanics.app.production

import org.framechanics.app.gate2.Gate2IndexingResult
import org.framechanics.app.gate2.Gate2ObservationIndexer
import org.framechanics.app.gate2.media.AndroidMediaExtractorSampleSource
import org.framechanics.app.gate2.media.AndroidStrategicDecodeValidator
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.framechanics.app.gate3.Gate3AnalysisResult
import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.framechanics.app.gate3.storage.Gate3DerivedStore
import org.framechanics.app.gate4.worldstate.GeneralizedEventConfiguration
import org.framechanics.app.gate4.worldstate.GeneralizedEventLineageExecutor
import org.framechanics.app.gate4.worldstate.GeneralizedGate4ToGate5HandoffFactory
import org.framechanics.app.gate4.worldstate.WorldStateEventInputAdmission
import org.framechanics.app.result.CanonicalScientificPipelineRun
import org.framechanics.app.result.ScientificExecutionPurpose
import org.framechanics.app.result.ScientificFailureCategory
import org.framechanics.app.result.ScientificStageId
import org.framechanics.app.result.ScientificStagePropagation
import org.framechanics.app.result.ScientificStageResources
import org.framechanics.app.result.ScientificStageStatus
import org.framechanics.app.result.ScientificResourceBudget
import org.framechanics.app.result.SubmitScientificExecutionRequest
import org.framechanics.app.worldstate.LineageBoundWorldStateProduct
import org.framechanics.app.worldstate.WorldStateToGate4HandoffFactory
import java.io.File

/**
 * Production-only bridge from an admitted raw Android session. It intentionally stops at the
 * first unsupported evidence boundary: current frozen camera/Gate 4–8 contracts require typed
 * calibrated relations that raw capture does not establish by itself. The stop is scientific
 * refusal, never a synthetic fallback or caller-supplied late-gate input.
 */
internal object ProductionRawPipeline {
    fun execute(request: SubmitScientificExecutionRequest): CanonicalScientificPipelineRun {
        val session = request.admittedSession
        val derivedRoot = File(requireNotNull(session.sessionDirectory.parentFile), "derived_scientific")
        val gate2 = Gate2ObservationIndexer(
            Gate2DerivedStore(derivedRoot),
            AndroidMediaExtractorSampleSource(),
            AndroidStrategicDecodeValidator(),
        ).index(session.sessionDirectory)
        if (gate2 is Gate2IndexingResult.Failure) {
            return CanonicalScientificPipelineRun(
                listOf(ScientificStagePropagation.record(
                    ScientificStageId.GATE2_INDEXING_TIMING,
                    ScientificStageStatus.REFUSED,
                    ScientificFailureCategory.CORRUPT_EVIDENCE,
                    listOf("RAW_INDEXING_ADMISSION_OR_MEDIA_FAILURE:${gate2.failure.code.name}"),
                    "IMPLEMENTED",
                )),
                null,
            )
        }
        gate2 as Gate2IndexingResult.Success
        val gate3 = Gate3AnonymousBodyAnalyzer(Gate3DerivedStore(derivedRoot)).analyze(
            session.sessionDirectory,
            gate2.run.runDirectory,
        )
        if (gate3 is Gate3AnalysisResult.Failure) {
            return CanonicalScientificPipelineRun(
                listOf(
                    ScientificStagePropagation.record(
                        ScientificStageId.GATE2_INDEXING_TIMING,
                        ScientificStageStatus.COMPLETE,
                        diagnostics = listOf("ACTUAL_MP4_PTS_INDEXED", "CAMERA2_MP4_ASSOCIATION_${gate2.observationIndex.cameraMp4Association.status.name}"),
                        validationStatus = "IMPLEMENTED",
                        resources = ScientificStageResources(decodedOrVisitedFrameCount = gate2.observationIndex.video?.sampleCount ?: 0L),
                        sourceNodeIds = listOf("gate1_manifest:${session.manifestSha256}"),
                        resultNodeIds = listOf("gate2_index:${ProductionRawEvidence.fromAdmitted(session, gate2.observationIndex, gate2.observationIndexFile).observationIndexSha256}"),
                    ),
                    ScientificStagePropagation.record(
                        ScientificStageId.WORLD_STATE_GATE3,
                        ScientificStageStatus.REFUSED,
                        ScientificFailureCategory.IMPLEMENTATION_FAILURE,
                        listOf("RAW_VISUAL_OBSERVATION_EXTRACTION_FAILED:${gate3.failure.code.name}"),
                        "IMPLEMENTED",
                    ),
                ),
                null,
            )
        }
        gate3 as Gate3AnalysisResult.Success
        val evidence = ProductionRawEvidence.fromAdmitted(session, gate2.observationIndex, gate2.observationIndexFile, gate3.product, gate3.productFile)
        val cameraWorld = ProductionCameraMeasurementAdapter.execute(session, gate2.observationIndex, evidence, gate3.product)
        val event = if (cameraWorld.world.status.name == "INSUFFICIENT_DATA") null
            else executeGeneralizedEvent(cameraWorld.world, request.configuration.resourceBudget)
        val mechanicsAdmission = event?.let(GeneralizedGate4ToGate5HandoffFactory::fromAcceptedProduct)
        val eventPerformance = event?.product?.performance
        return CanonicalScientificPipelineRun(
            listOf(
                ScientificStagePropagation.record(
                    ScientificStageId.GATE2_INDEXING_TIMING,
                    ScientificStageStatus.COMPLETE,
                    diagnostics = listOf(
                        "ACTUAL_MP4_PTS_INDEXED",
                        "NOMINAL_FPS_NOT_USED_AS_PHYSICAL_TIME",
                        "CAMERA2_MP4_ASSOCIATION_${evidence.cameraMp4AssociationStatus}",
                        "CAMERA2_MP4_HYPOTHESIS_COVERAGE_${gate2.observationIndex.cameraMp4Association.hypothesisCoverageStatus.name}",
                        "CLOCK_DOMAINS_RETAINED_SEPARATELY",
                        "PCM_AND_IMU_RAW_EVIDENCE_RETAINED",
                    ),
                    validationStatus = "IMPLEMENTED",
                    resources = ScientificStageResources(
                        decodedOrVisitedFrameCount = evidence.videoSampleCount,
                        pcmFrameCount = evidence.audioFramesCaptured,
                    ),
                    sourceNodeIds = listOf("gate1_manifest:${evidence.manifestSha256}"),
                    resultNodeIds = listOf("raw_evidence:${evidence.observationIndexSha256}"),
                ),
                ScientificStagePropagation.record(
                    ScientificStageId.CAMERA_HYPOTHESES,
                    ScientificStageStatus.NOT_IDENTIFIABLE,
                    ScientificFailureCategory.NOT_IDENTIFIABLE,
                    cameraWorld.diagnostics + cameraWorld.camera.diagnostics + "NO_CAMERA_POSE_OR_SYNCHRONIZATION_FABRICATED",
                    "IMPLEMENTED",
                    resources = ScientificStageResources(cameraHypothesisCount = evidence.cameraMp4AssociationCandidates.size),
                    sourceNodeIds = listOf("raw_evidence:${evidence.observationIndexSha256}"),
                    resultNodeIds = listOf(cameraWorld.camera.resultNodeId),
                ),
                ScientificStagePropagation.record(
                    ScientificStageId.WORLD_STATE_GATE3,
                    ScientificStageStatus.COMPLETE,
                    diagnostics = listOf(
                        "ANONYMOUS_OPEN_COUNT_OBSERVATIONS_EXTRACTED",
                        "CAMERA_CONDITIONED_WORLD_HANDOFF_EXECUTED_WITH_NONNUMERIC_CAMERA_RESULT",
                    ) + cameraWorld.world.diagnostics,
                    validationStatus = "IMPLEMENTED",
                    resources = ScientificStageResources(
                        decodedOrVisitedFrameCount = gate3.product.performance.decodedFrameCount.toLong(),
                        worldHypothesisCount = gate3.product.globalIdentityHypotheses.size,
                        estimatedPeakWorkingBytes = gate3.product.performance.maximumEstimatedScratchBytes,
                    ),
                    sourceNodeIds = listOf("raw_evidence:${evidence.observationIndexSha256}"),
                    resultNodeIds = listOf(cameraWorld.world.resultNodeId),
                ),
                ScientificStagePropagation.record(
                    ScientificStageId.GATE4_EVENT_CAUSE,
                    when (event?.status?.name) {
                        "MODEL_INADEQUATE" -> ScientificStageStatus.MODEL_INADEQUATE
                        "INSUFFICIENT_DATA" -> ScientificStageStatus.INSUFFICIENT_DATA
                        "NOT_IDENTIFIABLE" -> ScientificStageStatus.NOT_IDENTIFIABLE
                        null -> ScientificStageStatus.INSUFFICIENT_DATA
                        else -> ScientificStageStatus.COMPLETE
                    },
                    when (event?.status?.name) {
                        "MODEL_INADEQUATE" -> ScientificFailureCategory.MODEL_INADEQUACY
                        "INSUFFICIENT_DATA" -> ScientificFailureCategory.INSUFFICIENT_DATA
                        "NOT_IDENTIFIABLE" -> ScientificFailureCategory.NOT_IDENTIFIABLE
                        null -> ScientificFailureCategory.INSUFFICIENT_DATA
                        else -> ScientificFailureCategory.NONE
                    },
                    if (event == null) listOf("WORLD_STATE_INSUFFICIENT_DATA", "EVENT_INFERENCE_NOT_ADMITTED_WITHOUT_RETAINED_WORLD_ALTERNATIVE")
                    else listOf("WORLD_STATE_${cameraWorld.world.status.name}", "GENERALIZED_EVENT_CAUSE_MIXTURE_EXECUTED", "NO_EVENT_AND_NONPHYSICAL_ALTERNATIVES_RETAINED") + event.diagnostics,
                    event?.product?.validationStatus ?: "IMPLEMENTED",
                    ScientificStageResources(
                        eventHypothesisCount = eventPerformance?.retainedEventHypothesisCount ?: 0,
                        estimatedPeakWorkingBytes = eventPerformance?.estimatedStateBytes ?: 0,
                        elapsedNanos = eventPerformance?.runtimeNanos ?: 0,
                    ),
                    pruning = org.framechanics.app.result.ScientificPruningAccounting(
                        ScientificStageId.GATE4_EVENT_CAUSE,
                        eventPerformance?.generatedEventHypothesisCount ?: 0,
                        eventPerformance?.retainedEventHypothesisCount ?: 0,
                        eventPerformance?.prunedEventHypothesisCount ?: 0,
                        event?.product?.pruningRecords?.map { it.reason }?.distinct() ?: listOf("NO_RETAINED_WORLD_ALTERNATIVE"),
                        "RELATIVE_SCORE_NOT_PROBABILITY",
                        eventPerformance?.prunedEventHypothesisCount?.equals(0) ?: true,
                    ),
                    sourceNodeIds = listOf(cameraWorld.world.resultNodeId),
                    resultNodeIds = listOfNotNull(event?.resultNodeId),
                ),
                ScientificStagePropagation.record(
                    ScientificStageId.GATE5_MECHANICS,
                    ScientificStageStatus.REFUSED,
                    ScientificFailureCategory.SCIENTIFIC_REFUSAL,
                    listOf("NO_ADMISSIBLE_EVENT_CONTACT_AND_METRIC_KINEMATICS_EVIDENCE") +
                        (mechanicsAdmission?.mechanicsAdmissibility?.flatMap { it.refusalReasons }?.distinct()
                            ?: listOf("NO_EVENT_GRAPH_ADMITTED_FROM_INSUFFICIENT_WORLD_STATE")),
                    "IMPLEMENTED",
                    sourceNodeIds = listOfNotNull(event?.resultNodeId),
                ),
                ScientificStagePropagation.record(
                    ScientificStageId.GATE6_ACOUSTICS,
                    ScientificStageStatus.NOT_APPLICABLE,
                    diagnostics = listOf("RAW_PCM_TRANSPORT_RETAINED", "NO_MECHANICS_EVENT_BOUNDARY_FOR_ACOUSTIC_ASSOCIATION"),
                    validationStatus = "IMPLEMENTED",
                    resources = ScientificStageResources(pcmFrameCount = evidence.audioFramesCaptured),
                ),
                ScientificStagePropagation.record(
                    ScientificStageId.GATE7_GLOBAL,
                    ScientificStageStatus.REFUSED,
                    ScientificFailureCategory.SCIENTIFIC_REFUSAL,
                    listOf("NO_COMPLETE_FACTOR_DEPENDENCY_GRAPH_FROM_RAW_SESSION"),
                    "IMPLEMENTED",
                ),
                ScientificStagePropagation.record(
                    ScientificStageId.GATE8_MASS_MATERIAL,
                    ScientificStageStatus.REFUSED,
                    ScientificFailureCategory.NOT_IDENTIFIABLE,
                    listOf("NO_ABSOLUTE_MASS_OR_MATERIAL_RESULT_WITHOUT_ADMISSIBLE_GLOBAL_EVIDENCE"),
                    "IMPLEMENTED",
                ),
                ScientificStagePropagation.record(
                    ScientificStageId.CONSISTENCY_AUDIT,
                    ScientificStageStatus.COMPLETE,
                    diagnostics = listOf("RAW_ORIGIN_ONLY", "NO_CALLER_GENERATED_GATE_INPUT_ACCEPTED", "NO_SEMANTIC_OBJECT_CLASS_INPUT"),
                    validationStatus = "IMPLEMENTED",
                    sourceNodeIds = listOf("raw_evidence:${evidence.observationIndexSha256}"),
                ),
            ),
            null,
        )
    }

    internal fun executeGeneralizedEvent(world: LineageBoundWorldStateProduct, budget: ScientificResourceBudget) =
        GeneralizedEventLineageExecutor.execute(
            WorldStateEventInputAdmission.admit(WorldStateToGate4HandoffFactory.fromAcceptedProduct(world)),
            eventConfiguration(budget),
        )

    private fun eventConfiguration(budget: ScientificResourceBudget) = GeneralizedEventConfiguration(
        maximumEventHypotheses = budget.maximumEventHypotheses,
        maximumEventsPerWorldHypothesis = 8,
        minimumObservedVelocityStates = 2,
        changeSquaredMahalanobisLimit = 9.210340371976184,
        simultaneityToleranceUs = 50_000,
        maximumCandidateGapUs = 500_000,
        prolongedMinimumDurationUs = 120_000,
        maximumWorkingStates = 100_000,
    )
}
