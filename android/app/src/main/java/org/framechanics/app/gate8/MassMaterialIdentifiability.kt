package org.framechanics.app.gate8

import kotlin.math.abs
import kotlin.math.hypot

enum class MassStatus { ABSOLUTE_MASS_NOT_IDENTIFIABLE, ABSOLUTE_MASS_IDENTIFIABLE, CHANNELS_INCOMPATIBLE, INSUFFICIENT_DATA }
enum class AbsoluteMassBlocker {
    UNKNOWN_EXTERNAL_IMPULSE,
    METRIC_SCALE_UNKNOWN,
    THICKNESS_UNKNOWN,
    MICROPHONE_GAIN_UNKNOWN,
    STIFFNESS_DENSITY_SYMMETRY,
}
enum class ChannelCompatibilityStatus { COMPATIBLE, INCOMPATIBLE, NOT_COMPARABLE, INVALID }
enum class ContinuousMaterialConstraintStatus { IDENTIFIABLE, MODEL_DEPENDENT, NOT_IDENTIFIABLE, INSUFFICIENT_DATA, INVALID }

data class MassRatioEvidence(
    val numeratorBodyId: String,
    val denominatorBodyId: String,
    val ratio: Double,
    val standardDeviation: Double,
    val uncertaintyDependencyGroupId: String? = null,
)
data class AbsoluteMassAnchor(
    val bodyId: String,
    val kilograms: Double,
    val standardDeviationKg: Double,
    val calibrated: Boolean,
    val uncertaintyDependencyGroupId: String? = null,
)
data class ChannelConstraint(
    val channelId: String,
    val bodyId: String,
    val kilograms: Double?,
    val standardDeviationKg: Double?,
    val description: String,
    /** Same group means shared calibration/model uncertainty, not independent confirmation. */
    val dependencyGroupId: String? = null,
)
data class ChannelAssessment(
    val channelId: String,
    val bodyId: String,
    val dependencyGroupId: String?,
    val status: ChannelCompatibilityStatus,
    val standardizedResidualAgainstAnchor: Double?,
    val diagnostics: List<String>,
)
/** A scalar continuous-property constraint; it is not a semantic material label or a fusion weight. */
data class ContinuousMaterialConstraint(
    val bodyId: String?,
    val parameterId: String,
    val value: Double?,
    val unit: String?,
    val status: ContinuousMaterialConstraintStatus,
    val dependencyGroupId: String? = null,
    val diagnostics: List<String> = emptyList(),
)
data class MassFusionResult(
    val status: MassStatus,
    val massRatio: MassRatioEvidence?,
    val absoluteMassKg: Double?,
    val absoluteMassesKg: Map<String, Double>,
    val continuousMaterialConstraints: List<String>,
    val diagnostics: List<String>,
    val channelAssessments: List<ChannelAssessment> = emptyList(),
    val materialConstraintRecords: List<ContinuousMaterialConstraint> = emptyList(),
    /** Propagated only from the declared calibrated-anchor and mass-ratio uncertainties. */
    val absoluteMassStandardDeviationKg: Double? = null,
    val absoluteMassStandardDeviationsKg: Map<String, Double> = emptyMap(),
    val absoluteMassBodyId: String? = null,
)

/**
 * Identifiability gate for independently retained physical channels.  It intentionally never
 * computes a weighted average across channels: agreement is evidence of compatibility, not a
 * licence to hide model disagreement or manufacture an absolute scale.
 */
