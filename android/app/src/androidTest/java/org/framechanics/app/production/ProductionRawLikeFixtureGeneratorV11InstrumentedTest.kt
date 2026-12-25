package org.framechanics.app.production

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.gate2.ingest.Gate2SessionAdmission
import org.framechanics.app.gate2.ingest.Gate2SessionReader
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.UUID

/** Structural-only tests: raw fixture construction, finalization, and integrity; no production Submit. */
@RunWith(AndroidJUnit4::class)
class ProductionRawLikeFixtureGeneratorV11InstrumentedTest {
    private val times = listOf(0L, 33_000L, 66_000L, 99_000L, 132_000L, 165_000L)
    @Test fun m1RawProvenanceRenameRetainsValidFinalizationAndReferences() {
        val fixtures = fixtures(ProductionRawLikeFixtureGeneratorV11.Transform.M1_PROVENANCE_ID_RENAME, "m1")
        val manifest = fixtures.transformedManifest
        assertTrue(manifest.artifacts.all { it.artifactId.startsWith("m1_") && it.relativePath.startsWith("renamed/") })
        assertEquals(videoObservation(fixtures.base, fixtures.baseManifest), videoObservation(fixtures.transformed, manifest))
        assertEquals(cameraRows(fixtures.base, fixtures.baseManifest), cameraRows(fixtures.transformed, manifest))
        assertEquals(fixtures.baseManifest.video.capability, manifest.video.capability)
        assertEquals(fixtures.baseManifest.video.cameraTimestampClockDomainId, manifest.video.cameraTimestampClockDomainId)
        assertEquals(fixtures.baseManifest.video.containerTimestampClockDomainId, manifest.video.containerTimestampClockDomainId)
        assertTrue(manifest.video.artifactId!!.startsWith("m1_"))
        assertTrue(manifest.video.metadataArtifactId!!.startsWith("m1_"))
        assertRawOnly(fixtures.transformed)
    }
    @Test fun m2AssociationMetadataOrderingRetainsTemporalTotalResultSequence() {
        val fixtures = fixtures(ProductionRawLikeFixtureGeneratorV11.Transform.M2_ASSOCIATION_METADATA_ORDER, "m2")
        val original = cameraRows(fixtures.base, fixtures.baseManifest)
        val transformed = cameraRows(fixtures.transformed, fixtures.transformedManifest)
        val expected = original.filter { JSONObject(it).optString("record_type") == "CAPTURE_STARTED" }.reversed() +
            original.filterNot { JSONObject(it).optString("record_type") == "CAPTURE_STARTED" }
        assertEquals(expected, transformed)
        assertEquals(original.toSet(), transformed.toSet())
        assertEquals(original.size, transformed.size)
        val total = transformed.map(::JSONObject).filter { it.optString("record_type") == "TOTAL_CAPTURE_RESULT" }.map { it.getLong("sensor_timestamp_nanos") }
        assertEquals(times.map { it * 1_000L }, total)
        assertEquals(videoObservation(fixtures.base, fixtures.baseManifest), videoObservation(fixtures.transformed, fixtures.transformedManifest))
        assertRawOnly(fixtures.transformed)
    }
    @Test fun m3UnorderedManifestMetadataPermutationRemainsStructurallyAdmissible() {
        val fixtures = fixtures(ProductionRawLikeFixtureGeneratorV11.Transform.M3_UNORDERED_METADATA_ORDER, "m3")
        val base = fixtures.baseManifest
        val transformed = fixtures.transformedManifest
        assertEquals(base.clockDomains.reversed(), transformed.clockDomains)
        assertEquals(base.clockRelations.reversed(), transformed.clockRelations)
        assertEquals(base.artifacts.reversed(), transformed.artifacts)
        assertEquals(base.capabilityProbes.toSortedMap(compareByDescending { it }), transformed.capabilityProbes)
        assertEquals(base.sessionTimeOrigin, transformed.sessionTimeOrigin)
        assertEquals(base.clockDomains.toSet().size, transformed.clockDomains.toSet().size)
        assertEquals(base.clockRelations.toSet().size, transformed.clockRelations.toSet().size)
        assertEquals(base.artifacts.map { it.artifactId }.toSet().size, transformed.artifacts.map { it.artifactId }.toSet().size)
        assertEquals(cameraRows(fixtures.base, base), cameraRows(fixtures.transformed, transformed))
        assertEquals(videoObservation(fixtures.base, base), videoObservation(fixtures.transformed, transformed))
        assertRawOnly(fixtures.transformed)
    }

