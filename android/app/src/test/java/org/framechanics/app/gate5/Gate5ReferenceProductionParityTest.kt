package org.framechanics.app.gate5

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Gate5ReferenceProductionParityTest {
    @Test fun `serialized SI reference cases agree with production reportable combinations`() {
        val document = JSONObject(referenceFile().readText())
        assertEquals("m/s", document.getJSONObject("units").getString("velocity"))
        val inference = GeneralImpulseInference()
        val cases = document.getJSONArray("cases")
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val changes = case.getJSONArray("changes").let { rows ->
                (0 until rows.length()).map { row -> rows.getJSONObject(row).let { item ->
                    val before = MetricVelocity(item.getDouble("before"), if (item.has("before_sigma")) item.getDouble("before_sigma") else null, item.optString("before_group").takeIf(String::isNotBlank))
                    val after = MetricVelocity(item.getDouble("after"), if (item.has("after_sigma")) item.getDouble("after_sigma") else null, item.optString("after_group").takeIf(String::isNotBlank))
                    BodyVelocityChange(item.getString("body_id"), before, after)
                } }
            }
            val result = inference.infer(MechanicsObservation(changes, case.getDouble("time_s"), case.getBoolean("metric_scale"), case.getBoolean("external"), case.getBoolean("rotation_observed"), case.getBoolean("simultaneous")))
            assertTrue(case.getString("case_id"), result.selectedModels.contains(MechanicsModel.valueOf(case.getString("expected_model"))))
            if (case.isNull("expected_ratio")) assertNull(case.getString("case_id"), result.massRatioFirstOverSecond)
            else assertEquals(case.getString("case_id"), case.getDouble("expected_ratio"), result.massRatioFirstOverSecond!!, 1e-12)
            if (case.has("expected_ratio_sigma")) {
                if (case.isNull("expected_ratio_sigma")) assertNull(case.getString("case_id"), result.massRatioStandardDeviation)
                else assertEquals(case.getString("case_id"), case.getDouble("expected_ratio_sigma"), result.massRatioStandardDeviation!!, 1e-12)
            }
            assertEquals(MechanicsIdentifiability.valueOf(case.getString("expected_absolute")), result.absoluteMassIdentifiability)
            case.optJSONObject("expected_impulse_per_mass")?.let { expected ->
                expected.keys().asSequence().forEach { body -> assertEquals(expected.getDouble(body), result.impulsePerMassMetresPerSecond[body]!!, 1e-12) }
            }
        }
    }

    private fun referenceFile(): File = listOf(File("testdata/gate5/reference_cases_v1.json"), File("../testdata/gate5/reference_cases_v1.json"), File("../../testdata/gate5/reference_cases_v1.json")).firstOrNull(File::isFile)
        ?: error("Cannot locate Gate 5 reference fixture")
}
