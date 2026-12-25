package org.framechanics.app.result

import org.framechanics.app.gate8.material.LineageBoundGeneralizedMassMaterialProduct
import org.framechanics.app.production.ProductionRawPipeline
import java.util.UUID

data class CanonicalScientificPipelineRun(
    val records: List<ScientificStageRecord>,
    val gate8Product: LineageBoundGeneralizedMassMaterialProduct?,
)

internal fun interface CanonicalScientificPipeline {
    fun execute(request: SubmitScientificExecutionRequest): CanonicalScientificPipelineRun
}

data class SubmitScientificExecutionResult(
    val trace: ScientificExecutionTrace,
    val bundle: ScientificResultBundle?,
    val finalizable: Boolean,
    val diagnostics: List<String>,
)

data class PersistedSubmitScientificExecution(
    val result: SubmitScientificExecutionResult,
    val finalProductFile: java.io.File?,
    val cacheRead: ScientificCacheRead?,
    val finalTraceFile: java.io.File? = null,
    val traceCacheRead: ScientificTraceCacheRead? = null,
)

object ScientificStagePropagation {
    private val canonicalOrder = ScientificStageId.entries
    private val optional = setOf(ScientificStageId.GATE6_ACOUSTICS, ScientificStageId.AUDIOVISUAL_ASSOCIATION,
        ScientificStageId.MODAL_VIBRATION, ScientificStageId.DERIVED_PERSISTENCE)

    fun trace(executionId: String, sessionId: String, supplied: List<ScientificStageRecord>): ScientificExecutionTrace {
        require(supplied.map { it.stage }.distinct().size == supplied.size) { "DUPLICATE_STAGE_RECORD" }
        val byStage = supplied.associateBy { it.stage }
        val records = canonicalOrder.map { stage -> byStage[stage] ?: absent(stage) }
        val categories = records.map { it.failureCategory }.filter { it != ScientificFailureCategory.NONE }.distinct()
        val incomplete = records.any { it.status == ScientificStageStatus.RESOURCE_LIMITED || it.pruning?.exhaustiveCoverageEstablished == false }
        val overall = when {
            records.any { it.failureCategory == ScientificFailureCategory.CORRUPT_EVIDENCE } -> ScientificStageStatus.REFUSED
            records.any { it.status == ScientificStageStatus.FAILED_IMPLEMENTATION } -> ScientificStageStatus.FAILED_IMPLEMENTATION
            incomplete -> ScientificStageStatus.RESOURCE_LIMITED
            records.any { it.status == ScientificStageStatus.MODEL_INADEQUATE } -> ScientificStageStatus.MODEL_INADEQUATE
            records.any { it.status in setOf(ScientificStageStatus.PARTIAL, ScientificStageStatus.NOT_IDENTIFIABLE,
                ScientificStageStatus.INSUFFICIENT_DATA, ScientificStageStatus.REFUSED) } -> ScientificStageStatus.PARTIAL
            records.filter { it.stage !in optional }.all { it.status in setOf(ScientificStageStatus.COMPLETE, ScientificStageStatus.ADMITTED, ScientificStageStatus.NOT_APPLICABLE) } -> ScientificStageStatus.COMPLETE
            else -> ScientificStageStatus.PARTIAL
        }
        return ScientificExecutionTrace(executionId, sessionId, records, overall, categories, incomplete,
            records.sumOf { it.resources.elapsedNanos }, records.maxOfOrNull { it.resources.estimatedPeakWorkingBytes } ?: 0)
    }

    fun record(stage: ScientificStageId, status: ScientificStageStatus, category: ScientificFailureCategory = ScientificFailureCategory.NONE,
        diagnostics: List<String> = emptyList(), validationStatus: String = "SYNTHETICALLY_VERIFIED",
        resources: ScientificStageResources = ScientificStageResources(), pruning: ScientificPruningAccounting? = null,
        sourceNodeIds: List<String> = emptyList(), resultNodeIds: List<String> = emptyList()) =
        ScientificStageRecord(stage, status, category, sourceNodeIds, resultNodeIds, diagnostics, validationStatus, resources, pruning)

    private fun absent(stage: ScientificStageId) = record(stage, ScientificStageStatus.NOT_STARTED,
        diagnostics = if (stage in optional) listOf("OPTIONAL_BRANCH_NOT_EXECUTED") else listOf("REQUIRED_STAGE_NOT_EXECUTED"), validationStatus = "UNVERIFIED")
}

