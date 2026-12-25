package org.framechanics.app.result

import org.framechanics.app.gate8.material.LineageBoundGeneralizedMassMaterialProduct
import org.framechanics.app.lineage.ScientificLineageDigests

data class ScientificCoordinatorAuditResult(val accepted: Boolean, val diagnostics: List<String>)

object ScientificCoordinatorAudit {
    fun audit(bundle: ScientificResultBundle, source: LineageBoundGeneralizedMassMaterialProduct): ScientificCoordinatorAuditResult {
        val failures = mutableListOf<String>(); val nodeIds = source.context.graph.nodes.map { it.nodeId }.toSet()
        if (bundle.sourceGate8RootSha256 != source.resultSha256) failures += "ROOT_DIGEST_MISMATCH"
        if (ScientificLineageDigests.sha256(source.productJson.toByteArray()) != source.resultSha256) failures += "ROOT_PAYLOAD_HASH_MISMATCH"
        bundle.entries.forEach { entry ->
            if (entry.sourceGate8RootSha256 != bundle.sourceGate8RootSha256) failures += "ENTRY_ROOT_MISMATCH:${entry.entryId}"
            if (!nodeIds.containsAll(entry.sourceScientificNodeIds)) failures += "MISSING_SOURCE_NODE:${entry.entryId}"
            if (entry.derivationSha256.isBlank() || entry.sourceAlgorithmId.isBlank()) failures += "INCOMPLETE_PROVENANCE:${entry.entryId}"
            if (entry.kind in setOf(ScientificResultEntryKind.RATIO, ScientificResultEntryKind.RELATIVE_COMPONENT) && entry.unit?.lowercase() in setOf("kg", "kilogram")) failures += "RELATIVE_MASS_LABELLED_ABSOLUTE:${entry.entryId}"
            if (entry.kind == ScientificResultEntryKind.PROPERTY_MANIFOLD && entry.value != null) failures += "MANIFOLD_COLLAPSED_TO_SCALAR:${entry.entryId}"
            if (entry.gauges.isNotEmpty() && entry.strength == ScientificResultStrength.IDENTIFIED_ABSOLUTE_VALUE) failures += "SURVIVING_GAUGE_WITH_ABSOLUTE_VALUE:${entry.entryId}"
            if (entry.validationStatus in setOf("EXPERIMENTALLY_VALIDATED", "PHYSICALLY_VALIDATED")) failures += "FORBIDDEN_VALIDATION_PROMOTION:${entry.entryId}"
            if (entry.availability != ScientificTargetAvailability.AVAILABLE && entry.value != null) failures += "REFUSAL_CARRIES_VALUE:${entry.entryId}"
            if (entry.conditionSet.identityTopologyId != entry.identityTopologyId || entry.conditionSet.globalHypothesisId != entry.globalHypothesisId) failures += "CONDITION_SCOPE_MISMATCH:${entry.entryId}"
            if (entry.warningsOrRefusalReasons.any { it.contains("confidence", true) && it.contains('%') }) failures += "GENERIC_CONFIDENCE_PERCENTAGE:${entry.entryId}"
        }
        return ScientificCoordinatorAuditResult(failures.isEmpty(), if (failures.isEmpty()) listOf("LINEAGE_INTEGRITY_VERIFIED",
            "UNIT_AND_GAUGE_SAFETY_VERIFIED", "NO_FORBIDDEN_VALIDATION_PROMOTION", "CONDITIONAL_HYPOTHESIS_SCOPE_RETAINED",
            "NO_GENERIC_CONFIDENCE_PERCENTAGE") else failures.distinct())
    }
}

object ScientificResultSummarizer {
    fun summarize(bundle: ScientificResultBundle): List<String> = bundle.entries.sortedWith(compareBy<ScientificResultEntry>(
        { it.target.name }, { it.conditionSet.canonicalKey() }, { it.entryId })).map { entry ->
        if (entry.availability == ScientificTargetAvailability.AVAILABLE)
            listOf(entry.target.name, entry.strength.name, entry.value?.let { "value=$it ${entry.unit.orEmpty()}" },
                entry.ordering?.let { "ordering=$it" }, entry.equation?.let { "manifold=$it" }, "conditional_on=${entry.conditionSet.canonicalKey()}")
                .filterNotNull().joinToString("; ")
        else "${entry.target.name}; ${entry.availability.name}; reasons=${entry.warningsOrRefusalReasons.sorted().joinToString(",")}" }
}
