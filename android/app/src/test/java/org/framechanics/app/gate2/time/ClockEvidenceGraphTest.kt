package org.framechanics.app.gate2.time

import org.framechanics.app.contract.ClockDomainRecord
import org.framechanics.app.contract.ClockRelationRecord
import org.framechanics.app.contract.ClockRelationState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.gate2.contract.AssociationIdentifiability
import org.framechanics.app.gate2.contract.AssociationStatus
import org.framechanics.app.gate2.contract.CameraMp4Association
import org.framechanics.app.gate2.contract.ClockRelationEvidenceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ClockEvidenceGraphTest {
    @Test
    fun `documented comparability candidate relation and measured mapping remain distinct`() {
        val manifest = SessionManifest(
            sessionId = "session",
            lifecycleState = SessionLifecycleState.FINALIZED,
            createdWallTimeEpochMillis = 1,
            sessionTimeOrigin = "native",
            storageLocation = "test",
            deviceProvenance = DeviceProvenance("v", 1, "d", "m", "x", "d", "p", "10", 29),
            video = VideoStreamRecord(
                cameraTimestampClockDomainId = "camera",
                containerTimestampClockDomainId = "video",
            ),
            clockDomains = listOf(
                ClockDomainRecord("camera", "sensor", "NANOSECOND", "start"),
                ClockDomainRecord("video", "extractor", "MICROSECOND", "pts"),
                ClockDomainRecord("imu", "sensor", "NANOSECOND", "event"),
            ),
            clockRelations = listOf(
                ClockRelationRecord("imu", "camera", ClockRelationState.DOCUMENTED_COMPARABLE),
                ClockRelationRecord("video", "camera", ClockRelationState.CLOCK_RELATION_UNKNOWN),
            ),
        )
        val association = CameraMp4Association(
            AssociationStatus.ASSOCIATION_AMBIGUOUS,
            AssociationIdentifiability.NOT_IDENTIFIABLE,
            candidates = listOf(
                org.framechanics.app.gate2.contract.AssociationCandidate(
                    "c", 0, 0, 6, 0, 1.0, 0.0, 0.0, emptyList(), emptyList(), emptyList(),
                ),
            ),
            unmatchedCameraOrdinals = emptyList(),
            unmatchedVideoOrdinals = emptyList(),
            evidence = emptyList(),
            missingEvidenceRequirements = emptyList(),
        )

        val graph = ClockEvidenceGraphBuilder.build(manifest, association)

        assertEquals(ClockRelationEvidenceState.DOCUMENTED_COMPARABLE, graph.relations[0].state)
        assertEquals(ClockRelationEvidenceState.INFERRED_CANDIDATE, graph.relations[1].state)
        assertFalse(graph.relations[1].mappingApplied)
        assertNull(graph.relations[1].measuredOffsetNanos)
    }
}
