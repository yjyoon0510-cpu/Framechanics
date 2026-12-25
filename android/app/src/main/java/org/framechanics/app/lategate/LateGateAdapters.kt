package org.framechanics.app.lategate

import org.framechanics.app.lineage.ScientificLineageCodec
import org.framechanics.app.lineage.ScientificLineageDigests

/**
 * The only accepted serialization adapter. It cannot accept a bare Gate 5–8 result: the result
 * must have been computed by [LineageScientificExecutor] and must already exist as a verified
 * derivation node in its lineage graph.
 */
object LateGateAdapters {
    fun envelope(source: AdmittedLateGateSource, result: LineageBoundScientificResult): LateGateEnvelope {
        require(result.context.graph.sessionId == source.source.sessionId) { "RESULT_LINEAGE_SESSION_MISMATCH" }
        require(result.context.graph.gate4ProductSha256 == source.source.gate4ProductSha256) { "RESULT_LINEAGE_GATE4_DIGEST_MISMATCH" }
        val node = result.context.graph.nodes.singleOrNull { it.nodeId == result.resultNodeId }
            ?: throw IllegalArgumentException("RESULT_NODE_NOT_IN_LINEAGE")
        require(node.payloadJson == result.resultPayloadJson) { "RESULT_PAYLOAD_NOT_COMPUTED_NODE" }
        val graphJson = ScientificLineageCodec.encode(result.context.graph)
        return LateGateEnvelope(
            result.stage, result.resultType, result.resultPayloadJson, source.source,
            LateGateProvenance(result.unitSemantics, result.clockSemantics, result.identifiability, result.warnings),
            result.resultNodeId, graphJson, ScientificLineageDigests.sha256(graphJson.toByteArray()), node.derivationSha256,
        ).also { LateGateEnvelopeCodec.encode(it) }
    }
}
