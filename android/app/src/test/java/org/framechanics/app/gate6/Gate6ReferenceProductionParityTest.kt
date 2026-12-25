package org.framechanics.app.gate6

import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

class Gate6ReferenceProductionParityTest {
    @Test fun `serialized synthetic spectra agree with production modal observations`() {
        val document = JSONObject(referenceFile().readText())
        val rate = document.getInt("sample_rate_hz")
        val size = document.getInt("sample_count")
        val analyzer = AcousticObservationAnalyzer()
        val cases = document.getJSONArray("cases")
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val result = analyzer.analyze(samples(case, rate, size), rate)
            val expected = case.getJSONArray("expected_frequencies_hz")
            for (frequencyIndex in 0 until expected.length()) {
                val frequency = expected.getDouble(frequencyIndex)
                assertTrue("${case.getString("case_id")}: ${result.modes}", result.modes.any { kotlin.math.abs(it.frequencyHz - frequency) <= rate.toDouble() / size })
            }
            if (expected.length() == 0) assertTrue(result.modes.isEmpty())
            assertTrue("${case.getString("case_id")}: ${result.transients}", result.transients.size >= case.optInt("minimum_transient_count", 0))
            assertTrue(result.modes.all { it.sourceAlternatives.contains(AcousticSourceAlternative.UNRELATED_ENVIRONMENT_CANDIDATE) })
        }
    }

    private fun samples(case: JSONObject, rate: Int, size: Int): DoubleArray = when (case.getString("generator")) {
        "silence" -> DoubleArray(size)
        "damped_tone" -> DoubleArray(size) { index -> exp(-case.getDouble("damping_per_second") * index / rate) * sin(2 * PI * case.getDouble("frequency_hz") * index / rate) }
        "two_tone" -> DoubleArray(size) { index ->
            val frequencies = case.getJSONArray("frequencies_hz"); val amplitudes = case.getJSONArray("amplitudes")
            (0 until frequencies.length()).sumOf { tone -> amplitudes.getDouble(tone) * sin(2 * PI * frequencies.getDouble(tone) * index / rate) }
        }
        "tone_with_unrelated_transient" -> DoubleArray(size) { index -> sin(2 * PI * case.getDouble("frequency_hz") * index / rate) }.also { samples -> samples[case.getInt("transient_sample_index")] += case.getDouble("transient_amplitude") }
        "broadband_noise_lcg" -> DoubleArray(size).also { samples ->
            var state = case.getLong("seed")
            samples.indices.forEach { index ->
                state = (1_664_525L * state + 1_013_904_223L) and 0xffff_ffffL
                samples[index] = state.toDouble() / 4_294_967_296.0 * 2.0 - 1.0
            }
        }
        "tone_with_speech_like_proxy" -> DoubleArray(size) { index ->
            val frequencies = case.getJSONArray("proxy_frequencies_hz"); val amplitudes = case.getJSONArray("proxy_amplitudes")
            sin(2 * PI * case.getDouble("frequency_hz") * index / rate) + (0 until frequencies.length()).sumOf { tone -> amplitudes.getDouble(tone) * sin(2 * PI * frequencies.getDouble(tone) * index / rate) }
        }
        else -> error("Unknown generator")
    }

    private fun referenceFile(): File = listOf(File("testdata/gate6/reference_cases_v1.json"), File("../testdata/gate6/reference_cases_v1.json"), File("../../testdata/gate6/reference_cases_v1.json")).firstOrNull(File::isFile)
        ?: error("Cannot locate Gate 6 reference fixture")
}
