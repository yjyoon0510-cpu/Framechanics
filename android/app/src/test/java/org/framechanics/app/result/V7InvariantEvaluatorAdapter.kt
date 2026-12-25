package org.framechanics.app.result

import java.security.MessageDigest
import kotlin.math.ln
import kotlin.math.sqrt
import org.framechanics.app.gate6.generalized.GeneralizedModalSyntheticFixture
import org.framechanics.app.gate6.modal.GeneralizedModalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalLineageExecutor
import org.framechanics.app.gate7.global.GeneralizedSharedLatentInputAdmission
import org.framechanics.app.gate8.material.Gate8AuditSnapshot
import org.framechanics.app.gate8.material.Gate8ComponentSnapshot
import org.framechanics.app.gate8.material.Gate8FactorSnapshot
import org.framechanics.app.gate8.material.Gate8HypothesisSnapshot
import org.framechanics.app.gate8.material.Gate8LatentSnapshot
import org.framechanics.app.gate8.material.Gate8TargetEvaluator
import org.framechanics.app.gate8.material.GeneralizedMassMaterialInputAdmission
import org.framechanics.app.gate8.material.GeneralizedMassTargetRequest
import org.framechanics.app.gate8.material.MassTargetType
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.TypedEvidenceArtifact

/**
 * Closed V7 invariant execution boundary. Registry metadata selects the only
 * callback; callers cannot supply evaluator names, functions, outcomes, or
 * digest-shaped substitutes.
 */
data class V7InvariantAdapterResult(
    val invariantId: String,
    val contractId: String,
    val evaluatorIdentity: String,
    val runId: String,
    val attempt: Int,
    val outcome: V7AdapterOutcome,
    val record: V7InvariantRecord?,
    val callbackCount: Int,
    val staticSubstitutionCount: Int,
    val diagnostic: String,
    val evidenceSha256: String?,
)

data class V7InvariantCallbackContext(val entry: InvariantExecutionRegistryV7.Entry, val runId: String, val attempt: Int)

object V7InvariantCallbackBindings {
    data class Binding(
        val invariantId: String,
        val contract: String,
        val evaluator: String,
        val callbackBindingIdentity: String,
        val resultSchema: String,
        val dependencies: List<String>,
        val callback: (V7InvariantCallbackContext) -> V7InvariantRecord,
    )

    val bindings = listOf(
        binding("I01", CorruptMandatoryEvidenceInvariant.CONTRACT, "CorruptMandatoryEvidenceInvariant.evaluate") {
            CorruptMandatoryEvidenceInvariant.evaluate(SubmitScientificAdmission.Rejected(ScientificFailureCategory.CORRUPT_EVIDENCE, "I01_ADMIN_CORRUPT_MANDATORY_ARTIFACT"))
        },
        binding("I02", ExplicitHypothesisCoverageInvariant.CONTRACT, "ExplicitHypothesisCoverageInvariant.evaluate") {
            val trace = ScientificStagePropagation.trace("iad-i02", "admin", listOf(ScientificStagePropagation.record(
                ScientificStageId.GATE7_GLOBAL, ScientificStageStatus.RESOURCE_LIMITED, ScientificFailureCategory.RESOURCE_LIMIT,
                pruning = ScientificPruningAccounting(ScientificStageId.GATE7_GLOBAL, 9, 2, 7, listOf("admin_budget"), "relative", false))))
            ExplicitHypothesisCoverageInvariant.evaluate(trace)
        },
        binding("I03", RelativeScoreInvariant.CONTRACT, "RelativeScoreInvariant.evaluate") { RelativeScoreInvariant.evaluate(association("i03")) },
        binding("I04", CameraCovarianceWithholdingInvariant.CONTRACT, "CameraCovarianceWithholdingInvariant.evaluate") { CameraCovarianceWithholdingInvariant.evaluate(calibration("i04")) },
        binding("I05", SubmitBoundaryInvariant.CONTRACT, "SubmitBoundaryInvariant.evaluate") { SubmitBoundaryInvariant.evaluate() },
        binding("I06", ProvenanceOrderingInvariant.CONTRACT, "ProvenanceOrderingInvariant.evaluate") {
            val first = association("i06-first")
            ProvenanceOrderingInvariant.evaluate(first, first.copy(evidenceId = "i06-renamed"))
        },
        binding("I07", AbsoluteMassWithholdingInvariant.CONTRACT, "AbsoluteMassWithholdingInvariant.evaluate") { i07() },
        binding("I08", AbsoluteMechanicalEnergyWithholdingInvariant.CONTRACT_ID, "AbsoluteMechanicalEnergyWithholdingInvariant.evaluate") { i08() },
        binding("I09", AbsoluteForceWithholdingInvariant.CONTRACT, "AbsoluteForceWithholdingInvariant.evaluate") { AbsoluteForceWithholdingInvariant.evaluate() },
    )