class MassMaterialIdentifiability {
    fun infer(
        ratio: MassRatioEvidence?,
        anchor: AbsoluteMassAnchor?,
        channels: List<ChannelConstraint>,
        materialConstraints: List<String> = emptyList(),
        blockers: Set<AbsoluteMassBlocker> = emptySet(),
        materialConstraintRecords: List<ContinuousMaterialConstraint> = emptyList(),
    ): MassFusionResult {
        val normalizedMaterialConstraints = normalizeMaterialConstraints(materialConstraintRecords)
        if (ratio == null && anchor == null) return result(MassStatus.INSUFFICIENT_DATA, null, null, materialConstraints, listOf("NO_MASS_EVIDENCE"), materialConstraintRecords = normalizedMaterialConstraints)
        if (ratio != null && (ratio.numeratorBodyId.isBlank() || ratio.denominatorBodyId.isBlank() || ratio.numeratorBodyId == ratio.denominatorBodyId || !ratio.ratio.isFinite() || ratio.ratio <= 0.0 || !ratio.standardDeviation.isFinite() || ratio.standardDeviation <= 0.0)) {
            return result(MassStatus.INSUFFICIENT_DATA, ratio, null, materialConstraints, listOf("INVALID_MASS_RATIO_EVIDENCE"), materialConstraintRecords = normalizedMaterialConstraints)
        }
        if (anchor == null || !anchor.calibrated) return result(
            MassStatus.ABSOLUTE_MASS_NOT_IDENTIFIABLE, ratio, null, materialConstraints,
            listOf("COMMON_MASS_SCALE_GAUGE", "NO_CALIBRATED_ABSOLUTE_ANCHOR"),
            materialConstraintRecords = normalizedMaterialConstraints,
        )
        if (!anchor.kilograms.isFinite() || anchor.kilograms <= 0.0 || !anchor.standardDeviationKg.isFinite() || anchor.standardDeviationKg <= 0.0) {
            return result(MassStatus.INSUFFICIENT_DATA, ratio, null, materialConstraints, listOf("INVALID_CALIBRATED_ANCHOR"), materialConstraintRecords = normalizedMaterialConstraints)
        }
        if (blockers.isNotEmpty()) return result(
            MassStatus.ABSOLUTE_MASS_NOT_IDENTIFIABLE, ratio, null, materialConstraints,
            blockers.sortedBy { it.name }.map { "ABSOLUTE_MASS_BLOCKED_${it.name}" },
            materialConstraintRecords = normalizedMaterialConstraints,
        )
        val assessments = assessChannels(anchor, channels)
        val invalidChannel = assessments.any { it.status == ChannelCompatibilityStatus.INVALID && it.bodyId == anchor.bodyId }
        if (invalidChannel) return result(MassStatus.INSUFFICIENT_DATA, ratio, null, materialConstraints, listOf("INVALID_CHANNEL_CONSTRAINT"), materialConstraintRecords = normalizedMaterialConstraints)
        val incompatible = assessments.any { it.status == ChannelCompatibilityStatus.INCOMPATIBLE }
        if (incompatible) return MassFusionResult(MassStatus.CHANNELS_INCOMPATIBLE, ratio, null, emptyMap(), materialConstraints, listOf("CHANNEL_DISAGREEMENT_NOT_AVERAGED"), assessments, normalizedMaterialConstraints)
        val ratioLinksAnchor = ratio != null && anchor.bodyId in setOf(ratio.numeratorBodyId, ratio.denominatorBodyId)
        val dependencyGroupsSupportPropagation = ratio == null || !ratioLinksAnchor ||
            (!ratio.uncertaintyDependencyGroupId.isNullOrBlank() && !anchor.uncertaintyDependencyGroupId.isNullOrBlank() &&
                ratio.uncertaintyDependencyGroupId != anchor.uncertaintyDependencyGroupId)
        // The calibrated anchor remains a valid absolute observation even when a linked ratio's
        // covariance with it is undeclared. In that case do not emit a precision-bearing linked
        // mass; retain the ratio separately for a dependency-aware future combination.
        val admittedLinkedRatio = ratio.takeIf { ratioLinksAnchor && dependencyGroupsSupportPropagation }
        val masses = deriveLinkedMasses(admittedLinkedRatio, anchor)
        val massStandardDeviations = deriveLinkedMassStandardDeviations(admittedLinkedRatio, anchor)
        val diagnostics = buildList {
            add("CALIBRATED_ABSOLUTE_ANCHOR")
            add("FUSION_CONDITIONAL_ON_CHANNEL_COMPATIBILITY")
            if (ratio != null && !ratioLinksAnchor) add("MASS_RATIO_COMPONENT_NOT_CONNECTED_TO_ANCHOR")
            if (ratioLinksAnchor && !dependencyGroupsSupportPropagation) add("LINKED_MASS_UNCERTAINTY_DEPENDENCY_UNRESOLVED_NOT_PROPAGATED")
            if (channels.any { it.bodyId != anchor.bodyId }) add("CHANNELS_FOR_OTHER_BODIES_RETAINED_NOT_FUSED")
            if (assessments.mapNotNull { it.dependencyGroupId }.groupingBy { it }.eachCount().any { it.value > 1 }) add("CHANNEL_DEPENDENCY_GROUPS_NOT_TREATED_AS_INDEPENDENT_CONFIRMATION")
        }
        return MassFusionResult(MassStatus.ABSOLUTE_MASS_IDENTIFIABLE, ratio, anchor.kilograms, masses, materialConstraints, diagnostics, assessments, normalizedMaterialConstraints, anchor.standardDeviationKg, massStandardDeviations, anchor.bodyId)
    }

