package org.framechanics.app.gate2.ingest

import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Gate2SessionReaderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `valid finalized session is admitted only after every artifact verifies`() {
        val session = createSession()

        val result = Gate2SessionReader.admit(session)

        assertTrue(result is Gate2SessionAdmission.Accepted)
        val accepted = (result as Gate2SessionAdmission.Accepted).session
        assertEquals(2, accepted.integrity.artifacts.size)
        assertTrue(accepted.integrity.artifacts.all { it.status == "VERIFIED" })
        assertEquals(64, accepted.manifestSha256.length)
    }

    @Test
    fun `non-finalized unsupported missing-core traversal and hash mismatch are rejected`() {
        val nonFinal = createSession("session_nonfinal", SessionLifecycleState.INTERRUPTED)
        assertFailure(nonFinal, SessionAdmissionFailureCode.SESSION_NOT_FINALIZED)

        val unsupported = createSession("session_unsupported")
        val unsupportedManifest = JSONObject(unsupported.resolve("manifest.json").readText())
            .put("schema_version", "2.0.0")
        unsupported.resolve("manifest.json").writeText(unsupportedManifest.toString())
        assertFailure(unsupported, SessionAdmissionFailureCode.UNSUPPORTED_MANIFEST_VERSION)

        val missingCore = createSession("session_missing_core")
        val decoded = ManifestJsonCodec.decode(missingCore.resolve("manifest.json").readText())
        missingCore.resolve("manifest.json").writeText(
            ManifestJsonCodec.encode(decoded.copy(video = decoded.video.copy(artifactId = null))),
        )
        assertFailure(missingCore, SessionAdmissionFailureCode.REQUIRED_VIDEO_ARTIFACT_MISSING)

        val hashMismatch = createSession("session_hash_mismatch")
        hashMismatch.resolve("raw/video.mp4").appendBytes(byteArrayOf(9))
        assertFailure(hashMismatch, SessionAdmissionFailureCode.ARTIFACT_INTEGRITY_FAILED)

        val traversal = createSession("session_traversal")
        val manifest = ManifestJsonCodec.decode(traversal.resolve("manifest.json").readText())
        val outside = traversal.parentFile.resolve("outside.bin").also { it.writeBytes(byteArrayOf(1)) }
        val escaping = manifest.artifacts.first().copy(
            relativePath = "../outside.bin",
            byteLength = outside.length(),
            sha256 = IntegrityVerifier.sha256(outside),
        )
        traversal.resolve("manifest.json").writeText(
            ManifestJsonCodec.encode(manifest.copy(artifacts = listOf(escaping) + manifest.artifacts.drop(1))),
        )
        assertFailure(traversal, SessionAdmissionFailureCode.ARTIFACT_INTEGRITY_FAILED)
    }

    private fun assertFailure(directory: File, expected: SessionAdmissionFailureCode) {
        val result = Gate2SessionReader.admit(directory)
        assertTrue(result is Gate2SessionAdmission.Rejected)
        assertEquals(expected, (result as Gate2SessionAdmission.Rejected).failure.code)
    }

    private fun createSession(
        id: String = "session_valid",
        lifecycle: SessionLifecycleState = SessionLifecycleState.FINALIZED,
    ): File {
        val directory = temporary.newFolder(id)
        val video = directory.resolve("raw/video.mp4").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeBytes(byteArrayOf(1, 2, 3))
        }
        val camera = directory.resolve("metadata/camera.jsonl").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeText("{}\n")
        }
        val artifacts = listOf(
            artifact("video", "ENCODED_VIDEO", "raw/video.mp4", video),
            artifact("camera", "CAMERA_CAPTURE_METADATA", "metadata/camera.jsonl", camera),
        )
        val manifest = SessionManifest(
            sessionId = id,
            lifecycleState = lifecycle,
            createdWallTimeEpochMillis = 1,
            sessionTimeOrigin = "native clocks",
            storageLocation = "test",
            deviceProvenance = DeviceProvenance("test", 1, "test", "maker", "model", "d", "p", "10", 29),
            artifacts = artifacts,
            video = VideoStreamRecord(
                availability = StreamAvailability.CAPTURED,
                artifactId = "video",
                metadataArtifactId = "camera",
                containerTimestampClockDomainId = "video_clock",
                cameraTimestampClockDomainId = "camera_clock",
            ),
        )
        directory.resolve("manifest.json").writeText(ManifestJsonCodec.encode(manifest))
        return directory
    }

    private fun artifact(id: String, type: String, path: String, file: File) = ArtifactRecord(
        artifactId = id,
        type = type,
        relativePath = path,
        mediaType = "application/octet-stream",
        format = "test",
        byteLength = file.length(),
        sha256 = IntegrityVerifier.sha256(file),
        state = ArtifactState.FINALIZED,
        immutable = true,
        createdBy = "test",
    )
}
