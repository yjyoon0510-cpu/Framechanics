package org.framechanics.app.lineage

import java.nio.charset.StandardCharsets
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScientificCanonicalJsonStreamingTest {
    @Test fun `streaming digest exactly equals historic materialized canonical digest for nested payload`() {
        assertEquivalent(JSONObject().put("string", "line\\n\u03bc").toString())
        assertEquivalent(JSONObject().put("decimal", 1.25).toString())
        assertEquivalent(JSONObject().put("integer", 1).toString())
        assertEquivalent(JSONObject().put("null", JSONObject.NULL).toString())
        assertEquivalent(JSONObject().put("kotlin_collection", listOf("a", 2, mapOf("z" to true))).toString())
        val payload = JSONObject()
            .put("z", JSONArray().put(3).put(JSONObject().put("quote", "line\\n\u03bc").put("elapsed_nanos", 7)))
            .put("a", JSONObject().put("created_at", "volatile").put("integer", 1).put("decimal", 1.25).put("null", JSONObject.NULL))
            .put("status", "NOT_IDENTIFIABLE")
            .toString()
        assertEquivalent(payload)
    }

    @Test fun `streaming digest is map-order invariant but list-order sensitive`() {
        val first = JSONObject().put("b", 2).put("a", JSONArray().put("x").put("y")).toString()
        val reorderedMap = JSONObject().put("a", JSONArray().put("x").put("y")).put("b", 2).toString()
        val reorderedList = JSONObject().put("a", JSONArray().put("y").put("x")).put("b", 2).toString()
        assertEquals(historicDigest(first), ScientificCanonicalJson.scientificDigest(first))
        assertEquals(ScientificCanonicalJson.scientificDigest(first), ScientificCanonicalJson.scientificDigest(reorderedMap))
        assertNotEquals(ScientificCanonicalJson.scientificDigest(first), ScientificCanonicalJson.scientificDigest(reorderedList))
    }

    @Test fun `streaming digest preserves historic omission rules at every map depth`() {
        val baseline = JSONObject().put("scientific", JSONObject().put("value", 3)).toString()
        val telemetry = JSONObject().put("digest", "ignored").put("scientific", JSONObject().put("value", 3).put("cache_key", "ignored").put("payload_sha256", "ignored"))
            .put("runtime_nanos", 4).toString()
        assertEquals(historicDigest(baseline), ScientificCanonicalJson.scientificDigest(telemetry))
    }

    @Test fun `digest-only lineage node preserves exact payload and reproducible canonical digest without canonical copy`() {
        val payload = JSONObject().put("z", JSONArray().put(1).put(2)).put("a", "value").toString()
        val node = ScientificLineageFactory.node(
            "streaming", LineageNodeKind.WORLD_STATE_HYPOTHESIS, LineageGate.GATE3, "test", "1.0.0",
            emptyList(), emptyList(), emptyList(), null, null, null, emptyList(), emptyList(),
            Gate3Identifiability.NOT_IDENTIFIABLE, emptyList(), "SYNTHETICALLY_VERIFIED", EvidenceClass.SYNTHETIC_TEST,
            payload, materializeCanonicalScientificPayload = false,
        )
        assertNull(node.canonicalScientificPayloadJson)
        assertEquals(historicDigest(payload), node.canonicalScientificPayloadSha256)
        assertTrue(!node.canonicalScientificPayloadMaterialized)
        ScientificLineageValidator.requireValid(ScientificLineageGraph("streaming", "session", "gate4", listOf(node), emptyList()))
        val decoded = ScientificLineageCodec.decode(ScientificLineageCodec.encode(ScientificLineageGraph("streaming", "session", "gate4", listOf(node), emptyList())))
        assertNull(decoded.nodes.single().canonicalScientificPayloadJson)
        assertTrue(!decoded.nodes.single().canonicalScientificPayloadMaterialized)
    }

    private fun historicDigest(payload: String): String =
        ScientificLineageDigests.sha256(ScientificCanonicalJson.scientific(payload).toByteArray(StandardCharsets.UTF_8))

    private fun assertEquivalent(payload: String) =
        assertEquals(ScientificCanonicalJson.scientific(payload), candidateCanonical(JSONObject(payload)))
            .also { assertEquals(historicDigest(payload), ScientificCanonicalJson.scientificDigest(payload)) }

    private fun candidateCanonical(value: Any?): String = when (value) {
        is JSONObject -> JSONObject().also { skeleton -> value.keys().asSequence().toList().sorted().filterNot { key ->
            val lower = key.lowercase()
            lower in setOf("execution_id", "created_at", "created_at_epoch_ms", "started_at", "finished_at", "runtime_nanos", "runtime_nanoseconds", "elapsed_nanos", "measured_elapsed_nanos", "wall_clock_nanos", "cpu_time_nanos", "cache_key") || lower.endsWith("sha256") || lower.endsWith("_digest") || lower == "digest"
        }.forEach { key -> skeleton.put(key, JSONObject.NULL) } }.keys().asSequence().toList().joinToString(prefix = "{", postfix = "}", separator = ",") { key -> JSONObject.quote(key) + ":" + candidateCanonical(value.get(key)) }
        is JSONArray -> (0 until value.length()).joinToString(prefix = "[", postfix = "]", separator = ",") { index -> candidateCanonical(value.get(index)) }
        is Collection<*> -> value.joinToString(prefix = "[", postfix = "]", separator = ",") { item -> candidateCanonical(item) }
        is Map<*, *> -> candidateCanonical(JSONObject(value))
        JSONObject.NULL, null -> "null"
        is String -> JSONObject.quote(value)
        is Boolean -> if (value) "true" else "false"
        is Number -> JSONObject.numberToString(value)
        else -> error("unsupported")
    }
}
