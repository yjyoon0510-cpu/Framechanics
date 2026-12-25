package org.framechanics.app.gate3

import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.gate2.Gate2IndexingResult
import org.framechanics.app.gate2.Gate2ObservationIndexer
import org.framechanics.app.gate2.media.AndroidMediaExtractorSampleSource
import org.framechanics.app.gate2.media.AndroidStrategicDecodeValidator
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.contract.Gate3ProductJsonCodec
import org.framechanics.app.gate3.storage.Gate3DerivedStore
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class Gate3PhysicalSessionInstrumentedTest {
    @Test
    fun physicalSessionRunsActualIncrementalDecoderAndAnonymousTrackingPathReadOnly() {
        val arguments = InstrumentationRegistry.getArguments()
        val sessionId = arguments.getString("gate3_session_id")
        assumeNotNull(sessionId)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val externalRoot = requireNotNull(context.getExternalFilesDir(null))
        val sessionRoot = File(externalRoot, "sessions/$sessionId")
        assertTrue("Physical Gate 3 session is missing: $sessionRoot", sessionRoot.isDirectory)
        val gate1Before = hashes(sessionRoot)

        val gate2Result = Gate2ObservationIndexer(
            Gate2DerivedStore(File(externalRoot, "derived_gate3_validation/gate2")),
            AndroidMediaExtractorSampleSource(),
            AndroidStrategicDecodeValidator(),
        ).index(sessionRoot)
        assertTrue(
            "Gate 2 prerequisite failed: ${(gate2Result as? Gate2IndexingResult.Failure)?.failure}",
            gate2Result is Gate2IndexingResult.Success,
        )
        val gate2 = gate2Result as Gate2IndexingResult.Success
        val gate2Before = hashes(gate2.run.runDirectory)
        Runtime.getRuntime().gc()
        val heapBefore = Debug.getPss().toLong() * 1024L
        val started = System.nanoTime()

        val gate3Result = Gate3AnonymousBodyAnalyzer(
            Gate3DerivedStore(File(externalRoot, "derived_gate3_validation/gate3")),
        ).analyze(sessionRoot, gate2.run.runDirectory)

        val elapsedMillis = (System.nanoTime() - started) / 1_000_000L
        val heapAfter = Debug.getPss().toLong() * 1024L
        assertTrue(
            "Gate 3 failed: ${(gate3Result as? Gate3AnalysisResult.Failure)?.failure}",
            gate3Result is Gate3AnalysisResult.Success,
        )
        val gate3 = gate3Result as Gate3AnalysisResult.Success
        val product = gate3.product
        assertTrue(product.decodedFrames.isNotEmpty())
        assertTrue("Validation recording must contain at most 180 decoded frames", product.decodedFrames.size <= 180)
        assertTrue(product.decodedFrames.all { it.sampleIdentityStatus == DecodedSampleIdentityStatus.EXACT_PTS_UNIQUE })
        assertTrue(product.decodedFrames.all { it.gate2SampleIds.size == 1 })
        assertFalse(product.source.cameraMp4MappingApplied)
        assertTrue(product.tracklets.isNotEmpty())
        assertTrue(product.featureObservationsArtifact.recordCount > 0)
        assertTrue(elapsedMillis <= 180_000L)
        assertTrue(product.performance.maximumEstimatedScratchBytes <= 96L * 1024L * 1024L)
        assertTrue("PSS growth exceeded 256 MiB", heapAfter - heapBefore <= 256L * 1024L * 1024L)
        assertEquals(product, Gate3ProductJsonCodec.decode(gate3.productFile.readText()))
        assertFalse(gate3.run.runDirectory.canonicalPath.startsWith(sessionRoot.canonicalPath))
        assertFalse(gate3.run.runDirectory.canonicalPath.startsWith(gate2.run.runDirectory.canonicalPath))
        assertEquals("Gate 1 source changed", gate1Before, hashes(sessionRoot))
        assertEquals("Gate 2 source changed", gate2Before, hashes(gate2.run.runDirectory))
        val serialized = gate3.productFile.readText()
        listOf("collision", "contact_event", "restitution", "momentum", "mass_kg", "material_class").forEach { forbidden ->
            assertFalse("Gate 4+ term leaked into product: $forbidden", serialized.contains(forbidden, ignoreCase = true))
        }

        val evidence = JSONObject()
            .put("session_id", sessionId)
            .put("manufacturer", android.os.Build.MANUFACTURER)
            .put("model", android.os.Build.MODEL)
            .put("sdk_int", android.os.Build.VERSION.SDK_INT)
            .put("elapsed_millis", elapsedMillis)
            .put("pss_before_bytes", heapBefore)
            .put("pss_after_bytes", heapAfter)
            .put("pss_delta_bytes", heapAfter - heapBefore)
            .put("decoded_frames", product.decodedFrames.size)
            .put("feature_observations", product.featureObservationsArtifact.recordCount)
            .put("tracklets", product.tracklets.size)
            .put("motion_groups", product.motionGroups.size)
            .put("body_hypotheses", product.bodyHypotheses.size)
            .put("body_count_minimum", product.bodyCountMinimum)
            .put("body_count_maximum", product.bodyCountMaximum)
            .put("identity_links", product.identityLinkCandidates.size)
            .put("global_identity_hypotheses", product.globalIdentityHypotheses.size)
            .put("scratch_bytes", product.performance.maximumEstimatedScratchBytes)
            .put("gate1_hash_inventory_count", gate1Before.size)
            .put("gate2_hash_inventory_count", gate2Before.size)
            .put("gate1_unchanged", true)
            .put("gate2_unchanged", true)
            .put("product_relative_path", gate3.productFile.relativeTo(externalRoot).path)
        File(gate3.run.runDirectory, "physical_test_summary.json").writeText(evidence.toString(2))
    }

    private fun hashes(directory: File): Map<String, String> = directory.walkTopDown()
        .filter(File::isFile)
        .associate { it.relativeTo(directory).path to IntegrityVerifier.sha256(it) }
}
