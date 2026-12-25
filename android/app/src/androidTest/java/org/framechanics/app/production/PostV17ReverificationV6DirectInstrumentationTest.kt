package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Fixed V6 journal endpoint. It accepts action/run identity, never a test selector or RV ID. */
@RunWith(AndroidJUnit4::class)
class PostV17ReverificationV6DirectInstrumentationTest {
    private val args get()=InstrumentationRegistry.getArguments()
    private val store get()=PostV17ReverificationV6DurableRunStore(InstrumentationRegistry.getInstrumentation().targetContext)
    private fun v(k:String)=requireNotNull(args.getString(k)){"MISSING_$k"}
    private fun ids()=PostV17ReverificationV6DurableRunStore.Ids(v("manifest_sha256"),v("registry_sha256"),v("binding_sha256"),v("software_snapshot_sha256"),v("ledger_sha256"),v("claim_boundary_sha256"),v("app_apk_sha256"),v("test_apk_sha256"))
    @Test fun v6Action(){ val action=v("v6_action");val run=v("run_id");when(action){
        "audit" -> RvExecutionRegistryV6.audit()
        "create-real" -> assertEquals("READY",store.initialize(run,RvExecutionRegistryV6.RunKind.REAL_SCIENTIFIC_RUN,ids()).getString("lifecycle"))
        "create-shadow" -> assertEquals("READY",store.initialize(run,RvExecutionRegistryV6.RunKind.ADMIN_SHADOW_RUN,ids()).getString("lifecycle"))
        "verify-bound" -> assertTrue(store.verifyBinding(run,ids()).has("cases"))
        "expose" -> assertEquals("EXPOSED",store.expose(run).getString("lifecycle"))
        "start-next" -> assertEquals("STARTED",store.startNext(run).getJSONArray("cases").getJSONObject(store.read(run).getInt("next_case_ordinal")-1).getString("lifecycle"))
        "execution-complete" -> assertEquals("EXECUTION_COMPLETE",store.executionComplete(run,v("evidence_sha256")).getJSONArray("cases").getJSONObject(store.read(run).getInt("next_case_ordinal")-1).getString("lifecycle"))
        "commit-pass" -> assertEquals("COMMITTED_PASS",store.commitNext(run,"COMMITTED_PASS").getJSONArray("cases").getJSONObject(store.read(run).getInt("next_case_ordinal")-2).getString("lifecycle"))
        "commit-fail" -> assertEquals("COMMITTED_FAIL",store.commitNext(run,"COMMITTED_FAIL").getJSONArray("cases").getJSONObject(store.read(run).getInt("next_case_ordinal")-2).getString("lifecycle"))
        "commit-infrastructure" -> assertEquals("INFRASTRUCTURE_FAILURE",store.commitNext(run,"INFRASTRUCTURE_FAILURE").getJSONArray("cases").getJSONObject(store.read(run).getInt("next_case_ordinal")-2).getString("lifecycle"))
        "recover" -> assertTrue(store.recover(run).has("recovery_count"))
        "record-invariants" -> assertTrue(store.recordInvariants(run,v("evidence_sha256")).has("invariants"))
        "prepare-terminal" -> assertEquals("REPORT_PERSISTED",store.prepareTerminal(run).getString("lifecycle"))
        "terminalize" -> assertEquals("TERMINAL",store.terminalize(run).getString("lifecycle"))
        "verify-terminal" -> assertTrue(store.terminalReport(run).isFile)
        else -> throw IllegalArgumentException("UNKNOWN_V6_ACTION")
    }}
}
