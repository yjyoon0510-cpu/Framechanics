package org.framechanics.app.result

import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class ScientificDerivedRun(val directory: File, val executionId: String, val cacheKey: String)

sealed class ScientificCacheRead {
    data class Hit(val bundle: ScientificResultBundle, val executionId: String) : ScientificCacheRead()
    data class Miss(val reason: String) : ScientificCacheRead()
    data class Rejected(val reason: String) : ScientificCacheRead()
}

sealed class ScientificTraceCacheRead {
    data class Hit(val trace: ScientificExecutionTrace, val executionId: String) : ScientificTraceCacheRead()
    data class Miss(val reason: String) : ScientificTraceCacheRead()
    data class Rejected(val reason: String) : ScientificTraceCacheRead()
}

class ScientificDerivedStore(private val derivedRoot: File, private val executionId: () -> String = { "execution_${UUID.randomUUID()}" }) {
    fun createRun(request: SubmitScientificExecutionRequest): ScientificDerivedRun {
        val id = executionId()
        require(safeExecutionId(id)) {
            "UNSAFE_EXECUTION_ID"
        }
        val directory = File(File(File(File(derivedRoot, "scientific"), request.sessionId), request.cacheKey), id)
        val target = directory.canonicalFile.toPath(); val raw = request.admittedSession.sessionDirectory.canonicalFile.toPath()
        require(target.startsWith(derivedRoot.canonicalFile.toPath())) { "DERIVED_OUTPUT_LEFT_DERIVED_ROOT" }
        require(!target.startsWith(raw) && !raw.startsWith(target)) { "DERIVED_OUTPUT_MUST_BE_OUTSIDE_RAW_ROOT" }
        require(!directory.exists() && directory.mkdirs()) { "CANNOT_CREATE_SCIENTIFIC_DERIVED_RUN" }
        val working = JSONObject().put("state", "WORKING_NON_FINAL").put("session_id", request.sessionId)
            .put("execution_id", id).put("cache_key", request.cacheKey).put("raw_root_digest", request.rawRootDigest)
            .put("configuration_digest", request.configurationDigest).put("contains_scientific_result", false).toString(2)
        atomicWrite(File(directory, "working_state.json"), working.toByteArray(StandardCharsets.UTF_8))
        return ScientificDerivedRun(directory, id, request.cacheKey)
    }

    fun finalize(run: ScientificDerivedRun, request: SubmitScientificExecutionRequest, result: SubmitScientificExecutionResult): File {
        require(result.finalizable && result.bundle != null) { "NON_FINAL_EXECUTION_CANNOT_BE_PERSISTED_AS_FINAL" }
        requireRunBound(run, request)
        val target = File(run.directory, "scientific_result.json"); val record = File(run.directory, "finalization_record.json")
        require(!target.exists() && !record.exists()) { "FINAL_SCIENTIFIC_PRODUCT_IS_IMMUTABLE" }
        val bundleBytes = ScientificResultBundleCodec.encode(result.bundle).toByteArray(StandardCharsets.UTF_8)
        atomicWrite(target, bundleBytes)
        val bundleSha = ScientificLineageDigests.sha256(bundleBytes)
        val recordBytes = JSONObject().put("state", "FINAL").put("session_id", request.sessionId).put("execution_id", run.executionId)
            .put("cache_key", request.cacheKey).put("raw_root_digest", request.rawRootDigest).put("manifest_sha256", request.manifestSha256)
            .put("configuration_digest", request.configurationDigest).put("calibration_digest", request.calibrationDigest)
            .put("bundle_sha256", bundleSha).put("source_gate8_root_sha256", result.bundle.sourceGate8RootSha256)
            .put("pipeline_version", request.configuration.pipelineVersion).toString(2).toByteArray(StandardCharsets.UTF_8)
        atomicWrite(record, recordBytes)
        return target
    }

    fun readFinal(runDirectory: File, request: SubmitScientificExecutionRequest): ScientificCacheRead {
        val target = File(runDirectory, "scientific_result.json"); val recordFile = File(runDirectory, "finalization_record.json")
        if (!target.isFile || !recordFile.isFile) return ScientificCacheRead.Miss("NO_COMPLETE_FINALIZATION_PAIR")
        return try {
            val record = JSONObject(recordFile.readText(StandardCharsets.UTF_8)); val bytes = target.readBytes()
            if (record.getString("state") != "FINAL" || record.getString("session_id") != request.sessionId ||
                record.getString("cache_key") != request.cacheKey || record.getString("raw_root_digest") != request.rawRootDigest ||
                record.getString("manifest_sha256") != request.manifestSha256 || record.getString("configuration_digest") != request.configurationDigest ||
                record.getString("calibration_digest") != request.calibrationDigest || record.getString("pipeline_version") != request.configuration.pipelineVersion)
                return ScientificCacheRead.Miss("CACHE_KEY_OR_SOURCE_VERSION_CHANGED")
            if (ScientificLineageDigests.sha256(bytes) != record.getString("bundle_sha256")) return ScientificCacheRead.Rejected("ALTERED_DERIVED_PRODUCT")
            val bundle = ScientificResultBundleCodec.decode(String(bytes, StandardCharsets.UTF_8))
            if (bundle.sourceGate8RootSha256 != record.getString("source_gate8_root_sha256")) return ScientificCacheRead.Rejected("FINALIZATION_ROOT_BINDING_MISMATCH")
            ScientificCacheRead.Hit(bundle, record.getString("execution_id"))
        } catch (error: Throwable) { ScientificCacheRead.Rejected("CORRUPT_FINALIZATION:${error.javaClass.simpleName}") }
    }