class SubmitSafeScientificExecutor private constructor(private val pipeline: CanonicalScientificPipeline) {
    fun execute(request: SubmitScientificExecutionRequest): SubmitScientificExecutionResult {
        val readmission = SubmitScientificExecutionAdmission.admit(request.admittedSession.sessionDirectory, request.purpose, request.configuration)
        if (readmission !is SubmitScientificAdmission.Accepted || readmission.request.cacheKey != request.cacheKey ||
            readmission.request.rawRootDigest != request.rawRootDigest) {
            val record = ScientificStagePropagation.record(ScientificStageId.GATE1_ADMISSION, ScientificStageStatus.REFUSED,
                ScientificFailureCategory.CORRUPT_EVIDENCE, listOf("RAW_SESSION_CHANGED_AFTER_SUBMIT_ADMISSION"), "UNVERIFIED")
            val trace = ScientificStagePropagation.trace("execution_${UUID.randomUUID()}", request.sessionId, listOf(record))
            return SubmitScientificExecutionResult(trace, null, false, record.diagnostics)
        }
        val run = try { pipeline.execute(request) } catch (error: Throwable) {
            val record = ScientificStagePropagation.record(ScientificStageId.RESULT_COORDINATOR, ScientificStageStatus.FAILED_IMPLEMENTATION,
                ScientificFailureCategory.IMPLEMENTATION_FAILURE, listOf("CANONICAL_PIPELINE_EXCEPTION:${error.javaClass.simpleName}"), "UNVERIFIED")
            CanonicalScientificPipelineRun(listOf(record), null)
        }
        if (run.gate8Product != null && run.gate8Product.context.graph.sessionId != request.sessionId) {
            val record = ScientificStagePropagation.record(ScientificStageId.CONSISTENCY_AUDIT, ScientificStageStatus.REFUSED,
                ScientificFailureCategory.CORRUPT_EVIDENCE, listOf("CROSS_SESSION_SCIENTIFIC_PRODUCT_REFUSED"), "UNVERIFIED")
            val trace = ScientificStagePropagation.trace("execution_${UUID.randomUUID()}", request.sessionId, run.records + record)
            return SubmitScientificExecutionResult(trace, null, false, listOf("FINALIZATION_WITHHELD", "CROSS_SESSION_SCIENTIFIC_PRODUCT_REFUSED"))
        }
        var trace = ScientificStagePropagation.trace("execution_${UUID.randomUUID()}", request.sessionId, run.records)
        val bundle = run.gate8Product?.let { ScientificResultCoordinator.coordinate(it).copy(executionTrace = trace) }
        val finalizable = bundle != null && trace.overallStatus !in setOf(ScientificStageStatus.FAILED_IMPLEMENTATION, ScientificStageStatus.RESOURCE_LIMITED) &&
            trace.failureCategories.none { it == ScientificFailureCategory.CORRUPT_EVIDENCE || it == ScientificFailureCategory.IMPLEMENTATION_FAILURE }
        if (bundle != null && run.records.none { it.stage == ScientificStageId.RESULT_COORDINATOR }) {
            val records = run.records + ScientificStagePropagation.record(ScientificStageId.RESULT_COORDINATOR, ScientificStageStatus.COMPLETE,
                diagnostics = listOf("RESULT_AND_REFUSAL_AUDIT_COMPLETE"), resultNodeIds = listOf(bundle.sourceGate8RootNodeId))
            trace = ScientificStagePropagation.trace(trace.executionId, request.sessionId, records)
        }
        return SubmitScientificExecutionResult(trace, bundle?.copy(executionTrace = trace), finalizable,
            if (finalizable) listOf("FINALIZATION_ALLOWED") else listOf("FINALIZATION_WITHHELD", "NO_PARTIAL_SCIENTIFIC_PRODUCT_EXPOSED"))
    }

