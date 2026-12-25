package org.framechanics.app.production

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest

/**
 * Administrative-only journal for the V3 targeted reverification campaign.
 * It stores no scientific observation or result payload: only immutable case
 * identifiers, lifecycle transitions, and the externally supplied PASS/FAIL
 * outcome of an already-bound test contract.
 */
internal class PostV17ReverificationV3DurableRunStore(private val context: Context) {
    companion object {
        const val SCHEMA = "post_v1_7_theoretical_reverification_v3_run_state_v1"
        const val CAMPAIGN = "post_v1_7_theoretical_reverification_v3"
        const val VERSION = "3.0.0"
        const val STATE = "run_state.json"
        const val DIGEST = "run_state.sha256"
        const val REPORT = "terminal_reverification_report.json"
        val CASES = listOf("RV01", "RV02", "RV03", "RV04", "RV05", "RV06", "RV07", "RV08", "RV09", "RV10")
    }
    class Failure(val code: String) : IllegalStateException(code)
    private val root = File(context.filesDir, "post_v1_7_theoretical_reverification_v3")
    fun rootPath(): String = root.absolutePath
    fun runDirectory(runId: String): File { validateRunId(runId); return File(root, runId) }

    fun initialize(runId: String, manifestSha: String, snapshotSha: String, ledgerSha: String, bindingSha: String): JSONObject {
        val directory = runDirectory(runId)
        if (directory.exists()) throw Failure("RUN_ALREADY_EXISTS")
        if (!directory.mkdirs()) throw Failure("RUN_DIRECTORY_CREATE_FAILED")
        val cases = JSONArray(CASES.mapIndexed { index, id -> JSONObject().put("id", id).put("ordinal", index + 1).put("lifecycle", "NOT_STARTED").put("result", JSONObject.NULL) })
        return write(directory, JSONObject().put("schema_version", SCHEMA).put("campaign_id", CAMPAIGN).put("campaign_version", VERSION)
            .put("run_id", runId).put("manifest_sha256", digest(manifestSha)).put("software_snapshot_sha256", digest(snapshotSha))
            .put("ledger_sha256", digest(ledgerSha)).put("source_binding_sha256", digest(bindingSha)).put("lifecycle", "READY_FOR_EXPOSURE")
            .put("exposure_count", 0).put("next_case_ordinal", 1).put("cases", cases).put("failure_taxonomy", taxonomy())
            .put("uncommitted_recoveries", JSONArray())
            .put("terminal_state", JSONObject.NULL).put("terminal_report_path", JSONObject.NULL).put("terminal_report_sha256", JSONObject.NULL))
    }

    fun read(runId: String): JSONObject {
        val directory = runDirectory(runId); val state = File(directory, STATE); val seal = File(directory, DIGEST)
        if (!state.isFile || !seal.isFile) throw Failure("MISSING_RUN_STATE")
        val bytes = state.readBytes(); val actual = sha(bytes); val expected = seal.readText().trim()
        if (actual != expected) throw Failure("RUN_STATE_HASH_MISMATCH")
        return try { JSONObject(bytes.toString(Charsets.UTF_8)).also { validate(it, runId) } } catch (e: Failure) { throw e } catch (_: Exception) { throw Failure("MALFORMED_RUN_STATE") }
    }

    /** Recovery is permitted only against the exact frozen identity supplied by the runner. */
    fun verifyBinding(runId: String, manifestSha: String, snapshotSha: String, ledgerSha: String, bindingSha: String): JSONObject {
        val state = read(runId)
        if (state.getString("manifest_sha256") != digest(manifestSha) || state.getString("software_snapshot_sha256") != digest(snapshotSha) ||
            state.getString("ledger_sha256") != digest(ledgerSha) || state.getString("source_binding_sha256") != digest(bindingSha)) throw Failure("RECOVERY_BINDING_MISMATCH")
        return state
    }

