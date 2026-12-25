package org.framechanics.app.gate4.storage

import org.framechanics.app.gate4.contract.EventContactGraphProduct
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class Gate4DerivedRun(val runDirectory: File)

class Gate4DerivedStore(
    private val derivedRoot: File,
    private val runIdGenerator: () -> String = { "run_${UUID.randomUUID()}" },
) {
    fun createRun(gate1SessionDirectory: File, gate2RunDirectory: File, gate3RunDirectory: File, sessionId: String): Gate4DerivedRun {
        val run = File(File(File(derivedRoot, "gate4"), sessionId), runIdGenerator())
        val path = run.canonicalFile.toPath()
        listOf(gate1SessionDirectory, gate2RunDirectory, gate3RunDirectory).forEach { source ->
            require(!path.startsWith(source.canonicalFile.toPath())) { "Gate 4 output must be outside source evidence" }
        }
        require(!run.exists()) { "Gate 4 derived run already exists" }
        require(run.mkdirs()) { "Cannot create Gate 4 derived run" }
        return Gate4DerivedRun(run)
    }

    fun writeProduct(run: Gate4DerivedRun, product: EventContactGraphProduct): File {
        val target = File(run.runDirectory, "event_contact_graph.json")
        require(!target.exists()) { "Gate 4 product already exists" }
        val temporary = File(run.runDirectory, "event_contact_graph.json.tmp")
        FileOutputStream(temporary, false).use { output ->
            output.write(Gate4ProductJsonCodec.encode(product).toByteArray(StandardCharsets.UTF_8))
            output.fd.sync()
        }
        try { Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE) }
        catch (_: AtomicMoveNotSupportedException) { Files.move(temporary.toPath(), target.toPath()) }
        return target
    }
}
