package org.framechanics.app.gate2.storage

import org.framechanics.app.gate2.contract.DerivedArtifactRef
import org.framechanics.app.gate2.contract.ObservationIndex
import org.framechanics.app.gate2.contract.ObservationIndexJsonCodec
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class Gate2DerivedRun(
    val runDirectory: File,
    val runRelativePath: String,
)

class Gate2DerivedStore(
    private val derivedRoot: File,
    private val runIdGenerator: () -> String = { "run_${UUID.randomUUID()}" },
) {
    fun createRun(sourceSessionDirectory: File, sessionId: String): Gate2DerivedRun {
        val gateRoot = File(derivedRoot, "gate2")
        val sessionRoot = File(gateRoot, sessionId)
        val runDirectory = File(sessionRoot, runIdGenerator())
        val sourcePath = sourceSessionDirectory.canonicalFile.toPath()
        val runPath = runDirectory.canonicalFile.toPath()
        require(!runPath.startsWith(sourcePath)) {
            "Gate 2 derived output must not be inside the raw session directory"
        }
        require(!runDirectory.exists()) { "Derived run already exists: $runDirectory" }
        require(runDirectory.mkdirs()) { "Cannot create Gate 2 derived run: $runDirectory" }
        return Gate2DerivedRun(
            runDirectory = runDirectory,
            runRelativePath = "gate2/$sessionId/${runDirectory.name}",
        )
    }

    fun openJsonLines(
        run: Gate2DerivedRun,
        relativePath: String,
        artifactId: String,
        sourceArtifactIds: List<String>,
    ): DerivedJsonLinesWriter {
        val target = resolveDerived(run.runDirectory, relativePath)
        require(!target.exists()) { "Derived artifact cannot overwrite an existing file: $relativePath" }
        requireNotNull(target.parentFile).let { parent ->
            require(parent.exists() || parent.mkdirs()) { "Cannot create derived directory: $parent" }
        }
        return DerivedJsonLinesWriter(
            runDirectory = run.runDirectory,
            file = target,
            artifactId = artifactId,
            sourceArtifactIds = sourceArtifactIds,
        )
    }

    fun writeObservationIndex(run: Gate2DerivedRun, index: ObservationIndex): File {
        val target = File(run.runDirectory, "observation_index.json")
        require(!target.exists()) { "Observation index already exists in this derived run" }
        val temporary = File(run.runDirectory, "observation_index.json.tmp")
        FileOutputStream(temporary, false).use { output ->
            output.write(ObservationIndexJsonCodec.encode(index).toByteArray(StandardCharsets.UTF_8))
            output.fd.sync()
        }
        try {
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary.toPath(), target.toPath())
        }
        return target
    }

    private fun resolveDerived(root: File, relativePath: String): File {
        require(!File(relativePath).isAbsolute) { "Derived path must be relative" }
        val target = File(root, relativePath)
        require(target.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())) {
            "Derived path escapes run directory: $relativePath"
        }
        return target
    }
}

class DerivedJsonLinesWriter internal constructor(
    private val runDirectory: File,
    private val file: File,
    private val artifactId: String,
    private val sourceArtifactIds: List<String>,
) : Closeable {
    private val output = BufferedWriter(
        OutputStreamWriter(FileOutputStream(file, false), StandardCharsets.UTF_8),
    )
    private var count = 0L
    private var closed = false

    fun write(value: JSONObject) {
        check(!closed) { "Derived JSON Lines writer is closed" }
        output.write(value.toString())
        output.newLine()
        count += 1
    }

    fun finish(): DerivedArtifactRef {
        close()
        return DerivedArtifactRef(
            artifactId = artifactId,
            relativePath = runDirectory.canonicalFile.toPath()
                .relativize(file.canonicalFile.toPath())
                .toString()
                .replace(File.separatorChar, '/'),
            mediaType = "application/x-ndjson",
            recordCount = count,
            byteLength = file.length(),
            sha256 = IntegrityVerifier.sha256(file),
            sourceArtifactIds = sourceArtifactIds,
        )
    }

    override fun close() {
        if (closed) return
        output.flush()
        output.close()
        closed = true
    }
}
