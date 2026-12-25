package org.framechanics.app.production

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Administrative reader for already-finalized campaign reports.
 *
 * A relative persisted location is meaningful only under the authoritative run
 * directory. This reader never creates, moves, repairs, or finalizes evidence.
 */
internal object ProductionRawLikeTerminalReportLocator {
    const val TERMINAL_REPORT_SCHEMA = "production_raw_like_terminal_report_v2"

    data class Identity(val campaignId: String, val campaignVersion: String, val runId: String)
    data class Observation(
        val file: File,
        val bytes: ByteArray,
        val sha256: String,
        val report: JSONObject,
        val persistedPathWasAbsolute: Boolean,
    )

    class Failure(val code: String) : IllegalStateException(code)

    fun observe(
        authoritativeRunDirectory: File,
        persistedTerminalReportPath: String,
        persistedSha256: String,
        expectedIdentity: Identity,
    ): Observation {
        val resolved = resolve(authoritativeRunDirectory, persistedTerminalReportPath)
        if (!resolved.isFile) throw Failure("TERMINAL_REPORT_MISSING")
        if (!resolved.canRead()) throw Failure("TERMINAL_REPORT_UNREADABLE")
        val bytes = try {
            resolved.readBytes()
        } catch (_: Exception) {
            throw Failure("TERMINAL_REPORT_UNREADABLE")
        }
        val digest = sha256(bytes)
        if (digest != persistedSha256) throw Failure("TERMINAL_REPORT_DIGEST_MISMATCH")
        val report = try {
            JSONObject(bytes.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            throw Failure("TERMINAL_REPORT_MALFORMED")
        }
        validateIdentity(report, expectedIdentity)
        return Observation(resolved, bytes, digest, report, File(persistedTerminalReportPath).isAbsolute)
    }

    fun resolve(authoritativeRunDirectory: File, persistedTerminalReportPath: String): File {
        if (persistedTerminalReportPath.isBlank()) throw Failure("TERMINAL_REPORT_PATH_MISSING")
        val runDirectory = try {
            authoritativeRunDirectory.canonicalFile
        } catch (_: Exception) {
            throw Failure("AUTHORITATIVE_RUN_DIRECTORY_INVALID")
        }
        if (!runDirectory.isDirectory) throw Failure("AUTHORITATIVE_RUN_DIRECTORY_MISSING")
        val persisted = File(persistedTerminalReportPath)
        if (persisted.isAbsolute) return try {
            persisted.canonicalFile
        } catch (_: Exception) {
            throw Failure("TERMINAL_REPORT_PATH_INVALID")
        }
        val resolved = try {
            File(runDirectory, persistedTerminalReportPath).canonicalFile
        } catch (_: Exception) {
            throw Failure("TERMINAL_REPORT_PATH_INVALID")
        }
        val root = runDirectory.path
        val candidate = resolved.path
        if (candidate != root && !candidate.startsWith(root + File.separator)) {
            throw Failure("TERMINAL_REPORT_PATH_ESCAPES_RUN_DIRECTORY")
        }
        return resolved
    }

    private fun validateIdentity(report: JSONObject, expected: Identity) {
        if (report.optString("schema_version") != TERMINAL_REPORT_SCHEMA) {
            throw Failure("TERMINAL_REPORT_SCHEMA_MISMATCH")
        }
        if (report.optString("campaign_id") != expected.campaignId ||
            report.optString("campaign_version") != expected.campaignVersion
        ) {
            throw Failure("TERMINAL_REPORT_CAMPAIGN_IDENTITY_MISMATCH")
        }
        if (report.optString("run_id") != expected.runId) {
            throw Failure("TERMINAL_REPORT_RUN_ID_MISMATCH")
        }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02X".format(it) }
}
