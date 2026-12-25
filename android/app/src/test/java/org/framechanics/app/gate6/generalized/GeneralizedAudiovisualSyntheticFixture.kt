package org.framechanics.app.gate6.generalized

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate6.association.AcousticPropagationEvidence
import org.framechanics.app.gate6.association.AdmittedAudiovisualAssociationEvidence
import org.framechanics.app.gate6.association.AudiovisualAssociationConfiguration
import org.framechanics.app.gate6.association.AudiovisualClockRelationKind
import org.framechanics.app.gate6.association.AudiovisualSourceRole
import org.framechanics.app.gate6.association.ClockResetState
import org.framechanics.app.gate6.association.EmissionDelayKind
import org.framechanics.app.gate6.association.GENERALIZED_AV_CLOCK_EVIDENCE_SCHEMA
import org.framechanics.app.gate6.association.GENERALIZED_AV_PROPAGATION_EVIDENCE_SCHEMA
import org.framechanics.app.gate6.association.GENERALIZED_AV_VERSION
import org.framechanics.app.gate6.association.GeneralizedAudiovisualAssociationAdmission
import org.framechanics.app.gate6.association.GeneralizedAudiovisualEvidenceAdmission
import org.framechanics.app.gate6.association.GeneralizedAudiovisualLineageExecutor
import org.framechanics.app.gate6.association.LineageBoundAudiovisualAssociationProduct
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.json.JSONArray
import org.json.JSONObject

internal data class AudiovisualFixtureOptions(
    val signalCase: AcousticSignalCase = AcousticSignalCase.CLICK_AND_TONE,
    val commonClock: Boolean = false,
    val clockKind: AudiovisualClockRelationKind = AudiovisualClockRelationKind.AFFINE_MEASURED,
    val clockOffsetSeconds: Double? = null,
    val clockDriftFraction: Double? = 0.0,
    val clockSigmaSeconds: Double? = 0.0002,
    val driftSigma: Double? = 1e-6,
    val secondClockOffsetDeltaSeconds: Double? = null,
    val clockCalibrated: Boolean = true,
    val resetState: ClockResetState = ClockResetState.NO_RESET_SUPPORTED,
    val propagationDelay: ClosedFloatingPointRange<Double>? = 0.003..0.004,
    val propagationCalibrated: Boolean = true,
    val distance: ClosedFloatingPointRange<Double>? = null,
    val soundSpeed: ClosedFloatingPointRange<Double>? = null,
    val emissionKind: EmissionDelayKind = EmissionDelayKind.EFFECTIVELY_IMMEDIATE_INTERVAL,
    val emissionDelay: ClosedFloatingPointRange<Double>? = 0.0..0.001,
    val emissionCalibrated: Boolean = true,
    val evidenceClass: EvidenceClass = EvidenceClass.SYNTHETIC_TEST,
    val sessionOverride: String? = null,
    val audioClockOverride: String? = null,
    val clockDependencies: List<String> = listOf("dep_av_clock"),
    val propagationDependencies: List<String> = listOf("dep_av_geometry", "dep_sound_speed"),
    val sourceEvidenceNodeIds: List<String> = emptyList(),
    /** Validation-only prefix; omitted by ordinary fixture callers. */
    val stableEvidencePrefix: String? = null,
)

internal object GeneralizedAudiovisualSyntheticFixture {
    private val clickAccepted by lazy { GeneralizedAcousticSyntheticFixture.execute(PcmFixtureOptions(signalCase = AcousticSignalCase.CLICK_AND_TONE)) }
    private val twoClickAccepted by lazy { GeneralizedAcousticSyntheticFixture.execute(PcmFixtureOptions(signalCase = AcousticSignalCase.TWO_CLICKS_AND_TONE)) }

