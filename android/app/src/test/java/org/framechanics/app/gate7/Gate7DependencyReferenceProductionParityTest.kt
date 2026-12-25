package org.framechanics.app.gate7

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class Gate7DependencyReferenceProductionParityTest {
    @Test fun `serialized dependency cases agree with production conservative pooling`() {
        val cases = JSONObject(referenceFile().readText()).getJSONArray("cases")
        val inference = SharedBodyInference()
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val observations = case.getJSONArray("observations").let { rows -> (0 until rows.length()).map { observation(rows.getJSONObject(it)) } }
            val result = inference.combineDependencyAware(observations, case.optJSONObject("held_out")?.let(::observation))
            assertEquals(GlobalInferenceStatus.valueOf(case.getString("expected_status")), result.status)
            assertEquals(HeldOutPredictionStatus.valueOf(case.getString("expected_held_out")), result.heldOutPredictionStatus)
            if (case.has("expected_value")) assertEquals(case.getDouble("expected_value"), result.value!!, 1e-12)
            if (case.has("expected_sigma")) assertEquals(case.getDouble("expected_sigma"), result.standardDeviation!!, 1e-12)
        }
    }

    private fun observation(row: JSONObject) = SharedCombinationObservation(row.getString("event"), row.getString("topology"), row.getString("parameter"), row.getDouble("value"), row.getDouble("sigma"), row.getString("group"))
    private fun referenceFile(): File = listOf(File("testdata/gate7/dependency_reference_cases_v1.json"), File("../testdata/gate7/dependency_reference_cases_v1.json"), File("../../testdata/gate7/dependency_reference_cases_v1.json")).firstOrNull(File::isFile)
        ?: error("Cannot locate Gate 7 dependency reference fixture")
}
