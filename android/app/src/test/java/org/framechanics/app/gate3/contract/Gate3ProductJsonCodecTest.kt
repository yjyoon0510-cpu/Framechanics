package org.framechanics.app.gate3.contract

import org.framechanics.app.gate3.Gate3AnonymousBodyAnalyzer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Gate3ProductJsonCodecTest {
    @Test
    fun `product round trips all explicit empty and identifiability states`() {
        val product = emptyProduct()

        val decoded = Gate3ProductJsonCodec.decode(Gate3ProductJsonCodec.encode(product))

        assertEquals(product, decoded)
    }

    @Test
    fun `compatible unknown minor version remains readable`() {
        val json = JSONObject(Gate3ProductJsonCodec.encode(emptyProduct()))
            .put("schema_version", "1.99.7")
            .put("future_field", "ignored")

        val decoded = Gate3ProductJsonCodec.decode(json.toString())

        assertEquals("1.99.7", decoded.schemaVersion)
    }

    @Test
    fun `legacy unscoped count remains readable but cannot inherit candidate scope`() {
        val json = JSONObject(Gate3ProductJsonCodec.encode(emptyProduct()))
            .put("schema_version", "1.0.0")
        json.remove("body_count_scope")

        val decoded = Gate3ProductJsonCodec.decode(json.toString())

        assertEquals(Gate3BodyCountScope.LEGACY_UNSCOPED, decoded.bodyCountScope)
    }

    @Test
    fun `unknown major version is rejected`() {
        val json = JSONObject(Gate3ProductJsonCodec.encode(emptyProduct()))
            .put("schema_version", "2.0.0")

        assertThrows(UnsupportedGate3ProductVersionException::class.java) {
            Gate3ProductJsonCodec.decode(json.toString())
        }
    }

    private fun emptyProduct() = AnonymousBodyObservationProduct(
        source = Gate3SourceRef(
            sessionId = "session_test",
            gate1ManifestSha256 = "a".repeat(64),
            gate2ObservationIndexSha256 = "b".repeat(64),
            gate2SchemaName = "org.framechanics.observation_index",
            gate2SchemaVersion = "1.0.0",
            gate2AlgorithmId = "org.framechanics.gate2.indexer",
            gate2AlgorithmVersion = "1.0.0",
            gate2VideoStreamId = "video_primary",
            gate2VideoArtifactSha256 = "c".repeat(64),
            cameraMp4AssociationStatus = "ASSOCIATION_AMBIGUOUS",
            cameraMp4AssociationIdentifiability = "NOT_IDENTIFIABLE",
            cameraMp4MappingApplied = false,
        ),
        configuration = Gate3AnonymousBodyAnalyzer.defaultConfiguration(),
        decodedFrames = emptyList(),
        featureObservationsArtifact = Gate3DerivedArtifactRef(
            "derived_gate3_feature_observations",
            "feature_observations.jsonl",
            "application/x-ndjson",
            0,
            0,
            "d".repeat(64),
            listOf("raw_video"),
        ),
        tracklets = emptyList(),
        globalMotion = emptyList(),
        motionGroups = emptyList(),
        bodyHypotheses = emptyList(),
        identityLinkCandidates = emptyList(),
        globalIdentityHypotheses = emptyList(),
        identityWeightSemantics = Gate3WeightSemantics.RELATIVE_SCORE,
        bodyCountMinimum = 0,
        bodyCountMaximum = 0,
        bodyCountIdentifiability = Gate3Identifiability.INSUFFICIENT_DATA,
        pruningDiagnostics = emptyList(),
        diagnostics = listOf(
            Gate3Diagnostic("NO_BODY_EVIDENCE", "INFO", "No body evidence was observed"),
        ),
        performance = Gate3Performance(0, 0, 0, null, 0, 0),
        validationStatus = Gate3ValidationStatus.IMPLEMENTED,
    )
}
