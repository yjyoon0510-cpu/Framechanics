package org.framechanics.app.production

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Manifest-driven v1.4 registration and pre-exposure audit. It parses and resolves only;
 * fixture construction, Submit, run-state creation, and exposure are reachable exclusively
 * through [executeExplicitlyAuthorized], which administrative code never calls.
 */
internal object ProductionRawLikeCampaignRunnerV14 {
    const val ID = "production_raw_like_campaign_runner"
    const val VERSION = "1.4.0"
    const val MANIFEST_ASSET = "production_raw_like_v1_4.json"
    const val REGISTRATION_SCHEMA = "production_raw_like_android_execution_registration_v1"
    data class Registration(
        val manifestSha256: String,
        val registryDigest: String,
        val cases: List<ProductionRawLikeCampaignExecutionCore.CaseRegistration<ProductionRawLikeAndroidExecutionAdapter.CampaignInput, ProductionRawLikeAndroidExecutionAdapter.OracleContract>>,
        val comparisons: List<ProductionRawLikeCampaignExecutionCore.ComparisonRegistration<ProductionRawLikeAndroidExecutionAdapter.CampaignInput>>,
        val expected: ProductionRawLikeCampaignExecutionCore.ExpectedCounts,
        val bindings: JSONObject,
    )
    data class Readiness(val registration: Registration, val state: String, val binding: String, val implementation: String, val exposureStarted: Boolean)

