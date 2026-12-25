package org.framechanics.app.production

import org.framechanics.app.gate2.contract.AssociationCandidate
import org.framechanics.app.gate2.contract.ClockDomainEvidence
import org.framechanics.app.gate2.contract.ClockRelationEvidence
import org.framechanics.app.gate2.contract.ObservationIndex
import org.framechanics.app.gate2.ingest.AdmittedGate1Session
import org.framechanics.app.gate3.contract.AnonymousBodyObservationProduct
import org.framechanics.app.gate3.contract.Gate3BodyCountScope
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

const val PRODUCTION_RAW_EVIDENCE_SCHEMA = "org.framechanics.production_raw_evidence"
const val PRODUCTION_RAW_EVIDENCE_VERSION = "1.1.0"

/**
 * An immutable transport view of evidence that has already passed Gate 1 admission and Gate 2
 * indexing. This is deliberately not a scientific hypothesis: it retains raw identifiers,
 * clock-domain relations, and missing/ambiguous evidence without selecting a correspondence.
 */
class ProductionRawEvidence private constructor(
    val sessionId: String,
    val manifestSha256: String,
    val rawRootDigest: String,
    val observationIndexSha256: String,
    val videoSampleArtifactSha256: String?,
    val videoSampleArtifactRelativePath: String?,
    val videoPresentationClockDomainId: String?,
    val videoSampleCount: Long,
    val variableFrameIntervalsObserved: Boolean,
    val cameraMp4AssociationStatus: String,
    val cameraMp4AssociationIdentifiability: String,
    val cameraMp4AdmissibleCandidateCount: Int,
    val cameraMp4HypothesisCoverageStatus: String,
    val cameraMp4AssociationCandidates: List<ProductionCameraMp4Candidate>,
    val cameraMetadataArtifactSha256: String?,
    val audioPcmArtifactSha256: String?,
    val audioPcmArtifactRelativePath: String?,
    val audioClockDomainId: String?,
    val audioSampleRateHz: Int?,
    val audioChannelCount: Int?,
    val audioFramesCaptured: Long,
    val imuStreams: List<ProductionImuStream>,
    val clockDomains: List<ClockDomainEvidence>,
    val clockRelations: List<ClockRelationEvidence>,
    val missingEvidence: List<ProductionMissingEvidence>,
    val gate3ProductSha256: String?,
    val gate3AnonymousBodyCountBounds: IntRange?,
    val gate3AnonymousBodyCountScope: Gate3BodyCountScope?,
    val gate3AnonymousBodyCountIdentifiability: Gate3Identifiability?,
    val gate3CameraMappingApplied: Boolean?,
) {
    fun canonicalJson(): String = JSONObject()
        .put("schema_name", PRODUCTION_RAW_EVIDENCE_SCHEMA)
        .put("schema_version", PRODUCTION_RAW_EVIDENCE_VERSION)
        .put("session_id", sessionId)
        .put("manifest_sha256", manifestSha256)
        .put("raw_root_sha256", rawRootDigest)
        .put("observation_index_sha256", observationIndexSha256)
        .put("video", JSONObject()
            .put("samples_sha256", videoSampleArtifactSha256 ?: JSONObject.NULL)
            .put("samples_relative_path", videoSampleArtifactRelativePath ?: JSONObject.NULL)
            .put("presentation_clock_domain_id", videoPresentationClockDomainId ?: JSONObject.NULL)
            .put("sample_count", videoSampleCount)
            .put("variable_frame_intervals_observed", variableFrameIntervalsObserved))
        .put("camera2_to_mp4", JSONObject()
            .put("status", cameraMp4AssociationStatus)
            .put("identifiability", cameraMp4AssociationIdentifiability)
            .put("admissible_candidate_count", cameraMp4AdmissibleCandidateCount)
            .put("hypothesis_coverage_status", cameraMp4HypothesisCoverageStatus)
            .put("mapping_applied", false)
            .put("candidates", cameraMp4AssociationCandidates.map { it.toJson() })
            .put("camera_metadata_sha256", cameraMetadataArtifactSha256 ?: JSONObject.NULL))
        .put("audio", JSONObject()
            .put("pcm_sha256", audioPcmArtifactSha256 ?: JSONObject.NULL)
            .put("pcm_relative_path", audioPcmArtifactRelativePath ?: JSONObject.NULL)
            .put("clock_domain_id", audioClockDomainId ?: JSONObject.NULL)
            .put("sample_rate_hz", audioSampleRateHz ?: JSONObject.NULL)
            .put("channel_count", audioChannelCount ?: JSONObject.NULL)
            .put("frames_captured", audioFramesCaptured))
        .put("imu_streams", imuStreams.map { it.toJson() })
        .put("clock_domains", clockDomains.map { domain -> JSONObject()
            .put("clock_domain_id", domain.clockDomainId).put("source", domain.source)
            .put("native_unit", domain.nativeUnit).put("timestamp_semantics", domain.timestampSemantics)
            .put("underlying_timebase", domain.underlyingTimebase ?: JSONObject.NULL).put("uncertainty", domain.uncertainty) })
        .put("clock_relations", clockRelations.map { relation -> JSONObject()
            .put("left_clock_domain_id", relation.leftClockDomainId).put("right_clock_domain_id", relation.rightClockDomainId)
            .put("state", relation.state.name).put("evidence", relation.evidence)
            .put("measured_offset_nanos", relation.measuredOffsetNanos ?: JSONObject.NULL)
            .put("measured_drift_ppm", relation.measuredDriftPpm ?: JSONObject.NULL)
            .put("mapping_applied", relation.mappingApplied) })
        .put("missing_evidence", missingEvidence.map { it.toJson() })
        .put("gate3", JSONObject()
            .put("product_sha256", gate3ProductSha256 ?: JSONObject.NULL)
            .put("anonymous_body_count_minimum", gate3AnonymousBodyCountBounds?.first ?: JSONObject.NULL)
            .put("anonymous_body_count_maximum", gate3AnonymousBodyCountBounds?.last ?: JSONObject.NULL)
            .put("anonymous_body_count_scope", gate3AnonymousBodyCountScope?.name ?: JSONObject.NULL)
            .put("anonymous_body_count_identifiability", gate3AnonymousBodyCountIdentifiability?.name ?: JSONObject.NULL)
            .put("camera_mapping_applied", gate3CameraMappingApplied ?: JSONObject.NULL))
        .toString()

    companion object {
        /** The only construction route binds this transport to integrity-verified raw evidence. */
        fun fromAdmitted(
            session: AdmittedGate1Session,
            index: ObservationIndex,
            observationIndexFile: File,
            gate3Product: AnonymousBodyObservationProduct? = null,
            gate3ProductFile: File? = null,
        ): ProductionRawEvidence {
            require(index.sourceSession.sessionId == session.manifest.sessionId) { "RAW_ADAPTER_SESSION_MISMATCH" }
            require(index.sourceSession.manifestSha256 == session.manifestSha256) { "RAW_ADAPTER_MANIFEST_MISMATCH" }
            require(observationIndexFile.isFile) { "RAW_ADAPTER_OBSERVATION_INDEX_MISSING" }
            val video = index.video
            val camera = index.camera
            val audio = index.audio
            val cameraMetadata = camera?.observationsArtifact?.sha256
            val pcmHash = session.manifest.audio.artifactId?.let { artifactId ->
                session.artifactFile(artifactId).takeIf(File::isFile)?.let(IntegrityVerifier::sha256)
            }
            val missing = buildList {
                index.missingEvidence.forEach { add(ProductionMissingEvidence(it.field, it.reason.name, it.detail)) }
                if (session.manifest.audio.artifactId == null) add(ProductionMissingEvidence("audio.pcm", "NOT_RECORDED", "No PCM artifact is present"))
                if (camera == null) add(ProductionMissingEvidence("camera2.metadata", "NOT_RECORDED", "No Camera2 index is present"))
            }.distinct()
            return ProductionRawEvidence(
                sessionId = session.manifest.sessionId,
                manifestSha256 = session.manifestSha256,
                rawRootDigest = session.integrity.artifacts.joinToString("|") { "${it.artifactId}:${it.actualSha256}" }
                    .let { org.framechanics.app.lineage.ScientificLineageDigests.sha256(it.toByteArray()) },
                observationIndexSha256 = IntegrityVerifier.sha256(observationIndexFile),
                videoSampleArtifactSha256 = video?.samplesArtifact?.sha256,
                videoSampleArtifactRelativePath = video?.samplesArtifact?.relativePath,
                videoPresentationClockDomainId = video?.presentationClockDomainId,
                videoSampleCount = video?.sampleCount ?: 0L,
                variableFrameIntervalsObserved = video?.variableFrameIntervalsObserved ?: false,
                cameraMp4AssociationStatus = index.cameraMp4Association.status.name,
                cameraMp4AssociationIdentifiability = index.cameraMp4Association.identifiability.name,
                cameraMp4AdmissibleCandidateCount = index.cameraMp4Association.admissibleCandidateCount,
                cameraMp4HypothesisCoverageStatus = index.cameraMp4Association.hypothesisCoverageStatus.name,
                cameraMp4AssociationCandidates = index.cameraMp4Association.candidates.map(ProductionCameraMp4Candidate::from),
                cameraMetadataArtifactSha256 = cameraMetadata,
                audioPcmArtifactSha256 = pcmHash,
                audioPcmArtifactRelativePath = session.manifest.audio.artifactId?.let { artifactId -> session.manifest.artifacts.singleOrNull { it.artifactId == artifactId }?.relativePath },
                audioClockDomainId = audio?.clockDomainId ?: session.manifest.audio.timestampClockDomainId,
                audioSampleRateHz = audio?.sampleRateHz ?: session.manifest.audio.configuredSampleRateHz,
                audioChannelCount = audio?.channelCount ?: session.manifest.audio.channelCount,
                audioFramesCaptured = audio?.framesCaptured ?: session.manifest.audio.framesCaptured,
                imuStreams = index.sensors.map { ProductionImuStream(it.streamId, it.sensorType, it.clockDomainId, it.unit, it.coordinateFrame, it.eventCount, it.observationsArtifact?.sha256, it.missingEvidence.map { missing -> ProductionMissingEvidence(missing.field, missing.reason.name, missing.detail) }) },
                clockDomains = index.clockDomains,
                clockRelations = index.clockRelations,
                missingEvidence = missing,
                gate3ProductSha256 = gate3ProductFile?.takeIf(File::isFile)?.let(IntegrityVerifier::sha256),
                gate3AnonymousBodyCountBounds = gate3Product?.takeIf {
                    it.bodyCountScope == Gate3BodyCountScope.ADMITTED_VISUAL_HYPOTHESES_ONLY
                }?.let { it.bodyCountMinimum..it.bodyCountMaximum },
                gate3AnonymousBodyCountScope = gate3Product?.bodyCountScope,
                gate3AnonymousBodyCountIdentifiability = gate3Product?.takeIf {
                    it.bodyCountScope == Gate3BodyCountScope.ADMITTED_VISUAL_HYPOTHESES_ONLY
                }?.bodyCountIdentifiability,
                gate3CameraMappingApplied = gate3Product?.source?.cameraMp4MappingApplied,
            )
        }
    }
}

