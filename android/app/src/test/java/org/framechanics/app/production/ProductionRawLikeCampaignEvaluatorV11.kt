package org.framechanics.app.production

import org.framechanics.app.result.ScientificStageId
import org.framechanics.app.result.ScientificStageStatus

/** Versioned evaluator only; it does not change coordinator or production trace semantics. */
object ProductionRawLikeCampaignEvaluatorV11 {
    const val VERSION = "1.1.0"
    enum class Admission { ACCEPTED, REJECTED_INTEGRITY }
    data class Trace(val stage: ScientificStageId, val status: ScientificStageStatus, val reason: String)
    data class Depth(val stage: String, val reason: String)

    fun deepest(admission: Admission, records: List<Trace>): Depth {
        if (admission == Admission.REJECTED_INTEGRITY) return Depth("ADMISSION_INTEGRITY", "REJECTED_INTEGRITY")
        val reached = records.filter { it.status != ScientificStageStatus.NOT_STARTED }
        val selected = reached.maxWithOrNull(compareBy<Trace> { rank(it.stage) }.thenBy { records.indexOf(it) })
            ?: return Depth("ADMISSION", "ACCEPTED_WITHOUT_STAGE_TRACE")
        return Depth(selected.stage.name, selected.reason)
    }

    private fun rank(stage: ScientificStageId): Int = when (stage) {
        ScientificStageId.GATE1_ADMISSION -> 1
        ScientificStageId.GATE2_INDEXING_TIMING -> 2
        ScientificStageId.CAMERA_HYPOTHESES -> 3
        ScientificStageId.WORLD_STATE_GATE3 -> 4
        ScientificStageId.GATE4_EVENT_CAUSE -> 5
        ScientificStageId.GATE5_MECHANICS -> 6
        ScientificStageId.GATE6_ACOUSTICS -> 7
        ScientificStageId.AUDIOVISUAL_ASSOCIATION -> 8
        ScientificStageId.MODAL_VIBRATION -> 9
        ScientificStageId.GATE7_GLOBAL -> 10
        ScientificStageId.GATE8_MASS_MATERIAL -> 11
        ScientificStageId.CONSISTENCY_AUDIT -> 12
        ScientificStageId.DERIVED_PERSISTENCE -> 13
        ScientificStageId.RESULT_COORDINATOR -> 14
    }
}
