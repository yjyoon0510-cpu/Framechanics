package org.framechanics.app.production

import android.content.Context
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Runtime-only action gate for a future frozen campaign. It deliberately contains
 * no campaign registrations: a future manifest supplies those at execution time.
 */
internal object ProductionRawLikeCampaignExecutableRuntime {
    const val ACTION_ARGUMENT = "framechanics_action"
    const val PRECHECK = "PRECHECK"
    const val EXECUTE = "EXECUTE_FROZEN_CAMPAIGN"
    const val CAMPAIGN_ID_ARGUMENT = "campaign_id"
    const val CAMPAIGN_VERSION_ARGUMENT = "campaign_version"
    const val MANIFEST_SHA256_ARGUMENT = "manifest_sha256"
    const val MANIFEST_ASSET_ARGUMENT = "manifest_asset"
    const val RUN_ID_ARGUMENT = "run_id"

    data class Outcome(
        val code: String,
        val binding: String? = null,
        val implementation: String? = null,
        val surfaceInvokable: Boolean = false,
        val exposureStarted: Boolean = false,
    )

    fun invoke(context: Context, arguments: Bundle): Outcome = when (arguments.getString(ACTION_ARGUMENT)) {
        null, "" -> Outcome("PRE_EXPOSURE_NO_ACTION", surfaceInvokable = true)
        PRECHECK -> precheck(context)
        EXECUTE -> executeFrozenCampaign(context, arguments)
        else -> Outcome("EXECUTION_ACTION_REJECTED", surfaceInvokable = true)
    }

    private fun precheck(context: Context): Outcome {
        val root = File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/precheck_non_executing")
        require(!root.exists()) { "PRECHECK_EVIDENCE_ROOT_EXISTS" }
        val resolution = ProductionRawLikeCampaignExecutionComposition(context, root).dryResolve()
        require(ProductionRawLikeCampaignExecutionCore::class.java.declaredMethods.any { it.name == "startExposure" }) { "EXPOSURE_TRANSITION_MISSING" }
        return Outcome("PRECHECK_COMPLETE", resolution.binding, resolution.implementation, surfaceInvokable = true)
    }

    private fun executeFrozenCampaign(context: Context, arguments: Bundle): Outcome {
        val requestedId = arguments.getString(CAMPAIGN_ID_ARGUMENT)
        val requestedVersion = arguments.getString(CAMPAIGN_VERSION_ARGUMENT)
        val requestedDigest = arguments.getString(MANIFEST_SHA256_ARGUMENT)
        val asset = arguments.getString(MANIFEST_ASSET_ARGUMENT)
        val runId = arguments.getString(RUN_ID_ARGUMENT)
        if (listOf(requestedId, requestedVersion, requestedDigest, asset, runId).any { it.isNullOrBlank() }) {
            return Outcome("EXECUTION_AUTHORIZATION_REQUIRED", surfaceInvokable = true)
        }
        val bytes = try { InstrumentationRegistry.getInstrumentation().context.assets.open(requireNotNull(asset)).use { it.readBytes() } } catch (_: Exception) {
            return Outcome("EXECUTION_AUTHORIZATION_REJECTED", surfaceInvokable = true)
        }
        if (sha256(bytes) != requestedDigest) return Outcome("EXECUTION_AUTHORIZATION_REJECTED", surfaceInvokable = true)
        val root = try { JSONObject(bytes.decodeToString()) } catch (_: Exception) { return Outcome("EXECUTION_AUTHORIZATION_REJECTED", surfaceInvokable = true) }
        if (root.optString("campaign_id") != requestedId || root.optString("campaign_version") != requestedVersion) return Outcome("EXECUTION_AUTHORIZATION_REJECTED", surfaceInvokable = true)
        if (!authorizedDevelopmentOneShot(root)) return Outcome("EXECUTION_AUTHORIZATION_REJECTED", surfaceInvokable = true)
        val definition = definition(root, requestedId, requestedVersion, requireNotNull(runId), requestedDigest) ?: return Outcome("EXECUTION_AUTHORIZATION_REJECTED", surfaceInvokable = true)
        val evidenceRoot = File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/$requestedId")
        val composition = ProductionRawLikeCampaignExecutionComposition(context, evidenceRoot)
        val summary = composition.executeExplicitlyAuthorized(definition, ProductionRawLikeCampaignExecutionComposition.ExplicitAuthorization(true, requireNotNull(runId), false, false))
        require(summary.state == ProductionRawLikeCampaignExecutionCore.State.TERMINAL) { "TERMINAL_REPORT_REQUIRES_TERMINAL_STATE" }
        composition.finalizeTerminalReport(definition)
        return Outcome("EXECUTION_TERMINAL", surfaceInvokable = true, exposureStarted = summary.exposureStarted)
    }