data class ProductionCameraMp4Candidate(
    val candidateId: String,
    val cameraStartOrdinal: Int,
    val videoStartOrdinal: Int,
    val matchedObservationCount: Int,
    val ordinalOffset: Int,
    val relativeScore: Double,
) {
    fun toJson(): JSONObject = JSONObject().put("candidate_id", candidateId)
        .put("camera_start_ordinal", cameraStartOrdinal).put("video_start_ordinal", videoStartOrdinal)
        .put("matched_observation_count", matchedObservationCount).put("ordinal_offset", ordinalOffset)
        .put("relative_score", relativeScore).put("score_semantics", "RELATIVE_SCORE_NOT_PROBABILITY")

    companion object {
        fun from(value: AssociationCandidate) = ProductionCameraMp4Candidate(value.candidateId, value.cameraStartOrdinal, value.videoStartOrdinal,
            value.matchedObservationCount, value.ordinalOffset, value.relativeScore)
    }
}

data class ProductionImuStream(
    val streamId: String,
    val sensorType: String,
    val clockDomainId: String,
    val unit: String,
    val coordinateFrame: String,
    val eventCount: Long,
    val observationsSha256: String?,
    val missingEvidence: List<ProductionMissingEvidence>,
) {
    fun toJson(): JSONObject = JSONObject().put("stream_id", streamId).put("sensor_type", sensorType)
        .put("clock_domain_id", clockDomainId).put("unit", unit).put("coordinate_frame", coordinateFrame)
        .put("event_count", eventCount).put("observations_sha256", observationsSha256 ?: JSONObject.NULL)
        .put("missing_evidence", missingEvidence.map { it.toJson() })
}

data class ProductionMissingEvidence(val field: String, val reason: String, val detail: String?) {
    fun toJson(): JSONObject = JSONObject().put("field", field).put("reason", reason).put("detail", detail ?: JSONObject.NULL)
}
