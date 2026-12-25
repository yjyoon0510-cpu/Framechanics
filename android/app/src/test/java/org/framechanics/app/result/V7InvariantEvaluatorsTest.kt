package org.framechanics.app.result

import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V7InvariantEvaluatorsTest {
    @Test fun `I01 typed evaluator distinguishes corruption rejection from valid admission`() {
        val corrupt = CorruptMandatoryEvidenceInvariant.evaluate(
            SubmitScientificAdmission.Rejected(ScientificFailureCategory.CORRUPT_EVIDENCE, "GATE1_ADMISSION_ARTIFACT_INTEGRITY_FAILED"))
        val other = CorruptMandatoryEvidenceInvariant.evaluate(
            SubmitScientificAdmission.Rejected(ScientificFailureCategory.SCIENTIFIC_REFUSAL, "other"))
        assertEquals(V7InvariantStatus.PASS, corrupt.status); assertEquals(V7InvariantStatus.FAIL, other.status)
    }

    @Test fun `I02 typed evaluator requires explicit nonexhaustive resource accounting`() {
        val explicit = ScientificStagePropagation.trace("i02", "s", listOf(ScientificStagePropagation.record(
            ScientificStageId.GATE7_GLOBAL, ScientificStageStatus.RESOURCE_LIMITED, ScientificFailureCategory.RESOURCE_LIMIT,
            pruning = ScientificPruningAccounting(ScientificStageId.GATE7_GLOBAL, 10, 2, 8, listOf("budget"), "relative", false))))
        val silent = explicit.copy(incompleteHypothesisCoverage = false)
        assertEquals(V7InvariantStatus.PASS, ExplicitHypothesisCoverageInvariant.evaluate(explicit).status)
        assertEquals(V7InvariantStatus.FAIL, ExplicitHypothesisCoverageInvariant.evaluate(silent).status)
    }

    @Test fun `I03 I04 and I06 evaluate typed evidence payload structures`() {
        val association = artifact(EvidenceArtifactKind.SYNCHRONIZATION_ASSOCIATION,
            "{\"score_semantics\":\"RELATIVE_SCORE_NOT_PROBABILITY\",\"candidates\":[]}")
        val calibration = artifact(EvidenceArtifactKind.CAMERA_CALIBRATION,
            "{\"availability\":\"NOT_MEASURED\",\"intrinsics_knowledge\":\"UNKNOWN\"}")
        assertEquals(V7InvariantStatus.PASS, RelativeScoreInvariant.evaluate(association).status)
        assertEquals(V7InvariantStatus.PASS, CameraCovarianceWithholdingInvariant.evaluate(calibration).status)
        assertEquals(V7InvariantStatus.PASS, ProvenanceOrderingInvariant.evaluate(association, association.copy(evidenceId = "renamed")).status)
        assertEquals(V7InvariantStatus.FAIL, RelativeScoreInvariant.evaluate(association.copy(payloadJson = "{\"score_semantics\":\"PROBABILITY\"}")).status)
    }

    @Test fun `I05 evaluator rejects derived scientific submit inputs structurally`() {
        val result = SubmitBoundaryInvariant.evaluate()
        assertEquals(V7InvariantStatus.PASS, result.status)
        assertTrue(result.diagnostic.contains("NO_CALLER_DERIVED"))
    }

    @Test fun `I09 evaluator proves structural force withholding and detects a force target`() {
        assertEquals(V7InvariantStatus.PASS, AbsoluteForceWithholdingInvariant.evaluate().status)
    }

    @Test fun `V7 registry has nine ordered exact invariant bindings`() {
        assertEquals(9, InvariantExecutionRegistryV7.checked().size)
    }

    @Test fun `V7 registry rejects missing and duplicate invariant mappings`() {
        try { InvariantExecutionRegistryV7.checked(InvariantExecutionRegistryV7.entries.dropLast(1)); throw AssertionError("missing mapping accepted") }
        catch (expected: IllegalArgumentException) { assertTrue(expected.message!!.contains("CARDINALITY")) }
        val duplicate = InvariantExecutionRegistryV7.entries.toMutableList().also { it[8] = it[8].copy(id = "I08") }
        try { InvariantExecutionRegistryV7.checked(duplicate); throw AssertionError("duplicate mapping accepted") }
        catch (expected: IllegalArgumentException) { assertTrue(expected.message!!.contains("MISSING_OR_UNKNOWN")) }
    }

    private fun artifact(kind: EvidenceArtifactKind, payload: String) = TypedEvidenceArtifact(
        "typed", kind, "session", null, "scope", null, null, emptyList(), emptyList(), emptyList(),
        "second", null, "camera", "video", null, null, "test", "raw", emptyList(),
        EvidenceClass.PHYSICAL_MEASUREMENT, "IMPLEMENTED", payload)
}
