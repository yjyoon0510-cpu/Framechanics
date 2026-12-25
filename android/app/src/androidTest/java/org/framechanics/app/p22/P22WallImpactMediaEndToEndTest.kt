package org.framechanics.app.p22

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
 * Development-only actual-media tests. The app receives only fixture bytes through the content
 * provider; known restitution and body definitions stay in the test evaluator after analysis.
 */
@RunWith(AndroidJUnit4::class)
class P22WallImpactMediaEndToEndTest {
    @Test
    fun renderedSingleBodyReboundProducesConditionalEffectiveRestitutionAndPersists() {
        val truth = truthFor("p22_wall_impact_rebound")
        require(truth.getString("expected_outcome") == "ADMITTED_EFFECTIVE_RESTITUTION")
        val analysis = submitFixture("p22_wall_impact_rebound")
        val restitution = measurement(analysis, "effective_normal_restitution_")
        assertNotNull("Actual decoded fixture pixels must reach conditional one-body restitution", restitution)
        val output = requireNotNull(restitution)
        val value = output.getDouble("value")
        val expected = truth.getDouble("known_effective_normal_restitution")
        val tolerance = truth.getDouble("predeclared_restitution_tolerance")
        val lower = output.getDouble("lower")
        val upper = output.getDouble("upper")
        assertTrue("The independently declared fixture restitution must agree within its predeclared tolerance or conditional interval", abs(value - expected) <= tolerance || lower <= expected && upper >= expected)
        assertTrue("The one-body path must not turn rebound pixels into mass", measurement(analysis, "relative_mass_ratio_") == null)
        assertTrue("Absolute mass remains visibly withheld", measurements(analysis).any { it.getString("name") == "absolute_mass" && it.isNull("value") })
        assertTrue("Impulse remains visibly withheld", measurements(analysis).any { it.getString("name") == "wall_impact_impulse" && it.isNull("value") })
    }

    @Test
    fun renderedTwoMovingBodiesRefuseSingleBodyWallModel() {
        val truth = truthFor("p22_wall_impact_two_body_ambiguous")
        require(truth.getString("expected_outcome") == "REFUSE_ONE_BODY_WALL_MODEL")
        val analysis = submitFixture("p22_wall_impact_two_body_ambiguous")
        assertTrue("No convenient body may be selected from a multi-body scene", measurement(analysis, "effective_normal_restitution_") == null)
        val refusal = truth.getString("refusal_reason")
        assertTrue("The durable trace must disclose the multi-body wall-model refusal", analysis.getJSONArray("diagnostics").let { diagnostics ->
            (0 until diagnostics.length()).map { diagnostics.getString(it) }.any { it.contains(refusal) }
        })
    }

    private fun submitFixture(fixtureId: String): JSONObject {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val imported = P6ImportedMediaSessionImporter(instrumentation.targetContext)
            .import(P8FixtureTransport.uriFor("$fixtureId.mp4"))
        val presentation = P6ProductSubmitController().submit(imported.files.sessionDirectory)
        assertTrue("The production wall-impact result must be integrity persisted", presentation.persistedAudit)
        val analysisFile = File(File(File(imported.files.sessionDirectory.parentFile, "p6_analysis"), imported.manifest.sessionId), "analysis.json")
        val analysis = JSONObject(analysisFile.readText())
        assertNotNull(P6ProductSubmitController.restoreLatest(requireNotNull(imported.files.sessionDirectory.parentFile)))
        return analysis
    }

    private fun measurements(analysis: JSONObject): List<JSONObject> = analysis.getJSONArray("measurements").let { array -> (0 until array.length()).map { array.getJSONObject(it) } }
    private fun measurement(analysis: JSONObject, prefix: String): JSONObject? = measurements(analysis).firstOrNull { it.getString("name").startsWith(prefix) && !it.isNull("value") }
    private fun truthFor(fixtureId: String): JSONObject {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        return instrumentation.context.assets.open("$fixtureId.truth.json").use { JSONObject(it.bufferedReader().readText()) }
    }
}
