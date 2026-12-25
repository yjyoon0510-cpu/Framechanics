package org.framechanics.app.gate5

import org.framechanics.app.identifiability.DeclaredGaugeDirection
import org.framechanics.app.identifiability.IdentifiabilityAnalysisStatus
import org.framechanics.app.identifiability.LinearizedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.LinearizedParameter
import org.framechanics.app.identifiability.LinearizedTarget
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.identifiability.SensitivityObservation
import kotlin.math.abs
import kotlin.math.max

/** Pure SI-only Gate 5 reference-compatible mechanics constraints. */
enum class MechanicsIdentifiability { IDENTIFIABLE, MODEL_DEPENDENT, NOT_IDENTIFIABLE, INSUFFICIENT_DATA }
enum class MechanicsModel { ISOLATED_PAIR_IMPULSE, EXTERNAL_IMPULSE, BODY_ENVIRONMENT, JOINT_MULTICONTACT, UNRESOLVED }

data class MetricVelocity(
    val metresPerSecond: Double,
    val standardDeviationMetresPerSecond: Double? = null,
    /** Same nonblank ID denotes potentially correlated error; no independence is assumed. */
    val uncertaintyDependencyGroupId: String? = null,
)
data class BodyVelocityChange(val bodyId: String, val before: MetricVelocity?, val after: MetricVelocity?)
data class MechanicsObservation(
    val changes: List<BodyVelocityChange>,
    val timeIntervalSeconds: Double?,
    val metricScaleEstablished: Boolean,
    val externalImpulsePossible: Boolean,
    val rotationObserved: Boolean,
    val simultaneousParticipants: Boolean = false,
)
data class MechanicsResult(
    val selectedModels: List<MechanicsModel>,
    val massRatioFirstOverSecond: Double?,
    val impulsePerMassMetresPerSecond: Map<String, Double>,
    val absoluteMassIdentifiability: MechanicsIdentifiability,
    val restitutionIdentifiability: MechanicsIdentifiability,
    val rotationalIdentifiability: MechanicsIdentifiability,
    val diagnostics: List<String>,
    /** First-order uncertainty from declared independent pre/post velocity uncertainties only. */
    val massRatioStandardDeviation: Double? = null,
    val massRatioNumeratorBodyId: String? = null,
    val massRatioDenominatorBodyId: String? = null,
)

