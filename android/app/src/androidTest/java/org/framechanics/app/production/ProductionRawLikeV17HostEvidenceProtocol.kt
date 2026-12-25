package org.framechanics.app.production

import android.content.Context
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * v1.7-only administrative continuation after the unchanged scientific runtime
 * has finalized a terminal report. It never contributes to scientific scoring.
 */
internal object ProductionRawLikeV17HostEvidenceProtocol {
    const val MANIFEST_ASSET = "production_raw_like_v1_7.json"
    const val POLICY_ASSET = "host_evidence_policy_v1.json"
    const val POLICY_BOUND = "HOST_EVIDENCE_POLICY_BOUND"
    const val IMPLEMENTATION_COMPLETE = "HOST_EVIDENCE_EXPORT_IMPLEMENTATION_COMPLETE"
    const val PIPELINE_READY = "HOST_EVIDENCE_PIPELINE_READY"

    data class Binding(val manifest: JSONObject, val manifestBytes: ByteArray, val manifestSha256: String)
    data class StageResult(val status: String, val stagingDirectory: File)
    class Failure(val code: String) : IllegalStateException(code)

    fun validateBinding(context: Context): Binding {
        val manifestBytes = asset(context, MANIFEST_ASSET, "V17_MANIFEST_ASSET_MISSING")
        val manifest = json(manifestBytes, "V17_MANIFEST_MALFORMED")
        if (manifest.optString("campaign_id") != "production_raw_like_v1_7" || manifest.optString("campaign_version") != "1.7.0") throw Failure("V17_MANIFEST_IDENTITY_MISMATCH")
        val evidence = try { manifest.getJSONObject("host_evidence_protocol") } catch (_: Exception) { throw Failure("HOST_EVIDENCE_PROTOCOL_MISSING") }
        val policyBytes = asset(context, POLICY_ASSET, "HOST_EVIDENCE_POLICY_ASSET_MISSING")
        if (ProductionRawLikeHostEvidenceContract.sha256(policyBytes) != evidence.optString("policy_sha256")) throw Failure("HOST_EVIDENCE_POLICY_DIGEST_MISMATCH")
        val policy = json(policyBytes, "HOST_EVIDENCE_POLICY_MALFORMED")
        if (!policy.optBoolean("host_export_required_for_milestone") || policy.optString("evidence_manifest_schema") != ProductionRawLikeHostEvidenceContract.EVIDENCE_MANIFEST_SCHEMA || policy.optString("host_receipt_schema") != "production_raw_like_host_export_receipt_v1") throw Failure("HOST_EVIDENCE_POLICY_CONTENT_MISMATCH")
        val required = policy.optJSONArray("required_roles") ?: throw Failure("HOST_EVIDENCE_ROLES_MISSING")
        if ((0 until required.length()).map(required::getString).toSet() != ProductionRawLikeHostEvidenceContract.Role.entries.map { it.name }.toSet()) throw Failure("HOST_EVIDENCE_ROLES_MISMATCH")
        val bindings = evidence.optJSONArray("source_bindings") ?: throw Failure("HOST_EVIDENCE_SOURCE_BINDINGS_MISSING")
        val expected = mapOf(
            "terminal_report_locator" to ProductionRawLikeTerminalReportLocator::class.java.name,
            "device_evidence_stager" to ProductionRawLikeHostEvidenceStager::class.java.name,
            "host_exporter_verifier" to "tools/export_production_raw_like_host_evidence.py",
        )
        expected.keys.forEach { role -> if ((0 until bindings.length()).none { bindings.getJSONObject(it).optString("role") == role && bindings.getJSONObject(it).optString("sha256").matches(Regex("[0-9A-F]{64}")) }) throw Failure("HOST_EVIDENCE_SOURCE_BINDING_MISSING") }
        if (!evidence.optBoolean("host_export_required_for_milestone") || evidence.optString("milestone_gate") != "scientific_campaign_eligible AND host_evidence_export_verified" || evidence.optString("required_terminal_status") != ProductionRawLikeHostEvidenceContract.STATUS_HOST_EVIDENCE_EXPORT_VERIFIED) throw Failure("HOST_EVIDENCE_MILESTONE_GATE_MISMATCH")
        return Binding(manifest, manifestBytes, ProductionRawLikeHostEvidenceContract.sha256(manifestBytes))
    }