    fun startExposure(runId: String): JSONObject {
        val state = read(runId)
        if (state.getString("lifecycle") != "READY_FOR_EXPOSURE" || state.getInt("exposure_count") != 0) throw Failure("EXPOSURE_TRANSITION_INVALID")
        state.put("lifecycle", "EXPOSURE_STARTED").put("exposure_count", 1)
        return write(runDirectory(runId), state).also { read(runId) }
    }

    fun startCase(runId: String, caseId: String): JSONObject {
        val state = read(runId); requireExposure(state); val row = case(state, caseId)
        if (row.getString("lifecycle") != "NOT_STARTED" || row.getInt("ordinal") != state.getInt("next_case_ordinal")) throw Failure("CASE_START_INVALID")
        row.put("lifecycle", "STARTED"); return write(runDirectory(runId), state).also { read(runId) }
    }

    fun commitCase(runId: String, caseId: String, outcome: String): JSONObject {
        if (outcome !in setOf("COMMITTED_PASS", "COMMITTED_FAIL", "INFRASTRUCTURE_FAILURE")) throw Failure("CASE_OUTCOME_INVALID")
        val state = read(runId); requireExposure(state); val row = case(state, caseId)
        if (row.getString("lifecycle") != "STARTED") throw Failure("CASE_COMMIT_INVALID")
        row.put("lifecycle", outcome).put("result", outcome)
        state.put("next_case_ordinal", state.getInt("next_case_ordinal") + 1)
        if (outcome != "COMMITTED_PASS") increment(state.getJSONObject("failure_taxonomy"), "INFRASTRUCTURE_FAILURE")
        return write(runDirectory(runId), state).also { read(runId) }
    }

    /** The sole permitted interruption rule: a persisted STARTED item is replayed in this same run. */
    fun recoverUncommitted(runId: String): JSONObject {
        val state = read(runId); requireExposure(state)
        val started = cases(state).filter { it.getString("lifecycle") == "STARTED" }
        if (started.size > 1) throw Failure("MULTIPLE_STARTED_CASES")
        if (started.isNotEmpty()) {
            val item = started.single()
            item.put("lifecycle", "NOT_STARTED").put("result", "UNCOMMITTED_ITEM_REPLAY")
            state.getJSONArray("uncommitted_recoveries").put(JSONObject().put("case_id", item.getString("id")).put("policy", "UNCOMMITTED_ITEM_REPLAY"))
        }
        return write(runDirectory(runId), state).also { read(runId) }
    }

    fun finalizeTerminal(runId: String): JSONObject {
        val state = read(runId); requireExposure(state)
        if (cases(state).any { it.getString("lifecycle") !in setOf("COMMITTED_PASS", "COMMITTED_FAIL", "INFRASTRUCTURE_FAILURE") }) throw Failure("TERMINAL_CASES_INCOMPLETE")
        val report = JSONObject().put("schema_version", "post_v1_7_theoretical_reverification_v3_terminal_report_v1")
            .put("campaign_id", CAMPAIGN).put("campaign_version", VERSION).put("run_id", runId)
            .put("manifest_sha256", state.getString("manifest_sha256")).put("cases", state.getJSONArray("cases"))
            .put("failure_taxonomy", state.getJSONObject("failure_taxonomy")).put("terminal_state", "TERMINAL")
        val reportFile = File(runDirectory(runId), REPORT); atomicWrite(reportFile, report.toString().toByteArray())
        val reportBytes = reportFile.readBytes(); val reportSha = sha(reportBytes)
        if (sha(reportFile.readBytes()) != reportSha) throw Failure("TERMINAL_REPORT_READBACK_FAILED")
        state.put("terminal_report_path", REPORT).put("terminal_report_sha256", reportSha).put("terminal_state", "TERMINAL").put("lifecycle", "TERMINAL")
        return write(runDirectory(runId), state).also { read(runId) }
    }

