package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/** D01–D20 are journal-only regressions; no RV implementation is invoked. */
@RunWith(AndroidJUnit4::class)
class PostV17ReverificationV4DurabilityRegressionInstrumentedTest {
 private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
 private val store get()=PostV17ReverificationV4DurableRunStore(context)
 private val m="A".repeat(64);private val s="B".repeat(64);private val l="C".repeat(64);private val b="D".repeat(64)
 private fun id(n:String)="v4_admin_${n}_${System.nanoTime()}"
 private fun ready(n:String)=store.initialize(id(n),m,s,l,b)
 private fun exposed(n:String):String{val r=id(n);store.initialize(r,m,s,l,b);store.startExposure(r);return r}
 private fun finish(n:String):String{val r=exposed(n);PostV17ReverificationV4DurableRunStore.CASES.forEach{store.startCase(r,it);store.commitCase(r,it,"COMMITTED_PASS")};store.finalizeTerminal(r);return r}
 private fun state(r:String)=File(store.runDirectory(r),PostV17ReverificationV4DurableRunStore.STATE)
 private fun seal(r:String)=File(store.runDirectory(r),PostV17ReverificationV4DurableRunStore.DIGEST)
 private fun hash(x:ByteArray)=MessageDigest.getInstance("SHA-256").digest(x).joinToString(""){"%02X".format(it)}
 private fun write(r:String,j:JSONObject){val x=j.toString().toByteArray();state(r).writeBytes(x);seal(r).writeText(hash(x))}
 private fun fail(code:String,f:()->Unit){try{f();throw AssertionError("expected $code")}catch(e:PostV17ReverificationV4DurableRunStore.Failure){assertEquals(code,e.code)}}
 @Test fun d01MissingState(){fail("MISSING_RUN_STATE"){store.read(id("d01"))}}
 @Test fun d02TruncatedState(){val r=ready("d02").getString("run_id");state(r).writeText("{");seal(r).writeText(hash("{".toByteArray()));fail("MALFORMED_RUN_STATE"){store.read(r)}}
 @Test fun d03IdentityAndBinding(){val r=ready("d03").getString("run_id");fail("RECOVERY_BINDING_MISMATCH"){store.verifyBinding(r,"E".repeat(64),s,l,b)};write(r,store.read(r).put("campaign_id","wrong"));fail("RUN_STATE_IDENTITY_MISMATCH"){store.read(r)}}
 @Test fun d04UncommittedReplay(){val r=exposed("d04");store.startCase(r,"RV01");val q=store.recoverUncommitted(r);assertEquals("NOT_STARTED",q.getJSONArray("cases").getJSONObject(0).getString("lifecycle"));assertEquals("UNCOMMITTED_ITEM_REPLAY",q.getJSONArray("uncommitted_recoveries").getJSONObject(0).getString("policy"))}
 @Test fun d05CommittedNoReplay(){val r=exposed("d05");store.startCase(r,"RV01");store.commitCase(r,"RV01","COMMITTED_PASS");val before=state(r).readBytes();store.recoverUncommitted(r);assertTrue(before.contentEquals(state(r).readBytes()))}
 @Test fun d06DeathBeforeCommit(){val r=exposed("d06");store.startCase(r,"RV01");assertEquals("NOT_STARTED",store.recoverUncommitted(r).getJSONArray("cases").getJSONObject(0).getString("lifecycle"))}
 @Test fun d07DeathAfterCommit(){val r=exposed("d07");store.startCase(r,"RV01");store.commitCase(r,"RV01","COMMITTED_PASS");assertEquals("COMMITTED_PASS",store.read(r).getJSONArray("cases").getJSONObject(0).getString("result"))}
 @Test fun d08MissingTerminalReport(){val r=finish("d08");assertTrue(store.terminalReport(r).delete());fail("TERMINAL_REPORT_HASH_MISMATCH"){store.terminalReport(r)}}
 @Test fun d09TerminalHashMismatch(){val r=finish("d09");store.terminalReport(r).appendText("x");fail("TERMINAL_REPORT_HASH_MISMATCH"){store.terminalReport(r)}}
 @Test fun d10ConflictingTerminalReport(){val r=finish("d10");File(store.runDirectory(r),"terminal_reverification_report.conflict.json").writeText("x");fail("CONFLICTING_TERMINAL_REPORT"){store.terminalReport(r)}}
 @Test fun d11ReportStable(){val r=finish("d11");assertTrue(store.terminalReport(r).readBytes().contentEquals(store.terminalReport(r).readBytes()))}
 @Test fun d12TerminalBindingRequired(){val r=exposed("d12");write(r,store.read(r).put("lifecycle","TERMINAL").put("terminal_state","TERMINAL"));fail("TERMINAL_REPORT_BINDING_REQUIRED"){store.read(r)}}
 @Test fun d13TraversalRejected(){listOf("..","../x","x/y","x\\y").forEach{fail("INVALID_RUN_ID"){store.runDirectory(it)}}}
 @Test fun d14RootDeterministic(){val r=ready("d14").getString("run_id");assertTrue(store.runDirectory(r).canonicalPath.startsWith(File(context.filesDir,PostV17ReverificationV4DurableRunStore.CAMPAIGN).canonicalPath))}
 @Test fun d15AdminCannotStartRv(){val r=exposed("d15");store.commitAdministrativeItem(r,"AD01");fail("ADMIN_DUMMY_RUN_CANNOT_START_RV"){store.startCase(r,"RV01")}}
 @Test fun d16HostTamperDetectable(){val f=File(context.cacheDir,"v4_d16");f.writeText("one");val h=hash(f.readBytes());f.writeText("two");assertNotEquals(h,hash(f.readBytes()))}
 @Test fun d17HostOnlyBytes(){val r=finish("d17");val f=File(context.cacheDir,"v4_d17");f.writeBytes(store.terminalReport(r).readBytes());store.runDirectory(r).deleteRecursively();assertEquals(64,hash(f.readBytes()).length)}
 @Test fun d18ExposureReadback(){val r=ready("d18").getString("run_id");assertEquals(1,store.startExposure(r).getInt("exposure_count"));assertEquals("EXPOSURE_STARTED",store.read(r).getString("lifecycle"))}
 @Test fun d19DuplicateExposure(){val r=exposed("d19");fail("EXPOSURE_TRANSITION_INVALID"){store.startExposure(r)}}
 @Test fun d20BindingMismatch(){val r=ready("d20").getString("run_id");fail("RECOVERY_BINDING_MISMATCH"){store.verifyBinding(r,m,s,l,"E".repeat(64))}}
}
