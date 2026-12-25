package org.framechanics.app.production

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** V6 device-authoritative state machine. It owns ordering and persistence, never target selection. */
internal class PostV17ReverificationV6DurableRunStore(private val context: Context) {
    companion object {
        const val CAMPAIGN="post_v1_7_theoretical_reverification_v6"; const val VERSION="6.0.0"
        const val SCHEMA="post_v1_7_theoretical_reverification_v6_run_state_v1"
        const val STATE="run_state.json"; const val SEAL="run_state.sha256"; const val REPORT="terminal_reverification_report.json"
    }
    class Failure(val code:String): IllegalStateException(code)
    private val root=File(context.filesDir,CAMPAIGN)
    fun runDirectory(id:String):File { if(!id.matches(Regex("[A-Za-z0-9_-]+"))) throw Failure("INVALID_RUN_ID"); return File(root,id) }
    fun initialize(id:String, kind:RvExecutionRegistryV6.RunKind, ids:Ids):JSONObject {
        ids.validate(); val d=runDirectory(id); if(d.exists()) throw Failure("RUN_ALREADY_EXISTS"); if(!d.mkdirs()) throw Failure("RUN_DIRECTORY_CREATE_FAILED")
        val cases=JSONArray(RvExecutionRegistryV6.entries(kind).map { e -> JSONObject().put("id",e.id).put("ordinal",e.ordinal).put("surface",e.surface.name).put("selector",e.selector).put("contract_id",e.contract).put("contract_sha256",sha(e.contract.toByteArray())).put("lifecycle","NOT_STARTED").put("result",JSONObject.NULL).put("attempt",0).put("evidence_sha256",JSONObject.NULL) })
        val q=JSONObject().put("schema_version",SCHEMA).put("campaign_id",CAMPAIGN).put("campaign_version",VERSION).put("run_id",id).put("run_kind",kind.name)
            .put("manifest_sha256",ids.manifest).put("registry_sha256",ids.registry).put("source_binding_sha256",ids.binding).put("software_snapshot_sha256",ids.snapshot).put("ledger_sha256",ids.ledger).put("claim_boundary_sha256",ids.claim)
            .put("app_apk_sha256",ids.app).put("test_apk_sha256",ids.test).put("lifecycle","READY").put("scientific_exposure_count",0).put("administrative_exposure_count",0).put("next_case_ordinal",1).put("cases",cases).put("recovery_count",0).put("replay_count",0).put("rv_callback_count",0).put("invariants",invariants(kind)).put("failure_taxonomy",taxonomy()).put("terminal_report_sha256",JSONObject.NULL).put("terminal_state",JSONObject.NULL)
        return write(d,q).also { read(id) }
    }
    fun read(id:String):JSONObject { val d=runDirectory(id); val f=File(d,STATE); val seal=File(d,SEAL); if(!f.isFile||!seal.isFile) throw Failure("MISSING_RUN_STATE"); val b=f.readBytes(); if(sha(b)!=seal.readText().trim())throw Failure("RUN_STATE_HASH_MISMATCH"); return try { JSONObject(b.toString(Charsets.UTF_8)).also { validate(it,id) } } catch(e:Failure){throw e}catch(_:Exception){throw Failure("MALFORMED_RUN_STATE")} }
    fun verifyBinding(id:String, ids:Ids):JSONObject { val q=read(id); ids.validate(); listOf("manifest_sha256" to ids.manifest,"registry_sha256" to ids.registry,"source_binding_sha256" to ids.binding,"software_snapshot_sha256" to ids.snapshot,"ledger_sha256" to ids.ledger,"claim_boundary_sha256" to ids.claim,"app_apk_sha256" to ids.app,"test_apk_sha256" to ids.test).forEach{if(q.getString(it.first)!=it.second)throw Failure("RECOVERY_BINDING_MISMATCH")}; return q }
    fun expose(id:String):JSONObject { val q=read(id); if(q.getString("lifecycle")!="READY")throw Failure("EXPOSURE_REQUIRES_READY"); if(q.getInt("scientific_exposure_count")!=0||q.getInt("administrative_exposure_count")!=0)throw Failure("DUPLICATE_EXPOSURE_REJECTED"); if(kind(q)==RvExecutionRegistryV6.RunKind.REAL_SCIENTIFIC_RUN)q.put("scientific_exposure_count",1)else q.put("administrative_exposure_count",1);q.put("lifecycle","EXPOSED");return write(runDirectory(id),q).also{read(id)} }
    /** The registry-derived ordinal is the only source of the next target. */
    fun startNext(id:String):JSONObject { val q=read(id); exposed(q); val e=RvExecutionRegistryV6.next(kind(q),q.getInt("next_case_ordinal")); val c=case(q,e.id); if(c.getString("lifecycle")!="NOT_STARTED")throw Failure("CASE_START_INVALID"); c.put("lifecycle","STARTED").put("attempt",c.getInt("attempt")+1); return write(runDirectory(id),q).also{read(id)} }
    fun executionComplete(id:String, evidenceSha:String):JSONObject { digest(evidenceSha); val q=read(id); exposed(q); val c=active(q)?:throw Failure("NO_STARTED_CASE"); c.put("lifecycle","EXECUTION_COMPLETE").put("evidence_sha256",evidenceSha); return write(runDirectory(id),q).also{read(id)} }
    /** Outcome is accepted only for the currently registry-bound, execution-complete case. */
    fun commitNext(id:String, outcome:String):JSONObject { if(outcome !in setOf("COMMITTED_PASS","COMMITTED_FAIL","INFRASTRUCTURE_FAILURE"))throw Failure("CASE_OUTCOME_INVALID"); val q=read(id); exposed(q); val c=active(q)?:throw Failure("NO_STARTED_CASE"); if(c.getString("lifecycle")!="EXECUTION_COMPLETE"||c.isNull("evidence_sha256"))throw Failure("MISSING_EXACT_EXECUTION_RESULT"); c.put("lifecycle",outcome).put("result",outcome); if(outcome!="COMMITTED_PASS")inc(q.getJSONObject("failure_taxonomy"),if(outcome=="COMMITTED_FAIL")"SCIENTIFIC_CONTRACT_VIOLATION" else "INFRASTRUCTURE_FAILURE");q.put("next_case_ordinal",q.getInt("next_case_ordinal")+1);return write(runDirectory(id),q).also{read(id)} }
    fun recover(id:String):JSONObject { val q=read(id); exposed(q); val c=active(q); q.put("recovery_count",q.getInt("recovery_count")+1);if(c!=null){c.put("lifecycle","NOT_STARTED").put("result","UNCOMMITTED_ITEM_REPLAY").put("evidence_sha256",JSONObject.NULL);q.put("replay_count",q.getInt("replay_count")+1)};return write(runDirectory(id),q).also{read(id)} }
    fun recordInvariants(id:String, digest:String):JSONObject { val q=read(id); exposed(q); if(kind(q)!=RvExecutionRegistryV6.RunKind.REAL_SCIENTIFIC_RUN)throw Failure("SHADOW_RUN_HAS_NO_SCIENTIFIC_INVARIANTS"); this.digest(digest); val a=q.getJSONArray("invariants");for(i in 0 until a.length())a.getJSONObject(i).put("status","PASS").put("evidence_sha256",digest);return write(runDirectory(id),q).also{read(id)} }
    fun prepareTerminal(id:String):JSONObject { val q=read(id); exposed(q); if(cases(q).any{it.getString("lifecycle") !in setOf("COMMITTED_PASS","COMMITTED_FAIL","INFRASTRUCTURE_FAILURE")})throw Failure("TERMINAL_CASES_INCOMPLETE"); if(kind(q)==RvExecutionRegistryV6.RunKind.REAL_SCIENTIFIC_RUN&&invariantArray(q).any{it.getString("status")!="PASS"})throw Failure("INVARIANTS_INCOMPLETE"); val report=JSONObject().put("schema_version","post_v1_7_theoretical_reverification_v6_terminal_report_v1").put("campaign_id",CAMPAIGN).put("campaign_version",VERSION).put("run_id",id).put("run_kind",q.getString("run_kind")).put("identity",identity(q)).put("cases",q.getJSONArray("cases")).put("invariants",q.getJSONArray("invariants")).put("recovery_count",q.getInt("recovery_count")).put("replay_count",q.getInt("replay_count")).put("failure_taxonomy",q.getJSONObject("failure_taxonomy")).put("terminal_status","REPORT_PERSISTED")
        val f=File(runDirectory(id),REPORT); atomic(f,report.toString().toByteArray());q.put("terminal_report_sha256",sha(f.readBytes())).put("lifecycle","REPORT_PERSISTED");return write(runDirectory(id),q).also{read(id)} }
    fun terminalize(id:String):JSONObject { val q=read(id);if(q.getString("lifecycle")!="REPORT_PERSISTED")throw Failure("TERMINAL_REPORT_REQUIRED");val f=File(runDirectory(id),REPORT);if(!f.isFile||sha(f.readBytes())!=q.getString("terminal_report_sha256"))throw Failure("TERMINAL_REPORT_HASH_MISMATCH");q.put("lifecycle","TERMINAL").put("terminal_state","TERMINAL");return write(runDirectory(id),q).also{read(id)} }
    fun terminalReport(id:String):File { val q=read(id);if(q.getString("lifecycle")!="TERMINAL")throw Failure("RUN_NOT_TERMINAL");val f=File(runDirectory(id),REPORT);if(!f.isFile||sha(f.readBytes())!=q.getString("terminal_report_sha256"))throw Failure("TERMINAL_REPORT_HASH_MISMATCH");return f }
    data class Ids(val manifest:String,val registry:String,val binding:String,val snapshot:String,val ledger:String,val claim:String,val app:String,val test:String){fun validate()=listOf(manifest,registry,binding,snapshot,ledger,claim,app,test).forEach{if(!it.matches(Regex("[0-9A-F]{64}")))throw Failure("DIGEST_INVALID")}}
    private fun kind(q:JSONObject)=RvExecutionRegistryV6.RunKind.valueOf(q.getString("run_kind"))
    private fun exposed(q:JSONObject){if(q.getString("lifecycle") !in setOf("EXPOSED","REPORT_PERSISTED")||(q.getInt("scientific_exposure_count") + q.getInt("administrative_exposure_count"))!=1)throw Failure("NO_SCIENTIFIC_DISPATCH_BEFORE_DURABLE_EXPOSURE")}
    private fun cases(q:JSONObject)=(0 until q.getJSONArray("cases").length()).map{q.getJSONArray("cases").getJSONObject(it)}
    private fun case(q:JSONObject,id:String)=cases(q).singleOrNull{it.getString("id")==id}?:throw Failure("CASE_ID_UNKNOWN")
    private fun active(q:JSONObject)=cases(q).singleOrNull{it.getString("lifecycle") in setOf("STARTED","EXECUTION_COMPLETE")}
    private fun invariantArray(q:JSONObject)=(0 until q.getJSONArray("invariants").length()).map{q.getJSONArray("invariants").getJSONObject(it)}
    private fun invariants(kind:RvExecutionRegistryV6.RunKind)=JSONArray(listOf("CORRUPT_EVIDENCE_FAILS_CLOSED","RESOURCE_COVERAGE_EXPLICIT","RELATIVE_SCORE_NON_PROBABILISTIC","NUMERIC_COVARIANCE_REFUSAL","SUBMIT_BOUNDARY","PROVENANCE_ID_ORDER","ABSOLUTE_MASS_WITHHELD","ABSOLUTE_ENERGY_WITHHELD","FORCE_WITHHELD").map{JSONObject().put("id",it).put("status",if(kind==RvExecutionRegistryV6.RunKind.REAL_SCIENTIFIC_RUN)"PENDING" else "NOT_APPLICABLE_ADMIN_SHADOW").put("evidence_sha256",JSONObject.NULL)})
    private fun taxonomy()=JSONObject().apply{listOf("FIXTURE_DEFECT","TEST_ORACLE_DEFECT","PRODUCTION_INTEGRATION_DEFECT","SCIENTIFIC_CONTRACT_VIOLATION","SERIALIZATION_DEFECT","PERSISTENCE_DEFECT","LINEAGE_INTEGRITY_DEFECT","RESOURCE_SEMANTICS_DEFECT","INFRASTRUCTURE_FAILURE","POST_EXPOSURE_PACKAGE_STATE_INTEGRITY_FAILURE").forEach{put(it,0)}}
    private fun identity(q:JSONObject)=JSONObject().apply{listOf("manifest_sha256","registry_sha256","source_binding_sha256","software_snapshot_sha256","ledger_sha256","claim_boundary_sha256","app_apk_sha256","test_apk_sha256","scientific_exposure_count","administrative_exposure_count").forEach{put(it,q.get(it))}}
    private fun inc(q:JSONObject,k:String)=q.put(k,q.getInt(k)+1)
    private fun validate(q:JSONObject,id:String){if(q.optString("schema_version")!=SCHEMA||q.optString("campaign_id")!=CAMPAIGN||q.optString("campaign_version")!=VERSION||q.optString("run_id")!=id)throw Failure("RUN_STATE_IDENTITY_MISMATCH");if(q.getInt("scientific_exposure_count") !in 0..1||q.getInt("administrative_exposure_count") !in 0..1||(q.getInt("scientific_exposure_count")+q.getInt("administrative_exposure_count"))>1)throw Failure("EXPOSURE_COUNTER_INVALID");val e=RvExecutionRegistryV6.entries(kind(q));if(cases(q).map{it.getString("id")}!=e.map{it.id}||cases(q).map{it.getInt("ordinal")}!=e.map{it.ordinal})throw Failure("CASE_REGISTRY_MISMATCH")}
    private fun write(d:File,q:JSONObject):JSONObject {validate(q,q.getString("run_id"));val b=q.toString().toByteArray();atomic(File(d,STATE),b);atomic(File(d,SEAL),sha(b).toByteArray());return q}
    private fun atomic(f:File,b:ByteArray){val t=File(f.parentFile,".${f.name}.tmp");try{FileOutputStream(t).use{it.write(b);it.fd.sync()};try{Files.move(t.toPath(),f.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)}catch(_:AtomicMoveNotSupportedException){throw Failure("ATOMIC_REPLACE_UNSUPPORTED")}}finally{t.delete()}}
    private fun digest(v:String){if(!v.matches(Regex("[0-9A-F]{64}")))throw Failure("DIGEST_INVALID")}
    private fun sha(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02X".format(it)}
}
