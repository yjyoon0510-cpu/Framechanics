package org.framechanics.app.storage

import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.SessionLifecycleState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

class SessionStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `sessions are unique and raw artifacts cannot be overwritten`() {
        val root = temporary.newFolder("sessions")
        val ids = ArrayDeque(listOf("session_one", "session_two"))
        val store = SessionStore(root, idGenerator = { ids.removeFirst() })
        val first = store.create(device(), "test").first
        val second = store.create(device(), "test").first

        assertNotEquals(first.sessionDirectory, second.sessionDirectory)
        store.createArtifactFile(first, "raw/video.mp4")
        assertThrows(IllegalStateException::class.java) {
            store.createArtifactFile(first, "raw/video.mp4")
        }
        assertThrows(IllegalArgumentException::class.java) {
            store.createArtifactFile(first, "../escape.bin")
        }
    }

    @Test
    fun `session IDs cannot redirect raw storage outside the sessions root`() {
        val root = temporary.newFolder("session-id-boundary")
        for (unsafe in listOf("../escaped", "nested/session", ".", "..", "CON", "session_é")) {
            val store = SessionStore(root, idGenerator = { unsafe })
            assertThrows(IllegalArgumentException::class.java) {
                store.create(device(), "test")
            }
        }
        assertFalse(java.io.File(root.parentFile, "escaped").exists())
        assertFalse(java.io.File(root, "nested").exists())
        assertTrue(SessionStore.isSafeSessionId("sessión_α"))
        assertFalse(SessionStore.isSafeSessionId("../escaped"))
        assertFalse(SessionStore.isSafeSessionId("session_\u202Etxt"))
    }

    @Test
    fun `interrupted open evidence is preserved with hash and terminal state`() {
        val root = temporary.newFolder("interrupted")
        val store = SessionStore(root, idGenerator = { "session_interrupted" })
        val (files, created) = store.create(device(), "test")
        val evidence = store.createArtifactFile(files, "raw/evidence.bin")
        evidence.writeBytes(byteArrayOf(7, 8, 9))
        store.writeManifest(
            files,
            created.copy(artifacts = listOf(openArtifact())),
        )

        val recovered = store.recoverInterruptedSessions().single()

        assertEquals(SessionLifecycleState.INTERRUPTED, recovered.lifecycleState)
        assertEquals(ArtifactState.INCOMPLETE, recovered.artifacts.single().state)
        assertEquals(3L, recovered.artifacts.single().byteLength)
        assertEquals(64, recovered.artifacts.single().sha256?.length)
        assertTrue(evidence.exists())
    }

    @Test
    fun `failed manifest replacement leaves the prior readable manifest`() {
        val root = temporary.newFolder("write-failure")
        val calls = AtomicInteger(0)
        val writer = ManifestWriter { target, bytes ->
            if (calls.incrementAndGet() == 2) throw IOException("injected write failure")
            AtomicManifestWriter.write(target, bytes)
        }
        val store = SessionStore(
            root,
            manifestWriter = writer,
            idGenerator = { "session_write_failure" },
        )
        val (files, created) = store.create(device(), "test")

        assertThrows(IOException::class.java) {
            store.writeManifest(files, created.copy(warnings = listOf("must not appear")))
        }

        assertEquals(emptyList<String>(), store.readManifest(files).warnings)
        assertTrue(files.manifestFile.readText(StandardCharsets.UTF_8).startsWith("{"))
    }

    @Test
    fun `finalized manifest is immutable to application writes`() {
        val root = temporary.newFolder("final")
        val store = SessionStore(root, idGenerator = { "session_final" })
        val (files, created) = store.create(device(), "test")
        val recording = store.transition(files, created, SessionLifecycleState.RECORDING)
        val finalizing = store.transition(files, recording, SessionLifecycleState.FINALIZING)
        val finalized = store.transition(files, finalizing, SessionLifecycleState.FINALIZED)

        assertTrue(SessionLifecycle.isFinalized(finalized.lifecycleState))
        assertThrows(IllegalStateException::class.java) {
            store.writeManifest(files, finalized.copy(warnings = listOf("mutation")))
        }
        assertFalse(store.readManifest(files).warnings.contains("mutation"))
        files.manifestFile.setWritable(true)
    }

    private fun openArtifact() = ArtifactRecord(
        artifactId = "evidence",
        type = "TEST",
        relativePath = "raw/evidence.bin",
        mediaType = "application/octet-stream",
        format = "BYTES",
        createdBy = "test",
    )

    private fun device() = DeviceProvenance(
        appVersionName = "test",
        appVersionCode = 1,
        buildType = "test",
        manufacturer = "test",
        model = "test",
        device = "test",
        product = "test",
        osRelease = "test",
        sdkInt = 29,
    )
}
