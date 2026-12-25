package org.framechanics.app.production

import org.junit.Assert.*
import org.junit.Test

class ProductionRawLikeCampaignExecutionCoreTest {
    private fun core(fail: Int? = null, shared: Int? = null, divergence: Boolean = false, throwAt: Int? = null): ProductionRawLikeCampaignExecutionCore<String, String, String> {
        val cases = (1..12).map { n ->
            ProductionRawLikeCampaignExecutionCore.CaseRegistration("dummy_case_$n", n.toLong(), "input_$n", (1..3).map { o ->
                ProductionRawLikeCampaignExecutionCore.OracleRegistration("oracle_${n}_$o", "dummy_oracle", "contract_${n}_$o")
            })
        }
        val comparisons = (1..11).map { n ->
            ProductionRawLikeCampaignExecutionCore.ComparisonRegistration("dummy_comparison_$n", "dummy_case_${(n - 1) % 12 + 1}", ProductionRawLikeCampaignExecutionCore.TransformRegistration("dummy_transform_$n", "transform_$n"))
        }
        return ProductionRawLikeCampaignExecutionCore(
            cases,
            comparisons,
            { registration, _ ->
                val n = registration.input.substringAfterLast('_').toInt()
                if (n == throwAt) error("dummy callback failure")
                val classification = when (n) {
                    2 -> ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_VALID_REFUSAL
                    3 -> ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_FAIL_CLOSED
                    else -> if (n == fail) ProductionRawLikeCampaignExecutionCore.CaseClassification.FAILURE else ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_RESULT
                }
                ProductionRawLikeCampaignExecutionCore.CaseResult(registration.input, classification, n != fail, if (n == fail) "DUMMY_INTEGRATION_DEFECT" else null, n == shared, if (n == shared) "shared" else null)
            },
            { _, oracle, _, _ -> ProductionRawLikeCampaignExecutionCore.OracleVerdict(oracle.id, oracle.oracleClass, true) },
            { _, base, _ -> base },
            { _, _, comparison, _ -> ProductionRawLikeCampaignExecutionCore.ComparisonVerdict(comparison.id, !divergence, if (divergence) "resource_state" else null) },
            ProductionRawLikeCampaignExecutionCore.ExpectedCounts(12, 36, 11),
        )
    }

    @Test fun completeDummyLifecycleIsOrderedAndEligible() {
        val c = core()
        assertEquals(ProductionRawLikeCampaignExecutionCore.State.READY_FOR_EXPOSURE, c.prepare())
        assertEquals(ProductionRawLikeCampaignExecutionCore.State.ACTIVE, c.startExposure())
        val s = c.execute()
        assertTrue(s.milestoneEligible)
        assertEquals(ProductionRawLikeCampaignExecutionCore.State.TERMINAL, s.state)
        assertEquals(1, s.exposureTransitionCount)
        assertEquals(12, s.coreExecutedCount)
        assertEquals(36, s.oracleExecutedCount)
        assertEquals(36, s.oraclePassedCount)
        assertEquals(11, s.metamorphicExecutedCount)
        assertEquals(11, s.metamorphicPassedCount)
        assertEquals((1..12).map { "dummy_case_$it" }, s.coreResults.map { it.first })
        assertEquals((1..12).flatMap { n -> (1..3).map { "oracle_${n}_$it" } }, s.oracleVerdicts.map { it.id })
        assertEquals((1..11).map { "dummy_comparison_$it" }, s.comparisons.map { it.id })
        assertTrue(s.exposureStarted)
    }

    @Test fun refusalAndFailClosedRemainPassing() { val c = core(); c.prepare(); c.startExposure(); val s = c.execute(); assertTrue(s.milestoneEligible); assertEquals(ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_VALID_REFUSAL, s.coreResults[1].second.classification); assertEquals(ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_FAIL_CLOSED, s.coreResults[2].second.classification) }
    @Test fun isolatedFailureContinuesAndDisqualifies() { val c = core(fail = 4); c.prepare(); c.startExposure(); val s = c.execute(); assertEquals(12, s.coreResults.size); assertEquals(11, s.comparisons.size); assertFalse(s.milestoneEligible); assertEquals(1, s.failureCounts["DUMMY_INTEGRATION_DEFECT"]) }
    @Test fun sharedFailureStops() { val c = core(shared = 3); c.prepare(); c.startExposure(); val s = c.execute(); assertEquals(3, s.coreResults.size); assertEquals("shared", s.stopReason); assertFalse(s.milestoneEligible) }
    @Test fun divergenceIsRecorded() { val c = core(divergence = true); c.prepare(); c.startExposure(); val s = c.execute(); assertEquals("resource_state", s.comparisons.first().firstDivergentField); assertFalse(s.milestoneEligible) }
    @Test fun callbackExceptionsBecomeTypedFailuresAndContinue() { val c = core(throwAt = 4); c.prepare(); c.startExposure(); val s = c.execute(); assertEquals(12, s.coreResults.size); assertEquals(ProductionRawLikeCampaignExecutionCore.CaseClassification.FAILURE, s.coreResults[3].second.classification); assertEquals(1, s.failureCounts["INFRASTRUCTURE_FAILURE"]); assertFalse(s.milestoneEligible) }
    @Test fun lifecycleGuardsFailClosed() { val c = core(); assertFails { c.execute() }; c.prepare(); assertFails { c.execute() }; c.startExposure(); assertFails { c.startExposure() }; c.execute(); assertFails { c.execute() } }
    private fun assertFails(block: () -> Unit) { assertTrue(runCatching(block).isFailure) }
}
