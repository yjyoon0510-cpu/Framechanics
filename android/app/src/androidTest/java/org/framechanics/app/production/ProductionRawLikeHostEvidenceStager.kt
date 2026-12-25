package org.framechanics.app.production

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Administrative-only preservation of already-finalized evidence. It never
 * creates, finalizes, repairs, or rewrites a campaign run directory.
 */
internal object ProductionRawLikeHostEvidenceContract {
    const val EVIDENCE_MANIFEST_SCHEMA = "production_raw_like_host_evidence_manifest_v1"
    const val SOURCE_BINDING_SCHEMA = "production_raw_like_source_binding_summary_v1"
    const val EXECUTION_ENVIRONMENT_SCHEMA = "production_raw_like_execution_environment_v1"
    const val STATUS_NOT_STAGED = "NOT_STAGED"
    const val STATUS_DEVICE_EXPORT_STAGED = "DEVICE_EXPORT_STAGED"
    const val STATUS_HOST_EXPORT_INCOMPLETE = "HOST_EXPORT_INCOMPLETE"
    const val STATUS_HOST_EVIDENCE_EXPORT_VERIFIED = "HOST_EVIDENCE_EXPORT_VERIFIED"

    enum class Role(val archivePath: String) {
        RUN_STATE("primary/run_state.json"),
        TERMINAL_REPORT("primary/terminal_campaign_report.json"),
        FROZEN_MANIFEST("administrative/frozen_campaign_manifest.json"),
        SOURCE_BINDING_SUMMARY("administrative/source_binding_summary.json"),
        EXECUTION_ENVIRONMENT("administrative/execution_environment.json"),
    }

    data class Artifact(val role: Role, val archivePath: String, val bytes: ByteArray, val sha256: String)
    data class Manifest(val campaignId: String, val campaignVersion: String, val runId: String, val artifacts: List<Artifact>)
    class Failure(val code: String) : IllegalStateException(code)

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02X".format(it) }

    fun manifestBytes(manifest: Manifest, sourceAudit: JSONObject): ByteArray {
        val entries = manifest.artifacts.sortedBy { it.role.ordinal }.joinToString(",") {
            "{\"role\":${quote(it.role.name)},\"archive_relative_path\":${quote(it.archivePath)},\"byte_length\":${it.bytes.size},\"sha256\":${quote(it.sha256)}}"
        }
        return "{\"schema_version\":${quote(EVIDENCE_MANIFEST_SCHEMA)},\"campaign_id\":${quote(manifest.campaignId)},\"campaign_version\":${quote(manifest.campaignVersion)},\"run_id\":${quote(manifest.runId)},\"export_status\":${quote(STATUS_DEVICE_EXPORT_STAGED)},\"artifacts\":[$entries],\"primary_copy_audit\":${sourceAudit}}".toByteArray(Charsets.UTF_8)
    }

    fun parseManifest(bytes: ByteArray): Manifest {
        val json = try { JSONObject(bytes.toString(Charsets.UTF_8)) } catch (_: Exception) { throw Failure("EVIDENCE_MANIFEST_MALFORMED") }
        if (json.optString("schema_version") != EVIDENCE_MANIFEST_SCHEMA) throw Failure("EVIDENCE_MANIFEST_SCHEMA_MISMATCH")
        val campaignId = json.optString("campaign_id")
        val campaignVersion = json.optString("campaign_version")
        val runId = json.optString("run_id")
        if (campaignId.isBlank() || campaignVersion.isBlank() || runId.isBlank()) throw Failure("EVIDENCE_MANIFEST_IDENTITY_MISSING")
        val rows = try { json.getJSONArray("artifacts") } catch (_: Exception) { throw Failure("EVIDENCE_MANIFEST_ARTIFACTS_MISSING") }
        val artifacts = (0 until rows.length()).map {
            val row = rows.getJSONObject(it)
            val role = try { Role.valueOf(row.getString("role")) } catch (_: Exception) { throw Failure("EVIDENCE_MANIFEST_ROLE_INVALID") }
            val path = row.getString("archive_relative_path")
            if (path != role.archivePath || !isCanonicalArchivePath(path)) throw Failure("EVIDENCE_MANIFEST_PATH_INVALID")
            val digest = row.getString("sha256")
            if (!digest.matches(Regex("[0-9A-F]{64}")) || row.getLong("byte_length") < 0) throw Failure("EVIDENCE_MANIFEST_DIGEST_INVALID")
            Artifact(role, path, ByteArray(0), digest)
        }
        if (artifacts.map { it.role }.toSet() != Role.entries.toSet() || artifacts.size != Role.entries.size) throw Failure("EVIDENCE_MANIFEST_REQUIRED_ROLES_INCOMPLETE")
        return Manifest(campaignId, campaignVersion, runId, artifacts)
    }