    /**
     * Persist a terminal execution trace when the analysis has no Gate 8 result. This is an
     * immutable audit/refusal record, not a partial scientific estimate and cannot be read as a
     * cache hit for a final scientific-result bundle.
     */
    fun finalizeTrace(run: ScientificDerivedRun, request: SubmitScientificExecutionRequest, trace: ScientificExecutionTrace): File {
        require(trace.sessionId == request.sessionId) { "TRACE_SESSION_MISMATCH" }
        requireRunBound(run, request)
        val target = File(run.directory, "scientific_execution_trace.json")
        val record = File(run.directory, "trace_finalization_record.json")
        require(!target.exists() && !record.exists()) { "FINAL_SCIENTIFIC_TRACE_IS_IMMUTABLE" }
        val bytes = ScientificResultBundleCodec.encodeTrace(trace).toByteArray(StandardCharsets.UTF_8)
        atomicWrite(target, bytes)
        val traceSha = ScientificLineageDigests.sha256(bytes)
        val recordBytes = JSONObject().put("state", "FINAL_TRACE").put("session_id", request.sessionId).put("execution_id", run.executionId)
            .put("trace_execution_id", trace.executionId)
            .put("cache_key", request.cacheKey).put("raw_root_digest", request.rawRootDigest).put("manifest_sha256", request.manifestSha256)
            .put("configuration_digest", request.configurationDigest).put("calibration_digest", request.calibrationDigest)
            .put("trace_sha256", traceSha).put("pipeline_version", request.configuration.pipelineVersion)
            .put("contains_scientific_result", false).toString(2).toByteArray(StandardCharsets.UTF_8)
        atomicWrite(record, recordBytes)
        return target
    }

    fun readFinalTrace(runDirectory: File, request: SubmitScientificExecutionRequest): ScientificTraceCacheRead {
        val target = File(runDirectory, "scientific_execution_trace.json")
        val recordFile = File(runDirectory, "trace_finalization_record.json")
        if (!target.isFile || !recordFile.isFile) return ScientificTraceCacheRead.Miss("NO_COMPLETE_TRACE_FINALIZATION_PAIR")
        return try {
            val record = JSONObject(recordFile.readText(StandardCharsets.UTF_8)); val bytes = target.readBytes()
            if (record.getString("state") != "FINAL_TRACE" || record.getBoolean("contains_scientific_result") ||
                record.getString("session_id") != request.sessionId || record.getString("cache_key") != request.cacheKey ||
                record.getString("raw_root_digest") != request.rawRootDigest || record.getString("manifest_sha256") != request.manifestSha256 ||
                record.getString("configuration_digest") != request.configurationDigest || record.getString("calibration_digest") != request.calibrationDigest ||
                record.getString("pipeline_version") != request.configuration.pipelineVersion)
                return ScientificTraceCacheRead.Miss("TRACE_CACHE_KEY_OR_SOURCE_VERSION_CHANGED")
            if (ScientificLineageDigests.sha256(bytes) != record.getString("trace_sha256")) return ScientificTraceCacheRead.Rejected("ALTERED_EXECUTION_TRACE")
            val trace = ScientificResultBundleCodec.decodeTrace(String(bytes, StandardCharsets.UTF_8))
            if (trace.sessionId != request.sessionId || trace.executionId != record.getString("trace_execution_id"))
                return ScientificTraceCacheRead.Rejected("TRACE_FINALIZATION_BINDING_MISMATCH")
            ScientificTraceCacheRead.Hit(trace, record.getString("execution_id"))
        } catch (error: Throwable) { ScientificTraceCacheRead.Rejected("CORRUPT_TRACE_FINALIZATION:${error.javaClass.simpleName}") }
    }

    fun reusableWorkingState(runDirectory: File, request: SubmitScientificExecutionRequest): Boolean = runCatching {
        val root = JSONObject(File(runDirectory, "working_state.json").readText(StandardCharsets.UTF_8))
        root.getString("state") == "WORKING_NON_FINAL" && !root.getBoolean("contains_scientific_result") &&
            root.getString("session_id") == request.sessionId && root.getString("cache_key") == request.cacheKey &&
            root.getString("raw_root_digest") == request.rawRootDigest && root.getString("configuration_digest") == request.configurationDigest
    }.getOrDefault(false)

    private fun requireRunBound(run: ScientificDerivedRun, request: SubmitScientificExecutionRequest) {
        require(safeExecutionId(run.executionId)) { "UNSAFE_EXECUTION_ID" }
        val expected = File(File(File(File(derivedRoot, "scientific"), request.sessionId), request.cacheKey), run.executionId)
        val target = run.directory.canonicalFile.toPath()
        val raw = request.admittedSession.sessionDirectory.canonicalFile.toPath()
        require(run.cacheKey == request.cacheKey && run.directory.canonicalFile == expected.canonicalFile &&
            target.startsWith(derivedRoot.canonicalFile.toPath()) && !target.startsWith(raw) && !raw.startsWith(target)) {
            "RUN_CACHE_KEY_OR_DIRECTORY_MISMATCH"
        }
    }

    private fun safeExecutionId(id: String): Boolean = id.matches(Regex("[A-Za-z0-9_-]+")) &&
        !id.matches(Regex("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]", RegexOption.IGNORE_CASE))

    private fun atomicWrite(target: File, bytes: ByteArray) {
        val temporary = File(target.parentFile, "${target.name}.tmp_${UUID.randomUUID()}")
        FileOutputStream(temporary).use { output -> output.write(bytes); output.fd.sync() }
        try { Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE) }
        catch (_: AtomicMoveNotSupportedException) { Files.move(temporary.toPath(), target.toPath()) }
    }
}