    fun admitted(options: AudiovisualFixtureOptions = AudiovisualFixtureOptions()): AdmittedAudiovisualAssociationEvidence {
        val accepted = when {
            options.stableEvidencePrefix != null -> GeneralizedAcousticSyntheticFixture.execute(PcmFixtureOptions(
                signalCase = options.signalCase,
                clockDomainId = if (options.commonClock) "gate2_mp4_pts_us" else "synthetic_audio_frame_clock",
                stableEvidenceId = "${options.stableEvidencePrefix}_pcm",
            ))
            options.commonClock -> GeneralizedAcousticSyntheticFixture.execute(PcmFixtureOptions(signalCase = options.signalCase, clockDomainId = "gate2_mp4_pts_us"))
            options.signalCase == AcousticSignalCase.TWO_CLICKS_AND_TONE -> twoClickAccepted
            options.signalCase == AcousticSignalCase.CLICK_AND_TONE -> clickAccepted
            else -> GeneralizedAcousticSyntheticFixture.execute(PcmFixtureOptions(signalCase = options.signalCase))
        }
        val handoff = GeneralizedAcousticHandoffFactory.toAudiovisual(accepted)
        val boundary = GeneralizedAudiovisualAssociationAdmission.admit(handoff, GeneralizedAcousticSyntheticFixture.boundary)
        val (clock, propagation) = evidenceFiles(boundary.visualEventTimingAlternativesJson, handoff.transientEvidenceJson,
            handoff.audioClockDomainId, accepted.context.graph.sessionId, accepted.resultNodeId, options)
        return GeneralizedAudiovisualEvidenceAdmission.admit(boundary, clock, propagation, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
    }

    fun execute(options: AudiovisualFixtureOptions = AudiovisualFixtureOptions(), config: AudiovisualAssociationConfiguration = configuration()): LineageBoundAudiovisualAssociationProduct =
        GeneralizedAudiovisualLineageExecutor.execute(admitted(options), config)

    fun configuration(maximumEdges: Int = 256, maximumTopologies: Int = 128) = AudiovisualAssociationConfiguration(maximumEdges, maximumTopologies, 24, 20_000, .35)

    fun evidenceFiles(eventTimingJson: String, transientJson: String, defaultAudioClock: String, session: String, acousticNode: String,
        options: AudiovisualFixtureOptions): Pair<File, File> {
        val directory = Files.createTempDirectory("generalized-audiovisual-evidence").toFile()
        val eventRows = JSONArray(eventTimingJson)
        val event = (0 until eventRows.length()).map { eventRows.getJSONObject(it).getJSONObject("timing") }
            .firstOrNull { !it.optBoolean("missing_observation_support") } ?: eventRows.getJSONObject(0).getJSONObject("timing")
        val eventStart = event.getLong("earliest_plausible_onset_us") / 1e6
        val transientRows = JSONArray(transientJson)
        val transientStart = if (transientRows.length() > 0) transientRows.getJSONObject(0).getJSONObject("onset_interval")
            .getLong("start_time_nanoseconds") / 1e9 else eventStart
        val propagationStart = options.propagationDelay?.start ?: 0.0; val emissionStart = options.emissionDelay?.start ?: 0.0
        val inferredOffset = transientStart - eventStart - propagationStart - emissionStart
        val visualClock = "gate2_mp4_pts_us"; val audioClock = options.audioClockOverride ?: if (options.commonClock) visualClock else defaultAudioClock
        val clockRows = JSONArray().put(clockRow("clock_primary", options.clockKind,
            if (options.clockKind == AudiovisualClockRelationKind.AFFINE_MEASURED) options.clockOffsetSeconds ?: inferredOffset else if (options.clockKind == AudiovisualClockRelationKind.IDENTICAL_DOMAIN) 0.0 else null,
            if (options.clockKind in setOf(AudiovisualClockRelationKind.AFFINE_MEASURED, AudiovisualClockRelationKind.IDENTICAL_DOMAIN)) options.clockDriftFraction ?: 0.0 else null,
            options, options.clockDependencies))
        options.secondClockOffsetDeltaSeconds?.let { delta -> clockRows.put(clockRow("clock_alternative", AudiovisualClockRelationKind.AFFINE_MEASURED,
            inferredOffset + delta, options.clockDriftFraction ?: 0.0, options.copy(clockCalibrated = false), options.clockDependencies)) }
        val clock = JSONObject().put("schema_name", GENERALIZED_AV_CLOCK_EVIDENCE_SCHEMA).put("schema_version", GENERALIZED_AV_VERSION)
            .put("evidence_id", options.stableEvidencePrefix?.let { "${it}_clock" } ?: "av_clock_${System.nanoTime()}").put("session_id", options.sessionOverride ?: session).put("source_acoustic_node_id", acousticNode)
            .put("visual_clock_domain_id", visualClock).put("audio_clock_domain_id", audioClock).put("hypotheses", clockRows)
            .put("source_evidence_node_ids", options.sourceEvidenceNodeIds).put("dependency_group_ids", options.clockDependencies)
            .put("evidence_class", options.evidenceClass.name).put("validation_status", "SYNTHETICALLY_VERIFIED")
        val propRow = JSONObject().put("hypothesis_id", "propagation_primary")
            .putNullable("delay_min_seconds", options.propagationDelay?.start).putNullable("delay_max_seconds", options.propagationDelay?.endInclusive)
            .putNullable("distance_min_metres", options.distance?.start).putNullable("distance_max_metres", options.distance?.endInclusive)
            .putNullable("sound_speed_min_metres_per_second", options.soundSpeed?.start).putNullable("sound_speed_max_metres_per_second", options.soundSpeed?.endInclusive)
            .put("microphone_location_state", if (options.distance == null) "NOT_IDENTIFIABLE" else "CALIBRATED_INTERVAL")
            .put("source_locations", listOf("UNKNOWN_OR_EVENT_REGION", "SUPPORT_OR_ENVIRONMENT", "HIDDEN_OR_OFFSCREEN"))
            .put("source_roles", AudiovisualSourceRole.entries.map(Enum<*>::name)).put("independently_calibrated", options.propagationCalibrated)
            .put("identifiability", if (options.propagationCalibrated) ScientificIdentifiabilityStatus.IDENTIFIABLE.name else ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE.name)
            .put("relative_score", 1.0).put("dependency_group_ids", options.propagationDependencies).put("assumptions", listOf("SOURCE_NOT_BODY_COM"))
            .put("diagnostics", listOf("SYNTHETIC_TEST_HYPOTHESIS"))
        val emission = JSONObject().put("hypothesis_id", "emission_primary").put("kind", options.emissionKind.name)
            .putNullable("delay_min_seconds", options.emissionDelay?.start).putNullable("delay_max_seconds", options.emissionDelay?.endInclusive)
            .put("independently_calibrated", options.emissionCalibrated).put("relative_score", 1.0)
            .put("dependency_group_ids", options.propagationDependencies).put("diagnostics", emptyList<String>())
        val noEmission = JSONObject().put("hypothesis_id", "no_emission").put("kind", EmissionDelayKind.NO_ACOUSTIC_EMISSION.name)
            .put("delay_min_seconds", JSONObject.NULL).put("delay_max_seconds", JSONObject.NULL).put("independently_calibrated", false)
            .put("relative_score", .5).put("dependency_group_ids", options.propagationDependencies).put("diagnostics", listOf("NO_SOUND_BRANCH"))
        val propagation = JSONObject().put("schema_name", GENERALIZED_AV_PROPAGATION_EVIDENCE_SCHEMA).put("schema_version", GENERALIZED_AV_VERSION)
            .put("evidence_id", options.stableEvidencePrefix?.let { "${it}_propagation" } ?: "av_propagation_${System.nanoTime()}").put("session_id", options.sessionOverride ?: session).put("source_acoustic_node_id", acousticNode)
            .put("propagation_hypotheses", JSONArray().put(propRow)).put("emission_hypotheses", JSONArray().put(emission).put(noEmission))
            .put("source_evidence_node_ids", options.sourceEvidenceNodeIds).put("dependency_group_ids", options.propagationDependencies)
            .put("evidence_class", options.evidenceClass.name).put("validation_status", "SYNTHETICALLY_VERIFIED")
        val clockFile = File(directory, "clock.json").also { it.writeText(clock.toString(2)) }
        val propagationFile = File(directory, "propagation.json").also { it.writeText(propagation.toString(2)) }
        return clockFile to propagationFile
    }

    private fun clockRow(id: String, kind: AudiovisualClockRelationKind, offset: Double?, drift: Double?, options: AudiovisualFixtureOptions,
        dependencies: List<String>) = JSONObject().put("hypothesis_id", id).put("kind", kind.name).putNullable("offset_seconds", offset)
        .putNullable("drift_fraction", drift).putNullable("offset_standard_deviation_seconds", if (offset == null) null else options.clockSigmaSeconds)
        .putNullable("drift_standard_deviation", if (drift == null) null else options.driftSigma)
        .put("valid_visual_start_seconds", -1_000_000.0).put("valid_visual_end_seconds", 1_000_000.0).put("reset_state", options.resetState.name)
        .put("independently_calibrated", options.clockCalibrated).put("relative_score", 1.0).put("dependency_group_ids", dependencies)
        .put("diagnostics", listOf("SYNTHETIC_TEST_HYPOTHESIS"))
}

private fun JSONObject.putNullable(name: String, value: Any?) = put(name, value ?: JSONObject.NULL)