class GeneralImpulseInference {
    fun infer(observation: MechanicsObservation): MechanicsResult {
        if (!observation.metricScaleEstablished || observation.timeIntervalSeconds == null || !observation.timeIntervalSeconds.isFinite() || observation.timeIntervalSeconds <= 0.0) {
            return refusal("METRIC_SCALE_OR_TIME_INTERVAL_MISSING")
        }
        if (observation.changes.any { it.bodyId.isBlank() } || observation.changes.map { it.bodyId }.distinct().size != observation.changes.size) {
            return refusal("INVALID_OR_DUPLICATE_BODY_IDENTITY")
        }
        val changes = observation.changes.mapNotNull { row ->
            val before = row.before
            val after = row.after
            if (before == null || after == null || !before.metresPerSecond.isFinite() || !after.metresPerSecond.isFinite()) null else {
                val uncertainty = deltaStandardDeviation(before, after)
                row.bodyId to uncertainty.copy(value = after.metresPerSecond - before.metresPerSecond)
            }
        }
        if (changes.isEmpty()) return refusal("NO_PRE_POST_METRIC_VELOCITY")
        if (changes.size != observation.changes.size) return refusal("MISSING_OR_NONFINITE_SCALAR_PARTICIPANT_STATE")
        val impulsePerMass = changes.associate { it.first to it.second.value }
        val diagnostics = mutableListOf("VELOCITY_CHANGE_EQUALS_NET_IMPULSE_PER_MASS")
        val rotation = if (observation.rotationObserved) MechanicsIdentifiability.MODEL_DEPENDENT else MechanicsIdentifiability.NOT_IDENTIFIABLE
        if (observation.simultaneousParticipants || changes.size >= 3) {
            diagnostics += "JOINT_MULTICONTACT_NO_PAIRWISE_DECOMPOSITION"
            return MechanicsResult(listOf(MechanicsModel.JOINT_MULTICONTACT, MechanicsModel.EXTERNAL_IMPULSE), null, impulsePerMass,
                MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotation, diagnostics)
        }
        if (changes.size == 1) {
            diagnostics += "BODY_ENVIRONMENT_OR_EXTERNAL_CAUSE_UNRESOLVED"
            return MechanicsResult(listOf(MechanicsModel.BODY_ENVIRONMENT, MechanicsModel.EXTERNAL_IMPULSE), null, impulsePerMass,
                MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotation, diagnostics)
        }
        val (firstId, firstChange) = changes[0]
        val (secondId, secondChange) = changes[1]
        val firstDelta = firstChange.value
        val secondDelta = secondChange.value
        if (observation.externalImpulsePossible) {
            diagnostics += "EXTERNAL_IMPULSE_COMPETES_WITH_ISOLATED_PAIR"
            return MechanicsResult(listOf(MechanicsModel.EXTERNAL_IMPULSE, MechanicsModel.ISOLATED_PAIR_IMPULSE), null, impulsePerMass,
                MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotation, diagnostics)
        }
        val conditioningScale = max(abs(firstDelta), abs(secondDelta)).coerceAtLeast(1.0)
        if (abs(firstDelta) <= 1e-12 * conditioningScale || abs(secondDelta) <= 1e-12 * conditioningScale || firstDelta * secondDelta >= 0.0) {
            diagnostics += "ISOLATED_EQUAL_OPPOSITE_IMPULSE_NOT_SUPPORTED"
            return MechanicsResult(listOf(MechanicsModel.UNRESOLVED, MechanicsModel.EXTERNAL_IMPULSE), null, impulsePerMass,
                MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotation, diagnostics)
        }
        val ratio = -secondDelta / firstDelta
        if (!ratio.isFinite() || ratio <= 0.0) {
            diagnostics += "ISOLATED_MASS_RATIO_NUMERICALLY_INVALID"
            return MechanicsResult(listOf(MechanicsModel.UNRESOLVED, MechanicsModel.EXTERNAL_IMPULSE), null, impulsePerMass,
                MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotation, diagnostics)
        }
        diagnostics += "ISOLATED_PAIR_MASS_RATIO_IDENTIFIABLE"
        diagnostics += "COMMON_MASS_SCALE_GAUGE_REMAINS"
        if (!auditPairMassScale(listOf(listOf(ratio * firstDelta, secondDelta)), firstId, secondId, diagnostics)) {
            diagnostics += "LINEARIZED_IDENTIFIABILITY_AUDIT_FAILED"
            return MechanicsResult(listOf(MechanicsModel.UNRESOLVED), null, impulsePerMass,
                MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotation, diagnostics)
        }
        val ratioSigma = ratioStandardDeviation(firstDelta, firstChange, secondDelta, secondChange)
        if (ratioSigma == null) {
            diagnostics += if (firstChange.dependencyGroups.intersect(secondChange.dependencyGroups).isNotEmpty() || firstChange.unresolvedDependency || secondChange.unresolvedDependency) "MASS_RATIO_UNCERTAINTY_DEPENDENCY_UNRESOLVED" else "MASS_RATIO_UNCERTAINTY_NOT_QUANTIFIED"
        }
        else diagnostics += "MASS_RATIO_LINEARIZED_UNCERTAINTY_PROPAGATED"
        return MechanicsResult(listOf(MechanicsModel.ISOLATED_PAIR_IMPULSE), ratio, impulsePerMass,
            MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotation, diagnostics, ratioSigma, firstId, secondId)
    }

    private fun refusal(reason: String) = MechanicsResult(
        listOf(MechanicsModel.UNRESOLVED), null, emptyMap(), MechanicsIdentifiability.INSUFFICIENT_DATA,
        MechanicsIdentifiability.INSUFFICIENT_DATA, MechanicsIdentifiability.INSUFFICIENT_DATA, listOf(reason),
    )
}

