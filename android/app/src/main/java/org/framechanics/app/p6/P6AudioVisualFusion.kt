package org.framechanics.app.p6

import kotlin.math.max
import kotlin.math.min

/**
 * Conservative fusion of independently extracted visual-motion and acoustic observations.
 * It deliberately retains the unresolved-source branch: temporal proximity is not contact.
 */
class P6AudioVisualFusion(
    private val maximumOffsetUncertaintyUs: Long = 150_000L,
) {
    init {
        require(maximumOffsetUncertaintyUs > 0)
    }

    fun fuse(
        provenance: P6MediaProvenance,
        acousticQuality: P6AcousticQuality,
        acousticCandidates: List<P6AcousticTransient>,
        visualEvidence: List<P6VisualMotionEvidence>,
    ): P6AnalysisResult {
        val hypotheses = acousticCandidates.map { candidate ->
            val nearbyVisual = visualEvidence.filter { visual ->
                rangesOverlap(
                    candidate.lowerTimeUs - maximumOffsetUncertaintyUs,
                    candidate.upperTimeUs + maximumOffsetUncertaintyUs,
                    visual.centerTimeUs - visual.supportWindowUs,
                    visual.centerTimeUs + visual.supportWindowUs,
                )
            }
            val participantIds = nearbyVisual.flatMap { it.trackIds }.distinct().sorted()
            val visualSupport = nearbyVisual.maxOfOrNull { it.changeStrength.coerceIn(0.0, 1.0) } ?: 0.0
            val combinedSupport = (candidate.relativeSupport * 0.70 + visualSupport * 0.30).coerceIn(0.0, 1.0)
            val supportedByMotion = nearbyVisual.isNotEmpty() && visualSupport >= 0.20
            P6InteractionHypothesis(
                hypothesisId = "interaction_${candidate.candidateId}",
                lowerTimeUs = candidate.lowerTimeUs - maximumOffsetUncertaintyUs,
                upperTimeUs = candidate.upperTimeUs + maximumOffsetUncertaintyUs,
                acousticCandidateId = candidate.candidateId,
                participantTrackIds = participantIds,
                relativeSupport = combinedSupport,
                supportLevel = supportLevel(combinedSupport),
                sourceStatus = if (supportedByMotion) {
                    "AUDIO_VISUAL_INTERACTION_CANDIDATE_NOT_CONFIRMED_CONTACT"
                } else {
                    "ACOUSTIC_SOURCE_UNRESOLVED"
                },
                alternativesRetained = acousticCandidates.size,
                diagnostics = buildList {
                    add("AUDIO_VIDEO_OFFSET_UNRESOLVED_INTERVAL_${maximumOffsetUncertaintyUs}US")
                    add("TEMPORAL_PROXIMITY_DOES_NOT_ESTABLISH_CONTACT")
                    if (participantIds.isEmpty()) add("PARTICIPATING_BODIES_UNRESOLVED")
                    if (!supportedByMotion) add("NO_SUFFICIENT_VISUAL_MOTION_CORROBORATION")
                    addAll(candidate.diagnostics)
                    nearbyVisual.flatMapTo(this) { it.diagnostics }
                }.distinct(),
            )
        }
        val timingMeasurements = hypotheses.map { hypothesis ->
            P6Measurement(
                name = "interaction_time_interval",
                value = null,
                unit = "s",
                lower = hypothesis.lowerTimeUs / 1_000_000.0,
                upper = hypothesis.upperTimeUs / 1_000_000.0,
                status = "WEAKLY_IDENTIFIABLE",
                reason = "Audio/video offset and event source remain uncertain.",
                provenanceIds = listOfNotNull(hypothesis.acousticCandidateId),
            )
        }
        return P6AnalysisResult(
            provenance = provenance,
            acousticQuality = acousticQuality,
            acousticCandidates = acousticCandidates,
            hypotheses = hypotheses,
            measurements = timingMeasurements,
            withheld = listOf(
                "ABSOLUTE_MASS_NOT_IDENTIFIABLE",
                "ABSOLUTE_FORCE_NOT_IDENTIFIABLE",
                "ABSOLUTE_ENERGY_NOT_IDENTIFIABLE",
                "MATERIAL_IDENTITY_NOT_INFERRED",
                "CALIBRATED_EVENT_PROBABILITY_NOT_AVAILABLE",
                "METRIC_KINEMATICS_WITHHELD_WITHOUT_SCALE",
            ),
            diagnostics = buildList {
                add("P6_TIER_1_RELATIVE_IMAGE_SPACE_ANALYSIS")
                add("AUDIO_CANDIDATES_REMAIN_SOURCE_UNRESOLVED_UNTIL_INDEPENDENTLY_CORROBORATED")
                if (acousticCandidates.isEmpty()) add("NO_ACOUSTIC_TRANSIENT_CANDIDATE_RETAINED")
                addAll(acousticQuality.diagnostics)
            }.distinct(),
        )
    }

    private fun supportLevel(value: Double): P6SupportLevel = when {
        value >= 0.70 -> P6SupportLevel.STRONG_SUPPORT
        value >= 0.45 -> P6SupportLevel.MODERATE_SUPPORT
        value >= 0.20 -> P6SupportLevel.WEAK_SUPPORT
        else -> P6SupportLevel.AMBIGUOUS
    }

    private fun rangesOverlap(aLower: Long, aUpper: Long, bLower: Long, bUpper: Long): Boolean =
        max(aLower, bLower) <= min(aUpper, bUpper)
}
