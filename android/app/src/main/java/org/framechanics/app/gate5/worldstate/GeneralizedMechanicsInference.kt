package org.framechanics.app.gate5.worldstate

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import org.framechanics.app.identifiability.DeclaredGaugeDirection
import org.framechanics.app.identifiability.LinearizedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.LinearizedParameter
import org.framechanics.app.identifiability.LinearizedTarget
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.identifiability.SensitivityObservation
import org.framechanics.app.uncertainty.CorrelatedUncertaintyBlock
import org.framechanics.app.uncertainty.DiscreteHypothesisCoordinator
import org.framechanics.app.uncertainty.DiscreteWeightSemantics
import org.framechanics.app.uncertainty.LinearityAuditConfiguration
import org.framechanics.app.uncertainty.LocalLinearityAuditor
import org.framechanics.app.uncertainty.NonlinearForwardModel
import org.framechanics.app.uncertainty.NonlinearUncertaintyPropagator
import org.framechanics.app.uncertainty.PropagationMethod
import org.framechanics.app.uncertainty.ScientificHypothesisAlternative
import org.framechanics.app.uncertainty.ScientificHypothesisSet
import org.framechanics.app.uncertainty.UncertainComponent
import org.framechanics.app.uncertainty.UncertaintyScope

/** Conditional mechanics only. It never selects or rewrites a Gate 4 event/world hypothesis. */
object GeneralizedMechanicsInference {
    fun infer(input: GeneralizedMechanicsInput, configuration: GeneralizedMechanicsConfiguration): GeneralizedMechanicsProduct {
        val started = System.nanoTime()
        val invalid = validate(input, configuration)
        if (invalid.isNotEmpty()) return empty(input, GeneralizedMechanicsStatus.INVALID_INPUT, invalid, started)
        val evidenceByEvent = input.mechanicsEvidence.groupBy(GeneralizedMechanicsEvidence::eventHypothesisId)
        val generated = input.mechanicsAdmissibility.map { record ->
            val baseline = refusalHypothesis(record, "GATE4_EVENT_OR_NO_EVENT_AND_MECHANICS_ADMISSIBILITY_UNRESOLVED")
            val admittedEvidence = evidenceByEvent[record.eventHypothesisId].orEmpty()
            // Gate 4's scope records are themselves evidence that an isolated, metric mechanics
            // estimate is not authorized. Preserve their distinct alternatives even when no
            // separately admitted SI state/geometry artifact exists; none carries a quantity.
            val conditional = if (admittedEvidence.isEmpty()) scopeRefusalHypotheses(record)
            else admittedEvidence.flatMap { evidence -> inferConditional(record, evidence, configuration) }
            val ranked = (listOf(baseline) + conditional).distinctBy(ConditionalMechanicsHypothesis::mechanicsHypothesisId)
                .sortedWith(compareByDescending<ConditionalMechanicsHypothesis> { it.relativeScore }.thenBy { it.mechanicsHypothesisId })
            val retained = ranked.take(configuration.maximumHypothesesPerEvent)
            val coordination = DiscreteHypothesisCoordinator.coordinate(ScientificHypothesisSet(
                "mechanics_models:${record.eventHypothesisId}", retained.map { hypothesis -> ScientificHypothesisAlternative(
                    hypothesis.mechanicsHypothesisId, hypothesis.model.name, record.identityTopologyId, hypothesis.relativeScore, null,
                    hypothesis.dependencyGroupIds, listOf(input.sourceGeneralizedGate4NodeId), hypothesis.assumptions, true,
                ) }, DiscreteWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ranked.size == retained.size, null,
            ))
            EventConditionalMechanicsMixture(
                record.eventHypothesisId, record.worldHypothesisId, record.cameraHypothesisId, record.identityTopologyId, retained,
                if (retained.size == 1) ScientificIdentifiabilityStatus.INSUFFICIENT_DATA else ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
                buildList {
                    add("NO_MECHANICS_MODEL_REMAINS_FIRST_CLASS")
                    add("CONDITIONAL_BRANCHES_DO_NOT_SELECT_GATE4_EVENT_OR_TOPOLOGY")
                    addAll(coordination.diagnostics)
                    if (ranked.size > retained.size) add("PER_EVENT_HYPOTHESES_PRUNED_DETERMINISTICALLY")
                },
            )
        }
        val globallyRanked = generated.flatMap { mixture -> mixture.hypotheses.filter { it.model != ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL } }
            .sortedWith(compareByDescending<ConditionalMechanicsHypothesis> { it.relativeScore }.thenBy { it.mechanicsHypothesisId })
        val globallyRetainedIds = globallyRanked.take(configuration.maximumTotalHypotheses).map { it.mechanicsHypothesisId }.toSet()
        val mixtures = generated.map { mixture -> mixture.copy(hypotheses = mixture.hypotheses.filter {
            it.model == ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL || it.mechanicsHypothesisId in globallyRetainedIds
        }) }
        val retainedCount = mixtures.sumOf { it.hypotheses.size }
        val generatedCount = generated.sumOf { it.hypotheses.size }
        val conditionalHypotheses = mixtures.flatMap { it.hypotheses }.filter { it.model != ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL }
        val status = when {
            conditionalHypotheses.isEmpty() -> GeneralizedMechanicsStatus.NO_ADMISSIBLE_MECHANICS_MODEL
            // An inadequacy branch diagnoses a particular reduction. It must not relabel the
            // whole mixture while a separate retained alternative remains scientifically live.
            conditionalHypotheses.all { it.modelAdequacy == MechanicsModelAdequacy.INADEQUATE } -> GeneralizedMechanicsStatus.MODEL_INADEQUATE
            else -> GeneralizedMechanicsStatus.CONDITIONAL_MIXTURE
        }
        return GeneralizedMechanicsProduct(
            input.sourceGeneralizedGate4NodeId, input.sourceGeneralizedGate4Sha256, status, mixtures,
            GeneralizedMechanicsPerformance(input.mechanicsAdmissibility.size, input.mechanicsEvidence.size, generatedCount, retainedCount,
                generatedCount - retainedCount, estimateBytes(input, retainedCount), System.nanoTime() - started),
            listOf(
                "MECHANICS_CONDITIONAL_ON_EXACT_GATE4_WORLD_EVENT_CAMERA_TOPOLOGY",
                "NO_BACKWARD_PHYSICS_SELECTION",
                "CONSERVATION_USED_ONLY_INSIDE_ISOLATION_SCOPED_HYPOTHESES",
                "RELATIVE_SCORES_NOT_PROBABILITIES",
                "NO_ACOUSTIC_OR_MATERIAL_INFERENCE",
            ), input.mechanicsEvidence.flatMap { it.dependencyGroupIds }.distinct(),
            listOf(input.sourceGeneralizedGate4NodeId) + input.mechanicsEvidence.map { it.evidenceId },
        )
    }

