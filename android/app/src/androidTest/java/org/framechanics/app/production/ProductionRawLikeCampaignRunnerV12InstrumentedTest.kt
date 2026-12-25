package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Administrative-only tests: no fixture construction, Submit invocation, or campaign exposure. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeCampaignRunnerV12InstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun runnerClassAndFrozenManifestLoad() {
        assertEquals("1.0.0", ProductionRawLikeCampaignRunnerV12.VERSION)
        val record = ProductionRawLikeCampaignRunnerV12.constructPreExposureRecord(context, expected())
        assertEquals("production_raw_like_v1_2", record.campaignId)
        assertFalse(record.exposureOccurred)
        assertEquals("NOT_STARTED_NO_EXPOSURE", record.resumabilityState)
    }

    @Test fun manifestDrivenRegistrationIsComplete() {
        val registration = ProductionRawLikeCampaignRunnerV12.loadAndRegister(context, expected())
        assertEquals(ProductionRawLikeCampaignRunnerV12.EXECUTION_BINDING_COMPLETE, registration.registrationStatus)
        assertEquals(12, registration.definition.fixtureSpecs.size)
        assertEquals(36, registration.definition.oracles.size)
        assertEquals(11, registration.definition.metamorphic.sumOf { it.caseIds.size })
    }

    @Test fun wrongBindingsFailBeforeExposure() {
        val valid = expected()
        listOf(
            valid.copy(manifestSha256 = "00"), valid.copy(generatorSha256 = "00"), valid.copy(evaluatorSha256 = "00"),
            valid.copy(harnessSha256 = "00"), valid.copy(resourceSha256 = "00"), valid.copy(runnerSha256 = "00"),
        ).forEach { incorrect -> assertFails { ProductionRawLikeCampaignRunnerV12.loadAndRegister(context, incorrect) } }
    }

    @Test fun missingCaseOracleOrTransformFailsRegistration() {
        val definition = ProductionRawLikeCampaignRunnerV12.loadAndRegister(context, expected()).definition
        assertFails { ProductionRawLikeCampaignRunnerV12.validateRegistration(definition.copy(fixtureSpecs = definition.fixtureSpecs.dropLast(1))) }
        assertFails { ProductionRawLikeCampaignRunnerV12.validateRegistration(definition.copy(oracles = definition.oracles.dropLast(1))) }
        assertFails { ProductionRawLikeCampaignRunnerV12.validateRegistration(definition.copy(metamorphic = definition.metamorphic.dropLast(1))) }
    }

    @Test fun canonicalComparatorAllowsOnlyProvenanceSerializationVariation() {
        val result = ProductionRawLikeCampaignRunnerV12.CanonicalScientificResult("ACCEPTED", listOf("GATE2:COMPLETE"), "GATE2_INDEXING_TIMING", "ABSENT", "RELATIVE_SCORE_NOT_PROBABILITY", "AMBIGUOUS", "RESOURCE", "NOT_IDENTIFIABLE", "INSUFFICIENT_DATA")
        assertTrue(ProductionRawLikeCampaignRunnerV12.canonicalCompare(result, result.copy()).pass)
        assertFalse(ProductionRawLikeCampaignRunnerV12.canonicalCompare(result, result.copy(resourceState = "ABSENT")).pass)
    }

    @Test fun executionGuardIsFalseAndRefusesBeforeFixtureCreation() {
        val registration = ProductionRawLikeCampaignRunnerV12.loadAndRegister(context, expected())
        assertFalse(registration.definition.executionAuthorized)
        val failure = runCatching { ProductionRawLikeCampaignRunnerV12.executeAuthorized(context, expected(), "admin_must_not_expose") }.exceptionOrNull()
        assertTrue("failure=$failure", failure?.message?.contains("EXPOSURE_NOT_AUTHORIZED") == true)
    }

    private fun expected(): ProductionRawLikeCampaignRunnerV12.ExpectedBindings {
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open(ProductionRawLikeCampaignRunnerV12.DEFAULT_MANIFEST_ASSET).use { it.readBytes() }
        val manifest = JSONObject(bytes.decodeToString())
        return ProductionRawLikeCampaignRunnerV12.ExpectedBindings(
            manifestSha256 = ProductionRawLikeCampaignRunnerV12.sha256(bytes),
            generatorSha256 = manifest.getJSONObject("fixture_freeze_strategy").getString("generator_source_sha256"),
            evaluatorSha256 = manifest.getJSONObject("evaluator").getString("source_sha256"),
            harnessSha256 = manifest.getJSONObject("production_harness").getString("source_sha256"),
            resourceSha256 = manifest.getJSONObject("production_resource_binding").getString("source_tree_sha256"),
            runnerSha256 = manifest.getJSONObject("execution_runner_binding").getString("runner_source_sha256"),
        )
    }

    private fun assertFails(block: () -> Unit) {
        assertTrue("expected fail-closed registration", runCatching(block).isFailure)
    }
}