    fun assessChannels(anchor: AbsoluteMassAnchor, channels: List<ChannelConstraint>): List<ChannelAssessment> {
        if (channels.map { it.channelId }.distinct().size != channels.size) return channels.map {
            ChannelAssessment(it.channelId, it.bodyId, it.dependencyGroupId, ChannelCompatibilityStatus.INVALID, null, listOf("DUPLICATE_CHANNEL_ID"))
        }
        return channels.map { channel ->
            if (channel.bodyId != anchor.bodyId) return@map ChannelAssessment(channel.channelId, channel.bodyId, channel.dependencyGroupId, ChannelCompatibilityStatus.NOT_COMPARABLE, null, listOf("CHANNEL_BODY_DIFFERS_FROM_ANCHOR"))
            val kilograms = channel.kilograms
            val sigma = channel.standardDeviationKg
            if (kilograms == null || sigma == null || !kilograms.isFinite() || kilograms <= 0.0 || !sigma.isFinite() || sigma <= 0.0) return@map ChannelAssessment(channel.channelId, channel.bodyId, channel.dependencyGroupId, ChannelCompatibilityStatus.INVALID, null, listOf("CHANNEL_VALUE_OR_UNCERTAINTY_INVALID"))
            val residual = abs(kilograms - anchor.kilograms) / hypot(sigma, anchor.standardDeviationKg)
            val status = if (residual <= 4.0) ChannelCompatibilityStatus.COMPATIBLE else ChannelCompatibilityStatus.INCOMPATIBLE
            ChannelAssessment(channel.channelId, channel.bodyId, channel.dependencyGroupId, status, residual, listOf("CHANNEL_VALUES_NOT_AVERAGED"))
        }
    }

    private fun deriveLinkedMasses(ratio: MassRatioEvidence?, anchor: AbsoluteMassAnchor): Map<String, Double> {
        if (ratio == null) return mapOf(anchor.bodyId to anchor.kilograms)
        return when (anchor.bodyId) {
            ratio.numeratorBodyId -> mapOf(anchor.bodyId to anchor.kilograms, ratio.denominatorBodyId to anchor.kilograms / ratio.ratio)
            ratio.denominatorBodyId -> mapOf(ratio.numeratorBodyId to anchor.kilograms * ratio.ratio, anchor.bodyId to anchor.kilograms)
            else -> mapOf(anchor.bodyId to anchor.kilograms)
        }
    }

    private fun deriveLinkedMassStandardDeviations(ratio: MassRatioEvidence?, anchor: AbsoluteMassAnchor): Map<String, Double> {
        if (ratio == null) return mapOf(anchor.bodyId to anchor.standardDeviationKg)
        return when (anchor.bodyId) {
            ratio.numeratorBodyId -> {
                val denominatorSigma = hypot(anchor.standardDeviationKg / ratio.ratio, anchor.kilograms * ratio.standardDeviation / (ratio.ratio * ratio.ratio))
                mapOf(anchor.bodyId to anchor.standardDeviationKg, ratio.denominatorBodyId to denominatorSigma)
            }
            ratio.denominatorBodyId -> {
                val numeratorSigma = hypot(ratio.ratio * anchor.standardDeviationKg, anchor.kilograms * ratio.standardDeviation)
                mapOf(ratio.numeratorBodyId to numeratorSigma, anchor.bodyId to anchor.standardDeviationKg)
            }
            else -> mapOf(anchor.bodyId to anchor.standardDeviationKg)
        }
    }

    private fun result(status: MassStatus, ratio: MassRatioEvidence?, mass: Double?, materials: List<String>, diagnostics: List<String>, materialConstraintRecords: List<ContinuousMaterialConstraint> = emptyList()) =
        MassFusionResult(status, ratio, mass, emptyMap(), materials, diagnostics, materialConstraintRecords = materialConstraintRecords)

    private fun normalizeMaterialConstraints(records: List<ContinuousMaterialConstraint>) = records.map { record ->
        val invalid = record.parameterId.isBlank() ||
            ((record.status == ContinuousMaterialConstraintStatus.IDENTIFIABLE || record.status == ContinuousMaterialConstraintStatus.MODEL_DEPENDENT) &&
                (record.value == null || !record.value.isFinite() || record.unit.isNullOrBlank())) ||
            (record.value != null && !record.value.isFinite())
        if (!invalid) record else record.copy(status = ContinuousMaterialConstraintStatus.INVALID, diagnostics = record.diagnostics + "MATERIAL_CONSTRAINT_VALUE_UNIT_OR_PARAMETER_INVALID")
    }
}
