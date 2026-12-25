package org.framechanics.app.production

/**
 * Pure post-return lifecycle contract for the invocable campaign wrapper.
 * Scientific milestone eligibility is evidence-report content, not transport success.
 */
internal object ProductionRawLikeExecutableOutcomeContract {
    enum class RequestedAction { NO_ACTION, PRECHECK, EXECUTE_FROZEN_CAMPAIGN, OTHER }

    data class TypedOutcome(
        val code: String,
        val binding: String? = null,
        val implementation: String? = null,
        val surfaceInvokable: Boolean = false,
        val exposureStarted: Boolean = false,
    )

    data class TerminalEvidence(
        val runId: String?,
        val lifecycle: String?,
        val terminalReportPath: String?,
        val terminalReportPresent: Boolean,
        val scientificMilestoneEligible: Boolean?,
        val recordedScientificFailures: Int?,
    )

    data class EvidenceObservation(val evidenceCreated: Boolean, val terminal: TerminalEvidence? = null)
    data class Validation(val valid: Boolean, val reason: String)

    fun requestedAction(raw: String?): RequestedAction = when (raw) {
        null, "" -> RequestedAction.NO_ACTION
        ProductionRawLikeCampaignExecutableRuntime.PRECHECK -> RequestedAction.PRECHECK
        ProductionRawLikeCampaignExecutableRuntime.EXECUTE -> RequestedAction.EXECUTE_FROZEN_CAMPAIGN
        else -> RequestedAction.OTHER
    }

    fun fromRuntime(outcome: ProductionRawLikeCampaignExecutableRuntime.Outcome) = TypedOutcome(
        code = outcome.code,
        binding = outcome.binding,
        implementation = outcome.implementation,
        surfaceInvokable = outcome.surfaceInvokable,
        exposureStarted = outcome.exposureStarted,
    )

    fun validate(action: RequestedAction, outcome: TypedOutcome, evidence: EvidenceObservation): Validation {
        if (!outcome.surfaceInvokable) return invalid("SURFACE_NOT_INVOKABLE")
        return when (action) {
            RequestedAction.NO_ACTION -> preExposure(outcome, evidence, setOf("PRE_EXPOSURE_NO_ACTION"))
            RequestedAction.PRECHECK -> {
                val base = preExposure(outcome, evidence, setOf("PRECHECK_COMPLETE"))
                when {
                    !base.valid -> base
                    outcome.binding != ProductionRawLikeAndroidExecutionAdapter.EXECUTION_BINDING_COMPLETE -> invalid("PRECHECK_BINDING_INCOMPLETE")
                    outcome.implementation != ProductionRawLikeAndroidExecutionAdapter.EXECUTION_IMPLEMENTATION_COMPLETE -> invalid("PRECHECK_IMPLEMENTATION_INCOMPLETE")
                    else -> valid("PRECHECK_COMPLETE_NO_EXPOSURE")
                }
            }
            RequestedAction.OTHER -> preExposure(outcome, evidence, PRE_EXPOSURE_REFUSALS)
            RequestedAction.EXECUTE_FROZEN_CAMPAIGN -> execute(outcome, evidence)
        }
    }

    private fun execute(outcome: TypedOutcome, evidence: EvidenceObservation): Validation = when (outcome.code) {
        in PRE_EXPOSURE_REFUSALS -> preExposure(outcome, evidence, PRE_EXPOSURE_REFUSALS)
        "EXECUTION_TERMINAL" -> {
            if (!outcome.exposureStarted) invalid("TERMINAL_EXECUTION_MISSING_EXPOSURE")
            else if (!evidence.evidenceCreated) invalid("TERMINAL_EXECUTION_EVIDENCE_MISSING")
            else terminalEvidence(evidence.terminal)
        }
        else -> invalid("EXECUTE_OUTCOME_NOT_TYPED")
    }

    private fun preExposure(outcome: TypedOutcome, evidence: EvidenceObservation, allowedCodes: Set<String>): Validation = when {
        outcome.code !in allowedCodes -> invalid("UNEXPECTED_PRE_EXPOSURE_OUTCOME")
        outcome.exposureStarted -> invalid("PRE_EXPOSURE_OUTCOME_EXPOSED")
        evidence.evidenceCreated -> invalid("PRE_EXPOSURE_EVIDENCE_CREATED")
        else -> valid("PRE_EXPOSURE_CONTRACT_COHERENT")
    }

    private fun terminalEvidence(evidence: TerminalEvidence?): Validation = when {
        evidence == null -> invalid("TERMINAL_EVIDENCE_MISSING")
        evidence.runId.isNullOrBlank() -> invalid("TERMINAL_RUN_ID_MISSING")
        evidence.lifecycle != "TERMINAL" -> invalid("TERMINAL_LIFECYCLE_MISSING")
        evidence.terminalReportPath.isNullOrBlank() -> invalid("TERMINAL_REPORT_PATH_MISSING")
        !evidence.terminalReportPresent -> invalid("TERMINAL_REPORT_MISSING")
        // Eligibility/failure count intentionally do not participate: scientific outcome is report content.
        else -> valid("EXECUTION_TERMINAL_LIFECYCLE_COHERENT")
    }

    private fun valid(reason: String) = Validation(true, reason)
    private fun invalid(reason: String) = Validation(false, reason)

    private val PRE_EXPOSURE_REFUSALS = setOf(
        "EXECUTION_ACTION_REJECTED",
        "EXECUTION_AUTHORIZATION_REQUIRED",
        "EXECUTION_AUTHORIZATION_REJECTED",
    )
}