    private fun inferConditional(
        record: org.framechanics.app.gate4.worldstate.MechanicsAdmissibilityRecord,
        evidence: GeneralizedMechanicsEvidence,
        config: GeneralizedMechanicsConfiguration,
    ): List<ConditionalMechanicsHypothesis> {
        val baseQuantities = stateChangeQuantities(evidence)
        val baseGauges = mutableListOf<MechanicsGauge>()
        evidence.bodies.filter { it.inertiaDiagonal == null && it.angularVelocityBefore != null && it.angularVelocityAfter != null }.forEach { body ->
            baseGauges += MechanicsGauge("inertia_angular_impulse_scale:${body.bodyId}", listOf("inertia:${body.bodyId}", "angular_impulse:${body.bodyId}"),
                listOf(1.0, 1.0), ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, listOf("I_AND_ANGULAR_IMPULSE_SHARE_COMMON_SCALE"))
        }
        if (evidence.modelScope.metricScaleStatus != "ESTABLISHED") {
            return listOf(hypothesis(record, evidence, ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL, emptyList(), baseGauges,
                ScientificIdentifiabilityStatus.INSUFFICIENT_DATA, MechanicsModelAdequacy.NOT_EVALUATED,
                listOf("METRIC_STATE_AND_MECHANICS_REFUSED_WITHOUT_ESTABLISHED_SCALE")))
        }
        if (evidence.modelScope.participantCompleteness != MechanicsCompleteness.COMPLETE_CONDITIONALLY) {
            return listOf(hypothesis(record, evidence, ConditionalMechanicsModel.PARTICIPANTS_INCOMPLETE, baseQuantities, baseGauges,
                ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, MechanicsModelAdequacy.NOT_EVALUATED, listOf("PARTICIPANT_COMPLETENESS_REQUIRED_FOR_CONTACT_BALANCE")))
        }
        if (evidence.modelScope.deformationStatus !in setOf("EXCLUDED_BY_EVIDENCE", "NOT_OBSERVED")) {
            return listOf(
                hypothesis(record, evidence, ConditionalMechanicsModel.DEFORMATION_SIGNIFICANT, baseQuantities, baseGauges,
                    ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, MechanicsModelAdequacy.NOT_EVALUATED,
                    listOf("RIGID_IMPULSE_REFUSED_DEFORMATION_OR_COMPLIANCE_REMAINS")),
                hypothesis(record, evidence, ConditionalMechanicsModel.MODEL_INADEQUATE, emptyList(), baseGauges,
                    ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, MechanicsModelAdequacy.INADEQUATE,
                    listOf("RIGID_IMPULSIVE_MODEL_INADEQUATE_FOR_DEFORMATION_OR_COMPLIANCE")),
            )
        }
        if (evidence.modelScope.durationRegime != MechanicsDurationRegime.BRIEF_IMPULSIVE) {
            val model = if (evidence.modelScope.durationRegime == MechanicsDurationRegime.SUSTAINED_CONSTRAINT) ConditionalMechanicsModel.SUPPORT_CONSTRAINED
            else ConditionalMechanicsModel.PROLONGED_CONTACT
            return listOf(
                hypothesis(record, evidence, model, baseQuantities, baseGauges, ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
                    MechanicsModelAdequacy.NOT_EVALUATED, listOf("IMPULSIVE_REDUCTION_REFUSED_FOR_NONBRIEF_INTERVAL", "CONTINUOUS_FORCE_NOT_UNIQUELY_INFERRED")),
                hypothesis(record, evidence, ConditionalMechanicsModel.MODEL_INADEQUATE, emptyList(), baseGauges,
                    ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, MechanicsModelAdequacy.INADEQUATE,
                    listOf("RIGID_IMPULSIVE_MODEL_INADEQUATE_FOR_NONBRIEF_INTERVAL")),
            )
        }
        if (evidence.bodies.any { it.linearVelocityBefore == null || it.linearVelocityAfter == null }) {
            return listOf(hypothesis(record, evidence, ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL, baseQuantities, baseGauges,
                ScientificIdentifiabilityStatus.INSUFFICIENT_DATA, MechanicsModelAdequacy.NOT_EVALUATED, listOf("PRE_POST_LINEAR_STATE_MISSING")))
        }
        val externalRemains = evidence.modelScope.isolationStatus != MechanicsIsolationStatus.ESTABLISHED_CONDITIONALLY ||
            evidence.modelScope.externalImpulseStatus != "EXCLUDED_BY_EVIDENCE" || evidence.modelScope.unresolvedAdditionalContacts ||
            evidence.modelScope.supportInteractionStatus != "EXCLUDED_BY_EVIDENCE"
        val models = mutableListOf<ConditionalMechanicsHypothesis>()
        if (externalRemains) models += hypothesis(record, evidence, ConditionalMechanicsModel.IMPULSIVE_WITH_EXTERNAL_IMPULSE, baseQuantities, baseGauges,
            ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, MechanicsModelAdequacy.ADEQUATE_CONDITIONALLY,
            listOf("ISOLATED_MOMENTUM_AND_MASS_RATIO_REFUSED", "EXTERNAL_SUPPORT_OR_ADDITIONAL_CONTACT_REMAINS"))
        if (evidence.contacts.isEmpty()) models += hypothesis(record, evidence, ConditionalMechanicsModel.CONTACT_GEOMETRY_UNRESOLVED, baseQuantities, baseGauges,
            ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, MechanicsModelAdequacy.NOT_EVALUATED, listOf("NO_CONTACT_POINT_NORMAL_OR_TANGENT_ADMITTED"))
        val multi = evidence.bodies.size >= 3 || evidence.contacts.size >= 2 || evidence.modelScope.eventOrderingStatus in setOf("UNRESOLVED", "SIMULTANEOUS_OR_OVERLAPPING")
        if (multi) {
            models += hypothesis(record, evidence, ConditionalMechanicsModel.SIMULTANEOUS_MULTI_CONTACT, baseQuantities, baseGauges,
                ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, MechanicsModelAdequacy.ADEQUATE_CONDITIONALLY,
                listOf("ONLY_BODY_NET_IMPULSE_COMBINATIONS_REPORTED", "INDIVIDUAL_CONTACT_IMPULSES_AND_PAIRWISE_ORDER_NOT_IDENTIFIABLE"))
            return models
        }
        if (evidence.bodies.size == 1 || evidence.contacts.singleOrNull()?.participantBIsEnvironment == true) {
            models += hypothesis(record, evidence, ConditionalMechanicsModel.BODY_ENVIRONMENT_IMPULSE, baseQuantities + contactQuantities(evidence, config, allowRestitution = !externalRemains),
                baseGauges, ScientificIdentifiabilityStatus.MODEL_DEPENDENT, MechanicsModelAdequacy.ADEQUATE_CONDITIONALLY,
                listOf("ENVIRONMENT_STATE_CONDITIONAL", "SUPPORT_REACTION_NOT_UNIQUELY_SEPARATED"))
            return models + regimeHypotheses(record, evidence, baseQuantities, baseGauges, config, !externalRemains)
        }
        if (evidence.bodies.size != 2) return models
        if (!externalRemains) {
            val ratio = isolatedMassRatio(evidence, config)
            val quantities = baseQuantities + ratio.quantities + contactQuantities(evidence, config, allowRestitution = true)
            val gauges = baseGauges + ratio.gauges
            val adequacy = if (ratio.normalizedResidual?.let { it > config.maximumNormalizedBalanceResidual } == true) MechanicsModelAdequacy.INADEQUATE else MechanicsModelAdequacy.ADEQUATE_CONDITIONALLY
            models += hypothesis(record, evidence, if (adequacy == MechanicsModelAdequacy.INADEQUATE) ConditionalMechanicsModel.MODEL_INADEQUATE else ConditionalMechanicsModel.ISOLATED_IMPULSIVE_PAIR,
                quantities, gauges, if (ratio.quantities.isEmpty()) ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE else ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
                adequacy, ratio.diagnostics, ratio.normalizedResidual)
        }
        models += regimeHypotheses(record, evidence, baseQuantities, baseGauges, config, !externalRemains)
        return models
    }

