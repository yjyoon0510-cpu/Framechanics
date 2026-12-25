package org.framechanics.app.storage

import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

fun interface ManifestWriter {
    @Throws(IOException::class)
    fun write(target: File, bytes: ByteArray)
}

object AtomicManifestWriter : ManifestWriter {
    override fun write(target: File, bytes: ByteArray) {
        target.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) {
                throw IOException("Cannot create manifest directory: $parent")
            }
        }
        val temporary = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(temporary, false).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
        try {
            Files.move(
                temporary.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                temporary.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}

data class SessionFiles(
    val sessionDirectory: File,
    val rawDirectory: File,
    val metadataDirectory: File,
    val manifestFile: File,
)

class SessionStore(
    private val sessionsRoot: File,
    private val manifestWriter: ManifestWriter = AtomicManifestWriter,
    private val idGenerator: () -> String = { "session_${UUID.randomUUID()}" },
    private val wallTimeMillis: () -> Long = System::currentTimeMillis,
) {
    fun create(
        deviceProvenance: DeviceProvenance,
        storageLocation: String,
    ): Pair<SessionFiles, SessionManifest> {
        if (!sessionsRoot.exists() && !sessionsRoot.mkdirs()) {
            throw IOException("Cannot create sessions root: $sessionsRoot")
        }
        repeat(MAX_ID_ATTEMPTS) {
            val sessionId = idGenerator()
            require(sessionId.matches(Regex("session_[A-Za-z0-9_-]+")) && isSafeSessionId(sessionId)) {
                "Session ID must be one safe, generated path component"
            }
            val sessionDirectory = File(sessionsRoot, sessionId)
            if (!sessionDirectory.mkdir()) return@repeat
            val raw = File(sessionDirectory, RAW_DIRECTORY)
            val metadata = File(sessionDirectory, METADATA_DIRECTORY)
            if (!raw.mkdir() || !metadata.mkdir()) {
                throw IOException("Cannot create session subdirectories: $sessionDirectory")
            }
            val files = SessionFiles(
                sessionDirectory = sessionDirectory,
                rawDirectory = raw,
                metadataDirectory = metadata,
                manifestFile = File(sessionDirectory, MANIFEST_FILE),
            )
            val manifest = SessionManifest(
                sessionId = sessionId,
                lifecycleState = SessionLifecycleState.CREATING,
                createdWallTimeEpochMillis = wallTimeMillis(),
                sessionTimeOrigin = "No unified session time. Preserve native clock domains.",
                storageLocation = storageLocation,
                deviceProvenance = deviceProvenance,
            )
            writeManifest(files, manifest, allowFinalizedWrite = false)
            return files to manifest
        }
        throw IOException("Unable to allocate a unique session directory")
    }

    fun readManifest(files: SessionFiles): SessionManifest =
        ManifestJsonCodec.decode(files.manifestFile.readText(StandardCharsets.UTF_8))

    fun writeManifest(
        files: SessionFiles,
        manifest: SessionManifest,
        allowFinalizedWrite: Boolean = false,
    ) {
        require(manifest.sessionId == files.sessionDirectory.name) {
            "Manifest session ID does not match session directory"
        }
        if (files.manifestFile.exists()) {
            val current = readManifest(files)
            if (current.lifecycleState == SessionLifecycleState.FINALIZED && !allowFinalizedWrite) {
                throw IllegalStateException("Finalized session is immutable: ${current.sessionId}")
            }
        }
        manifestWriter.write(
            files.manifestFile,
            ManifestJsonCodec.encode(manifest).toByteArray(StandardCharsets.UTF_8),
        )
    }

    fun transition(
        files: SessionFiles,
        manifest: SessionManifest,
        next: SessionLifecycleState,
    ): SessionManifest {
        SessionLifecycle.requireTransition(manifest.lifecycleState, next)
        val updated = manifest.copy(
            lifecycleState = next,
            finalizedWallTimeEpochMillis = if (next == SessionLifecycleState.FINALIZED) {
                wallTimeMillis()
            } else {
                manifest.finalizedWallTimeEpochMillis
            },
        )
        writeManifest(files, updated)
        if (next == SessionLifecycleState.FINALIZED) {
            files.manifestFile.setReadOnly()
        }
        return updated
    }

    fun createArtifactFile(
        files: SessionFiles,
        relativePath: String,
    ): File {
        val target = IntegrityVerifier.resolveRelative(files.sessionDirectory, relativePath)
            ?: throw IllegalArgumentException("Artifact path must be relative and remain in session: $relativePath")
        if (target.exists()) {
            throw IllegalStateException("Artifact cannot overwrite an existing file: $relativePath")
        }
        val parent = target.parentFile
        if (parent == null || (!parent.exists() && !parent.mkdirs()) || !target.createNewFile()) {
            throw IOException("Cannot create artifact: $relativePath")
        }
        return target
    }

    fun finalizeArtifact(files: SessionFiles, artifact: ArtifactRecord): ArtifactRecord {
        require(artifact.state == ArtifactState.OPEN) { "Only open artifacts can be finalized" }
        val file = IntegrityVerifier.resolveRelative(files.sessionDirectory, artifact.relativePath)
            ?: throw IllegalArgumentException("Invalid artifact path: ${artifact.relativePath}")
        if (!file.isFile || file.length() <= 0L) {
            return artifact.copy(
                state = if (file.exists()) ArtifactState.INCOMPLETE else ArtifactState.MISSING,
                byteLength = if (file.exists()) file.length() else null,
                sha256 = if (file.isFile) IntegrityVerifier.sha256(file) else null,
                immutable = true,
                readOnlyApplied = if (file.exists()) file.setReadOnly() else null,
                error = "Artifact missing or empty at finalization",
            )
        }
        val length = file.length()
        val digest = IntegrityVerifier.sha256(file)
        val readOnlyApplied = file.setReadOnly()
        return artifact.copy(
            byteLength = length,
            sha256 = digest,
            state = ArtifactState.FINALIZED,
            immutable = true,
            readOnlyApplied = readOnlyApplied,
        )
    }

    fun markArtifactIncomplete(
        files: SessionFiles,
        artifact: ArtifactRecord,
        reason: String,
    ): ArtifactRecord {
        val file = IntegrityVerifier.resolveRelative(files.sessionDirectory, artifact.relativePath)
        val exists = file?.isFile == true
        return artifact.copy(
            byteLength = if (exists) file?.length() else null,
            sha256 = if (exists) file?.let(IntegrityVerifier::sha256) else null,
            state = if (exists) ArtifactState.INCOMPLETE else ArtifactState.MISSING,
            immutable = true,
            readOnlyApplied = if (exists) file?.setReadOnly() else null,
            error = reason,
        )
    }

    fun verify(manifest: SessionManifest, files: SessionFiles): List<IntegrityCheckResult> =
        manifest.artifacts.map { IntegrityVerifier.verify(files.sessionDirectory, it) }

    fun recoverInterruptedSessions(): List<SessionManifest> {
        if (!sessionsRoot.isDirectory) return emptyList()
        return sessionsRoot.listFiles()
            .orEmpty()
            .filter(File::isDirectory)
            .mapNotNull { directory ->
                val manifestFile = File(directory, MANIFEST_FILE)
                if (!manifestFile.isFile) return@mapNotNull null
                val files = SessionFiles(
                    sessionDirectory = directory,
                    rawDirectory = File(directory, RAW_DIRECTORY),
                    metadataDirectory = File(directory, METADATA_DIRECTORY),
                    manifestFile = manifestFile,
                )
                val manifest = runCatching { readManifest(files) }.getOrNull() ?: return@mapNotNull null
                if (SessionLifecycle.isTerminal(manifest.lifecycleState)) return@mapNotNull null
                val recoveredArtifacts = manifest.artifacts.map { artifact ->
                    if (artifact.state == ArtifactState.OPEN) {
                        markArtifactIncomplete(files, artifact, "Process ended before artifact finalization")
                    } else {
                        artifact
                    }
                }
                val recovered = manifest.copy(
                    lifecycleState = SessionLifecycleState.INTERRUPTED,
                    artifacts = recoveredArtifacts,
                    interruptions = manifest.interruptions +
                        "RECOVERED_ON_NEXT_LAUNCH_FROM_${manifest.lifecycleState.name}",
                )
                runCatching { writeManifest(files, recovered) }
                recovered
            }
    }

    companion object {
        fun isSafeSessionId(id: String): Boolean = id.isNotBlank() && id != "." && id != ".." &&
            !id.first().isWhitespace() && !id.last().isWhitespace() && id == id.trimEnd(' ', '.') &&
            id.none { Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt() || it in "/\\:<>\"|?*" } &&
            !id.substringBefore('.').matches(Regex("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]", RegexOption.IGNORE_CASE))

        fun hasSafeManifestBinding(manifest: SessionManifest, files: SessionFiles): Boolean {
            if (!isSafeSessionId(manifest.sessionId) || manifest.sessionId != files.sessionDirectory.name) return false
            val artifacts = manifest.artifacts
            if (artifacts.any { it.artifactId.isBlank() } || artifacts.map { it.artifactId }.toSet().size != artifacts.size) return false
            val paths = artifacts.map { artifact ->
                IntegrityVerifier.resolveRelative(files.sessionDirectory, artifact.relativePath)?.canonicalPath ?: return false
            }
            return paths.toSet().size == paths.size
        }

        const val MANIFEST_FILE = "manifest.json"
        const val RAW_DIRECTORY = "raw"
        const val METADATA_DIRECTORY = "metadata"
        private const val MAX_ID_ATTEMPTS = 32
    }
}
