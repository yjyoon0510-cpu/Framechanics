package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The V5 Android endpoint journals administrative actions only; it cannot invoke RV methods. */
@RunWith(AndroidJUnit4::class)
class PostV17ReverificationV5DirectInstrumentationTest {
    private val args get()=InstrumentationRegistry.getArguments(); private val store get()=PostV17ReverificationV5DurableRunStore(InstrumentationRegistry.getInstrumentation().targetContext)
    private fun value(k:String)=requireNotNull(args.getString(k)){"MISSING_$k"}; private fun hashes()=arrayOf(value("manifest_sha256"),value("software_snapshot_sha256"),value("ledger_sha256"),value("binding_sha256"))
    @Test fun administrativeAction(){val action=value("v5_action");val run=value("run_id");when(action){
        "registry-audit"->RvExecutionRegistryV5.audit()
        "initialize"->{val x=hashes();assertEquals("READY_FOR_EXPOSURE",store.initialize(run,x[0],x[1],x[2],x[3]).getString("lifecycle"))}
        "read"->assertTrue(store.read(run).has("cases"))
        "verify-bound"->{val x=hashes();assertTrue(store.verifyBinding(run,x[0],x[1],x[2],x[3]).has("cases"))}
        "expose"->assertEquals(1,store.expose(run).getInt("exposure_count"))
        "dummy-jvm"->assertEquals("EXPOSURE_STARTED",store.dummy(run,"ADMIN_JVM_PACKAGE_NEUTRAL").getString("lifecycle"))
        "dummy-android"->assertEquals("EXPOSURE_STARTED",store.dummy(run,"ADMIN_ANDROID_DIRECT_SELECTOR").getString("lifecycle"))
        "recover"->assertEquals(1,store.recover(run).getInt("exposure_count"))
        "finalize"->assertEquals("TERMINAL",store.finalizeDummy(run).getString("lifecycle"))
        "verify-terminal"->assertTrue(store.terminalReport(run).isFile)
        else->throw IllegalArgumentException("UNKNOWN_V5_ADMIN_ACTION")
    }}
}
