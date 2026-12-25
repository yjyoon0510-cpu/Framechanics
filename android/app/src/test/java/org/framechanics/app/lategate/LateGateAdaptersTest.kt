package org.framechanics.app.lategate

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.lineage.SyntheticLineageEvidence
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LateGateAdaptersTest {
    @Test fun `adapter accepts executor-bound result and preserves refusal`() {
        val sourceRoot = temporary("late-adapter-source")
        val eventFile = File(sourceRoot, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct())) }
        val original = eventFile.readText()
        val admitted = LateGateSourceReader.admit(eventFile)
        val bound = LineageScientificExecutor.refusals(admitted.lineageContext).first()
        val refusal = LateGateAdapters.envelope(admitted, bound)
        val outputRoot = temporary("late-adapter-output")
        val store = LateGateDerivedStore(outputRoot, { "synthetic-refusal" })
        val output = store.write(store.createRun(LateGateStage.GATE5, admitted.source.sessionId, listOf(sourceRoot)), refusal)
        val decoded = LateGateEnvelopeCodec.decode(output.readText())
        assertEquals(Gate3Identifiability.INSUFFICIENT_DATA, decoded.provenance.identifiability)
        assertEquals("NO_ADMITTED_METRIC_KINEMATICS_OR_CALIBRATION", JSONObject(decoded.resultPayloadJson).getJSONArray("diagnostics").getString(0))
        assertEquals(original, eventFile.readText())
        assertFalse(output.canonicalFile.toPath().startsWith(sourceRoot.canonicalFile.toPath()))
        assertTrue(decoded.lineageGraphJson.contains(decoded.resultNodeId))
    }

    private fun temporary(prefix: String): File = Files.createTempDirectory(prefix).toFile()
}
