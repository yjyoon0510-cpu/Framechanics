package org.framechanics.app.lategate

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import org.framechanics.app.identifiability.DeclaredGaugeDirection
import org.framechanics.app.identifiability.LinearizedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.LinearizedParameter
import org.framechanics.app.identifiability.LinearizedTarget
import org.framechanics.app.identifiability.SensitivityObservation
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.framechanics.app.uncertainty.ContinuousPropagationResult
import org.framechanics.app.uncertainty.CorrelatedUncertaintyBlock
import org.framechanics.app.uncertainty.LinearityAuditConfiguration
import org.framechanics.app.uncertainty.LocalLinearityAudit
import org.framechanics.app.uncertainty.LocalLinearityAuditor
import org.framechanics.app.uncertainty.NonlinearForwardModel
import org.framechanics.app.uncertainty.NonlinearUncertaintyPropagator
import org.framechanics.app.uncertainty.PropagationMethod
import org.framechanics.app.uncertainty.UncertainComponent
import org.framechanics.app.uncertainty.UncertaintyContractStatus
import org.framechanics.app.uncertainty.UncertaintyContractValidator
import org.framechanics.app.uncertainty.UncertaintyScope
import org.json.JSONArray
import org.json.JSONObject

internal data class Gate5LineageUncertaintyResult(
    val standardDeviation: Double?,
    val payload: JSONObject,
    val diagnostics: List<String>,
)

/**
 * Reconstructs the isolated-pair mass-ratio model from the exact admitted kinematics payload.
 * No sensitivity matrix, covariance result, or identifiability label is accepted from a caller.
 */
internal fun analyzeGate5LineageUncertainty(
    kinematics: TypedEvidenceArtifact,
    expectedRatio: Double,
    configuration: LinearityAuditConfiguration?,
): Gate5LineageUncertaintyResult {
    val payload = JSONObject(kinematics.payloadJson)
    val rows = payload.getJSONArray("changes")
    if (rows.length() != 2) return refusal("MASS_RATIO_UNCERTAINTY_REQUIRES_EXACTLY_TWO_BODIES")
    val componentIds = mutableListOf<String>()
    val values = mutableListOf<Double>()
    val sigmas = mutableListOf<Double?>()
    val componentDependencies = mutableListOf<String?>()
    val bodyIds = mutableListOf<String>()
    for (index in 0 until rows.length()) {
        val row = rows.getJSONObject(index)
        val bodyId = row.getString("body_id")
        bodyIds += bodyId
        componentIds += "$bodyId:before_m_per_s"
        componentIds += "$bodyId:after_m_per_s"
        values += row.getDouble("before_m_per_s")
        values += row.getDouble("after_m_per_s")
        sigmas += row.optFiniteNonnegative("before_sigma_m_per_s")
        sigmas += row.optFiniteNonnegative("after_sigma_m_per_s")
        componentDependencies += row.optNonblank("before_dependency_group_id") ?: row.optNonblank("dependency_group_id")
        componentDependencies += row.optNonblank("after_dependency_group_id") ?: row.optNonblank("dependency_group_id")
    }
    if (componentDependencies.filterNotNull().any { it !in kinematics.dependencyGroupIds }) {
        return refusal("COMPONENT_DEPENDENCY_NOT_BOUND_TO_EVIDENCE_LINEAGE")
    }
    val covariance = when {
        payload.has("joint_covariance") -> parseJointCovariance(payload.getJSONObject("joint_covariance"), componentIds)
            ?: return refusal("INVALID_OR_MISORDERED_JOINT_KINEMATICS_COVARIANCE")
        sigmas.any { it == null } -> return refusal("KINEMATICS_UNCERTAINTY_NOT_QUANTIFIED")
        componentDependencies.any { it == null } -> return refusal("KINEMATICS_COMPONENT_DEPENDENCY_MISSING")
        componentDependencies.filterNotNull().distinct().size != componentDependencies.size -> return refusal("CORRELATED_KINEMATICS_REQUIRES_JOINT_COVARIANCE")
        else -> List(values.size) { row -> List(values.size) { column -> if (row == column) requireNotNull(sigmas[row]) * requireNotNull(sigmas[row]) else 0.0 } }
    }
    val scope = UncertaintyScope(kinematics.sessionId, bodyIds, kinematics.eventIds, kinematics.coordinateFrameId, kinematics.sourceClockDomainId)
    val block = CorrelatedUncertaintyBlock(
        blockId = "${kinematics.evidenceId}:joint_velocity_state",
        components = values.mapIndexed { index, value -> UncertainComponent(componentIds[index], value, "metre_per_second", 1.0, scope) },
        covariance = covariance,
        dependencyGroupIds = kinematics.dependencyGroupIds,
        provenanceNodeIds = listOf(kinematics.evidenceId),
    )
    val contract = UncertaintyContractValidator.validate(block)
    if (contract.status != UncertaintyContractStatus.VALID) return refusal(contract.diagnostics)

    val model = IsolatedPairMassRatioModel(values.toDoubleArray())
    val modelAtMean = model.evaluate(values.toDoubleArray()).single()
    val ratioTolerance = max(abs(expectedRatio), 1.0) * 16.0 * Math.ulp(1.0)
    if (abs(modelAtMean - expectedRatio) > ratioTolerance) return refusal("MECHANICS_AND_UNCERTAINTY_MODEL_RESULT_MISMATCH")
    val audit = LocalLinearityAuditor.audit(block, model, configuration)
    val propagation = NonlinearUncertaintyPropagator.automatic(block, model, audit)
    val identifiability = modelSpecificIdentifiability(bodyIds, values.toDoubleArray(), covariance, expectedRatio)
    val resultPayload = JSONObject()
        .put("model_id", model.modelId)
        .put("model_version", model.modelVersion)
        .put("input_component_ids", componentIds)
        .put("input_unit", "metre_per_second")
        .put("coordinate_frame_id", kinematics.coordinateFrameId ?: JSONObject.NULL)
        .put("clock_domain_id", kinematics.sourceClockDomainId ?: JSONObject.NULL)
        .put("body_ids", bodyIds)
        .put("event_ids", kinematics.eventIds)
        .put("dependency_group_ids", kinematics.dependencyGroupIds)
        .put("provenance_node_ids", listOf(kinematics.evidenceId))
        .put("covariance", JSONArray(covariance.map(::JSONArray)))
        .put("linearity_audit", audit.json())
        .put("propagation", propagation.json())
        .put("model_specific_identifiability", identifiability)
        .put("discrete_topology_treatment", "CONDITIONAL_ON_SINGLE_ADMITTED_IDENTITY_TOPOLOGY; ALTERNATIVES_MUST_REMAIN_SEPARATE")
    val sigma = propagation.covariance?.singleOrNull()?.singleOrNull()?.takeIf { it >= 0.0 }?.let(::sqrt)
    return Gate5LineageUncertaintyResult(sigma, resultPayload, audit.diagnostics + propagation.diagnostics)
}

