package org.framechanics.app.production

import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The only V4 direct-instrumentation endpoint.  Every action is administrative-only. */
@RunWith(AndroidJUnit4::class)
class PostV17ReverificationV4DirectInstrumentationTest {
    private val args get()=InstrumentationRegistry.getArguments()
    private val store get()=PostV17ReverificationV4DurableRunStore(InstrumentationRegistry.getInstrumentation().targetContext)
    private fun v(k:String)=requireNotNull(args.getString(k)){"MISSING_$k"}
    private fun d()=arrayOf(v("manifest_sha256"),v("software_snapshot_sha256"),v("ledger_sha256"),v("binding_sha256"))
    @Test fun administrativeAction(){
        val action=v("v4_action");val run=v("run_id")
        when(action){
            "probe" -> assertEquals(PostV17ReverificationV4AdminProbe.Outcome.PASS,PostV17ReverificationV4AdminProbe.run(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,"direct").outcome)
            "initialize" -> {val x=d();assertEquals("READY_FOR_EXPOSURE",store.initialize(run,x[0],x[1],x[2],x[3]).getString("lifecycle"))}
            "read" -> assertTrue(store.read(run).has("cases"))
            "verify-bound" -> {val x=d();assertTrue(store.verifyBinding(run,x[0],x[1],x[2],x[3]).has("cases"))}
            "expose" -> assertEquals(1,store.startExposure(run).getInt("exposure_count"))
            "dummy-commit" -> assertEquals("EXPOSURE_STARTED",store.commitAdministrativeItem(run,"AD01").getString("lifecycle"))
            "dummy-kill" -> {store.commitAdministrativeItem(run,"AD01");Process.killProcess(Process.myPid())}
            "recover" -> assertEquals(1,store.recoverUncommitted(run).getInt("exposure_count"))
            "dummy-finalize" -> assertEquals("TERMINAL",store.finalizeAdministrative(run).getString("lifecycle"))
            "verify-terminal" -> assertTrue(store.terminalReport(run).isFile)
            else -> throw IllegalArgumentException("UNKNOWN_V4_ACTION")
        }
    }
}
