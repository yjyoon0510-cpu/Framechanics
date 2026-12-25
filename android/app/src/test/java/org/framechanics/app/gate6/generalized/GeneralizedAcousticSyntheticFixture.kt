package org.framechanics.app.gate6.generalized

import java.io.File
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import org.framechanics.app.gate5.worldstate.GeneralizedMechanicsEvidenceAdmission
import org.framechanics.app.gate5.worldstate.GeneralizedMechanicsHandoffFactory
import org.framechanics.app.gate5.worldstate.GeneralizedMechanicsLineageExecutor
import org.framechanics.app.gate5.worldstate.GeneralizedMechanicsSyntheticFixture
import org.framechanics.app.gate5.worldstate.MechanicsEvidenceOptions
import org.framechanics.app.gate6.mechanics.GeneralizedAcousticEventInput
import org.framechanics.app.gate6.mechanics.GeneralizedAcousticEventInputAdmission
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.ScientificLineageDigests
import org.json.JSONArray
import org.json.JSONObject

internal enum class AcousticSignalCase { CLEAN_DAMPED, TWO_DAMPED, CLOSE_MODES, CLICK_AND_TONE, TWO_CLICKS_AND_TONE, F08_VALIDATION_TWO_CLICKS_TWO_MODES, CLIPPED, GAIN_STEP, SILENCE, NONSTATIONARY, COLORED_NOISE }

internal data class PcmFixtureOptions(
    val signalCase: AcousticSignalCase = AcousticSignalCase.CLEAN_DAMPED,
    val sampleRateHz: Int = 8192,
    val frameCount: Int = 8192,
    val frequencyHz: Double = 731.25,
    val secondFrequencyHz: Double = 1234.5,
    val dampingPerSecond: Double = 6.0,
    val secondDampingPerSecond: Double = 14.0,
    val sessionOverride: String? = null,
    val declaredFrameCountOverride: Long? = null,
    val declaredSampleRateOverride: Int? = null,
    val evidenceClass: GeneralizedPcmEvidenceClass = GeneralizedPcmEvidenceClass.SYNTHETIC_TEST,
    val pcmDigestOverride: String? = null,
    val dependencyGroupIds: List<String> = listOf("dep_pcm_samples", "dep_audio_clock", "dep_device_transfer"),
    val clockDomainId: String = "synthetic_audio_frame_clock",
    /** Session-clock origin for synthetic evidence.  This is evidence timing, not an inference input. */
    val captureStartNanoseconds: Long = 1_000_000_000L,
    /** Validation campaigns may supply a stable opaque ID for a true independent repeat. */
    val stableEvidenceId: String? = null,
    /** Fixture-only raw excitation positions; never supplied to production inference. */
    val validationTransientClickStartsFrames: List<Int>? = null,
)

/**
 * Development-validation fixture only for F08.  Its waveform parameters are observable-signal
 * construction parameters; no modal/source labels are passed to Gate 6 inference.
 */
internal object F08ValidationOnlyTwoClickTwoModeFixture {
    const val fixtureId = "f08_validation_only_two_click_two_mode_v1"
    const val sampleRateHz = 8192
    const val frameCount = 8192
    const val sessionOriginNanoseconds = 1_000_000_000L
    const val firstExcitationStartFrame = 1180
    // floor(0.421 s * 8192 Hz): the frozen relative-time target lies inside the
    // independently generated finite-support excitation interval, not on its exterior.
    const val secondExcitationStartFrame = 3448
    const val firstModeHz = 731.25
    const val secondModeHz = 1234.5

    fun options(stableEvidenceId: String? = null) = PcmFixtureOptions(
        signalCase = AcousticSignalCase.F08_VALIDATION_TWO_CLICKS_TWO_MODES,
        sampleRateHz = sampleRateHz,
        frameCount = frameCount,
        frequencyHz = firstModeHz,
        secondFrequencyHz = secondModeHz,
        captureStartNanoseconds = sessionOriginNanoseconds,
        stableEvidenceId = stableEvidenceId,
    )
}