    /**
     * Materialize only the already-admitted Gate 4 refusal scope. These are not mechanics
     * measurements and must not acquire state, impulse, contact, or metric values merely
     * because a downstream consumer needs to distinguish the reason for abstention.
     */
    private fun scopeRefusalHypotheses(record: org.framechanics.app.gate4.worldstate.MechanicsAdmissibilityRecord): List<ConditionalMechanicsHypothesis> {
        val gauges = if (record.metricScaleStatus != "ESTABLISHED") listOf(MechanicsGauge(
            "metric_scale_unestablished:${record.eventHypothesisId}", listOf("metric_scale"), listOf(1.0),
            ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, listOf("METRIC_MECHANICS_QUANTITIES_NOT_ADMITTED"),
        )) else emptyList()
        fun refusal(model: ConditionalMechanicsModel, diagnostic: String,
            adequacy: MechanicsModelAdequacy = MechanicsModelAdequacy.NOT_EVALUATED) = ConditionalMechanicsHypothesis(
            "mechanics:${record.eventHypothesisId}:scope:${model.name.lowercase()}", record.eventHypothesisId,
            record.worldHypothesisId, record.cameraHypothesisId, record.identityTopologyId, model, emptyList(), emptyList(),
            emptyList(), gauges, emptyList(), ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            adequacy, 0.9, MechanicsWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
            emptyList(), listOf("CONDITIONAL_ON_GATE4_SCOPE", "NO_METRIC_MECHANICS_QUANTITY_EMITTED"),
            listOf(diagnostic) + record.refusalReasons,
        )
        return buildList {
            if (record.participantCompleteness != org.framechanics.app.gate4.worldstate.ParticipantCompleteness.COMPLETE_UNDER_WORLD_HYPOTHESIS ||
                record.unresolvedAdditionalInteractions) add(refusal(ConditionalMechanicsModel.PARTICIPANTS_INCOMPLETE,
                "PARTICIPANTS_OR_ADDITIONAL_INTERACTIONS_UNRESOLVED"))
            if (record.eventIsolationStatus != "ESTABLISHED" || record.supportInteractionStatus == "UNRESOLVED_ALTERNATIVE")
                add(refusal(ConditionalMechanicsModel.IMPULSIVE_WITH_EXTERNAL_IMPULSE, "EXTERNAL_OR_SUPPORT_INTERACTION_REMAINS"))
            if (record.eventDurationRegime == org.framechanics.app.gate4.worldstate.EventDurationRegime.PROLONGED_CANDIDATE) {
                add(refusal(ConditionalMechanicsModel.PROLONGED_CONTACT, "IMPULSIVE_REDUCTION_NOT_ADMITTED_FOR_PROLONGED_CANDIDATE"))
                // This is not a claim that the prolonged-contact alternative is inadequate.
                // It records that the excluded rigid, instantaneous reduction is inadequate
                // for this independently retained Gate 4 scope.
                add(refusal(ConditionalMechanicsModel.MODEL_INADEQUATE,
                    "RIGID_IMPULSIVE_MODEL_INADEQUATE_FOR_PROLONGED_CANDIDATE", MechanicsModelAdequacy.INADEQUATE))
            }
            if (record.interactionGeometryStatus != "ESTABLISHED")
                add(refusal(ConditionalMechanicsModel.CONTACT_GEOMETRY_UNRESOLVED, "CONTACT_GEOMETRY_NOT_ADMITTED"))
        }.distinctBy(ConditionalMechanicsHypothesis::mechanicsHypothesisId)
    }

    private data class RatioInference(
        val quantities: List<MechanicsQuantity>, val gauges: List<MechanicsGauge>, val diagnostics: List<String>, val normalizedResidual: Double?,
    )