private class IsolatedPairMassRatioModel(mean: DoubleArray) : NonlinearForwardModel {
    private val denominatorSign = kotlin.math.sign(mean[1] - mean[0])
    override val modelId = "org.framechanics.gate5.isolated_pair_mass_ratio_from_metric_kinematics"
    override val modelVersion = "1.0.0"
    override val outputIds = listOf("mass_ratio_first_over_second")
    override val outputUnits = listOf("dimensionless_ratio")
    override val outputScales = listOf(abs(evaluate(mean).single()).coerceAtLeast(Math.ulp(1.0)))
    override fun evaluate(input: DoubleArray): DoubleArray {
        val firstChange = input[1] - input[0]
        val secondChange = input[3] - input[2]
        return doubleArrayOf(-secondChange / firstChange)
    }
    override fun analyticJacobian(input: DoubleArray): Array<DoubleArray> {
        val firstChange = input[1] - input[0]
        val secondChange = input[3] - input[2]
        val denominatorSquared = firstChange * firstChange
        return arrayOf(doubleArrayOf(-secondChange / denominatorSquared, secondChange / denominatorSquared, 1.0 / firstChange, -1.0 / firstChange))
    }
    override fun domainStatus(input: DoubleArray): String? {
        if (input.size != 4 || input.any { !it.isFinite() }) return "FOUR_FINITE_VELOCITIES_REQUIRED"
        val firstChange = input[1] - input[0]
        val secondChange = input[3] - input[2]
        if (firstChange == 0.0 || kotlin.math.sign(firstChange) != denominatorSign) return "MASS_RATIO_DENOMINATOR_BOUNDARY_OR_REGIME_CHANGE"
        if (firstChange * secondChange >= 0.0) return "ISOLATED_EQUAL_OPPOSITE_IMPULSE_REGIME_NOT_SUPPORTED"
        return null
    }
}

