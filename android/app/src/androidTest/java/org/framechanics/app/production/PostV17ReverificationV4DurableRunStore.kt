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
 * V4's device-authoritative journal.  It deliberately remains in target app
 * private storage: package retention, rather than weaker shared storage, is
 * the V4 lifecycle invariant.  This class never executes an RV contract.
 */
internal class PostV17ReverificationV4DurableRunStore(private val context: Context) {
    companion object {
        const val SCHEMA = "post_v1_7_theoretical_reverification_v4_run_state_v1"
        const val CAMPAIGN = "post_v1_7_theoretical_reverification_v4"
        const val VERSION = "4.0.0"
        const val STATE = "run_state.json"; const val DIGEST = "run_state.sha256"; const val REPORT = "terminal_reverification_report.json"
        val CASES = (1..10).map { "RV%02d".format(it) }
    }
    class Failure(val code: String) : IllegalStateException(code)
    private val root = File(context.filesDir, CAMPAIGN)
    fun rootPath() = root.absolutePath
    fun runDirectory(id: String): File { validId(id); return File(root, id) }

    fun initialize(id: String, manifest: String, snapshot: String, ledger: String, binding: String): JSONObject {
        val dir = runDirectory(id); if (dir.exists()) throw Failure("RUN_ALREADY_EXISTS")
        if (!dir.mkdirs()) throw Failure("RUN_DIRECTORY_CREATE_FAILED")
        val cases = JSONArray(CASES.mapIndexed { n, item -> JSONObject().put("id", item).put("ordinal", n + 1).put("lifecycle", "NOT_STARTED").put("result", JSONObject.NULL) })
        return write(dir, JSONObject().put("schema_version", SCHEMA).put("campaign_id", CAMPAIGN).put("campaign_version", VERSION)
            .put("run_id", id).put("manifest_sha256", digest(manifest)).put("software_snapshot_sha256", digest(snapshot)).put("ledger_sha256", digest(ledger)).put("source_binding_sha256", digest(binding))
            .put("lifecycle", "READY_FOR_EXPOSURE").put("exposure_count", 0).put("next_case_ordinal", 1).put("cases", cases).put("failure_taxonomy", taxonomy()).put("uncommitted_recoveries", JSONArray())
            .put("administrative_items", JSONArray()).put("terminal_state", JSONObject.NULL).put("terminal_report_path", JSONObject.NULL).put("terminal_report_sha256", JSONObject.NULL))
    }
    fun read(id: String): JSONObject {
        val dir=runDirectory(id); val state=File(dir,STATE); val seal=File(dir,DIGEST)
        if (!state.isFile || !seal.isFile) throw Failure("MISSING_RUN_STATE")
        val bytes=state.readBytes(); if (sha(bytes)!=seal.readText().trim()) throw Failure("RUN_STATE_HASH_MISMATCH")
        return try { JSONObject(bytes.toString(Charsets.UTF_8)).also { validate(it,id) } } catch(e: Failure){ throw e } catch(_: Exception){ throw Failure("MALFORMED_RUN_STATE") }
    }
    fun verifyBinding(id:String,m:String,s:String,l:String,b:String):JSONObject { val q=read(id); if(q.getString("manifest_sha256")!=digest(m)||q.getString("software_snapshot_sha256")!=digest(s)||q.getString("ledger_sha256")!=digest(l)||q.getString("source_binding_sha256")!=digest(b)) throw Failure("RECOVERY_BINDING_MISMATCH"); return q }
    fun startExposure(id:String):JSONObject { val q=read(id); if(q.getString("lifecycle")!="READY_FOR_EXPOSURE"||q.getInt("exposure_count")!=0) throw Failure("EXPOSURE_TRANSITION_INVALID"); q.put("lifecycle","EXPOSURE_STARTED").put("exposure_count",1); return write(runDirectory(id),q).also { read(id) } }
    fun startCase(id:String, caseId:String):JSONObject { val q=read(id); exposed(q); if(q.getJSONArray("administrative_items").length()!=0) throw Failure("ADMIN_DUMMY_RUN_CANNOT_START_RV"); val c=case(q,caseId); if(c.getString("lifecycle")!="NOT_STARTED"||c.getInt("ordinal")!=q.getInt("next_case_ordinal")) throw Failure("CASE_START_INVALID"); c.put("lifecycle","STARTED"); return write(runDirectory(id),q).also { read(id) } }
    fun commitCase(id:String, caseId:String, outcome:String):JSONObject { if(outcome !in setOf("COMMITTED_PASS","COMMITTED_FAIL","INFRASTRUCTURE_FAILURE")) throw Failure("CASE_OUTCOME_INVALID"); val q=read(id); exposed(q); val c=case(q,caseId); if(c.getString("lifecycle")!="STARTED") throw Failure("CASE_COMMIT_INVALID"); c.put("lifecycle",outcome).put("result",outcome);q.put("next_case_ordinal",q.getInt("next_case_ordinal")+1);if(outcome!="COMMITTED_PASS") increment(q.getJSONObject("failure_taxonomy"),"INFRASTRUCTURE_FAILURE");return write(runDirectory(id),q).also{read(id)} }
    fun recoverUncommitted(id:String):JSONObject { val q=read(id);exposed(q);val active=cases(q).filter{it.getString("lifecycle")=="STARTED"};if(active.size>1)throw Failure("MULTIPLE_STARTED_CASES");if(active.isNotEmpty()){val c=active.single();c.put("lifecycle","NOT_STARTED").put("result","UNCOMMITTED_ITEM_REPLAY");q.getJSONArray("uncommitted_recoveries").put(JSONObject().put("case_id",c.getString("id")).put("policy","UNCOMMITTED_ITEM_REPLAY"))};return write(runDirectory(id),q).also{read(id)} }
    /** Dummy-only item bookkeeping; it does not begin or evaluate an RV. */
    fun commitAdministrativeItem(id:String, item:String):JSONObject { val q=read(id);exposed(q); if(cases(q).any{it.getString("lifecycle")!="NOT_STARTED"})throw Failure("ADMIN_DUMMY_REQUIRES_ZERO_RV");val a=q.getJSONArray("administrative_items");if((0 until a.length()).any{a.getJSONObject(it).getString("id")==item})throw Failure("ADMIN_ITEM_DUPLICATE");a.put(JSONObject().put("id",item).put("lifecycle","COMMITTED_PASS"));return write(runDirectory(id),q).also{read(id)} }
    fun finalizeTerminal(id:String):JSONObject { val q=read(id);exposed(q);if(cases(q).any{it.getString("lifecycle") !in setOf("COMMITTED_PASS","COMMITTED_FAIL","INFRASTRUCTURE_FAILURE")})throw Failure("TERMINAL_CASES_INCOMPLETE");return terminal(id,q,"post_v1_7_theoretical_reverification_v4_terminal_report_v1") }
    fun finalizeAdministrative(id:String):JSONObject { val q=read(id);exposed(q);if(cases(q).any{it.getString("lifecycle")!="NOT_STARTED"}||q.getJSONArray("administrative_items").length()==0)throw Failure("ADMIN_TERMINAL_INVALID");return terminal(id,q,"post_v1_7_theoretical_reverification_v4_admin_terminal_report_v1") }
    private fun terminal(id:String,q:JSONObject,schema:String):JSONObject { val report=JSONObject().put("schema_version",schema).put("campaign_id",CAMPAIGN).put("campaign_version",VERSION).put("run_id",id).put("manifest_sha256",q.getString("manifest_sha256")).put("cases",q.getJSONArray("cases")).put("administrative_items",q.getJSONArray("administrative_items")).put("failure_taxonomy",q.getJSONObject("failure_taxonomy")).put("terminal_state","TERMINAL");val f=File(runDirectory(id),REPORT);atomic(f,report.toString().toByteArray());val hs=sha(f.readBytes());q.put("terminal_report_path",REPORT).put("terminal_report_sha256",hs).put("terminal_state","TERMINAL").put("lifecycle","TERMINAL");return write(runDirectory(id),q).also{read(id)} }
    fun terminalReport(id:String):File { val q=read(id);if(q.optString("lifecycle")!="TERMINAL")throw Failure("RUN_NOT_TERMINAL");if((runDirectory(id).listFiles()?.count{it.name.startsWith("terminal_reverification_report.")}?:0)>1)throw Failure("CONFLICTING_TERMINAL_REPORT");val f=File(runDirectory(id),q.getString("terminal_report_path"));if(!f.isFile||sha(f.readBytes())!=q.getString("terminal_report_sha256"))throw Failure("TERMINAL_REPORT_HASH_MISMATCH");return f }
    private fun write(dir:File,q:JSONObject):JSONObject { validate(q,q.getString("run_id"));val b=q.toString().toByteArray();atomic(File(dir,STATE),b);atomic(File(dir,DIGEST),sha(b).toByteArray());return q }
    private fun atomic(file:File,bytes:ByteArray){val tmp=File(file.parentFile,".${file.name}.tmp");try{FileOutputStream(tmp).use{it.write(bytes);it.fd.sync()};try{Files.move(tmp.toPath(),file.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)}catch(_:AtomicMoveNotSupportedException){throw Failure("ATOMIC_REPLACE_UNSUPPORTED")}}finally{tmp.delete()}}
    private fun validate(q:JSONObject,id:String){if(q.optString("schema_version")!=SCHEMA||q.optString("campaign_id")!=CAMPAIGN||q.optString("campaign_version")!=VERSION||q.optString("run_id")!=id)throw Failure("RUN_STATE_IDENTITY_MISMATCH");listOf("manifest_sha256","software_snapshot_sha256","ledger_sha256","source_binding_sha256").forEach{digest(q.getString(it))};if(q.getInt("exposure_count")!in 0..1||q.getInt("next_case_ordinal")!in 1..11)throw Failure("RUN_STATE_COUNTER_INVALID");if(q.getString("lifecycle")=="EXPOSURE_STARTED"&&q.getInt("exposure_count")!=1)throw Failure("EXPOSURE_COUNTER_INVALID");if(q.getString("lifecycle")=="TERMINAL"&&(q.isNull("terminal_report_path")||q.isNull("terminal_report_sha256")||q.optString("terminal_state")!="TERMINAL"))throw Failure("TERMINAL_REPORT_BINDING_REQUIRED");if(cases(q).map{it.getString("id")}!=CASES||cases(q).map{it.getInt("ordinal")}!=(1..10).toList())throw Failure("CASE_REGISTRY_MISMATCH")}
    private fun exposed(q:JSONObject){if(q.getString("lifecycle") !in setOf("EXPOSURE_STARTED","TERMINAL")||q.getInt("exposure_count")!=1)throw Failure("EXPOSURE_REQUIRED")}
    private fun case(q:JSONObject,id:String)=cases(q).singleOrNull{it.getString("id")==id}?:throw Failure("CASE_ID_UNKNOWN")
    private fun cases(q:JSONObject):List<JSONObject>{val a=q.getJSONArray("cases");return(0 until a.length()).map(a::getJSONObject)}
    private fun taxonomy()=JSONObject().apply{listOf("FIXTURE_DEFECT","TEST_ORACLE_DEFECT","PRODUCTION_INTEGRATION_DEFECT","SCIENTIFIC_CONTRACT_VIOLATION","SERIALIZATION_DEFECT","PERSISTENCE_DEFECT","LINEAGE_INTEGRITY_DEFECT","RESOURCE_SEMANTICS_DEFECT","INFRASTRUCTURE_FAILURE").forEach{put(it,0)}}
    private fun increment(q:JSONObject,k:String){q.put(k,q.getInt(k)+1)}
    private fun validId(id:String){if(!id.matches(Regex("[A-Za-z0-9_\\-]+")))throw Failure("INVALID_RUN_ID")}
    private fun digest(v:String):String{if(!v.matches(Regex("[0-9A-F]{64}")))throw Failure("DIGEST_INVALID");return v}
    private fun sha(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02X".format(it)}
}