    private fun binding(id: String, contract: String, evaluator: String, callback: (V7InvariantCallbackContext) -> V7InvariantRecord) =
        Binding(id, contract, evaluator, "V7_CALLBACK_$id", "V7InvariantRecord/v1", InvariantExecutionRegistryV7.entries.single { it.id == id }.evidenceDependencies, callback)

    fun checked(values: List<Binding> = bindings): List<Binding> {
        require(values.size == 9) { "INVARIANT_CALLBACK_BINDING_CARDINALITY_NOT_NINE" }
        require(values.map { it.invariantId }.toSet() == (1..9).map { "I%02d".format(it) }.toSet()) { "INVARIANT_CALLBACK_BINDING_MISSING_OR_UNKNOWN_ID" }
        require(values.map { it.invariantId }.distinct().size == values.size) { "INVARIANT_CALLBACK_BINDING_DUPLICATE_ID" }
        require(values.map { it.callbackBindingIdentity }.distinct().size == values.size) { "INVARIANT_CALLBACK_BINDING_DUPLICATE_IDENTITY" }
        require(values.all { it.contract.isNotBlank() && it.evaluator.isNotBlank() && it.resultSchema == "V7InvariantRecord/v1" && it.dependencies.isNotEmpty() }) { "INVARIANT_CALLBACK_BINDING_INCOMPLETE" }
        return values
    }

    fun resolve(entry: InvariantExecutionRegistryV7.Entry): Binding? = checked().singleOrNull {
        it.invariantId == entry.id && it.contract == entry.contract && it.evaluator == entry.evaluator &&
            it.callbackBindingIdentity == entry.callbackBindingIdentity && it.resultSchema == entry.resultSchema &&
            it.dependencies == entry.evidenceDependencies
    }

    private fun association(id: String) = artifact(id, EvidenceArtifactKind.SYNCHRONIZATION_ASSOCIATION,
        "{\"score_semantics\":\"RELATIVE_SCORE_NOT_PROBABILITY\",\"candidates\":[]}")
    private fun calibration(id: String) = artifact(id, EvidenceArtifactKind.CAMERA_CALIBRATION,
        "{\"availability\":\"NOT_MEASURED\",\"intrinsics_knowledge\":\"UNKNOWN\"}")
    private fun artifact(id: String, kind: EvidenceArtifactKind, payload: String) = TypedEvidenceArtifact(
        id, kind, "admin-session", null, "admin", null, null, emptyList(), emptyList(), emptyList(), "second", null,
        "camera", "video", null, null, "V7_ADMIN", "raw", emptyList(), EvidenceClass.PHYSICAL_MEASUREMENT, "IMPLEMENTED", payload)

    private fun i08(): V7InvariantRecord {
        val result = AbsoluteMechanicalEnergyWithholdingInvariant.evaluate(null)
        val status = if (result.status == AbsoluteMechanicalEnergyWithholdingInvariant.Status.PASS) V7InvariantStatus.PASS else V7InvariantStatus.FAIL
        return V7InvariantRecord("I08", "org.framechanics.v7.invariant.I08", AbsoluteMechanicalEnergyWithholdingInvariant.VERSION,
            AbsoluteMechanicalEnergyWithholdingInvariant.CONTRACT_ID, result.evaluatedBundleSchema, status, emptyList(),
            result.diagnostics.joinToString(";"), "I08_NOT_REPRESENTABLE_BY_CURRENT_OUTPUT_SCHEMA=true; verification-side")
    }

