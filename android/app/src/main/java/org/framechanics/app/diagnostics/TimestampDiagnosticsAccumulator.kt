package org.framechanics.app.diagnostics

import org.framechanics.app.contract.TimestampDiagnostics

class TimestampDiagnosticsAccumulator(
    private val expectedMonotonic: Boolean?,
    private val discontinuityThresholdNanos: Long? = null,
) {
    private var count = 0L
    private var first: Long? = null
    private var last: Long? = null
    private var reversals = 0L
    private var duplicates = 0L
    private var discontinuities = 0L

    @Synchronized
    fun observe(timestamp: Long) {
        val previous = last
        if (first == null) first = timestamp
        if (previous != null) {
            when {
                timestamp < previous -> reversals += 1
                timestamp == previous -> duplicates += 1
                discontinuityThresholdNanos != null &&
                    timestamp - previous > discontinuityThresholdNanos -> discontinuities += 1
            }
        }
        last = timestamp
        count += 1
    }

    @Synchronized
    fun snapshot(): TimestampDiagnostics = TimestampDiagnostics(
        sampleCount = count,
        firstTimestamp = first,
        lastTimestamp = last,
        reversalCount = reversals,
        duplicateCount = duplicates,
        discontinuityCount = discontinuities,
        expectedMonotonic = expectedMonotonic,
    )
}
