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
 * Startup schedules a local History restore. Destroying the activity before
 * that read completes must discard its stale completion, never submit another
 * task to the retired executor or mutate session data.
 */
class P30HistoryRefreshLifecycleInstrumentedTest {
    @Test
    fun rapidResultsHistoryNavigationLeavesActivityUsable() {
        val activity = launchMainActivity()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            repeat(8) {
                activity.findViewById<View>(R.id.destination_results).performClick()
                activity.findViewById<View>(R.id.destination_history).performClick()
            }
        }
        assertTrue("Rapid History refresh requests must not terminate the activity", awaitMainActivity() === activity)
    }

    @Test
    fun destroyingDuringStartupHistoryRestoreLeavesNextActivityUsable() {
        repeat(3) {
            val activity = launchMainActivity()
            InstrumentationRegistry.getInstrumentation().runOnMainSync { activity.finish() }
            assertTrue("Destroyed activity must leave RESUMED before relaunch", awaitNoLongerResumed(activity))
        }

        // A surviving process and a fresh visible activity prove that queued
        // restore callbacks did not crash the instrumentation process.
        launchMainActivity()
    }

    private fun launchMainActivity(): MainActivity {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.targetContext.startActivity(
            Intent(instrumentation.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        return requireNotNull(awaitMainActivity())
    }

    private fun awaitMainActivity(): MainActivity? {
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
        return null
    }

    private fun awaitNoLongerResumed(activity: MainActivity): Boolean {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            val stillResumed = AtomicReference(false)
            instrumentation.runOnMainSync {
                stillResumed.set(
                    activity in ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED),
                )
            }
            if (!stillResumed.get()) return true
            Thread.sleep(POLL_MILLIS)
        }
        return false
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val POLL_MILLIS = 100L
    }
}