    private data class Fixtures(
        val base: File,
        val transformed: File,
        val baseManifest: org.framechanics.app.contract.SessionManifest,
        val transformedManifest: org.framechanics.app.contract.SessionManifest,
    )

    private data class VideoObservation(
        val width: Int,
        val height: Int,
        val presentationTimesUs: List<Long>,
        val encodedSampleSha256: String,
    )

    private fun fixtures(transform: ProductionRawLikeFixtureGeneratorV11.Transform, suffix: String): Fixtures {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = UUID.randomUUID().toString().replace('-', '_')
        val plan = ProductionRawLikeFixtureGenerator.Plan("v11_${suffix}_${token}_control", ProductionRawLikeFixtureGenerator.VideoBase.CLEAN_SINGLE, times, times.map { it * 1_000L }, ProductionRawLikeFixtureGenerator.AudioState.ABSENT, ProductionRawLikeFixtureGenerator.ImuState.ABSENT)
        val base = ProductionRawLikeFixtureGenerator.create(context, plan)
        val transformed = ProductionRawLikeFixtureGeneratorV11.create(context, ProductionRawLikeFixtureGeneratorV11.Request("v11_${suffix}_${token}_transformed", plan, transform))
        assertTrue(Gate2SessionReader.admit(base) is Gate2SessionAdmission.Accepted)
        assertTrue(Gate2SessionReader.admit(transformed) is Gate2SessionAdmission.Accepted)
        return Fixtures(base, transformed, ManifestJsonCodec.decode(File(base, "manifest.json").readText()), ManifestJsonCodec.decode(File(transformed, "manifest.json").readText()))
    }

    private fun cameraRows(session: File, manifest: org.framechanics.app.contract.SessionManifest): List<String> =
        File(session, manifest.artifacts.single { it.type == "CAMERA_CAPTURE_METADATA" }.relativePath).readLines()

    private fun videoObservation(session: File, manifest: org.framechanics.app.contract.SessionManifest): VideoObservation {
        val video = File(session, manifest.artifacts.single { it.type == "ENCODED_VIDEO" }.relativePath)
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(video.absolutePath)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val digest = MessageDigest.getInstance("SHA-256")
            val pts = buildList {
                val buffer = ByteBuffer.allocate(1 shl 20)
                while (extractor.sampleTime >= 0) {
                    val sampleTime = extractor.sampleTime
                    val size = extractor.readSampleData(buffer, 0)
                    check(size >= 0) { "MediaExtractor exposed a sample without bytes" }
                    add(sampleTime)
                    digest.update(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(sampleTime).array())
                    digest.update(buffer.array(), 0, size)
                    buffer.clear()
                    extractor.advance()
                }
            }
            VideoObservation(format.getInteger(MediaFormat.KEY_WIDTH), format.getInteger(MediaFormat.KEY_HEIGHT), pts, digest.digest().joinToString("") { "%02X".format(it.toInt() and 0xFF) })
        } finally {
            extractor.release()
        }
    }

    private fun assertRawOnly(session: File) {
        val relativeFiles = session.walkTopDown().filter { it.isFile }.map { it.relativeTo(session).path.replace('\\', '/') }.toList()
        assertTrue(relativeFiles.none { it.startsWith("derived_scientific/") || it.contains("observation_index", ignoreCase = true) || it.contains("decoded", ignoreCase = true) })
    }
}
