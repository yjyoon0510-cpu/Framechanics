package org.framechanics.app.gate5.worldstate

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class GeneralizedMechanicsFixtureDeterminismTest {
    @Test fun `stable validation evidence identity is independent of execution time`() {
        val base = GeneralizedMechanicsSyntheticFixture.base(2, contiguousObservationSupport = true)
        val options = MechanicsEvidenceOptions(stableEvidenceId = "repeatable_mechanics_evidence")
        val first = GeneralizedMechanicsSyntheticFixture.evidence(base, options)
        val second = GeneralizedMechanicsSyntheticFixture.evidence(base, options)
        assertEquals("repeatable_mechanics_evidence", JSONObject(first.readText()).getString("evidence_id"))
        assertEquals(JSONObject(first.readText()).getString("evidence_id"), JSONObject(second.readText()).getString("evidence_id"))
    }
}
