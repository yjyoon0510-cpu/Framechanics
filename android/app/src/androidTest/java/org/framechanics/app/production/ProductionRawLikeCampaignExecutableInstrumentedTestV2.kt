package org.framechanics.app.production

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Directly invocable, action-aware successor to the v1.5-bound wrapper.
 * It validates lifecycle coherence only; scientific pass/fail remains in the terminal report.
 */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeCampaignExecutableInstrumentedTestV2 {
    @Test fun runtimeActionEntrypointV2() {
        invokeAndValidate(InstrumentationRegistry.getArguments())
    }

    @Test fun noActionContractIsSafe() {
        invokeAndValidate(Bundle())
        assertNoFutureCampaignEvidence()
    }

    @Test fun precheckContractIsSafe() {
        val outcome = invokeAndValidate(Bundle().apply {
            putString(ProductionRawLikeCampaignExecutableRuntime.ACTION_ARGUMENT, ProductionRawLikeCampaignExecutableRuntime.PRECHECK)
        })
        assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_BINDING_COMPLETE, outcome.binding)
        assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_IMPLEMENTATION_COMPLETE, outcome.implementation)
        assertNoFutureCampaignEvidence()
    }

    @Test fun syntheticExecuteTerminalAllowsScientificFailure() = assertValid(
        ProductionRawLikeExecutableOutcomeContract.RequestedAction.EXECUTE_FROZEN_CAMPAIGN,
        terminalOutcome(),
        terminalEvidence(milestoneEligible = false, failures = 2),
    )

    @Test fun syntheticExecuteTerminalAllowsScientificSuccess() = assertValid(
        ProductionRawLikeExecutableOutcomeContract.RequestedAction.EXECUTE_FROZEN_CAMPAIGN,
        terminalOutcome(),
        terminalEvidence(milestoneEligible = true, failures = 0),
    )

    @Test fun syntheticExecuteRefusalRemainsPreExposure() = assertValid(
        ProductionRawLikeExecutableOutcomeContract.RequestedAction.EXECUTE_FROZEN_CAMPAIGN,
        typedOutcome("EXECUTION_AUTHORIZATION_REJECTED"),
        ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(false),
    )

    @Test fun exposedExecuteRefusalContradictionIsRejected() = assertInvalid(
        ProductionRawLikeExecutableOutcomeContract.RequestedAction.EXECUTE_FROZEN_CAMPAIGN,
        typedOutcome("EXECUTION_AUTHORIZATION_REJECTED", exposureStarted = true),
        ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(false),
    )

    @Test fun precheckExposureContradictionIsRejected() = assertInvalid(
        ProductionRawLikeExecutableOutcomeContract.RequestedAction.PRECHECK,
        typedOutcome("PRECHECK_COMPLETE", exposureStarted = true, binding = ProductionRawLikeAndroidExecutionAdapter.EXECUTION_BINDING_COMPLETE, implementation = ProductionRawLikeAndroidExecutionAdapter.EXECUTION_IMPLEMENTATION_COMPLETE),
        ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(false),
    )

    @Test fun noActionExposureContradictionIsRejected() = assertInvalid(
        ProductionRawLikeExecutableOutcomeContract.RequestedAction.NO_ACTION,
        typedOutcome("PRE_EXPOSURE_NO_ACTION", exposureStarted = true),
        ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(false),
    )

    @Test fun terminalWithoutExposureIsRejected() = assertInvalid(
        ProductionRawLikeExecutableOutcomeContract.RequestedAction.EXECUTE_FROZEN_CAMPAIGN,
        terminalOutcome(exposureStarted = false),
        terminalEvidence(),
    )

    @Test fun terminalWithoutRunIdentityIsRejected() = assertInvalid(
        ProductionRawLikeExecutableOutcomeContract.RequestedAction.EXECUTE_FROZEN_CAMPAIGN,
        terminalOutcome(),
        terminalEvidence(runId = ""),
    )

    private fun invokeAndValidate(arguments: Bundle): ProductionRawLikeCampaignExecutableRuntime.Outcome {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val action = ProductionRawLikeExecutableOutcomeContract.requestedAction(arguments.getString(ProductionRawLikeCampaignExecutableRuntime.ACTION_ARGUMENT))
        val outcome = ProductionRawLikeCampaignExecutableRuntime.invoke(context, arguments)
        val validation = ProductionRawLikeExecutableOutcomeContract.validate(action, ProductionRawLikeExecutableOutcomeContract.fromRuntime(outcome), observeEvidence(context, arguments, action))
        assertTrue(validation.reason, validation.valid)
        return outcome
    }

    private fun observeEvidence(context: android.content.Context, arguments: Bundle, action: ProductionRawLikeExecutableOutcomeContract.RequestedAction): ProductionRawLikeExecutableOutcomeContract.EvidenceObservation {
        if (action != ProductionRawLikeExecutableOutcomeContract.RequestedAction.EXECUTE_FROZEN_CAMPAIGN) return ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(false)
        val campaignId = arguments.getString(ProductionRawLikeCampaignExecutableRuntime.CAMPAIGN_ID_ARGUMENT)
        val runId = arguments.getString(ProductionRawLikeCampaignExecutableRuntime.RUN_ID_ARGUMENT)
        if (campaignId.isNullOrBlank() || runId.isNullOrBlank()) return ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(false)
        val runDirectory = File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/$campaignId/$runId")
        val stateFile = File(runDirectory, "run_state.json")
        if (!stateFile.isFile) return ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(false)
        val state = JSONObject(stateFile.readText())
        val reportPath = if (state.isNull("terminal_report_path")) null else state.getString("terminal_report_path")
        val report = reportPath?.let(::File)
        return ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(
            evidenceCreated = true,
            terminal = ProductionRawLikeExecutableOutcomeContract.TerminalEvidence(
                runId = if (state.isNull("run_id")) null else state.getString("run_id"),
                lifecycle = if (state.isNull("lifecycle")) null else state.getString("lifecycle"),
                terminalReportPath = reportPath,
                terminalReportPresent = report?.isFile == true,
                scientificMilestoneEligible = null,
                recordedScientificFailures = null,
            ),
        )
    }

    private fun assertNoFutureCampaignEvidence() {
        val root = File(requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)), "campaign_evidence")
        assertFalse(File(root, "production_raw_like_v1_5").exists())
        assertFalse(File(root, "production_raw_like_v1_6").exists())
    }

    private fun terminalOutcome(exposureStarted: Boolean = true) = typedOutcome("EXECUTION_TERMINAL", exposureStarted)
    private fun typedOutcome(code: String, exposureStarted: Boolean = false, binding: String? = null, implementation: String? = null) = ProductionRawLikeExecutableOutcomeContract.TypedOutcome(code, binding, implementation, surfaceInvokable = true, exposureStarted = exposureStarted)
    private fun terminalEvidence(runId: String = "synthetic_run", milestoneEligible: Boolean? = null, failures: Int? = null) = ProductionRawLikeExecutableOutcomeContract.EvidenceObservation(true, ProductionRawLikeExecutableOutcomeContract.TerminalEvidence(runId, "TERMINAL", "/synthetic/terminal_campaign_report.json", true, milestoneEligible, failures))
    private fun assertValid(action: ProductionRawLikeExecutableOutcomeContract.RequestedAction, outcome: ProductionRawLikeExecutableOutcomeContract.TypedOutcome, evidence: ProductionRawLikeExecutableOutcomeContract.EvidenceObservation) { val validation = ProductionRawLikeExecutableOutcomeContract.validate(action, outcome, evidence); assertTrue(validation.reason, validation.valid) }
    private fun assertInvalid(action: ProductionRawLikeExecutableOutcomeContract.RequestedAction, outcome: ProductionRawLikeExecutableOutcomeContract.TypedOutcome, evidence: ProductionRawLikeExecutableOutcomeContract.EvidenceObservation) { val validation = ProductionRawLikeExecutableOutcomeContract.validate(action, outcome, evidence); assertFalse(validation.reason, validation.valid) }
}