    fun sourceBindingSummaryBytes(
        campaignId: String,
        campaignVersion: String,
        frozenManifestSha256: String,
        registryDigest: String,
        bindings: List<Pair<String, String>>,
        runStateSchema: String,
        terminalReportSchema: String,
        harnessBinding: String,
        resourceBinding: String,
        covarianceLimitation: String,
    ): ByteArray {
        requireIdentity(campaignId, campaignVersion)
        requireDigest(frozenManifestSha256, "FROZEN_MANIFEST_DIGEST_INVALID")
        val bound = bindings.sortedBy { it.first }.joinToString(",") { "{\"path_or_id\":${quote(it.first)},\"sha256\":${quote(it.second)}}" }
        return "{\"schema_version\":${quote(SOURCE_BINDING_SCHEMA)},\"campaign_id\":${quote(campaignId)},\"campaign_version\":${quote(campaignVersion)},\"frozen_manifest_sha256\":${quote(frozenManifestSha256)},\"registry_digest\":${quote(registryDigest)},\"bound_sources\":[$bound],\"run_state_schema\":${quote(runStateSchema)},\"terminal_report_schema\":${quote(terminalReportSchema)},\"harness_binding\":${quote(harnessBinding)},\"production_resource_binding\":${quote(resourceBinding)},\"covariance_limitation\":${quote(covarianceLimitation)}}".toByteArray(Charsets.UTF_8)
    }

    fun executionEnvironmentBytes(
        runId: String,
        deviceSerial: String,
        apiLevel: String,
        abi: String,
        appPackageVersion: String,
        appApkSha256: String?,
        androidTestApkSha256: String?,
        campaignId: String,
        campaignVersion: String,
        exportTimestampAdministrative: String,
    ): ByteArray = "{\"schema_version\":${quote(EXECUTION_ENVIRONMENT_SCHEMA)},\"run_id\":${quote(runId)},\"device_serial\":${quote(deviceSerial)},\"api_level\":${quote(apiLevel)},\"abi\":${quote(abi)},\"app_package_version\":${quote(appPackageVersion)},\"app_apk_sha256\":${nullableQuote(appApkSha256)},\"android_test_apk_sha256\":${nullableQuote(androidTestApkSha256)},\"campaign_id\":${quote(campaignId)},\"campaign_version\":${quote(campaignVersion)},\"export_timestamp_administrative\":${quote(exportTimestampAdministrative)}}".toByteArray(Charsets.UTF_8)

