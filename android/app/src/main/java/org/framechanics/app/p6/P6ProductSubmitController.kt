package org.framechanics.app.p6

import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionMediaProvenance
import org.framechanics.app.storage.IntegrityCheckStatus
import org.framechanics.app.storage.IntegrityVerifier
import org.framechanics.app.storage.SessionFiles
import org.framechanics.app.storage.SessionStore
import org.framechanics.app.p12.P12BoundedBodyTrackExtractor
import org.framechanics.app.p12.P12BodyIdentityStatus
import org.framechanics.app.p12.P12RelativeMassEngine
import org.framechanics.app.p12.P12RelativeMassInput
import org.framechanics.app.p12.P12VisualChangeLocator
import org.framechanics.app.p22.P22WallImpactEngine
import org.framechanics.app.p22.P22WallImpactInput
import org.framechanics.app.p23.P23AnonymousMotionCandidate
import org.framechanics.app.p23.P23DominantMotionResult
import org.framechanics.app.p23.P23FullClipMotionExtractor
import java.io.File
import java.util.Locale

data class P6ProductPresentation(
    val headline: String,
    val detail: String,
    val persistedAudit: Boolean,
) {
    companion object {
        fun resultsScreenText(presentation: P6ProductPresentation?, analysisRunning: Boolean): String = when {
            analysisRunning -> "Analysis in progress"
            presentation == null -> "No completed local analysis is selected. Record or upload a video, then Analyze."
            else -> "${presentation.headline}. ${presentation.detail}"
        }

        fun from(result: P6AnalysisResult, persisted: Boolean): P6ProductPresentation {
            val candidates = result.acousticCandidates.size
            val modalCandidates = result.modalObservations.size
            val imageVelocityCount = result.measurements.count { it.unit == "px/s" && it.value != null }
            val massRatio = result.measurements.firstOrNull { it.name.startsWith("relative_mass_ratio_") && it.value != null }
            val wallRestitution = result.measurements.firstOrNull { it.name.startsWith("effective_normal_restitution_") && it.value != null }
            val anonymousMotion = result.measurements.any { it.name.startsWith("anonymous_motion_region_velocity_") && it.value != null }
            val dominantMotion = result.measurements.any { it.name.startsWith("dominant_motion_region_velocity_") && it.value != null }
            val headline = when {
                massRatio != null -> "Experimental mass relationship (conditional)"
                wallRestitution != null -> "Experimental rebound estimate (conditional)"
                anonymousMotion -> "Anonymous image-motion hypotheses (observed)"
                dominantMotion -> "Anonymous image-region motion (observed)"
                modalCandidates > 0 -> "Acoustic modal observations - source unresolved"
                candidates > 0 && imageVelocityCount > 0 -> "Audio and visual evidence"
                candidates > 0 -> "Acoustic event - visual source unresolved"
                imageVelocityCount > 0 -> "Visual motion evidence - no usable audio"
                else -> "No usable event evidence"
            }
            val overview = when {
                massRatio != null -> "An experimental, model-dependent relative mass estimate was retained from two reconstructed motion-region candidates. Its interval and assumptions are required: it is not an absolute mass or a confirmed contact, and real-world physical accuracy is UNVALIDATED."
                wallRestitution != null -> "An experimental, model-dependent single-body rebound estimate was retained in image coordinates. It does not prove a wall contact, identify a bottle, or establish mass or impulse; real-world physical accuracy is UNVALIDATED."
                anonymousMotion -> "Separate coherent image-motion regions were retained after local background-flow comparison. They are anonymous image-region hypotheses, not proven physical bodies, bottles, contacts, or wall impacts."
                dominantMotion -> "A dominant coherent image-motion region was retained after local background-flow comparison. It is an anonymous image region, not a proven physical body, bottle, contact, or wall impact. Real-object tracking accuracy is UNVALIDATED."
                modalCandidates > 0 -> "$modalCandidates persistent acoustic spectral component(s) were retained with frequency intervals. Their source, structural mode, stiffness, and mass remain unresolved."
                candidates > 0 && imageVelocityCount > 0 -> "$candidates acoustic event candidate(s) and $imageVelocityCount image-space motion measurement(s) were retained. Timing agreement does not establish physical contact."
                candidates > 0 -> "$candidates source-unresolved acoustic event candidate(s) were retained with timing intervals. No visual source, collision, or contact was established."
                imageVelocityCount > 0 -> "$imageVelocityCount PTS-fitted image-space motion measurement(s) were retained. No usable acoustic event was retained."
                else -> "No defensible acoustic or visual event evidence was retained. The original local media remains preserved."
            }
            val physicalAccuracy = "Physical accuracy status: UNVALIDATED. Digital and synthetic checks do not establish real-world object tracking or physical measurement accuracy."
            return P6ProductPresentation(headline, listOf(twoBodySummary(result, massRatio), overview, physicalAccuracy, rmsSummary(result.rmsTimeline, result.provenance, result.acousticQuality), productSummary(result)).filter { it.isNotBlank() }.joinToString("\n"), persisted)
        }

        private fun twoBodySummary(result: P6AnalysisResult, ratio: P6Measurement?): String {
            if (ratio == null) {
                val reason = when {
                    result.withheld.contains("IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT") -> "the video is too dark to support object motion"
                    result.diagnostics.any { it.contains("THIRD_BODY_OR_EXTRA_MOTION_REGION_UNRESOLVED") } -> "extra body or unresolved motion-region evidence remains near the event"
                    result.diagnostics.any { it.contains("CAMERA_MOTION_NOT_BOUNDED") } -> "camera stability was not established"
                    result.diagnostics.any { it.contains("P12_IDENTITY_ASSOCIATION_AMBIGUOUS") } -> "the object identities could not be followed unambiguously"
                    result.diagnostics.any { it.contains("P12_VISUAL_MOTION_CHANGE_NOT_RESOLVED") } -> "a visual change in motion was not resolved"
                    result.diagnostics.any { it.contains("TWO_CONTINUOUS_BODY_CANDIDATES_REQUIRED") } -> "two continuous object candidates were not established"
                    result.diagnostics.any { it.contains("NO_CANDIDATE_WITH_ADMISSIBLE_BODY_PRE_POST_FITS") } -> "two bodies lacked reliable observations on both sides of a motion change"
                    else -> return ""
                }
                return "Visual mass comparison withheld: $reason. Supported audio or image observations remain below."
            }
            // Historical persisted ratios preceded ordered-left/right semantics. Keep their
            // original anonymous presentation instead of retroactively relabeling identities.
            if ("P12_RATIO_ORDER_INITIAL_LEFT_OVER_INITIAL_RIGHT" !in result.diagnostics) return ""
            val names = ratio.name.removePrefix("relative_mass_ratio_").split("_over_", limit = 2)
            if (names.size != 2 || ratio.value == null) return ""
            val value = ratio.value
            val lower = ratio.lower
            val upper = ratio.upper
            val side = when {
                lower != null && lower > 1.0 -> "The initially left object appears heavier."
                upper != null && upper < 1.0 -> "The initially right object appears heavier."
                else -> "The evidence does not distinguish which object is heavier."
            }
            fun velocity(body: String, phase: String): String = result.measurements
                .firstOrNull { it.name == "${body}_${phase}_velocity_x" }?.value
                ?.let { String.format(Locale.US, "%+.1f", it) } ?: "unavailable"
            val interval = if (lower != null && upper != null)
                " [${String.format(Locale.US, "%.3f", lower)}, ${String.format(Locale.US, "%.3f", upper)}]"
            else " [conditional range unavailable]"
            return "$side Initially left / initially right mass ratio: ${String.format(Locale.US, "%.3f", value)}$interval (conditional 95% velocity-error range). " +
                "Horizontal velocity, left: ${velocity(names[0], "pre")} before, ${velocity(names[0], "post")} after px/s; " +
                "right: ${velocity(names[1], "pre")} before, ${velocity(names[1], "post")} after px/s. " +
                "Image scale: 320 x 180 analyzed pixels, not physical distance. " +
                "Assumptions: common image scale, negligible outside impulse, stable camera, and persistent identity. " +
                "Contact and isolation are not verified; physical mass accuracy is unvalidated."
        }

        private fun rmsSummary(timeline: P6RmsTimeline?, provenance: P6MediaProvenance, quality: P6AcousticQuality): String {
            if (timeline == null || timeline.decodedFrameCount == 0L) {
                return "Audio RMS timeline unavailable: no decoded audio samples were retained."
            }
            val waveformBins = timeline.bins
            val bars = if (waveformBins.isEmpty()) "(waveform bins unavailable)" else {
                val glyphs = " ▁▂▃▄▅▆▇█"
                val width = minOf(32, waveformBins.size)
                val timelineStart = waveformBins.minOf { it.startTimeUs }
                val timelineEnd = waveformBins.maxOf { it.endTimeUs }
                val span = (timelineEnd - timelineStart).coerceAtLeast(timeline.binWidthUs)
                buildString {
                    repeat(width) { column ->
                        val left = timelineStart + span * column / width
                        val right = timelineStart + span * (column + 1) / width
                        val inColumn = waveformBins.filter { it.startTimeUs < right && it.endTimeUs > left }
                        val peakBin = inColumn.maxByOrNull { it.rmsFullScale }
                        if (peakBin == null) append('?')
                        else if (timeline.equalMaximumBinCount == 1 && timeline.maximumBin?.startTimeUs == peakBin.startTimeUs) append('^')
                        else {
                            val normalized = (peakBin.rmsFullScale / (timeline.maximumBin?.rmsFullScale ?: 1.0)).coerceIn(0.0, 1.0)
                            append(glyphs[(normalized * (glyphs.lastIndex)).toInt()])
                        }
                    }
                }
            }
            val peak = timeline.maximumBin
            val peakText = when {
                peak == null -> "no strongest bin"
                timeline.equalMaximumBinCount > 1 -> {
                    val intervals = timeline.maximumBins.take(3).joinToString(", ") { "${formatUs(it.startTimeUs)}-${formatUs(it.endTimeUs)}" }
                    "strongest RMS ${String.format(Locale.US, "%.4f", peak.rmsFullScale)} full scale is tied across ${timeline.equalMaximumBinCount} intervals at $intervals${if (timeline.maximumBinsTruncated) " (additional tied intervals omitted)" else ""}"
                }
                else -> "strongest bin ${formatUs(peak.startTimeUs)}-${formatUs(peak.endTimeUs)} RMS ${String.format(Locale.US, "%.4f", peak.rmsFullScale)} full scale (${peak.sampleFrameCount} sample frames${if (peak.partialWindow) ", partial coverage" else ""})"
            }
            val hasGaps = timeline.diagnostics.any { it.contains("PTS_GAP") }
            val partialBins = waveformBins.count { it.partialWindow }
            val coverage = "decoded ${timeline.decodedFrameCount} sample frames from ${timeline.firstSampleTimeUs?.let(::formatUs) ?: "unknown audio time"}; waveform stores ${waveformBins.size} of the 10 ms bins, including $partialBins partial bins${if (timeline.waveformTruncated) " (truncated)" else ""}${if (hasGaps) "; ? marks unobserved time gaps" else ""}"
            val clockNote = if (provenance == P6MediaProvenance.CAMERA2_CAPTURE) {
                "Audio-to-video clock relation is not calibrated for separate capture streams."
            } else {
                "Audio and video share container PTS, but physical source/contact offset remains unresolved."
            }
            val clippingNote = "Clipped fraction: ${String.format(Locale.US, "%.3g", quality.clippedFraction * 100.0)}% of frames have at least one channel sample at or above 0.999 full scale."
            return "Audio RMS waveform (each bar summarizes 10 ms bins; normalized sample full scale, not dB SPL):\n$bars\n$peakText; $coverage. $clippingNote $clockNote Peak amplitude is not an onset, contact, resonance, or source identification."
        }

        private fun structuredSummary(result: P6AnalysisResult): String = buildList {
            result.hypotheses.take(3).forEach { hypothesis ->
                add("Alternative: ${hypothesis.participantTrackIds.joinToString(" ↔ ")} near ${formatUs(hypothesis.lowerTimeUs)}–${formatUs(hypothesis.upperTimeUs)} (image-plane hypothesis)")
            }
            result.measurements.filter { it.value != null }.take(8).forEach { measurement ->
                val interval = if (measurement.lower != null && measurement.upper != null) " [${format(measurement.lower)}, ${format(measurement.upper)}]" else ""
                add("${displayName(measurement.name)}: ${format(requireNotNull(measurement.value))} ${measurement.unit.orEmpty()}$interval (${measurement.status})")
            }
            if (result.withheld.isNotEmpty()) add("Withheld: ${result.withheld.take(4).joinToString()}")
        }.joinToString("\n")

        private fun displayName(value: String): String = value.replace('_', ' ')
        private fun format(value: Double): String = String.format(Locale.US, "%.3g", value)
        private fun formatUs(value: Long): String = String.format(Locale.US, "%.3f s", value / 1_000_000.0)

        private fun productSummary(result: P6AnalysisResult): String = buildList {
            result.measurements.filter { it.name.startsWith("relative_mass_ratio_") && it.value != null }.take(1).forEach { measurement ->
                val interval = if (measurement.lower != null && measurement.upper != null) " [${formatNullable(measurement.lower)}, ${formatNullable(measurement.upper)}]" else ""
                val orientation = measurement.name.removePrefix("relative_mass_ratio_").replace("_over_", " / ")
                add("Experimental mass relationship (conditional): $orientation = ${format(requireNotNull(measurement.value))} : 1$interval. The left body ID is the numerator and the right body ID is the denominator; both are anonymous reconstructed candidates, not semantic object labels. Real-world physical accuracy is UNVALIDATED. ${measurement.reason.orEmpty()}")
            }
            result.measurements.filter { it.name.startsWith("opposing_feature_velocity_change_ratio_") && it.value != null }.take(1).forEach { measurement ->
                val interval = if (measurement.lower != null && measurement.upper != null) " [${formatNullable(measurement.lower)}, ${formatNullable(measurement.upper)}]" else ""
                add("Opposing feature-motion change ratio: ${format(requireNotNull(measurement.value))}$interval. Feature tracks are not established body identities; this is not a physical mass estimate.")
            }
            result.measurements.filter { it.name.startsWith("effective_normal_restitution_") && it.value != null }.take(1).forEach { measurement ->
                val interval = if (measurement.lower != null && measurement.upper != null) " [${formatNullable(measurement.lower)}, ${formatNullable(measurement.upper)}]" else ""
                val bodyId = measurement.name.removePrefix("effective_normal_restitution_")
                add("Experimental image-plane restitution estimate (conditional): $bodyId = ${format(requireNotNull(measurement.value))}$interval. $bodyId is an anonymous reconstructed candidate. This is an effective normal estimate, not a confirmed contact, material property, mass, or impulse. Real-world physical accuracy is UNVALIDATED. ${measurement.reason.orEmpty()}")
            }
            result.acousticCandidates.take(3).forEachIndexed { index, candidate ->
                add("Acoustic event ${index + 1}: ${formatUs(candidate.lowerTimeUs)}-${formatUs(candidate.upperTimeUs)}. Source unresolved.")
            }
            result.modalObservations.take(3).forEach { observation ->
                add("Acoustic modal observation ${observation.observationId}: ${format(observation.frequencyHz)} Hz [${format(observation.lowerFrequencyHz)}, ${format(observation.upperFrequencyHz)}]. Source unresolved; this is not a mass measurement.")
            }
            result.hypotheses.take(3).forEach { hypothesis ->
                val tracks = hypothesis.participantTrackIds.takeIf { it.isNotEmpty() }?.joinToString(" / ") ?: "visual source"
                val description = when {
                    hypothesis.sourceStatus.contains("FEATURE_TRACKLET") -> "Feature tracklets $tracks changed motion"
                    hypothesis.sourceStatus.contains("AUDIO_VISUAL") -> "Audio/visual interaction candidate involving $tracks"
                    else -> "Alternative hypothesis for $tracks"
                }
                val interpretation = if (hypothesis.sourceStatus.contains("FEATURE_TRACKLET")) "Feature tracklets are not physical-body identities." else "This remains an alternative, not confirmed contact."
                add("$description near ${formatUs(hypothesis.lowerTimeUs)}-${formatUs(hypothesis.upperTimeUs)}. $interpretation")
            }
            result.measurements.filter { (it.name == "interaction_time_interval" || it.name == "wall_impact_time_interval") && it.lower != null && it.upper != null }.take(3).forEach { measurement ->
                val label = if (measurement.name == "wall_impact_time_interval") "Wall-impact timing interval" else "Interaction timing interval"
                add("$label: ${formatNullable(measurement.lower)}-${formatNullable(measurement.upper)} s. ${measurement.reason.orEmpty()}")
            }
            result.measurements.filter { it.value != null }.take(8).forEach { measurement ->
                val interval = if (measurement.lower != null && measurement.upper != null) " Fitted interval: ${formatNullable(measurement.lower)}-${formatNullable(measurement.upper)} ${measurement.unit.orEmpty()}." else ""
                add("${productMeasurementName(measurement.name, result.schemaVersion.startsWith("p12_") || result.schemaVersion.startsWith("p22_"))}: ${format(requireNotNull(measurement.value))} ${measurement.unit.orEmpty()}.$interval")
            }
            result.withheld.take(4).forEach { withheld -> add(withheldReason(withheld)) }
        }.joinToString("\n")

        private fun productMeasurementName(value: String, p12BodyCandidate: Boolean): String = when {
            value.startsWith("relative_closing_velocity") -> "Relative closing motion before the event"
            value.startsWith("relative_separation_velocity") -> "Relative separating motion after the event"
            value.startsWith("relative_mass_ratio_") -> "Experimental mass relationship (conditional)"
            value.startsWith("effective_normal_restitution_") -> "Experimental normal restitution estimate (conditional)"
            value.startsWith("wall_impact_delta_velocity_") -> "Wall-impact velocity change (${value.removePrefix("wall_impact_delta_velocity_")})"
            value.startsWith("wall_impact_direction_change_") -> "Wall-impact direction change (${value.removePrefix("wall_impact_direction_change_")})"
            value.startsWith("anonymous_motion_region_velocity_x_") -> "Anonymous-region image velocity x (${value.removePrefix("anonymous_motion_region_velocity_x_")})"
            value.startsWith("anonymous_motion_region_velocity_y_") -> "Anonymous-region image velocity y (${value.removePrefix("anonymous_motion_region_velocity_y_")})"
            value.startsWith("anonymous_motion_region_displacement_") -> "Anonymous-region image displacement (${value.removePrefix("anonymous_motion_region_displacement_")})"
            value == "dominant_motion_region_velocity_x" -> "Dominant-region image velocity x"
            value == "dominant_motion_region_velocity_y" -> "Dominant-region image velocity y"
            value == "dominant_motion_region_displacement" -> "Dominant-region image displacement"
            value.startsWith("direction_change_") -> "Feature direction change (${value.removePrefix("direction_change_")})"
            value.endsWith("_pre_velocity_x") -> if (p12BodyCandidate) "Experimental anonymous-region motion before the event (${value.removeSuffix("_pre_velocity_x")})" else "Feature motion before the event (${value.removeSuffix("_pre_velocity_x")})"
            value.endsWith("_post_velocity_x") -> if (p12BodyCandidate) "Experimental anonymous-region motion after the event (${value.removeSuffix("_post_velocity_x")})" else "Feature motion after the event (${value.removeSuffix("_post_velocity_x")})"
            else -> value.replace('_', ' ')
        }

        private fun withheldReason(value: String): String = when (value) {
            "METRIC_KINEMATICS_WITHHELD_WITHOUT_SCALE" -> "Unavailable: metric velocity requires a known physical scene scale."
            "ABSOLUTE_MASS_NOT_IDENTIFIABLE" -> "Unavailable: absolute mass is not identifiable from this evidence."
            "WALL_IMPACT_IMPULSE_NOT_IDENTIFIABLE" -> "Unavailable: impact impulse is not identifiable without independent mass and metric calibration."
            "ABSOLUTE_FORCE_NOT_IDENTIFIABLE" -> "Unavailable: force is not identifiable from this evidence."
            "ABSOLUTE_ENERGY_NOT_IDENTIFIABLE" -> "Unavailable: absolute energy is not identifiable from this evidence."
            "MATERIAL_IDENTITY_NOT_INFERRED" -> "Unavailable: material identity was not inferred."
            "CALIBRATED_EVENT_PROBABILITY_NOT_AVAILABLE" -> "Unavailable: no calibrated event probability is available."
            "IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT" -> "Image motion unavailable: sampled decoded frames are near black, so apparent feature motion cannot be separated from image noise."
            else -> "Unavailable: ${value.replace('_', ' ').lowercase(Locale.US)}."
        }

        private fun formatNullable(value: Double?): String = value?.let { format(it) } ?: "unknown"
    }
}

