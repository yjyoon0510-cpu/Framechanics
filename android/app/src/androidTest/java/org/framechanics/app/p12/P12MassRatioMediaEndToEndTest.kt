package org.framechanics.app.p12

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.p6.P6ImportedMediaSessionImporter
import org.framechanics.app.p6.P6ProductSubmitController
import org.framechanics.app.p6.P8FixtureTransport
import org.json.JSONObject
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Development-only production-pixel tests. Their independently authored scenes pass through
 * content import, MediaCodec decode, body reconstruction, PTS fitting, conditional ratio
 * construction, persistence and restoration. They are not experimental physical-accuracy tests.
 */
@RunWith(AndroidJUnit4::class)
class P12MassRatioMediaEndToEndTest {
    @Test
    fun twoToOneRenderedVideoProducesConditionalRelativeMassRatio() = assertAdmittedRatio("p12_mass_ratio_2_to_1")

    @Test
    fun oneToOneRenderedVideoProducesConditionalRelativeMassRatio() = assertAdmittedRatio("p12_mass_ratio_1_to_1_v2")

    @Test
    fun threeToOneRenderedVideoProducesConditionalRelativeMassRatio() = assertAdmittedRatio("p12_mass_ratio_3_to_1")

    @Test
    fun simultaneousThreeBodySceneRefusesTwoBodyMassRatio() {
        val truth = truthFor("p12_three_body_ambiguous")
        require(truth.getString("expected_outcome") == "REFUSE_TWO_BODY_RATIO")
        val analysis = submitFixture("p12_three_body_ambiguous")
        val measurements = analysis.getJSONArray("measurements")
        val ratioWasReported = (0 until measurements.length())
            .map { measurements.getJSONObject(it) }
            .any { it.getString("name").startsWith("relative_mass_ratio_") && !it.isNull("value") }
        assertTrue("A three-body scene must not be silently reduced to a two-body mass value", !ratioWasReported)
        val diagnostics = analysis.getJSONArray("diagnostics")
        val refusal = truth.getString("refusal_reason")
        assertTrue(
            "The durable terminal trace must disclose the extra-body ambiguity",
            (0 until diagnostics.length()).map { diagnostics.getString(it) }.any { it.contains(refusal) },
        )
    }

    private fun assertAdmittedRatio(fixtureId: String) {
        val truth = truthFor(fixtureId)
        // The immutable historical 2:1 truth predated the explicit outcome field. Its absence
        // therefore means the same admitted-ratio expectation, not an altered frozen manifest.
        require(truth.optString("expected_outcome", "ADMITTED_RATIO") == "ADMITTED_RATIO")
        val analysis = submitFixture(fixtureId)
        val ratio = admittedRatio(analysis)
        assertNotNull("Actual decoded pixels must reach an admitted P12 relative-ratio result", ratio)
        val result = requireNotNull(ratio)
        val value = result.getDouble("value")
        val lower = result.getDouble("lower")
        val upper = result.getDouble("upper")
        val expected = truth.getDouble("known_relative_mass_ratio_scenario_a_over_scenario_b")
        val tolerance = truth.getDouble("predeclared_relative_ratio_tolerance")
        // P12 body IDs are anonymous. The estimator keeps that reported ordering rather than
        // relabeling from this test's authored truth, so compare both lawful orientations only
        // after inference. No truth trajectory or velocity enters production code.
        val orientations = listOf(Triple(value, lower, upper), Triple(1.0 / value, 1.0 / upper, 1.0 / lower))
        val agrees = orientations.any { (candidate, candidateLower, candidateUpper) ->
            abs(candidate - expected) <= tolerance || (candidateLower <= expected && candidateUpper >= expected)
        }
        assertTrue("The independently declared anonymous body-pair ratio must agree in one reported orientation within its predeclared tolerance or conditional interval", agrees)
    }

    private fun submitFixture(fixtureId: String): JSONObject {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val imported = P6ImportedMediaSessionImporter(instrumentation.targetContext)
            .import(P8FixtureTransport.uriFor("$fixtureId.mp4"))
        val presentation = P6ProductSubmitController().submit(imported.files.sessionDirectory)
        assertTrue("The production result must be integrity persisted", presentation.persistedAudit)
        val analysisFile = File(File(File(imported.files.sessionDirectory.parentFile, "p6_analysis"), imported.manifest.sessionId), "analysis.json")
        val analysis = JSONObject(analysisFile.readText())
        assertNotNull(P6ProductSubmitController.restoreLatest(requireNotNull(imported.files.sessionDirectory.parentFile)))
        return analysis
    }

    private fun admittedRatio(analysis: JSONObject): JSONObject? {
        val measurements = analysis.getJSONArray("measurements")
        return (0 until measurements.length())
            .map { measurements.getJSONObject(it) }
            .firstOrNull { it.getString("name").startsWith("relative_mass_ratio_") && !it.isNull("value") }
    }

    private fun truthFor(fixtureId: String): JSONObject {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        return instrumentation.context.assets.open("$fixtureId.truth.json").use {
            JSONObject(it.bufferedReader().readText())
        }
    }
}
