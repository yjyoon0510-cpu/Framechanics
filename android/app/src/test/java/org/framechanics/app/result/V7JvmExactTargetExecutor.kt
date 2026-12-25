package org.framechanics.app.result

import java.io.File
import java.security.MessageDigest
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory

/** Concrete registry-only Gradle/JUnit launcher; it never accepts caller selectors. */
class V7JvmExactTargetExecutor(private val androidRoot: File) : V7RvAdapter {
    override fun execute(entry: V7RvEntry, runId: String, attempt: Int): V7AdapterResult {
        if (entry.surface != V7ExecutionSurface.JVM) return failure(entry, runId, attempt, "JVM_SURFACE_REQUIRED")
        val parts = entry.entrypoint.split("#", limit = 2)
        if (parts.size != 2 || parts.any { it.isBlank() }) return failure(entry, runId, attempt, "MALFORMED_FROZEN_ENTRYPOINT")
        val selector = "${parts[0]}.${parts[1]}"
        val evidenceDirectory = File(
            androidRoot,
            "app/build/v7-jvm-executor-results/${runId.replace(Regex("[^A-Za-z0-9_-]"), "_")}-${attempt}-${UUID.randomUUID()}",
        ).apply { require(mkdirs()) { "JVM_EVIDENCE_DIRECTORY_UNAVAILABLE" } }
        // Android's unit-test task owns its standard XML output directory.  Remove the
        // requested class's old report before launch, then preserve the freshly emitted
        // report in this immutable per-attempt evidence directory.
        val taskReport = File(androidRoot, "app/build/test-results/testDebugUnitTest/TEST-${parts[0]}.xml")
        if (taskReport.exists() && !taskReport.delete()) {
            return failure(entry, runId, attempt, "JVM_STALE_RESULT_XML_UNREMOVABLE")
        }
        val projectCacheDirectory = File(evidenceDirectory, "project-cache").apply { require(mkdirs()) { "JVM_PROJECT_CACHE_UNAVAILABLE" } }
        val process = try {
            ProcessBuilder(
                "cmd", "/c", "gradlew.bat", "--no-daemon", "--project-cache-dir", projectCacheDirectory.absolutePath,
                ":app:testDebugUnitTest", "--tests", selector,
            ).directory(androidRoot).redirectErrorStream(true).start()
        } catch (error: Throwable) {
            return failure(entry, runId, attempt, "JVM_LAUNCHER_UNAVAILABLE:${error.javaClass.simpleName}")
        }
        val log = process.inputStream.bufferedReader().use { it.readText() }
        val exit = process.waitFor()
        val logFile = File(evidenceDirectory, "gradle-output.txt").apply { writeText(log) }
        val report = File(evidenceDirectory, taskReport.name)
        if (taskReport.isFile) taskReport.copyTo(report, overwrite = true)
        if (!report.isFile) {
            return V7AdapterResult(
                entry.id, entry.entrypoint, entry.surface, runId, attempt,
                V7AdapterOutcome.INFRASTRUCTURE_ERROR,
                "JVM_RESULT_XML_MISSING:exit=$exit;log=${logFile.absolutePath};log_sha=${sha(log)}",
                sha(log),
            )
        }
        return assessReport(entry, runId, attempt, exit, log, report)
    }

    /** Shared final XML acceptance rule, exposed for controlled exact-cardinality evidence. */
    internal fun assessReport(
        entry: V7RvEntry,
        runId: String,
        attempt: Int,
        exit: Int,
        log: String,
        report: File,
    ): V7AdapterResult {
        val parts = entry.entrypoint.split("#", limit = 2)
        if (parts.size != 2 || parts.any { it.isBlank() }) return failure(entry, runId, attempt, "MALFORMED_FROZEN_ENTRYPOINT")
        if (!report.isFile) return failure(entry, runId, attempt, "JVM_RESULT_XML_MISSING")
        return try {
            val suite = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(report).documentElement
            val tests = suite.getAttribute("tests").toIntOrNull() ?: return failure(entry, runId, attempt, "JVM_RESULT_XML_INVALID")
            val failures = suite.getAttribute("failures").toIntOrNull() ?: return failure(entry, runId, attempt, "JVM_RESULT_XML_INVALID")
            val errors = suite.getAttribute("errors").toIntOrNull() ?: return failure(entry, runId, attempt, "JVM_RESULT_XML_INVALID")
            val methods = suite.getElementsByTagName("testcase")
            val exact = (0 until methods.length).count {
                val attributes = methods.item(it).attributes
                attributes.getNamedItem("classname")?.nodeValue == parts[0] &&
                    attributes.getNamedItem("name")?.nodeValue == parts[1]
            }
            val outcome = when {
                tests != 1 || exact != 1 -> V7AdapterOutcome.INFRASTRUCTURE_ERROR
                errors != 0 -> V7AdapterOutcome.INFRASTRUCTURE_ERROR
                failures != 0 -> V7AdapterOutcome.CONTRACT_FAIL
                exit == 0 -> V7AdapterOutcome.PASS
                else -> V7AdapterOutcome.INFRASTRUCTURE_ERROR
            }
            val xmlSha = sha(report.readText())
            V7AdapterResult(
                entry.id,
                entry.entrypoint,
                entry.surface,
                runId,
                attempt,
                outcome,
                "JVM_XML:tests=$tests:exact=$exact:failures=$failures:errors=$errors:exit=$exit;report=${report.absolutePath};xml_sha=$xmlSha",
                sha(log),
            )
        } catch (error: Throwable) {
            failure(entry, runId, attempt, "JVM_RESULT_XML_UNREADABLE:${error.javaClass.simpleName}")
        }
    }

    private fun failure(entry: V7RvEntry, runId: String, attempt: Int, diagnostic: String) = V7AdapterResult(
        entry.id, entry.entrypoint, entry.surface, runId, attempt,
        V7AdapterOutcome.INFRASTRUCTURE_ERROR, diagnostic, null,
    )

    private fun sha(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .joinToString("") { "%02X".format(it) }
}
