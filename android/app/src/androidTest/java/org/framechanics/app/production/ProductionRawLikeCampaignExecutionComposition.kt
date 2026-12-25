package org.framechanics.app.production

import android.content.Context
import java.io.File

/** Future-run composition only. Registrations and authorization are supplied by a later frozen campaign. */
internal class ProductionRawLikeCampaignExecutionComposition(private val context: Context, private val evidenceRoot: File) {
    data class FutureCampaignDefinition(
        val identity: ProductionRawLikeCampaignRunStore.Identity,
        val cases: List<ProductionRawLikeCampaignExecutionCore.CaseRegistration<ProductionRawLikeAndroidExecutionAdapter.CampaignInput, ProductionRawLikeAndroidExecutionAdapter.OracleContract>>,
        val comparisons: List<ProductionRawLikeCampaignExecutionCore.ComparisonRegistration<ProductionRawLikeAndroidExecutionAdapter.CampaignInput>>,
        val expected: ProductionRawLikeCampaignExecutionCore.ExpectedCounts,
        val audit: ProductionRawLikeCampaignTerminalReport.AdministrativeAudit,
    )
    data class ExplicitAuthorization(val campaignManifestAuthorized: Boolean, val runId: String, val heldOutAuthorized: Boolean, val physicalValidationAuthorized: Boolean)

    private val adapter = ProductionRawLikeAndroidExecutionAdapter(context)
    fun dryResolve() = adapter.dryResolve()
    fun build(definition: FutureCampaignDefinition): ProductionRawLikeCampaignPersistentRunner<ProductionRawLikeAndroidExecutionAdapter.CampaignInput, ProductionRawLikeAndroidExecutionAdapter.OracleContract, ProductionRawLikeAndroidExecutionAdapter.ExecutionEnvelope> {
        require(definition.identity.runId.isNotBlank()) { "RUN_ID_REQUIRED" }
        val store = ProductionRawLikeCampaignRunStore(evidenceRoot.toPath())
        return ProductionRawLikeCampaignPersistentRunner(store, definition.identity, definition.cases, definition.comparisons, adapter.caseExecutor(), adapter.oracleEvaluator(), adapter.metamorphicExecutor(), adapter.canonicalComparator(), adapter.codec(), definition.expected)
    }
    /** The only execution-capable path. It is deliberately not called by administrative validation. */
    fun executeExplicitlyAuthorized(definition: FutureCampaignDefinition, authorization: ExplicitAuthorization): ProductionRawLikeCampaignPersistentRunner.Summary {
        require(authorization.campaignManifestAuthorized) { "EXPLICIT_CAMPAIGN_AUTHORIZATION_REQUIRED" }
        require(!authorization.heldOutAuthorized && !authorization.physicalValidationAuthorized) { "AUTHORIZATION_SCOPE_INVALID" }
        require(authorization.runId == definition.identity.runId) { "RUN_ID_BINDING_MISMATCH" }
        return build(definition).execute()
    }
    fun finalizeTerminalReport(definition: FutureCampaignDefinition): ProductionRawLikeCampaignTerminalReport.Report = ProductionRawLikeCampaignTerminalReport(ProductionRawLikeCampaignRunStore(evidenceRoot.toPath()), evidenceRoot.toPath()).finalize(definition.identity.runId, definition.expected, definition.audit)
}
