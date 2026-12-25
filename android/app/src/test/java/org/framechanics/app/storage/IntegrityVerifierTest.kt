package org.framechanics.app.storage

import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IntegrityVerifierTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `detects changed truncated missing and invalid artifacts`() {
        val root = temporary.newFolder("session")
        val file = root.resolve("raw/evidence.bin").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val artifact = artifact(
            length = file.length(),
            hash = IntegrityVerifier.sha256(file),
        )
        assertEquals(IntegrityCheckStatus.VERIFIED, IntegrityVerifier.verify(root, artifact).status)

        file.writeBytes(byteArrayOf(1, 2, 9, 4))
        assertEquals(IntegrityCheckStatus.HASH_MISMATCH, IntegrityVerifier.verify(root, artifact).status)

        file.writeBytes(byteArrayOf(1, 2))
        assertEquals(IntegrityCheckStatus.SIZE_MISMATCH, IntegrityVerifier.verify(root, artifact).status)

        file.delete()
        assertEquals(IntegrityCheckStatus.MISSING, IntegrityVerifier.verify(root, artifact).status)

        val escaping = artifact.copy(relativePath = "../outside.bin")
        assertEquals(
            IntegrityCheckStatus.INVALID_RELATIVE_PATH,
            IntegrityVerifier.verify(root, escaping).status,
        )
    }

    @Test
    fun `open artifacts are explicitly incomplete`() {
        val root = temporary.newFolder("open-session")
        assertEquals(
            IntegrityCheckStatus.INCOMPLETE,
            IntegrityVerifier.verify(root, artifact().copy(state = ArtifactState.OPEN)).status,
        )
    }

    private fun artifact(length: Long = 4, hash: String = "00") = ArtifactRecord(
        artifactId = "evidence",
        type = "TEST",
        relativePath = "raw/evidence.bin",
        mediaType = "application/octet-stream",
        format = "BYTES",
        byteLength = length,
        sha256 = hash,
        state = ArtifactState.FINALIZED,
        immutable = true,
        createdBy = "test",
    )
}