private data class ScalarChange(val value: Double, val standardDeviation: Double?, val dependencyGroups: Set<String>, val unresolvedDependency: Boolean)
private fun deltaStandardDeviation(before: MetricVelocity, after: MetricVelocity): ScalarChange {
    val beforeSigma = before.standardDeviationMetresPerSecond
    val afterSigma = after.standardDeviationMetresPerSecond
    val groups = listOfNotNull(before.uncertaintyDependencyGroupId?.takeIf { it.isNotBlank() }, after.uncertaintyDependencyGroupId?.takeIf { it.isNotBlank() }).toSet()
    val repeatedGroup = before.uncertaintyDependencyGroupId?.takeIf { it.isNotBlank() } == after.uncertaintyDependencyGroupId?.takeIf { it.isNotBlank() } && before.uncertaintyDependencyGroupId?.isNotBlank() == true
    if (beforeSigma == null && afterSigma == null) return ScalarChange(0.0, null, groups, repeatedGroup)
    if (beforeSigma == null || afterSigma == null || !beforeSigma.isFinite() || !afterSigma.isFinite() || beforeSigma < 0.0 || afterSigma < 0.0 || repeatedGroup) return ScalarChange(0.0, null, groups, repeatedGroup)
    return ScalarChange(0.0, kotlin.math.hypot(beforeSigma, afterSigma), groups, false)
}
private fun ratioStandardDeviation(first: Double, firstChange: ScalarChange, second: Double, secondChange: ScalarChange): Double? {
    val firstSigma = firstChange.standardDeviation
    val secondSigma = secondChange.standardDeviation
    if (firstSigma == null || secondSigma == null || first == 0.0 || firstChange.dependencyGroups.intersect(secondChange.dependencyGroups).isNotEmpty()) return null
    return kotlin.math.sqrt((secondSigma / first) * (secondSigma / first) + (second * firstSigma / (first * first)) * (second * firstSigma / (first * first)))
}

/** Explicit SI vector observation types for the general (not one-axis-only) Gate 5 layer. */
data class MetricVector3(val xMetresPerSecond: Double, val yMetresPerSecond: Double, val zMetresPerSecond: Double) {
    fun minus(other: MetricVector3) = MetricVector3(xMetresPerSecond - other.xMetresPerSecond, yMetresPerSecond - other.yMetresPerSecond, zMetresPerSecond - other.zMetresPerSecond)
    fun dot(other: MetricVector3) = xMetresPerSecond * other.xMetresPerSecond + yMetresPerSecond * other.yMetresPerSecond + zMetresPerSecond * other.zMetresPerSecond
    fun norm() = kotlin.math.sqrt(dot(this))
    fun isFinite() = xMetresPerSecond.isFinite() && yMetresPerSecond.isFinite() && zMetresPerSecond.isFinite()
}
data class VectorBodyVelocityChange(val bodyId: String, val before: MetricVector3?, val after: MetricVector3?)
data class AngularVelocityVector(val xRadiansPerSecond: Double, val yRadiansPerSecond: Double, val zRadiansPerSecond: Double) {
    fun minus(other: AngularVelocityVector) = AngularVelocityVector(xRadiansPerSecond - other.xRadiansPerSecond, yRadiansPerSecond - other.yRadiansPerSecond, zRadiansPerSecond - other.zRadiansPerSecond)
    fun isFinite() = xRadiansPerSecond.isFinite() && yRadiansPerSecond.isFinite() && zRadiansPerSecond.isFinite()
}
data class BodyAngularVelocityChange(val bodyId: String, val before: AngularVelocityVector?, val after: AngularVelocityVector?)
data class VectorMechanicsObservation(
    val changes: List<VectorBodyVelocityChange>,
    val angularChanges: List<BodyAngularVelocityChange> = emptyList(),
    val timeIntervalSeconds: Double?,
    val metricScaleEstablished: Boolean,
    val externalImpulsePossible: Boolean,
    val simultaneousParticipants: Boolean = false,
    /** Direction from the first body to the second body at the resolved candidate contact. */
    val resolvedContactNormal: MetricVector3? = null,
    val contactCandidateResolved: Boolean = false,
    /** True only when the chosen contact regime and rotational coupling are independently supported. */
    val contactRegimeAndRotationResolved: Boolean = false,
    /** Signed `(v_contact,second - v_contact,first) dot normal` immediately before contact. */
    val relativeNormalContactSpeedBeforeMetresPerSecond: Double? = null,
    /** Signed `(v_contact,second - v_contact,first) dot normal` immediately after contact. */
    val relativeNormalContactSpeedAfterMetresPerSecond: Double? = null,
)
data class VectorMechanicsResult(
    val selectedModels: List<MechanicsModel>,
    val massRatioFirstOverSecond: Double?,
    val linearImpulsePerMassMetresPerSecond: Map<String, MetricVector3>,
    val angularImpulsePerInertiaRadiansPerSecond: Map<String, AngularVelocityVector>,
    val normalApproachSpeedMetresPerSecond: Double?,
    val normalSeparationSpeedMetresPerSecond: Double?,
    val normalRestitution: Double?,
    val absoluteMassIdentifiability: MechanicsIdentifiability,
    val restitutionIdentifiability: MechanicsIdentifiability,
    val rotationalIdentifiability: MechanicsIdentifiability,
    val diagnostics: List<String>,
    val massRatioNumeratorBodyId: String? = null,
    val massRatioDenominatorBodyId: String? = null,
)

