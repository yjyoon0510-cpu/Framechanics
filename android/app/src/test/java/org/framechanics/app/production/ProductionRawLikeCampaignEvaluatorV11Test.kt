package org.framechanics.app.production

import org.framechanics.app.result.ScientificStageId
import org.framechanics.app.result.ScientificStageStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ProductionRawLikeCampaignEvaluatorV11Test {
    private fun trace(stage: ScientificStageId, status: ScientificStageStatus) = ProductionRawLikeCampaignEvaluatorV11.Trace(stage, status, "$stage:$status")
    @Test fun `corruption remains at admission integrity`() = assertEquals("ADMISSION_INTEGRITY", ProductionRawLikeCampaignEvaluatorV11.deepest(ProductionRawLikeCampaignEvaluatorV11.Admission.REJECTED_INTEGRITY, emptyList()).stage)
    @Test fun `Gate3 outranks later not started stage`() = assertEquals("WORLD_STATE_GATE3", ProductionRawLikeCampaignEvaluatorV11.deepest(ProductionRawLikeCampaignEvaluatorV11.Admission.ACCEPTED, listOf(trace(ScientificStageId.WORLD_STATE_GATE3, ScientificStageStatus.COMPLETE), trace(ScientificStageId.RESULT_COORDINATOR, ScientificStageStatus.NOT_STARTED))).stage)
    @Test fun `camera artifact refusal is reached when world is not invoked`() = assertEquals("CAMERA_HYPOTHESES", ProductionRawLikeCampaignEvaluatorV11.deepest(ProductionRawLikeCampaignEvaluatorV11.Admission.ACCEPTED, listOf(trace(ScientificStageId.CAMERA_HYPOTHESES, ScientificStageStatus.INSUFFICIENT_DATA), trace(ScientificStageId.WORLD_STATE_GATE3, ScientificStageStatus.NOT_STARTED))).stage)
    @Test fun `world insufficient data is a legitimate reached depth`() = assertEquals("WORLD_STATE_GATE3", ProductionRawLikeCampaignEvaluatorV11.deepest(ProductionRawLikeCampaignEvaluatorV11.Admission.ACCEPTED, listOf(trace(ScientificStageId.WORLD_STATE_GATE3, ScientificStageStatus.INSUFFICIENT_DATA))).stage)
    @Test fun `later valid refusal is reached`() = assertEquals("GATE5_MECHANICS", ProductionRawLikeCampaignEvaluatorV11.deepest(ProductionRawLikeCampaignEvaluatorV11.Admission.ACCEPTED, listOf(trace(ScientificStageId.GATE4_EVENT_CAUSE, ScientificStageStatus.REFUSED), trace(ScientificStageId.GATE5_MECHANICS, ScientificStageStatus.REFUSED))).stage)
    @Test fun `terminal coordinator not started never outranks completed audit`() = assertEquals("CONSISTENCY_AUDIT", ProductionRawLikeCampaignEvaluatorV11.deepest(ProductionRawLikeCampaignEvaluatorV11.Admission.ACCEPTED, listOf(trace(ScientificStageId.CONSISTENCY_AUDIT, ScientificStageStatus.COMPLETE), trace(ScientificStageId.RESULT_COORDINATOR, ScientificStageStatus.NOT_STARTED))).stage)
}