    private fun isolatedMassRatio(evidence: GeneralizedMechanicsEvidence, config: GeneralizedMechanicsConfiguration): RatioInference {
        val first = evidence.bodies[0]; val second = evidence.bodies[1]
        val a = requireNotNull(first.linearVelocityAfter).minus(requireNotNull(first.linearVelocityBefore))
        val b = requireNotNull(second.linearVelocityAfter).minus(requireNotNull(second.linearVelocityBefore))
        val denominator = a.dot(a)
        val numericalFloor = 64.0 * Math.ulp(max(denominator, 1.0))
        if (!denominator.isFinite() || denominator <= numericalFloor) return RatioInference(emptyList(), emptyList(), listOf("MASS_RATIO_NEAR_ZERO_FIRST_BODY_CHANGE"), null)
        val ratio = -b.dot(a) / denominator
        if (!ratio.isFinite() || ratio <= 0.0) return RatioInference(emptyList(), emptyList(), listOf("POSITIVE_ISOLATED_MASS_RATIO_NOT_SUPPORTED"), null)
        val residual = a.scale(ratio).plus(b)
        val normalized = normalizedBalanceResidual(evidence, first.bodyId, second.bodyId, ratio, residual)
        val componentIds = mechanicsStateComponents(evidence.bodies).map { it.first }
        val propagation = propagate(evidence, MassRatioForwardModel(first.bodyId, second.bodyId, ratio, componentIds), config)
        val sigma = propagation.standardDeviation
        val audit = LinearizedIdentifiabilityAnalyzer().analyze(
            listOf(LinearizedParameter("log_mass:${first.bodyId}", 1.0), LinearizedParameter("log_mass:${second.bodyId}", 1.0)),
            listOf(SensitivityObservation("isolated_vector_balance", 1.0, listOf(ratio * a.norm(), -b.norm()))),
            listOf(LinearizedTarget("absolute_mass:${first.bodyId}", listOf(1.0, 0.0), 1.0),
                LinearizedTarget("log_mass_ratio:${first.bodyId}/${second.bodyId}", listOf(1.0, -1.0), 1.0, 1.0)),
            listOf(DeclaredGaugeDirection("common_mass_impulse_scale", listOf(1.0, 1.0))),
        )
        val ratioTarget = audit.targets.single { it.targetId.startsWith("log_mass_ratio") }
        val quantity = MechanicsQuantity(
            "mass_ratio:${first.bodyId}/${second.bodyId}", listOf(first.bodyId, second.bodyId), evidence.contacts.singleOrNull()?.contactId,
            ratio, null, null, null, sigma, "dimensionless_ratio", if (ratioTarget.status == ScientificIdentifiabilityStatus.IDENTIFIABLE) ScientificIdentifiabilityStatus.MODEL_DEPENDENT else ratioTarget.status,
            propagation.method, evidence.dependencyGroupIds, listOf("ISOLATED_EQUAL_OPPOSITE_CONTACT_IMPULSE", "CONDITIONAL_GATE4_EVENT"),
            propagation.diagnostics + listOf("ABSOLUTE_MASS_NOT_CREATED_BY_NORMALIZATION"),
        )
        val gauge = MechanicsGauge("common_mass_impulse_scale", listOf("mass:${first.bodyId}", "mass:${second.bodyId}", "contact_impulse"),
            listOf(1.0, 1.0, 1.0), ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            audit.declaredGaugeDiagnostics.map { "${it.gaugeId}:${it.supportedBySensitivityModel}" } + "ABSOLUTE_MASS_REQUIRES_INDEPENDENT_ANCHOR")
        return RatioInference(listOf(quantity), listOf(gauge), buildList {
            add("ISOLATED_VECTOR_MASS_RATIO_CONDITIONAL")
            add("COMMON_MASS_SCALE_GAUGE_RETAINED")
            if (normalized == null) add("BALANCE_RESIDUAL_NOT_NORMALIZED_COVARIANCE_SINGULAR")
            else if (normalized > config.maximumNormalizedBalanceResidual) add("ISOLATED_BALANCE_MODEL_INADEQUATE")
        }, normalized)
    }

    private fun stateChangeQuantities(evidence: GeneralizedMechanicsEvidence): List<MechanicsQuantity> = evidence.bodies.flatMap { body -> buildList {
        val before = body.linearVelocityBefore; val after = body.linearVelocityAfter
        if (before != null && after != null) {
            val delta = after.minus(before)
            add(vectorQuantity("net_impulse_per_mass:${body.bodyId}", body.bodyId, delta.values(), "metre_per_second",
                ScientificIdentifiabilityStatus.MODEL_DEPENDENT, evidence, listOf("DELTA_V_EQUALS_NET_IMPULSE_PER_MASS_OVER_EVENT_INTERVAL")))
            body.massKilograms?.let { mass -> add(vectorQuantity("net_impulse:${body.bodyId}", body.bodyId, delta.scale(mass).values(), "newton_second",
                ScientificIdentifiabilityStatus.MODEL_DEPENDENT, evidence, listOf("MASS_IS_ADMITTED_EVIDENCE_NOT_INFERRED_BY_GATE5"))) }
        }
        val omegaBefore = body.angularVelocityBefore; val omegaAfter = body.angularVelocityAfter
        if (omegaBefore != null && omegaAfter != null) {
            val delta = omegaAfter.minus(omegaBefore)
            add(vectorQuantity("angular_impulse_per_inertia:${body.bodyId}", body.bodyId, delta.values(), "radian_per_second",
                ScientificIdentifiabilityStatus.MODEL_DEPENDENT, evidence, listOf("DELTA_OMEGA_IS_OBSERVED_ROTATIONAL_CHANGE_NOT_ZERO_ASSUMPTION")))
            body.inertiaDiagonal?.let { inertia -> add(vectorQuantity("net_angular_impulse:${body.bodyId}", body.bodyId,
                listOf(inertia.xx * delta.x, inertia.yy * delta.y, inertia.zz * delta.z), "newton_metre_second",
                ScientificIdentifiabilityStatus.MODEL_DEPENDENT, evidence, listOf("DIAGONAL_INERTIA_IS_ADMITTED_CONDITIONAL_EVIDENCE"))) }
        }
    } }

