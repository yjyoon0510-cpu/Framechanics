package org.framechanics.app.production

import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Argument-controlled administrative journal endpoint; it never invokes science. */
@RunWith(AndroidJUnit4::class)
class PostV17ReverificationV3DurabilityInstrumentedTest {
    private val args get() = InstrumentationRegistry.getArguments()
    private val store get() = PostV17ReverificationV3DurableRunStore(InstrumentationRegistry.getInstrumentation().targetContext)
    private fun value(name: String) = requireNotNull(args.getString(name)) { "MISSING_$name" }
    private fun digests() = arrayOf(value("manifest_sha256"), value("software_snapshot_sha256"), value("ledger_sha256"), value("binding_sha256"))

    @Test fun administrativeAction() {
        val action = value("v3_action"); val run = value("run_id")
        when (action) {
            "initialize" -> { val d=digests(); assertEquals("READY_FOR_EXPOSURE", store.initialize(run,d[0],d[1],d[2],d[3]).getString("lifecycle")) }
            "read" -> assertTrue(store.read(run).has("cases"))
            "verify-bound" -> { val d=digests(); assertTrue(store.verifyBinding(run,d[0],d[1],d[2],d[3]).has("cases")) }
            "expose" -> assertEquals(1, store.startExposure(run).getInt("exposure_count"))
            "start" -> assertEquals("STARTED", store.startCase(run,value("case_id")).getJSONArray("cases").getJSONObject(value("case_id").removePrefix("RV").toInt()-1).getString("lifecycle"))
            "commit" -> store.commitCase(run,value("case_id"),value("outcome"))
            "recover" -> store.recoverUncommitted(run)
            "finalize" -> assertEquals("TERMINAL", store.finalizeTerminal(run).getString("lifecycle"))
            "verify-terminal" -> assertTrue(store.terminalReport(run).isFile)
            "admin-probe" -> assertEquals(PostV17ReverificationV3AdminProbe.Outcome.ADMIN_PROBE_PASS, PostV17ReverificationV3AdminProbe.run(InstrumentationRegistry.getInstrumentation().targetContext.filesDir).outcome)
            "dummy-setup-kill" -> { val d=digests(); store.initialize(run,d[0],d[1],d[2],d[3]); store.startExposure(run); store.startCase(run,"RV01"); store.commitCase(run,"RV01","COMMITTED_PASS"); store.startCase(run,"RV02"); Process.killProcess(Process.myPid()) }
            "dummy-recover" -> { val state=store.recoverUncommitted(run); assertEquals("COMMITTED_PASS", state.getJSONArray("cases").getJSONObject(0).getString("lifecycle")); assertEquals("NOT_STARTED", state.getJSONArray("cases").getJSONObject(1).getString("lifecycle")) }
            "dummy-finish" -> { PostV17ReverificationV3DurableRunStore.CASES.drop(1).forEach { id -> store.startCase(run,id); store.commitCase(run,id,"COMMITTED_PASS") }; assertEquals("TERMINAL", store.finalizeTerminal(run).getString("lifecycle")) }
            else -> throw IllegalArgumentException("UNKNOWN_V3_ACTION")
        }
    }
}
