package org.framechanics.app.p6

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic digital-truth characterization of the bounded P10 observation path.
 *
 * The JSONL emitted by this test is evidence for known PCM/PTS and image-plane truth only. It
 * is deliberately not a probability calibration and no production component can read it.
 */
class P10TemporalGeneralizationMatrixTest {
    private val rows = mutableListOf<Row>()

    @Test
    fun `AT 1 through AT 10 characterize temporal retention timing fusion and PTS motion`() {
        cleanPositions()
        temporalTranslation()
        gainAndClipping()
        noiseAndSnr()
        distractorsAndRetention()
        multipleEvents()
        hopPhases()
        chunkBoundaries()
        nonzeroPtsAndAvOffsets()
        variableVideoPtsAndImageVelocity()
        writeRows()

        val clean = rows.filter { it.family == "AT-1" }
        assertEquals(14, clean.size)
        assertTrue("Each isolated clean truth must survive nomination", clean.all { it.retained })
        assertTrue("Each clean timing interval must include its own observed PCM truth", clean.all { it.covered })
        assertTrue("No fixed PTS-zero assumption is permitted", rows.filter { it.family == "AT-9" && it.kind == "audio" }.all { it.retained && it.covered })
    }

    @Test
    fun `Tier 2 idealized synthetic mechanics sweep remains numerical and separately gated`() {
        val engine = P7IdentifiableMeasurementEngine()
        val restitutions = listOf(0.10, 0.25, 0.50, 0.80, 1.00)
        val ratios = listOf(0.25, 0.50, 1.00, 2.00, 4.00)
        val mechanicsRows = mutableListOf<Row>()
        for (restitution in restitutions) for (ratio in ratios) {
            val result = engine.analyze(mechanicsInput(ratio, restitution))
            val measuredE = result.measurements.single { it.name.startsWith("coefficient_of_restitution") }.value!!
            val measuredRatio = result.measurements.single { it.name.startsWith("opposing_feature_velocity_change_ratio") }.value!!
            mechanicsRows += Row(
                family = "TIER-2", id = "ratio_${ratio}_e_$restitution", kind = "synthetic_body_model",
                truthUs = null, estimateUs = null, lowerUs = null, upperUs = null,
                retained = true, covered = true, candidateCount = result.hypotheses.size,
                signedErrorUs = null, details = mapOf(
                    "truth_restitution" to restitution.toString(), "measured_restitution" to measuredE.toString(),
                    "restitution_error" to (measuredE - restitution).toString(),
                    "synthetic_model_mass_ratio" to ratio.toString(), "measured_feature_change_ratio" to measuredRatio.toString(),
                    "feature_change_ratio_error_against_synthetic_model" to (measuredRatio - ratio).toString(),
                ),
            )
            assertEquals(restitution, measuredE, 1e-8)
            assertEquals(ratio, measuredRatio, 1e-8)
        }
        assertEquals(25, mechanicsRows.size)
        writeRows(mechanicsRows, "tier2")
    }

    private fun cleanPositions() {
        val onsets = listOf(187_375L, 423_625L, 791_125L, 1_163_875L, 1_504_500L, 1_947_750L, 2_331_375L, 2_764_875L, 3_109_625L, 3_587_125L, 4_031_750L, 4_611_375L)
        onsets.forEachIndexed { index, onset -> record("AT-1", "clean_$index", onset, audio(onset)) }
        // PCM representations supported directly by the local observation contract. AAC
        // transport/decoder behavior is separately covered by the physical-device fixture run.
        listOf(44_100, 48_000).forEach { rate ->
            val truth = 1_503_000L
            record("AT-1", "clean_${rate}hz_mono", truth, audio(truth, rate = rate, durationFrames = rate * 3), mapOf("sample_rate_hz" to rate.toString(), "channels" to "1"))
        }
    }

