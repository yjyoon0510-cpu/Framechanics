package org.framechanics.app.p23

import org.framechanics.app.gate3.contract.Gate3AnalysisConfiguration
import org.framechanics.app.gate3.visual.SparseTrackingOutput

/** Pure feature-to-region core shared by the Android decoder and local reference validation. */
internal object P23TrackingCore {
    fun configuration() = Gate3AnalysisConfiguration(
        maximumAnalysisWidthPx = 320,
        maximumAnalysisHeightPx = 180,
        maximumFeatureCount = 64,
        pyramidLevels = 3,
        patchRadiusPx = 3,
        searchRadiusPerLevelPx = 4,
        minimumTrackLength = 3,
        maximumOcclusionFrames = 4,
        maximumGlobalHypotheses = 1,
        deterministicSeed = 7_202_610_23L,
    )

    fun reconstruct(
        tracked: SparseTrackingOutput,
        assembler: P23DominantMotionAssembler = P23DominantMotionAssembler(),
    ): P23DominantMotionResult {
        val radii = tracked.featureObservations.associate {
            it.featureObservationId to it.localizationIntervalRadiusPx
        }
        val links = tracked.links.map { link ->
            P23FeatureLink(
                link.fromPresentationTimeUs,
                link.toPresentationTimeUs,
                link.fromXPx,
                link.fromYPx,
                link.toXPx,
                link.toYPx,
                radii[link.toFeatureObservationId] ?: 4.0,
                link.trackletId,
            )
        }
        return assembler.reconstruct(links)
    }
}
