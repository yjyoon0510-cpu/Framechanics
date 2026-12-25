package org.framechanics.app.capture

import org.json.JSONObject
import java.io.BufferedWriter
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

class JsonLinesWriter(file: File) : Closeable {
    private val output = FileOutputStream(file, false)
    private val writer = BufferedWriter(OutputStreamWriter(output, StandardCharsets.UTF_8))
    private var closed = false

    @Synchronized
    fun write(value: JSONObject) {
        check(!closed) { "JSON Lines writer is closed" }
        writer.write(value.toString())
        writer.newLine()
    }

    @Synchronized
    fun flushAndSync() {
        if (closed) return
        writer.flush()
        output.fd.sync()
    }

    @Synchronized
    override fun close() {
        if (closed) return
        writer.flush()
        output.fd.sync()
        writer.close()
        closed = true
    }
}