    fun validateAdministrativeRecords(manifest: Manifest, bindingBytes: ByteArray, environmentBytes: ByteArray) {
        val binding = json(bindingBytes, "SOURCE_BINDING_SUMMARY_MALFORMED")
        if (binding.optString("schema_version") != SOURCE_BINDING_SCHEMA || binding.optString("campaign_id") != manifest.campaignId || binding.optString("campaign_version") != manifest.campaignVersion) throw Failure("SOURCE_BINDING_SUMMARY_IDENTITY_MISMATCH")
        val frozen = manifest.artifacts.single { it.role == Role.FROZEN_MANIFEST }.sha256
        if (binding.optString("frozen_manifest_sha256") != frozen) throw Failure("SOURCE_BINDING_SUMMARY_MANIFEST_MISMATCH")
        val sources = binding.optJSONArray("bound_sources") ?: throw Failure("SOURCE_BINDING_SUMMARY_BINDINGS_MISSING")
        if (sources.length() == 0) throw Failure("SOURCE_BINDING_SUMMARY_BINDINGS_MISSING")
        val environment = json(environmentBytes, "EXECUTION_ENVIRONMENT_MALFORMED")
        if (environment.optString("schema_version") != EXECUTION_ENVIRONMENT_SCHEMA || environment.optString("campaign_id") != manifest.campaignId || environment.optString("campaign_version") != manifest.campaignVersion || environment.optString("run_id") != manifest.runId) throw Failure("EXECUTION_ENVIRONMENT_IDENTITY_MISMATCH")
    }

    private fun json(bytes: ByteArray, code: String): JSONObject = try { JSONObject(bytes.toString(Charsets.UTF_8)) } catch (_: Exception) { throw Failure(code) }
    private fun requireIdentity(campaignId: String, campaignVersion: String) { if (campaignId.isBlank() || campaignVersion.isBlank()) throw Failure("CAMPAIGN_IDENTITY_MISSING") }
    private fun requireDigest(value: String, code: String) { if (!value.matches(Regex("[0-9A-F]{64}"))) throw Failure(code) }
    private fun isCanonicalArchivePath(path: String) = path == "primary/run_state.json" || path == "primary/terminal_campaign_report.json" || path == "administrative/frozen_campaign_manifest.json" || path == "administrative/source_binding_summary.json" || path == "administrative/execution_environment.json"
    private fun quote(value: String): String = JSONObject.quote(value)
    private fun nullableQuote(value: String?): String = value?.let(::quote) ?: "null"
}

internal class ProductionRawLikeHostEvidenceStager(private val stagingRoot: File) {
    data class Request(
        val authoritativeRunDirectory: File,
        val identity: ProductionRawLikeTerminalReportLocator.Identity,
        val frozenManifestSource: File,
        val frozenManifestSha256: String,
        val sourceBindingSummary: ByteArray,
        val executionEnvironment: ByteArray,
    )
    data class StagedBundle(val directory: File, val evidenceManifest: File, val manifestSha256: String)

