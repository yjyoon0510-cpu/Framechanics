package org.framechanics.app.production

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Administrative execution targets; these never call any RV test. */
@RunWith(AndroidJUnit4::class)
class V6SurrogateAndroidTest {
    @Test fun surrogateAndroidPass() = assertTrue(true)
    @Test fun surrogateAndroidFail() = assertTrue("intentional administrative fail", false)
}
