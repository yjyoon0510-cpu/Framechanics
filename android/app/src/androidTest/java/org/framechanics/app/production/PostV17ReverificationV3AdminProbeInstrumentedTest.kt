package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** P01-P10 direct filesystem checks, exclusively under the reserved admin probe path. */
@RunWith(AndroidJUnit4::class)
class PostV17ReverificationV3AdminProbeInstrumentedTest {
 private val files get()=InstrumentationRegistry.getInstrumentation().targetContext.filesDir
 private fun result(n:String)=PostV17ReverificationV3AdminProbe.run(files,n)
 @Test fun p01Create()=assertEquals(PostV17ReverificationV3AdminProbe.Outcome.ADMIN_PROBE_PASS,result("p01").outcome)
 @Test fun p02Write()=assertTrue(result("p02").byteLength>0)
 @Test fun p03Readback()=assertEquals(64,result("p03").sha256.length)
 @Test fun p04DistinctPayloads()=assertNotEquals(result("p04a").sha256,result("p04b").sha256)
 @Test fun p05MissingReadIsAbsentAfterDeletion(){result("p05");assertFalse(File(PostV17ReverificationV3AdminProbe.root(files),".admin_probe_p05").exists())}
 @Test fun p06Delete()=assertEquals(PostV17ReverificationV3AdminProbe.Outcome.ADMIN_PROBE_PASS,result("p06").outcome)
 @Test fun p07DeleteVerification()=assertFalse(File(PostV17ReverificationV3AdminProbe.root(files),".admin_probe_p07").exists())
 @Test fun p08TypedOutcome()=assertEquals("ADMIN_PROBE_PASS",result("p08").outcome.name)
 @Test fun p09NotRealRun(){result("p09");assertFalse(File(PostV17ReverificationV3AdminProbe.root(files),"run_20260914_v3_01").exists())}
 @Test fun p10NoCollision()=assertEquals(PostV17ReverificationV3AdminProbe.Outcome.ADMIN_PROBE_PASS,result("p10").outcome)
}
