package org.framechanics.app.gate3.ingest

import org.framechanics.app.gate2.contract.DerivedArtifactRef
import org.framechanics.app.gate2.contract.ObservationIndex
import org.framechanics.app.gate2.contract.ObservationIndexJsonCodec
import org.framechanics.app.gate2.ingest.AdmittedGate1Session
import org.framechanics.app.gate2.ingest.Gate2SessionAdmission
import org.framechanics.app.gate2.ingest.Gate2SessionReader
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

enum class Gate3SourceFailureCode {
    GATE1_SESSION_REJECTED,
    GATE2_RUN_MISSING,
    GATE2_INDEX_MISSING,
    GATE2_INDEX_INVALID,
    SOURCE_SESSION_MISMATCH,
    GATE1_MANIFEST_HASH_MISMATCH,
    GATE2_DERIVED_ARTIFACT_INVALID,
    VIDEO_SAMPLE_STREAM_INVALID,
}

data class Gate3SourceFailure(
    val code: Gate3SourceFailureCode,
    val message: String,
)

data class Gate2VideoSampleRef(
    val sampleId: String,
    val presentationTimeUs: Long,
    val containerSampleIndex: Long,
)

data class AdmittedGate3Source(
    val gate1: AdmittedGate1Session,
    val gate2RunDirectory: File,
    val gate2ObservationIndexFile: File,
    val gate2ObservationIndexSha256: String,
    val gate2Index: ObservationIndex,
    val videoSamples: List<Gate2VideoSampleRef>,
    val videoFile: File,
)

sealed class Gate3SourceAdmission {
    data class Accepted(val source: AdmittedGate3Source) : Gate3SourceAdmission()
    data class Rejected(val failure: Gate3SourceFailure) : Gate3SourceAdmission()
}

object Gate3SourceReader {
    fun admit(gate1SessionDirectory: File, gate2RunDirectory: File): Gate3SourceAdmission {
        val gate1 = when (val admission = Gate2SessionReader.admit(gate1SessionDirectory)) {
            is Gate2SessionAdmission.Accepted -> admission.session
            is Gate2SessionAdmission.Rejected -> return rejected(
                Gate3SourceFailureCode.GATE1_SESSION_REJECTED,
                admission.failure.message,
            )
        }
        if (!gate2RunDirectory.isDirectory) {
            return rejected(Gate3SourceFailureCode.GATE2_RUN_MISSING, "Gate 2 run directory is missing")
        }
        val indexFile = File(gate2RunDirectory, "observation_index.json")
        if (!indexFile.isFile) {
            return rejected(Gate3SourceFailureCode.GATE2_INDEX_MISSING, "Gate 2 observation_index.json is missing")
        }
        val index = try {
            ObservationIndexJsonCodec.decode(indexFile.readText(StandardCharsets.UTF_8))
        } catch (error: Throwable) {
            return rejected(
                Gate3SourceFailureCode.GATE2_INDEX_INVALID,
                "Gate 2 observation index cannot be decoded: ${error.message ?: error.javaClass.simpleName}",
            )
        }
        if (index.sourceSession.sessionId != gate1.manifest.sessionId) {
            return rejected(
                Gate3SourceFailureCode.SOURCE_SESSION_MISMATCH,
                "Gate 1 session and Gate 2 source session differ",
            )
        }
        if (index.sourceSession.manifestSha256 != gate1.manifestSha256) {
            return rejected(
                Gate3SourceFailureCode.GATE1_MANIFEST_HASH_MISMATCH,
                "Gate 1 manifest hash differs from the Gate 2 source reference",
            )
        }
        val artifacts = buildList {
            index.video?.samplesArtifact?.let(::add)
            index.camera?.observationsArtifact?.let(::add)
            index.audio?.observationsArtifact?.let(::add)
            index.sensors.mapNotNullTo(this) { it.observationsArtifact }
        }
        val invalidArtifact = artifacts.firstOrNull { !verifyDerived(gate2RunDirectory, it) }
        if (invalidArtifact != null) {
            return rejected(
                Gate3SourceFailureCode.GATE2_DERIVED_ARTIFACT_INVALID,
                "Gate 2 derived artifact failed path, size, or SHA-256 verification: ${invalidArtifact.artifactId}",
            )
        }
        val video = index.video ?: return rejected(
            Gate3SourceFailureCode.VIDEO_SAMPLE_STREAM_INVALID,
            "Gate 2 index contains no video stream",
        )
        val samplesFile = resolveRelative(gate2RunDirectory, video.samplesArtifact.relativePath)
            ?: return rejected(
                Gate3SourceFailureCode.VIDEO_SAMPLE_STREAM_INVALID,
                "Gate 2 video sample path is invalid",
            )
        val samples = try {
            samplesFile.useLines { lines ->
                lines.filter { it.isNotBlank() }.map { line ->
                    val row = JSONObject(line)
                    require(row.getString("record_type") == "VIDEO_SAMPLE_OBSERVATION")
                    Gate2VideoSampleRef(
                        sampleId = row.getString("sample_id"),
                        presentationTimeUs = row.getLong("presentation_time_native_value"),
                        containerSampleIndex = row.getLong("container_sample_index"),
                    )
                }.toList()
            }
        } catch (error: Throwable) {
            return rejected(
                Gate3SourceFailureCode.VIDEO_SAMPLE_STREAM_INVALID,
                "Gate 2 video sample stream is invalid: ${error.message ?: error.javaClass.simpleName}",
            )
        }
        if (samples.size.toLong() != video.sampleCount || samples.size.toLong() != video.samplesArtifact.recordCount) {
            return rejected(
                Gate3SourceFailureCode.VIDEO_SAMPLE_STREAM_INVALID,
                "Gate 2 video sample count does not match its index",
            )
        }
        val videoArtifactId = requireNotNull(gate1.manifest.video.artifactId)
        return Gate3SourceAdmission.Accepted(
            AdmittedGate3Source(
                gate1 = gate1,
                gate2RunDirectory = gate2RunDirectory,
                gate2ObservationIndexFile = indexFile,
                gate2ObservationIndexSha256 = IntegrityVerifier.sha256(indexFile),
                gate2Index = index,
                videoSamples = samples,
                videoFile = gate1.artifactFile(videoArtifactId),
            ),
        )
    }

    private fun verifyDerived(root: File, artifact: DerivedArtifactRef): Boolean {
        val file = resolveRelative(root, artifact.relativePath) ?: return false
        return file.isFile && file.length() == artifact.byteLength && IntegrityVerifier.sha256(file) == artifact.sha256
    }

    private fun resolveRelative(root: File, relativePath: String): File? {
        if (File(relativePath).isAbsolute) return null
        val file = File(root, relativePath)
        return file.takeIf { it.canonicalFile.toPath().startsWith(root.canonicalFile.toPath()) }
    }

    private fun rejected(code: Gate3SourceFailureCode, message: String) =
        Gate3SourceAdmission.Rejected(Gate3SourceFailure(code, message))
}
