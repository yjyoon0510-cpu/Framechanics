package org.framechanics.app.storage

import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class IntegrityCheckStatus {
    VERIFIED,
    INCOMPLETE,
    MISSING,
    SIZE_MISMATCH,
    HASH_MISMATCH,
    INVALID_RELATIVE_PATH,
}

data class IntegrityCheckResult(
    val artifactId: String,
    val status: IntegrityCheckStatus,
    val actualByteLength: Long? = null,
    val actualSha256: String? = null,
)

object IntegrityVerifier {
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verify(sessionDirectory: File, artifact: ArtifactRecord): IntegrityCheckResult {
        if (artifact.state != ArtifactState.FINALIZED || !artifact.immutable) {
            return IntegrityCheckResult(artifact.artifactId, IntegrityCheckStatus.INCOMPLETE)
        }
        val file = resolveRelative(sessionDirectory, artifact.relativePath)
            ?: return IntegrityCheckResult(artifact.artifactId, IntegrityCheckStatus.INVALID_RELATIVE_PATH)
        if (!file.isFile) {
            return IntegrityCheckResult(artifact.artifactId, IntegrityCheckStatus.MISSING)
        }
        val length = file.length()
        if (artifact.byteLength != length) {
            return IntegrityCheckResult(
                artifact.artifactId,
                IntegrityCheckStatus.SIZE_MISMATCH,
                actualByteLength = length,
            )
        }
        val digest = sha256(file)
        if (!digest.equals(artifact.sha256, ignoreCase = true)) {
            return IntegrityCheckResult(
                artifact.artifactId,
                IntegrityCheckStatus.HASH_MISMATCH,
                actualByteLength = length,
                actualSha256 = digest,
            )
        }
        return IntegrityCheckResult(
            artifact.artifactId,
            IntegrityCheckStatus.VERIFIED,
            actualByteLength = length,
            actualSha256 = digest,
        )
    }

    fun resolveRelative(root: File, relativePath: String): File? {
        val candidate = File(root, relativePath)
        val rootPath = root.canonicalFile.toPath()
        val candidatePath = candidate.canonicalFile.toPath()
        return candidate.takeIf { candidatePath.startsWith(rootPath) && !File(relativePath).isAbsolute }
    }
}
