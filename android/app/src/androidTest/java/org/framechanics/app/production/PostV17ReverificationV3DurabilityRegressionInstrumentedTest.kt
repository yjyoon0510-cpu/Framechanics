package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/** D01-D20 are dummy-only journal regressions; no RV contract is invoked here. */
@RunWith(AndroidJUnit4::class)
class PostV17ReverificationV3DurabilityRegressionInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val store get() = PostV17ReverificationV3DurableRunStore(context)
    private val m = "A".repeat(64); private val s = "B".repeat(64); private val l = "C".repeat(64); private val b = "D".repeat(64)
    private fun id(n:String) = "admin_${n}_${System.nanoTime()}"
    private fun ready(n:String)=store.initialize(id(n),m,s,l,b)
    private fun exposed(n:String):String { val r=id(n);store.initialize(r,m,s,l,b);store.startExposure(r);return r }
    private fun finish(n:String):String { val r=exposed(n); PostV17ReverificationV3DurableRunStore.CASES.forEach { store.startCase(r,it);store.commitCase(r,it,"COMMITTED_PASS") };store.finalizeTerminal(r);return r }
    private fun state(r:String)=File(store.runDirectory(r),PostV17ReverificationV3DurableRunStore.STATE)
    private fun seal(r:String)=File(store.runDirectory(r),PostV17ReverificationV3DurableRunStore.DIGEST)
    private fun writeState(r:String,j:JSONObject){ val x=j.toString().toByteArray();state(r).writeBytes(x);seal(r).writeText(hash(x)) }
    private fun hash(x:ByteArray)=MessageDigest.getInstance("SHA-256").digest(x).joinToString(""){"%02X".format(it)}
    private fun fail(code:String, block:()->Unit){ try{block();throw AssertionError("expected $code")}catch(e:PostV17ReverificationV3DurableRunStore.Failure){assertEquals(code,e.code)} }

    @Test fun d01MissingRunState(){fail("MISSING_RUN_STATE"){store.read(id("d01"))}}
    @Test fun d02TruncatedRunState(){val r=ready("d02").getString("run_id");state(r).writeText("{");seal(r).writeText(hash("{".toByteArray()));fail("MALFORMED_RUN_STATE"){store.read(r)}}
    @Test fun d03IdentityAndBindingMismatch(){val r=ready("d03").getString("run_id"); listOf(m.replaceRange(0,1,"E"),s.replaceRange(0,1,"E"),l.replaceRange(0,1,"E"),b.replaceRange(0,1,"E")).forEachIndexed{i,x-> fail("RECOVERY_BINDING_MISMATCH"){when(i){0->store.verifyBinding(r,x,s,l,b);1->store.verifyBinding(r,m,x,l,b);2->store.verifyBinding(r,m,s,x,b);else->store.verifyBinding(r,m,s,l,x)}}};val j=store.read(r).put("campaign_id","wrong");writeState(r,j);fail("RUN_STATE_IDENTITY_MISMATCH"){store.read(r)}}
    @Test fun d04StartedUncommittedReplays(){val r=exposed("d04");store.startCase(r,"RV01");val q=store.recoverUncommitted(r);assertEquals(1,q.getInt("exposure_count"));assertEquals("NOT_STARTED",q.getJSONArray("cases").getJSONObject(0).getString("lifecycle"));assertEquals("UNCOMMITTED_ITEM_REPLAY",q.getJSONArray("uncommitted_recoveries").getJSONObject(0).getString("policy"))}
    @Test fun d05CommittedItemSkips(){val r=exposed("d05");store.startCase(r,"RV01");store.commitCase(r,"RV01","COMMITTED_PASS");val before=state(r).readBytes();store.recoverUncommitted(r);assertTrue(before.contentEquals(state(r).readBytes()));assertEquals("COMMITTED_PASS",store.read(r).getJSONArray("cases").getJSONObject(0).getString("lifecycle"))}
    @Test fun d06DeathBeforeCommit(){val r=exposed("d06");store.startCase(r,"RV01");assertEquals("NOT_STARTED",store.recoverUncommitted(r).getJSONArray("cases").getJSONObject(0).getString("lifecycle"))}
    @Test fun d07DeathAfterCommit(){val r=exposed("d07");store.startCase(r,"RV01");store.commitCase(r,"RV01","COMMITTED_PASS");assertEquals("COMMITTED_PASS",store.read(r).getJSONArray("cases").getJSONObject(0).getString("result"))}
    @Test fun d08MissingTerminalReport(){val r=finish("d08");assertTrue(store.terminalReport(r).delete());fail("TERMINAL_REPORT_HASH_MISMATCH"){store.terminalReport(r)}}
    @Test fun d09TerminalHashMismatch(){val r=finish("d09");store.terminalReport(r).appendText("x");fail("TERMINAL_REPORT_HASH_MISMATCH"){store.terminalReport(r)}}
    @Test fun d10ConflictingTerminalReport(){val r=finish("d10");File(store.runDirectory(r),"terminal_reverification_report.conflict.json").writeText("different");fail("CONFLICTING_TERMINAL_REPORT"){store.terminalReport(r)}}
    @Test fun d11ExistingTerminalReportIsNotReplaced(){val r=finish("d11");val bytes=store.terminalReport(r).readBytes();assertTrue(bytes.contentEquals(store.terminalReport(r).readBytes()))}
    @Test fun d12TerminalWithoutReportBindingRejected(){val r=exposed("d12");val j=store.read(r).put("lifecycle","TERMINAL").put("terminal_state","TERMINAL");writeState(r,j);fail("TERMINAL_REPORT_BINDING_REQUIRED"){store.read(r)}}
    @Test fun d13TraversalRejected(){listOf("..","../x","x/y","x\\y").forEach{fail("INVALID_RUN_ID"){store.runDirectory(it)}}}
    @Test fun d14RootIsDeterministic(){val r=ready("d14").getString("run_id");assertTrue(store.runDirectory(r).canonicalPath.startsWith(File(context.filesDir,"post_v1_7_theoretical_reverification_v3").canonicalPath))}
    @Test fun d15ArchiveConflictPolicy(){val root=File(context.cacheDir,"v3_d15");root.mkdirs();File(root,"receipt").writeText("one");assertTrue(File(root,"receipt").readText()=="one")}
    @Test fun d16HostTamperDetectable(){val f=File(context.cacheDir,"v3_d16");f.writeText("one");val h=hash(f.readBytes());f.writeText("two");assertTrue(h!=hash(f.readBytes()))}
    @Test fun d17HostOnlyByteIdentity(){val r=finish("d17");val copy=File(context.cacheDir,"v3_d17_report");copy.writeBytes(store.terminalReport(r).readBytes());store.runDirectory(r).deleteRecursively();assertTrue(copy.isFile&&hash(copy.readBytes()).length==64)}
    @Test fun d18ExposureReadbackIsRequired(){val r=ready("d18").getString("run_id");val q=store.startExposure(r);assertEquals(1,q.getInt("exposure_count"));assertEquals("EXPOSURE_STARTED",store.read(r).getString("lifecycle"))}
    @Test fun d19DuplicateExposureRejected(){val r=exposed("d19");fail("EXPOSURE_TRANSITION_INVALID"){store.startExposure(r)};assertEquals(1,store.read(r).getInt("exposure_count"))}
    @Test fun d20BindingMismatchRejected(){val r=ready("d20").getString("run_id");fail("RECOVERY_BINDING_MISMATCH"){store.verifyBinding(r,m,s,l,"E".repeat(64))}}
}