    fun stage(request: Request): StagedBundle {
        val runDirectory = request.authoritativeRunDirectory.canonicalFile
        if (!runDirectory.isDirectory) throw ProductionRawLikeHostEvidenceContract.Failure("AUTHORITATIVE_RUN_DIRECTORY_MISSING")
        val stateFile = File(runDirectory, AUTHORITATIVE_RUN_STATE_FILE)
        val stateBefore = readRequired(stateFile, "RUN_STATE_MISSING")
        val state = try { JSONObject(stateBefore.toString(Charsets.UTF_8)) } catch (_: Exception) { throw ProductionRawLikeHostEvidenceContract.Failure("RUN_STATE_MALFORMED") }
        validateFinalizedState(state, request.identity)
        val report = ProductionRawLikeTerminalReportLocator.observe(
            runDirectory,
            state.getString("terminal_report_path"),
            state.getString("terminal_report_sha256"),
            request.identity,
        )
        val manifestBytes = readRequired(request.frozenManifestSource, "FROZEN_MANIFEST_MISSING")
        if (ProductionRawLikeHostEvidenceContract.sha256(manifestBytes) != request.frozenManifestSha256) throw ProductionRawLikeHostEvidenceContract.Failure("FROZEN_MANIFEST_DIGEST_MISMATCH")
        val artifacts = listOf(
            ProductionRawLikeHostEvidenceContract.Artifact(ProductionRawLikeHostEvidenceContract.Role.RUN_STATE, ProductionRawLikeHostEvidenceContract.Role.RUN_STATE.archivePath, stateBefore, ProductionRawLikeHostEvidenceContract.sha256(stateBefore)),
            ProductionRawLikeHostEvidenceContract.Artifact(ProductionRawLikeHostEvidenceContract.Role.TERMINAL_REPORT, ProductionRawLikeHostEvidenceContract.Role.TERMINAL_REPORT.archivePath, report.bytes, report.sha256),
            ProductionRawLikeHostEvidenceContract.Artifact(ProductionRawLikeHostEvidenceContract.Role.FROZEN_MANIFEST, ProductionRawLikeHostEvidenceContract.Role.FROZEN_MANIFEST.archivePath, manifestBytes, ProductionRawLikeHostEvidenceContract.sha256(manifestBytes)),
            ProductionRawLikeHostEvidenceContract.Artifact(ProductionRawLikeHostEvidenceContract.Role.SOURCE_BINDING_SUMMARY, ProductionRawLikeHostEvidenceContract.Role.SOURCE_BINDING_SUMMARY.archivePath, request.sourceBindingSummary, ProductionRawLikeHostEvidenceContract.sha256(request.sourceBindingSummary)),
            ProductionRawLikeHostEvidenceContract.Artifact(ProductionRawLikeHostEvidenceContract.Role.EXECUTION_ENVIRONMENT, ProductionRawLikeHostEvidenceContract.Role.EXECUTION_ENVIRONMENT.archivePath, request.executionEnvironment, ProductionRawLikeHostEvidenceContract.sha256(request.executionEnvironment)),
        )
        val logicalManifest = ProductionRawLikeHostEvidenceContract.Manifest(request.identity.campaignId, request.identity.campaignVersion, request.identity.runId, artifacts)
        ProductionRawLikeHostEvidenceContract.validateAdministrativeRecords(logicalManifest, request.sourceBindingSummary, request.executionEnvironment)
        if (ProductionRawLikeHostEvidenceContract.sha256(readRequired(stateFile, "RUN_STATE_MISSING")) != artifacts[0].sha256 || ProductionRawLikeHostEvidenceContract.sha256(readRequired(report.file, "TERMINAL_REPORT_MISSING")) != artifacts[1].sha256) throw ProductionRawLikeHostEvidenceContract.Failure("SOURCE_CHANGED_DURING_STAGING")
        val target = File(File(stagingRoot, request.identity.campaignId), request.identity.runId)
        if (target.exists()) throw ProductionRawLikeHostEvidenceContract.Failure("DEVICE_STAGE_ALREADY_EXISTS")
        val temporary = File(target.parentFile, ".${target.name}.staging")
        if (temporary.exists()) temporary.deleteRecursively()
        try {
            artifacts.forEach { artifact -> writeExact(File(temporary, artifact.archivePath), artifact.bytes) }
            val sourceAudit = JSONObject().put("run_state", copyAudit(stateFile, artifacts[0])).put("terminal_report", copyAudit(report.file, artifacts[1]))
            val evidence = File(temporary, EVIDENCE_MANIFEST_FILE)
            writeExact(evidence, ProductionRawLikeHostEvidenceContract.manifestBytes(logicalManifest, sourceAudit))
            verifyStaged(temporary, request.identity)
            if (!temporary.renameTo(target)) throw ProductionRawLikeHostEvidenceContract.Failure("DEVICE_STAGE_COMMIT_FAILED")
        } catch (failure: ProductionRawLikeHostEvidenceContract.Failure) {
            temporary.deleteRecursively(); throw failure
        } catch (failure: Exception) {
            temporary.deleteRecursively(); throw ProductionRawLikeHostEvidenceContract.Failure("DEVICE_STAGE_WRITE_FAILED")
        }
        val manifest = File(target, EVIDENCE_MANIFEST_FILE)
        return StagedBundle(target, manifest, ProductionRawLikeHostEvidenceContract.sha256(manifest.readBytes()))
    }