    private fun contactQuantities(evidence: GeneralizedMechanicsEvidence, config: GeneralizedMechanicsConfiguration, allowRestitution: Boolean): List<MechanicsQuantity> {
        val contact = evidence.contacts.singleOrNull() ?: return emptyList()
        val normal = contact.normalAtoB?.let(::V3) ?: return emptyList()
        if (contact.possibleContactLocationCount != 1) return emptyList()
        val a = evidence.bodies.singleOrNull { it.bodyId == contact.participantAId } ?: return emptyList()
        val b = evidence.bodies.singleOrNull { it.bodyId == contact.participantBId }
        val pointA = contact.pointFromComAMetres?.v3() ?: return emptyList()
        val pointB = contact.pointFromComBMetres?.v3()
        val beforeA = contactVelocity(a.linearVelocityBefore, a.angularVelocityBefore, pointA) ?: return emptyList()
        val afterA = contactVelocity(a.linearVelocityAfter, a.angularVelocityAfter, pointA) ?: return emptyList()
        val beforeB = if (contact.participantBIsEnvironment) V3.ZERO else contactVelocity(b?.linearVelocityBefore, b?.angularVelocityBefore, pointB ?: return emptyList()) ?: return emptyList()
        val afterB = if (contact.participantBIsEnvironment) V3.ZERO else contactVelocity(b?.linearVelocityAfter, b?.angularVelocityAfter, pointB ?: return emptyList()) ?: return emptyList()
        val beforeNormal = beforeB.minus(beforeA).dot(normal)
        val afterNormal = afterB.minus(afterA).dot(normal)
        val result = mutableListOf<MechanicsQuantity>()
        result += scalarQuantity("relative_contact_normal_speed_before:${contact.contactId}", listOfNotNull(a.bodyId, b?.bodyId), contact.contactId,
            beforeNormal, "metre_per_second", ScientificIdentifiabilityStatus.MODEL_DEPENDENT, evidence, listOf("CONTACT_POINT_VELOCITY_INCLUDES_OMEGA_CROSS_R"))
        result += scalarQuantity("relative_contact_normal_speed_after:${contact.contactId}", listOfNotNull(a.bodyId, b?.bodyId), contact.contactId,
            afterNormal, "metre_per_second", ScientificIdentifiabilityStatus.MODEL_DEPENDENT, evidence, listOf("CONTACT_POINT_VELOCITY_INCLUDES_OMEGA_CROSS_R"))
        if (!allowRestitution) return result
        if (contact.normalStandardDeviationRadians?.let { it > 0.0 } == true || contact.pointStandardDeviationMetres?.let { it > 0.0 } == true) {
            return result + MechanicsQuantity("normal_restitution:${contact.contactId}", listOfNotNull(a.bodyId, b?.bodyId), contact.contactId, null, null, null, null, null,
                "dimensionless_ratio", ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, null, evidence.dependencyGroupIds,
                listOf("CONTACT_GEOMETRY_UNCERTAINTY_NOT_JOINTLY_PARAMETERIZED"), listOf("RESTITUTION_REFUSED_GEOMETRY_UNCERTAINTY"))
        }
        val speedSigma = relativeNormalSpeedSigma(evidence, contact, before = true)
        if (beforeNormal >= 0.0 || speedSigma == null || abs(beforeNormal) / speedSigma < config.minimumApproachSignalToNoise) {
            return result + MechanicsQuantity("normal_restitution:${contact.contactId}", listOfNotNull(a.bodyId, b?.bodyId), contact.contactId, null, null, null, null, null,
                "dimensionless_ratio", ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, null, evidence.dependencyGroupIds,
                listOf("CLOSING_CONTACT_POINT_NORMAL_SPEED_REQUIRED"), listOf("NEAR_ZERO_OR_NONCLOSING_APPROACH_RELATIVE_TO_UNCERTAINTY"))
        }
        val restitution = -afterNormal / beforeNormal
        if (!restitution.isFinite() || restitution < 0.0) return result + MechanicsQuantity("normal_restitution:${contact.contactId}", listOfNotNull(a.bodyId, b?.bodyId), contact.contactId,
            null, null, null, null, null, "dimensionless_ratio", ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, null, evidence.dependencyGroupIds,
            emptyList(), listOf("RESTITUTION_PHYSICAL_REGIME_INVALID"))
        val componentIds = mechanicsStateComponents(evidence.bodies).map { it.first }
        val propagation = propagate(evidence, RestitutionForwardModel(contact, restitution, componentIds), config)
        result += MechanicsQuantity("normal_restitution:${contact.contactId}", listOfNotNull(a.bodyId, b?.bodyId), contact.contactId, restitution, null, null, null,
            propagation.standardDeviation, "dimensionless_ratio", ScientificIdentifiabilityStatus.MODEL_DEPENDENT, propagation.method,
            evidence.dependencyGroupIds, listOf("BRIEF_ISOLATED_RESOLVED_CONTACT_POINT_NORMAL_MODEL"),
            propagation.diagnostics + if (restitution > 1.0) listOf("SUPERUNIT_RESTITUTION_REQUIRES_STORED_OR_EXTERNAL_ENERGY_ALTERNATIVE") else emptyList())
        return result
    }

