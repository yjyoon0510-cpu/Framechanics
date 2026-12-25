package org.framechanics.app.result

/** Deterministic V7 verification registry. Invocation is supplied only by the matching typed adapter. */
object InvariantExecutionRegistryV7 {
    enum class Surface { JVM, ANDROID_INSTRUMENTATION }
    data class Entry(
        val id: String,
        val contract: String,
        val evaluator: String,
        val surface: Surface,
        val evidenceDependencies: List<String>,
        val resultAdapter: String,
        val ordinal: Int,
        val callbackBindingIdentity: String = "V7_CALLBACK_UNBOUND",
        val resultSchema: String = "V7InvariantRecord/v1",
    )

    val entries = listOf(
        Entry("I01", CorruptMandatoryEvidenceInvariant.CONTRACT, "CorruptMandatoryEvidenceInvariant.evaluate", Surface.ANDROID_INSTRUMENTATION,
            listOf("Gate2SessionAdmission", "SubmitScientificAdmission"), "CORRUPT_MANDATORY_EVIDENCE_TYPED_ADAPTER", 1, "V7_CALLBACK_I01"),
        Entry("I02", ExplicitHypothesisCoverageInvariant.CONTRACT, "ExplicitHypothesisCoverageInvariant.evaluate", Surface.JVM,
            listOf("ScientificExecutionTrace", "ScientificPruningAccounting"), "HYPOTHESIS_COVERAGE_TYPED_ADAPTER", 2, "V7_CALLBACK_I02"),
        Entry("I03", RelativeScoreInvariant.CONTRACT, "RelativeScoreInvariant.evaluate", Surface.JVM,
            listOf("TypedEvidenceArtifact:SYNCHRONIZATION_ASSOCIATION"), "RELATIVE_SCORE_TYPED_ADAPTER", 3, "V7_CALLBACK_I03"),
        Entry("I04", CameraCovarianceWithholdingInvariant.CONTRACT, "CameraCovarianceWithholdingInvariant.evaluate", Surface.JVM,
            listOf("TypedEvidenceArtifact:CAMERA_CALIBRATION", "ScientificResultBundle"), "CAMERA_COVARIANCE_TYPED_ADAPTER", 4, "V7_CALLBACK_I04"),
        Entry("I05", SubmitBoundaryInvariant.CONTRACT, "SubmitBoundaryInvariant.evaluate", Surface.ANDROID_INSTRUMENTATION,
            listOf("SubmitScientificExecutionRequest", "SubmitSafeScientificExecutor"), "SUBMIT_BOUNDARY_TYPED_ADAPTER", 5, "V7_CALLBACK_I05"),
        Entry("I06", ProvenanceOrderingInvariant.CONTRACT, "ProvenanceOrderingInvariant.evaluate", Surface.JVM,
            listOf("TypedEvidenceArtifact:SYNCHRONIZATION_ASSOCIATION", "renamed/permuted counterpart"), "PROVENANCE_ORDER_TYPED_ADAPTER", 6, "V7_CALLBACK_I06"),
        Entry("I07", AbsoluteMassWithholdingInvariant.CONTRACT, "AbsoluteMassWithholdingInvariant.evaluate", Surface.JVM,
            listOf("GeneralizedMassTargetResult:absolute", "GeneralizedMassTargetResult:ratio"), "MASS_GAUGE_TYPED_ADAPTER", 7, "V7_CALLBACK_I07"),
        Entry("I08", AbsoluteMechanicalEnergyWithholdingInvariant.CONTRACT_ID, "AbsoluteMechanicalEnergyWithholdingInvariant.evaluate", Surface.JVM,
            listOf("ScientificResultBundle", "test-only energy claims"), "MECHANICAL_ENERGY_TYPED_ADAPTER", 8, "V7_CALLBACK_I08"),
        Entry("I09", AbsoluteForceWithholdingInvariant.CONTRACT, "AbsoluteForceWithholdingInvariant.evaluate", Surface.JVM,
            listOf("ProductScientificTarget", "ScientificResultBundle"), "FORCE_WITHHOLDING_TYPED_ADAPTER", 9, "V7_CALLBACK_I09"),
    )

    fun checked(entries: List<Entry> = this.entries): List<Entry> {
        require(entries.size == 9) { "INVARIANT_REGISTRY_CARDINALITY_NOT_NINE" }
        require(entries.map { it.id }.toSet() == (1..9).map { "I%02d".format(it) }.toSet()) { "INVARIANT_REGISTRY_MISSING_OR_UNKNOWN_ID" }
        require(entries.map { it.id }.distinct().size == entries.size) { "INVARIANT_REGISTRY_DUPLICATE_ID" }
        require(entries.map { it.contract }.distinct().size == entries.size) { "INVARIANT_REGISTRY_DUPLICATE_CONTRACT" }
        require(entries.map { it.ordinal } == (1..9).toList()) { "INVARIANT_REGISTRY_ORDER_INVALID" }
        require(entries.map { it.callbackBindingIdentity }.distinct().size == entries.size) { "INVARIANT_REGISTRY_DUPLICATE_CALLBACK_BINDING" }
        require(entries.all { it.evaluator.isNotBlank() && it.resultAdapter.isNotBlank() && it.callbackBindingIdentity.isNotBlank() && it.resultSchema == "V7InvariantRecord/v1" && it.evidenceDependencies.isNotEmpty() }) { "INVARIANT_REGISTRY_INCOMPLETE_BINDING" }
        return entries
    }
}