    fun verifyStaged(directory: File, expectedIdentity: ProductionRawLikeTerminalReportLocator.Identity) {
        val manifestFile = File(directory, EVIDENCE_MANIFEST_FILE)
        val parsed = ProductionRawLikeHostEvidenceContract.parseManifest(readRequired(manifestFile, "EVIDENCE_MANIFEST_MISSING"))
        if (parsed.campaignId != expectedIdentity.campaignId || parsed.campaignVersion != expectedIdentity.campaignVersion) throw ProductionRawLikeHostEvidenceContract.Failure("STAGED_CAMPAIGN_IDENTITY_MISMATCH")
        if (parsed.runId != expectedIdentity.runId) throw ProductionRawLikeHostEvidenceContract.Failure("STAGED_RUN_ID_MISMATCH")
        parsed.artifacts.forEach { declared ->
            val staged = readRequired(File(directory, declared.archivePath), "STAGED_ARTIFACT_MISSING")
            if (staged.size.toLong() != manifestLength(manifestFile, declared.role) || ProductionRawLikeHostEvidenceContract.sha256(staged) != declared.sha256) throw ProductionRawLikeHostEvidenceContract.Failure("STAGED_ARTIFACT_DIGEST_MISMATCH")
        }
        val artifacts = parsed.artifacts.map { it.copy(bytes = readRequired(File(directory, it.archivePath), "STAGED_ARTIFACT_MISSING")) }
        ProductionRawLikeHostEvidenceContract.validateAdministrativeRecords(parsed.copy(artifacts = artifacts), artifacts.single { it.role == ProductionRawLikeHostEvidenceContract.Role.SOURCE_BINDING_SUMMARY }.bytes, artifacts.single { it.role == ProductionRawLikeHostEvidenceContract.Role.EXECUTION_ENVIRONMENT }.bytes)
    }

    private fun validateFinalizedState(state: JSONObject, identity: ProductionRawLikeTerminalReportLocator.Identity) {
        if (state.optString("schema_version") != ProductionRawLikeCampaignRunStore.SCHEMA_VERSION || state.optString("campaign_id") != identity.campaignId || state.optString("campaign_version") != identity.campaignVersion || state.optString("run_id") != identity.runId || state.optString("lifecycle") != "TERMINAL") throw ProductionRawLikeHostEvidenceContract.Failure("RUN_STATE_IDENTITY_OR_TERMINAL_MISMATCH")
        if (state.isNull("terminal_report_path") || state.isNull("terminal_report_sha256")) throw ProductionRawLikeHostEvidenceContract.Failure("RUN_STATE_TERMINAL_REPORT_REFERENCE_MISSING")
    }
    private fun manifestLength(manifestFile: File, role: ProductionRawLikeHostEvidenceContract.Role): Long = JSONObject(manifestFile.readText()).getJSONArray("artifacts").let { rows -> (0 until rows.length()).map { rows.getJSONObject(it) }.single { it.getString("role") == role.name }.getLong("byte_length") }
    private fun copyAudit(source: File, artifact: ProductionRawLikeHostEvidenceContract.Artifact) = JSONObject().put("source_path", source.canonicalPath).put("source_byte_length", artifact.bytes.size).put("source_sha256", artifact.sha256).put("staged_copy_byte_length", artifact.bytes.size).put("staged_copy_sha256", artifact.sha256)
    private fun readRequired(file: File, missingCode: String): ByteArray { if (!file.isFile || !file.canRead()) throw ProductionRawLikeHostEvidenceContract.Failure(missingCode); return try { file.readBytes() } catch (_: Exception) { throw ProductionRawLikeHostEvidenceContract.Failure(missingCode) } }
    private fun writeExact(file: File, bytes: ByteArray) { file.parentFile?.mkdirs(); file.outputStream().use { it.write(bytes); it.flush() }; val copied = file.readBytes(); if (!copied.contentEquals(bytes)) throw ProductionRawLikeHostEvidenceContract.Failure("DEVICE_STAGE_COPY_MISMATCH") }

    companion object {
        const val AUTHORITATIVE_RUN_STATE_FILE = "run_state.json"
        const val EVIDENCE_MANIFEST_FILE = "evidence_manifest.json"
    }
}
