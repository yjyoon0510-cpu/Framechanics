package org.framechanics.app.gate6

import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

class Gate6RepeatedReferenceProductionParityTest {
    @Test fun `serialized repeated spectral cases agree with production aggregation`() {
        val document = JSONObject(referenceFile().readText())
        val rate = document.getInt("sample_rate_hz")
        val size = document.getInt("sample_count")
        val analyzer = RepeatedAcousticObservationAnalyzer()
        val cases = document.getJSONArray("cases")
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val result = analyzer.analyze(windows(case, rate, size), rate)
            val expected = case.getJSONArray("expected_frequencies_hz")
            for (frequencyIndex in 0 until expected.length()) {
                val frequency = expected.getDouble(frequencyIndex)
                assertTrue("${case.getString("case_id")}: ${result.repeatedModes}", result.repeatedModes.any { kotlin.math.abs(it.frequencyHz - frequency) <= rate.toDouble() / size })
            }
            if (expected.length() == 0) assertTrue(result.repeatedModes.isEmpty())
            if (case.optBoolean("declared_contamination", false)) assertTrue(result.diagnostics.contains("DECLARED_CONTAMINATION_SOURCE_UNRESOLVED"))
        }
    }

    private fun windows(case: JSONObject, rate: Int, size: Int): List<RepeatedAcousticWindow> = when (case.getString("generator")) {
        "repeated_damped_tone" -> case.getJSONArray("dampings_per_second").let { dampings -> (0 until dampings.length()).map { index ->
            RepeatedAcousticWindow("w$index", DoubleArray(size) { sample -> exp(-dampings.getDouble(index) * sample / rate) * sin(2 * PI * case.getDouble("frequency_hz") * sample / rate) })
        } }
        "repeated_two_tone" -> (0 until case.getInt("repeat_count")).map { index -> RepeatedAcousticWindow("w$index", mixture(case.getJSONArray("frequencies_hz"), case.getJSONArray("amplitudes"), rate, size)) }
        "changing_contaminated_tones" -> case.getJSONArray("frequencies_hz").let { frequencies -> (0 until frequencies.length()).map { index ->
            val frequency = frequencies.getDouble(index)
            RepeatedAcousticWindow("w$index", DoubleArray(size) { sample -> .7 * sin(2 * PI * frequency * sample / rate) + .2 * sin(2 * PI * (frequency + 84.0) * sample / rate) }, true)
        } }
        else -> error("Unknown repeated generator")
    }

    private fun mixture(frequencies: JSONArray, amplitudes: JSONArray, rate: Int, size: Int) = DoubleArray(size) { sample ->
        (0 until frequencies.length()).sumOf { tone -> amplitudes.getDouble(tone) * sin(2 * PI * frequencies.getDouble(tone) * sample / rate) }
    }
    private fun referenceFile(): File = listOf(File("testdata/gate6/repeated_reference_cases_v1.json"), File("../testdata/gate6/repeated_reference_cases_v1.json"), File("../../testdata/gate6/repeated_reference_cases_v1.json")).firstOrNull(File::isFile)
        ?: error("Cannot locate Gate 6 repeated reference fixture")
}
