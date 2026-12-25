package org.framechanics.app.gate4

import org.framechanics.app.gate4.contract.EventContactGraphProduct

/** Deterministic fixture-only metrics for the frozen Gate 4 benchmark; not an inference layer. */
data class Gate4IdentifiableEventTruth(
    val referenceTimeUs: Long,
    /** Participant IDs required together for the known synthetic event. */
    val participantIds: Set<String>,
)

data class Gate4MetricReport(
    val intervalContainment: Double,
    val supportWindowValidity: Double,
    val participantTopKRecall: Double,
    val identifiableEventCount: Int,
)

object Gate4ValidationMetrics {
    fun evaluate(product: EventContactGraphProduct, truths: List<Gate4IdentifiableEventTruth>, topK: Int = 2): Gate4MetricReport {
        require(topK > 0)
        if (truths.isEmpty()) return Gate4MetricReport(1.0, supportValidity(product), 1.0, 0)
        val containment = truths.count { truth -> product.events.any { it.startPresentationTimeUs <= truth.referenceTimeUs && truth.referenceTimeUs <= it.endPresentationTimeUs } }.toDouble() / truths.size
        val recall = truths.count { truth -> product.events.any { event ->
            event.startPresentationTimeUs <= truth.referenceTimeUs && truth.referenceTimeUs <= event.endPresentationTimeUs &&
                event.participantAlternatives.take(topK).any { alternative -> alternative.map { it.participantId }.toSet().containsAll(truth.participantIds) }
        } }.toDouble() / truths.size
        return Gate4MetricReport(containment, supportValidity(product), recall, truths.size)
    }

    private fun supportValidity(product: EventContactGraphProduct): Double {
        if (product.events.isEmpty()) return 1.0
        return product.events.count { event ->
            val supportTimes = event.supportingBodyStateRefs.mapNotNull { it.substringAfterLast(':', "").toLongOrNull() }
            supportTimes.isNotEmpty() && event.startPresentationTimeUs <= supportTimes.min() && event.endPresentationTimeUs >= supportTimes.max()
        }.toDouble() / product.events.size
    }
}
