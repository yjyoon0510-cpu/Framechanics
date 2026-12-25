package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/** Real future-campaign entrypoint. It has no registrations and cannot execute without a later explicit authorization. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeCampaignExecutionInstrumentedTest {
    @Ignore("Administrative checkpoint only: a frozen campaign definition and explicit authorization are required before exposure.")
    @Test fun executeExplicitlyAuthorizedFutureCampaign() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ProductionRawLikeCampaignRunnerV14.executeExplicitlyAuthorized(context, error("Explicit frozen v1.4 authorization is required before exposure."))
    }
}
