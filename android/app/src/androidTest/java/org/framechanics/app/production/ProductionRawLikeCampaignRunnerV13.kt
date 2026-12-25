package org.framechanics.app.production

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * v1.3's administrative campaign boundary.  Authorization is static frozen policy;
 * exposure is a later explicit one-shot action recorded in run evidence.  This class
 * deliberately does not auto-create a raw fixture or invoke Submit during readiness.
 */
internal object ProductionRawLikeCampaignRunnerV13 {
    const val ID = "production_raw_like_campaign_runner"
    const val VERSION = "1.1.0"
    const val MANIFEST_ASSET = "production_raw_like_v1_3.json"
    const val SCIENTIFIC_PARENT_ASSET = "production_raw_like_v1_2.json"
    const val EXECUTION_BINDING_COMPLETE = "EXECUTION_BINDING_COMPLETE"

    enum class RunState { NOT_STARTED, ACTIVE, TERMINAL }
    enum class Decision { READY_FOR_EXPOSURE, RESUME_REQUIRED }

    data class ExpectedBindings(
        val manifestSha256: String,
        val scientificParentSha256: String,
        val generatorSha256: String,
        val evaluatorSha256: String,
        val harnessSha256: String,
        val resourceSha256: String,
        val runnerSha256: String,
    )

    data class Policy(
        val campaignId: String,
        val campaignVersion: String,
        val executionAuthorized: Boolean,
        val executionScope: String,
        val executionMode: String,
        val maximumTerminalRuns: Int,
        val exposureStarted: Boolean,
        val heldOutAuthorized: Boolean,
        val physicalAuthorized: Boolean,
        val scientificParentSha256: String,
        val generatorSha256: String,
        val evaluatorSha256: String,
        val harnessSha256: String,
        val resourceSha256: String,
        val runnerSha256: String,
    )

    data class Registration(val policy: Policy, val caseCount: Int, val oracleCount: Int, val metamorphicCount: Int, val seeds: List<Int>)
    data class PreExposureReadiness(val decision: Decision, val registration: Registration, val dynamicRunState: RunState)

    fun prepareForExplicitExposure(context: Context, expected: ExpectedBindings, observedRunState: RunState = inspectRunState(context)): PreExposureReadiness {
        val registration = loadAndRegister(expected)
        validatePolicy(registration.policy)
        return when (observedRunState) {
            RunState.NOT_STARTED -> PreExposureReadiness(Decision.READY_FOR_EXPOSURE, registration, observedRunState)
            RunState.ACTIVE -> PreExposureReadiness(Decision.RESUME_REQUIRED, registration, observedRunState)
            RunState.TERMINAL -> error("TERMINAL_RUN_ALREADY_EXISTS")
        }
    }

    /** Reads only run-state evidence. It cannot create a run, fixture, or exposure transition. */
    fun inspectRunState(context: Context): RunState {
        val root = context.getExternalFilesDir(null) ?: return RunState.NOT_STARTED
        val campaign = File(root, "campaign_evidence/production_raw_like_v1_3")
        if (!campaign.isDirectory) return RunState.NOT_STARTED
        val states = campaign.listFiles().orEmpty().mapNotNull { directory ->
            val state = File(directory, "run_state.json")
            runCatching { JSONObject(state.readText()).getString("state") }.getOrNull()
        }
        return when {
            states.any { it == "TERMINAL" } -> RunState.TERMINAL
            states.any { it == "ACTIVE" || it == "EXPOSURE_STARTED" } -> RunState.ACTIVE
            else -> RunState.NOT_STARTED
        }
    }

