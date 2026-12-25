package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Administrative only: validates future eligibility without starting exposure. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeCampaignRunnerV13InstrumentedTest {
    private val target get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun eligibleFrozenPolicyReachesReadyWithoutExposure() {
        val ready = ProductionRawLikeCampaignRunnerV13.prepareForExplicitExposure(target, expected(), ProductionRawLikeCampaignRunnerV13.RunState.NOT_STARTED)
        assertEquals(ProductionRawLikeCampaignRunnerV13.Decision.READY_FOR_EXPOSURE, ready.decision)
        assertEquals(12, ready.registration.caseCount); assertEquals(36, ready.registration.oracleCount); assertEquals(11, ready.registration.metamorphicCount)
        assertFalse(ready.registration.policy.exposureStarted)
    }

    @Test fun falseAuthorizationWrongScopeAndHeldOutFailClosed() {
        val policy = ProductionRawLikeCampaignRunnerV13.prepareForExplicitExposure(target, expected(), ProductionRawLikeCampaignRunnerV13.RunState.NOT_STARTED).registration.policy
        assertFails { ProductionRawLikeCampaignRunnerV13.validatePolicy(policy.copy(executionAuthorized = false)) }
        assertFails { ProductionRawLikeCampaignRunnerV13.validatePolicy(policy.copy(executionScope = "HELD_OUT")) }
        assertFails { ProductionRawLikeCampaignRunnerV13.validatePolicy(policy.copy(heldOutAuthorized = true)) }
    }

    @Test fun terminalRunFailsAndActiveRunRequiresResume() {
        assertFails { ProductionRawLikeCampaignRunnerV13.prepareForExplicitExposure(target, expected(), ProductionRawLikeCampaignRunnerV13.RunState.TERMINAL) }
        assertEquals(ProductionRawLikeCampaignRunnerV13.Decision.RESUME_REQUIRED, ProductionRawLikeCampaignRunnerV13.prepareForExplicitExposure(target, expected(), ProductionRawLikeCampaignRunnerV13.RunState.ACTIVE).decision)
    }

    @Test fun bindingMismatchFailsBeforeExposure() {
        assertFails { ProductionRawLikeCampaignRunnerV13.prepareForExplicitExposure(target, expected().copy(runnerSha256 = "00"), ProductionRawLikeCampaignRunnerV13.RunState.NOT_STARTED) }
    }

    private fun expected(): ProductionRawLikeCampaignRunnerV13.ExpectedBindings {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open(ProductionRawLikeCampaignRunnerV13.MANIFEST_ASSET).use { it.readBytes() }
        val manifest = JSONObject(bytes.decodeToString())
        val parentBytes = InstrumentationRegistry.getInstrumentation().context.assets.open(ProductionRawLikeCampaignRunnerV13.SCIENTIFIC_PARENT_ASSET).use { it.readBytes() }
        return ProductionRawLikeCampaignRunnerV13.ExpectedBindings(ProductionRawLikeCampaignRunnerV13.sha256(bytes), ProductionRawLikeCampaignRunnerV13.sha256(parentBytes), manifest.getJSONObject("fixture_freeze_strategy").getString("generator_source_sha256"), manifest.getJSONObject("evaluator").getString("source_sha256"), manifest.getJSONObject("production_harness").getString("source_sha256"), manifest.getJSONObject("production_resource_binding").getString("source_tree_sha256"), manifest.getJSONObject("execution_runner_binding").getString("runner_source_sha256"))
    }
    private fun assertFails(block: () -> Unit) { assertTrue(runCatching(block).isFailure) }
}