    /** Called only by the v1.7 wrapper after a scientific terminal report exists. */
    fun stageFinalizedEvidence(context: Context, binding: Binding, runId: String): StageResult {
        val identity = ProductionRawLikeTerminalReportLocator.Identity("production_raw_like_v1_7", "1.7.0", runId)
        val run = File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/${identity.campaignId}/$runId")
        val manifestInput = File(context.cacheDir, "host_evidence_manifest_inputs/$runId/${MANIFEST_ASSET}")
        manifestInput.parentFile!!.mkdirs(); manifestInput.writeBytes(binding.manifestBytes)
        try {
            val summary = bindingSummary(binding.manifest, binding.manifestSha256, identity)
            val environment = environment(context, identity)
            val staged = ProductionRawLikeHostEvidenceStager(File(context.filesDir, "host_evidence_staging")).stage(
                ProductionRawLikeHostEvidenceStager.Request(run, identity, manifestInput, binding.manifestSha256, summary, environment),
            )
            return StageResult(ProductionRawLikeHostEvidenceContract.STATUS_DEVICE_EXPORT_STAGED, staged.directory)
        } finally {
            manifestInput.delete()
        }
    }

    private fun bindingSummary(manifest: JSONObject, manifestSha256: String, identity: ProductionRawLikeTerminalReportLocator.Identity): ByteArray {
        val evidence = manifest.getJSONObject("host_evidence_protocol")
        val rows = evidence.getJSONArray("source_bindings")
        val hostBindings = (0 until rows.length()).map { row -> rows.getJSONObject(row).getString("path").let { it to rows.getJSONObject(row).getString("sha256") } }
        val androidRows = manifest.getJSONObject("android_execution_bindings").getJSONArray("sources")
        val androidBindings = (0 until androidRows.length()).map { row -> androidRows.getJSONObject(row).getString("path").let { it to androidRows.getJSONObject(row).getString("sha256") } }
        val bindings = (hostBindings + androidBindings).distinct()
        return ProductionRawLikeHostEvidenceContract.sourceBindingSummaryBytes(identity.campaignId, identity.campaignVersion, manifestSha256, manifest.getString("registry_digest"), bindings, ProductionRawLikeCampaignRunStore.SCHEMA_VERSION, ProductionRawLikeTerminalReportLocator.TERMINAL_REPORT_SCHEMA, manifest.getJSONObject("production_harness").getString("source_sha256"), manifest.getJSONObject("production_resource_binding").getString("source_tree_sha256"), manifest.getJSONObject("global_freezes").getString("numeric_camera_covariance"))
    }

    private fun environment(context: Context, identity: ProductionRawLikeTerminalReportLocator.Identity): ByteArray {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "UNKNOWN"
        return ProductionRawLikeHostEvidenceContract.executionEnvironmentBytes(identity.runId, "HOST_SUPPLIED_DEVICE_SERIAL", Build.VERSION.SDK_INT.toString(), Build.SUPPORTED_ABIS.firstOrNull() ?: "UNKNOWN", "${context.packageName}/$version", ProductionRawLikeHostEvidenceContract.sha256(File(context.applicationInfo.sourceDir).readBytes()), ProductionRawLikeHostEvidenceContract.sha256(File(testContext.applicationInfo.sourceDir).readBytes()), identity.campaignId, identity.campaignVersion, "ADMINISTRATIVE_TIMESTAMP_AT_STAGING")
    }

    private fun asset(context: Context, name: String, code: String): ByteArray = try { InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { it.readBytes() } } catch (_: Exception) { throw Failure(code) }
    private fun json(bytes: ByteArray, code: String): JSONObject = try { JSONObject(bytes.toString(Charsets.UTF_8)) } catch (_: Exception) { throw Failure(code) }
}
