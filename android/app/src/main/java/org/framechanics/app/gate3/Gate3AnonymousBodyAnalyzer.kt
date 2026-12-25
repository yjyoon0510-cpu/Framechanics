package org.framechanics.app.gate3

import org.framechanics.app.gate3.contract.AnonymousBodyObservationProduct
import org.framechanics.app.gate3.contract.DecodedFrameObservation
import org.framechanics.app.gate3.contract.Gate3AnalysisConfiguration
import org.framechanics.app.gate3.contract.Gate3Diagnostic
import org.framechanics.app.gate3.contract.Gate3Performance
import org.framechanics.app.gate3.contract.Gate3ProductJsonCodec
import org.framechanics.app.gate3.contract.Gate3SourceRef
import org.framechanics.app.gate3.contract.Gate3ValidationStatus
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.ObservationQualityLevel
import org.framechanics.app.gate3.hypothesis.AnonymousBodyHypothesisEngine
import org.framechanics.app.gate3.ingest.Gate3SourceAdmission
import org.framechanics.app.gate3.ingest.Gate3SourceFailure
import org.framechanics.app.gate3.ingest.Gate3SourceReader
import org.framechanics.app.gate3.media.AndroidIncrementalVideoDecoder
import org.framechanics.app.gate3.media.ExactPresentationTimeMatcher
import org.framechanics.app.gate3.media.IncrementalVideoDecoder
import org.framechanics.app.gate3.motion.MotionEvidenceBuilder
import org.framechanics.app.gate3.storage.Gate3DerivedRun
import org.framechanics.app.gate3.storage.Gate3DerivedStore
import org.framechanics.app.gate3.visual.SparseFeatureTracker
import org.framechanics.app.gate3.visual.TrackingFrameInput
import org.framechanics.app.gate3.visual.blurScore
import org.framechanics.app.storage.IntegrityVerifier
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Gate3AnalysisFailureCode {
    SOURCE_REJECTED,
    DERIVED_STORAGE_FAILED,
    VIDEO_DECODE_FAILED,
    VISUAL_ANALYSIS_FAILED,
    PRODUCT_WRITE_FAILED,
}

data class Gate3AnalysisFailure(
    val code: Gate3AnalysisFailureCode,
    val message: String,
    val sourceFailure: Gate3SourceFailure? = null,
    val derivedRunDirectory: File? = null,
)

sealed class Gate3AnalysisResult {
    data class Success(
        val run: Gate3DerivedRun,
        val productFile: File,
        val product: AnonymousBodyObservationProduct,
    ) : Gate3AnalysisResult()

    data class Failure(val failure: Gate3AnalysisFailure) : Gate3AnalysisResult()
}

/**
 * Gate 3 orchestration only: decoded visual observations, sparse tracklets, motion evidence, and
 * anonymous body/identity hypotheses. It deliberately does not infer events, contacts, or physics.
 */
