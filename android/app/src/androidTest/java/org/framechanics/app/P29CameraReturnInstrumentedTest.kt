package org.framechanics.app

import android.content.Intent
import android.os.SystemClock
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

/**
 * Regression for the idle Camera2 surface being recreated after Results has
 * hidden the preview. It neither records nor mutates saved sessions.
 */
class P29CameraReturnInstrumentedTest {
    @Test
    fun resultsToCameraRebindsPreviewBeforeEnablingRecord() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.targetContext.startActivity(
            Intent(instrumentation.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        val main = awaitActivity()
        instrumentation.runOnMainSync {
            main.findViewById<View>(R.id.destination_results).performClick()
            main.findViewById<View>(R.id.destination_camera).performClick()
        }
        assertTrue("Camera return must rebind preview before Record is usable", awaitRecordReady(main))
    }

    private fun awaitActivity(): MainActivity {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            val resumed = AtomicReference<MainActivity?>()
            instrumentation.runOnMainSync {
                resumed.set(
                    ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<MainActivity>()
                        .singleOrNull(),
                )
            }
            resumed.get()?.let { return it }
            Thread.sleep(POLL_MILLIS)
        }
        error("MainActivity did not resume")
    }

    private fun awaitRecordReady(activity: MainActivity): Boolean {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            val ready = AtomicReference(false)
            instrumentation.runOnMainSync {
                val camera = activity.findViewById<View>(R.id.camera_container)
                val record = activity.findViewById<View>(R.id.record_button)
                ready.set(camera.visibility == View.VISIBLE && record.isEnabled)
            }
            if (ready.get()) return true
            Thread.sleep(POLL_MILLIS)
        }
        return false
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val POLL_MILLIS = 100L
    }
}
