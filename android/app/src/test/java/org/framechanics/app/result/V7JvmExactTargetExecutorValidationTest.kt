package org.framechanics.app.result

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** J01-J05 framework-visible controls for the concrete JVM executor. */
class V7JvmExactTargetExecutorValidationTest {
    @Test fun j01AdminPassMapsToPass() {
        val entry = entry("ADMIN_J01_PASS", "passTarget")
        val result = receipt("V7_JVM_J01_RECEIPT")
        val report = reportFor(result)
        println("J01_SELECTOR=${selector(entry)}; J01_XML_SHA=${sha(report.readText())}; J01_DIAGNOSTIC=${result.getValue("diagnostic")}")
        assertEquals(entry.entrypoint, result["entrypoint"])
        assertEquals(V7AdapterOutcome.PASS.name, result["outcome"])
        assertTrue(result.getValue("diagnostic").contains("JVM_XML:tests=1:exact=1:failures=0:errors=0:exit=0"))
        assertTrue(report.isFile)
        assertEquals(sha(report.readText()), result.getValue("diagnostic").substringAfter("xml_sha=").trim())
        assertTrue(result.getValue("evidence_sha256").isNotBlank())
    }

    @Test fun j02AdminAssertionFailureMapsToContractFail() {
        val entry = entry("ADMIN_J02_CONTRACT_FAIL", "contractFailTarget")
        val result = receipt("V7_JVM_J02_RECEIPT")
        val report = reportFor(result)
        println("J02_SELECTOR=${selector(entry)}; J02_XML_SHA=${sha(report.readText())}; J02_DIAGNOSTIC=${result.getValue("diagnostic")}")
        assertEquals(entry.entrypoint, result["entrypoint"])
        assertEquals(V7AdapterOutcome.CONTRACT_FAIL.name, result["outcome"])
        assertTrue(result.getValue("diagnostic").contains("JVM_XML:tests=1:exact=1:failures=1:errors=0:exit=1"))
        assertTrue(report.readText().contains("ADMIN deliberate JVM assertion failure"))
        assertTrue(result.getValue("evidence_sha256").isNotBlank())
    }

    @Test fun j03MissingAdminMethodMapsToInfrastructureError() {
        val entry = entry("ADMIN_J03_MISSING", "missingAdminMethod")
        val result = receipt("V7_JVM_J03_RECEIPT")
        println("J03_SELECTOR=${selector(entry)}; J03_DIAGNOSTIC=${result.getValue("diagnostic")}; J03_EVIDENCE_SHA=${result["evidence_sha256"]}")
        assertEquals(entry.entrypoint, result["entrypoint"])
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR.name, result["outcome"])
        assertTrue(result.getValue("diagnostic").startsWith("JVM_RESULT_XML_MISSING:"))
        assertTrue(result.getValue("evidence_sha256").isNotBlank())
    }

    @Test fun j04ExactOneTargetCardinalityIsRequired() {
        val root = Files.createTempDirectory("v7-j04-").toFile()
        val entry = entry("ADMIN_J04_CARDINALITY", "passTarget")
        val zero = File(root, "zero.xml").apply { writeText(xml(entry, tests = 0, cases = emptyList())) }
        val multiple = File(root, "multiple.xml").apply {
            writeText(xml(entry, tests = 2, cases = listOf("passTarget", "passTarget")))
        }
        val executor = executor()
        val zeroResult = executor.assessReport(entry, "admin_j04_zero", 1, 0, "zero", zero)
        val multipleResult = executor.assessReport(entry, "admin_j04_multiple", 1, 0, "multiple", multiple)
        println(
            "J04_ZERO_RESULT=${zeroResult.outcome}; J04_MULTIPLE_RESULT=${multipleResult.outcome}; " +
                "J04_ZERO_XML_SHA=${sha(zero.readText())}; J04_MULTIPLE_XML_SHA=${sha(multiple.readText())}",
        )
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, zeroResult.outcome)
        assertEquals(V7AdapterOutcome.INFRASTRUCTURE_ERROR, multipleResult.outcome)
    }

    @Test fun j05ReachableJvmLaunchPathIsPackageNeutral() {
        val source = File("src/test/java/org/framechanics/app/result/V7JvmExactTargetExecutor.kt").readText()
        assertTrue(source.contains("\"cmd\", \"/c\", \"gradlew.bat\""))
        assertTrue(source.contains("\":app:testDebugUnitTest\", \"--tests\", selector"))
        listOf("adb", "\"install\"", "\"uninstall\"", "\"clear\"", "connectedAndroidTest", "connectedDebugAndroidTest").forEach {
            assertFalse("Forbidden JVM executor launch token: $it", source.contains(it))
        }
        println("J05_LAUNCH_PATH=cmd/c gradlew.bat :app:testDebugUnitTest --tests exact-selector; J05_AUDIT=PACKAGE_NEUTRAL")
    }

    private fun executor() = V7JvmExactTargetExecutor(androidRoot())

    private fun entry(id: String, method: String) = V7RvEntry(
        id = id,
        ordinal = 1,
        surface = V7ExecutionSurface.JVM,
        entrypoint = "$ADMIN_CLASS#$method",
        contract = "ADMIN_JVM_EXECUTOR_CONTROL",
    )

    private fun reportFor(result: Map<String, String>): File {
        val diagnostic = result.getValue("diagnostic")
        val path = diagnostic.substringAfter("report=", missingDelimiterValue = "").substringBefore(";xml_sha=")
        require(path.isNotBlank()) { "Executor did not bind XML report evidence: $diagnostic" }
        return File(path)
    }

    private fun receipt(name: String): Map<String, String> {
        val file = File(requireNotNull(System.getenv(name)) { "Required standalone executor receipt is absent: $name" })
        require(file.isFile) { "Required standalone executor receipt is unreadable: ${file.absolutePath}" }
        return file.readLines().associate { line ->
            val index = line.indexOf('=')
            require(index > 0) { "Invalid executor receipt line: $line" }
            line.substring(0, index) to line.substring(index + 1)
        }
    }

    private fun androidRoot(): File {
        val current = File(".").canonicalFile
        return when {
            File(current, "gradlew.bat").isFile -> current
            current.name == "app" && File(requireNotNull(current.parentFile), "gradlew.bat").isFile -> current.parentFile
            else -> error("Android Gradle root is unavailable from $current")
        }
    }

    private fun selector(entry: V7RvEntry) = entry.entrypoint.replace('#', '.')

    private fun xml(entry: V7RvEntry, tests: Int, cases: List<String>): String {
        val className = entry.entrypoint.substringBefore("#")
        return buildString {
            append("<testsuite name=\"$className\" tests=\"$tests\" failures=\"0\" errors=\"0\">")
            cases.forEach { append("<testcase name=\"$it\" classname=\"$className\"/>") }
            append("</testsuite>")
        }
    }

    private fun sha(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .joinToString("") { "%02X".format(it) }

    private companion object {
        const val ADMIN_CLASS = "org.framechanics.app.result.V7AdminJvmTargets"
    }
}
