package org.framechanics.app.gate3

import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.ClockDomainRecord
import org.framechanics.app.contract.ClockRelationRecord
import org.framechanics.app.contract.ClockRelationState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.gate2.Gate2IndexingResult
import org.framechanics.app.gate2.Gate2ObservationIndexer
import org.framechanics.app.gate2.media.ContainerSample
import org.framechanics.app.gate2.media.VideoSampleSource
import org.framechanics.app.gate2.media.VideoSourceResult
import org.framechanics.app.gate2.media.VideoTrackMetadata
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.framechanics.app.gate3.media.DecodedGrayFrame
import org.framechanics.app.gate3.media.IncrementalVideoDecoder
import org.framechanics.app.gate3.media.VideoDecodeSummary
import org.framechanics.app.gate3.storage.Gate3DerivedStore
import org.framechanics.app.storage.IntegrityVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Gate3AnonymousBodyAnalyzerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `end to end analysis preserves both source gates and writes separate reproducible provenance`() {
        val session = createSession()
        val gate2Root = temporary.newFolder("gate2_derived")
        val sampleSource = VideoSampleSource { _, consumer ->
            repeat(6) { index ->
                consumer(ContainerSample(index.toLong(), index * 33_333L, 10, 0, index == 0, false, false))
            }
            VideoSourceResult(VideoTrackMetadata(0, "video/avc", 160, 120, null, null, null, null, 199_998, 30), 6)
        }
        val gate2 = Gate2ObservationIndexer(
            Gate2DerivedStore(gate2Root) { "gate2_run_test" },
            sampleSource,
        ).index(session) as Gate2IndexingResult.Success
        val sourceHashesBefore = hashes(session) + hashes(gate2.run.runDirectory)
        val fakeDecoder = IncrementalVideoDecoder { _, limit, consumer ->
            repeat(minOf(limit, 6)) { index ->
                val raster = texturedFrame(
                    index,
                    bodies = listOf(SyntheticBodyRaster(35.0, 55.0, 3.0, 0.0)),
                ).gray
                consumer(DecodedGrayFrame(index.toLong(), index * 33_333L, raster.width, raster.height, raster))
            }
            VideoDecodeSummary("synthetic", "video/avc", 160, 120, 0, 6, true, 160L * 120L)
        }
        val gate3Root = temporary.newFolder("gate3_derived")
        val analyzer = Gate3AnonymousBodyAnalyzer(
            Gate3DerivedStore(gate3Root) { "gate3_run_test" },
            fakeDecoder,
            Gate3AnonymousBodyAnalyzer.defaultConfiguration().copy(
                maximumAnalysisWidthPx = 160,
                maximumAnalysisHeightPx = 120,
                maximumFeatureCount = 48,
            ),
        )

        val result = analyzer.analyze(session, gate2.run.runDirectory)

        assertTrue(result is Gate3AnalysisResult.Success)
        val success = result as Gate3AnalysisResult.Success
        assertTrue(success.productFile.isFile)
        assertFalse(success.run.runDirectory.canonicalPath.startsWith(session.canonicalPath))
        assertFalse(success.run.runDirectory.canonicalPath.startsWith(gate2.run.runDirectory.canonicalPath))
        assertEquals(6, success.product.decodedFrames.size)
        assertTrue(success.product.decodedFrames.all { it.gate2SampleIds.size == 1 })
        assertEquals("RELATIVE_SCORE", success.product.identityWeightSemantics.name)
        assertTrue(success.product.featureObservationsArtifact.recordCount > 0)
        assertEquals(sourceHashesBefore, hashes(session) + hashes(gate2.run.runDirectory))
    }

    private fun createSession(): File {
        val session = temporary.newFolder("session_gate3")
        val video = session.resolve("raw/video.mp4").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val camera = session.resolve("metadata/camera.jsonl").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeText(
                (0 until 6).flatMap { index ->
                    val nanos = index * 33_333_000L
                    listOf(
                        """{"record_type":"CAPTURE_STARTED","frame_number":$index,"exposure_start_timestamp_nanos":$nanos,"clock_domain_id":"camera_clock"}""",
                        """{"record_type":"TOTAL_CAPTURE_RESULT","frame_number":$index,"sequence_id":1,"sensor_timestamp_nanos":$nanos,"clock_domain_id":"camera_clock","rolling_shutter_skew_nanos":10000000}""",
                    )
                }.joinToString("\n", postfix = "\n"),
            )
        }
        val artifacts = listOf(
            artifact("video", "ENCODED_VIDEO", "raw/video.mp4", video),
            artifact("camera", "CAMERA_CAPTURE_METADATA", "metadata/camera.jsonl", camera),
        )
        val manifest = SessionManifest(
            sessionId = session.name,
            lifecycleState = SessionLifecycleState.FINALIZED,
            createdWallTimeEpochMillis = 1,
            sessionTimeOrigin = "native clock domains",
            storageLocation = "test",
            deviceProvenance = DeviceProvenance("test", 1, "test", "maker", "model", "device", "product", "10", 29),
            clockDomains = listOf(
                ClockDomainRecord("camera_clock", "Camera2", "NANOSECOND", "sensor exposure timestamp"),
                ClockDomainRecord("video_clock", "MediaExtractor", "MICROSECOND", "presentation timestamp"),
            ),
            clockRelations = listOf(
                ClockRelationRecord("video_clock", "camera_clock", ClockRelationState.CLOCK_RELATION_UNKNOWN),
            ),
            artifacts = artifacts,
            video = VideoStreamRecord(
                availability = StreamAvailability.CAPTURED,
                artifactId = "video",
                metadataArtifactId = "camera",
                cameraTimestampClockDomainId = "camera_clock",
                containerTimestampClockDomainId = "video_clock",
            ),
        )
        session.resolve("manifest.json").writeText(ManifestJsonCodec.encode(manifest))
        return session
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

    private fun hashes(directory: File): Map<String, String> = directory.walkTopDown()
        .filter(File::isFile)
        .associate { it.canonicalPath to IntegrityVerifier.sha256(it) }
}
