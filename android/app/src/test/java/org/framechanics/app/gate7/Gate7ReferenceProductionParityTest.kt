package org.framechanics.app.gate7

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class Gate7ReferenceProductionParityTest {
    @Test fun `serialized topology cases agree with production global inference`() {
        val cases = JSONObject(referenceFile().readText()).getJSONArray("cases")
        val inference = SharedBodyInference()
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val observations = case.getJSONArray("observations").let { rows -> (0 until rows.length()).map { observation(rows.getJSONObject(it)) } }
            val heldOut = case.optJSONObject("held_out")?.let(::observation)
            val result = inference.combine(observations, heldOut)
            assertEquals(case.getString("case_id"), GlobalInferenceStatus.valueOf(case.getString("expected_status")), result.status)
            assertEquals(case.getString("case_id"), HeldOutPredictionStatus.valueOf(case.getString("expected_held_out")), result.heldOutPredictionStatus)
            if (case.has("expected_value")) assertEquals(case.getDouble("expected_value"), result.value!!, 1e-12)
            case.optJSONArray("expected_topologies")?.let { expected ->
                assertEquals((0 until expected.length()).map(expected::getString), result.topologyAlternatives.map { it.identityTopologyId })
            }
        }
    }

    private fun observation(value: JSONObject) = RatioObservation(value.getString("event_id"), value.getString("topology"), value.getDouble("value"), value.getDouble("sigma"), value.getString("dependency_group"))
    private fun referenceFile(): File = listOf(File("testdata/gate7/reference_cases_v1.json"), File("../testdata/gate7/reference_cases_v1.json"), File("../../testdata/gate7/reference_cases_v1.json")).firstOrNull(File::isFile)
        ?: error("Cannot locate Gate 7 reference fixture")
}
