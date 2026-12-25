package org.framechanics.app.gate2.media

import org.framechanics.app.gate2.contract.MissingEvidenceReason
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.json.JSONObject

class VideoSampleIndexerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `constant interval nonzero start and keyframes are indexed without nominal fps timing`() {
        val samples = listOf(1_000L, 34_333L, 67_666L).mapIndexed { index, time ->
            ContainerSample(index.toLong(), time, 10, 0, index == 0, false, false)
        }

        val result = index(samples)

        assertEquals(3, result.index.sampleCount)
        assertEquals(1_000L, result.index.firstPresentationTimeUs)
        assertEquals(67_666L, result.index.lastPresentationTimeUs)
        assertEquals(1, result.index.keyframeCount)
        assertFalse(result.index.variableFrameIntervalsObserved)
        assertNull(result.index.originalTimescale)
        assertTrue(result.index.missingEvidence.any {
            it.field == "video.samples.decode_time" &&
                it.reason == MissingEvidenceReason.PLATFORM_API_NOT_EXPOSED
        })
        val lines = result.index.samplesArtifact.relativePath.let { path ->
            lastRun.resolve(path).readLines()
        }
        assertEquals("video_primary", JSONObject(lines.first()).getString("stream_id"))
        assertTrue(lines.first().contains("\"presentation_time_native_value\":1000"))
        assertTrue(lines.first().contains("\"duration_us\":33333"))
        assertTrue(lines.last().contains("\"duration_us\":null"))
    }

    @Test
    fun `variable duplicates reversals and gaps remain diagnostics rather than repaired timing`() {
        val samples = listOf(10L, 20L, 20L, 5L, 300_010L).mapIndexed { index, time ->
            ContainerSample(index.toLong(), time, 1, 0, false, false, false)
        }

        val result = index(samples)
        val diagnostics = result.index.presentationDiagnostics

        assertTrue(result.index.variableFrameIntervalsObserved)
        assertEquals(1, diagnostics.duplicateCount)
        assertEquals(1, diagnostics.reversalCount)
        assertEquals(1, diagnostics.largeGapCount)
        assertEquals(samples.map { it.presentationTimeUs }, result.presentationTimesUs.toList())
    }

    @Test
    fun `corrupt truncated unsupported and no-video failures remain structured`() {
        VideoSourceFailureCode.entries.forEachIndexed { index, code ->
            val store = Gate2DerivedStore(temporary.newFolder("derived_failure_$index"), { "run" })
            val run = store.createRun(temporary.newFolder("source_failure_$index"), "session_$index")
            val writer = store.openJsonLines(run, "samples.jsonl", "samples", listOf("video"))
            val source = VideoSampleSource { _, _ -> throw VideoSourceException(code, code.name) }
            val error = assertThrows(VideoSourceException::class.java) {
                VideoSampleIndexer(source).index(
                    temporary.newFile("media_$index.mp4"), "video", "codec", "clock", writer,
                )
            }
            assertEquals(code, error.code)
            writer.close()
        }
    }

    @Test
    fun `strategic decode retains sync identity and does not duplicate a sync boundary sample`() {
        val samples = LongArray(40) { it * 33_333L }.mapIndexed { index, time ->
            ContainerSample(
                index.toLong(),
                time,
                10,
                0,
                index == 0 || index == 10 || index == 20,
                false,
                false,
            )
        }
        var requested = emptyList<IndexedSampleLocator>()
        val validator = StrategicDecodeValidator { _, locators ->
            requested = locators
            emptyList()
        }

        index(samples, validator)

        assertEquals(listOf(0L, 10L), requested.filter { it.isSyncSample }.map { it.sampleIndex })
        assertEquals(1, requested.count { it.sampleIndex == 0L })
    }

    private lateinit var lastRun: java.io.File

    private fun index(
        samples: List<ContainerSample>,
        decodeValidator: StrategicDecodeValidator? = null,
    ): VideoSampleIndexingResult {
        val sourceDirectory = temporary.newFolder("source_${System.nanoTime()}")
        val derived = temporary.newFolder("derived_${System.nanoTime()}")
        val store = Gate2DerivedStore(derived, { "run" })
        val run = store.createRun(sourceDirectory, sourceDirectory.name)
        lastRun = run.runDirectory
        val writer = store.openJsonLines(run, "samples.jsonl", "samples", listOf("video"))
        val source = VideoSampleSource { _, consumer ->
            samples.forEach(consumer)
            VideoSourceResult(
                VideoTrackMetadata(0, "video/avc", 1920, 1080, null, null, null, null, 1_000_000, 30),
                samples.size.toLong(),
            )
        }
        return VideoSampleIndexer(source, decodeValidator).index(
            temporary.newFile("video_${System.nanoTime()}.mp4"),
            "video_primary",
            "H264",
            "video_clock",
            writer,
        )
    }
}