    fun load(context: Context): Registration {
        val bytes = asset(); val root = JSONObject(bytes.decodeToString()); require(root.getString("campaign_id") == "production_raw_like_v1_4" && root.getString("campaign_version") == VERSION) { "CAMPAIGN_ID_VERSION_MISMATCH" }
        val policy = root.getJSONObject("execution_authorization"); require(policy.getBoolean("execution_authorized") && policy.getString("execution_scope") == "DEVELOPMENT" && policy.getString("execution_mode") == "ONE_SHOT" && policy.getInt("maximum_terminal_runs") == 1 && !policy.getBoolean("campaign_exposure_started")) { "INVALID_STATIC_AUTHORIZATION" }
        require(!root.getBoolean("held_out_access_authorized") && !root.getBoolean("physical_validation_authorized")) { "AUTHORIZATION_SCOPE_INVALID" }
        require(root.getJSONObject("schema_bindings").getString("run_state") == ProductionRawLikeCampaignRunStore.SCHEMA_VERSION && root.getJSONObject("schema_bindings").getString("terminal_report") == ProductionRawLikeCampaignTerminalReport.SCHEMA_VERSION && root.getJSONObject("schema_bindings").getString("registration") == REGISTRATION_SCHEMA) { "SCHEMA_BINDING_MISMATCH" }
        val oracleRecords = root.getJSONArray("oracle_assertions"); val byCase = oraclesByCase(oracleRecords); val cases = cases(root.getJSONArray("executable_cases"), byCase); val comparisons = comparisons(root.getJSONArray("metamorphic_matrix")); require(cases.size == 12 && oracleRecords.length() == 36 && comparisons.size == 11 && cases.map { it.seed } == (52001L..52012L).toList()) { "SCIENTIFIC_REGISTRY_INCOMPLETE" }
        require(cases.all { it.oracles == byCase.getValue(it.id) } && cases.sumOf { it.oracles.size } == 36) { "ORACLE_REGISTRY_INCOMPLETE" }
        val store = ProductionRawLikeCampaignRunStore(File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/production_raw_like_v1_4").toPath()); val digest = store.registryDigest(cases, comparisons).digest; require(digest == root.getString("registry_digest")) { "REGISTRY_DIGEST_MISMATCH" }
        val bindings = root.getJSONObject("android_execution_bindings"); require(bindings.getJSONArray("sources").length() >= 10 && root.getJSONObject("resource_semantics").getInt("candidate_cap") == 8 && root.getJSONObject("resource_semantics").getBoolean("no_selection") && root.getJSONObject("global_freezes").getString("numeric_camera_covariance") == "NUMERIC_CAMERA_COVARIANCE_NOT_ADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE") { "BINDING_OR_SCIENTIFIC_GUARD_MISMATCH" }
        return Registration(sha256(bytes), digest, cases, comparisons, ProductionRawLikeCampaignExecutionCore.ExpectedCounts(12, 36, 11), bindings)
    }

    fun readyForExposure(context: Context): Readiness {
        val registration = load(context); val root = File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/production_raw_like_v1_4"); require(!root.exists()) { "PRE_EXPOSURE_RUN_DIRECTORY_EXISTS" }
        val resolution = ProductionRawLikeCampaignExecutionComposition(context, root).dryResolve(); return Readiness(registration, "READY_FOR_EXPOSURE", resolution.binding, resolution.implementation, exposureStarted = false)
    }

    /** The actual future v1.4 execution call; requires explicit authorization and is never used by pre-exposure tests. */
    fun executeExplicitlyAuthorized(context: Context, authorization: ProductionRawLikeCampaignExecutionComposition.ExplicitAuthorization): ProductionRawLikeCampaignPersistentRunner.Summary {
        val registration = load(context); val root = File(requireNotNull(context.getExternalFilesDir(null)), "campaign_evidence/production_raw_like_v1_4"); val definition = ProductionRawLikeCampaignExecutionComposition.FutureCampaignDefinition(ProductionRawLikeCampaignRunStore.Identity("production_raw_like_v1_4", VERSION, authorization.runId, registration.manifestSha256, "android_execution_core_v1"), registration.cases, registration.comparisons, registration.expected, ProductionRawLikeCampaignTerminalReport.AdministrativeAudit("DEVELOPMENT", "ONE_SHOT", true, true, true, true)); val composition = ProductionRawLikeCampaignExecutionComposition(context, root); val summary = composition.executeExplicitlyAuthorized(definition, authorization); require(summary.state == ProductionRawLikeCampaignExecutionCore.State.TERMINAL) { "TERMINAL_REPORT_REQUIRES_TERMINAL_STATE" }; composition.finalizeTerminalReport(definition); return summary
    }

    private fun cases(array: JSONArray, oracles: Map<String, List<ProductionRawLikeCampaignExecutionCore.OracleRegistration<ProductionRawLikeAndroidExecutionAdapter.OracleContract>>>): List<ProductionRawLikeCampaignExecutionCore.CaseRegistration<ProductionRawLikeAndroidExecutionAdapter.CampaignInput, ProductionRawLikeAndroidExecutionAdapter.OracleContract>> = (0 until array.length()).map { index ->
        val item = array.getJSONObject(index); val fixture = item.getJSONObject("fixture")
        fun longs(name: String) = fixture.getJSONArray(name).let { values -> (0 until values.length()).map { values.getLong(it) } }
        val id = item.getString("case_id")
        val plan = ProductionRawLikeFixtureGenerator.Plan(id, ProductionRawLikeFixtureGenerator.VideoBase.valueOf(fixture.getString("video_base")), longs("presentation_times_us"), longs("camera_times_ns"), ProductionRawLikeFixtureGenerator.AudioState.valueOf(fixture.getString("audio")), ProductionRawLikeFixtureGenerator.ImuState.valueOf(fixture.getString("imu")), fixture.getBoolean("corrupt_video_after_manifest"))
        ProductionRawLikeCampaignExecutionCore.CaseRegistration(id, item.getLong("seed"), ProductionRawLikeAndroidExecutionAdapter.CampaignInput(case = ProductionRawLikeAndroidExecutionAdapter.CaseInput(plan, mapOf("case_id" to id, "seed" to item.getLong("seed").toString()))), requireNotNull(oracles[id]) { "MISSING_CASE_ORACLES:$id" })
    }
    private fun oraclesByCase(array: JSONArray): Map<String, List<ProductionRawLikeCampaignExecutionCore.OracleRegistration<ProductionRawLikeAndroidExecutionAdapter.OracleContract>>> = (0 until array.length()).map { index -> array.getJSONObject(index) }.groupBy { it.getString("case_id") }.mapValues { (_, values) -> values.map { value -> ProductionRawLikeCampaignExecutionCore.OracleRegistration(value.getString("id"), value.getString("type"), ProductionRawLikeAndroidExecutionAdapter.OracleContract.FrozenImplementation(value.getString("implementation_id"), value.getString("expected_property"))) } }
    private fun comparisons(array: JSONArray): List<ProductionRawLikeCampaignExecutionCore.ComparisonRegistration<ProductionRawLikeAndroidExecutionAdapter.CampaignInput>> = (0 until array.length()).flatMap { row ->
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
    private fun asset(): ByteArray = InstrumentationRegistry.getInstrumentation().context.assets.open(MANIFEST_ASSET).use { it.readBytes() }
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
}
