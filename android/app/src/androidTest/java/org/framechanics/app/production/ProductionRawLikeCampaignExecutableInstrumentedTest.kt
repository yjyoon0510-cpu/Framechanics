package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Directly invocable future execution surface. Default invocation is deliberately non-exposing. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeCampaignExecutableInstrumentedTest {
    @Test fun runtimeActionEntrypoint() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outcome = ProductionRawLikeCampaignExecutableRuntime.invoke(context, InstrumentationRegistry.getArguments())
        assertTrue(outcome.surfaceInvokable)
        assertFalse(outcome.exposureStarted)
    }

    @Test fun noArgumentsAreSafe() = assertNoExposure(ProductionRawLikeCampaignExecutableRuntime.invoke(context(), android.os.Bundle()), "PRE_EXPOSURE_NO_ACTION")

    @Test fun precheckResolvesWithoutExposure() {
        val arguments = android.os.Bundle().apply { putString(ProductionRawLikeCampaignExecutableRuntime.ACTION_ARGUMENT, ProductionRawLikeCampaignExecutableRuntime.PRECHECK) }
        val outcome = ProductionRawLikeCampaignExecutableRuntime.invoke(context(), arguments)
        assertEquals("PRECHECK_COMPLETE", outcome.code)
        assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_BINDING_COMPLETE, outcome.binding)
        assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_IMPLEMENTATION_COMPLETE, outcome.implementation)
        assertNoEvidence()
    }

    @Test fun unknownActionFailsClosed() = assertNoExposure(invoke("UNKNOWN"), "EXECUTION_ACTION_REJECTED")

    @Test fun executeMissingIdentityFailsClosed() = assertNoExposure(invoke(ProductionRawLikeCampaignExecutableRuntime.EXECUTE), "EXECUTION_AUTHORIZATION_REQUIRED")

    @Test fun executeMismatchedDummyIdentityFailsClosed() {
        val arguments = android.os.Bundle().apply {
            putString(ProductionRawLikeCampaignExecutableRuntime.ACTION_ARGUMENT, ProductionRawLikeCampaignExecutableRuntime.EXECUTE)
            putString(ProductionRawLikeCampaignExecutableRuntime.CAMPAIGN_ID_ARGUMENT, "dummy_non_prl_campaign")
            putString(ProductionRawLikeCampaignExecutableRuntime.CAMPAIGN_VERSION_ARGUMENT, "0.0.0")
            putString(ProductionRawLikeCampaignExecutableRuntime.MANIFEST_SHA256_ARGUMENT, "00")
            putString(ProductionRawLikeCampaignExecutableRuntime.MANIFEST_ASSET_ARGUMENT, "missing_dummy_manifest.json")
            putString(ProductionRawLikeCampaignExecutableRuntime.RUN_ID_ARGUMENT, "dummy_run")
        }
        assertNoExposure(ProductionRawLikeCampaignExecutableRuntime.invoke(context(), arguments), "EXECUTION_AUTHORIZATION_REJECTED")
    }

    private fun invoke(action: String) = ProductionRawLikeCampaignExecutableRuntime.invoke(context(), android.os.Bundle().apply { putString(ProductionRawLikeCampaignExecutableRuntime.ACTION_ARGUMENT, action) })
    private fun context() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun assertNoExposure(outcome: ProductionRawLikeCampaignExecutableRuntime.Outcome, expected: String) { assertEquals(expected, outcome.code); assertTrue(outcome.surfaceInvokable); assertFalse(outcome.exposureStarted); assertNoEvidence() }
    private fun assertNoEvidence() { val root = File(requireNotNull(context().getExternalFilesDir(null)), "campaign_evidence"); assertFalse(File(root, "precheck_non_executing").exists()); assertFalse(File(root, "production_raw_like_v1_4").exists()); assertFalse(File(root, "dummy_non_prl_campaign").exists()) }
}
