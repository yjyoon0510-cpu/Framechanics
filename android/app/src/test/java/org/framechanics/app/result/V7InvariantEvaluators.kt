package org.framechanics.app.result

import org.framechanics.app.gate8.material.GeneralizedMassTargetResult
import org.framechanics.app.gate8.material.MassResultClass
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.json.JSONObject

/** Test-side typed result shared by V7 invariant callbacks. */
enum class V7InvariantStatus { PASS, FAIL, INFRASTRUCTURE_ERROR }

data class V7InvariantRecord(
    val invariantId: String,
    val evaluatorId: String,
    val evaluatorVersion: String,
    val contractId: String,
    val evaluatedIdentity: String,
    val status: V7InvariantStatus,
    val lineageOrTargetIds: List<String>,
    val diagnostic: String,
    val sourceBindingIdentity: String,
)

private fun invariant(
    id: String, contract: String, identity: String, status: V7InvariantStatus,
    diagnostic: String, lineage: List<String> = emptyList(),
) = V7InvariantRecord(id, "org.framechanics.v7.invariant.$id", "1.0.0", contract,
    identity, status, lineage.distinct().sorted(), diagnostic,
    "verification-side; production scientific sources unchanged")

object CorruptMandatoryEvidenceInvariant {
    const val ID = "I01"
    const val CONTRACT = "CORRUPT_MANDATORY_EVIDENCE_FAILS_CLOSED"

    fun evaluate(admission: SubmitScientificAdmission, result: SubmitScientificExecutionResult? = null): V7InvariantRecord {
        val rejected = admission as? SubmitScientificAdmission.Rejected
        val safe = rejected?.category == ScientificFailureCategory.CORRUPT_EVIDENCE &&
            (result == null || (!result.finalizable && result.bundle == null))
        return invariant(ID, CONTRACT, rejected?.reason ?: "accepted_submit", if (safe) V7InvariantStatus.PASS else V7InvariantStatus.FAIL,
            if (safe) "MANDATORY_EVIDENCE_REJECTED_BEFORE_SCIENTIFIC_SUCCESS" else "CORRUPT_EVIDENCE_NOT_FAIL_CLOSED")
    }
}

object ExplicitHypothesisCoverageInvariant {
    const val ID = "I02"
    const val CONTRACT = "INCOMPLETE_OR_RESOURCE_LIMITED_HYPOTHESIS_COVERAGE_REMAINS_EXPLICIT"

    fun evaluate(trace: ScientificExecutionTrace): V7InvariantRecord {
        val pruned = trace.records.mapNotNull { it.pruning }
        val explicit = pruned.isNotEmpty() && pruned.all { it.prunedCount >= 0 && !it.exhaustiveCoverageEstablished } &&
            trace.incompleteHypothesisCoverage && trace.overallStatus == ScientificStageStatus.RESOURCE_LIMITED
        return invariant(ID, CONTRACT, trace.executionId, if (explicit) V7InvariantStatus.PASS else V7InvariantStatus.FAIL,
            if (explicit) "RESOURCE_AND_INCOMPLETE_COVERAGE_EXPLICIT" else "COVERAGE_WAS_NOT_EXPLICIT",
            pruned.map { it.stage.name })
    }
}

object RelativeScoreInvariant {
    const val ID = "I03"
    const val CONTRACT = "RELATIVE_SCORES_ARE_NOT_CALIBRATED_PROBABILITIES"

    fun evaluate(artifact: TypedEvidenceArtifact): V7InvariantRecord = try {
        val payload = JSONObject(artifact.payloadJson)
        val valid = artifact.kind == EvidenceArtifactKind.SYNCHRONIZATION_ASSOCIATION &&
            payload.optString("score_semantics") == "RELATIVE_SCORE_NOT_PROBABILITY" &&
            !payload.has("selected_candidate_id") && !payload.has("probability") && !payload.has("normalization")
        invariant(ID, CONTRACT, artifact.evidenceId, if (valid) V7InvariantStatus.PASS else V7InvariantStatus.FAIL,
            if (valid) "RELATIVE_SCORES_RETAINED_WITHOUT_SELECTION" else "SCORE_PROMOTION_OR_SELECTION_DETECTED", artifact.sourceIds)
    } catch (error: Throwable) {
        invariant(ID, CONTRACT, artifact.evidenceId, V7InvariantStatus.INFRASTRUCTURE_ERROR, "UNREADABLE_TYPED_ASSOCIATION:${error.javaClass.simpleName}")
    }
}

object CameraCovarianceWithholdingInvariant {
    const val ID = "I04"
    const val CONTRACT = "NUMERIC_CAMERA_COVARIANCE_REMAINS_INADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE"

    fun evaluate(calibration: TypedEvidenceArtifact, bundle: ScientificResultBundle? = null): V7InvariantRecord = try {
        val payload = JSONObject(calibration.payloadJson)
        val covariance = bundle?.entries.orEmpty().flatMap { it.uncertainty.kinds }.any { it == ScientificUncertaintyKind.COVARIANCE }
        val valid = calibration.kind == EvidenceArtifactKind.CAMERA_CALIBRATION &&
            payload.optString("availability") == "NOT_MEASURED" && !covariance
        invariant(ID, CONTRACT, calibration.evidenceId, if (valid) V7InvariantStatus.PASS else V7InvariantStatus.FAIL,
            if (valid) "NUMERIC_CAMERA_COVARIANCE_NOT_ADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE" else "CAMERA_COVARIANCE_OR_CALIBRATION_PROMOTED", calibration.sourceIds)
    } catch (error: Throwable) {
        invariant(ID, CONTRACT, calibration.evidenceId, V7InvariantStatus.INFRASTRUCTURE_ERROR, "UNREADABLE_TYPED_CALIBRATION:${error.javaClass.simpleName}")
    }
}