/**
 * Vector/rotational observation constraints.  This method consumes only explicitly metric
 * synthetic/reference observations at present; it does not transform Gate 3 image coordinates.
 */
fun GeneralImpulseInference.inferVector(observation: VectorMechanicsObservation): VectorMechanicsResult {
    if (!observation.metricScaleEstablished || observation.timeIntervalSeconds == null || !observation.timeIntervalSeconds.isFinite() || observation.timeIntervalSeconds <= 0.0) {
        return vectorRefusal("METRIC_SCALE_OR_TIME_INTERVAL_MISSING")
    }
    if (observation.changes.map { it.bodyId }.distinct().size != observation.changes.size) return vectorRefusal("DUPLICATE_BODY_IDENTITY_IN_VECTOR_OBSERVATION")
    if (observation.angularChanges.any { it.bodyId.isBlank() } ||
        observation.angularChanges.map { it.bodyId }.distinct().size != observation.angularChanges.size) {
        return vectorRefusal("INVALID_OR_DUPLICATE_BODY_IDENTITY_IN_ANGULAR_OBSERVATION")
    }
    val changes = observation.changes.mapNotNull { row ->
        val before = row.before
        val after = row.after
        if (before == null || after == null || !before.isFinite() || !after.isFinite()) null else row.bodyId to after.minus(before)
    }
    if (changes.isEmpty()) return vectorRefusal("NO_PRE_POST_METRIC_VECTOR_VELOCITY")
    if (changes.size != observation.changes.size) return vectorRefusal("MISSING_OR_NONFINITE_VECTOR_PARTICIPANT_STATE")
    val angular = observation.angularChanges.mapNotNull { row ->
        val before = row.before
        val after = row.after
        if (before == null || after == null || !before.isFinite() || !after.isFinite()) null else row.bodyId to after.minus(before)
    }.toMap()
    val rotational = when {
        observation.angularChanges.isEmpty() -> MechanicsIdentifiability.NOT_IDENTIFIABLE
        angular.size != observation.angularChanges.size -> MechanicsIdentifiability.NOT_IDENTIFIABLE
        else -> MechanicsIdentifiability.IDENTIFIABLE
    }
    val impulsePerMass = changes.toMap()
    val diagnostics = mutableListOf("VECTOR_VELOCITY_CHANGE_EQUALS_NET_LINEAR_IMPULSE_PER_MASS")
    if (angular.isNotEmpty()) diagnostics += "ANGULAR_VELOCITY_CHANGE_EQUALS_NET_ANGULAR_IMPULSE_PER_INERTIA"
    if (observation.simultaneousParticipants || changes.size >= 3) {
        diagnostics += "JOINT_MULTICONTACT_NO_PAIRWISE_DECOMPOSITION"
        return VectorMechanicsResult(listOf(MechanicsModel.JOINT_MULTICONTACT, MechanicsModel.EXTERNAL_IMPULSE), null, impulsePerMass, angular, null, null, null,
            MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotational, diagnostics)
    }
    if (changes.size == 1) {
        diagnostics += "BODY_ENVIRONMENT_OR_EXTERNAL_CAUSE_UNRESOLVED"
        return VectorMechanicsResult(listOf(MechanicsModel.BODY_ENVIRONMENT, MechanicsModel.EXTERNAL_IMPULSE), null, impulsePerMass, angular, null, null, null,
            MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotational, diagnostics)
    }
    val (firstId, firstDelta) = changes[0]
    val (secondId, secondDelta) = changes[1]
    if (observation.externalImpulsePossible) {
        diagnostics += "EXTERNAL_IMPULSE_COMPETES_WITH_ISOLATED_PAIR"
        return VectorMechanicsResult(listOf(MechanicsModel.EXTERNAL_IMPULSE, MechanicsModel.ISOLATED_PAIR_IMPULSE), null, impulsePerMass, angular, null, null, null,
            MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotational, diagnostics)
    }
    val firstNormSquared = firstDelta.dot(firstDelta)
    val ratio = if (firstNormSquared <= 1e-18) null else -secondDelta.dot(firstDelta) / firstNormSquared
    val residual = ratio?.let { secondDelta.plusScaled(firstDelta, it).norm() }
    val antiParallel = ratio != null && ratio > 0.0 && residual != null && residual <= 1e-9 * (firstDelta.norm() + secondDelta.norm()).coerceAtLeast(1.0)
    if (!antiParallel) {
        diagnostics += "ISOLATED_EQUAL_OPPOSITE_VECTOR_IMPULSE_NOT_SUPPORTED"
        return VectorMechanicsResult(listOf(MechanicsModel.UNRESOLVED, MechanicsModel.EXTERNAL_IMPULSE), null, impulsePerMass, angular, null, null, null,
            MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotational, diagnostics)
    }
    diagnostics += "ISOLATED_PAIR_VECTOR_MASS_RATIO_IDENTIFIABLE"
    diagnostics += "COMMON_MASS_SCALE_GAUGE_REMAINS"
    val sensitivityRows = listOf(
        listOf(ratio * firstDelta.xMetresPerSecond, secondDelta.xMetresPerSecond),
        listOf(ratio * firstDelta.yMetresPerSecond, secondDelta.yMetresPerSecond),
        listOf(ratio * firstDelta.zMetresPerSecond, secondDelta.zMetresPerSecond),
    )
    if (!auditPairMassScale(sensitivityRows, firstId, secondId, diagnostics)) {
        diagnostics += "LINEARIZED_IDENTIFIABILITY_AUDIT_FAILED"
        return VectorMechanicsResult(listOf(MechanicsModel.UNRESOLVED), null, impulsePerMass, angular, null, null, null,
            MechanicsIdentifiability.NOT_IDENTIFIABLE, MechanicsIdentifiability.NOT_IDENTIFIABLE, rotational, diagnostics)
    }
    val restitution = vectorRestitution(observation, diagnostics)
    return VectorMechanicsResult(listOf(MechanicsModel.ISOLATED_PAIR_IMPULSE), ratio, impulsePerMass, angular,
        restitution.approach, restitution.separation, restitution.value, MechanicsIdentifiability.NOT_IDENTIFIABLE,
        restitution.identifiability, rotational, diagnostics, firstId, secondId)
}