internal object GeneralizedAcousticSyntheticFixture {
    val boundary: GeneralizedAcousticEventInput by lazy {
        val base = GeneralizedMechanicsSyntheticFixture.base(2, contiguousObservationSupport = true)
        val mechanicsEvidence = GeneralizedMechanicsSyntheticFixture.evidence(base, MechanicsEvidenceOptions(
            stableEvidenceId = "generalized_acoustic_boundary_mechanics",
        ))
        val mechanicsInput = GeneralizedMechanicsEvidenceAdmission.admit(base.input, listOf(mechanicsEvidence), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
        val mechanics = GeneralizedMechanicsLineageExecutor.execute(mechanicsInput, GeneralizedMechanicsSyntheticFixture.configuration())
        GeneralizedAcousticEventInputAdmission.admit(GeneralizedMechanicsHandoffFactory.toGate6(mechanics))
    }

    fun pcmEvidence(options: PcmFixtureOptions = PcmFixtureOptions()): Pair<File, File> {
        val directory = Files.createTempDirectory("generalized-acoustic-evidence").toFile()
        val pcm = File(directory, "synthetic_s16le.pcm")
        val samples = samples(options)
        val bytes = ByteArray(samples.size * 2)
        samples.forEachIndexed { index, sample ->
            val value = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort().toInt()
            bytes[2 * index] = (value and 0xff).toByte(); bytes[2 * index + 1] = ((value ushr 8) and 0xff).toByte()
        }
        pcm.writeBytes(bytes)
        val digest = ScientificLineageDigests.sha256(bytes)
        val evidence = File(directory, "pcm_evidence.json")
        val root = JSONObject().put("schema_name", GENERALIZED_PCM_EVIDENCE_SCHEMA).put("schema_version", GENERALIZED_PCM_EVIDENCE_VERSION)
            .put("evidence_id", options.stableEvidenceId ?: "pcm_evidence_${System.nanoTime()}").put("session_id", options.sessionOverride ?: boundary.lineageContext.graph.sessionId)
            .put("source_mechanics_node_id", boundary.sourceMechanicsNodeId).put("pcm_artifact_id", "synthetic_pcm_artifact")
            .put("pcm_canonical_path", pcm.canonicalPath).put("pcm_sha256", options.pcmDigestOverride ?: digest)
            .put("sample_rate_hz", options.declaredSampleRateOverride ?: options.sampleRateHz).put("channel_count", 1)
            .put("encoding", PcmEncoding.PCM_SIGNED_16_LITTLE_ENDIAN.name).put("frame_count", options.declaredFrameCountOverride ?: samples.size.toLong())
            .put("clock_domain_id", options.clockDomainId)
            .put("timestamps", JSONArray().put(JSONObject().put("audio_frame_position", 0).put("capture_time_nanoseconds", options.captureStartNanoseconds)
                .put("standard_uncertainty_nanoseconds", 50_000L)).put(JSONObject().put("audio_frame_position", samples.size)
                .put("capture_time_nanoseconds", options.captureStartNanoseconds + samples.size.toLong() * 1_000_000_000L / options.sampleRateHz)
                .put("standard_uncertainty_nanoseconds", 50_000L)))
            .put("processing", JSONObject().put("audio_source_mode", "SYNTHETIC_UNPROCESSED_REFERENCE")
                .put("device_id", "synthetic_device").put("automatic_gain_control_state", if (options.signalCase == AcousticSignalCase.GAIN_STEP) "POSSIBLE" else "DISABLED_VERIFIED")
                .put("noise_suppressor_state", "DISABLED_VERIFIED").put("acoustic_echo_canceler_state", "DISABLED_VERIFIED")
                .put("other_effects", emptyList<String>()))
            .put("digital_minimum_code", Short.MIN_VALUE.toInt()).put("digital_maximum_code", Short.MAX_VALUE.toInt())
            .put("source_evidence_node_ids", emptyList<String>()).put("dependency_group_ids", options.dependencyGroupIds)
            .put("assumptions", listOf("SYNTHETIC_SIGNAL", "NO_VISUAL_EVENT_ASSOCIATION", "UNKNOWN_MICROPHONE_GAIN"))
            .put("evidence_class", options.evidenceClass.name).put("validation_status", "SYNTHETICALLY_VERIFIED")
        evidence.writeText(root.toString(2))
        return pcm to evidence
    }

    fun admit(options: PcmFixtureOptions = PcmFixtureOptions()): AdmittedGeneralizedPcmInput {
        val (_, evidence) = pcmEvidence(options)
        return GeneralizedPcmEvidenceAdmission.admit(boundary, evidence, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
    }

    fun execute(options: PcmFixtureOptions = PcmFixtureOptions(), config: GeneralizedAcousticConfiguration = configuration()) =
        GeneralizedAcousticLineageExecutor.execute(admit(options), config)

    /** Raw synthetic samples for fixture-generation verification only; never accepted by inference as labels. */
    internal fun validationOnlySamples(options: PcmFixtureOptions): IntArray = samples(options)

    fun configuration() = GeneralizedAcousticConfiguration(
        listOf(256, 1024, 4096), .5, 8, 6, 96, 24, 20.0, .01, 1.0, .98,
        6.0, 3.0, .85, 6, .25, .75, 25e-6,
    )

    private fun samples(options: PcmFixtureOptions): IntArray {
        var state = 0x13579bdf
        fun noise(scale: Double): Double { state = state * 1664525 + 1013904223; return (((state ushr 8) and 0xffff) / 32767.5 - 1.0) * scale }
        return IntArray(options.frameCount) { index ->
            val t = index.toDouble() / options.sampleRateHz
            val first = 11_000.0 * exp(-options.dampingPerSecond * t) * sin(2 * PI * options.frequencyHz * t + .2)
            val value = when (options.signalCase) {
                AcousticSignalCase.CLEAN_DAMPED -> first + noise(18.0)
                AcousticSignalCase.TWO_DAMPED -> first + 7_000.0 * exp(-options.secondDampingPerSecond * t) * sin(2 * PI * options.secondFrequencyHz * t + .7) + noise(20.0)
                AcousticSignalCase.CLOSE_MODES -> first + 9_000.0 * exp(-5.0 * t) * sin(2 * PI * (options.frequencyHz + 1.0) * t + .9) + noise(10.0)
                AcousticSignalCase.CLICK_AND_TONE -> first * .25 + (options.validationTransientClickStartsFrames ?: listOf(3456)).sumOf { start ->
                    if (index in start..start + 8) 26_000.0 * sin(PI * (index - start) / 9.0) else 0.0
                }
                AcousticSignalCase.TWO_CLICKS_AND_TONE -> first * .15 + when (index) {
                    in 1180..1188 -> 27_000.0 * sin(PI * (index - 1180) / 9.0)
                    in 3456..3464 -> 26_000.0 * sin(PI * (index - 3456) / 9.0)
                    else -> 0.0
                }
                AcousticSignalCase.F08_VALIDATION_TWO_CLICKS_TWO_MODES ->
                    first * .15 + 7_000.0 * exp(-options.secondDampingPerSecond * t) *
                        sin(2 * PI * options.secondFrequencyHz * t + .7) + when (index) {
                            in F08ValidationOnlyTwoClickTwoModeFixture.firstExcitationStartFrame..F08ValidationOnlyTwoClickTwoModeFixture.firstExcitationStartFrame + 8 ->
                                27_000.0 * sin(PI * (index - F08ValidationOnlyTwoClickTwoModeFixture.firstExcitationStartFrame) / 9.0)
                            in F08ValidationOnlyTwoClickTwoModeFixture.secondExcitationStartFrame..F08ValidationOnlyTwoClickTwoModeFixture.secondExcitationStartFrame + 8 ->
                                26_000.0 * sin(PI * (index - F08ValidationOnlyTwoClickTwoModeFixture.secondExcitationStartFrame) / 9.0)
                            else -> 0.0
                        }
                AcousticSignalCase.CLIPPED -> (first * 5.0).coerceIn(-32768.0, 32767.0)
                AcousticSignalCase.GAIN_STEP -> first * if (index < options.frameCount / 2) .2 else 1.0
                AcousticSignalCase.SILENCE -> 0.0
                AcousticSignalCase.NONSTATIONARY -> 10_000.0 * exp(-3.0 * t) * sin(2 * PI * (options.frequencyHz * t + 100.0 * t * t))
                AcousticSignalCase.COLORED_NOISE -> .92 * noise(6000.0) + .08 * sin(2 * PI * 60.0 * t) * 6000.0
            }
            value.roundToInt()
        }
    }
}
