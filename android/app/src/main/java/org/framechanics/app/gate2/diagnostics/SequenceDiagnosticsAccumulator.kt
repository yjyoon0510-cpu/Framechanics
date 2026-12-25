package org.framechanics.app.gate2.diagnostics

import org.framechanics.app.gate2.contract.SequenceDiagnostics

class SequenceDiagnosticsAccumulator(
    private val largeGapThreshold: Long? = null,
) {
    private var count = 0L
    private var first: Long? = null
    private var last: Long? = null
    private var reversals = 0L
    private var duplicates = 0L
    private var positiveIntervals = 0L
    private var minimumPositiveInterval: Long? = null
    private var maximumPositiveInterval: Long? = null
    private var largeGaps = 0L

    fun observe(timestamp: Long) {
        if (first == null) first = timestamp
        val previous = last
        if (previous != null) {
            val delta = timestamp - previous
            when {
                delta < 0 -> reversals += 1
                delta == 0L -> duplicates += 1
                else -> {
                    positiveIntervals += 1
                    minimumPositiveInterval = minimumPositiveInterval?.coerceAtMost(delta) ?: delta
                    maximumPositiveInterval = maximumPositiveInterval?.coerceAtLeast(delta) ?: delta
                    if (largeGapThreshold != null && delta > largeGapThreshold) largeGaps += 1
                }
            }
        }
        last = timestamp
        count += 1
    }

    fun snapshot() = SequenceDiagnostics(
        observationCount = count,
        firstTimestamp = first,
        lastTimestamp = last,
        reversalCount = reversals,
        duplicateCount = duplicates,
        positiveIntervalCount = positiveIntervals,
        minimumPositiveInterval = minimumPositiveInterval,
        maximumPositiveInterval = maximumPositiveInterval,
        largeGapCount = largeGaps,
        largeGapThreshold = largeGapThreshold,
    )
}
