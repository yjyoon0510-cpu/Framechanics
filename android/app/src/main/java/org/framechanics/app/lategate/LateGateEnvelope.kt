package org.framechanics.app.lategate

import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate4.contract.EventContactGraphProduct
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.storage.IntegrityVerifier
import org.framechanics.app.lineage.ScientificLineageAdmission
import org.framechanics.app.lineage.ScientificLineageCodec
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageGraph
import org.framechanics.app.lineage.ScientificLineageValidator
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

const val LATE_GATE_ENVELOPE_SCHEMA = "org.framechanics.late_gate_envelope"
const val LATE_GATE_ENVELOPE_VERSION = "2.0.0"
enum class LateGateStage { GATE5, GATE6, GATE7, GATE8 }
data class LateGateSourceRef(
    val sessionId: String,
    val gate1ManifestSha256: String,
    val gate2ObservationIndexSha256: String,
    val gate4ProductSha256: String,
    val gate4SchemaName: String,
    val gate4SchemaVersion: String,
    val gate4AlgorithmId: String,
    val gate4AlgorithmVersion: String,
)
data class LateGateProvenance(
    val unitSemantics: String,
    val clockSemantics: String,
    val identifiability: Gate3Identifiability,
    val warnings: List<String>,
)
data class LateGateEnvelope(
    val stage: LateGateStage,
    val resultType: String,
    /** Canonical JSON object text; never a raw recording or a calibrated probability by implication. */
    val resultPayloadJson: String,
    val source: LateGateSourceRef,
    val provenance: LateGateProvenance,
    val resultNodeId: String,
    val lineageGraphJson: String,
    val lineageGraphSha256: String,
    val derivationSha256: String,
    val lineageIntegrityStatus: String = "VERIFIED",
    val schemaName: String = LATE_GATE_ENVELOPE_SCHEMA,
    val schemaVersion: String = LATE_GATE_ENVELOPE_VERSION,
)
data class AdmittedLateGateSource(val eventProduct: EventContactGraphProduct, val source: LateGateSourceRef, val lineageContext: org.framechanics.app.lineage.ScientificLineageContext)

object LateGateEnvelopeCodec {
    fun encode(value: LateGateEnvelope): String { validate(value); return json(value).toString(2) }
    fun decode(text: String): LateGateEnvelope {
        val root = JSONObject(text)
        require(root.getString("schema_name") == LATE_GATE_ENVELOPE_SCHEMA)
        require(root.getString("schema_version").substringBefore('.') == LATE_GATE_ENVELOPE_VERSION.substringBefore('.'))
        val source = root.getJSONObject("source"); val provenance = root.getJSONObject("provenance")
        val envelope = LateGateEnvelope(LateGateStage.valueOf(root.getString("stage")), root.getString("result_type"), root.getJSONObject("result_payload").toString(),
            LateGateSourceRef(source.getString("session_id"), source.getString("gate1_manifest_sha256"), source.getString("gate2_observation_index_sha256"), source.getString("gate4_product_sha256"), source.getString("gate4_schema_name"), source.getString("gate4_schema_version"), source.getString("gate4_algorithm_id"), source.getString("gate4_algorithm_version")),
            LateGateProvenance(provenance.getString("unit_semantics"), provenance.getString("clock_semantics"), Gate3Identifiability.valueOf(provenance.getString("identifiability")), (0 until provenance.getJSONArray("warnings").length()).map { provenance.getJSONArray("warnings").getString(it) }),
            root.getString("result_node_id"), root.getJSONObject("lineage_graph").toString(), root.getString("lineage_graph_sha256"), root.getString("derivation_sha256"), root.getString("lineage_integrity_status"),
            root.getString("schema_name"), root.getString("schema_version"))
        validate(envelope)
        return envelope
    }
    private fun json(value: LateGateEnvelope) = JSONObject().put("schema_name", value.schemaName).put("schema_version", value.schemaVersion).put("stage", value.stage.name).put("result_type", value.resultType).put("result_payload", JSONObject(value.resultPayloadJson)).put("source", JSONObject().put("session_id", value.source.sessionId).put("gate1_manifest_sha256", value.source.gate1ManifestSha256).put("gate2_observation_index_sha256", value.source.gate2ObservationIndexSha256).put("gate4_product_sha256", value.source.gate4ProductSha256).put("gate4_schema_name", value.source.gate4SchemaName).put("gate4_schema_version", value.source.gate4SchemaVersion).put("gate4_algorithm_id", value.source.gate4AlgorithmId).put("gate4_algorithm_version", value.source.gate4AlgorithmVersion)).put("provenance", JSONObject().put("unit_semantics", value.provenance.unitSemantics).put("clock_semantics", value.provenance.clockSemantics).put("identifiability", value.provenance.identifiability.name).put("warnings", value.provenance.warnings)).put("result_node_id", value.resultNodeId).put("lineage_graph", JSONObject(value.lineageGraphJson)).put("lineage_graph_sha256", value.lineageGraphSha256).put("derivation_sha256", value.derivationSha256).put("lineage_integrity_status", value.lineageIntegrityStatus)

