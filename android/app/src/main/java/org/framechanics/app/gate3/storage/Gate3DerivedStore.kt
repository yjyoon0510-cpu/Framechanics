package org.framechanics.app.gate3.storage

import org.framechanics.app.gate3.contract.AnonymousBodyObservationProduct
import org.framechanics.app.gate3.contract.Gate3DerivedArtifactRef
import org.framechanics.app.gate3.contract.Gate3ProductJsonCodec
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

data class Gate3DerivedRun(
    val runDirectory: File,
    val runRelativePath: String,
)

class Gate3DerivedStore(
    private val derivedRoot: File,
    private val runIdGenerator: () -> String = { "run_${UUID.randomUUID()}" },
) {
    fun createRun(gate1SessionDirectory: File, gate2RunDirectory: File, sessionId: String): Gate3DerivedRun {
        val gateRoot = File(derivedRoot, "gate3")
        val sessionRoot = File(gateRoot, sessionId)
        val runDirectory = File(sessionRoot, runIdGenerator())
        val runPath = runDirectory.canonicalFile.toPath()
        require(!runPath.startsWith(gate1SessionDirectory.canonicalFile.toPath())) {
            "Gate 3 output must not be inside the Gate 1 session"
        }
        require(!runPath.startsWith(gate2RunDirectory.canonicalFile.toPath())) {
            "Gate 3 output must not be inside the Gate 2 run"
        }
        require(!runDirectory.exists()) { "Gate 3 derived run already exists: $runDirectory" }
        require(runDirectory.mkdirs()) { "Cannot create Gate 3 derived run: $runDirectory" }
        return Gate3DerivedRun(runDirectory, "gate3/$sessionId/${runDirectory.name}")
    }

    fun openJsonLines(
        run: Gate3DerivedRun,
        relativePath: String,
        artifactId: String,
        sourceArtifactIds: List<String>,
    ): Gate3JsonLinesWriter {
        val target = resolve(run.runDirectory, relativePath)
        require(!target.exists()) { "Gate 3 artifact cannot overwrite: $relativePath" }
        requireNotNull(target.parentFile).let { parent ->
            require(parent.exists() || parent.mkdirs()) { "Cannot create Gate 3 derived directory: $parent" }
        }
        return Gate3JsonLinesWriter(run.runDirectory, target, artifactId, sourceArtifactIds)
    }

    fun writeProduct(run: Gate3DerivedRun, product: AnonymousBodyObservationProduct): File {
        val target = File(run.runDirectory, "anonymous_body_observations.json")
        require(!target.exists()) { "Gate 3 product already exists in this run" }
        val temporary = File(run.runDirectory, "anonymous_body_observations.json.tmp")
        FileOutputStream(temporary, false).use { output ->
            output.write(Gate3ProductJsonCodec.encode(product).toByteArray(StandardCharsets.UTF_8))
            output.fd.sync()
        }
        try {
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary.toPath(), target.toPath())
        }
        return target
    }

    private fun resolve(root: File, relativePath: String): File {
        require(!File(relativePath).isAbsolute) { "Gate 3 derived path must be relative" }
        val target = File(root, relativePath)
        require(target.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())) {
            "Gate 3 derived path escapes run directory: $relativePath"
        }
        return target
    }
}

class Gate3JsonLinesWriter internal constructor(
    private val runDirectory: File,
    private val file: File,
    private val artifactId: String,
    private val sourceArtifactIds: List<String>,
) : Closeable {
    private val output = BufferedWriter(OutputStreamWriter(FileOutputStream(file, false), StandardCharsets.UTF_8))
    private var recordCount = 0L
    private var closed = false

    fun write(value: JSONObject) {
        check(!closed) { "Gate 3 JSON Lines writer is closed" }
        output.write(value.toString())
        output.newLine()
        recordCount += 1
    }

    fun finish(): Gate3DerivedArtifactRef {
        close()
        return Gate3DerivedArtifactRef(
            artifactId = artifactId,
            relativePath = runDirectory.canonicalFile.toPath().relativize(file.canonicalFile.toPath())
                .toString().replace(File.separatorChar, '/'),
            mediaType = "application/x-ndjson",
            recordCount = recordCount,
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
