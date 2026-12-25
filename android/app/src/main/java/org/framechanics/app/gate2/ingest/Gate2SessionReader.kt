package org.framechanics.app.gate2.ingest

import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.gate2.contract.Gate2IntegrityStatus
import org.framechanics.app.gate2.contract.IntegrityArtifactEvidence
import org.framechanics.app.gate2.contract.IntegrityEvidence
import org.framechanics.app.storage.IntegrityCheckStatus
import org.framechanics.app.storage.IntegrityVerifier
import java.io.File
import java.nio.charset.StandardCharsets

enum class SessionAdmissionFailureCode {
    SESSION_DIRECTORY_MISSING,
    MANIFEST_MISSING,
    MANIFEST_INVALID,
    UNSUPPORTED_MANIFEST_VERSION,
    SESSION_ID_MISMATCH,
    SESSION_NOT_FINALIZED,
    DUPLICATE_ARTIFACT_ID,
    DUPLICATE_ARTIFACT_PATH,
    REQUIRED_VIDEO_ARTIFACT_MISSING,
    REQUIRED_CAMERA_METADATA_ARTIFACT_MISSING,
    ARTIFACT_INTEGRITY_FAILED,
}

data class SessionAdmissionFailure(
    val code: SessionAdmissionFailureCode,
    val message: String,
    val integrity: IntegrityEvidence? = null,
)

data class AdmittedGate1Session(
    val sessionDirectory: File,
    val manifestFile: File,
    val manifest: SessionManifest,
    val manifestSha256: String,
    val integrity: IntegrityEvidence,
) {
    fun artifactFile(artifactId: String): File {
        val artifact = requireNotNull(manifest.artifacts.singleOrNull { it.artifactId == artifactId }) {
            "Unknown artifact ID: $artifactId"
        }
        return requireNotNull(IntegrityVerifier.resolveRelative(sessionDirectory, artifact.relativePath)) {
            "Admitted artifact path became invalid: ${artifact.relativePath}"
        }
    }
}

sealed class Gate2SessionAdmission {
    data class Accepted(val session: AdmittedGate1Session) : Gate2SessionAdmission()
    data class Rejected(val failure: SessionAdmissionFailure) : Gate2SessionAdmission()
}

object Gate2SessionReader {
    fun admit(sessionDirectory: File): Gate2SessionAdmission {
        if (!sessionDirectory.isDirectory) {
            return rejected(
                SessionAdmissionFailureCode.SESSION_DIRECTORY_MISSING,
                "Session directory does not exist or is not a directory",
            )
        }
        val manifestFile = File(sessionDirectory, "manifest.json")
        if (!manifestFile.isFile) {
            return rejected(SessionAdmissionFailureCode.MANIFEST_MISSING, "manifest.json is missing")
        }
        val manifest = try {
            ManifestJsonCodec.decode(manifestFile.readText(StandardCharsets.UTF_8))
        } catch (error: org.framechanics.app.contract.UnsupportedSchemaVersionException) {
            return rejected(
                SessionAdmissionFailureCode.UNSUPPORTED_MANIFEST_VERSION,
                error.message ?: "Unsupported manifest version",
            )
        } catch (error: Throwable) {
            return rejected(
                SessionAdmissionFailureCode.MANIFEST_INVALID,
                "Manifest cannot be decoded: ${error.message ?: error.javaClass.simpleName}",
            )
        }
        if (manifest.sessionId != sessionDirectory.name) {
            return rejected(
                SessionAdmissionFailureCode.SESSION_ID_MISMATCH,
                "Manifest session_id does not match the directory name",
            )
        }
        if (manifest.lifecycleState != SessionLifecycleState.FINALIZED) {
            return rejected(
                SessionAdmissionFailureCode.SESSION_NOT_FINALIZED,
                "Only FINALIZED sessions are accepted; found ${manifest.lifecycleState}",
            )
        }
        if (manifest.artifacts.map { it.artifactId }.toSet().size != manifest.artifacts.size) {
            return rejected(
                SessionAdmissionFailureCode.DUPLICATE_ARTIFACT_ID,
                "Manifest contains duplicate artifact IDs",
            )
        }
        val normalizedPaths = manifest.artifacts.map { artifact ->
            IntegrityVerifier.resolveRelative(sessionDirectory, artifact.relativePath)
                ?.canonicalPath
                ?: "INVALID:${artifact.relativePath}"
        }
        if (normalizedPaths.toSet().size != normalizedPaths.size) {
            return rejected(
                SessionAdmissionFailureCode.DUPLICATE_ARTIFACT_PATH,
                "Manifest contains duplicate normalized artifact paths",
            )
        }

        val integrityRows = manifest.artifacts.map { artifact ->
            val result = IntegrityVerifier.verify(sessionDirectory, artifact)
            IntegrityArtifactEvidence(
                artifactId = artifact.artifactId,
                relativePath = artifact.relativePath,
                expectedByteLength = artifact.byteLength,
                actualByteLength = result.actualByteLength,
                expectedSha256 = artifact.sha256,
                actualSha256 = result.actualSha256,
                status = result.status.name,
            )
        }
        val allVerified = integrityRows.all { it.status == IntegrityCheckStatus.VERIFIED.name }
        val integrity = IntegrityEvidence(
            status = if (allVerified) Gate2IntegrityStatus.VERIFIED else Gate2IntegrityStatus.REJECTED,
            checkedBeforeIndexing = true,
            artifacts = integrityRows,
        )
        if (!allVerified) {
            return rejected(
                SessionAdmissionFailureCode.ARTIFACT_INTEGRITY_FAILED,
                "At least one declared artifact failed path, state, size, or SHA-256 verification",
                integrity,
            )
        }

        val videoArtifact = manifest.video.artifactId?.let { id ->
            manifest.artifacts.singleOrNull { it.artifactId == id && it.type == "ENCODED_VIDEO" }
        }
        if (videoArtifact == null) {
            return rejected(
                SessionAdmissionFailureCode.REQUIRED_VIDEO_ARTIFACT_MISSING,
                "Finalized session has no referenced ENCODED_VIDEO artifact",
                integrity,
            )
        }
        val cameraArtifact = manifest.video.metadataArtifactId?.let { id ->
            manifest.artifacts.singleOrNull {
                it.artifactId == id && it.type == "CAMERA_CAPTURE_METADATA"
            }
        }
        if (cameraArtifact == null) {
            return rejected(
                SessionAdmissionFailureCode.REQUIRED_CAMERA_METADATA_ARTIFACT_MISSING,
                "Finalized session has no referenced CAMERA_CAPTURE_METADATA artifact",
                integrity,
            )
        }
        return Gate2SessionAdmission.Accepted(
            AdmittedGate1Session(
                sessionDirectory = sessionDirectory,
                manifestFile = manifestFile,
                manifest = manifest,
                manifestSha256 = IntegrityVerifier.sha256(manifestFile),
                integrity = integrity,
            ),
        )
    }

    private fun rejected(
        code: SessionAdmissionFailureCode,
        message: String,
        integrity: IntegrityEvidence? = null,
    ) = Gate2SessionAdmission.Rejected(SessionAdmissionFailure(code, message, integrity))
}
