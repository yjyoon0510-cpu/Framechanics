package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Run only after host export: test-only device loss must not erase host evidence. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeHostEvidenceCleanupInstrumentedTest {
    @Test fun removeActualHostExporterDummyDeviceArtifacts() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val runId = "dummy_host_export_20260909_v2"
        val stage = File(context.filesDir, "host_evidence_staging/dummy_campaign/$runId")
        val source = File(context.cacheDir, "host_evidence_dummy_$runId")
        assertTrue("Expected staged dummy bundle", stage.isDirectory)
        assertTrue(stage.deleteRecursively())
        assertTrue("Expected dummy source bundle", source.isDirectory)
        assertTrue(source.deleteRecursively())
        assertFalse(stage.exists())
        assertFalse(source.exists())
    }
}