private fun modelSpecificIdentifiability(bodyIds: List<String>, values: DoubleArray, covariance: List<List<Double>>, ratio: Double): JSONObject {
    val firstChange = values[1] - values[0]
    val secondChange = values[3] - values[2]
    val observationGradient = doubleArrayOf(-ratio, ratio, -1.0, 1.0)
    val variance = observationGradient.indices.sumOf { row -> observationGradient.indices.sumOf { column -> observationGradient[row] * covariance[row][column] * observationGradient[column] } }
    val numericalScale = max(abs(ratio * firstChange), abs(secondChange)).coerceAtLeast(1.0)
    val standardDeviation = sqrt(variance.coerceAtLeast(0.0)).coerceAtLeast(Math.ulp(numericalScale))
    val result = LinearizedIdentifiabilityAnalyzer().analyze(
        parameters = listOf(LinearizedParameter("log_mass:${bodyIds[0]}", 1.0), LinearizedParameter("log_mass:${bodyIds[1]}", 1.0)),
        observations = listOf(SensitivityObservation("isolated_pair_momentum_residual", standardDeviation, listOf(ratio * firstChange, secondChange))),
        targets = listOf(
            LinearizedTarget("absolute_log_mass:${bodyIds[0]}", listOf(1.0, 0.0), 1.0),
            LinearizedTarget("log_mass_ratio:${bodyIds[0]}/${bodyIds[1]}", listOf(1.0, -1.0), 1.0),
        ),
        declaredGauges = listOf(DeclaredGaugeDirection("common_pair_mass_scale", listOf(1.0, 1.0))),
    )
    return JSONObject()
        .put("method_id", result.methodId)
        .put("method_version", result.methodVersion)
        .put("parameter_ids", listOf("log_mass:${bodyIds[0]}", "log_mass:${bodyIds[1]}"))
        .put("observation_ids", listOf("isolated_pair_momentum_residual"))
        .put("jacobian_derivation", "d(m1*delta_v1+m2*delta_v2)/d(log_m1,log_m2)=(m1*delta_v1,m2*delta_v2); representative_scale_m2=1")
        .put("rank", result.rank)
        .put("nullity", result.nullity)
        .put("undeclared_nullity", result.undeclaredNullity)
        .put("declared_gauges", JSONArray(result.declaredGaugeDiagnostics.map { JSONObject().put("gauge_id", it.gaugeId).put("supported", it.supportedBySensitivityModel).put("normalized_prediction_residual", it.normalizedPredictionResidual) }))
        .put("targets", JSONArray(result.targets.map { JSONObject().put("target_id", it.targetId).put("status", it.status.name).put("normalized_null_projection", it.normalizedNullProjection).put("diagnostics", it.diagnostics) }))
        .put("diagnostics", result.diagnostics)
}

private fun parseJointCovariance(value: JSONObject, expectedComponentIds: List<String>): List<List<Double>>? {
    val ids = value.optJSONArray("component_ids") ?: return null
    val actualIds = (0 until ids.length()).map(ids::getString)
    if (actualIds != expectedComponentIds || value.optString("covariance_unit") != "metre_per_second_squared") return null
    val matrix = value.optJSONArray("matrix") ?: return null
    if (matrix.length() != expectedComponentIds.size) return null
    return (0 until matrix.length()).map { row ->
        val values = matrix.optJSONArray(row) ?: return null
        if (values.length() != expectedComponentIds.size) return null
        (0 until values.length()).map { column -> values.optDouble(column, Double.NaN) }
    }
}

private fun refusal(reason: String) = refusal(listOf(reason))
private fun refusal(reasons: List<String>) = Gate5LineageUncertaintyResult(null, JSONObject().put("status", "REFUSED").put("diagnostics", reasons), reasons)
private fun JSONObject.optFiniteNonnegative(name: String): Double? = if (!has(name) || isNull(name)) null else optDouble(name).takeIf { it.isFinite() && it >= 0.0 }
private fun JSONObject.optNonblank(name: String): String? = if (!has(name) || isNull(name)) null else optString(name).takeIf(String::isNotBlank)
private fun LocalLinearityAudit.json() = JSONObject().put("status", status.name).put("maximum_normalized_remainder", maximumNormalizedRemainder ?: JSONObject.NULL).put("maximum_normalized_slope_asymmetry", maximumNormalizedSlopeAsymmetry ?: JSONObject.NULL).put("half_to_full_remainder_ratios", halfToFullRemainderRatios).put("diagnostics", diagnostics)
private fun ContinuousPropagationResult.json() = JSONObject().put("method", method.name).put("output_ids", outputIds).put("output_units", outputUnits).put("mean", mean ?: JSONObject.NULL).put("covariance", covariance?.let { JSONArray(it.map(::JSONArray)) } ?: JSONObject.NULL).put("quantiles", JSONObject(quantiles.mapKeys { it.key.toString() })).put("sample_count", sampleCount ?: JSONObject.NULL).put("seed", seed ?: JSONObject.NULL).put("diagnostics", diagnostics)