private data class RestitutionObservation(val approach: Double?, val separation: Double?, val value: Double?, val identifiability: MechanicsIdentifiability)

private fun vectorRestitution(observation: VectorMechanicsObservation, diagnostics: MutableList<String>): RestitutionObservation {
    val normal = observation.resolvedContactNormal
    if (!observation.contactCandidateResolved || normal == null || !normal.isFinite() || kotlin.math.abs(normal.norm() - 1.0) > 1e-6) {
        diagnostics += "RESTITUTION_NOT_IDENTIFIABLE_NO_RESOLVED_UNIT_CONTACT_NORMAL"
        return RestitutionObservation(null, null, null, MechanicsIdentifiability.NOT_IDENTIFIABLE)
    }
    if (!observation.contactRegimeAndRotationResolved) {
        diagnostics += "RESTITUTION_NOT_IDENTIFIABLE_CONTACT_REGIME_OR_ROTATION_UNRESOLVED"
        return RestitutionObservation(null, null, null, MechanicsIdentifiability.NOT_IDENTIFIABLE)
    }
    val relativeBefore = observation.relativeNormalContactSpeedBeforeMetresPerSecond
    val relativeAfter = observation.relativeNormalContactSpeedAfterMetresPerSecond
    if (relativeBefore == null || relativeAfter == null || !relativeBefore.isFinite() || !relativeAfter.isFinite()) {
        diagnostics += "RESTITUTION_NOT_IDENTIFIABLE_CONTACT_POINT_NORMAL_VELOCITY_UNRESOLVED"
        return RestitutionObservation(null, null, null, MechanicsIdentifiability.NOT_IDENTIFIABLE)
    }
    val approach = -relativeBefore
    val separation = relativeAfter
    if (approach <= 1e-9 || separation < 0.0) {
        diagnostics += "RESTITUTION_NOT_IDENTIFIABLE_NEAR_ZERO_OR_NONSEPARATING_NORMAL_SPEED"
        return RestitutionObservation(approach, separation, null, MechanicsIdentifiability.NOT_IDENTIFIABLE)
    }
    diagnostics += "NORMAL_RESTITUTION_MODEL_CONDITIONALLY_IDENTIFIABLE"
    return RestitutionObservation(approach, separation, separation / approach, MechanicsIdentifiability.MODEL_DEPENDENT)
}

