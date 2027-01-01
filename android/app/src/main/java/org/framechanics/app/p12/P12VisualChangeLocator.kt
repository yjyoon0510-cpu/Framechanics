package org.framechanics.app.p12

import org.framechanics.app.p6.P7TemporalCandidate

/** Nominate a visual motion-change interval from observed body centers, independently of audio. */
internal object P12VisualChangeLocator {
    fun locate(tracks: List<P12BodyTrack>): P7TemporalCandidate? {
        if (tracks.size != 2 || tracks.any { it.identityStatus != P12BodyIdentityStatus.CONTINUOUS }) return null
        val times = tracks.flatMap { it.samples.map(P12BodySample::presentationTimeUs) }.distinct().sorted()
        if (times.size < 16) return null
        val singleCost = tracks.sumOf { cost(it.samples) ?: return null }
        val proposals = times.zipWithNext().mapNotNull { (lower, upper) ->
            val split = lower + (upper - lower) / 2
            val cost = tracks.sumOf { track ->
                val pre = track.samples.filter { it.presentationTimeUs < split }
                val post = track.samples.filter { it.presentationTimeUs > split }
                if (pre.size < 6 || post.size < 6) return@mapNotNull null
                (cost(pre) ?: return@mapNotNull null) + (cost(post) ?: return@mapNotNull null)
            }
            Triple(lower, upper, cost)
        }
        val best = proposals.minByOrNull { it.third } ?: return null
        // A flat or almost-linear trajectory does not provide a defensible event nomination.
        if (singleCost <= 1e-9 || best.third >= singleCost * 0.5) return null
        return P7TemporalCandidate(
            candidateId = "p12_visual_change_${best.first}_${best.second}",
            lowerTimeUs = best.first,
            upperTimeUs = best.second,
            acousticCandidateId = null,
            audioSupport = 0.0,
            diagnostics = listOf(
                "VISUAL_PIECEWISE_CENTER_FIT_CHANGE_INTERVAL",
                "P12_VISUAL_SINGLE_FIT_COST=$singleCost",
                "P12_VISUAL_SPLIT_FIT_COST=${best.third}",
                "AUDIO_NOT_USED_TO_SELECT_VISUAL_EVENT",
            ),
        )
    }

    private fun cost(samples: List<P12BodySample>): Double? {
        if (samples.size < 3) return null
        val origin = samples.first().presentationTimeUs
        val t = samples.map { (it.presentationTimeUs - origin) / 1_000_000.0 }
        val meanT = t.average()
        val denominator = t.sumOf { (it - meanT) * (it - meanT) }
        if (denominator <= 1e-12) return null
        return listOf<(P12BodySample) -> Double>({ it.centerXPx }, { it.centerYPx }).sumOf { axis ->
            val values = samples.map(axis)
            val mean = values.average()
            val slope = t.indices.sumOf { (t[it] - meanT) * (values[it] - mean) } / denominator
            t.indices.sumOf { index ->
                val residual = values[index] - mean - slope * (t[index] - meanT)
                residual * residual
            }
        }
    }
}