    internal fun validatePolicy(policy: Policy) {
        require(policy.campaignId == "production_raw_like_v1_3" && policy.campaignVersion == "1.3.0") { "CAMPAIGN_ID_VERSION_MISMATCH" }
        require(policy.executionAuthorized) { "EXECUTION_NOT_AUTHORIZED" }
        require(policy.executionScope == "DEVELOPMENT") { "EXECUTION_SCOPE_INVALID" }
        require(policy.executionMode == "ONE_SHOT" && policy.maximumTerminalRuns == 1) { "ONE_SHOT_POLICY_INVALID" }
        require(!policy.exposureStarted) { "FROZEN_POLICY_MUST_NOT_RECORD_EXPOSURE" }
        require(!policy.heldOutAuthorized) { "HELD_OUT_EXECUTION_NOT_AUTHORIZED" }
        require(!policy.physicalAuthorized) { "PHYSICAL_VALIDATION_NOT_AUTHORIZED" }
    }

    private fun loadAndRegister(expected: ExpectedBindings): Registration {
        val manifestBytes = asset(MANIFEST_ASSET)
        require(sha256(manifestBytes) == expected.manifestSha256) { "MANIFEST_BINDING_MISMATCH" }
        val manifest = JSONObject(manifestBytes.decodeToString())
        val binding = manifest.getJSONObject("execution_runner_binding")
        val policyJson = manifest.getJSONObject("execution_authorization")
        val parent = manifest.getJSONObject("scientific_definition_parent")
        val policy = Policy(
            manifest.getString("campaign_id"), manifest.getString("campaign_version"), policyJson.getBoolean("execution_authorized"),
            policyJson.getString("execution_scope"), policyJson.getString("execution_mode"), policyJson.getInt("maximum_terminal_runs"),
            policyJson.getBoolean("campaign_exposure_started"), manifest.getBoolean("held_out_access_authorized"), manifest.getBoolean("physical_validation_authorized"),
            parent.getString("manifest_sha256"), manifest.getJSONObject("fixture_freeze_strategy").getString("generator_source_sha256"),
            manifest.getJSONObject("evaluator").getString("source_sha256"), manifest.getJSONObject("production_harness").getString("source_sha256"),
            manifest.getJSONObject("production_resource_binding").getString("source_tree_sha256"), binding.getString("runner_source_sha256"),
        )
        require(policy.scientificParentSha256 == expected.scientificParentSha256) { "SCIENTIFIC_PARENT_BINDING_MISMATCH" }
        require(policy.generatorSha256 == expected.generatorSha256) { "GENERATOR_BINDING_MISMATCH" }
        require(policy.evaluatorSha256 == expected.evaluatorSha256) { "EVALUATOR_BINDING_MISMATCH" }
        require(policy.harnessSha256 == expected.harnessSha256) { "HARNESS_BINDING_MISMATCH" }
        require(policy.resourceSha256 == expected.resourceSha256) { "RESOURCE_BINDING_MISMATCH" }
        require(policy.runnerSha256 == expected.runnerSha256) { "RUNNER_BINDING_MISMATCH" }
        val parentJson = JSONObject(asset(SCIENTIFIC_PARENT_ASSET).decodeToString())
        require(sha256(asset(SCIENTIFIC_PARENT_ASSET)) == policy.scientificParentSha256) { "SCIENTIFIC_PARENT_ASSET_MISMATCH" }
        val cases = parentJson.getJSONArray("executable_cases")
        val oracles = parentJson.getJSONArray("oracle_assertions")
        val matrix = parentJson.getJSONArray("metamorphic_matrix")
        val seeds = (0 until cases.length()).map { cases.getJSONObject(it).getInt("seed") }
        require(cases.length() == 12 && oracles.length() == 36 && (0 until matrix.length()).sumOf { matrix.getJSONObject(it).getJSONArray("cases").length() } == 11) { "SCIENTIFIC_REGISTRY_INCOMPLETE" }
        require(seeds == (52001..52012).toList()) { "SCIENTIFIC_SEED_ORDER_MISMATCH" }
        return Registration(policy, cases.length(), oracles.length(), 11, seeds)
    }

    private fun asset(name: String): ByteArray = InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { it.readBytes() }
    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
}
