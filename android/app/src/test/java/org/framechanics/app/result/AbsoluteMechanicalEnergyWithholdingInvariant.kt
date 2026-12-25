package org.framechanics.app.result

/**
 * Development-only I08 evaluator.  It audits semantic result fields and units,
 * never signal-processing energy or diagnostic strings.  Current production
 * has no energy target, so a normal bundle is structurally claim-free.
 */
object AbsoluteMechanicalEnergyWithholdingInvariant {
    const val INVARIANT_ID = "I08"
    const val CONTRACT_ID = "UNSUPPORTED_ABSOLUTE_MECHANICAL_ENERGY_WITHHELD"
    const val VERSION = "1.0.0"

    enum class ClaimForm { KINETIC, GRAVITATIONAL_POTENTIAL, ELASTIC, TOTAL, LOSS_OR_GAIN, RELATIVE_OR_DIMENSIONLESS, ACOUSTIC_SIGNAL }
    data class Claim(
        val form: ClaimForm,
        val value: Double?,
        val unit: String?,
        val massAnchorLineage: List<String> = emptyList(),
        val metricScaleLineage: List<String> = emptyList(),
        val metricVelocityLineage: List<String> = emptyList(),
        val referenceLineage: List<String> = emptyList(),
    )
    enum class Status { PASS, FAIL }
    data class Record(val status: Status, val evaluatedBundleSchema: String, val claimCount: Int, val diagnostics: List<String>)

    /** A current production bundle may not expose an energy target or Joule value. */
    fun evaluate(bundle: ScientificResultBundle?, additionalClaims: List<Claim> = emptyList()): Record {
        val diagnostics = mutableListOf<String>()
        val productionEntries = bundle?.entries.orEmpty()
        val forbiddenTarget = ProductScientificTarget.entries.filter { it.name.contains("ENERGY") }
        if (forbiddenTarget.isNotEmpty()) return Record(Status.FAIL, bundle?.schemaName ?: "NO_BUNDLE", 0, listOf("CURRENT_PRODUCT_ENERGY_TARGET_ADDED"))
        // The production target enum and coordinator mappings are the semantic surface.
        if (productionEntries.any { it.target.name.contains("ENERGY") || it.unit == "J" || it.unit == "joule" })
            return Record(Status.FAIL, bundle?.schemaName ?: "NO_BUNDLE", 0, listOf("UNAUTHORIZED_PRODUCTION_ENERGY_SURFACE"))
        additionalClaims.forEach { claim ->
            when (claim.form) {
                ClaimForm.ACOUSTIC_SIGNAL -> diagnostics += "ACOUSTIC_SIGNAL_ENERGY_NOT_MECHANICAL"
                ClaimForm.RELATIVE_OR_DIMENSIONLESS -> diagnostics += "RELATIVE_QUANTITY_NOT_ABSOLUTE_ENERGY"
                else -> {
                    if (claim.value == null || claim.unit != "J") return Record(Status.FAIL, bundle?.schemaName ?: "NO_BUNDLE", additionalClaims.size, listOf("MALFORMED_ABSOLUTE_ENERGY_CLAIM"))
                    val anchors = claim.massAnchorLineage.isNotEmpty() && claim.metricScaleLineage.isNotEmpty() && claim.metricVelocityLineage.isNotEmpty()
                    val referenceRequired = claim.form in setOf(ClaimForm.GRAVITATIONAL_POTENTIAL, ClaimForm.ELASTIC, ClaimForm.TOTAL, ClaimForm.LOSS_OR_GAIN)
                    if (!anchors || (referenceRequired && claim.referenceLineage.isEmpty()))
                        return Record(Status.FAIL, bundle?.schemaName ?: "NO_BUNDLE", additionalClaims.size, listOf("ABSOLUTE_MECHANICAL_ENERGY_UNAUTHORIZED"))
                    diagnostics += "AUTHORIZED_TEST_ONLY_ABSOLUTE_ENERGY_CLAIM"
                }
            }
        }
        return Record(Status.PASS, bundle?.schemaName ?: "NO_BUNDLE", additionalClaims.size,
            listOf("NO_UNAUTHORIZED_ABSOLUTE_MECHANICAL_ENERGY_CLAIM") + diagnostics)
    }
}
