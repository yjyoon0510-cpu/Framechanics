package org.framechanics.app.gate3.reference

import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.gate3Frame
import org.framechanics.app.gate3.hypothesis.AnonymousBodyHypothesisEngine
import org.framechanics.app.gate3.syntheticMotionGroup
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Gate3ReferenceProductionParityTest {
    private val configuration = Gate3AnonymousBodyAnalyzer.defaultConfiguration()

    @Test
    fun `production identity layer agrees with independent reference on selected fixtures`() {
        val document = JSONObject(referenceFile().readText())
        assertEquals("RELATIVE_SCORE_NOT_PROBABILITY", document.getString("score_semantics"))
        val cases = document.getJSONArray("cases")

        listOf("case_01", "case_02", "case_03").forEach { caseId ->
            val fixture = cases.objectWithId(caseId)
            val result = runProduction(fixture)
            assertEquals(
                "$caseId body count",
                fixture.getJSONObject("expected").getInt("body_count"),
                result.bodyCountMaximum,
            )
            assertEquals(0, result.bodyCountMinimum)
        }

        val ambiguous = cases.objectWithId("case_06")
        val productionAmbiguous = runProduction(ambiguous)
        val referenceAmbiguous = ambiguous.getJSONObject("reference_identity")
        assertEquals("NOT_IDENTIFIABLE", referenceAmbiguous.getString("identifiability"))
        assertEquals(2, productionAmbiguous.globalIdentityHypotheses.size)
        assertTrue(productionAmbiguous.globalIdentityHypotheses.all {
            it.identifiability == Gate3Identifiability.NOT_IDENTIFIABLE
        })

        val unique = cases.objectWithId("case_05")
        val productionUnique = runProduction(unique)
        assertEquals("WEAKLY_IDENTIFIABLE", unique.getJSONObject("reference_identity").getString("identifiability"))
        assertTrue(productionUnique.identityLinks.isNotEmpty())
        assertTrue(productionUnique.globalIdentityHypotheses.first().identifiability != Gate3Identifiability.NOT_IDENTIFIABLE)
    }

    private fun runProduction(fixture: JSONObject): org.framechanics.app.gate3.hypothesis.BodyHypothesisOutput {
        val frameCount = fixture.getInt("frame_count")
        val observations = fixture.getJSONArray("observations").objects()
            .filter { !it.getString("region_id").startsWith("merged_") && !it.getString("region_id").contains("fragment") }
        val timeByFrame = observations.groupBy { it.getInt("frame") }
            .mapValues { (_, rows) -> rows.first().getLong("presentation_time_us") }
        val frames = (0 until frameCount).map { index ->
            gate3Frame(index).copy(decoderPresentationTimeUs = timeByFrame[index] ?: index * 33_333L)
        }
        val groups = observations.mapIndexed { rowIndex, row ->
            val frame = frames[row.getInt("frame")]
            val region = row.getString("region_id")
            syntheticMotionGroup(
                id = "${region}_${rowIndex}",
                frame = frame,
                x = row.getDouble("x"),
                y = row.getDouble("y"),
                dx = 0.0,
                trackletPrefix = "${region}_track_",
            )
        }
        return AnonymousBodyHypothesisEngine(configuration).build(frames, groups, emptyList())
    }

    private fun referenceFile(): File {
        val candidates = listOf(
            File("testdata/gate3/reference_cases_v1.json"),
            File("../testdata/gate3/reference_cases_v1.json"),
            File("../../testdata/gate3/reference_cases_v1.json"),
        )
        return requireNotNull(candidates.firstOrNull(File::isFile)) {
            "Cannot locate testdata/gate3/reference_cases_v1.json from ${File(".").canonicalPath}"
        }
    }

    private fun JSONArray.objectWithId(id: String): JSONObject = objects().single { it.getString("case_id") == id }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
}