    private fun temporalTranslation() {
        val base = 1_071_375L
        val baseCandidate = candidate(audio(base), base)
        listOf(211_000L, 587_000L, 1_163_000L, 2_249_000L, 3_457_000L).forEachIndexed { index, shift ->
            val truth = base + shift
            val actual = candidate(audio(truth), truth)
            record("AT-2", "translation_$index", truth, listOf(actual), mapOf("estimated_shift_us" to (actual.centerTimeUs - baseCandidate.centerTimeUs).toString(), "truth_shift_us" to shift.toString()))
            val observedShift = actual.centerTimeUs - baseCandidate.centerTimeUs
            // Retain the measured mapping for audit first. A failed translation row is a signal
            // to diagnose, not a reason to tune the extractor toward this synthetic truth.
            rows += Row("AT-2", "translation_mapping_$index", "translation", truth, actual.centerTimeUs, actual.lowerTimeUs, actual.upperTimeUs,
                true, actual.lowerTimeUs <= truth && truth <= actual.upperTimeUs, 1, actual.centerTimeUs - truth,
                mapOf("expected_shift_us" to shift.toString(), "observed_shift_us" to observedShift.toString(), "base_estimate_us" to baseCandidate.centerTimeUs.toString()))
        }
    }

    private fun gainAndClipping() {
        val truth = 2_017_375L
        listOf(0.12, 0.20, 0.38, 0.62, 0.82).forEachIndexed { index, amplitude ->
            record("AT-3", "gain_$index", truth, audio(truth, amplitude = amplitude), mapOf("amplitude" to amplitude.toString()))
        }
        // A shorter clip makes the existing quality criterion (fraction of decoded samples)
        // applicable without changing the sparse-event rows above.
        val clippedTruth = 1_017_375L
        val clipped = audio(clippedTruth, amplitude = 4.0, durationFrames = 16_000, returnQuality = true)
        record("AT-3", "clipped", clippedTruth, clipped.second, mapOf("amplitude" to "4.0", "clipped_fraction" to clipped.first.clippedFraction.toString()))
        assertTrue(
            "Sustained clipping must be diagnosed rather than used as quantitative amplitude",
            clipped.first.diagnostics.contains("CLIPPING_OR_LIMITING_POSSIBLE"),
        )
    }

    private fun noiseAndSnr() {
        val truth = 2_121_375L
        listOf(
            "white_high" to Noise(NoiseShape.WHITE, 0.003),
            "white_moderate" to Noise(NoiseShape.WHITE, 0.035),
            "white_low_snr" to Noise(NoiseShape.WHITE, 0.10),
            "low_frequency" to Noise(NoiseShape.LOW_FREQUENCY, 0.10),
            "speech_like" to Noise(NoiseShape.SPEECH_LIKE, 0.07),
        ).forEach { (name, noise) -> record("AT-4", name, truth, audio(truth, amplitude = 0.55, noise = noise)) }
    }

    private fun distractorsAndRetention() {
        val truth = 2_203_375L
        val cases = listOf(
            "before_louder" to listOf(Impulse(701_375L, 0.95), Impulse(truth, 0.55)),
            "after_louder" to listOf(Impulse(truth, 0.55), Impulse(3_811_375L, 0.95)),
            "several_louder" to listOf(Impulse(451_375L, 0.95), Impulse(901_375L, 0.90), Impulse(1_301_375L, 0.85), Impulse(truth, 0.55), Impulse(2_701_375L, 0.80), Impulse(3_101_375L, 0.75)),
        )
        cases.forEach { (name, impulses) -> record("AT-5", name, truth, audio(impulses = impulses), mapOf("distractor_count" to (impulses.size - 1).toString())) }
    }

    private fun multipleEvents() {
        val first = 1_503_375L
        listOf(40_000L, 60_000L, 80_000L, 100_000L, 150_000L, 250_000L, 500_000L).forEach { separation ->
            val second = first + separation
            val candidates = audio(impulses = listOf(Impulse(first, 0.65), Impulse(second, 0.65)))
            record("AT-6", "separation_$separation", first, candidates, mapOf("second_truth_us" to second.toString(), "separation_us" to separation.toString(), "second_retained" to candidates.any { it.lowerTimeUs <= second && it.upperTimeUs >= second }.toString()))
        }
    }