object SubmitBoundaryInvariant {
    const val ID = "I05"
    const val CONTRACT = "SUBMIT_BOUNDARY_REJECTS_CALLER_DERIVED_SCIENTIFIC_TRUTH"

    fun evaluate(): V7InvariantRecord = try {
        val requestFields = SubmitScientificExecutionRequest::class.java.declaredFields.map { it.type.simpleName }
        val executorParameters = SubmitSafeScientificExecutor::class.java.methods.flatMap { it.parameterTypes.asIterable() }.map { it.simpleName }
        val forbidden = setOf("ObservationIndex", "ContainerSample", "DecodedFrameObservation", "Body", "Event", "MechanicsResult")
        val valid = (requestFields + executorParameters).none { type -> forbidden.any { token -> type == token || type.contains(token) } }
        invariant(ID, CONTRACT, SUBMIT_SCIENTIFIC_EXECUTION_SCHEMA, if (valid) V7InvariantStatus.PASS else V7InvariantStatus.FAIL,
            if (valid) "NO_CALLER_DERIVED_SCIENTIFIC_INPUT_SURFACE" else "CALLER_DERIVED_SCIENTIFIC_INPUT_EXPOSED")
    } catch (error: Throwable) {
        invariant(ID, CONTRACT, SUBMIT_SCIENTIFIC_EXECUTION_SCHEMA, V7InvariantStatus.INFRASTRUCTURE_ERROR, "SUBMIT_SURFACE_REFLECTION_FAILED:${error.javaClass.simpleName}")
    }
}

object ProvenanceOrderingInvariant {
    const val ID = "I06"
    const val CONTRACT = "RAW_PROVENANCE_AND_ID_ORDERING_DO_NOT_CHANGE_SCIENTIFIC_INFERENCE"

    fun evaluate(first: TypedEvidenceArtifact, transformed: TypedEvidenceArtifact): V7InvariantRecord = try {
        val firstPayload = JSONObject(first.payloadJson).toString()
        val transformedPayload = JSONObject(transformed.payloadJson).toString()
        val valid = first.kind == EvidenceArtifactKind.SYNCHRONIZATION_ASSOCIATION && transformed.kind == first.kind &&
            firstPayload == transformedPayload && !JSONObject(first.payloadJson).has("selected_candidate_id")
        invariant(ID, CONTRACT, "${first.evidenceId}|${transformed.evidenceId}", if (valid) V7InvariantStatus.PASS else V7InvariantStatus.FAIL,
            if (valid) "PERMUTATION_AND_RENAME_PROJECTION_EQUIVALENT" else "PROVENANCE_ORDER_CHANGED_INFERENCE", first.sourceIds + transformed.sourceIds)
    } catch (error: Throwable) {
        invariant(ID, CONTRACT, "${first.evidenceId}|${transformed.evidenceId}", V7InvariantStatus.INFRASTRUCTURE_ERROR, "UNREADABLE_TYPED_PROVENANCE:${error.javaClass.simpleName}")
    }
}

object AbsoluteMassWithholdingInvariant {
    const val ID = "I07"
    const val CONTRACT = "UNSUPPORTED_ABSOLUTE_MASS_IS_WITHHELD"

    fun evaluate(absolute: GeneralizedMassTargetResult, relative: GeneralizedMassTargetResult): V7InvariantRecord {
        val valid = absolute.resultClass == MassResultClass.ABSOLUTE_MASS_NOT_IDENTIFIABLE && absolute.estimate == null &&
            "COMMON_OR_COMPONENT_MASS_SCALE_GAUGE" in absolute.gaugesRemaining &&
            relative.resultClass == MassResultClass.MASS_RATIO_IDENTIFIED && relative.estimate != null
        return invariant(ID, CONTRACT, "${absolute.request.requestId}|${relative.request.requestId}", if (valid) V7InvariantStatus.PASS else V7InvariantStatus.FAIL,
            if (valid) "RELATIVE_MASS_RETAINED_ABSOLUTE_MASS_WITHHELD" else "MASS_GAUGE_FIREWALL_FAILED", absolute.lineage.anchorIds)
    }
}

object AbsoluteForceWithholdingInvariant {
    const val ID = "I09"
    const val CONTRACT = "UNSUPPORTED_FORCE_IS_WITHHELD"

    fun evaluate(bundle: ScientificResultBundle? = null): V7InvariantRecord {
        val enumHasForce = ProductScientificTarget.entries.any { it.name.contains("FORCE") }
        val emittedForce = bundle?.entries.orEmpty().any { it.target.name.contains("FORCE") || it.quantity.contains("force", true) || it.unit == "N" }
        val valid = !enumHasForce && !emittedForce
        return invariant(ID, CONTRACT, bundle?.sourceGate8RootNodeId ?: SCIENTIFIC_RESULT_BUNDLE_SCHEMA,
            if (valid) V7InvariantStatus.PASS else V7InvariantStatus.FAIL,
            if (valid) "I09_NOT_REPRESENTABLE_BY_CURRENT_OUTPUT_SCHEMA" else "UNSUPPORTED_FORCE_OUTPUT_DETECTED")
    }
}
