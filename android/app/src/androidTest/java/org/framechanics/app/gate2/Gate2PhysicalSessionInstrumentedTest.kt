package org.framechanics.app.gate2

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.gate2.contract.ClockRelationEvidenceState
import org.framechanics.app.gate2.contract.DecodeCheckStatus
import org.framechanics.app.gate2.media.AndroidMediaExtractorSampleSource
import org.framechanics.app.gate2.media.AndroidStrategicDecodeValidator
import org.framechanics.app.gate2.storage.Gate2DerivedStore
import org.framechanics.app.storage.IntegrityVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class Gate2PhysicalSessionInstrumentedTest {
    @Test
    fun finalizedPhysicalSessionIndexesReadOnlyWithStrategicDecodeAndNoSynchronizationClaim() {
        val arguments = InstrumentationRegistry.getArguments()
        val sessionId = arguments.getString("session_id")
        assumeNotNull(sessionId)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sessionRoot = File(context.getExternalFilesDir(null), "sessions/$sessionId")
        assertTrue("Physical session is missing: $sessionRoot", sessionRoot.isDirectory)
        val before = sessionRoot.walkTopDown().filter(File::isFile).associate { file ->
            file.relativeTo(sessionRoot).path to IntegrityVerifier.sha256(file)
        }
        val derivedRoot = File(context.getExternalFilesDir(null), "derived_gate2_validation")
        val indexer = Gate2ObservationIndexer(
            Gate2DerivedStore(derivedRoot),
            AndroidMediaExtractorSampleSource(),
            AndroidStrategicDecodeValidator(),
        )

        val result = indexer.index(sessionRoot)

        assertTrue(
            "Gate 2 indexing failed: ${(result as? Gate2IndexingResult.Failure)?.failure}",
            result is Gate2IndexingResult.Success,
        )
        val success = result as Gate2IndexingResult.Success
        val index = success.observationIndex
        assertTrue(index.integrity.checkedBeforeIndexing)
        assertTrue(index.integrity.artifacts.all { it.status == "VERIFIED" })
        assertTrue(index.video!!.sampleCount > 0)
        assertTrue(index.video.firstPresentationTimeUs != null)
        assertNotEquals(
            "Frame index must not replace actual media time",
            index.video.sampleCount - 1,
            index.video.lastPresentationTimeUs,
        )
        assertTrue(index.camera!!.totalCaptureResultCount > 0)
        assertTrue(index.audio!!.timingRecordCount > 0)
        val manifest = ManifestJsonCodec.decode(File(sessionRoot, "manifest.json").readText())
        assertEquals(manifest.sensors.size, index.sensors.size)
        manifest.sensors.forEach { source ->
            val indexed = index.sensors.single { it.streamId == source.streamId }
            assertEquals("Indexed sensor samples must match the raw manifest", source.sampleCount, indexed.eventCount)
            when (source.availability) {
                StreamAvailability.ABSENT -> assertTrue("Absent sensors need an explicit refusal", indexed.missingEvidence.isNotEmpty())
                StreamAvailability.CAPTURED -> assertTrue("Captured sensors need samples", indexed.eventCount > 0)
                else -> Unit
            }
        }
        val cameraReported = index.camera.staticMetadata.reportedValues.keys
        val cameraMissing = index.camera.staticMetadata.missingEvidence + index.camera.missingEvidence
        assertTrue(
            "Intrinsic calibration must be reported or explicitly absent",
            cameraReported.any { it.contains("lens_intrinsic_calibration") } ||
                cameraMissing.any { it.field.contains("lens_intrinsic_calibration") },
        )
        assertTrue(
            "Distortion metadata must be reported or explicitly absent",
            cameraReported.any { it.contains("lens_distortion") } ||
                cameraMissing.any { it.field.contains("lens_distortion") },
        )
        assertTrue(index.video.decodeChecks.count { it.status == DecodeCheckStatus.DECODED } >= 3)
        val videoCamera = index.clockRelations.single { relation ->
            setOf(relation.leftClockDomainId, relation.rightClockDomainId) == setOf(
                index.video.presentationClockDomainId,
                index.camera.clockDomainId,
            )
        }
        assertTrue(
            videoCamera.state == ClockRelationEvidenceState.UNKNOWN_RELATION ||
                videoCamera.state == ClockRelationEvidenceState.INFERRED_CANDIDATE,
        )
        assertFalse(videoCamera.mappingApplied)
        assertEquals(null, videoCamera.measuredOffsetNanos)
        assertFalse(success.run.runDirectory.canonicalPath.startsWith(sessionRoot.canonicalPath))
        val after = sessionRoot.walkTopDown().filter(File::isFile).associate { file ->
            file.relativeTo(sessionRoot).path to IntegrityVerifier.sha256(file)
        }
        assertEquals("Raw Gate 1 evidence changed during indexing", before, after)
    }

    @Test
    fun interruptedPhysicalSessionIsRejectedBeforeIndexing() {
        val arguments = InstrumentationRegistry.getArguments()
        val sessionId = arguments.getString("rejected_session_id")
        assumeNotNull(sessionId)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sessionRoot = File(context.getExternalFilesDir(null), "sessions/$sessionId")
        assertTrue("Rejected physical session is missing: $sessionRoot", sessionRoot.isDirectory)
        val indexer = Gate2ObservationIndexer(
            Gate2DerivedStore(File(context.getExternalFilesDir(null), "derived_gate2_validation")),
            AndroidMediaExtractorSampleSource(),
        )

        val result = indexer.index(sessionRoot)

        assertTrue(result is Gate2IndexingResult.Failure)
        val failure = (result as Gate2IndexingResult.Failure).failure
        assertEquals(Gate2IndexingFailureCode.SESSION_REJECTED, failure.code)
        assertEquals(
            org.framechanics.app.gate2.ingest.SessionAdmissionFailureCode.SESSION_NOT_FINALIZED,
            failure.admissionFailure?.code,
        )
    }
}
