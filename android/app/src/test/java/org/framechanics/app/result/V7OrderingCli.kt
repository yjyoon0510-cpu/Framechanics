package org.framechanics.app.result

import java.io.File

/** Host-only launcher: keeps the actual JVM executor outside the Gradle test worker. */
object V7OrderingCli {
    @JvmStatic fun main(args: Array<String>) {
        require(args.size == 3) { "usage: <android-root> <state-root> <receipt>" }
        val digest = "A".repeat(64)
        val identity = V7DurableOrchestrator.Identity(digest, digest, digest, digest, digest, digest, digest)
        val engine = V7DurableOrchestrator(File(args[1]))
        engine.create("admin_ordering", V7DurableOrchestrator.RunKind.ADMIN_SHADOW_RUN, identity)
        engine.authorize("admin_ordering", identity)
        val state = engine.executeAdminRvOrdering("admin_ordering", identity, V7JvmExactTargetExecutor(File(args[0])))
        val rerun = try { engine.executeAdminRvOrdering("admin_ordering", identity, V7JvmExactTargetExecutor(File(args[0]))); "UNEXPECTED_RERUN" }
        catch (failure: V7DurableOrchestrator.Failure) { failure.code }
        File(args[2]).writeText(buildString {
            appendLine("state_next_admin_rv=${state.getInt("next_admin_rv")}")
            appendLine("state=${state.getJSONArray("admin_rv").getJSONObject(0).getString("state")}")
            appendLine("events=${engine.auditTrail().joinToString(",") { it.phase }}")
            appendLine("rerun=$rerun")
            appendLine("real_rv_callback_count=${state.getInt("real_rv_callback_count")}")
        })
    }
}
