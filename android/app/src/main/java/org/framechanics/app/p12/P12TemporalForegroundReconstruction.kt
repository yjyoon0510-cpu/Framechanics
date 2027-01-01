package org.framechanics.app.p12

import org.framechanics.app.gate3.visual.GrayFrame
import kotlin.math.max
import kotlin.math.min

/**
 * A stationary-scene alternative to inter-frame change boundaries. The background code at each
 * analyzed pixel is the most frequent eight-code luma bin over the actually decoded PTS frames.
 * This is learned within one recording; no fixture color, location, or event time enters it.
 * It is only a body proposal and retains no claim of contact or real-world body accuracy.
 */
internal object P12TemporalForegroundReconstruction {
    data class Observation(val timeUs: Long, val frame: GrayFrame)
    data class Output(val tracks: List<P12BodyTrack>, val diagnostics: List<String>)

    fun reconstruct(observations: List<Observation>, differenceThreshold: Int, minimumRegionPixels: Int): Output? {
        val ordered = observations.distinctBy { it.timeUs }.sortedBy { it.timeUs }
        if (ordered.size < 12) return null
        val width = ordered.first().frame.width
        val height = ordered.first().frame.height
        if (ordered.any { it.frame.width != width || it.frame.height != height }) return null
        val background = ByteArray(width * height)
        val lowerDecileBackground = ByteArray(background.size)
        val bins = IntArray(32)
        var brightSkewPixels = 0
        var darkSkewPixels = 0
        val lowRank = (ordered.size + 9) / 10
        val middleRank = (ordered.size + 1) / 2
        val highRank = (ordered.size * 9 + 9) / 10
        val frameGapUs = ordered.zipWithNext { first, second -> second.timeUs - first.timeUs }.sorted()
        val maximumGapUs = max(150_000L, min(250_000L, frameGapUs[frameGapUs.size / 2] * 6))
        for (pixel in background.indices) {
            bins.fill(0)
            ordered.forEach { observation -> bins[(observation.frame.pixels[pixel].toInt() and 0xff) / 8] += 1 }
            val mode = bins.indices.maxByOrNull { bins[it] } ?: 0
            background[pixel] = (mode * 8 + 4).coerceAtMost(255).toByte()
            var cumulative = 0
            var low = 0; var middle = 0; var high = 0
            for (code in bins.indices) {
                cumulative += bins[code]
                if (cumulative - bins[code] < lowRank && cumulative >= lowRank) low = code
                if (cumulative - bins[code] < middleRank && cumulative >= middleRank) middle = code
                if (cumulative - bins[code] < highRank && cumulative >= highRank) high = code
            }
            lowerDecileBackground[pixel] = (low * 8 + 4).coerceAtMost(255).toByte()
            if (high - low >= 3) {
                if (high - middle > middle - low + 2) brightSkewPixels++
                if (middle - low > high - middle + 2) darkSkewPixels++
            }
        }
        fun candidate(reference: GrayFrame, backgroundDiagnostic: String): Output? {
            val extractor = P12MotionRegionExtractor(differenceThreshold, minimumRegionPixels)
            val raw = ordered.map { observation -> extractor.regions(reference, observation.frame, observation.timeUs) }
            val largestAreas = raw.mapNotNull { frame -> frame.regions.maxOfOrNull { it.activePixelCount } }.sorted()
            if (largestAreas.size < 12) return null
            val typicalArea = largestAreas[largestAreas.size / 2]
            val minimumArea = max(minimumRegionPixels, typicalArea / 10)
            // A transient component nearly twice the recording's usual largest component is a
            // likely overlap. Withhold that frame instead of inventing two centers inside one blob.
            val separated = raw.map { frame ->
                frame.copy(regions = frame.regions.filter { region ->
                    region.activePixelCount >= minimumArea && region.activePixelCount <= typicalArea * 1.6
                })
            }
            val twoRegionFrames = separated.count { it.regions.size >= 2 }
            if (twoRegionFrames < ordered.size * 0.6) return null
            // Four withheld merged frames leave five PTS intervals between real observations.
            // Permit only that short, measured-cadence gap; ties still mark identity ambiguous.
            val tracks = P12BodyTrackAssembler(
                maximumGapUs = maximumGapUs,
                appearanceCodeDistanceScale = 24.0,
                markOccludedAfterUs = maximumGapUs,
            ).assemble(separated, "p12_foreground_")
            // A local temporal mode built from a short or sparse window can create several
            // foreground ghosts. Select this path only when the two observed identities persist
            // through most decoded frames; otherwise retain the established boundary path.
            val minimumTrackCoverage = max(6, (ordered.size * 4 + 4) / 5)
            if (tracks.size != 2 || tracks.any {
                    it.identityStatus != P12BodyIdentityStatus.CONTINUOUS || it.visibleSampleCount < minimumTrackCoverage
                }) return null
            return Output(tracks, listOf(
                backgroundDiagnostic,
                "P12_FOREGROUND_PROPOSAL_COVERAGE=$twoRegionFrames/${ordered.size}",
                "P12_FOREGROUND_TRANSIENT_MERGES_WITHHELD_NOT_INTERPOLATED",
                "P12_FOREGROUND_MINIMUM_COMPONENT_AREA=$minimumArea",
                "P12_FOREGROUND_MAXIMUM_ASSOCIATION_GAP_US=$maximumGapUs",
                "P12_FOREGROUND_BODY_TRACK_COUNT=${tracks.size}",
            ))
        }
        candidate(GrayFrame(width, height, background), "P12_TEMPORAL_BACKGROUND_MODE_LUMA_EIGHT_CODE_BINS")?.let { return it }
        // A slowly moving bright body can occupy a pixel for most of the clip, leaving its
        // silhouette in the temporal mode. Only a globally bright-skewed scene supports the
        // lower-decile alternative. Track admission remains identical and still refuses extra
        // identities, ambiguous associations, or insufficient temporal coverage.
        // A short focused window does not establish that a low temporal quantile is the
        // background; retain its existing boundary/audio observations instead.
        if (ordered.size < 60 || ordered.last().timeUs - ordered.first().timeUs < 2_000_000L ||
            brightSkewPixels < width * height / 100 || brightSkewPixels <= 2 * darkSkewPixels) return null
        return candidate(GrayFrame(width, height, lowerDecileBackground),
            "P12_TEMPORAL_BACKGROUND_LOWER_DECILE_BRIGHT_SKEW=$brightSkewPixels/$darkSkewPixels")
    }
}