    private fun regimeHypotheses(
        record: org.framechanics.app.gate4.worldstate.MechanicsAdmissibilityRecord, evidence: GeneralizedMechanicsEvidence,
        base: List<MechanicsQuantity>, gauges: List<MechanicsGauge>, config: GeneralizedMechanicsConfiguration, isolated: Boolean,
    ): List<ConditionalMechanicsHypothesis> {
        if (!isolated) return emptyList()
        val contact = evidence.contacts.singleOrNull() ?: return emptyList()
        val normal = contact.normalAtoB?.let(::V3) ?: return emptyList()
        val body = evidence.bodies.singleOrNull { it.bodyId == contact.participantAId } ?: return emptyList()
        val delta = body.linearVelocityAfter?.minus(body.linearVelocityBefore ?: return emptyList()) ?: return emptyList()
        val normalMagnitude = abs(delta.dot(normal))
        val tangent = delta.minus(normal.scale(delta.dot(normal))).norm()
        if (normalMagnitude <= 64.0 * Math.ulp(max(delta.norm(), 1.0))) return emptyList()
        val ratio = tangent / normalMagnitude
        return contact.regimes.distinct().mapNotNull { regime -> when (regime) {
            MechanicsContactRegime.SLIDING -> hypothesis(record, evidence, ConditionalMechanicsModel.SLIDING_CONTACT, base + MechanicsQuantity(
                "effective_sliding_tangential_normal_impulse_ratio:${contact.contactId}", listOf(body.bodyId), contact.contactId, ratio, null, null, null, null,
                "dimensionless_ratio", ScientificIdentifiabilityStatus.MODEL_DEPENDENT, null, evidence.dependencyGroupIds,
                listOf("COULOMB_SLIDING_DIRECTION_AND_ISOLATION_CONDITIONAL"), listOf("NOT_A_PERSISTENT_BODY_MATERIAL_CONSTANT")), gauges,
                ScientificIdentifiabilityStatus.MODEL_DEPENDENT, MechanicsModelAdequacy.ADEQUATE_CONDITIONALLY, listOf("SLIDING_REGIME_IS_DISCRETE_ALTERNATIVE"))
            MechanicsContactRegime.STICKING -> hypothesis(record, evidence, ConditionalMechanicsModel.STICKING_CONTACT, base + MechanicsQuantity(
                "minimum_static_friction_coefficient_bound:${contact.contactId}", listOf(body.bodyId), contact.contactId, null, null, ratio, null, null,
                "dimensionless_ratio", ScientificIdentifiabilityStatus.MODEL_DEPENDENT, null, evidence.dependencyGroupIds,
                listOf("STICKING_REQUIRES_MU_AT_LEAST_TANGENTIAL_NORMAL_IMPULSE_RATIO"), listOf("BOUND_ONLY_UNIQUE_FRICTION_COEFFICIENT_NOT_IDENTIFIED")), gauges,
                ScientificIdentifiabilityStatus.MODEL_DEPENDENT, MechanicsModelAdequacy.ADEQUATE_CONDITIONALLY, listOf("STICKING_REGIME_IS_DISCRETE_ALTERNATIVE"))
            MechanicsContactRegime.ROLLING -> hypothesis(record, evidence, ConditionalMechanicsModel.ROLLING_CONSTRAINT, base, gauges,
                ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, MechanicsModelAdequacy.NOT_EVALUATED, listOf("ROLLING_CONSTRAINT_REPRESENTED_FORCE_NOT_UNIQUELY_ESTIMATED"))
            MechanicsContactRegime.FRICTIONLESS -> hypothesis(record, evidence, ConditionalMechanicsModel.ISOLATED_IMPULSIVE_PAIR, base, gauges,
                ScientificIdentifiabilityStatus.MODEL_DEPENDENT, if (ratio <= config.maximumNormalizedBalanceResidual * Math.ulp(1.0)) MechanicsModelAdequacy.ADEQUATE_CONDITIONALLY else MechanicsModelAdequacy.INADEQUATE,
                listOf("FRICTIONLESS_REDUCTION_REQUIRES_ZERO_TANGENTIAL_IMPULSE_WITHIN_UNCERTAINTY"))
            MechanicsContactRegime.UNRESOLVED -> null
        } }
    }

    private fun hypothesis(
        record: org.framechanics.app.gate4.worldstate.MechanicsAdmissibilityRecord, evidence: GeneralizedMechanicsEvidence,
        model: ConditionalMechanicsModel, quantities: List<MechanicsQuantity>, gauges: List<MechanicsGauge>, identifiability: ScientificIdentifiabilityStatus,
        adequacy: MechanicsModelAdequacy, diagnostics: List<String>, normalizedResidual: Double? = null,
    ): ConditionalMechanicsHypothesis {
        val id = "mechanics:${record.eventHypothesisId}:${evidence.evidenceId}:${model.name.lowercase()}"
        return ConditionalMechanicsHypothesis(id, record.eventHypothesisId, record.worldHypothesisId, record.cameraHypothesisId, record.identityTopologyId,
            model, evidence.bodies.map { it.bodyId }, evidence.contacts.map { it.contactId }, quantities, gauges,
            listOf(MechanicsResidualDiagnostic("mechanical_balance", normalizedResidual,
                listOf("MEASUREMENT_NOISE", "EXTERNAL_EFFECT", "MISSING_PARTICIPANT", "DEFORMATION", "WRONG_GEOMETRY", "UPSTREAM_WORLD_OR_CAMERA_ERROR"), adequacy)),
            identifiability, adequacy, if (model == ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL) 1.0 else 0.9,
            MechanicsWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, evidence.dependencyGroupIds,
            evidence.assumptions + "CONDITIONAL_ON_GATE4_EVENT_NOT_EVENT_TRUTH", diagnostics)
    }

    private fun refusalHypothesis(record: org.framechanics.app.gate4.worldstate.MechanicsAdmissibilityRecord, reason: String) = ConditionalMechanicsHypothesis(
        "mechanics:${record.eventHypothesisId}:no_admissible", record.eventHypothesisId, record.worldHypothesisId, record.cameraHypothesisId,
        record.identityTopologyId, ConditionalMechanicsModel.NO_ADMISSIBLE_MECHANICS_MODEL, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        ScientificIdentifiabilityStatus.INSUFFICIENT_DATA, MechanicsModelAdequacy.NOT_EVALUATED, 1.0, MechanicsWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
        emptyList(), listOf("GATE4_REFUSAL_PRESERVED"), listOf(reason) + record.refusalReasons,
    )

    private data class PropagatedScalar(val standardDeviation: Double?, val method: PropagationMethod?, val diagnostics: List<String>)
    private fun propagate(evidence: GeneralizedMechanicsEvidence, model: NonlinearForwardModel, config: GeneralizedMechanicsConfiguration): PropagatedScalar {
        val components = mechanicsStateComponents(evidence.bodies)
        val block = CorrelatedUncertaintyBlock(evidence.evidenceId, components.map { (id, scalar) -> UncertainComponent(id, scalar.first, scalar.second,
            abs(scalar.first).coerceAtLeast(1.0), UncertaintyScope(evidence.sessionId, evidence.bodies.map { it.bodyId }, listOf(evidence.eventHypothesisId), evidence.coordinateFrameId, evidence.clockDomainId)) },
            evidence.stateCovariance.covariance, evidence.dependencyGroupIds, listOf(evidence.evidenceId))
        val audit = LocalLinearityAuditor.audit(block, model, LinearityAuditConfiguration(config.maximumNormalizedLinearityRemainder, config.maximumNormalizedSlopeAsymmetry))
        val result = NonlinearUncertaintyPropagator.automatic(block, model, audit)
        val sigma = result.covariance?.singleOrNull()?.singleOrNull()?.takeIf { it >= 0.0 }?.let(::sqrt)
        return PropagatedScalar(sigma, result.method, audit.diagnostics + result.diagnostics)
    }