    fun executeAndPersist(request: SubmitScientificExecutionRequest, store: ScientificDerivedStore): PersistedSubmitScientificExecution {
        val executed = execute(request)
        if (!executed.finalizable || executed.bundle == null) return persistTerminalTrace(request, store, executed)
        return try {
            val run = store.createRun(request)
            val persistence = ScientificStagePropagation.record(ScientificStageId.DERIVED_PERSISTENCE, ScientificStageStatus.COMPLETE,
                diagnostics = listOf("DERIVED_ONLY_ATOMIC_FINALIZATION"), resultNodeIds = listOf(executed.bundle.sourceGate8RootNodeId))
            val records = executed.trace.records.filter { it.stage != ScientificStageId.DERIVED_PERSISTENCE } + persistence
            val trace = ScientificStagePropagation.trace(executed.trace.executionId, request.sessionId, records)
            val persistedResult = executed.copy(trace = trace, bundle = executed.bundle.copy(executionTrace = trace))
            val file = store.finalize(run, request, persistedResult)
            val read = store.readFinal(run.directory, request)
            require(read is ScientificCacheRead.Hit) { "FINAL_PRODUCT_FAILED_IMMEDIATE_INTEGRITY_READBACK" }
            PersistedSubmitScientificExecution(persistedResult, file, read)
        } catch (error: Throwable) {
            val failedRecord = ScientificStagePropagation.record(ScientificStageId.DERIVED_PERSISTENCE,
                ScientificStageStatus.FAILED_IMPLEMENTATION, ScientificFailureCategory.IMPLEMENTATION_FAILURE,
                listOf("DERIVED_FINALIZATION_FAILED:${error.javaClass.simpleName}"), "UNVERIFIED")
            val trace = ScientificStagePropagation.trace(executed.trace.executionId, request.sessionId,
                executed.trace.records.filter { it.stage != ScientificStageId.DERIVED_PERSISTENCE } + failedRecord)
            PersistedSubmitScientificExecution(SubmitScientificExecutionResult(trace, null, false,
                listOf("FINALIZATION_WITHHELD", "NO_PARTIAL_SCIENTIFIC_PRODUCT_EXPOSED")), null, null)
        }
    }

    private fun persistTerminalTrace(request: SubmitScientificExecutionRequest, store: ScientificDerivedStore,
        executed: SubmitScientificExecutionResult): PersistedSubmitScientificExecution = try {
        val run = store.createRun(request)
        val persistence = ScientificStagePropagation.record(ScientificStageId.DERIVED_PERSISTENCE, ScientificStageStatus.COMPLETE,
            diagnostics = listOf("DERIVED_ONLY_ATOMIC_TERMINAL_TRACE", "NO_PARTIAL_SCIENTIFIC_RESULT_SERIALIZED"))
        val trace = ScientificStagePropagation.trace(executed.trace.executionId, request.sessionId,
            executed.trace.records.filter { it.stage != ScientificStageId.DERIVED_PERSISTENCE } + persistence)
        val persisted = executed.copy(trace = trace, bundle = executed.bundle?.copy(executionTrace = trace),
            diagnostics = executed.diagnostics + "TERMINAL_TRACE_PERSISTED_NOT_A_SCIENTIFIC_RESULT")
        val file = store.finalizeTrace(run, request, trace)
        val read = store.readFinalTrace(run.directory, request)
        require(read is ScientificTraceCacheRead.Hit) { "TERMINAL_TRACE_FAILED_IMMEDIATE_INTEGRITY_READBACK" }
        PersistedSubmitScientificExecution(persisted, null, null, file, read)
    } catch (error: Throwable) {
        val failedRecord = ScientificStagePropagation.record(ScientificStageId.DERIVED_PERSISTENCE,
            ScientificStageStatus.FAILED_IMPLEMENTATION, ScientificFailureCategory.IMPLEMENTATION_FAILURE,
            listOf("DERIVED_TERMINAL_TRACE_FINALIZATION_FAILED:${error.javaClass.simpleName}"), "UNVERIFIED")
        val trace = ScientificStagePropagation.trace(executed.trace.executionId, request.sessionId,
            executed.trace.records.filter { it.stage != ScientificStageId.DERIVED_PERSISTENCE } + failedRecord)
        PersistedSubmitScientificExecution(SubmitScientificExecutionResult(trace, null, false,
            listOf("FINALIZATION_WITHHELD", "TERMINAL_TRACE_PERSISTENCE_FAILED")), null, null)
    }

    companion object {
        /** Product callers submit only finalized raw sessions; the production bridge admits no intermediate scientific inputs. */
        fun production(): SubmitSafeScientificExecutor = SubmitSafeScientificExecutor(CanonicalScientificPipeline(ProductionRawPipeline::execute))

        internal fun analytic(pipeline: CanonicalScientificPipeline): SubmitSafeScientificExecutor = SubmitSafeScientificExecutor(pipeline)
    }
}
