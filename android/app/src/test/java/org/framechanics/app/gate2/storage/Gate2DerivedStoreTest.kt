package org.framechanics.app.gate2.storage

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Gate2DerivedStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `derived run is separate append-only and provenance hashed`() {
        val source = temporary.newFolder("session_source")
        source.resolve("raw.bin").writeBytes(byteArrayOf(1, 2, 3))
        val derived = temporary.newFolder("derived")
        val store = Gate2DerivedStore(derived, runIdGenerator = { "run_test" })

        val run = store.createRun(source, "session_source")
        val writer = store.openJsonLines(run, "samples.jsonl", "derived_samples", listOf("raw"))
        writer.write(JSONObject().put("sample", 1))
        val artifact = writer.finish()

        assertFalse(run.runDirectory.canonicalPath.startsWith(source.canonicalPath))
        assertEquals(1, artifact.recordCount)
        assertEquals(64, artifact.sha256.length)
        assertEquals(byteArrayOf(1, 2, 3).toList(), source.resolve("raw.bin").readBytes().toList())
        assertThrows(IllegalArgumentException::class.java) {
            store.openJsonLines(run, "../escape.jsonl", "escape", emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            Gate2DerivedStore(source.resolve("derived"), runIdGenerator = { "run_bad" })
                .createRun(source, "session_source")
        }
        assertTrue(run.runDirectory.resolve("samples.jsonl").isFile)
    }
}