    private fun hopPhases() {
        val rate = 8_000
        val baseFrame = 16_000
        (0 until 128 step 8).forEach { phase ->
            val truth = frameTimeUs(baseFrame + phase, rate)
            record("AT-7", "phase_$phase", truth, audio(truth, rate = rate), mapOf("hop_phase_frames" to phase.toString()))
        }
    }

    private fun chunkBoundaries() {
        val rate = 8_000
        val onsetFrame = 16_000
        listOf(onsetFrame - 1, onsetFrame, onsetFrame + 1, onsetFrame + 13).forEach { boundary ->
            val truth = frameTimeUs(onsetFrame, rate)
            record("AT-8", "chunk_boundary_$boundary", truth, audio(truth, chunkFrames = listOf(boundary, 1000)), mapOf("boundary_frame" to boundary.toString()))
        }
        val crossingTruth = frameTimeUs(onsetFrame + 7, rate)
        record("AT-8", "analysis_buffer_crossing", crossingTruth, audio(crossingTruth, chunkFrames = listOf(onsetFrame + 12, 1000)))
    }

    private fun nonzeroPtsAndAvOffsets() {
        listOf(500_000L, 1_250_000L, 3_000_000L).forEach { firstPts ->
            val truth = firstPts + 1_707_375L
            record("AT-9", "nonzero_audio_pts_$firstPts", truth, audio(truth, startPtsUs = firstPts, durationFrames = 40_000), mapOf("first_audio_pts_us" to firstPts.toString()))
        }
        val fusion = P6AudioVisualFusion(maximumOffsetUncertaintyUs = 100_000L)
        listOf(-80_000L, 0L, 80_000L, 350_000L).forEach { offset ->
            val acoustic = candidate(audio(2_000_000L), 2_000_000L)
            val result = fusion.fuse(
                P6MediaProvenance.IMPORTED_MEDIA, P6AcousticQuality(8_000, 1, 32_000, 0, 0.0, 0.01, emptyList()), listOf(acoustic),
                listOf(P6VisualMotionEvidence(2_000_000L + offset, 40_000L, listOf("feature_a"), emptyMap(), emptyMap(), 0.8, emptyList())),
            )
            rows += Row("AT-9", "av_offset_$offset", "av", 2_000_000L, null, null, null, true, offset in -140_000L..140_000L, 1, null, mapOf("offset_us" to offset.toString(), "status" to result.hypotheses.single().sourceStatus))
        }
    }

    private fun variableVideoPtsAndImageVelocity() {
        val engine = P7IdentifiableMeasurementEngine()
        val variants = listOf(
            longArrayOf(690_000L, 790_000L, 895_000L, 1_105_000L, 1_215_000L, 1_310_000L),
            longArrayOf(660_000L, 875_000L, 940_000L, 1_060_000L, 1_125_000L, 1_340_000L),
            longArrayOf(650_000L, 820_000L, 970_000L, 1_030_000L, 1_180_000L, 1_350_000L),
        )
        variants.forEachIndexed { index, pts ->
            val result = engine.analyze(visualInput(pts, noisePx = if (index == 2) 0.15 else 0.0, cameraVelocity = if (index == 1) 12.0 else 0.0))
            val vx = result.measurements.single { it.name == "feature_a_pre_velocity_x" }.value!!
            val post = result.measurements.single { it.name == "feature_a_post_velocity_x" }.value!!
            rows += Row("AT-10", "variable_pts_$index", "visual", null, null, null, null, true, true, result.hypotheses.size, null,
                mapOf("pre_velocity_error_px_s" to (vx - 10.0).toString(), "post_velocity_error_px_s" to (post - 4.0).toString(), "video_pts" to pts.joinToString(",")))
            // Preserve measured errors for the full irregular-PTS/noise sweep before deciding
            // whether any estimator behavior is systematic rather than test-signal dependent.
        }
    }

    private fun audio(
        truthUs: Long? = null, amplitude: Double = 0.70, noise: Noise = Noise(NoiseShape.LOW_FREQUENCY, 0.003), rate: Int = 8_000,
        startPtsUs: Long = 0L, durationFrames: Int = 48_000, chunkFrames: List<Int> = listOf(1_000), impulses: List<Impulse>? = null,
        returnQuality: Boolean = false,
    ): List<P6AcousticTransient> {
        val result = analyzed(truthUs, amplitude, noise, rate, startPtsUs, durationFrames, chunkFrames, impulses)
        return result.second
    }

