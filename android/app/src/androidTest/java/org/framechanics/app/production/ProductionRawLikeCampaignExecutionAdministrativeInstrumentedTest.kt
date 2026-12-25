package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Non-executing administrative packaging/binding validation. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeCampaignExecutionAdministrativeInstrumentedTest {
    @Test fun v14ManifestResolvesReadyWithoutExposure() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ready = ProductionRawLikeCampaignRunnerV14.readyForExposure(context)
        assertEquals(12, ready.registration.cases.size); assertEquals(36, ready.registration.cases.sumOf { it.oracles.size }); assertEquals(11, ready.registration.comparisons.size)
        assertEquals("READY_FOR_EXPOSURE", ready.state); assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_BINDING_COMPLETE, ready.binding); assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_IMPLEMENTATION_COMPLETE, ready.implementation); assertFalse(ready.exposureStarted)
    }
    @Test fun realExecutionBindingsResolveWithoutExposure() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val external = requireNotNull(context.getExternalFilesDir(null))
        val futureRoot = File(external, "campaign_evidence/production_raw_like_v1_4")
        assertFalse("No future campaign run directory may exist", futureRoot.exists())
        val resolution = ProductionRawLikeCampaignExecutionComposition(context, futureRoot).dryResolve()
        assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_BINDING_COMPLETE, resolution.binding)
        assertEquals(ProductionRawLikeAndroidExecutionAdapter.EXECUTION_IMPLEMENTATION_COMPLETE, resolution.implementation)
        assertFalse(resolution.exposureStarted)
        assertTrue(ProductionRawLikeFixtureGeneratorV11.Transform.entries.size == 3)
        assertEquals("production_raw_like_run_state_v2", ProductionRawLikeCampaignRunStore.SCHEMA_VERSION)
        assertEquals("production_raw_like_terminal_report_v2", ProductionRawLikeCampaignTerminalReport.SCHEMA_VERSION)
        assertFalse(futureRoot.exists())
    }
}
