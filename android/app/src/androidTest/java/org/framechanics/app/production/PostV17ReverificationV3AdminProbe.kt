package org.framechanics.app.production

import java.io.File
import java.security.MessageDigest

/** Direct app-private administrative readiness probe; never creates a campaign run. */
internal object PostV17ReverificationV3AdminProbe {
    enum class Outcome { ADMIN_PROBE_PASS, ADMIN_PROBE_CREATE_FAILED, ADMIN_PROBE_WRITE_FAILED, ADMIN_PROBE_READ_FAILED, ADMIN_PROBE_CONTENT_MISMATCH, ADMIN_PROBE_DELETE_FAILED, ADMIN_PROBE_DELETE_VERIFICATION_FAILED }
    data class Result(val outcome: Outcome, val byteLength: Int, val sha256: String)
    fun root(files: File) = File(files, "post_v1_7_theoretical_reverification_v3")
    fun run(files: File, nonce: String = "v3_admin_probe_fixed_nonce"): Result {
        val root = root(files); if (!root.isDirectory && !root.mkdirs()) return Result(Outcome.ADMIN_PROBE_CREATE_FAILED,0,"")
        val file = File(root, ".admin_probe_$nonce")
        val payload = "FRAMECHANICS_V3_ADMIN_PROBE:$nonce".toByteArray(Charsets.UTF_8)
        try { file.outputStream().use { it.write(payload); it.flush() } } catch (_: Exception) { return Result(Outcome.ADMIN_PROBE_WRITE_FAILED,0,"") }
        val actual = try { file.readBytes() } catch (_: Exception) { return Result(Outcome.ADMIN_PROBE_READ_FAILED,0,"") }
        if (!actual.contentEquals(payload)) return Result(Outcome.ADMIN_PROBE_CONTENT_MISMATCH,actual.size,sha(actual))
        if (!file.delete()) return Result(Outcome.ADMIN_PROBE_DELETE_FAILED,actual.size,sha(actual))
        if (file.exists()) return Result(Outcome.ADMIN_PROBE_DELETE_VERIFICATION_FAILED,actual.size,sha(actual))
        return Result(Outcome.ADMIN_PROBE_PASS,payload.size,sha(payload))
    }
    private fun sha(value: ByteArray) = MessageDigest.getInstance("SHA-256").digest(value).joinToString(""){"%02X".format(it)}
}
