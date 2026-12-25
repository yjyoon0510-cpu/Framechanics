package org.framechanics.app.result

import java.io.File

/**
 * Product boundary for a finalized local capture. It admits only raw-session
 * evidence and leaves the scientific pipeline and its refusal rules unchanged.
 */
data class ProductSubmitPresentation(
    val headline: String,
    val detail: String,
    val persistedAudit: Boolean,
)

class ProductSubmitController(
    private val executor: SubmitSafeScientificExecutor = SubmitSafeScientificExecutor.production(),
) {
    fun submit(sessionDirectory: File): ProductSubmitPresentation {
        val configuration = productConfiguration()
        val admission = try {
            SubmitScientificExecutionAdmission.admit(
                sessionDirectory,
                ScientificExecutionPurpose.PHYSICAL_INFERENCE,
                configuration,
            )
        } catch (error: Throwable) {
            return ProductSubmitPresentation(
                "Analysis could not start",
                "The recording was preserved, but its local evidence could not be read safely (${error.javaClass.simpleName}).",
                false,
            )
        }
        if (admission is SubmitScientificAdmission.Rejected) {
            return ProductSubmitPresentation(
                "Analysis refused",
                "The recording was preserved. Its evidence cannot be analyzed safely: ${plainReason(admission.reason)}.",
                false,
            )
        }

        val request = (admission as SubmitScientificAdmission.Accepted).request
        val boundedExecutor = if (requiresOnDeviceVisualRefusal(request)) {
            onDeviceVisualBudgetExecutor(request)
        } else {
            executor
        }
        val result = boundedExecutor.executeAndPersist(
            request,
            ScientificDerivedStore(File(requireNotNull(sessionDirectory.parentFile), "derived_scientific")),
        )
        return present(result)
    }

    companion object {
        /** Product wiring is versioned separately; the frozen scientific algorithms are unchanged. */
        fun productConfiguration() = ScientificPipelineConfiguration(
            configurationVersion = "product_submit_p1_2026_09_27",
            gateAlgorithmVersions = (1..8).associate { gate ->
                "gate$gate" to "production-source-unchanged_product-p1"
            },
        )

        /**
         * The Nokia C300 product capture established that the full Gate 3 sparse tracker is not
         * responsive for long, high-resolution recordings. This is a product resource boundary,
         * not a scientific downsampling rule: the raw session is retained and no partial visual
         * inference is exposed when it applies.
         */
        internal fun requiresOnDeviceVisualRefusal(request: SubmitScientificExecutionRequest): Boolean =
            request.admittedSession.manifest.video.captureResultCount > MAXIMUM_ON_DEVICE_CAPTURE_RESULTS

        private fun onDeviceVisualBudgetExecutor(request: SubmitScientificExecutionRequest): SubmitSafeScientificExecutor =
            SubmitSafeScientificExecutor.analytic {
                CanonicalScientificPipelineRun(
                    listOf(
                        ScientificStagePropagation.record(
                            ScientificStageId.WORLD_STATE_GATE3,
                            ScientificStageStatus.RESOURCE_LIMITED,
                            ScientificFailureCategory.RESOURCE_LIMIT,
                            listOf("RECORDING_EXCEEDS_ON_DEVICE_VISUAL_ANALYSIS_BUDGET_RECORD_A_SHORTER_CLIP"),
                            "IMPLEMENTED",
                            pruning = ScientificPruningAccounting(
                                ScientificStageId.WORLD_STATE_GATE3,
                                request.admittedSession.manifest.video.captureResultCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                                0,
                                request.admittedSession.manifest.video.captureResultCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                                listOf("PRODUCT_ON_DEVICE_VISUAL_RESOURCE_BOUNDARY"),
                                "NO_VISUAL_SUBSAMPLE_ACCEPTED_AS_SCIENTIFIC_COVERAGE",
                                false,
                            ),
                        ),
                    ),
                    null,
                )
            }

        /**
         * Recovers only an integrity-verified, configuration-matching derived record.
         * A corrupt latest submitted session fails closed instead of falling back to an
         * older result that could be mistaken for the current recording.
         */
        fun restoreLatest(sessionsRoot: File): ProductSubmitPresentation? {
            val sessions = sessionsRoot.listFiles()
                ?.filter { it.isDirectory && it.name != "derived_scientific" }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            for (session in sessions) {
                val admission = runCatching {
                    SubmitScientificExecutionAdmission.admit(
                        session,
                        ScientificExecutionPurpose.PHYSICAL_INFERENCE,
                        productConfiguration(),
                    )
                }.getOrElse { error ->
                    return ProductSubmitPresentation(
                        "Saved analysis unavailable",
                        "The newest submitted recording could not be read safely (${error.javaClass.simpleName}).",
                        false,
                    )
                }
                if (admission is SubmitScientificAdmission.Rejected) {
                    return ProductSubmitPresentation(
                        "Saved analysis unavailable",
                        "The newest submitted recording cannot be verified: ${plainReason(admission.reason)}.",
                        false,
                    )
                }
                val request = (admission as SubmitScientificAdmission.Accepted).request
                val derivedRoot = File(requireNotNull(session.parentFile), "derived_scientific")
                val runRoot = File(File(File(File(derivedRoot, "scientific"), request.sessionId), request.cacheKey), "")
                if (!runRoot.isDirectory) continue
                val store = ScientificDerivedStore(derivedRoot)
                val runs = runRoot.listFiles()?.filter(File::isDirectory)?.sortedByDescending { it.lastModified() }.orEmpty()
                for (run in runs) {
                    when (val read = store.readFinal(run, request)) {
                        is ScientificCacheRead.Hit -> {
                            val trace = read.bundle.executionTrace ?: return ProductSubmitPresentation(
                                "Saved analysis unavailable",
                                "The saved result has no verified execution trace.",
                                false,
                            )
                            return present(PersistedSubmitScientificExecution(
                                SubmitScientificExecutionResult(trace, read.bundle, true, listOf("RESTORED_VERIFIED_RESULT")),
                                File(run, "scientific_result.json"), read,
                            ))
                        }
                        is ScientificCacheRead.Rejected -> return ProductSubmitPresentation(
                            "Saved analysis unavailable",
                            "The saved result failed integrity verification: ${plainReason(read.reason)}.",
                            false,
                        )
                        is ScientificCacheRead.Miss -> Unit
                    }
                    when (val traceRead = store.readFinalTrace(run, request)) {
                        is ScientificTraceCacheRead.Hit -> return present(PersistedSubmitScientificExecution(
                            SubmitScientificExecutionResult(traceRead.trace, null, false, listOf("RESTORED_VERIFIED_TRACE")),
                            null,
                            null,
                            File(run, "scientific_execution_trace.json"),
                            traceRead,
                        ))
                        is ScientificTraceCacheRead.Rejected -> return ProductSubmitPresentation(
                            "Saved analysis unavailable",
                            "The saved analysis trace failed integrity verification: ${plainReason(traceRead.reason)}.",
                            false,
                        )
                        is ScientificTraceCacheRead.Miss -> Unit
                    }
                }
            }
            return null
        }

        internal fun present(result: PersistedSubmitScientificExecution): ProductSubmitPresentation {
            val bundle = result.result.bundle
            if (bundle != null && result.finalProductFile != null && result.cacheRead is ScientificCacheRead.Hit) {
                val summary = bundle.deterministicSummary.firstOrNull()
                    ?: "A lineage-bound scientific result was saved locally."
                return ProductSubmitPresentation("Analysis complete", summary, true)
            }

            val trace = result.result.trace
            val refusal = trace.records.firstOrNull { record ->
                record.status in setOf(
                    ScientificStageStatus.NOT_IDENTIFIABLE,
                    ScientificStageStatus.INSUFFICIENT_DATA,
                    ScientificStageStatus.MODEL_INADEQUATE,
                    ScientificStageStatus.REFUSED,
                    ScientificStageStatus.RESOURCE_LIMITED,
                )
            }
            val reason = refusal?.diagnostics?.firstOrNull()?.let(::plainReason)
                ?: "The available recording does not support a defensible physical measurement"
            val stored = result.finalTraceFile != null && result.traceCacheRead is ScientificTraceCacheRead.Hit
            return ProductSubmitPresentation(
                if (stored) "Analysis complete: no physical measurement reported" else "Analysis stopped safely",
                "$reason. Raw evidence was preserved${if (stored) " and a local audit trace was saved" else ""}.",
                stored,
            )
        }

        internal fun plainReason(value: String): String = value
            .replace('_', ' ')
            .lowercase()
            .replaceFirstChar { character -> character.titlecase() }

        private const val MAXIMUM_ON_DEVICE_CAPTURE_RESULTS = 240L
    }
}
