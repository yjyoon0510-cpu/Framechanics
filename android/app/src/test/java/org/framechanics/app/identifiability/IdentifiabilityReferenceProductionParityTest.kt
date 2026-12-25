package org.framechanics.app.identifiability

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentifiabilityReferenceProductionParityTest {
    @Test fun `serialized analytic gauges and combinations agree with production`() {
        val document = JSONObject(referenceFile().readText())
        assertEquals("1.0.0", document.getString("schema_version"))
        val analyzer = LinearizedIdentifiabilityAnalyzer()
        val cases = document.getJSONArray("cases")
        for (caseIndex in 0 until cases.length()) {
            val case = cases.getJSONObject(caseIndex)
            val parameterIds = case.getJSONArray("parameter_ids").strings()
            val parameterScales = case.getJSONArray("parameter_scales").doubles()
            val parameters = parameterIds.indices.map { LinearizedParameter(parameterIds[it], parameterScales[it]) }
            val sigmas = case.getJSONArray("observation_sigmas").doubles()
            val rows = case.getJSONArray("sensitivity")
            val observations = sigmas.indices.map { index -> SensitivityObservation("obs_$index", sigmas[index], rows.getJSONArray(index).doubles()) }
            val targets = case.getJSONArray("targets").let { values -> (0 until values.length()).map { index ->
                values.getJSONObject(index).let { value -> LinearizedTarget(
                    value.getString("target_id"), value.getJSONArray("coefficients").doubles(), value.getDouble("target_scale"),
                    if (value.has("maximum_normalized_sigma")) value.getDouble("maximum_normalized_sigma") else null,
                ) }
            } }
            val gauges = case.optJSONArray("gauges")?.let { values -> (0 until values.length()).map { index ->
                values.getJSONObject(index).let { value -> DeclaredGaugeDirection(value.getString("gauge_id"), value.getJSONArray("components").doubles()) }
            } } ?: emptyList()
            val result = analyzer.analyze(parameters, observations, targets, gauges)
            assertEquals(case.getString("case_id"), IdentifiabilityAnalysisStatus.VALID, result.analysisStatus)
            assertEquals(case.getString("case_id"), case.getInt("expected_rank"), result.rank)
            assertEquals(case.getString("case_id"), case.getInt("expected_nullity"), result.nullity)
            assertTrue(case.getString("case_id"), result.declaredGaugeDiagnostics.all { it.supportedBySensitivityModel })
            val expectedTargets = case.getJSONArray("targets")
            for (index in 0 until expectedTargets.length()) {
                assertEquals(
                    "${case.getString("case_id")}/${targets[index].targetId}",
                    ScientificIdentifiabilityStatus.valueOf(expectedTargets.getJSONObject(index).getString("expected_status")),
                    result.targets[index].status,
                )
            }
        }
    }

    private fun JSONArray.doubles() = (0 until length()).map(::getDouble)
    private fun JSONArray.strings() = (0 until length()).map(::getString)
    private fun referenceFile(): File = listOf(
        File("testdata/identifiability/reference_cases_v1.json"),
        File("../testdata/identifiability/reference_cases_v1.json"),
        File("../../testdata/identifiability/reference_cases_v1.json"),
    ).firstOrNull(File::isFile) ?: error("Cannot locate identifiability reference fixture")
}
