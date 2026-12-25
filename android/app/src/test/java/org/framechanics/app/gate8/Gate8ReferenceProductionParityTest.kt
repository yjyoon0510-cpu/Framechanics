package org.framechanics.app.gate8

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class Gate8ReferenceProductionParityTest {
    @Test fun `serialized anchor and symmetry cases agree with production identifiability guard`() {
        val cases = JSONObject(referenceFile().readText()).getJSONArray("cases")
        val inference = MassMaterialIdentifiability()
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val ratio = case.optJSONObject("ratio")?.let { MassRatioEvidence(it.getString("numerator"), it.getString("denominator"), it.getDouble("value"), it.getDouble("sigma"), it.optString("dependency_group").takeIf(String::isNotBlank)) }
            val anchor = case.optJSONObject("anchor")?.let { AbsoluteMassAnchor(it.getString("body"), it.getDouble("kg"), it.getDouble("sigma"), it.getBoolean("calibrated"), it.optString("dependency_group").takeIf(String::isNotBlank)) }
            val channels = case.optJSONArray("channels")?.let { rows -> (0 until rows.length()).map { row -> rows.getJSONObject(row).let { ChannelConstraint(it.getString("id"), it.getString("body"), it.getDouble("kg"), it.getDouble("sigma"), "serialized reference") } } } ?: emptyList()
            val blockers = case.optJSONArray("blockers")?.let { rows -> (0 until rows.length()).map { AbsoluteMassBlocker.valueOf(rows.getString(it)) }.toSet() } ?: emptySet()
            val materialConstraints = case.optJSONArray("material_constraints")?.let { rows -> (0 until rows.length()).map { row -> rows.getJSONObject(row).let { ContinuousMaterialConstraint(it.optString("body").takeIf(String::isNotBlank), it.getString("parameter_id"), it.optDouble("value").takeUnless(Double::isNaN), it.optString("unit").takeIf(String::isNotBlank), ContinuousMaterialConstraintStatus.valueOf(it.getString("status")), it.optString("dependency_group_id").takeIf(String::isNotBlank)) } } } ?: emptyList()
            val result = inference.infer(ratio, anchor, channels, blockers = blockers, materialConstraintRecords = materialConstraints)
            assertEquals(case.getString("case_id"), MassStatus.valueOf(case.getString("expected_status")), result.status)
            case.optJSONObject("expected_masses")?.let { expected ->
                expected.keys().asSequence().forEach { body -> assertEquals(expected.getDouble(body), result.absoluteMassesKg[body]!!, 1e-12) }
            }
            case.optJSONObject("expected_mass_standard_deviations")?.let { expected ->
                expected.keys().asSequence().forEach { body -> assertEquals(expected.getDouble(body), result.absoluteMassStandardDeviationsKg[body]!!, 1e-12) }
            }
            if (case.has("expected_material_constraint_count")) assertEquals(case.getInt("expected_material_constraint_count"), result.materialConstraintRecords.size)
        }
    }

    private fun referenceFile(): File = listOf(File("testdata/gate8/reference_cases_v1.json"), File("../testdata/gate8/reference_cases_v1.json"), File("../../testdata/gate8/reference_cases_v1.json")).firstOrNull(File::isFile)
        ?: error("Cannot locate Gate 8 reference fixture")
}