    private class MassRatioForwardModel(
        private val firstId: String, private val secondId: String, private val scale: Double, private val componentIds: List<String>,
    ) : NonlinearForwardModel {
        override val modelId = "org.framechanics.gate5.isolated_vector_mass_ratio"
        override val modelVersion = "1.0.0"
        override val outputIds = listOf("mass_ratio:$firstId/$secondId")
        override val outputUnits = listOf("dimensionless_ratio")
        override val outputScales = listOf(abs(scale).coerceAtLeast(Math.ulp(1.0)))
        override fun evaluate(input: DoubleArray): DoubleArray {
            val map = ComponentMap(componentIds, input); val a = map.deltaLinear(firstId); val b = map.deltaLinear(secondId)
            return doubleArrayOf(-b.dot(a) / a.dot(a))
        }
        override fun analyticJacobian(input: DoubleArray): Array<DoubleArray>? = numericalJacobian(input, ::evaluate)
        override fun domainStatus(input: DoubleArray): String? = runCatching {
            val a = ComponentMap(componentIds, input).deltaLinear(firstId); if (a.dot(a) <= 64.0 * Math.ulp(max(a.dot(a), 1.0))) "MASS_RATIO_DENOMINATOR_BOUNDARY" else null
        }.getOrElse { "MASS_RATIO_COMPONENT_SCOPE_INVALID" }
    }

    private class RestitutionForwardModel(
        private val contact: MechanicsContactGeometry, private val scale: Double, private val componentIds: List<String>,
    ) : NonlinearForwardModel {
        override val modelId = "org.framechanics.gate5.contact_point_normal_restitution"
        override val modelVersion = "1.0.0"
        override val outputIds = listOf("normal_restitution:${contact.contactId}")
        override val outputUnits = listOf("dimensionless_ratio")
        override val outputScales = listOf(abs(scale).coerceAtLeast(Math.ulp(1.0)))
        override fun evaluate(input: DoubleArray): DoubleArray {
            val map = ComponentMap(componentIds, input); val normal = V3(requireNotNull(contact.normalAtoB)); val pointA = requireNotNull(contact.pointFromComAMetres).v3()
            val beforeA = map.contactVelocity(contact.participantAId, before = true, pointA); val afterA = map.contactVelocity(contact.participantAId, false, pointA)
            val beforeB = if (contact.participantBIsEnvironment) V3.ZERO else map.contactVelocity(contact.participantBId, true, requireNotNull(contact.pointFromComBMetres).v3())
            val afterB = if (contact.participantBIsEnvironment) V3.ZERO else map.contactVelocity(contact.participantBId, false, requireNotNull(contact.pointFromComBMetres).v3())
            val pre = beforeB.minus(beforeA).dot(normal); val post = afterB.minus(afterA).dot(normal)
            return doubleArrayOf(-post / pre)
        }
        override fun analyticJacobian(input: DoubleArray): Array<DoubleArray>? = numericalJacobian(input, ::evaluate)
        override fun domainStatus(input: DoubleArray): String? = runCatching {
            val map = ComponentMap(componentIds, input); val normal = V3(requireNotNull(contact.normalAtoB)); val pA = requireNotNull(contact.pointFromComAMetres).v3()
            val pB = contact.pointFromComBMetres?.v3(); val a = map.contactVelocity(contact.participantAId, true, pA)
            val b = if (contact.participantBIsEnvironment) V3.ZERO else map.contactVelocity(contact.participantBId, true, requireNotNull(pB))
            if (b.minus(a).dot(normal) >= 0.0) "NONCLOSING_OR_ZERO_CONTACT_APPROACH" else null
        }.getOrElse { "CONTACT_POINT_STATE_INCOMPLETE" }
    }

    private fun numericalJacobian(input: DoubleArray, function: (DoubleArray) -> DoubleArray): Array<DoubleArray> {
        val base = function(input)
        return Array(base.size) { output -> DoubleArray(input.size) { index ->
            val step = sqrt(Math.ulp(1.0)) * max(abs(input[index]), 1.0)
            val plus = input.copyOf().also { it[index] += step }; val minus = input.copyOf().also { it[index] -= step }
            (function(plus)[output] - function(minus)[output]) / (2.0 * step)
        } }
    }

    private fun normalizedBalanceResidual(evidence: GeneralizedMechanicsEvidence, firstId: String, secondId: String, ratio: Double, residual: V3): Double? {
        val components = mechanicsStateComponents(evidence.bodies).map { it.first }
        val weights = Array(3) { DoubleArray(components.size) }
        fun coefficient(body: String, phase: String, axis: Int, coefficient: Double) {
            val index = components.indexOf("$body:$phase:${"xyz"[axis]}")
            if (index >= 0) weights[axis][index] = coefficient
        }
        repeat(3) { axis ->
            coefficient(firstId, "linear_before", axis, -ratio); coefficient(firstId, "linear_after", axis, ratio)
            coefficient(secondId, "linear_before", axis, -1.0); coefficient(secondId, "linear_after", axis, 1.0)
        }
        val covariance = List(3) { row -> List(3) { column -> bilinear(weights[row], evidence.stateCovariance.covariance, weights[column]) } }
        return squaredMahalanobis3(residual.values(), covariance)?.let(::sqrt)
    }

    private fun relativeNormalSpeedSigma(evidence: GeneralizedMechanicsEvidence, contact: MechanicsContactGeometry, before: Boolean): Double? {
        val components = mechanicsStateComponents(evidence.bodies).map { it.first }
        val normal = contact.normalAtoB ?: return null
        val weights = DoubleArray(components.size)
        fun add(body: String, sign: Double, point: LengthVectorMetres?) {
            repeat(3) { axis ->
                val linear = components.indexOf("$body:linear_${if (before) "before" else "after"}:${"xyz"[axis]}")
                if (linear >= 0) weights[linear] += sign * normal[axis]
            }
            val r = point?.v3() ?: return
            val angularGradient = r.cross(V3(normal)).scale(sign)
            repeat(3) { axis ->
                val angular = components.indexOf("$body:angular_${if (before) "before" else "after"}:${"xyz"[axis]}")
                if (angular >= 0) weights[angular] += angularGradient.values()[axis]
            }
        }
        add(contact.participantAId, -1.0, contact.pointFromComAMetres)
        if (!contact.participantBIsEnvironment) add(contact.participantBId, 1.0, contact.pointFromComBMetres)
        val variance = bilinear(weights, evidence.stateCovariance.covariance, weights)
        return variance.takeIf { it.isFinite() && it > 0.0 }?.let(::sqrt)
    }