/**
 * Bounded presentation retention only. Candidate ordering is the assembler's
 * existing deterministic evidence score; retaining a candidate neither
 * validates it nor selects it as a body, object, contact, or physical result.
 */
internal data class P6AnonymousMotionRetention(
    val candidates: List<P23AnonymousMotionCandidate>,
    val truncated: Boolean,
)

internal fun retainAnonymousMotionHypotheses(
    candidates: List<P23AnonymousMotionCandidate>,
    maximumCandidates: Int = 16,
): P6AnonymousMotionRetention {
    require(maximumCandidates >= 2) { "competing anonymous hypotheses require a bound of at least two" }
    return P6AnonymousMotionRetention(
        candidates = candidates.take(maximumCandidates),
        truncated = candidates.size > maximumCandidates,
    )
}

/** P6 product boundary: integrity admission, bounded observations, conservative fusion, persistence. */
class P6ProductSubmitController(
    private val audioReader: P6AudioEvidenceReader = P6AudioEvidenceReader(),
    private val acousticAnalyzer: BoundedAcousticAnalyzer = BoundedAcousticAnalyzer(),
    private val modalAnalyzer: P6ModalObservationAnalyzer = P6ModalObservationAnalyzer(),
    private val visualAcousticModalFusion: P6VisualAcousticModalFusion = P6VisualAcousticModalFusion(),
    private val fusion: P6AudioVisualFusion = P6AudioVisualFusion(),
    private val visualProbe: P6VisualMotionProbe = P6VisualMotionProbe(),
    private val visualActivitySampler: P7BoundedVisualActivitySampler = P7BoundedVisualActivitySampler(),
    private val twoPassPlanner: P7BoundedTwoPassPlanner = P7BoundedTwoPassPlanner(),
    private val visualTrackletExtractor: P7BoundedVisualTrackletExtractor = P7BoundedVisualTrackletExtractor(),
    private val measurementEngine: P7IdentifiableMeasurementEngine = P7IdentifiableMeasurementEngine(),
    private val bodyTrackExtractor: P12BoundedBodyTrackExtractor = P12BoundedBodyTrackExtractor(),
    private val relativeMassEngine: P12RelativeMassEngine = P12RelativeMassEngine(),
    private val wallImpactEngine: P22WallImpactEngine = P22WallImpactEngine(),
    private val dominantMotionExtractor: P23FullClipMotionExtractor = P23FullClipMotionExtractor(),
    private val store: P6AnalysisStore = P6AnalysisStore(),
) {
    fun submit(sessionDirectory: File): P6ProductPresentation {
        val admitted = admit(sessionDirectory) ?: return P6ProductPresentation(
            "Media or session integrity invalid",
            "The original media was preserved, but its local session evidence did not pass integrity admission.",
            false,
        )
        val (files, manifest) = admitted
        val source = manifest.artifacts.firstOrNull { it.artifactId == manifest.video.artifactId }
            ?: return P6ProductPresentation("Media or session integrity invalid", "The original media was preserved, but the video artifact reference is absent.", false)
        val mediaFile = IntegrityVerifier.resolveRelative(sessionDirectory, source.relativePath)
            ?: return P6ProductPresentation("Media or session integrity invalid", "The original media was preserved, but its artifact path is unsafe.", false)
        val audio = audioReader.read(sessionDirectory, manifest)
        val acoustic = runCatching { acousticAnalyzer.analyzeWithRmsTimeline(audio.chunks) }.getOrElse { failure ->
            P6AcousticAnalysis(
                P6AcousticQuality(null, null, 0, 0, 0.0, null, listOf("AUDIO_DECODING_FAILED: ${failure.javaClass.simpleName}")),
                emptyList(), P6RmsTimelineAccumulator().finish(),
            )
        }
        val quality = acoustic.quality
        val candidates = acoustic.transients
        val rmsTimeline = acoustic.rmsTimeline
        // The reader creates a fresh streaming sequence per traversal. This bounded second pass
        // avoids retaining decoded PCM in memory and cannot alter transient/event timing.
        val modal = runCatching { modalAnalyzer.analyze(audio.chunks) }.getOrElse { failure ->
            P6ModalAnalysis(emptyList(), listOf("MODAL_AUDIO_ANALYSIS_FAILED:${failure.javaClass.simpleName}"))
        }
        val provenance = P6MediaProvenance.valueOf(manifest.mediaProvenance.name)
        val visualScan = runCatching { visualActivitySampler.scan(mediaFile) }.getOrDefault(
            P7VisualScanResult(null, emptyList(), P7VisualSignalStatus.UNASSESSED, null, 0),
        )
        if (visualScan.signalStatus == P7VisualSignalStatus.NEAR_BLACK_UNINFORMATIVE) {
            val audioOnly = fusion.fuse(provenance, quality, candidates, emptyList())
            val result = audioOnly.copy(
                measurements = audioOnly.measurements + modal.asMeasurements(),
                modalObservations = modal.observations,
                rmsTimeline = rmsTimeline,
                withheld = (listOf("IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT") + audioOnly.withheld +
                    if (modal.observations.isNotEmpty()) listOf("MODAL_MASS_NOT_IDENTIFIABLE_WITHOUT_INDEPENDENT_STIFFNESS_SOURCE_AND_SCALE") else emptyList()).distinct(),
                diagnostics = audioOnly.diagnostics + listOf(
                    "P7_NEAR_BLACK_IMAGE_MOTION_REFUSAL_MAX_P99_CODE=${visualScan.maximumLumaP99Code}",
                    "P7_NEAR_BLACK_IMAGE_MOTION_REFUSAL_ASSESSED_FRAMES=${visualScan.assessedFrameCount}",
                    "P7_NEAR_BLACK_IMAGE_MOTION_REFUSAL_THRESHOLD_P99_CODE=${P7NearBlackScreen.MAXIMUM_UNINFORMATIVE_P99_CODE}",
                ) + modal.diagnostics + audio.diagnostics,
            )
            return runCatching { store.persist(files, manifest, result).presentation }.getOrElse { failure ->
                P6ProductPresentation(
                    "Analysis stopped safely",
                    "Observations were not presented because the local result could not be integrity-persisted (${failure.javaClass.simpleName}).",
                    false,
                )
            }
        }
        // Audio can nominate event times, but it must not change which video frames or tracks
        // are observed. The video-only scan supplies the bounded visual windows for both paths.
        val p12Windows = twoPassPlanner.planVisualOnly(visualScan.durationUs, visualScan.candidates)
        val p12Reconstruction = if (p12Windows.isEmpty()) null else runCatching { bodyTrackExtractor.extract(mediaFile, p12Windows) }.getOrNull()
        val visualModal = p12Reconstruction?.let { reconstruction ->
            visualAcousticModalFusion.analyze(
                reconstruction.tracks,
                modal.observations,
                manifest.mediaProvenance == SessionMediaProvenance.IMPORTED_MEDIA,
            )
        } ?: P6VisualAcousticModalAnalysis(
            emptyList(), emptyList(), listOf("NO_BODY_RECONSTRUCTION_FOR_VISUAL_MODAL_SCREEN"),
        )
        val p12Temporal = p12Reconstruction?.takeIf { it.tracks.isNotEmpty() }?.let {
            val comparableAudioTemporal = if (manifest.mediaProvenance == SessionMediaProvenance.IMPORTED_MEDIA) candidates.map { candidate ->
                P7TemporalCandidate(candidate.candidateId, candidate.lowerTimeUs, candidate.upperTimeUs, candidate.candidateId, candidate.relativeSupport, candidate.diagnostics, -150_000L, 150_000L)
            } else emptyList()
            comparableAudioTemporal + visualScan.candidates.map { visualCandidate ->
                P7TemporalCandidate(visualCandidate.candidateId, (visualCandidate.centerTimeUs - 150_000L).coerceAtLeast(0L), visualCandidate.centerTimeUs + 150_000L, null, 0.0, visualCandidate.diagnostics)
            }
        }.orEmpty()
        val p12VisualChange = p12Reconstruction?.let { P12VisualChangeLocator.locate(it.tracks) }
        // A decoded visual change is the mass model's timing evidence. A delayed tone remains
        // an acoustic observation; it cannot move this image-space event or alter fitted slopes.
        val foregroundSelected = p12Reconstruction?.diagnostics?.contains("P12_TEMPORAL_FOREGROUND_RECONSTRUCTION_SELECTED") == true
        val p12MassTemporal = p12VisualChange?.let(::listOf) ?: if (foregroundSelected) emptyList() else p12Temporal
        val p12 = p12Reconstruction?.takeIf { it.tracks.isNotEmpty() }?.let { reconstruction ->
            // Separate Camera2 PCM does not share a measured clock mapping with encoded video.
            // Do not transport that audio nomination into P12; visual nominations remain eligible
            // with their own, explicitly video-only timing provenance.
            val analysis = relativeMassEngine.analyze(
                P12RelativeMassInput(
                    tracks = reconstruction.tracks,
                    temporalCandidates = p12MassTemporal,
                    stationaryCameraSupported = reconstruction.stationaryCameraSupported,
                    audioVideoClockComparable = manifest.mediaProvenance == SessionMediaProvenance.IMPORTED_MEDIA,
                ),
            )
            P6AnalysisResult(
                schemaVersion = "p12_body_mass_analysis_1.0.0",
                provenance = provenance,
                acousticQuality = quality,
                acousticCandidates = candidates,
                hypotheses = analysis.hypotheses,
                measurements = analysis.measurements,
                trajectories = reconstruction.tracks.map { track ->
                    P6Trajectory(track.bodyId, "IMAGE_PIXELS", track.samples.map { sample ->
                        P6TrajectorySample(sample.presentationTimeUs, sample.centerXPx, sample.centerYPx, sample.localizationRadiusPx, true)
                    }, listOf("P12_MOTION_REGION_BODY_CANDIDATE", "IDENTITY_${track.identityStatus}") + track.diagnostics)
                },
                withheld = listOf("ABSOLUTE_MASS_NOT_IDENTIFIABLE", "METRIC_KINEMATICS_WITHHELD_WITHOUT_SCALE", "ISOLATION_UNVERIFIED_EXTERNAL_IMPULSE_UNBOUNDED", "P12_EXPERIMENTAL_VALIDATION_PENDING"),
                diagnostics = reconstruction.diagnostics + p12VisualChange?.diagnostics.orEmpty() + analysis.diagnostics +
                    (if (foregroundSelected && reconstruction.tracks.any { it.identityStatus == P12BodyIdentityStatus.AMBIGUOUS_ASSOCIATION }) listOf("P12_IDENTITY_ASSOCIATION_AMBIGUOUS") else emptyList()) +
                    (if (foregroundSelected && p12VisualChange == null) listOf("P12_VISUAL_MOTION_CHANGE_NOT_RESOLVED") else emptyList()) +
                    (if (foregroundSelected && reconstruction.tracks.size > 2) listOf("THIRD_BODY_OR_EXTRA_MOTION_REGION_UNRESOLVED") else emptyList()) +
                    listOf("P12_RECONSTRUCTED_TRACK_COUNT=${reconstruction.tracks.size}") +
                    reconstruction.tracks.map { track ->
                        "P12_TRACK_SUMMARY=${track.bodyId}:${track.identityStatus}:${track.samples.size}:${track.samples.firstOrNull()?.presentationTimeUs}/${track.samples.lastOrNull()?.presentationTimeUs}"
                    },
            )
        }
        val p22 = p12Reconstruction?.takeIf { it.tracks.isNotEmpty() }?.let { reconstruction ->
            val analysis = wallImpactEngine.analyze(
                P22WallImpactInput(
                    tracks = reconstruction.tracks,
                    temporalCandidates = p12Temporal,
                    stationaryCameraSupported = reconstruction.stationaryCameraSupported,
                    audioVideoClockComparable = manifest.mediaProvenance == SessionMediaProvenance.IMPORTED_MEDIA,
                ),
            )
            P6AnalysisResult(
                schemaVersion = "p22_wall_impact_analysis_1.0.0",
                provenance = provenance,
                acousticQuality = quality,
                acousticCandidates = candidates,
                hypotheses = analysis.hypotheses,
                measurements = analysis.measurements,
                trajectories = reconstruction.tracks.map { track ->
                    P6Trajectory(track.bodyId, "IMAGE_PIXELS", track.samples.map { sample ->
                        P6TrajectorySample(sample.presentationTimeUs, sample.centerXPx, sample.centerYPx, sample.localizationRadiusPx, true)
                    }, listOf("P12_MOTION_REGION_BODY_CANDIDATE", "IDENTITY_${track.identityStatus}") + track.diagnostics)
                },
                withheld = listOf("ABSOLUTE_MASS_NOT_IDENTIFIABLE", "WALL_IMPACT_IMPULSE_NOT_IDENTIFIABLE", "METRIC_KINEMATICS_WITHHELD_WITHOUT_SCALE", "P22_EXPERIMENTAL_VALIDATION_PENDING"),
                diagnostics = reconstruction.diagnostics + analysis.diagnostics +
                    listOf("P22_RECONSTRUCTED_TRACK_COUNT=${reconstruction.tracks.size}") +
                    reconstruction.tracks.map { track ->
                        "P22_TRACK_SUMMARY=${track.bodyId}:${track.identityStatus}:${track.samples.size}:${track.samples.firstOrNull()?.presentationTimeUs}/${track.samples.lastOrNull()?.presentationTimeUs}"
                    },
            )
        }
        // P23 is a Level-A fallback for Camera2 captures only. It does not alter P12/P22's
        // body/contact gates and cannot replace an admitted mass or wall-impact result.
        val p23Motion = if (manifest.mediaProvenance == SessionMediaProvenance.CAMERA2_CAPTURE) {
            runCatching { dominantMotionExtractor.extract(mediaFile) }.getOrElse { failure ->
                P23DominantMotionResult(null, null, null, null, listOf("P23_MOTION_EXTRACTION_FAILED:${failure.javaClass.simpleName}"))
            }
        } else {
            null
        }
        val p23 = p23Motion?.let { motion -> motion.track?.let { track ->
            val x = requireNotNull(motion.velocityX)
            val y = requireNotNull(motion.velocityY)
            P6AnalysisResult(
                schemaVersion = "p26_temporally_associated_image_motion_1.0.0",
                provenance = provenance,
                acousticQuality = quality,
                acousticCandidates = candidates,
                hypotheses = emptyList(),
                measurements = listOf(
                    P6Measurement("dominant_motion_region_velocity_x", x.velocityPxPerSecond, "px/s", x.lower, x.upper, "WEAKLY_IDENTIFIABLE", "PTS-weighted fit to an anonymous dominant coherent feature region after a local background-flow comparison; not a physical-body velocity.", listOf(track.trackId)),
                    P6Measurement("dominant_motion_region_velocity_y", y.velocityPxPerSecond, "px/s", y.lower, y.upper, "WEAKLY_IDENTIFIABLE", "PTS-weighted fit to an anonymous dominant coherent feature region after a local background-flow comparison; not a physical-body velocity.", listOf(track.trackId)),
                    P6Measurement("dominant_motion_region_displacement", motion.displacementPx, "px", null, null, "DIRECTLY_OBSERVED", "Polyline displacement of retained PTS-indexed image-region centers; it is not metric distance.", listOf(track.trackId)),
                ),
                trajectories = listOf(P6Trajectory(track.trackId, "IMAGE_PIXELS", track.samples.map { sample ->
                    P6TrajectorySample(sample.presentationTimeUs, sample.centerXPx, sample.centerYPx, sample.localizationRadiusPx, true)
                }, listOf("P23_DOMINANT_COHERENT_FEATURE_REGION_NOT_PHYSICAL_BODY") + track.diagnostics)),
                withheld = listOf("ABSOLUTE_MASS_NOT_IDENTIFIABLE", "WALL_IMPACT_IMPULSE_NOT_IDENTIFIABLE", "METRIC_KINEMATICS_WITHHELD_WITHOUT_SCALE", "P23_CONTACT_AND_RESTITUTION_WITHHELD"),
                diagnostics = motion.diagnostics + track.diagnostics + listOf("P26_RETAINED_TRACK=${track.trackId}:${track.samples.size}"),
            )
        } }
        // The P26 stage audit showed that a late static background region can win a global
        // support-times-displacement score while an earlier visible foreground hypothesis is
        // still independently eligible. Preserve the bounded candidate set rather than
        // allowing that score to delete alternatives. This is not a body-selection rule.
        val p24 = p23Motion?.let { motion ->
            val retained = retainAnonymousMotionHypotheses(motion.anonymousCandidates)
            retained.takeIf { it.candidates.size >= 2 }?.let { hypotheses ->
            P6AnalysisResult(
                schemaVersion = "p27_bounded_anonymous_image_motion_hypotheses_1.0.0",
                provenance = provenance,
                acousticQuality = quality,
                acousticCandidates = candidates,
                hypotheses = emptyList(),
                measurements = hypotheses.candidates.flatMap { candidate ->
                    val id = candidate.track.trackId
                    listOf(
                        P6Measurement("anonymous_motion_region_velocity_x_$id", candidate.velocityX.velocityPxPerSecond, "px/s", candidate.velocityX.lower, candidate.velocityX.upper, "WEAKLY_IDENTIFIABLE", "PTS-weighted fit to an anonymous coherent residual-image region after local background-flow comparison; not a physical-body velocity.", listOf(id)),
                        P6Measurement("anonymous_motion_region_velocity_y_$id", candidate.velocityY.velocityPxPerSecond, "px/s", candidate.velocityY.lower, candidate.velocityY.upper, "WEAKLY_IDENTIFIABLE", "PTS-weighted fit to an anonymous coherent residual-image region after local background-flow comparison; not a physical-body velocity.", listOf(id)),
                        P6Measurement("anonymous_motion_region_displacement_$id", candidate.displacementPx, "px", null, null, "DIRECTLY_OBSERVED", "Polyline displacement of one retained PTS-indexed image-region hypothesis; it is not metric distance.", listOf(id)),
                    )
                },
                trajectories = hypotheses.candidates.map { candidate ->
                    val track = candidate.track
                    P6Trajectory(track.trackId, "IMAGE_PIXELS", track.samples.map { sample ->
                        P6TrajectorySample(sample.presentationTimeUs, sample.centerXPx, sample.centerYPx, sample.localizationRadiusPx, true)
                    }, listOf("P24_ANONYMOUS_COHERENT_IMAGE_REGION_NOT_PHYSICAL_BODY") + track.diagnostics)
                },
                withheld = listOf("ABSOLUTE_MASS_NOT_IDENTIFIABLE", "WALL_IMPACT_IMPULSE_NOT_IDENTIFIABLE", "METRIC_KINEMATICS_WITHHELD_WITHOUT_SCALE", "P26_CONTACT_AND_RESTITUTION_WITHHELD", "P26_PHYSICAL_BODY_IDENTITY_UNRESOLVED"),
                diagnostics = motion.diagnostics + listOf(
                    "P27_BOUNDED_ANONYMOUS_CANDIDATE_RETENTION=${hypotheses.candidates.size}/${motion.anonymousCandidates.size}",
                    "P27_GLOBAL_DOMINANT_SCORE_NOT_USED_FOR_PHYSICAL_BODY_SELECTION",
                ) + (if (hypotheses.truncated) listOf("P27_ANONYMOUS_CANDIDATE_RETENTION_TRUNCATED") else emptyList()) + hypotheses.candidates.flatMap { candidate ->
                    candidate.track.diagnostics + "P26_RETAINED_CANDIDATE=${candidate.track.trackId}:${candidate.track.samples.size}"
                },
            )
            }
        }
        val visual = if (manifest.mediaProvenance == SessionMediaProvenance.IMPORTED_MEDIA) {
            runCatching { visualProbe.observe(mediaFile, candidates) }.getOrElse { emptyList() }
        } else {
            emptyList()
        }
        val p7 = if (manifest.mediaProvenance == SessionMediaProvenance.IMPORTED_MEDIA) {
            val windows = twoPassPlanner.planVisualOnly(visualScan.durationUs, visualScan.candidates)
            val tracklets = runCatching { visualTrackletExtractor.extract(mediaFile, windows) }.getOrElse { emptyList() }
            val temporal = candidates.map { candidate ->
                P7TemporalCandidate(candidate.candidateId, candidate.lowerTimeUs, candidate.upperTimeUs, candidate.candidateId, candidate.relativeSupport, candidate.diagnostics, -150_000L, 150_000L)
            } + visualScan.candidates.filter { visualCandidate -> candidates.none { acoustic -> kotlin.math.abs(acoustic.centerTimeUs - visualCandidate.centerTimeUs) <= 250_000L } }.map { visualCandidate ->
                P7TemporalCandidate(
                    candidateId = visualCandidate.candidateId,
                    lowerTimeUs = (visualCandidate.centerTimeUs - 150_000L).coerceAtLeast(0L),
                    upperTimeUs = visualCandidate.centerTimeUs + 150_000L,
                    acousticCandidateId = null,
                    audioSupport = 0.0,
                    diagnostics = visualCandidate.diagnostics,
                )
            }
            if (tracklets.isNotEmpty() && temporal.isNotEmpty()) measurementEngine.analyze(
                P7AnalysisInput(
                    provenance = provenance,
                    acousticQuality = quality,
                    acousticCandidates = candidates,
                    temporalCandidates = temporal,
                    observations = tracklets,
                ),
            ).copy(diagnostics = listOf("P7_BOUNDED_TWO_PASS_IMPORTED_VIDEO_TRACKLETS") + windows.flatMap { it.diagnostics }) else null
        } else {
            null
        }
        // P12 must not replace the established P7/Tier-1 presentation merely because its new,
        // stricter body-level model withheld a ratio. A retained P12 ratio is authoritative for
        // this candidate; otherwise retain the prior product result and preserve the P12 refusal
        // diagnostic in the durable trace.
        val p12Admitted = p12?.takeIf { result ->
            result.measurements.any { it.name.startsWith("relative_mass_ratio_") && it.value != null }
        }
        // Unlike a two-body ratio, one-body pre/post kinematics remain useful even when the
        // conditional restitution gate refuses. Retain those partial observations rather than
        // discarding them behind the older feature-tracklet fallback.
        val p22Retained = p22?.takeIf { result ->
            result.measurements.any { it.name.endsWith("_pre_velocity_x") && it.value != null }
        }
        val p24Retained = p24?.takeIf { result -> result.measurements.any { it.name.startsWith("anonymous_motion_region_velocity_x_") && it.value != null } }
        val p23Retained = p23?.takeIf { result -> result.measurements.any { it.name == "dominant_motion_region_velocity_x" && it.value != null } }
        val fused = p12Admitted ?: p22Retained ?: p24Retained ?: p23Retained ?: p7 ?: fusion.fuse(provenance, quality, candidates, visual)
        val modalMeasurements = modal.asMeasurements() + visualModal.asMeasurements()
        val result = fused.copy(
            measurements = fused.measurements + modalMeasurements,
            modalObservations = modal.observations,
            visualOscillationObservations = visualModal.visualObservations,
            modalCompatibilities = visualModal.compatibilities,
            rmsTimeline = rmsTimeline,
            withheld = (fused.withheld + if (modal.observations.isNotEmpty()) listOf("MODAL_MASS_NOT_IDENTIFIABLE_WITHOUT_INDEPENDENT_STIFFNESS_SOURCE_AND_SCALE") else emptyList()).distinct(),
            diagnostics = fused.diagnostics + listOf("P7_P12_VISUAL_WINDOWS_AUDIO_INDEPENDENT") + p12.orEmptyDiagnostics() + p22.orEmptyDiagnostics() + p23.orEmptyDiagnostics() + p24.orEmptyDiagnostics() + p23Motion?.diagnostics.orEmpty() + modal.diagnostics + visualModal.diagnostics + audio.diagnostics + when (manifest.mediaProvenance) {
                SessionMediaProvenance.CAMERA2_CAPTURE -> "SEPARATE_CAPTURE_AUDIO_VIDEO_CLOCKS_NOT_FUSED"
                SessionMediaProvenance.IMPORTED_MEDIA -> "CONTAINER_AUDIO_VIDEO_PTS_SHARED_BUT_PHYSICAL_OFFSET_UNRESOLVED"
            },
        )
        return runCatching { store.persist(files, manifest, result).presentation }.getOrElse { failure ->
            P6ProductPresentation(
                "Analysis stopped safely",
                "Observations were not presented because the local result could not be integrity-persisted (${failure.javaClass.simpleName}).",
                false,
            )
        }
    }

    companion object {
        fun restoreLatest(sessionsRoot: File): P6ProductPresentation? = P6AnalysisStore().restoreLatest(sessionsRoot)
    }

    private fun admit(sessionDirectory: File): Pair<SessionFiles, org.framechanics.app.contract.SessionManifest>? = runCatching {
        val manifestFile = File(sessionDirectory, SessionStore.MANIFEST_FILE)
        val manifest = ManifestJsonCodec.decode(manifestFile.readText())
        require(manifest.lifecycleState == SessionLifecycleState.FINALIZED)
        require(sessionDirectory.canonicalFile.parentFile == requireNotNull(sessionDirectory.parentFile).canonicalFile)
        val files = SessionFiles(sessionDirectory, File(sessionDirectory, "raw"), File(sessionDirectory, "metadata"), manifestFile)
        require(SessionStore.hasSafeManifestBinding(manifest, files))
        val sessionStore = SessionStore(requireNotNull(sessionDirectory.parentFile))
        require(sessionStore.verify(manifest, files).all { it.status == IntegrityCheckStatus.VERIFIED })
        files to manifest
    }.getOrNull()

    private fun P6AnalysisResult?.orEmptyDiagnostics(): List<String> = this?.diagnostics.orEmpty()
}
