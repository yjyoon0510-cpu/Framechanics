package org.framechanics.app.production

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** v1.7-only wrapper: unchanged v1.6 runtime first, post-terminal staging second. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeCampaignExecutableInstrumentedTestV17 {
    @Test fun runtimeActionEntrypointV17() {
        val arguments = InstrumentationRegistry.getArguments()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val binding = ProductionRawLikeV17HostEvidenceProtocol.validateBinding(context)
        val outcome = ProductionRawLikeCampaignExecutableRuntime.invoke(context, arguments)
        if (arguments.getString(ProductionRawLikeCampaignExecutableRuntime.ACTION_ARGUMENT) == ProductionRawLikeCampaignExecutableRuntime.EXECUTE && outcome.code == "EXECUTION_TERMINAL") {
            val runId = requireNotNull(arguments.getString(ProductionRawLikeCampaignExecutableRuntime.RUN_ID_ARGUMENT))
            val staged = ProductionRawLikeV17HostEvidenceProtocol.stageFinalizedEvidence(context, binding, runId)
            assertEquals(ProductionRawLikeHostEvidenceContract.STATUS_DEVICE_EXPORT_STAGED, staged.status)
        }
    }

    @Test fun noActionIsSafeAndEvidencePipelineIsBound() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProductionRawLikeV17HostEvidenceProtocol.validateBinding(context)
        val outcome = ProductionRawLikeCampaignExecutableRuntime.invoke(context, Bundle())
        assertEquals("PRE_EXPOSURE_NO_ACTION", outcome.code)
        assertFalse(outcome.exposureStarted)
        assertNoV17Evidence(context)
    }

    @Test fun precheckIsSafeAndEvidencePipelineIsReady() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProductionRawLikeV17HostEvidenceProtocol.validateBinding(context)
        val arguments = Bundle().apply { putString(ProductionRawLikeCampaignExecutableRuntime.ACTION_ARGUMENT, ProductionRawLikeCampaignExecutableRuntime.PRECHECK) }
        val outcome = ProductionRawLikeCampaignExecutableRuntime.invoke(context, arguments)
        assertEquals("PRECHECK_COMPLETE", outcome.code)
        assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_BINDING_COMPLETE, outcome.binding)
        assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_IMPLEMENTATION_COMPLETE, outcome.implementation)
        assertTrue(outcome.surfaceInvokable)
        assertFalse(outcome.exposureStarted)
        assertNoV17Evidence(context)
    }

    private fun assertNoV17Evidence(context: android.content.Context) = assertFalse(File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/production_raw_like_v1_7").exists())
}