    private fun scalarQuantity(id: String, bodies: List<String>, contact: String?, value: Double, unit: String,
        status: ScientificIdentifiabilityStatus, evidence: GeneralizedMechanicsEvidence, assumptions: List<String>) = MechanicsQuantity(
        id, bodies, contact, value, null, null, null, null, unit, status, null, evidence.dependencyGroupIds, assumptions, emptyList())
    private fun vectorQuantity(id: String, body: String, value: List<Double>, unit: String, status: ScientificIdentifiabilityStatus,
        evidence: GeneralizedMechanicsEvidence, assumptions: List<String>) = MechanicsQuantity(
        id, listOf(body), null, null, value, null, null, null, unit, status, null, evidence.dependencyGroupIds, assumptions, emptyList())

    private fun validate(input: GeneralizedMechanicsInput, config: GeneralizedMechanicsConfiguration): List<String> = buildList {
        if (input.sourceGeneralizedGate4NodeId.isBlank() || input.sourceGeneralizedGate4Sha256.isBlank()) add("GENERALIZED_GATE4_SOURCE_MISSING")
        if (config.maximumHypothesesPerEvent < 1 || config.maximumTotalHypotheses < 1 || config.maximumWorkingBodies < 1 || config.maximumWorkingContacts < 1 ||
            !config.maximumNormalizedBalanceResidual.isFinite() || config.maximumNormalizedBalanceResidual <= 0.0 ||
            !config.minimumApproachSignalToNoise.isFinite() || config.minimumApproachSignalToNoise <= 0.0 ||
            !config.maximumNormalizedLinearityRemainder.isFinite() || config.maximumNormalizedLinearityRemainder <= 0.0 ||
            !config.maximumNormalizedSlopeAsymmetry.isFinite() || config.maximumNormalizedSlopeAsymmetry <= 0.0) add("INVALID_GENERALIZED_MECHANICS_CONFIGURATION")
        if (input.mechanicsEvidence.sumOf { it.bodies.size } > config.maximumWorkingBodies) add("MECHANICS_BODY_RESOURCE_LIMIT_EXCEEDED")
        if (input.mechanicsEvidence.sumOf { it.contacts.size } > config.maximumWorkingContacts) add("MECHANICS_CONTACT_RESOURCE_LIMIT_EXCEEDED")
    }

    private fun empty(input: GeneralizedMechanicsInput, status: GeneralizedMechanicsStatus, diagnostics: List<String>, started: Long) = GeneralizedMechanicsProduct(
        input.sourceGeneralizedGate4NodeId, input.sourceGeneralizedGate4Sha256, status, emptyList(),
        GeneralizedMechanicsPerformance(input.mechanicsAdmissibility.size, input.mechanicsEvidence.size, 0, 0, 0, 0, System.nanoTime() - started),
        diagnostics, emptyList(), listOf(input.sourceGeneralizedGate4NodeId),
    )
    private fun estimateBytes(input: GeneralizedMechanicsInput, hypotheses: Int) = input.mechanicsEvidence.sumOf { it.stateCovariance.componentIds.size }.toLong() * 128L + hypotheses * 3_072L
}

private data class V3(val x: Double, val y: Double, val z: Double) {
    constructor(values: List<Double>) : this(values[0], values[1], values[2])
    fun plus(other: V3) = V3(x + other.x, y + other.y, z + other.z)
    fun minus(other: V3) = V3(x - other.x, y - other.y, z - other.z)
    fun scale(value: Double) = V3(x * value, y * value, z * value)
    fun dot(other: V3) = x * other.x + y * other.y + z * other.z
    fun cross(other: V3) = V3(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x)
    fun norm() = sqrt(dot(this))
    fun values() = listOf(x, y, z)
    companion object { val ZERO = V3(0.0, 0.0, 0.0) }
}
private fun LinearVelocityMetresPerSecond.minus(other: LinearVelocityMetresPerSecond) = V3(x - other.x, y - other.y, z - other.z)
private fun AngularVelocityRadiansPerSecond.minus(other: AngularVelocityRadiansPerSecond) = V3(x - other.x, y - other.y, z - other.z)
private fun LengthVectorMetres.v3() = V3(x, y, z)
private fun contactVelocity(linear: LinearVelocityMetresPerSecond?, angular: AngularVelocityRadiansPerSecond?, point: V3): V3? =
    if (linear == null || angular == null) null else V3(linear.values()).plus(V3(angular.values()).cross(point))

private data class ComponentMap(val ids: List<String>, val values: DoubleArray) {
    fun vector(body: String, name: String) = V3((0..2).map { axis -> values[ids.indexOf("$body:$name:${"xyz"[axis]}").also { require(it >= 0) }] })
    fun deltaLinear(body: String) = vector(body, "linear_after").minus(vector(body, "linear_before"))
    fun contactVelocity(body: String, before: Boolean, point: V3) = vector(body, "linear_${if (before) "before" else "after"}")
        .plus(vector(body, "angular_${if (before) "before" else "after"}").cross(point))
}
private fun bilinear(left: DoubleArray, matrix: List<List<Double>>, right: DoubleArray): Double =
    left.indices.sumOf { row -> right.indices.sumOf { column -> left[row] * matrix[row][column] * right[column] } }

private fun squaredMahalanobis3(value: List<Double>, covariance: List<List<Double>>): Double? {
    if (value.size != 3 || covariance.size != 3 || covariance.any { it.size != 3 } || covariance.flatten().any { !it.isFinite() }) return null
    val a = Array(3) { row -> DoubleArray(4) { column -> if (column < 3) covariance[row][column] else value[row] } }
    for (pivot in 0 until 3) {
        val chosen = (pivot until 3).maxBy { abs(a[it][pivot]) }
        if (abs(a[chosen][pivot]) <= 64.0 * Math.ulp(max(1.0, covariance.flatten().maxOf(::abs)))) return null
        val swap = a[pivot]; a[pivot] = a[chosen]; a[chosen] = swap
        val divisor = a[pivot][pivot]; for (column in pivot until 4) a[pivot][column] /= divisor
        for (row in 0 until 3) if (row != pivot) { val factor = a[row][pivot]; for (column in pivot until 4) a[row][column] -= factor * a[pivot][column] }
    }
    val result = value.indices.sumOf { value[it] * a[it][3] }
    return result.takeIf { it.isFinite() && it >= 0.0 }
}
