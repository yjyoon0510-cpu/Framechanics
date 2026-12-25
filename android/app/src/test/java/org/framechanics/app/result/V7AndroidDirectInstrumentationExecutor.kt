package org.framechanics.app.result

import java.security.MessageDigest

data class V7AndroidTarget(
    val targetId: String,
    val appPackage: String,
    val testPackage: String,
    val component: String,
    val testClass: String,
    val testMethod: String,
    val appIdentity: String,
    val testIdentity: String,
    val runId: String,
    val attempt: Int,
    val adapterId: String,
)

data class V7ProcessResult(val exit: Int, val output: String)

fun interface V7AndroidProcessRunner {
    fun run(arguments: List<String>): V7ProcessResult
}

data class V7InstalledPackageIdentity(
    val packageName: String,
    val apkPath: String,
    val sha256: String,
)

data class V7AndroidPrecheck(
    val passed: Boolean,
    val diagnostic: String,
    val targetIdentity: V7InstalledPackageIdentity? = null,
    val testIdentity: V7InstalledPackageIdentity? = null,
)

/** Read-only package identity checks surround every direct instrumentation launch. */
class V7AndroidDirectInstrumentationExecutor(
    private val runner: V7AndroidProcessRunner,
    private val devices: () -> List<String>,
) {
    data class Counters(val installs: Int = 0, val uninstalls: Int = 0, val dataClears: Int = 0)

    fun precheck(target: V7AndroidTarget): V7AndroidPrecheck {
        if (!valid(target)) return rejected("TARGET_METADATA_INVALID")
        if (devices().size != 1) return rejected("DEVICE_BINDING_INVALID")
        if (!isSha256(target.appIdentity)) return rejected("EXPECTED_TARGET_APK_SHA_INVALID")
        if (!isSha256(target.testIdentity)) return rejected("EXPECTED_TEST_APK_SHA_INVALID")

        val targetPath = packagePath(target.appPackage, "TARGET") ?: return lastFailure()
        val testPath = packagePath(target.testPackage, "TEST") ?: return lastFailure()
        if (!instrumentationRegistered(target)) return lastFailure()

        val targetInstalled = packageIdentity(target.appPackage, targetPath, "TARGET") ?: return lastFailure()
        if (targetInstalled.sha256 != target.appIdentity.uppercase()) {
            return rejected("TARGET_APK_IDENTITY_MISMATCH:expected=${target.appIdentity.uppercase()}:actual=${targetInstalled.sha256}")
        }
        val testInstalled = packageIdentity(target.testPackage, testPath, "TEST") ?: return lastFailure()
        if (testInstalled.sha256 != target.testIdentity.uppercase()) {
            return rejected("TEST_APK_IDENTITY_MISMATCH:expected=${target.testIdentity.uppercase()}:actual=${testInstalled.sha256}")
        }
        return V7AndroidPrecheck(true, "PACKAGE_IDENTITY_PRECHECK_PASS", targetInstalled, testInstalled)
    }

    fun execute(target: V7AndroidTarget): V7AdapterResult {
        val before = precheck(target)
        if (!before.passed) return failure(target, before.diagnostic)

        val command = listOf(
            "shell", "am", "instrument", "-w", "-r", "-e", "class",
            "${target.testClass}#${target.testMethod}", target.component,
        )
        val process = try {
            runner.run(command)
        } catch (error: Throwable) {
            return failure(target, "INSTRUMENTATION_LAUNCH_FAILED:${error.javaClass.simpleName}")
        }
        val exact = process.output.contains(target.testClass) && process.output.contains("test=${target.testMethod}")
        val outcome = when {
            !exact -> V7AdapterOutcome.INFRASTRUCTURE_ERROR
            process.output.contains("OK (1 test)") -> V7AdapterOutcome.PASS
            process.output.contains("FAILURES!!!") -> V7AdapterOutcome.CONTRACT_FAIL
            else -> V7AdapterOutcome.INFRASTRUCTURE_ERROR
        }
        val after = precheck(target)
        if (!after.passed) {
            return failure(
                target,
                "POST_DISPATCH_PACKAGE_IDENTITY_CHECK_FAILED:${after.diagnostic}",
                sha(process.output),
            )
        }
        return V7AdapterResult(
            target.targetId,
            "${target.testClass}#${target.testMethod}",
            V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION,
            target.runId,
            target.attempt,
            outcome,
            "direct-instrumentation;pre=${before.diagnostic};post=${after.diagnostic};exit=${process.exit}",
            sha(process.output),
        )
    }

    fun counters() = Counters()

    fun postExposureFailure(packagePresent: Boolean, dataPresent: Boolean, identityMatches: Boolean = true) =
        if (packagePresent && dataPresent && identityMatches) null else "POST_EXPOSURE_PACKAGE_STATE_INTEGRITY_FAILURE"

    private var mostRecentFailure: String = "PACKAGE_IDENTITY_PRECHECK_FAILED"

    private fun rejected(diagnostic: String): V7AndroidPrecheck {
        mostRecentFailure = diagnostic
        return V7AndroidPrecheck(false, diagnostic)
    }

    private fun lastFailure() = V7AndroidPrecheck(false, mostRecentFailure)

    private fun packagePath(packageName: String, role: String): String? {
        val result = command(listOf("shell", "pm", "path", packageName), "${role}_PACKAGE_PATH_QUERY_FAILED") ?: return null
        val lines = result.output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val paths = lines.mapNotNull { line ->
            line.removePrefix("package:").takeIf { line.startsWith("package:") && it.isNotBlank() }
        }
        if (lines.size != 1 || paths.size != 1) {
            rejected("${role}_PACKAGE_PATH_AMBIGUOUS_OR_UNREADABLE")
            return null
        }
        return paths.single()
    }

    private fun instrumentationRegistered(target: V7AndroidTarget): Boolean {
        val result = command(listOf("shell", "pm", "list", "instrumentation"), "INSTRUMENTATION_COMPONENT_QUERY_FAILED") ?: return false
        val expected = "instrumentation:${target.component} (target=${target.appPackage})"
        if (result.output.lineSequence().map { it.trim() }.none { it == expected }) {
            rejected("INSTRUMENTATION_COMPONENT_NOT_REGISTERED")
            return false
        }
        return true
    }

    private fun packageIdentity(packageName: String, path: String, role: String): V7InstalledPackageIdentity? {
        val result = command(listOf("shell", "sha256sum", path), "${role}_PACKAGE_HASH_QUERY_FAILED") ?: return null
        val line = result.output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.singleOrNull()
        val match = line?.let { SHA256_SUM.matchEntire(it) }
        if (match == null || match.groupValues[2] != path) {
            rejected("${role}_PACKAGE_HASH_UNREADABLE")
            return null
        }
        return V7InstalledPackageIdentity(packageName, path, match.groupValues[1].uppercase())
    }

    private fun command(arguments: List<String>, failureDiagnostic: String): V7ProcessResult? = try {
        runner.run(arguments).also { if (it.exit != 0) rejected(failureDiagnostic) }.takeIf { it.exit == 0 }
    } catch (error: Throwable) {
        rejected("$failureDiagnostic:${error.javaClass.simpleName}")
        null
    }

    private fun valid(target: V7AndroidTarget) =
        listOf(
            target.targetId, target.appPackage, target.testPackage, target.component,
            target.testClass, target.testMethod, target.runId, target.adapterId,
        ).all { it.matches(VALID_TOKEN) } && target.attempt > 0

    private fun isSha256(value: String) = value.matches(SHA256)

    private fun failure(target: V7AndroidTarget, diagnostic: String, evidenceSha256: String? = null) =
        V7AdapterResult(
            target.targetId,
            "${target.testClass}#${target.testMethod}",
            V7ExecutionSurface.ANDROID_DIRECT_INSTRUMENTATION,
            target.runId,
            target.attempt,
            V7AdapterOutcome.INFRASTRUCTURE_ERROR,
            diagnostic,
            evidenceSha256,
        )

    private fun sha(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02X".format(it) }

    private companion object {
        val VALID_TOKEN = Regex("[A-Za-z0-9_.$:/#-]+")
        val SHA256 = Regex("[A-Fa-f0-9]{64}")
        val SHA256_SUM = Regex("([A-Fa-f0-9]{64})\\s+(.+)")
    }
}