    private fun validate(value: LateGateEnvelope) {
        require(value.lineageIntegrityStatus == "VERIFIED") { "INVALID_LINEAGE_STATUS" }
        val canonicalGraph = JSONObject(value.lineageGraphJson).toString(2)
        require(ScientificLineageDigests.sha256(canonicalGraph.toByteArray()) == value.lineageGraphSha256) { "LINEAGE_GRAPH_DIGEST_MISMATCH" }
        val graph = ScientificLineageCodec.decode(canonicalGraph)
        ScientificLineageValidator.requireValid(graph)
        require(graph.sessionId == value.source.sessionId && graph.gate4ProductSha256 == value.source.gate4ProductSha256) { "LINEAGE_SOURCE_MISMATCH" }
        val node = graph.nodes.singleOrNull { it.nodeId == value.resultNodeId } ?: throw IllegalArgumentException("RESULT_NODE_NOT_IN_LINEAGE")
        require(node.payloadSha256 == ScientificLineageDigests.sha256(JSONObject(value.resultPayloadJson).toString().toByteArray())) { "RESULT_PAYLOAD_NOT_DERIVED_NODE" }
        require(node.derivationSha256 == value.derivationSha256) { "RESULT_DERIVATION_DIGEST_MISMATCH" }
    }
}

object LateGateSourceReader {
    fun admit(eventProductFile: File): AdmittedLateGateSource {
        require(eventProductFile.isFile) { "Gate 4 product missing" }
        val product = Gate4ProductJsonCodec.decode(eventProductFile.readText())
        val digest = IntegrityVerifier.sha256(eventProductFile)
        val source = LateGateSourceRef(product.source.sessionId, product.source.gate1ManifestSha256, product.source.gate2ObservationIndexSha256, digest, product.schemaName, product.schemaVersion, product.algorithmId, product.algorithmVersion)
        return AdmittedLateGateSource(product, source, ScientificLineageAdmission.fromGate4(product, digest))
    }
}

class LateGateDerivedStore(private val derivedRoot: File, private val runId: () -> String = { "run_${UUID.randomUUID()}" }) {
    fun createRun(stage: LateGateStage, sessionId: String, sourceRoots: List<File>): File {
        val run = File(File(File(derivedRoot, stage.name.lowercase()), sessionId), runId())
        val path = run.canonicalFile.toPath()
        sourceRoots.forEach { require(!path.startsWith(it.canonicalFile.toPath())) { "Late-gate output must be outside source evidence" } }
        require(!run.exists() && run.mkdirs()) { "Cannot create late-gate run" }; return run
    }
    fun write(run: File, envelope: LateGateEnvelope): File {
        val target = File(run, "late_gate_envelope.json"); require(!target.exists()) { "Late-gate product already exists" }
        val temporary = File(run, "late_gate_envelope.json.tmp")
        FileOutputStream(temporary).use { output -> output.write(LateGateEnvelopeCodec.encode(envelope).toByteArray(StandardCharsets.UTF_8)); output.fd.sync() }
        try { Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE) } catch (_: AtomicMoveNotSupportedException) { Files.move(temporary.toPath(), target.toPath()) }
        return target
    }
}
