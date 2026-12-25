package org.framechanics.app.lategate

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.lineage.SyntheticLineageEvidence
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LateGateRefusalCoordinatorTest {
    @Test fun `admitted event graph emits only explicit later gate refusals outside evidence roots`() {
        val sourceRoot = temporary("late-refusal-source")
        val event = File(sourceRoot, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct())) }
        val original = event.readText()
        val outputRoot = temporary("late-refusal-output")
        val outputs = LateGateRefusalCoordinator(LateGateDerivedStore(outputRoot) { "fixed" }).emitForEventGraph(event, listOf(sourceRoot))
        assertEquals(4, outputs.size)
        val decoded = outputs.map { LateGateEnvelopeCodec.decode(it.readText()) }.associateBy { it.stage }
        assertEquals("UNRESOLVED", JSONObject(decoded.getValue(LateGateStage.GATE5).resultPayloadJson).getJSONArray("selected_models").getString(0))
        assertEquals("INSUFFICIENT_DATA", JSONObject(decoded.getValue(LateGateStage.GATE8).resultPayloadJson).getString("status"))
        assertTrue(decoded.values.all { it.source.gate4ProductSha256 == LateGateSourceReader.admit(event).source.gate4ProductSha256 })
        assertTrue(decoded.values.all { it.lineageIntegrityStatus == "VERIFIED" })
        assertTrue(outputs.all { !it.canonicalFile.toPath().startsWith(sourceRoot.canonicalFile.toPath()) })
        assertFalse(outputs.any { JSONObject(LateGateEnvelopeCodec.decode(it.readText()).resultPayloadJson).has("physical_contact_established") })
        assertEquals(original, event.readText())
    }

    private fun temporary(prefix: String): File = Files.createTempDirectory(prefix).toFile()
}
