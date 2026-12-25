package org.framechanics.app.gate5

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Gate5VectorReferenceProductionParityTest {
    @Test fun `serialized vector reference cases agree with production mechanics constraints`() {
        val cases = JSONObject(referenceFile().readText()).getJSONArray("cases")
        val inference = GeneralImpulseInference()
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val changes = case.getJSONArray("changes").let { rows -> (0 until rows.length()).map { row ->
                rows.getJSONObject(row).let { VectorBodyVelocityChange(it.getString("body_id"), vector(it.getJSONArray("before")), vector(it.getJSONArray("after"))) }
            } }
            val result = inference.inferVector(VectorMechanicsObservation(
                changes = changes,
                timeIntervalSeconds = .1,
                metricScaleEstablished = true,
                externalImpulsePossible = false,
                resolvedContactNormal = case.optJSONArray("normal")?.let(::vector),
                contactCandidateResolved = case.optBoolean("contact_resolved", false),
                contactRegimeAndRotationResolved = case.optBoolean("regime_rotation_resolved", false),
                relativeNormalContactSpeedBeforeMetresPerSecond = case.optDouble("contact_point_relative_normal_before_m_per_s").takeUnless(Double::isNaN),
                relativeNormalContactSpeedAfterMetresPerSecond = case.optDouble("contact_point_relative_normal_after_m_per_s").takeUnless(Double::isNaN),
            ))
            if (case.isNull("expected_ratio")) assertNull(case.getString("case_id"), result.massRatioFirstOverSecond)
            else assertEquals(case.getDouble("expected_ratio"), result.massRatioFirstOverSecond!!, 1e-12)
            if (case.isNull("expected_restitution")) assertNull(case.getString("case_id"), result.normalRestitution)
            else assertEquals(case.getDouble("expected_restitution"), result.normalRestitution!!, 1e-12)
            assertEquals(MechanicsIdentifiability.valueOf(case.getString("expected_restitution_identifiability")), result.restitutionIdentifiability)
        }
    }

    private fun vector(values: JSONArray) = MetricVector3(values.getDouble(0), values.getDouble(1), values.getDouble(2))
    private fun referenceFile(): File = listOf(File("testdata/gate5/vector_reference_cases_v1.json"), File("../testdata/gate5/vector_reference_cases_v1.json"), File("../../testdata/gate5/vector_reference_cases_v1.json")).firstOrNull(File::isFile)
        ?: error("Cannot locate Gate 5 vector reference fixture")
}
