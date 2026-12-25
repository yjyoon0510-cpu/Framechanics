package org.framechanics.app.result

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Versioned, test-side V7 administrative persistence capabilities.
 *
 * This class deliberately owns no scientific result or alternate run-state
 * machine. Every report/export decision is derived from the sealed state
 * owned by [V7DurableOrchestrator]. A production Android caller supplies the
 * orchestrator with its `targetContext.filesDir` V7 campaign root; JVM tests
 * supply a disposable equivalent root.
 */
class V7AdministrativeCapabilities(
    private val engine: V7DurableOrchestrator,
    private val probeTransport: ProbeTransport = LocalProbeTransport,
) {
    enum class ProbeStatus {
        PROBE_OK, PROBE_MISSING, PROBE_CONTENT_MISMATCH, PROBE_FILESYSTEM_ERROR,
        PROBE_TRANSPORT_ERROR, PROBE_ROOT_MISMATCH, PROBE_REAL_KIND_FORBIDDEN,
    }
    enum class CleanupStatus { DENIED_ARCHIVE_UNVERIFIED, ELIGIBLE_NOT_AUTOMATIC }
    class CapabilityFailure(val code: String) : IllegalStateException(code)
    class ProbeTransportFailure(message: String) : IllegalStateException(message)
    fun interface ProbeTransport { fun write(file: File, bytes: ByteArray) }
    object LocalProbeTransport : ProbeTransport {
        override fun write(file: File, bytes: ByteArray) {
            FileOutputStream(file).use { output -> output.write(bytes); output.fd.sync() }
        }
    }
    data class ProbeResult(
        val status: ProbeStatus,
        val probeId: String,
        val operation: String,
        val root: String,
        val payloadSha256: String?,
        val diagnostic: String,
    )
    data class HostVerification(val verified: Boolean, val code: String, val manifestSha256: String?)
    data class CleanupEligibility(val status: CleanupStatus, val diagnostic: String)

    companion object {
        const val SCHEMA = "post_v1_7_theoretical_reverification_v7_admin_capabilities_v1"
        private const val ADMIN_KIND = "ADMIN_SHADOW_RUN"
        private const val REPORT = "terminal_reverification_report.json"
        private const val STATE = "run_state.json"
        private const val SEAL = "run_state.sha256"
        private const val EXPORT_MANIFEST = "export_manifest.json"
        private const val ARCHIVE_MANIFEST = "archive_manifest.json"
        private const val RECEIPT = "host_receipt.json"
        private const val RECEIPT_SEAL = "host_receipt.sha256"

        /** Host-only: no engine, device, instrumentation, or source tree is consulted. */
        fun verifyHostArchive(archive: File): HostVerification {
            return try {
                val manifestFile = File(archive, ARCHIVE_MANIFEST)
                val receiptFile = File(archive, RECEIPT)
                val receiptSeal = File(archive, RECEIPT_SEAL)
                if (!manifestFile.isFile || !receiptFile.isFile || !receiptSeal.isFile) return HostVerification(false, "HOST_ARCHIVE_REQUIRED_ARTIFACT_MISSING", null)
                val manifestBytes = manifestFile.readBytes()
                val manifestSha = sha(manifestBytes)
                val manifest = JSONObject(manifestBytes.toString(Charsets.UTF_8))
                if (manifest.optString("schema") != SCHEMA || manifest.optString("kind") != "HOST_ARCHIVE") return HostVerification(false, "HOST_ARCHIVE_MANIFEST_MALFORMED", manifestSha)
                val receiptBytes = receiptFile.readBytes()
                if (sha(receiptBytes) != receiptSeal.readText().trim()) return HostVerification(false, "HOST_RECEIPT_DIGEST_MISMATCH", manifestSha)
                val receipt = JSONObject(receiptBytes.toString(Charsets.UTF_8))
                if (receipt.optString("manifest_sha256") != manifestSha || receipt.optString("verification") != "PASS") return HostVerification(false, "HOST_RECEIPT_BINDING_MISMATCH", manifestSha)
                val artifacts = manifest.getJSONArray("artifacts")
                val required = setOf(STATE, SEAL, REPORT)
                val names = mutableSetOf<String>()
                for (index in 0 until artifacts.length()) {
                    val artifact = artifacts.getJSONObject(index)
                    val name = artifact.getString("name")
                    if (!names.add(name) || !safeLeaf(name)) return HostVerification(false, "HOST_ARCHIVE_DUPLICATE_OR_UNSAFE_ARTIFACT", manifestSha)
                    val file = File(archive, name)
                    if (!file.isFile || sha(file.readBytes()) != artifact.getString("sha256")) return HostVerification(false, "HOST_ARCHIVE_ARTIFACT_DIGEST_MISMATCH", manifestSha)
                }
                if (!names.containsAll(required)) return HostVerification(false, "HOST_ARCHIVE_REQUIRED_ARTIFACT_MISSING", manifestSha)
                val state = JSONObject(File(archive, STATE).readText())
                val reportBytes = File(archive, REPORT).readBytes()
                if (state.optString("schema") != V7DurableOrchestrator.SCHEMA || state.optString("campaign") != V7DurableOrchestrator.CAMPAIGN ||
                    state.optString("run_id") != manifest.optString("run_id") || state.optString("lifecycle") != "TERMINAL" ||
                    state.optString("terminal_report_sha256") != sha(reportBytes) || manifest.optString("terminal_report_sha256") != sha(reportBytes) ||
                    receipt.optString("terminal_report_sha256") != sha(reportBytes) || state.getJSONObject("identity").toString() != manifest.getJSONObject("identity").toString()) {
                    return HostVerification(false, "HOST_ARCHIVE_IDENTITY_OR_REPORT_BINDING_MISMATCH", manifestSha)
                }
                HostVerification(true, "HOST_ARCHIVE_VERIFIED", manifestSha)
            } catch (_: Throwable) { HostVerification(false, "HOST_ARCHIVE_MALFORMED", null) }
        }

        private fun safeLeaf(name: String) = name.matches(Regex("[A-Za-z0-9_.-]+")) && !name.contains("..")
        private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
    }

    /** The only capability root: nested in the authoritative V7 journal root. */
    fun authoritativeRoot(): File {
        val parent = engine.authoritativeJournalRoot()
        val root = File(parent, "v7_admin_capabilities")
        if (!root.exists() && !root.mkdirs()) throw CapabilityFailure("ADMIN_ROOT_CREATE_FAILED")
        if (root.canonicalFile.parentFile != parent) throw CapabilityFailure("ADMIN_ROOT_MISMATCH")
        return root.canonicalFile
    }

    /** Rejects evidence rooted anywhere other than the one authoritative capability namespace. */
    fun validateAuthoritativeRoot(candidate: File): ProbeStatus = try {
        if (candidate.canonicalFile == authoritativeRoot()) ProbeStatus.PROBE_OK else ProbeStatus.PROBE_ROOT_MISMATCH
    } catch (_: Throwable) { ProbeStatus.PROBE_ROOT_MISMATCH }

    fun probeCreate(probeId: String, runKind: V7DurableOrchestrator.RunKind): ProbeResult = probe(probeId, runKind, "CREATE") { file ->
        if (file.exists()) throw CapabilityFailure("PROBE_IDENTITY_CONFLICT")
        file.parentFile?.mkdirs()
        if (!file.createNewFile()) throw CapabilityFailure("PROBE_FILESYSTEM_ERROR")
        ByteArray(0)
    }

    fun probeWrite(probeId: String, runKind: V7DurableOrchestrator.RunKind, payload: ByteArray): ProbeResult = probe(probeId, runKind, "WRITE") { file ->
        if (!file.isFile) throw MissingProbe()
        probeTransport.write(file, payload)
        val readback = file.readBytes()
        if (!readback.contentEquals(payload)) throw CapabilityFailure("PROBE_WRITE_READBACK_MISMATCH")
        readback
    }

    fun probeRead(probeId: String, runKind: V7DurableOrchestrator.RunKind): ProbeResult = probe(probeId, runKind, "READ") { file ->
        if (!file.isFile) throw MissingProbe()
        file.readBytes()
    }

    fun probeCompare(probeId: String, runKind: V7DurableOrchestrator.RunKind, expected: ByteArray): ProbeResult = probe(probeId, runKind, "COMPARE") { file ->
        if (!file.isFile) throw MissingProbe()
        val actual = file.readBytes()
        if (!actual.contentEquals(expected)) throw ContentMismatch()
        actual
    }

    fun probeDelete(probeId: String, runKind: V7DurableOrchestrator.RunKind): ProbeResult = probe(probeId, runKind, "DELETE") { file ->
        if (!file.isFile) throw MissingProbe()
        if (!file.delete()) throw CapabilityFailure("PROBE_DELETE_FAILED")
        ByteArray(0)
    }

    fun probeVerifyDeleted(probeId: String, runKind: V7DurableOrchestrator.RunKind): ProbeResult = probe(probeId, runKind, "VERIFY_DELETE") { file ->
        if (file.exists()) throw CapabilityFailure("PROBE_DELETE_NOT_VERIFIED")
        ByteArray(0)
    }

    /** Persists report bytes only; recovery can later bind the same exact bytes. */
    fun stageTerminalReport(id: String, identity: V7DurableOrchestrator.Identity): String {
        val state = terminalCandidate(id, identity)
        val bytes = reportBytes(state)
        val file = File(engine.runDirectory(id), REPORT)
        if (file.exists()) {
            if (!file.readBytes().contentEquals(bytes)) throw CapabilityFailure("CONFLICTING_TERMINAL_REPORT")
        } else atomicCreate(file, bytes)
        val persisted = file.readBytes()
        if (!persisted.contentEquals(bytes)) throw CapabilityFailure("TERMINAL_REPORT_READBACK_MISMATCH")
        return engine.sha256(persisted)
    }

    /** Persist report -> read back -> hash-bind durable state -> read back -> TERMINAL. */
    fun terminalize(id: String, identity: V7DurableOrchestrator.Identity): JSONObject {
        val state = terminalCandidate(id, identity)
        val reportSha = stageTerminalReport(id, identity)
        val reportFile = File(engine.runDirectory(id), REPORT)
        verifyReport(state, reportFile, reportSha)
        state.put("terminal_report_sha256", reportSha)
        val hashBound = engine.persistAdministrativeState(id, state)
        if (hashBound.optString("terminal_report_sha256") != reportSha) throw CapabilityFailure("TERMINAL_REPORT_HASH_BIND_READBACK_FAILED")
        hashBound.put("lifecycle", "TERMINAL")
        val terminal = engine.persistAdministrativeState(id, hashBound)
        verifyTerminalState(terminal, reportFile)
        return terminal
    }

    fun verifyTerminalReport(id: String, identity: V7DurableOrchestrator.Identity): String {
        val state = engine.readBoundState(id, identity)
        val file = File(engine.runDirectory(id), REPORT)
        val digest = state.optString("terminal_report_sha256")
        if (digest.length != 64) throw CapabilityFailure("MISSING_REQUIRED_TERMINAL_REPORT_HASH")
        verifyReport(state, file, digest)
        return digest
    }

    fun exportEvidence(id: String, identity: V7DurableOrchestrator.Identity): File {
        val state = engine.readBoundState(id, identity)
        val reportSha = verifyTerminalReport(id, identity)
        if (state.optString("lifecycle") != "TERMINAL") throw CapabilityFailure("EXPORT_REQUIRES_TERMINAL_STATE")
        val destination = safeChild(File(authoritativeRoot(), "exports"), id)
        if (destination.exists()) throw CapabilityFailure("CONFLICTING_EXPORT_DESTINATION")
        val stage = safeChild(File(authoritativeRoot(), ".export-stage"), "$id-${System.nanoTime()}")
        if (!stage.mkdirs()) throw CapabilityFailure("EXPORT_STAGE_CREATE_FAILED")
        try {
            val source = engine.runDirectory(id)
            val names = listOf(STATE, SEAL, REPORT)
            names.forEach { name -> copyExact(File(source, name), File(stage, name)) }
            val manifest = manifest("EXPORT", id, state, reportSha, names.map { artifact(it, File(stage, it).readBytes()) })
            atomicCreate(File(stage, EXPORT_MANIFEST), manifest.toString().toByteArray())
            if (!stage.renameTo(destination)) throw CapabilityFailure("EXPORT_DESTINATION_CREATE_FAILED")
            return destination
        } catch (error: Throwable) { stage.deleteRecursively(); throw error }
    }

    fun createHostArchive(id: String, identity: V7DurableOrchestrator.Identity): File {
        val export = safeChild(File(authoritativeRoot(), "exports"), id)
        if (!export.isDirectory) throw CapabilityFailure("AUTHORITATIVE_EXPORT_MISSING")
        val state = engine.readBoundState(id, identity)
        val reportSha = verifyTerminalReport(id, identity)
        val destination = safeChild(File(authoritativeRoot(), "host_archives"), id)
        if (destination.exists()) throw CapabilityFailure("CONFLICTING_HOST_ARCHIVE")
        val stage = safeChild(File(authoritativeRoot(), ".archive-stage"), "$id-${System.nanoTime()}")
        if (!stage.mkdirs()) throw CapabilityFailure("HOST_ARCHIVE_STAGE_CREATE_FAILED")
        try {
            val names = listOf(STATE, SEAL, REPORT, EXPORT_MANIFEST)
            names.forEach { name -> copyExact(File(export, name), File(stage, name)) }
            val manifest = manifest("HOST_ARCHIVE", id, state, reportSha, names.map { artifact(it, File(stage, it).readBytes()) })
            val manifestBytes = manifest.toString().toByteArray()
            atomicCreate(File(stage, ARCHIVE_MANIFEST), manifestBytes)
            val receipt = JSONObject().put("schema", SCHEMA).put("campaign", V7DurableOrchestrator.CAMPAIGN).put("run_id", id)
                .put("archive_identity", id).put("manifest_sha256", engine.sha256(manifestBytes)).put("terminal_report_sha256", reportSha)
                .put("verification", "PASS").put("creation_identity", "ADMIN_CAPABILITY_V1")
            val receiptBytes = receipt.toString().toByteArray()
            atomicCreate(File(stage, RECEIPT), receiptBytes)
            atomicCreate(File(stage, RECEIPT_SEAL), engine.sha256(receiptBytes).toByteArray())
            if (!stage.renameTo(destination)) throw CapabilityFailure("HOST_ARCHIVE_DESTINATION_CREATE_FAILED")
            val verified = verifyHostArchive(destination)
            if (!verified.verified) throw CapabilityFailure(verified.code)
            return destination
        } catch (error: Throwable) { stage.deleteRecursively(); throw error }
    }

    fun cleanupEligibility(id: String, identity: V7DurableOrchestrator.Identity): CleanupEligibility {
        val archive = safeChild(File(authoritativeRoot(), "host_archives"), id)
        if (!archive.isDirectory) return CleanupEligibility(CleanupStatus.DENIED_ARCHIVE_UNVERIFIED, "ARCHIVE_MISSING")
        val verification = verifyHostArchive(archive)
        if (!verification.verified) return CleanupEligibility(CleanupStatus.DENIED_ARCHIVE_UNVERIFIED, verification.code)
        verifyTerminalReport(id, identity)
        return CleanupEligibility(CleanupStatus.ELIGIBLE_NOT_AUTOMATIC, "VERIFIED_ARCHIVE_AND_RECEIPT_REQUIRED;NO_CLEANUP_PERFORMED")
    }

    fun journalExists(id: String): Boolean = File(engine.runDirectory(id), STATE).isFile && File(engine.runDirectory(id), SEAL).isFile

    private fun probe(probeId: String, runKind: V7DurableOrchestrator.RunKind, operation: String, action: (File) -> ByteArray): ProbeResult {
        val root = try { authoritativeRoot() } catch (error: CapabilityFailure) { return result(ProbeStatus.PROBE_ROOT_MISMATCH, probeId, operation, "", null, error.code) }
        if (runKind.name != ADMIN_KIND) return result(ProbeStatus.PROBE_REAL_KIND_FORBIDDEN, probeId, operation, root.path, null, "ADMIN_PROBE_CANNOT_BIND_REAL_SCIENTIFIC_IDENTITY")
        val file = try { safeChild(File(root, "probes"), "$probeId.bin") } catch (error: CapabilityFailure) { return result(ProbeStatus.PROBE_ROOT_MISMATCH, probeId, operation, root.path, null, error.code) }
        return try {
            val bytes = action(file)
            result(ProbeStatus.PROBE_OK, probeId, operation, root.path, engine.sha256(bytes), "PROBE_OK")
        } catch (_: MissingProbe) { result(ProbeStatus.PROBE_MISSING, probeId, operation, root.path, null, "PROBE_MISSING")
        } catch (_: ContentMismatch) { result(ProbeStatus.PROBE_CONTENT_MISMATCH, probeId, operation, root.path, null, "PROBE_CONTENT_MISMATCH")
        } catch (_: ProbeTransportFailure) { result(ProbeStatus.PROBE_TRANSPORT_ERROR, probeId, operation, root.path, null, "PROBE_TRANSPORT_ERROR")
        } catch (error: CapabilityFailure) { result(ProbeStatus.PROBE_FILESYSTEM_ERROR, probeId, operation, root.path, null, error.code)
        } catch (error: Throwable) { result(ProbeStatus.PROBE_FILESYSTEM_ERROR, probeId, operation, root.path, null, "PROBE_FILESYSTEM_ERROR:${error.javaClass.simpleName}") }
    }

    private fun result(status: ProbeStatus, probeId: String, operation: String, root: String, sha: String?, diagnostic: String): ProbeResult {
        val evidence = JSONObject().put("schema", SCHEMA).put("campaign", V7DurableOrchestrator.CAMPAIGN).put("run_kind", ADMIN_KIND)
            .put("probe_id", probeId).put("authoritative_root", root).put("operation", operation).put("payload_sha256", sha ?: JSONObject.NULL)
            .put("typed_outcome", status.name).put("diagnostic", diagnostic)
        if (root.isNotBlank()) {
            val evidenceDir = File(File(root), "probe_evidence")
            if (!evidenceDir.exists()) evidenceDir.mkdirs()
            atomicReplace(File(evidenceDir, "${safeEvidenceId(probeId)}.json"), evidence.toString().toByteArray())
        }
        return ProbeResult(status, probeId, operation, root, sha, diagnostic)
    }

    private fun terminalCandidate(id: String, identity: V7DurableOrchestrator.Identity): JSONObject {
        val state = engine.readBoundState(id, identity)
        if (state.optString("lifecycle") !in setOf("EXPOSED", "TERMINAL")) throw CapabilityFailure("TERMINAL_REQUIRES_EXPOSED_OR_TERMINAL_STATE")
        if (state.optInt("scientific_exposure") != 0 || state.optInt("administrative_exposure") != 1 || state.optString("kind") != ADMIN_KIND) throw CapabilityFailure("ADMIN_TERMINAL_IDENTITY_REQUIRED")
        val rv = state.getJSONArray("rv"); val invariants = state.getJSONArray("invariants")
        if (!allTerminal(rv) || !allTerminal(invariants)) throw CapabilityFailure("DUAL_TERMINAL_GATE_INCOMPLETE")
        return state
    }

    private fun reportBytes(state: JSONObject): ByteArray = JSONObject()
        .put("schema", SCHEMA).put("campaign", V7DurableOrchestrator.CAMPAIGN).put("run_id", state.getString("run_id"))
        .put("run_state_schema", state.getString("schema")).put("kind", state.getString("kind")).put("identity", state.getJSONObject("identity"))
        .put("exposure", JSONObject().put("scientific", state.getInt("scientific_exposure")).put("administrative", state.getInt("administrative_exposure")))
        .put("rv", state.getJSONArray("rv")).put("invariants", state.getJSONArray("invariants"))
        .put("registry_identities", JSONObject().put("rv_registry", state.getJSONObject("identity").getString("rv_registry")).put("invariant_registry", state.getJSONObject("identity").getString("invariant_registry")))
        .put("source_software_identities", JSONObject().put("binding", state.getJSONObject("identity").getString("binding")).put("snapshot", state.getJSONObject("identity").getString("snapshot")).put("ledger", state.getJSONObject("identity").getString("ledger")).put("claim", state.getJSONObject("identity").getString("claim")))
        .put("recovery", JSONObject().put("recovery_count", state.getInt("recovery_count")).put("replay_count", state.getInt("replay_count")).put("committed_rerun_count", state.getInt("committed_rerun_count")))
        .put("package_lifecycle_evidence", JSONObject().put("journal_root", engine.authoritativeJournalRoot().path).put("cleanup_automatic", false))
        .put("failure_taxonomy", listOf("MISSING_REQUIRED_TERMINAL_REPORT", "TERMINAL_REPORT_DIGEST_MISMATCH", "CONFLICTING_TERMINAL_REPORT", "HOST_ARCHIVE_ARTIFACT_DIGEST_MISMATCH"))
        .put("terminal_state_metadata", JSONObject().put("lifecycle_before_terminal", state.getString("lifecycle"))).toString().toByteArray()

    private fun verifyReport(state: JSONObject, file: File, expectedSha: String) {
        if (!file.isFile) throw CapabilityFailure("MISSING_REQUIRED_TERMINAL_REPORT")
        val bytes = file.readBytes()
        if (engine.sha256(bytes) != expectedSha) throw CapabilityFailure("TERMINAL_REPORT_DIGEST_MISMATCH")
        val report = try { JSONObject(bytes.toString(Charsets.UTF_8)) } catch (_: Throwable) { throw CapabilityFailure("MALFORMED_TERMINAL_REPORT") }
        if (report.optString("schema") != SCHEMA || report.optString("run_id") != state.optString("run_id") || report.getJSONObject("identity").toString() != state.getJSONObject("identity").toString()) throw CapabilityFailure("TERMINAL_REPORT_IDENTITY_MISMATCH")
    }

    private fun verifyTerminalState(state: JSONObject, file: File) {
        if (state.optString("lifecycle") != "TERMINAL") throw CapabilityFailure("TERMINAL_STATE_WRITE_FAILED")
        verifyReport(state, file, state.optString("terminal_report_sha256"))
    }

    private fun manifest(kind: String, id: String, state: JSONObject, reportSha: String, artifacts: List<JSONObject>): JSONObject = JSONObject()
        .put("schema", SCHEMA).put("kind", kind).put("campaign", V7DurableOrchestrator.CAMPAIGN).put("run_id", id)
        .put("identity", state.getJSONObject("identity")).put("terminal_report_sha256", reportSha).put("artifacts", JSONArray(artifacts))

    private fun artifact(name: String, bytes: ByteArray) = JSONObject().put("name", name).put("sha256", engine.sha256(bytes))
    private fun allTerminal(items: JSONArray) = (0 until items.length()).all { items.getJSONObject(it).optString("state") in setOf("COMMITTED_PASS", "COMMITTED_FAIL", "INFRASTRUCTURE_ERROR") }
    private fun safeChild(parent: File, name: String): File {
        if (!name.matches(Regex("[A-Za-z0-9_.-]+")) || name.contains("..")) throw CapabilityFailure("PATH_TRAVERSAL_OR_ROOT_ESCAPE_REJECTED")
        if (!parent.exists() && !parent.mkdirs()) throw CapabilityFailure("ADMIN_DIRECTORY_CREATE_FAILED")
        val candidate = File(parent, name).canonicalFile
        if (candidate.parentFile != parent.canonicalFile) throw CapabilityFailure("PATH_TRAVERSAL_OR_ROOT_ESCAPE_REJECTED")
        return candidate
    }
    private fun safeEvidenceId(id: String) = if (id.matches(Regex("[A-Za-z0-9_-]+"))) id else "invalid"
    private fun copyExact(source: File, destination: File) { if (!source.isFile) throw CapabilityFailure("AUTHORITATIVE_ARTIFACT_MISSING"); atomicCreate(destination, source.readBytes()); if (!destination.readBytes().contentEquals(source.readBytes())) throw CapabilityFailure("EXPORTED_ARTIFACT_READBACK_MISMATCH") }
    private fun atomicCreate(file: File, bytes: ByteArray) { if (file.exists()) throw CapabilityFailure("CONFLICTING_AUTHORITATIVE_DESTINATION"); atomicWrite(file, bytes, false) }
    private fun atomicReplace(file: File, bytes: ByteArray) = atomicWrite(file, bytes, true)
    private fun atomicWrite(file: File, bytes: ByteArray, replace: Boolean) {
        file.parentFile?.mkdirs(); val temp = File(file.parentFile, ".${file.name}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(temp).use { output -> output.write(bytes); output.fd.sync() }
            try { if (replace) Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING) else Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE) }
            catch (_: AtomicMoveNotSupportedException) { throw CapabilityFailure("ATOMIC_REPLACE_UNSUPPORTED") }
        } finally { temp.delete() }
    }
    private class MissingProbe : RuntimeException()
    private class ContentMismatch : RuntimeException()
}