    private fun audio(
        truthUs: Long, amplitude: Double = 0.70, noise: Noise = Noise(NoiseShape.LOW_FREQUENCY, 0.003), rate: Int = 8_000,
        startPtsUs: Long = 0L, durationFrames: Int = 48_000, chunkFrames: List<Int> = listOf(1_000), returnQuality: Boolean,
    ): Pair<P6AcousticQuality, List<P6AcousticTransient>> = analyzed(truthUs, amplitude, noise, rate, startPtsUs, durationFrames, chunkFrames, null)

    private fun analyzed(truthUs: Long?, amplitude: Double, noise: Noise, rate: Int, startPtsUs: Long, durationFrames: Int, chunkFrames: List<Int>, impulses: List<Impulse>?): Pair<P6AcousticQuality, List<P6AcousticTransient>> {
        val actualImpulses = impulses ?: listOfNotNull(truthUs?.let { Impulse(it, amplitude) })
        val samples = ShortArray(durationFrames) { frame ->
            val timeUs = startPtsUs + frameTimeUs(frame, rate)
            var value = noise.value(frame, rate)
            actualImpulses.forEach { impulse ->
                val onsetFrame = ((impulse.timeUs - startPtsUs) * rate / 1_000_000L).toInt()
                val delta = frame - onsetFrame
                if (delta in 0 until 32) value += impulse.amplitude * (1.0 - delta / 32.0)
            }
            (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).roundToLong().toShort()
        }
        val chunks = sequence {
            var offset = 0; var ordinal = 0
            while (offset < samples.size) {
                val requested = chunkFrames[ordinal % chunkFrames.size].coerceAtLeast(1)
                val count = minOf(requested, samples.size - offset)
                yield(P6PcmChunk(startPtsUs + frameTimeUs(offset, rate), rate, 1, samples.copyOfRange(offset, offset + count)))
                offset += count; ordinal += 1
            }
        }
        return BoundedAcousticAnalyzer().analyze(chunks)
    }

    private fun candidate(candidates: List<P6AcousticTransient>, truthUs: Long): P6AcousticTransient =
        candidates.minBy { abs(it.centerTimeUs - truthUs) }

    private fun record(family: String, id: String, truthUs: Long, candidates: List<P6AcousticTransient>, details: Map<String, String> = emptyMap()) {
        val nearest = candidates.minByOrNull { abs(it.centerTimeUs - truthUs) }
        rows += Row(family, id, "audio", truthUs, nearest?.centerTimeUs, nearest?.lowerTimeUs, nearest?.upperTimeUs,
            nearest != null, nearest?.let { it.lowerTimeUs <= truthUs && truthUs <= it.upperTimeUs } == true, candidates.size,
            nearest?.let { it.centerTimeUs - truthUs }, details + mapOf("candidate_times_us" to candidates.joinToString(",") { it.centerTimeUs.toString() }))
    }

    private fun visualInput(pts: LongArray, noisePx: Double, cameraVelocity: Double): P7AnalysisInput {
        val observations = pts.flatMap { time ->
            val t = (time - 1_000_000L) / 1_000_000.0
            val pre = time < 1_000_000L
            val deterministicNoise = noisePx * sin(time.toDouble() / 100_003.0)
            listOf(P7TrackObservation("feature_a", time, (if (pre) 10.0 else 4.0) * t + cameraVelocity * t + deterministicNoise, 0.0, 0.10, evidenceKind = P7TrackEvidenceKind.FEATURE_TRACKLET))
        }
        return P7AnalysisInput(P6MediaProvenance.IMPORTED_MEDIA, P6AcousticQuality(8_000, 1, 0, 0, 0.0, null, emptyList()), emptyList(),
            listOf(P7TemporalCandidate("visual_event", 980_000L, 1_020_000L)), observations,
            if (cameraVelocity == 0.0) null else P7CameraTranslation(cameraVelocity, 0.0, 0.0, "oracle_camera"), 20_000L)
    }

