package org.framechanics.app.gate2.time

import org.framechanics.app.contract.ClockRelationState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.gate2.contract.AssociationStatus
import org.framechanics.app.gate2.contract.CameraMp4Association
import org.framechanics.app.gate2.contract.ClockDomainEvidence
import org.framechanics.app.gate2.contract.ClockRelationEvidence
import org.framechanics.app.gate2.contract.ClockRelationEvidenceState

data class ClockEvidenceGraph(
    val domains: List<ClockDomainEvidence>,
    val relations: List<ClockRelationEvidence>,
)

object ClockEvidenceGraphBuilder {
    fun build(manifest: SessionManifest, association: CameraMp4Association): ClockEvidenceGraph {
        val domains = manifest.clockDomains.map { source ->
            ClockDomainEvidence(
                clockDomainId = source.clockDomainId,
                source = source.source,
                nativeUnit = source.nativeUnit,
                timestampSemantics = source.timestampSemantics,
                underlyingTimebase = source.underlyingTimebase,
                uncertainty = source.uncertainty,
            )
        }
        val videoClock = manifest.video.containerTimestampClockDomainId
        val cameraClock = manifest.video.cameraTimestampClockDomainId
        val relations = manifest.clockRelations.map { source ->
            val isVideoCamera = setOf(source.leftClockDomainId, source.rightClockDomainId) ==
                setOfNotNull(videoClock, cameraClock)
            val measured = source.measuredOffsetNanos != null || source.measuredDriftPpm != null
            val state = when {
                measured -> ClockRelationEvidenceState.MEASURED_MAPPING
                isVideoCamera && association.candidates.isNotEmpty() ->
                    ClockRelationEvidenceState.INFERRED_CANDIDATE
                source.state == ClockRelationState.DOCUMENTED_COMPARABLE ->
                    ClockRelationEvidenceState.DOCUMENTED_COMPARABLE
                else -> ClockRelationEvidenceState.UNKNOWN_RELATION
            }
            ClockRelationEvidence(
                leftClockDomainId = source.leftClockDomainId,
                rightClockDomainId = source.rightClockDomainId,
                state = state,
                evidence = listOfNotNull(
                    source.documentedBasis,
                    if (isVideoCamera && association.candidates.isNotEmpty()) {
                        "Gate 2 retained ${association.candidates.size} relative-cadence candidates; " +
                            "association status=${association.status}"
                    } else null,
                    if (isVideoCamera && association.status != AssociationStatus.UNIQUE_CANDIDATE) {
                        "No unique Camera2-to-MP4 correspondence or clock mapping established"
                    } else null,
                ),
                measuredOffsetNanos = source.measuredOffsetNanos,
                measuredDriftPpm = source.measuredDriftPpm,
                mappingApplied = source.mappingApplied,
            )
        }
        return ClockEvidenceGraph(domains, relations)
    }

    private fun <T : Any> setOfNotNull(first: T?, second: T?): Set<T> =
        listOfNotNull(first, second).toSet()
}
