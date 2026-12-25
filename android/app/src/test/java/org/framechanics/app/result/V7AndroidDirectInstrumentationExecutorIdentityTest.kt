package org.framechanics.app.result

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V7AndroidDirectInstrumentationExecutorIdentityTest {
    @Test fun id01CorrectInstalledHashesPermitDispatch() {
        val environment = FakeEnvironment()
        val result = executor(environment).execute(target())
        assertEquals(V7AdapterOutcome.PASS, result.outcome)
        assertTrue(environment.instrumentationInvoked)
    }

    @Test fun id02WrongExpectedTargetHashRejectsBeforeInstrumentation() {
        val environment = FakeEnvironment()
        val result = executor(environment).execute(target(appIdentity = OTHER_HASH))
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertTrue(result.diagnostic.startsWith("TARGET_APK_IDENTITY_MISMATCH"))
        assertFalse(environment.instrumentationInvoked)
    }

    @Test fun id03WrongExpectedTestHashRejectsBeforeInstrumentation() {
        val environment = FakeEnvironment()
        val result = executor(environment).execute(target(testIdentity = OTHER_HASH))
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertTrue(result.diagnostic.startsWith("TEST_APK_IDENTITY_MISMATCH"))
        assertFalse(environment.instrumentationInvoked)
    }

    @Test fun id04MalformedInstalledPathFailsClosed() {
        val environment = FakeEnvironment(targetPathOutput = "not-a-package-path")
        val result = executor(environment).execute(target())
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertEquals("TARGET_PACKAGE_PATH_AMBIGUOUS_OR_UNREADABLE", result.diagnostic)
        assertFalse(environment.instrumentationInvoked)
    }

    @Test fun id05MultipleInstalledPathsFailClosed() {
        val environment = FakeEnvironment(targetPathOutput = "package:/data/app/one.apk\npackage:/data/app/two.apk")
        val result = executor(environment).execute(target())
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertEquals("TARGET_PACKAGE_PATH_AMBIGUOUS_OR_UNREADABLE", result.diagnostic)
        assertFalse(environment.instrumentationInvoked)
    }

    @Test fun id06PostDispatchIdentityChangeIsDetected() {
        val environment = FakeEnvironment(changeTargetHashAfterInstrumentation = true)
        val result = executor(environment).execute(target())
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertTrue(result.diagnostic.startsWith("POST_DISPATCH_PACKAGE_IDENTITY_CHECK_FAILED:TARGET_APK_IDENTITY_MISMATCH"))
        assertTrue(environment.instrumentationInvoked)
    }

    @Test fun id07IdentityVerificationHasNoLifecycleMutationPath() {
        val environment = FakeEnvironment()
        val executor = executor(environment)
        assertTrue(executor.precheck(target()).passed)
        assertTrue(environment.commands.flatten().none { it in setOf("install", "uninstall", "clear") })
        assertNull(executor.postExposureFailure(packagePresent = true, dataPresent = true, identityMatches = true))
        assertEquals(
            "POST_EXPOSURE_PACKAGE_STATE_INTEGRITY_FAILURE",
            executor.postExposureFailure(packagePresent = true, dataPresent = true, identityMatches = false),
        )
    }

    @Test fun id08IdentityMismatchCannotReachAmInstrument() {
        val environment = FakeEnvironment()
        val result = executor(environment).execute(target(testIdentity = OTHER_HASH))
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, result.outcome)
        assertTrue(environment.commands.none { command -> command.take(3) == listOf("shell", "am", "instrument") })
    }

    private fun executor(environment: FakeEnvironment) = V7AndroidDirectInstrumentationExecutor(environment, devices = { listOf("device-1") })

    private fun target(appIdentity: String = APP_HASH, testIdentity: String = TEST_HASH) = V7AndroidTarget(
        targetId = "ADMIN_IDENTITY_TEST",
        appPackage = APP_PACKAGE,
        testPackage = TEST_PACKAGE,
        component = COMPONENT,
        testClass = "org.framechanics.app.result.V7AdminAndroidTargets",
        testMethod = "passTarget",
        appIdentity = appIdentity,
        testIdentity = testIdentity,
        runId = "admin_identity_test",
        attempt = 1,
        adapterId = "V7_ANDROID_DIRECT_ADMIN_CONTROL",
    )

    private class FakeEnvironment(
        private val targetPathOutput: String = "package:$TARGET_PATH",
        private val changeTargetHashAfterInstrumentation: Boolean = false,
    ) : V7AndroidProcessRunner {
        val commands = mutableListOf<List<String>>()
        var instrumentationInvoked = false

        override fun run(arguments: List<String>): V7ProcessResult {
            commands += arguments
            return when (arguments) {
                listOf("shell", "pm", "path", APP_PACKAGE) -> V7ProcessResult(0, targetPathOutput)
                listOf("shell", "pm", "path", TEST_PACKAGE) -> V7ProcessResult(0, "package:$TEST_PATH")
                listOf("shell", "pm", "list", "instrumentation") -> V7ProcessResult(0, "instrumentation:$COMPONENT (target=$APP_PACKAGE)")
                listOf("shell", "sha256sum", TARGET_PATH) -> V7ProcessResult(0, "${if (changeTargetHashAfterInstrumentation && instrumentationInvoked) OTHER_HASH else APP_HASH}  $TARGET_PATH")
                listOf("shell", "sha256sum", TEST_PATH) -> V7ProcessResult(0, "$TEST_HASH  $TEST_PATH")
                else -> {
                    if (arguments.take(3) == listOf("shell", "am", "instrument")) {
                        instrumentationInvoked = true
                        V7ProcessResult(0, "class=org.framechanics.app.result.V7AdminAndroidTargets\ntest=passTarget\nOK (1 test)")
                    } else {
                        V7ProcessResult(1, "unexpected command")
                    }
                }
            }
        }
    }

    private companion object {
        const val APP_PACKAGE = "org.framechanics.app"
        const val TEST_PACKAGE = "org.framechanics.app.test"
        const val COMPONENT = "org.framechanics.app.test/androidx.test.runner.AndroidJUnitRunner"
        const val TARGET_PATH = "/data/app/framechanics/base.apk"
        const val TEST_PATH = "/data/app/framechanics.test/base.apk"
        const val APP_HASH = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        const val TEST_HASH = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"
        const val OTHER_HASH = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC"
    }
}