    private fun mechanicsInput(massRatio: Double, restitution: Double): P7AnalysisInput {
        val uA = 10.0; val uB = -2.0; val mA = massRatio; val mB = 1.0
        val vA = (mA * uA + mB * uB - mB * restitution * (uA - uB)) / (mA + mB)
        val vB = (mA * uA + mB * uB + mA * restitution * (uA - uB)) / (mA + mB)
        val times = longArrayOf(690_000L, 790_000L, 895_000L, 1_105_000L, 1_215_000L, 1_310_000L)
        val observations = times.flatMap { time ->
            val t = (time - 1_000_000L) / 1_000_000.0
            val pre = time < 1_000_000L
            listOf(
                P7TrackObservation("body_a", time, (if (pre) uA else vA) * t, 0.0, 0.10, evidenceKind = P7TrackEvidenceKind.ANONYMOUS_BODY_HYPOTHESIS),
                P7TrackObservation("body_b", time, 10.0 + (if (pre) uB else vB) * t, 0.0, 0.10, evidenceKind = P7TrackEvidenceKind.ANONYMOUS_BODY_HYPOTHESIS),
            )
        }
        return P7AnalysisInput(P6MediaProvenance.IMPORTED_MEDIA, P6AcousticQuality(8_000, 1, 0, 0, 0.0, null, emptyList()), emptyList(),
            listOf(P7TemporalCandidate("synthetic_event", 980_000L, 1_020_000L)), observations, null, 20_000L)
    }

    private fun writeRows(additional: List<Row> = emptyList(), suffix: String = "temporal") {
        val target = File("build/p10-validation").apply { mkdirs() }.resolve("$suffix-matrix.jsonl")
        val all = rows + additional
        target.writeText(all.joinToString("\n") { it.json() } + "\n")
        println("P10_MATRIX_EVIDENCE=${target.absolutePath}; rows=${all.size}")
    }

    private data class Impulse(val timeUs: Long, val amplitude: Double)
    private enum class NoiseShape { WHITE, LOW_FREQUENCY, SPEECH_LIKE }
    private data class Noise(val shape: NoiseShape, val amplitude: Double) {
        fun value(frame: Int, rate: Int): Double = when (shape) {
            NoiseShape.WHITE -> amplitude * ((((frame.toLong() * 1_103_515_245L + 12_345L) ushr 16) and 0x7fff) / 16_383.5 - 1.0)
            NoiseShape.LOW_FREQUENCY -> amplitude * sin(2.0 * PI * 63.0 * frame / rate)
            NoiseShape.SPEECH_LIKE -> amplitude * (0.60 * sin(2.0 * PI * 173.0 * frame / rate) + 0.35 * sin(2.0 * PI * 317.0 * frame / rate) + 0.15 * sin(2.0 * PI * 617.0 * frame / rate)) * (0.55 + 0.45 * sin(2.0 * PI * 2.7 * frame / rate))
        }
    }
    private data class Row(val family: String, val id: String, val kind: String, val truthUs: Long?, val estimateUs: Long?, val lowerUs: Long?, val upperUs: Long?, val retained: Boolean, val covered: Boolean, val candidateCount: Int, val signedErrorUs: Long?, val details: Map<String, String>) {
        fun json(): String = "{\"family\":\"$family\",\"id\":\"$id\",\"kind\":\"$kind\",\"truth_us\":${truthUs ?: "null"},\"estimate_us\":${estimateUs ?: "null"},\"lower_us\":${lowerUs ?: "null"},\"upper_us\":${upperUs ?: "null"},\"retained\":$retained,\"covered\":$covered,\"candidate_count\":$candidateCount,\"signed_error_us\":${signedErrorUs ?: "null"},\"details\":{${details.entries.joinToString(",") { "\"${it.key}\":\"${it.value}\"" }}}}"
    }
    private fun frameTimeUs(frame: Int, rate: Int): Long = frame.toLong() * 1_000_000L / rate
}
