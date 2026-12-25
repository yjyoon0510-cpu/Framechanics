package org.framechanics.app.result

import java.io.File

/** Standalone host entry point: invokes the concrete executor outside a Gradle test-worker lock. */
object V7JvmExactTargetExecutorCli {
    @JvmStatic
    fun main(arguments: Array<String>) {
        require(arguments.size == 6) { "androidRoot receiptPath targetId entrypoint runId attempt required" }
        val entry = V7RvEntry(
            id = arguments[2],
            ordinal = 1,
            surface = V7ExecutionSurface.JVM,
            entrypoint = arguments[3],
            contract = "ADMIN_JVM_EXECUTOR_CONTROL",
        )
        val result = V7JvmExactTargetExecutor(File(arguments[0])).execute(entry, arguments[4], arguments[5].toInt())
        val receipt = File(arguments[1])
        receipt.parentFile?.mkdirs()
        receipt.writeText(
            listOf(
                "target_id=${result.targetId}",
                "entrypoint=${result.entrypoint}",
                "outcome=${result.outcome}",
                "diagnostic=${result.diagnostic.replace("\n", " ")}",
                "evidence_sha256=${result.evidenceSha256.orEmpty()}",
            ).joinToString("\n", postfix = "\n"),
        )
        println("V7_JVM_EXECUTOR_RECEIPT=${receipt.absolutePath}")
    }
}
