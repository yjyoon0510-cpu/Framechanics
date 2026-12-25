package org.framechanics.app.lategate

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.lineage.SyntheticLineageEvidence
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LateGateEnvelopeTest {
    @Test fun `verified derivation graph survives envelope round trip`() {
        val root = temporary("lineage-envelope")
        val event = File(root, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct())) }
        val source = LateGateSourceReader.admit(event)
        val bound = LineageScientificExecutor.refusals(source.lineageContext).first()
        val original = LateGateAdapters.envelope(source, bound)
        val decoded = LateGateEnvelopeCodec.decode(LateGateEnvelopeCodec.encode(original))
        assertEquals(original.resultNodeId, decoded.resultNodeId)
        assertEquals(original.derivationSha256, decoded.derivationSha256)
        assertEquals("VERIFIED", decoded.lineageIntegrityStatus)
    }

    @Test fun `altered result payload or lineage digest is rejected`() {
        val root = temporary("lineage-tamper")
        val event = File(root, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct())) }
        val source = LateGateSourceReader.admit(event)
        val envelope = LateGateAdapters.envelope(source, LineageScientificExecutor.refusals(source.lineageContext).first())
        val encoded = JSONObject(LateGateEnvelopeCodec.encode(envelope))
        encoded.getJSONObject("result_payload").put("mass_ratio_first_over_second", 99.0)
        var rejected = false
        try { LateGateEnvelopeCodec.decode(encoded.toString()) } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
        val alteredGraph = JSONObject(LateGateEnvelopeCodec.encode(envelope)).put("lineage_graph_sha256", "00")
        rejected = false
        try { LateGateEnvelopeCodec.decode(alteredGraph.toString()) } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
    }

    @Test fun `derived output cannot be nested under source root`() {
        val root = temporary("late-gate")
        var rejected = false
        try { LateGateDerivedStore(root).createRun(LateGateStage.GATE6, "s", listOf(root)) } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
    }

    private fun temporary(prefix: String): File = Files.createTempDirectory(prefix).toFile()
}