class Gate3AnonymousBodyAnalyzer(
    private val derivedStore: Gate3DerivedStore,
    private val decoder: IncrementalVideoDecoder = AndroidIncrementalVideoDecoder(),
    private val configuration: Gate3AnalysisConfiguration = defaultConfiguration(),
) {
    fun analyze(gate1SessionDirectory: File, gate2RunDirectory: File): Gate3AnalysisResult {
        val source = when (val admission = Gate3SourceReader.admit(gate1SessionDirectory, gate2RunDirectory)) {
            is Gate3SourceAdmission.Accepted -> admission.source
            is Gate3SourceAdmission.Rejected -> return Gate3AnalysisResult.Failure(
                Gate3AnalysisFailure(
                    Gate3AnalysisFailureCode.SOURCE_REJECTED,
                    admission.failure.message,
                    sourceFailure = admission.failure,
                ),
            )
        }
        val run = try {
            derivedStore.createRun(
                gate1SessionDirectory,
                gate2RunDirectory,
                source.gate1.manifest.sessionId,
            )
        } catch (error: Throwable) {
            return failure(Gate3AnalysisFailureCode.DERIVED_STORAGE_FAILED, error)
        }

        val startNanos = System.nanoTime()
        val runtime = Runtime.getRuntime()
        var maximumObservedHeap = usedHeap(runtime)
        val matcher = ExactPresentationTimeMatcher(source.videoSamples)
        val frames = mutableListOf<DecodedFrameObservation>()
        val tracker = SparseFeatureTracker(configuration)
        val trackingSession = tracker.newStreamingSession()
        // One extra output allowance lets the codec emit its EOS marker when the indexed sample
        // count is exact; decoded frames remain bounded by the actual stream.
        val maximumFrames = (source.videoSamples.size.toLong() + 1L)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(1)
        val decodeSummary = try {
            decoder.decode(source.videoFile, maximumFrames) { decoded ->
                val analysisScale = min(
                    1.0,
                    min(
                        configuration.maximumAnalysisWidthPx.toDouble() / decoded.gray.width,
                        configuration.maximumAnalysisHeightPx.toDouble() / decoded.gray.height,
                    ),
                )
                val analysisWidth = max(1, (decoded.gray.width * analysisScale).roundToInt())
                val analysisHeight = max(1, (decoded.gray.height * analysisScale).roundToInt())
                val analysisGray = decoded.gray.downsample(analysisWidth, analysisHeight)
                val identity = matcher.match(decoded.presentationTimeUs)
                val blur = blurScore(analysisGray)
                val qualityFlags = buildList {
                    if (identity.status != org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus.EXACT_PTS_UNIQUE) {
                        add("DECODED_SAMPLE_IDENTITY_${identity.status.name}")
                    }
                    if (blur < MINIMUM_GOOD_BLUR_SCORE) add("LOW_SPATIAL_DETAIL_OR_BLUR")
                    if (source.gate2Index.camera?.rollingShutterSkewMaxNanos != null) {
                        add("ROLLING_SHUTTER_REPORTED_BUT_NOT_CORRECTED")
                    }
                    if (!source.gate2Index.cameraMp4Association.candidates.any()) {
                        add("NO_CAMERA_TO_MP4_SAMPLE_ASSOCIATION")
                    }
                }
                val observation = DecodedFrameObservation(
                    decodedFrameId = "decoded_frame_${decoded.decoderSequenceIndex.toString().padStart(6, '0')}",
                    decoderSequenceIndex = decoded.decoderSequenceIndex,
                    decoderPresentationTimeUs = decoded.presentationTimeUs,
                    gate2SampleIds = identity.gate2SampleIds,
                    sampleIdentityStatus = identity.status,
                    sourceWidthPx = decoded.sourceWidthPx,
                    sourceHeightPx = decoded.sourceHeightPx,
                    analysisWidthPx = analysisWidth,
                    analysisHeightPx = analysisHeight,
                    sourceToAnalysisScaleX = analysisWidth.toDouble() / decoded.sourceWidthPx,
                    sourceToAnalysisScaleY = analysisHeight.toDouble() / decoded.sourceHeightPx,
                    qualityLevel = when {
                        identity.gate2SampleIds.isEmpty() -> ObservationQualityLevel.POOR
                        blur < MINIMUM_POOR_BLUR_SCORE -> ObservationQualityLevel.POOR
                        blur < MINIMUM_GOOD_BLUR_SCORE -> ObservationQualityLevel.DEGRADED
                        else -> ObservationQualityLevel.GOOD
                    },
                    blurScore = blur,
                    qualityFlags = qualityFlags,
                )
                frames += observation
                trackingSession.accept(TrackingFrameInput(observation, analysisGray))
                maximumObservedHeap = max(maximumObservedHeap, usedHeap(runtime))
            }
        } catch (error: Throwable) {
            return failure(Gate3AnalysisFailureCode.VIDEO_DECODE_FAILED, error, run.runDirectory)
        }
        val tracking = try {
            trackingSession.finish()
        } catch (error: Throwable) {
            return failure(Gate3AnalysisFailureCode.VISUAL_ANALYSIS_FAILED, error, run.runDirectory)
        }
        if (frames.isEmpty()) {
            return failure(
                Gate3AnalysisFailureCode.VIDEO_DECODE_FAILED,
                IllegalStateException("Decoder produced no visual frames"),
                run.runDirectory,
            )
        }

        val featureArtifact = try {
            val videoArtifactId = requireNotNull(source.gate1.manifest.video.artifactId)
            val writer = derivedStore.openJsonLines(
                run,
                "feature_observations.jsonl",
                "derived_gate3_feature_observations",
                listOf(videoArtifactId, source.gate2Index.video!!.samplesArtifact.artifactId),
            )
            tracking.featureObservations.forEach {
                writer.write(Gate3ProductJsonCodec.featureObservationToJson(it))
            }
            writer.finish()
        } catch (error: Throwable) {
            return failure(Gate3AnalysisFailureCode.DERIVED_STORAGE_FAILED, error, run.runDirectory)
        }

        val motion = try {
            MotionEvidenceBuilder().build(frames, tracking.links)
        } catch (error: Throwable) {
            return failure(Gate3AnalysisFailureCode.VISUAL_ANALYSIS_FAILED, error, run.runDirectory)
        }
        val bodies = try {
            AnonymousBodyHypothesisEngine(configuration).build(frames, motion.motionGroups, tracking.tracklets)
        } catch (error: Throwable) {
            return failure(Gate3AnalysisFailureCode.VISUAL_ANALYSIS_FAILED, error, run.runDirectory)
        }
        maximumObservedHeap = max(maximumObservedHeap, usedHeap(runtime))

        val diagnostics = buildDiagnostics(
            frames,
            decodeSummary.reachedEndOfStream,
            motion.globalMotion,
            tracking,
            bodies,
        )
        val video = requireNotNull(source.gate2Index.video)
        val association = source.gate2Index.cameraMp4Association
        val product = AnonymousBodyObservationProduct(
            source = Gate3SourceRef(
                sessionId = source.gate1.manifest.sessionId,
                gate1ManifestSha256 = source.gate1.manifestSha256,
                gate2ObservationIndexSha256 = source.gate2ObservationIndexSha256,
                gate2SchemaName = source.gate2Index.schemaName,
                gate2SchemaVersion = source.gate2Index.schemaVersion,
                gate2AlgorithmId = source.gate2Index.algorithmId,
                gate2AlgorithmVersion = source.gate2Index.algorithmVersion,
                gate2VideoStreamId = video.streamId,
                gate2VideoArtifactSha256 = IntegrityVerifier.sha256(source.videoFile),
                cameraMp4AssociationStatus = association.status.name,
                cameraMp4AssociationIdentifiability = association.identifiability.name,
                cameraMp4MappingApplied = false,
            ),
            configuration = configuration,
            decodedFrames = frames,
            featureObservationsArtifact = featureArtifact,
            tracklets = tracking.tracklets,
            globalMotion = motion.globalMotion,
            motionGroups = motion.motionGroups,
            bodyHypotheses = bodies.bodies,
            identityLinkCandidates = bodies.identityLinks,
            globalIdentityHypotheses = bodies.globalIdentityHypotheses,
            identityWeightSemantics = Gate3WeightSemantics.RELATIVE_SCORE,
            bodyCountMinimum = bodies.bodyCountMinimum,
            bodyCountMaximum = bodies.bodyCountMaximum,
            bodyCountIdentifiability = bodies.bodyCountIdentifiability,
            pruningDiagnostics = bodies.pruningDiagnostics,
            diagnostics = diagnostics,
            performance = Gate3Performance(
                decodedFrameCount = decodeSummary.decodedFrameCount,
                analyzedFrameCount = frames.size,
                totalRuntimeMillis = (System.nanoTime() - startNanos) / 1_000_000L,
                maximumObservedJavaHeapBytes = maximumObservedHeap,
                maximumEstimatedScratchBytes = tracking.maximumEstimatedScratchBytes +
                    decodeSummary.maximumEstimatedDecoderOutputBytes,
                framesDownsampled = frames.count { it.sourceWidthPx != it.analysisWidthPx || it.sourceHeightPx != it.analysisHeightPx },
            ),
            validationStatus = Gate3ValidationStatus.IMPLEMENTED,
        )
        val productFile = try {
            derivedStore.writeProduct(run, product)
        } catch (error: Throwable) {
            return failure(Gate3AnalysisFailureCode.PRODUCT_WRITE_FAILED, error, run.runDirectory)
        }
        return Gate3AnalysisResult.Success(run, productFile, product)
    }

    private fun buildDiagnostics(
        frames: List<DecodedFrameObservation>,
        reachedEndOfStream: Boolean,
        globalMotion: List<org.framechanics.app.gate3.contract.GlobalMotionEvidence>,
        tracking: org.framechanics.app.gate3.visual.SparseTrackingOutput,
        bodies: org.framechanics.app.gate3.hypothesis.BodyHypothesisOutput,
    ): List<Gate3Diagnostic> = buildList {
        if (!reachedEndOfStream) add(
            Gate3Diagnostic("DECODE_LIMIT_REACHED", "WARNING", "Analysis stopped before decoder end-of-stream"),
        )
        frames.filter { it.gate2SampleIds.isEmpty() }.forEach {
            add(Gate3Diagnostic("UNMATCHED_DECODER_PTS", "WARNING", "No Gate 2 MP4 sample has this decoder PTS", it.decodedFrameId))
        }
        frames.filter { it.gate2SampleIds.size > 1 }.forEach {
            add(Gate3Diagnostic("AMBIGUOUS_DECODER_PTS", "WARNING", "Multiple Gate 2 samples share this decoder PTS", it.decodedFrameId, it.gate2SampleIds))
        }
        if (frames.any { "ROLLING_SHUTTER_REPORTED_BUT_NOT_CORRECTED" in it.qualityFlags }) add(
            Gate3Diagnostic(
                "ROLLING_SHUTTER_UNCORRECTED",
                "WARNING",
                "Rolling-shutter skew is preserved as metadata evidence; Gate 3 applies no row-time correction",
            ),
        )
        if (globalMotion.any { it.quality == org.framechanics.app.gate3.contract.GlobalMotionQuality.POOR }) add(
            Gate3Diagnostic(
                "GLOBAL_MOTION_MODEL_POOR",
                "WARNING",
                "Dominant translation did not adequately explain at least one frame transition",
            ),
        )
        if (tracking.tracklets.isEmpty() || tracking.tracklets.none { it.observedFrameCount >= configuration.minimumTrackLength }) add(
            Gate3Diagnostic(
                "INSUFFICIENT_VISUAL_FEATURES",
                "WARNING",
                "No tracklet reached the configured minimum evidence length; no identity conclusion is supported",
            ),
        )
        val lostTrackletCount = tracking.tracklets.count {
            it.terminationReason != org.framechanics.app.gate3.contract.TrackletTerminationReason.ACTIVE_AT_RECORDING_END
        }
        if (lostTrackletCount > 0) add(
            Gate3Diagnostic(
                "TRACKLET_LOST",
                "INFO",
                "$lostTrackletCount local tracklets ended before recording end; this does not mean a body ceased to exist",
                relatedIds = tracking.tracklets.filter {
                    it.terminationReason != org.framechanics.app.gate3.contract.TrackletTerminationReason.ACTIVE_AT_RECORDING_END
                }.map { it.trackletId }.take(32),
            ),
        )
        if (bodies.bodies.any { it.identityIdentifiability == org.framechanics.app.gate3.contract.Gate3Identifiability.NOT_IDENTIFIABLE }) add(
            Gate3Diagnostic(
                "BODY_IDENTITY_AMBIGUOUS",
                "WARNING",
                "At least one body segment participates in multiple plausible identity associations",
                relatedIds = bodies.bodies.filter {
                    it.identityIdentifiability == org.framechanics.app.gate3.contract.Gate3Identifiability.NOT_IDENTIFIABLE
                }.map { it.bodyHypothesisId },
            ),
        )
        if (bodies.identityLinks.groupingBy { it.predecessorBodyHypothesisId }.eachCount().any { it.value > 1 }) add(
            Gate3Diagnostic(
                "OCCLUSION_UNRESOLVED",
                "WARNING",
                "A pre-occlusion body has multiple plausible reconnection candidates; alternatives were retained",
            ),
        )
        if (bodies.bodyCountIdentifiability == org.framechanics.app.gate3.contract.Gate3Identifiability.INSUFFICIENT_DATA) add(
            Gate3Diagnostic(
                "BODY_COUNT_INSUFFICIENT_DATA",
                "WARNING",
                "No visual body candidate survived; this does not establish zero physical bodies",
            ),
        )
        if (bodies.bodyCountMaximum > 0) add(
            Gate3Diagnostic(
                "BODY_COUNT_UNCERTAIN",
                "WARNING",
                "Admitted visual candidate count is ${bodies.bodyCountMinimum}..${bodies.bodyCountMaximum}; physical scene count is not identifiable",
            ),
        )
        if (frames.any { it.blurScore < MINIMUM_POOR_BLUR_SCORE }) add(
            Gate3Diagnostic(
                "EXCESSIVE_BLUR",
                "WARNING",
                "At least one decoded frame has insufficient spatial detail for reliable localization",
            ),
        )
        if (frames.any { it.qualityLevel == ObservationQualityLevel.POOR }) add(
            Gate3Diagnostic(
                "OBSERVATION_QUALITY_LOW",
                "WARNING",
                "At least one decoded visual observation is low quality; downstream uncertainty must not shrink from it",
            ),
        )
        if (globalMotion.any {
                kotlin.math.hypot(it.translationXPx ?: 0.0, it.translationYPx ?: 0.0) > MAXIMUM_WELL_SUPPORTED_GLOBAL_STEP_PX
            }
        ) add(
            Gate3Diagnostic(
                "EXCESSIVE_CAMERA_MOTION",
                "WARNING",
                "A dominant image translation exceeds the locally validated inter-frame search envelope",
            ),
        )
        add(
            Gate3Diagnostic(
                "CAMERA_POSE_NOT_INFERRED",
                "INFO",
                "Global image translation is diagnostic evidence only; no final camera pose or world motion is claimed",
            ),
        )
        add(
            Gate3Diagnostic(
                "IDENTITY_SCORES_UNCALIBRATED",
                "INFO",
                "Body memberships and identity alternatives are relative scores, not probabilities",
            ),
        )
    }

    private fun failure(code: Gate3AnalysisFailureCode, error: Throwable, run: File? = null) =
        Gate3AnalysisResult.Failure(
            Gate3AnalysisFailure(code, error.message ?: error.javaClass.simpleName, derivedRunDirectory = run),
        )

    private fun usedHeap(runtime: Runtime): Long = runtime.totalMemory() - runtime.freeMemory()

    companion object {
        private const val MINIMUM_GOOD_BLUR_SCORE = 0.025
        private const val MINIMUM_POOR_BLUR_SCORE = 0.008
        private const val MAXIMUM_WELL_SUPPORTED_GLOBAL_STEP_PX = 12.0

        fun defaultConfiguration() = Gate3AnalysisConfiguration(
            maximumAnalysisWidthPx = 320,
            maximumAnalysisHeightPx = 180,
            maximumFeatureCount = 96,
            pyramidLevels = 3,
            patchRadiusPx = 3,
            searchRadiusPerLevelPx = 3,
            minimumTrackLength = 3,
            maximumOcclusionFrames = 12,
            maximumGlobalHypotheses = 2,
            deterministicSeed = 3_202_608_12L,
        )
    }
}
