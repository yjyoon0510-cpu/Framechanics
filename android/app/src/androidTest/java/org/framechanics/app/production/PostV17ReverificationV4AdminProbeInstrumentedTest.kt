package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** P01–P10: app-private administrative filesystem checks only. */
@RunWith(AndroidJUnit4::class)
class PostV17ReverificationV4AdminProbeInstrumentedTest {
    private val files get()=InstrumentationRegistry.getInstrumentation().targetContext.filesDir
    private fun r(n:String)=PostV17ReverificationV4AdminProbe.run(files,n)
    @Test fun p01Create()=assertEquals(PostV17ReverificationV4AdminProbe.Outcome.PASS,r("p01").outcome)
    @Test fun p02Write()=assertTrue(r("p02").bytes>0)
    @Test fun p03Readback()=assertEquals(64,r("p03").sha256.length)
    @Test fun p04DistinctPayloads()=assertNotEquals(r("p04a").sha256,r("p04b").sha256)
    @Test fun p05DeleteLeavesNoFile(){r("p05");assertFalse(File(PostV17ReverificationV4AdminProbe.root(files),".v4_admin_probe_p05").exists())}
    @Test fun p06Delete()=assertEquals(PostV17ReverificationV4AdminProbe.Outcome.PASS,r("p06").outcome)
    @Test fun p07DeleteVerification()=assertFalse(File(PostV17ReverificationV4AdminProbe.root(files),".v4_admin_probe_p07").exists())
    @Test fun p08TypedOutcome()=assertEquals("PASS",r("p08").outcome.name)
    @Test fun p09NotRealRun(){r("p09");assertFalse(File(PostV17ReverificationV4AdminProbe.root(files),"run_20260914_v4_01").exists())}
    @Test fun p10NoCollision()=assertEquals(PostV17ReverificationV4AdminProbe.Outcome.PASS,r("p10").outcome)
}
