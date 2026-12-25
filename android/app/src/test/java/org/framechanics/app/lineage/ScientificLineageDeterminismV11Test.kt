package org.framechanics.app.lineage

import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScientificLineageDeterminismV11Test {
    @Test fun `execution telemetry does not alter semantic id or scientific derivation`() {
        val firstPayload = JSONObject().put("status", "NOT_IDENTIFIABLE")
            .put("performance", JSONObject().put("retained_count", 2).put("runtime_nanos", 10)).toString()
        val secondPayload = JSONObject().put("performance", JSONObject().put("runtime_nanos", 999).put("retained_count", 2))
            .put("status", "NOT_IDENTIFIABLE").toString()
        val firstId = ScientificLineageFactory.semanticId("result", firstPayload)
        val secondId = ScientificLineageFactory.semanticId("result", secondPayload)
        val first = node(firstId, firstPayload)
        val second = node(secondId, secondPayload)
        assertEquals(firstId, secondId)
        assertEquals(first.canonicalScientificPayloadJson, second.canonicalScientificPayloadJson)
        assertEquals(first.canonicalScientificPayloadSha256, second.canonicalScientificPayloadSha256)
        assertEquals(first.derivationSha256, second.derivationSha256)
        assertNotEquals(first.payloadSha256, second.payloadSha256)
    }

    @Test fun `ancestry and dependency input ordering is canonical`() {
        val payload = JSONObject().put("status", "NOT_IDENTIFIABLE").toString()
        val first = node("result:stable", payload, listOf("source:b", "source:a"), listOf("dep:b", "dep:a"))
        val second = node("result:stable", payload, listOf("source:a", "source:b"), listOf("dep:a", "dep:b"))
        assertEquals(first.derivationSha256, second.derivationSha256)
        assertEquals(first.sourceNodeIds, second.sourceNodeIds)
        assertEquals(first.dependencyGroupIds, second.dependencyGroupIds)
    }

    @Test fun `scientific mutation changes semantic id and derivation`() {
        val firstPayload = JSONObject().put("body_count", 2).toString()
        val secondPayload = JSONObject().put("body_count", 3).toString()
        val firstId = ScientificLineageFactory.semanticId("result", firstPayload)
        val secondId = ScientificLineageFactory.semanticId("result", secondPayload)
        assertNotEquals(firstId, secondId)
        assertNotEquals(node(firstId, firstPayload).derivationSha256, node(secondId, secondPayload).derivationSha256)
    }

    @Test fun `execution records round trip without entering scientific identity`() {
        val payload = JSONObject().put("status", "NOT_IDENTIFIABLE").toString()
        val result = node(ScientificLineageFactory.semanticId("result", payload), payload)
        val source = node("source:a", JSONObject().put("source", true).toString())
        val record = ScientificExecutionRecordFactory.create(result.nodeId, 42L, JSONObject().put("peak_rss_bytes", 12).toString())
        val graph = ScientificLineageGraph("graph", "session", "gate4", listOf(source, result),
            listOf(ScientificLineageEdge(source.nodeId, result.nodeId, LineageEdgeKind.DERIVED_FROM)), executionRecords = listOf(record))
        val decoded = ScientificLineageCodec.decode(ScientificLineageCodec.encode(graph))
        assertEquals(result.derivationSha256, decoded.nodes.single { it.nodeId == result.nodeId }.derivationSha256)
        assertEquals(42L, decoded.executionRecords.single().elapsedNanos)
        assertTrue(decoded.executionRecords.single().executionId.isNotBlank())
    }

    @Test fun `historical version 1 node and graph remain valid`() {
        val payload = JSONObject().put("status", "NOT_IDENTIFIABLE").toString()
        val historical = node("historical", payload, schemaVersion = "1.0.0")
        val graph = ScientificLineageGraph("historical_graph", "session", "gate4", listOf(historical), emptyList(),
            schemaVersion = "1.0.0")
        val decoded = ScientificLineageCodec.decode(ScientificLineageCodec.encode(graph))
        assertEquals("1.0.0", decoded.schemaVersion)
        assertEquals("1.0.0", decoded.nodes.single().schemaVersion)
        assertEquals(null, decoded.nodes.single().canonicalScientificPayloadSha256)
    }

    private fun node(
        id: String,
        payload: String,
        sources: List<String> = emptyList(),
        dependencies: List<String> = emptyList(),
        schemaVersion: String = SCIENTIFIC_LINEAGE_VERSION,
    ) = ScientificLineageFactory.node(
        id, LineageNodeKind.GENERALIZED_GLOBAL_SHARED_LATENT_MIXTURE, LineageGate.GATE7,
        "test", "1.0.0", sources, emptyList(), emptyList(), null, null, null,
        emptyList(), dependencies, Gate3Identifiability.NOT_IDENTIFIABLE, listOf("B", "A"),
        "SYNTHETICALLY_VERIFIED", EvidenceClass.SYNTHETIC_TEST, payload, schemaVersion,
    )
}
