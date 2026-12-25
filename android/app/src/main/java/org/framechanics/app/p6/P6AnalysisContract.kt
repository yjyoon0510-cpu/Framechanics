package org.framechanics.app.p6

/** P6 observations are local measurements, not collision labels. */
enum class P6MediaProvenance { CAMERA2_CAPTURE, IMPORTED_MEDIA }

data class P6PcmChunk(
    val startPresentationTimeUs: Long,
    val sampleRateHz: Int,
    val channelCount: Int,
    val interleavedSamples: ShortArray,
) {
    init {
        require(sampleRateHz > 0)
        require(channelCount > 0)
        require(interleavedSamples.size % channelCount == 0)
    }

    val frameCount: Int get() = interleavedSamples.size / channelCount
}

data class P6AcousticQuality(
    val sampleRateHz: Int?,
    val channelCount: Int?,
    val analyzedFrameCount: Long,
    val discontinuityCount: Int,
    val clippedFraction: Double,
    val backgroundRms: Double?,
    val diagnostics: List<String>,
)

data class P6AcousticAnalysis(
    val quality: P6AcousticQuality,
    val transients: List<P6AcousticTransient>,
    val rmsTimeline: P6RmsTimeline,
)

data class P6AcousticTransient(
    val candidateId: String,
    val centerTimeUs: Long,
    val lowerTimeUs: Long,
    val upperTimeUs: Long,
    val relativeSupport: Double,
    val localSnrDb: Double,
    val broadbandRise: Double,
    val spectralFlux: Double,
    val attackSharpness: Double,
    val clipped: Boolean,
    val bandwidthHz: Double,
    val diagnostics: List<String>,
    /** Coarse center is the bounded analysis-window midpoint, before PCM-local onset refinement. */
    val coarseCenterTimeUs: Long = centerTimeUs,
    /** Null means that no sample-local cue was available; it is never an unmeasured clock correction. */
    val refinedOnsetTimeUs: Long? = null,
    val refinementUncertaintyUs: Long? = null,
)

enum class P6SupportLevel { STRONG_SUPPORT, MODERATE_SUPPORT, WEAK_SUPPORT, AMBIGUOUS }

/**
 * A visual adapter may supply anonymous track evidence. IDs are opaque and never semantic
 * object labels. Coordinates are explicitly image-space pixels.
 */
data class P6VisualTrackSample(
    val trackId: String,
    val timeUs: Long,
    val xPx: Double,
    val yPx: Double,
    val visible: Boolean,
    val localizationRadiusPx: Double,
)

data class P6VisualMotionEvidence(
    val centerTimeUs: Long,
    val supportWindowUs: Long,
    val trackIds: List<String>,
    val preVelocityPxPerSecond: Map<String, Pair<Double, Double>>,
    val postVelocityPxPerSecond: Map<String, Pair<Double, Double>>,
    val changeStrength: Double,
    val diagnostics: List<String>,
)

data class P6InteractionHypothesis(
    val hypothesisId: String,
    val lowerTimeUs: Long,
    val upperTimeUs: Long,
    val acousticCandidateId: String?,
    val participantTrackIds: List<String>,
    val relativeSupport: Double,
    val supportLevel: P6SupportLevel,
    val sourceStatus: String,
    val alternativesRetained: Int,
    val diagnostics: List<String>,
)

data class P6Measurement(
    val name: String,
    val value: Double?,
    val unit: String?,
    val lower: Double?,
    val upper: Double?,
    val status: String,
    val reason: String?,
    val provenanceIds: List<String>,
)

data class P6TrajectorySample(
    val presentationTimeUs: Long,
    val xPx: Double,
    val yPx: Double,
    val localizationRadiusPx: Double,
    val visible: Boolean,
)

data class P6Trajectory(
    val trackId: String,
    val coordinateSystem: String = "IMAGE_PIXELS",
    val samples: List<P6TrajectorySample>,
    val diagnostics: List<String> = emptyList(),
)

data class P6AnalysisResult(
    val schemaVersion: String = "p6_analysis_1.0.0",
    val provenance: P6MediaProvenance,
    val acousticQuality: P6AcousticQuality,
    val acousticCandidates: List<P6AcousticTransient>,
    val hypotheses: List<P6InteractionHypothesis>,
    val measurements: List<P6Measurement>,
    val trajectories: List<P6Trajectory> = emptyList(),
    val withheld: List<String>,
    val diagnostics: List<String>,
    /** Source-unresolved modal observations remain separate from object/mass inference. */
    val modalObservations: List<P6ModalObservation> = emptyList(),
    /** Visual PTS oscillation screens and audio/visual compatibility remain non-body hypotheses. */
    val visualOscillationObservations: List<P6VisualOscillationObservation> = emptyList(),
    val modalCompatibilities: List<P6AudioVisualModalCompatibility> = emptyList(),
    /** Null on legacy records or when the audio observation pass was unavailable. */
    val rmsTimeline: P6RmsTimeline? = null,
)
