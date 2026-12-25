package org.framechanics.app.gate2.association

import org.framechanics.app.gate2.contract.AssociationStatus
import org.framechanics.app.gate2.contract.AssociationHypothesisCoverageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraMp4AssociatorTest {
    private val associator = CameraMp4Associator(maximumOrdinalOffset = 4, minimumMatchedObservations = 6)

    @Test
    fun `case A distinctive cadence yields one dominant candidate but no measured mapping`() {
        val cameraUs = longArrayOf(0, 10_000, 30_000, 70_000, 85_000, 120_000, 145_000, 175_000)
        val videoUs = longArrayOf(0) + cameraUs.map { it + 5_000 }.toLongArray()

        val result = associator.associate(
            CameraMp4AssociationInput(
                cameraUs.map { it * 1_000 }.toLongArray(),
                LongArray(cameraUs.size) { 100L + it },
                videoUs,
            ),
        )

        assertEquals(AssociationStatus.UNIQUE_CANDIDATE, result.status)
        assertEquals(1, result.candidates.first().ordinalOffset)
        assertEquals(0.0, result.candidates.first().intervalResidualRmsUs, 0.0)
        assertTrue(result.candidates.first().evidence.any { it.contains("not a correspondence") })
    }

    @Test
    fun `case B repeated cadence retains multiple equal offsets`() {
        val camera = LongArray(10) { it * 33_333_000L }
        val video = LongArray(12) { it * 33_333L }

        val result = associator.associate(
            CameraMp4AssociationInput(camera, LongArray(10) { it.toLong() }, video),
        )

        assertEquals(AssociationStatus.ASSOCIATION_AMBIGUOUS, result.status)
        assertTrue(result.candidates.size >= 2)
        assertEquals(result.candidates[0].relativeScore, result.candidates[1].relativeScore, 0.0)
    }

    @Test
    fun `case C dropped Camera2 result defeats fixed ordinal alignment`() {
        val camera = LongArray(8) { it * 20_000_000L }
        val frames = longArrayOf(1, 2, 3, 5, 6, 7, 8, 9)
        val video = LongArray(8) { it * 20_000L }

        val result = associator.associate(CameraMp4AssociationInput(camera, frames, video))

        assertEquals(AssociationStatus.INSUFFICIENT_EVIDENCE, result.status)
        assertTrue(result.candidates.isEmpty())
        assertEquals(camera.size, result.unmatchedCameraOrdinals.size)
    }

    @Test
    fun `case D incompatible cadence returns no defensible relation`() {
        val camera = LongArray(8) { it * 10_000_000L }
        val video = LongArray(8) { it * 100_000L }

        val result = associator.associate(
            CameraMp4AssociationInput(camera, LongArray(8) { it.toLong() }, video),
        )

        assertEquals(AssociationStatus.INSUFFICIENT_EVIDENCE, result.status)
        assertTrue(result.candidates.isEmpty())
        assertEquals(video.size, result.unmatchedVideoOrdinals.size)
    }

    @Test
    fun `missing Camera2 timestamp or frame identity cannot be compacted into false source ordinals`() {
        val result = associator.associate(
            CameraMp4AssociationInput(
                cameraSensorTimestampsNanos = LongArray(7) { it * 33_000_000L },
                cameraFrameNumbers = LongArray(7) { it.toLong() },
                videoPresentationTimesUs = LongArray(8) { it * 33_000L },
                cameraTotalResultCount = 8,
            ),
        )

        assertEquals(AssociationStatus.INSUFFICIENT_EVIDENCE, result.status)
        assertEquals((0 until 8).toList(), result.unmatchedCameraOrdinals)
        assertTrue(result.candidates.isEmpty())
        assertTrue(result.evidence.any { it.contains("Every Camera2 total result") })
    }

    @Test fun `exactly eight defensible candidates are complete rather than resource limited`() {
        val exactEight = CameraMp4Associator(maximumOrdinalOffset = 4, minimumMatchedObservations = 6)
        val result = exactEight.associate(CameraMp4AssociationInput(
            cameraSensorTimestampsNanos = LongArray(11) { it * 33_000_000L },
            cameraFrameNumbers = LongArray(11) { 100L + it },
            videoPresentationTimesUs = LongArray(10) { it * 33_000L },
        ))
        assertEquals(8, result.admissibleCandidateCount)
        assertEquals(8, result.candidates.size)
        assertEquals(AssociationHypothesisCoverageStatus.COMPLETE, result.hypothesisCoverageStatus)
    }

    @Test fun `more than eight defensible candidates retain deterministic bounded nonexhaustive alternatives`() {
        val capped = CameraMp4Associator(maximumOrdinalOffset = 4, minimumMatchedObservations = 6)
        val input = CameraMp4AssociationInput(
            cameraSensorTimestampsNanos = LongArray(16) { it * 33_000_000L },
            cameraFrameNumbers = LongArray(16) { 100L + it },
            videoPresentationTimesUs = LongArray(16) { it * 33_000L },
        )
        val result = capped.associate(input)
        assertTrue(result.admissibleCandidateCount > 8)
        assertEquals(8, result.candidates.size)
        assertEquals(AssociationHypothesisCoverageStatus.INCOMPLETE_HYPOTHESIS_COVERAGE, result.hypothesisCoverageStatus)
        assertTrue(result.evidence.any { it.contains("not exhaustive") })
        assertEquals(result.candidates.map { it.ordinalOffset }, capped.associate(input.copy(cameraFrameNumbers = LongArray(16) { 900L + it })).candidates.map { it.ordinalOffset })
        assertTrue(result.candidates.all { it.relativeScore == 1.0 })
    }
}
