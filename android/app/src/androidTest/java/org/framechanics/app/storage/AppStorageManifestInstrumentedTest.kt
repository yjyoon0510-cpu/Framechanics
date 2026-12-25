package org.framechanics.app.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.SessionLifecycleState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AppStorageManifestInstrumentedTest {
    @Test
    fun appPrivateSessionRoundTripsAndDetectsArtifactMutation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = context.filesDir.resolve("instrumented-${UUID.randomUUID()}")
        val store = SessionStore(root, idGenerator = { "session_instrumented" })
        val (files, created) = store.create(device(), "INTERNAL_APP_SPECIFIC")
        val evidence = store.createArtifactFile(files, "raw/evidence.bin")
        evidence.writeBytes(byteArrayOf(1, 2, 3))
        val open = ArtifactRecord(
            artifactId = "evidence",
            type = "TEST",
            relativePath = "raw/evidence.bin",
            mediaType = "application/octet-stream",
            format = "BYTES",
            createdBy = "instrumented-test",
        )
        val finalizedArtifact = store.finalizeArtifact(files, open)
        val recording = store.transition(
            files,
            created.copy(artifacts = listOf(finalizedArtifact)),
            SessionLifecycleState.RECORDING,
        )
        val finalizing = store.transition(files, recording, SessionLifecycleState.FINALIZING)

        assertEquals(IntegrityCheckStatus.VERIFIED, store.verify(finalizing, files).single().status)
        val finalized = store.transition(files, finalizing, SessionLifecycleState.FINALIZED)
        assertEquals(SessionLifecycleState.FINALIZED, store.readManifest(files).lifecycleState)
        assertThrows(IllegalStateException::class.java) {
            store.writeManifest(files, finalized.copy(warnings = listOf("forbidden")))
        }

        evidence.setWritable(true)
        evidence.writeBytes(byteArrayOf(9, 2, 3))
        assertEquals(IntegrityCheckStatus.HASH_MISMATCH, store.verify(finalized, files).single().status)
        assertTrue(files.manifestFile.isFile)
        files.manifestFile.setWritable(true)
        root.deleteRecursively()
    }

    private fun device() = DeviceProvenance(
        "test", 1, "androidTest", "test", "test", "test", "test", "test", 29,
    )
}