    fun terminalReport(runId: String): File {
        val state = read(runId); if (state.optString("lifecycle") != "TERMINAL") throw Failure("RUN_NOT_TERMINAL")
        val reports = runDirectory(runId).listFiles()?.count { it.name.startsWith("terminal_reverification_report.") } ?: 0
        if (reports > 1) throw Failure("CONFLICTING_TERMINAL_REPORT")
        val report = File(runDirectory(runId), state.getString("terminal_report_path")); if (!report.isFile || sha(report.readBytes()) != state.getString("terminal_report_sha256")) throw Failure("TERMINAL_REPORT_HASH_MISMATCH")
        return report
    }

    private fun write(directory: File, state: JSONObject): JSONObject {
        validate(state, state.getString("run_id")); val bytes = state.toString().toByteArray(Charsets.UTF_8)
        atomicWrite(File(directory, STATE), bytes); atomicWrite(File(directory, DIGEST), sha(bytes).toByteArray())
        return state
    }
    private fun atomicWrite(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        try { FileOutputStream(tmp).use { out -> out.write(bytes); out.fd.sync() }; try { Files.move(tmp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING) } catch (_: AtomicMoveNotSupportedException) { throw Failure("ATOMIC_REPLACE_UNSUPPORTED") } } finally { tmp.delete() }
    }
    private fun validate(s: JSONObject, runId: String) {
        if (s.optString("schema_version") != SCHEMA || s.optString("campaign_id") != CAMPAIGN || s.optString("campaign_version") != VERSION || s.optString("run_id") != runId) throw Failure("RUN_STATE_IDENTITY_MISMATCH")
        listOf("manifest_sha256", "software_snapshot_sha256", "ledger_sha256", "source_binding_sha256").forEach { digest(s.getString(it)) }
        if (s.getInt("exposure_count") !in 0..1 || s.getInt("next_case_ordinal") !in 1..11) throw Failure("RUN_STATE_COUNTER_INVALID")
        if (s.getString("lifecycle") == "EXPOSURE_STARTED" && s.getInt("exposure_count") != 1) throw Failure("EXPOSURE_COUNTER_INVALID")
        if (s.getString("lifecycle") == "TERMINAL" && (s.isNull("terminal_report_path") || s.isNull("terminal_report_sha256") || s.optString("terminal_state") != "TERMINAL")) throw Failure("TERMINAL_REPORT_BINDING_REQUIRED")
        if (cases(s).map { it.getString("id") } != CASES || cases(s).map { it.getInt("ordinal") } != (1..10).toList()) throw Failure("CASE_REGISTRY_MISMATCH")
    }
    private fun requireExposure(s: JSONObject) { if (s.getString("lifecycle") !in setOf("EXPOSURE_STARTED", "TERMINAL") || s.getInt("exposure_count") != 1) throw Failure("EXPOSURE_REQUIRED") }
    private fun case(s: JSONObject, id: String): JSONObject = cases(s).singleOrNull { it.getString("id") == id } ?: throw Failure("CASE_ID_UNKNOWN")
    private fun cases(s: JSONObject): List<JSONObject> { val a=s.getJSONArray("cases"); return (0 until a.length()).map(a::getJSONObject) }
    private fun taxonomy() = JSONObject().apply { listOf("FIXTURE_DEFECT","TEST_ORACLE_DEFECT","PRODUCTION_INTEGRATION_DEFECT","SCIENTIFIC_CONTRACT_VIOLATION","SERIALIZATION_DEFECT","PERSISTENCE_DEFECT","LINEAGE_INTEGRITY_DEFECT","RESOURCE_SEMANTICS_DEFECT","INFRASTRUCTURE_FAILURE").forEach { put(it,0) } }
    private fun increment(t: JSONObject, key: String) { t.put(key, t.getInt(key)+1) }
    private fun validateRunId(value: String) { if (!value.matches(Regex("[A-Za-z0-9_\\-]+"))) throw Failure("INVALID_RUN_ID") }
    private fun digest(value: String): String { if (!value.matches(Regex("[0-9A-F]{64}"))) throw Failure("DIGEST_INVALID"); return value }
    private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
}