private fun MetricVector3.plusScaled(other: MetricVector3, scale: Double) = MetricVector3(
    xMetresPerSecond + other.xMetresPerSecond * scale,
    yMetresPerSecond + other.yMetresPerSecond * scale,
    zMetresPerSecond + other.zMetresPerSecond * scale,
)

/** Structural audit in log-mass coordinates; observation scaling cannot remove the common gauge. */
private fun auditPairMassScale(
    sensitivityRows: List<List<Double>>,
    firstBodyId: String,
    secondBodyId: String,
    diagnostics: MutableList<String>,
): Boolean {
    val usableRows = sensitivityRows.filter { row -> row.any { it != 0.0 } }
    if (usableRows.isEmpty()) return false
    val result = LinearizedIdentifiabilityAnalyzer().analyze(
        parameters = listOf(LinearizedParameter("log_mass:$firstBodyId", 1.0), LinearizedParameter("log_mass:$secondBodyId", 1.0)),
        observations = usableRows.mapIndexed { index, row -> SensitivityObservation("momentum_component_$index", 1.0, row) },
        targets = listOf(
            LinearizedTarget("absolute_log_mass:$firstBodyId", listOf(1.0, 0.0), 1.0),
            LinearizedTarget("log_mass_ratio:$firstBodyId/$secondBodyId", listOf(1.0, -1.0), 1.0),
        ),
        declaredGauges = listOf(DeclaredGaugeDirection("common_pair_mass_scale", listOf(1.0, 1.0))),
    )
    val valid = result.analysisStatus == IdentifiabilityAnalysisStatus.VALID &&
        result.rank == 1 && result.nullity == 1 && result.undeclaredNullity == 0 &&
        result.declaredGaugeDiagnostics.singleOrNull()?.supportedBySensitivityModel == true &&
        result.targets[0].status == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE &&
        result.targets[1].status != ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE
    if (valid) diagnostics += "LINEARIZED_COMMON_MASS_SCALE_NULL_SPACE_VERIFIED"
    return valid
}

private fun vectorRefusal(reason: String) = VectorMechanicsResult(
    listOf(MechanicsModel.UNRESOLVED), null, emptyMap(), emptyMap(), null, null, null,
    MechanicsIdentifiability.INSUFFICIENT_DATA, MechanicsIdentifiability.INSUFFICIENT_DATA,
    MechanicsIdentifiability.INSUFFICIENT_DATA, listOf(reason),
)