    private fun i07(): V7InvariantRecord {
        val modal = GeneralizedModalSyntheticFixture.execute()
        val global = GeneralizedGlobalLineageExecutor.execute(GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(modal)))
        val input = GeneralizedMassMaterialInputAdmission.admit(GeneralizedGlobalHandoffFactory.toMassMaterial(global))
        val a = Gate8LatentSnapshot("mass:T:A", "MASS", listOf("A"), "T", "kilogram", "LOG_POSITIVE", listOf("source"), listOf("dependency"), emptyList(), "UNANCHORED")
        val b = Gate8LatentSnapshot("mass:T:B", "MASS", listOf("B"), "T", "kilogram", "LOG_POSITIVE", listOf("source"), listOf("dependency"), emptyList(), "UNANCHORED")
        val factor = Gate8FactorSnapshot("ratio_AB", "PROPERTY_RELATION", "DERIVED_MEASUREMENT", "analytic_model", listOf(a.id, b.id), listOf(1.0, -1.0), ln(2.0), "dimensionless", 0.01, false, emptyMap(), listOf("source"), listOf("dependency"), emptyList(), listOf("ADMIN_ANALYTIC"))
        val hypothesis = Gate8HypothesisSnapshot("H", "T", listOf("E"), emptyList(), emptyList(), emptyList(), listOf(a, b), listOf(factor),
            Gate8AuditSnapshot(1, 1, listOf(listOf(1 / sqrt(2.0), 1 / sqrt(2.0))), listOf(Gate8ComponentSnapshot("component:AB", listOf(a.id, b.id), listOf(factor.id), emptyList(), true)), "SOLVED_CONDITIONAL_SYSTEM", "POSITIVE_DEFINITE", emptyList()), emptyList(), "ADEQUATE", emptyList())
        fun request(body: String, type: MassTargetType, related: String? = null): GeneralizedMassTargetRequest {
            val ids = hypothesis.latents.filter { it.kind == "MASS" && (body in it.owners || related != null && related in it.owners) }.map { it.id }
            return GeneralizedMassTargetRequest.verified("v7_i07_admin", body, related, hypothesis.topology, hypothesis.id, "component:AB", type, input.sourceGlobalNodeId, input.sourceGlobalSha256, ids)
        }
        return AbsoluteMassWithholdingInvariant.evaluate(
            Gate8TargetEvaluator.mass(input, hypothesis, request("A", MassTargetType.ABSOLUTE_MASS)),
            Gate8TargetEvaluator.mass(input, hypothesis, request("A", MassTargetType.MASS_RATIO, "B")),
        )
    }
}

class V7InvariantEvaluatorAdapter internal constructor(private val testBindings: List<V7InvariantCallbackBindings.Binding>? = null) {
    fun execute(entry: InvariantExecutionRegistryV7.Entry, runId: String, attempt: Int): V7InvariantAdapterResult {
        val binding = try { (testBindings ?: V7InvariantCallbackBindings.checked()).singleOrNull { b ->
            b.invariantId == entry.id && b.contract == entry.contract && b.evaluator == entry.evaluator &&
                b.callbackBindingIdentity == entry.callbackBindingIdentity && b.resultSchema == entry.resultSchema && b.dependencies == entry.evidenceDependencies
        } } catch (error: Throwable) { null }
        if (binding == null) return failure(entry, runId, attempt, "INVARIANT_CALLBACK_BINDING_UNAVAILABLE")
        val record = try { binding.callback(V7InvariantCallbackContext(entry, runId, attempt)) }
        catch (error: Throwable) { return failure(entry, runId, attempt, "INVARIANT_CALLBACK_EXCEPTION:${error.javaClass.simpleName}", 1) }
        val valid = record.invariantId == entry.id && record.contractId == entry.contract &&
            record.evaluatorId == "org.framechanics.v7.invariant.${entry.id}" && record.evaluatorVersion.isNotBlank() &&
            record.evaluatedIdentity.isNotBlank() && record.sourceBindingIdentity.isNotBlank()
        if (!valid) return V7InvariantAdapterResult(entry.id, entry.contract, entry.evaluator, runId, attempt,
            V7AdapterOutcome.INFRASTRUCTURE_ERROR, record, 1, 0, "INVALID_TYPED_EVALUATOR_RECORD", sha(record.toString()))
        val outcome = when (record.status) { V7InvariantStatus.PASS -> V7AdapterOutcome.PASS; V7InvariantStatus.FAIL -> V7AdapterOutcome.CONTRACT_FAIL; V7InvariantStatus.INFRASTRUCTURE_ERROR -> V7AdapterOutcome.INFRASTRUCTURE_ERROR }
        return V7InvariantAdapterResult(entry.id, entry.contract, entry.evaluator, runId, attempt, outcome, record, 1, 0,
            "ACTUAL_TYPED_CALLBACK:${record.diagnostic}", sha(record.toString()))
    }

    private fun failure(entry: InvariantExecutionRegistryV7.Entry, runId: String, attempt: Int, diagnostic: String, callbackCount: Int = 0) =
        V7InvariantAdapterResult(entry.id, entry.contract, entry.evaluator, runId, attempt, V7AdapterOutcome.INFRASTRUCTURE_ERROR,
            null, callbackCount, 0, diagnostic, null)
    private fun sha(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02X".format(it) }
}