    private fun authorizedDevelopmentOneShot(root: JSONObject): Boolean = try {
        val policy = root.getJSONObject("execution_authorization")
        policy.getBoolean("execution_authorized") && policy.getString("execution_scope") == "DEVELOPMENT" && policy.getString("execution_mode") == "ONE_SHOT" && policy.getInt("maximum_terminal_runs") == 1 && !policy.getBoolean("campaign_exposure_started") && !root.getBoolean("held_out_access_authorized") && !root.getBoolean("physical_validation_authorized")
    } catch (_: Exception) { false }

    private fun definition(root: JSONObject, campaignId: String, campaignVersion: String, runId: String, manifestDigest: String): ProductionRawLikeCampaignExecutionComposition.FutureCampaignDefinition? {
        return try {
            val oracleByCase = oracles(root.getJSONArray("oracle_assertions"))
            val cases = cases(root.getJSONArray("executable_cases"), oracleByCase)
            val comparisons = comparisons(root.getJSONArray("metamorphic_matrix"))
            if (cases.isEmpty() || cases.sumOf { it.oracles.size } == 0 || comparisons.isEmpty()) null else ProductionRawLikeCampaignExecutionComposition.FutureCampaignDefinition(
                ProductionRawLikeCampaignRunStore.Identity(campaignId, campaignVersion, runId, manifestDigest, "android_execution_core_v1"),
                cases,
                comparisons,
                ProductionRawLikeCampaignExecutionCore.ExpectedCounts(cases.size, cases.sumOf { it.oracles.size }, comparisons.size),
                ProductionRawLikeCampaignTerminalReport.AdministrativeAudit("DEVELOPMENT", "ONE_SHOT", true, true, true, true),
            )
        } catch (_: Exception) { null }
    }

    private fun cases(array: JSONArray, oracleByCase: Map<String, List<ProductionRawLikeCampaignExecutionCore.OracleRegistration<ProductionRawLikeAndroidExecutionAdapter.OracleContract>>>) = (0 until array.length()).map { index ->
        val item = array.getJSONObject(index); val fixture = item.getJSONObject("fixture"); val id = item.getString("case_id")
        fun longs(name: String) = fixture.getJSONArray(name).let { values -> (0 until values.length()).map { values.getLong(it) } }
        val plan = ProductionRawLikeFixtureGenerator.Plan(id, ProductionRawLikeFixtureGenerator.VideoBase.valueOf(fixture.getString("video_base")), longs("presentation_times_us"), longs("camera_times_ns"), ProductionRawLikeFixtureGenerator.AudioState.valueOf(fixture.getString("audio")), ProductionRawLikeFixtureGenerator.ImuState.valueOf(fixture.getString("imu")), fixture.getBoolean("corrupt_video_after_manifest"))
        ProductionRawLikeCampaignExecutionCore.CaseRegistration(id, item.getLong("seed"), ProductionRawLikeAndroidExecutionAdapter.CampaignInput(case = ProductionRawLikeAndroidExecutionAdapter.CaseInput(plan, mapOf("case_id" to id, "seed" to item.getLong("seed").toString()))), requireNotNull(oracleByCase[id]) { "MISSING_CASE_ORACLES:$id" })
    }

    private fun oracles(array: JSONArray): Map<String, List<ProductionRawLikeCampaignExecutionCore.OracleRegistration<ProductionRawLikeAndroidExecutionAdapter.OracleContract>>> = (0 until array.length()).map { array.getJSONObject(it) }.groupBy { it.getString("case_id") }.mapValues { (_, values) -> values.map { value -> ProductionRawLikeCampaignExecutionCore.OracleRegistration<ProductionRawLikeAndroidExecutionAdapter.OracleContract>(value.getString("id"), value.getString("type"), ProductionRawLikeAndroidExecutionAdapter.OracleContract.FrozenImplementation(value.getString("implementation_id"), value.getString("expected_property"))) } }

    private fun comparisons(array: JSONArray) = (0 until array.length()).flatMap { row ->
        val item = array.getJSONObject(row)
        val transform = when (item.getString("transform")) {
            "M1_PROVENANCE_ID_RENAME" -> ProductionRawLikeFixtureGeneratorV11.Transform.M1_PROVENANCE_ID_RENAME
            "M2_ASSOCIATION_METADATA_ORDER" -> ProductionRawLikeFixtureGeneratorV11.Transform.M2_ASSOCIATION_METADATA_ORDER
            "M3_UNORDERED_METADATA_ORDER" -> ProductionRawLikeFixtureGeneratorV11.Transform.M3_UNORDERED_METADATA_ORDER
            else -> error("UNKNOWN_RAW_TRANSFORM")
        }
        val selected = item.getJSONArray("cases")
        (0 until selected.length()).map { index ->
            val base = selected.getString(index)
            ProductionRawLikeCampaignExecutionCore.ComparisonRegistration("${item.getString("id")}:$base", base, ProductionRawLikeCampaignExecutionCore.TransformRegistration(item.getString("transform"), ProductionRawLikeAndroidExecutionAdapter.CampaignInput(transform = ProductionRawLikeAndroidExecutionAdapter.RawTransform(transform))))
        }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
}
