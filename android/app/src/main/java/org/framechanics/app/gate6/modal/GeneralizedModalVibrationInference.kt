package org.framechanics.app.gate6.modal

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.framechanics.app.identifiability.DeclaredGaugeDirection
import org.framechanics.app.identifiability.IdentifiabilityAnalysisStatus
import org.framechanics.app.identifiability.LinearizedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.LinearizedParameter
import org.framechanics.app.identifiability.LinearizedTarget
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.identifiability.SensitivityObservation
import org.json.JSONArray
import org.json.JSONObject

internal object GeneralizedModalVibrationInference {
    fun infer(input: AdmittedModalVibrationEvidence, config: GeneralizedModalConfiguration): GeneralizedModalVibrationProduct {
        require(config.maximumCandidates >= 7 && config.maximumWorkingHypotheses >= config.maximumCandidates &&
            config.maximumModelFamiliesPerEvidencePair >= 1 && config.maximumModeIndicesPerCandidate >= 1 &&
            config.retainedHarmonicOrders.first >= 2 && config.retainedHarmonicOrders.last >= config.retainedHarmonicOrders.first) {
            "INVALID_MODAL_CONFIGURATION"
        }
        val started = System.nanoTime()
        val source = JSONObject(input.boundary.eventAcousticCandidateJson)
        val acoustic = source.getJSONArray("acoustic_component_candidates").objects().map(::acousticComponent)
        val eventIds = source.getJSONArray("visual_event_hypotheses").objects().flatMap { wrapper ->
            val payload = wrapper.optJSONObject("payload") ?: JSONObject()
            listOfNotNull(payload.optString("event_hypothesis_id").takeIf(String::isNotBlank))
        }.distinct()
        val generated = mutableListOf<StructuralModeCandidate>()

        // A structural-mode explanation is never mandatory, even when both channels oscillate.
        generated += nullCandidate(eventIds, input)

        acoustic.forEach { component ->
            generated += acousticOnly(component, ModalOwnerKind.SOURCE_UNRESOLVED, eventIds, input)
            generated += acousticOnly(component, ModalOwnerKind.SUPPORT_OR_ENVIRONMENT, eventIds, input)
            generated += acousticOnly(component, ModalOwnerKind.ROOM_OR_DEVICE_RESPONSE, eventIds, input)
        }

        input.visual.observations.forEach { visual ->
            generated += visualOnly(visual, eventIds, input)
            acoustic.forEach { component ->
                if (generated.size >= config.maximumWorkingHypotheses) return@forEach
                val relation = relation(component.frequency, visual.frequencyIntervalHz, visual.aliasFrequencyIntervalsHz, config.retainedHarmonicOrders)
                val geometry = input.geometry.hypotheses.filter { hypothesis ->
                    hypothesis.candidateBodyIds.intersect(visual.candidateBodyIds.toSet()).isNotEmpty() && visual.identityTopologyId in hypothesis.identityTopologyIds
                }
                val boundaries = input.structuralBoundary.hypotheses.filter { hypothesis ->
                    hypothesis.candidateBodyIds.intersect(visual.candidateBodyIds.toSet()).isNotEmpty() && visual.identityTopologyId in hypothesis.identityTopologyIds &&
                        overlapsTime(visual, hypothesis)
                }
                val families = families(geometry).take(config.maximumModelFamiliesPerEvidencePair)
                val ownerKinds = if (VisualMotionAlternative.STRUCTURAL_DEFORMATION_CANDIDATE in visual.motionAlternatives) {
                    listOf(ModalOwnerKind.ANONYMOUS_BODY, ModalOwnerKind.SUPPORT_OR_ENVIRONMENT,
                        ModalOwnerKind.COUPLED_BODY_SUPPORT, ModalOwnerKind.SOURCE_UNRESOLVED)
                } else {
                    listOf(ModalOwnerKind.SUPPORT_OR_ENVIRONMENT, ModalOwnerKind.SOURCE_UNRESOLVED)
                }
                for (owner in ownerKinds) for (family in families) {
                    val relevantBoundaries = boundaries.ifEmpty { listOf(null) }
                    for (boundary in relevantBoundaries) {
                        if (generated.size >= config.maximumWorkingHypotheses) break
                        generated += jointCandidate(component, visual, relation, owner, family, geometry, boundary, eventIds, input, config)
                    }
                }
            }
        }
        val ordered = generated.distinctBy(StructuralModeCandidate::modeHypothesisId).sortedWith(
            compareByDescending<StructuralModeCandidate> { it.relativeScore }.thenBy { it.modeHypothesisId },
        )
        val retained = retainMandatoryBranches(ordered, config.maximumCandidates)
        val retainedIds = retained.map(StructuralModeCandidate::modeHypothesisId).toSet()
        val pruning = ordered.filterNot { it.modeHypothesisId in retainedIds }.mapIndexed { index, candidate ->
            ModalPruningRecord(candidate.modeHypothesisId, index + 1, candidate.relativeScore, "DETERMINISTIC_RESOURCE_BOUND_AFTER_MANDATORY_NULL_OWNER_RELATION_RETENTION")
        }
        val countMaximum = max(acoustic.size, input.visual.observations.count { it.frequencyIntervalHz != null }).coerceAtLeast(1)
        val counts = listOf(
            ModalCountAlternative("mode_count_zero_or_more", 0..countMaximum, 1.0, ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
                listOf("ACOUSTIC_COMPONENT_COUNT_NOT_STRUCTURAL_MODE_COUNT", "UNEXCITED_MASKED_DAMPED_OR_SUPPORT_MODES_POSSIBLE")),
            ModalCountAlternative("upstream_component_count_scope", 0..acoustic.size, 1.0, ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
                listOf("UPSTREAM_COMPONENT_COUNT_ALTERNATIVES_RETAINED", source.getJSONArray("acoustic_component_count_alternatives").toString())),
        )
        val inadequate = input.visual.observations.all { it.motionAlternatives == listOf(VisualMotionAlternative.MODEL_INADEQUATE) }
        val status = when {
            inadequate -> GeneralizedModalStatus.MODEL_INADEQUATE
            acoustic.isEmpty() && input.visual.observations.none { it.frequencyIntervalHz != null } -> GeneralizedModalStatus.INSUFFICIENT_DATA
            retained.count { it.ownerKind != ModalOwnerKind.NO_STRUCTURAL_MODE } > 1 -> GeneralizedModalStatus.MULTIPLE_HYPOTHESES
            else -> GeneralizedModalStatus.MODE_ASSOCIATION_NOT_IDENTIFIABLE
        }
        val dependencies = (input.visual.dependencyGroupIds + input.geometry.dependencyGroupIds + input.structuralBoundary.dependencyGroupIds +
            retained.flatMap { it.dependencyGroupIds }).distinct()
        val runtime = System.nanoTime() - started
        val performance = GeneralizedModalPerformance(acoustic.size, input.visual.observations.size, ordered.size, retained.size,
            pruning.size, retained.sumOf(::estimateCandidateBytes).toLong(), runtime)
        return GeneralizedModalVibrationProduct(input.boundary.sourceAssociationNodeId, input.boundary.sourceAssociationSha256,
            input.visual.evidenceId, input.geometry.evidenceId, input.structuralBoundary.evidenceId, status, retained, counts, pruning,
            ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, if (inadequate) "MODEL_INADEQUATE" else "CONDITIONAL_MODEL_MIXTURE",
            dependencies, listOf(
                "FINITE_DIMENSIONAL_FORWARD_MODEL_M_QDDOT_PLUS_C_QDOT_PLUS_K_Q_EQUALS_B_U",
                "CONTINUUM_FAMILY_SEPARATES_CONSTITUTIVE_LAW_GEOMETRY_AND_BOUNDARY",
                "ACOUSTIC_COMPONENT_NOT_STRUCTURAL_MODE",
                "EVENT_PARTICIPANT_NOT_MODE_OWNER",
                "NO_NEAREST_FREQUENCY_MATCHING",
                "FINITE_EXPOSURE_AND_READOUT_MEASUREMENT_OPERATOR_APPLIED",
                "RIGID_CAMERA_DEFORMATION_ARTIFACT_ALTERNATIVES_RETAINED",
                "MODE_COUNT_INDEX_BOUNDARY_FAMILY_AND_OWNER_REMAIN_DISCRETE",
                "RELATIVE_SCORES_NOT_PROBABILITIES",
                "NO_MATERIAL_DENSITY_MODULUS_STIFFNESS_OR_MASS_POINT_ESTIMATE",
            ), performance)
    }

    private data class AcousticComponent(
        val id: String,
        val frequency: ClosedFloatingPointRange<Double>,
        val dampingJson: String?,
        val sources: List<String>,
        val dependencies: List<String>,
    )

    private fun acousticComponent(row: JSONObject): AcousticComponent {
        val interval = row.getJSONArray("frequency_interval_hz")
        return AcousticComponent(row.getString("component_id"), interval.getDouble(0)..interval.getDouble(1),
            row.optJSONObject("damping")?.toString(), row.getJSONArray("source_alternatives").strings(),
            row.getJSONArray("dependency_group_ids").strings())
    }

    private fun nullCandidate(eventIds: List<String>, input: AdmittedModalVibrationEvidence) = StructuralModeCandidate(
        "mode:no_structural_mode", ModalOwnerKind.NO_STRUCTURAL_MODE, emptyList(), emptyList(), emptyList(), emptyList(), eventIds,
        emptyList(), emptyList(), StructuralModelFamily.MODEL_INADEQUATE, null,
        listOf(StructuralResponseKind.MODEL_INADEQUATE), ModalFrequencyRelation.NOT_IDENTIFIABLE, null, null,
        listOf(ModeIndexAlternative(null, 1.0, listOf("NO_MODE_INDEX_WITHOUT_MODE"))), null, emptyList(), emptyList(), emptyList(),
        1.0, ModalWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
        "NO_STRUCTURAL_MODE_OR_INSUFFICIENT_EVIDENCE_BRANCH", input.visual.dependencyGroupIds,
        listOf("SPECTRAL_OR_VISUAL_COMPONENT_MAY_NOT_BE_A_STRUCTURAL_MODE", "NO_MATERIAL_OR_MASS_INFERENCE"),
    )

    private fun acousticOnly(component: AcousticComponent, owner: ModalOwnerKind, eventIds: List<String>, input: AdmittedModalVibrationEvidence) =
        StructuralModeCandidate("mode:acoustic:${component.id}:${owner.name}", owner, emptyList(), emptyList(), listOf(component.id), emptyList(), eventIds,
            emptyList(), emptyList(), if (owner == ModalOwnerKind.SUPPORT_OR_ENVIRONMENT) StructuralModelFamily.COUPLED_BODY_SUPPORT_OSCILLATOR else StructuralModelFamily.GENERIC_MODAL_BASIS,
            null, listOf(StructuralResponseKind.FREE_RESPONSE, StructuralResponseKind.FORCED_RESPONSE), ModalFrequencyRelation.ACOUSTIC_ONLY,
            component.frequency, component.dampingJson, unknownIndices(3), null, emptyList(), frequencyOnlyConstraints(component.frequency, emptyList()),
            commonGauges(), 1.0, ModalWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            "SOURCE_AND_STRUCTURAL_INTERPRETATION_UNRESOLVED", (component.dependencies + input.visual.dependencyGroupIds).distinct(),
            listOf("ACOUSTIC_FREQUENCY_WITHOUT_VISUAL_MODE_SHAPE_OR_BODY_OWNERSHIP", "SUPPORT_ROOM_DEVICE_AND_FORCING_REMAIN_POSSIBLE"),
        )

    private fun visualOnly(visual: VisualVibrationObservation, eventIds: List<String>, input: AdmittedModalVibrationEvidence): StructuralModeCandidate {
        val shape = projectedShape(visual)
        val deformationSupported = VisualMotionAlternative.STRUCTURAL_DEFORMATION_CANDIDATE in visual.motionAlternatives
        val owner = if (deformationSupported) ModalOwnerKind.ANONYMOUS_BODY else ModalOwnerKind.SOURCE_UNRESOLVED
        return StructuralModeCandidate("mode:visual:${visual.observationId}", owner, if (deformationSupported) visual.candidateBodyIds else emptyList(), emptyList(), emptyList(),
            listOf(visual.observationId), eventIds, listOf(visual.identityTopologyId), listOf(visual.cameraHypothesisId), StructuralModelFamily.GENERIC_MODAL_BASIS,
            null, visual.responseAlternatives, ModalFrequencyRelation.VISUAL_ONLY, visual.frequencyIntervalHz, null, unknownIndices(3), shape,
            input.geometry.hypotheses.filter { it.candidateBodyIds.intersect(visual.candidateBodyIds.toSet()).isNotEmpty() }.map { it.hypothesisId },
            visual.frequencyIntervalHz?.let { frequencyOnlyConstraints(it, visual.dependencyGroupIds) }.orEmpty(), commonGauges() + amplitudeGauge(),
            evidenceScore(visual, ModalFrequencyRelation.VISUAL_ONLY, owner), ModalWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY,
            ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE, "VISUAL_DEFORMATION_CONDITIONAL_ON_CAMERA_BODY_ALTERNATIVES", visual.dependencyGroupIds,
            exposureDiagnostics(visual, visual.frequencyIntervalHz) + listOf("NO_ACOUSTIC_MODE_CONFIRMATION", "RIGID_AND_CAMERA_ALTERNATIVES_RETAINED",
                "VISUAL_MOTION_ALTERNATIVES=${visual.motionAlternatives.joinToString("|") { it.name }}"))
    }

    private fun jointCandidate(component: AcousticComponent, visual: VisualVibrationObservation, relation: ModalFrequencyRelation,
        owner: ModalOwnerKind, family: StructuralModelFamily, geometries: List<StructuralGeometryHypothesis>, boundary: StructuralBoundaryHypothesis?,
        eventIds: List<String>, input: AdmittedModalVibrationEvidence, config: GeneralizedModalConfiguration): StructuralModeCandidate {
        val frequency = intersection(component.frequency, visual.frequencyIntervalHz)
            ?: if (relation == ModalFrequencyRelation.HARMONICALLY_RELATED) visual.frequencyIntervalHz else hull(component.frequency, visual.frequencyIntervalHz)
        val relevantGeometries = geometries.filter { supportsFamily(it, family) }.ifEmpty { geometries.take(1) }
        val constraints = frequency?.let { frequencyOnlyConstraints(it, (component.dependencies + visual.dependencyGroupIds).distinct()) }.orEmpty() +
            familyConstraint(family, frequency, relevantGeometries, boundary)
        val gauges = commonGauges() + amplitudeGauge() + if (family in continuumFamilies) continuumGauge(family) else emptyList()
        val shape = projectedShape(visual)
        val associationIdentifiability = when {
            relation != ModalFrequencyRelation.COMPATIBLE_SAME_MODE -> ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE
            owner == ModalOwnerKind.ANONYMOUS_BODY && shape?.identifiability == ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE -> ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE
            else -> ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE
        }
        val boundaryId = boundary?.hypothesisId
        val id = listOf(component.id, visual.observationId, owner.name, family.name, boundaryId ?: "boundary_unresolved").joinToString(":", "mode:")
        return StructuralModeCandidate(id, owner, if (owner in setOf(ModalOwnerKind.ANONYMOUS_BODY, ModalOwnerKind.COUPLED_BODY_SUPPORT)) visual.candidateBodyIds else emptyList(),
            boundary?.supportCandidateIds.orEmpty(), listOf(component.id), listOf(visual.observationId), eventIds, listOf(visual.identityTopologyId),
            listOf(visual.cameraHypothesisId), family, boundaryId, visual.responseAlternatives.distinct(), relation, frequency, component.dampingJson,
            unknownIndices(config.maximumModeIndicesPerCandidate), shape, relevantGeometries.map { it.hypothesisId }, constraints, gauges,
            evidenceScore(visual, relation, owner) * (boundary?.relativeScore ?: 1.0) * (relevantGeometries.firstOrNull()?.relativeScore ?: 1.0),
            ModalWeightSemantics.RELATIVE_SCORE_NOT_PROBABILITY, associationIdentifiability,
            if (StructuralResponseKind.MODEL_INADEQUATE in visual.responseAlternatives || family == StructuralModelFamily.MODEL_INADEQUATE) "MODEL_INADEQUATE" else "CONDITIONAL_FORWARD_MODEL",
            (component.dependencies + visual.dependencyGroupIds + boundary?.dependencyGroupIds.orEmpty() + relevantGeometries.flatMap { it.dependencyGroupIds }).distinct(),
            (exposureDiagnostics(visual, frequency) + listOf(
                "FREQUENCY_COMPATIBILITY_IS_EVIDENCE_NOT_PROOF", "NO_NEAREST_FREQUENCY_SELECTION", "EVENT_ASSOCIATION_NOT_BODY_MODE_OWNERSHIP",
                "ACOUSTIC_DECAY_NOT_INTRINSIC_MATERIAL_DAMPING", "MODE_INDEX_UNKNOWN_LOWEST_OBSERVED_NOT_ASSUMED_MODE_ONE",
                "VISUAL_MOTION_ALTERNATIVES=${visual.motionAlternatives.joinToString("|") { it.name }}",
            ) + if (relation == ModalFrequencyRelation.HARMONICALLY_RELATED) listOf("HARMONIC_OR_SUBHARMONIC_NOT_AUTOMATIC_STRUCTURAL_MODE") else emptyList()).distinct())
    }

    private fun relation(acoustic: ClosedFloatingPointRange<Double>, visual: ClosedFloatingPointRange<Double>?, aliases: List<ClosedFloatingPointRange<Double>>,
        orders: IntRange): ModalFrequencyRelation {
        if (visual == null) return ModalFrequencyRelation.NOT_IDENTIFIABLE
        if (intersection(acoustic, visual) != null) return ModalFrequencyRelation.COMPATIBLE_SAME_MODE
        if (aliases.any { intersection(acoustic, it) != null }) return ModalFrequencyRelation.ALIAS_ALTERNATIVE
        for (order in orders) {
            if (intersection(acoustic, visual.start * order..visual.endInclusive * order) != null ||
                intersection(visual, acoustic.start * order..acoustic.endInclusive * order) != null) return ModalFrequencyRelation.HARMONICALLY_RELATED
        }
        return ModalFrequencyRelation.COINCIDENTAL_FREQUENCIES
    }

    private fun families(geometry: List<StructuralGeometryHypothesis>): List<StructuralModelFamily> = buildList {
        add(StructuralModelFamily.GENERIC_MODAL_BASIS)
        add(StructuralModelFamily.SDOF_LUMPED_OSCILLATOR)
        add(StructuralModelFamily.LOW_ORDER_MDOF_OSCILLATOR)
        geometry.flatMap { it.shapeFamilyAlternatives }.forEach { shape ->
            when (shape.uppercase()) {
                "SLENDER_BEAM", "BEAM_LIKE" -> add(StructuralModelFamily.BEAM_LIKE_FLEXURAL)
                "PLATE_LIKE", "THIN_PLATE" -> add(StructuralModelFamily.PLATE_LIKE_FLEXURAL)
                "STRING_LIKE", "AXIAL_LIKE" -> add(StructuralModelFamily.AXIAL_OR_STRING_LIKE)
                "RING_LIKE", "SHELL_LIKE" -> add(StructuralModelFamily.SHELL_OR_RING_LIKE)
                "COUPLED_BODY_SUPPORT" -> add(StructuralModelFamily.COUPLED_BODY_SUPPORT_OSCILLATOR)
            }
        }
        add(StructuralModelFamily.NONLINEAR_OR_TIME_VARYING)
    }.distinct()

    private fun supportsFamily(geometry: StructuralGeometryHypothesis, family: StructuralModelFamily) = when (family) {
        StructuralModelFamily.BEAM_LIKE_FLEXURAL -> geometry.shapeFamilyAlternatives.any { it.uppercase() in setOf("SLENDER_BEAM", "BEAM_LIKE") }
        StructuralModelFamily.PLATE_LIKE_FLEXURAL -> geometry.shapeFamilyAlternatives.any { it.uppercase() in setOf("PLATE_LIKE", "THIN_PLATE") }
        StructuralModelFamily.AXIAL_OR_STRING_LIKE -> geometry.shapeFamilyAlternatives.any { it.uppercase() in setOf("STRING_LIKE", "AXIAL_LIKE") }
        StructuralModelFamily.SHELL_OR_RING_LIKE -> geometry.shapeFamilyAlternatives.any { it.uppercase() in setOf("RING_LIKE", "SHELL_LIKE") }
        else -> true
    }

    private fun projectedShape(visual: VisualVibrationObservation): ProjectedModeShapeEvidence? {
        if (visual.modeShapeSamples.isEmpty()) return null
        val observed = visual.modeShapeSamples.count { it.observed }
        val status = when {
            observed < 2 -> ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE
            visual.motionAlternatives.containsAll(listOf(VisualMotionAlternative.STRUCTURAL_DEFORMATION_CANDIDATE, VisualMotionAlternative.CAMERA_RESIDUAL)) -> ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE
            else -> ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE
        }
        return ProjectedModeShapeEvidence(visual.observationId, visual.modeShapeSamples, "ARBITRARY_RELATIVE_COMPLEX_AMPLITUDE_SCALE",
            "GLOBAL_SIGN_OR_COMPLEX_PHASE_GAUGE", if (observed < visual.modeShapeSamples.size) "SPARSE_WITH_MISSING_REGIONS" else "OBSERVED_FEATURE_SCOPE_ONLY",
            status, listOf("PROJECTION_AND_DEPTH_UNCERTAINTY_RETAINED", "NORMALIZED_AMPLITUDE_NOT_PHYSICAL_DISPLACEMENT",
                "NODAL_LOW_MOTION_NOT_BOUNDARY_PROOF", "NEARLY_DEGENERATE_MODE_ROTATION_REMAINS_POSSIBLE"))
    }

    private fun frequencyOnlyConstraints(frequency: ClosedFloatingPointRange<Double>, dependencies: List<String>): List<StructuralIdentifiabilityConstraint> {
        val omegaSquared = (2.0 * PI * frequency.start) * (2.0 * PI * frequency.start)..
            (2.0 * PI * frequency.endInclusive) * (2.0 * PI * frequency.endInclusive)
        return listOf(
            StructuralIdentifiabilityConstraint("frequency", "modal_frequency", frequency, "hertz", ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE,
                dependencies, listOf("CONDITIONAL_ON_COMPONENT_OR_VISUAL_FREQUENCY_MODEL"), emptyList()),
            StructuralIdentifiabilityConstraint("stiffness_to_inertia_combination", "omega_squared = generalized_stiffness / generalized_inertia", omegaSquared,
                "radian_squared_per_second_squared", ScientificIdentifiabilityStatus.MODEL_DEPENDENT, dependencies,
                listOf("LINEAR_LOCAL_MODE", "MODE_INDEX_AND_BOUNDARY_CONDITIONAL"), listOf("INDEPENDENT_STIFFNESS_OR_INERTIA_ANCHOR")),
        )
    }

    private fun familyConstraint(family: StructuralModelFamily, frequency: ClosedFloatingPointRange<Double>?, geometry: List<StructuralGeometryHypothesis>,
        boundary: StructuralBoundaryHypothesis?): List<StructuralIdentifiabilityConstraint> {
        if (frequency == null || family !in continuumFamilies) return emptyList()
        return listOf(StructuralIdentifiabilityConstraint("continuum_combination:${family.name}",
            "model_derived_continuum_stiffness_density_geometry_boundary_combination", null, null,
            ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
            (geometry.flatMap { it.dependencyGroupIds } + boundary?.dependencyGroupIds.orEmpty()).distinct(),
            listOf("FAMILY=${family.name}", "BOUNDARY=${boundary?.kind?.name ?: "UNRESOLVED"}", "MODE_INDEX_UNRESOLVED"),
            listOf("METRIC_GEOMETRY_IF_REQUIRED", "BOUNDARY_IDENTIFICATION", "MODE_INDEX", "INDEPENDENT_STIFFNESS_OR_DENSITY_ANCHOR")))
    }

    private fun commonGauges() = listOf(StructuralGauge("common_stiffness_inertia_scale", listOf("log_generalized_stiffness", "log_generalized_inertia"),
        listOf(listOf(1.0, 1.0)), "log_generalized_stiffness - log_generalized_inertia",
        listOf("K_TO_cK_AND_M_TO_cM_PRESERVES_MODAL_FREQUENCIES", "ABSOLUTE_STIFFNESS_AND_MODAL_INERTIA_NOT_IDENTIFIABLE") + commonGaugeAudit))
    private fun amplitudeGauge() = StructuralGauge("mode_shape_excitation_gain_projection_gauge",
        listOf("mode_shape_scale", "excitation_amplitude", "microphone_gain", "projection_scale"), emptyList(),
        "relative_projected_mode_shape_up_to_complex_scale", listOf("UNCALIBRATED_ACOUSTIC_AMPLITUDE_CANNOT_IDENTIFY_MODAL_ENERGY_FORCE_OR_INERTIA"))
    private fun continuumGauge(family: StructuralModelFamily) = listOf(StructuralGauge("continuum_stiffness_density_scale:${family.name}",
        listOf("log_effective_stiffness_parameter", "log_density_parameter"), listOf(listOf(1.0, 1.0)),
        "model_specific_stiffness_to_density_combination", listOf("GAUGE_DERIVED_CONDITIONALLY_FROM_SELECTED_FORWARD_FAMILY_NOT_UNIVERSALIZED")))

    private fun unknownIndices(maximum: Int) = listOf(ModeIndexAlternative(null, 1.0, listOf("MODE_INDEX_NOT_IDENTIFIABLE"))) +
        (1..maximum).map { ModeIndexAlternative(it, 1.0, listOf("CONDITIONAL_MODE_INDEX_ALTERNATIVE", "LOWEST_OBSERVED_COMPONENT_NOT_ASSUMED_FIRST_MODE")) }

    private fun evidenceScore(visual: VisualVibrationObservation, relation: ModalFrequencyRelation, owner: ModalOwnerKind): Double {
        var count = 1.0
        if (relation == ModalFrequencyRelation.COMPATIBLE_SAME_MODE) count += 1.0
        if (VisualMotionAlternative.STRUCTURAL_DEFORMATION_CANDIDATE in visual.motionAlternatives && owner == ModalOwnerKind.ANONYMOUS_BODY) count += 1.0
        if (visual.modeShapeSamples.count { it.observed } >= 2 && owner == ModalOwnerKind.ANONYMOUS_BODY) count += 1.0
        if (owner == ModalOwnerKind.COUPLED_BODY_SUPPORT) count += 1.0
        return count
    }

    private fun exposureDiagnostics(visual: VisualVibrationObservation, frequency: ClosedFloatingPointRange<Double>?): List<String> {
        if (frequency == null) return listOf("VISUAL_FREQUENCY_NOT_AVAILABLE_FOR_EXPOSURE_TRANSFER_AUDIT")
        val values = listOf(frequency.start, frequency.endInclusive).flatMap { f -> listOf(visual.exposureDurationSeconds.start,
            visual.exposureDurationSeconds.endInclusive).map { exposure -> abs(sinc(PI * f * exposure)) } }
        return listOf("FINITE_EXPOSURE_SINC_MAGNITUDE_INTERVAL=${values.minOrNull()}..${values.maxOrNull()}",
            "FINITE_EXPOSURE_MAY_SUPPRESS_VISIBLE_AMPLITUDE", "ROLLING_READOUT_RETAINS_SPATIAL_PHASE_UNCERTAINTY",
            "MISSING_VISUAL_VIBRATION_IS_NOT_NO_VIBRATION_EVIDENCE")
    }

    private fun sinc(value: Double) = if (value == 0.0) 1.0 else sin(value) / value
    private fun overlapsTime(visual: VisualVibrationObservation, boundary: StructuralBoundaryHypothesis) =
        boundary.startPresentationTimeUs == null || visual.startPresentationTimeUs <= boundary.endPresentationTimeUs!! && boundary.startPresentationTimeUs <= visual.endPresentationTimeUs
    private fun intersection(left: ClosedFloatingPointRange<Double>, right: ClosedFloatingPointRange<Double>?): ClosedFloatingPointRange<Double>? {
        if (right == null) return null
        val low = max(left.start, right.start); val high = min(left.endInclusive, right.endInclusive)
        return if (low <= high) low..high else null
    }
    private fun hull(left: ClosedFloatingPointRange<Double>, right: ClosedFloatingPointRange<Double>?) =
        right?.let { min(left.start, it.start)..max(left.endInclusive, it.endInclusive) } ?: left

    private fun retainMandatoryBranches(ordered: List<StructuralModeCandidate>, maximum: Int): List<StructuralModeCandidate> {
        val mandatory = buildList {
            ordered.firstOrNull { it.ownerKind == ModalOwnerKind.NO_STRUCTURAL_MODE }?.let(::add)
            ModalOwnerKind.entries.filterNot { it == ModalOwnerKind.NO_STRUCTURAL_MODE }.forEach { owner -> ordered.firstOrNull { it.ownerKind == owner }?.let(::add) }
            ModalFrequencyRelation.entries.forEach { relation -> ordered.firstOrNull { it.frequencyRelation == relation }?.let(::add) }
        }.distinctBy(StructuralModeCandidate::modeHypothesisId)
        require(mandatory.size <= maximum) { "MODAL_RESOURCE_BOUND_TOO_SMALL_FOR_MANDATORY_NULL_OWNER_RELATION_RETENTION" }
        return (mandatory + ordered).distinctBy(StructuralModeCandidate::modeHypothesisId).take(maximum)
    }

    private fun estimateCandidateBytes(candidate: StructuralModeCandidate) = 512 + candidate.modeHypothesisId.length * 2 +
        (candidate.acousticComponentIds.size + candidate.visualObservationIds.size + candidate.candidateBodyIds.size + candidate.dependencyGroupIds.size) * 64 +
        (candidate.projectedModeShape?.samples?.size ?: 0) * 128

    private val continuumFamilies = setOf(StructuralModelFamily.AXIAL_OR_STRING_LIKE, StructuralModelFamily.BEAM_LIKE_FLEXURAL,
        StructuralModelFamily.PLATE_LIKE_FLEXURAL, StructuralModelFamily.SHELL_OR_RING_LIKE)

    /** Exact local log-frequency sensitivity; this invokes the shared identifiability engine rather than trusting a declared gauge label. */
    private val commonGaugeAudit: List<String> by lazy {
        val result = LinearizedIdentifiabilityAnalyzer().analyze(
            parameters = listOf(LinearizedParameter("log_generalized_stiffness", 1.0), LinearizedParameter("log_generalized_inertia", 1.0)),
            observations = listOf(SensitivityObservation("log_modal_frequency", 1.0, listOf(.5, -.5))),
            targets = listOf(
                LinearizedTarget("log_stiffness_to_inertia", listOf(1.0, -1.0), 1.0, 2.0),
                LinearizedTarget("log_generalized_stiffness", listOf(1.0, 0.0), 1.0, 2.0),
                LinearizedTarget("log_generalized_inertia", listOf(0.0, 1.0), 1.0, 2.0),
            ),
            declaredGauges = listOf(DeclaredGaugeDirection("common_scale", listOf(1.0, 1.0))),
        )
        require(result.analysisStatus == IdentifiabilityAnalysisStatus.VALID && result.rank == 1 && result.nullity == 1 &&
            result.declaredGaugeDiagnostics.single().supportedBySensitivityModel &&
            result.targets.first { it.targetId == "log_stiffness_to_inertia" }.status != ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE &&
            result.targets.filter { it.targetId != "log_stiffness_to_inertia" }.all { it.status == ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE }) {
            "MODAL_COMMON_SCALE_IDENTIFIABILITY_AUDIT_FAILED"
        }
        listOf("IDENTIFIABILITY_METHOD=${result.methodId}@${result.methodVersion}", "LOCAL_LINEARITY_AUDIT_EXACT_IN_LOG_PARAMETERIZATION",
            "IDENTIFIABILITY_RANK=${result.rank}_NULLITY=${result.nullity}", "DECLARED_COMMON_SCALE_GAUGE_VERIFIED_BY_SENSITIVITY_MODEL")
    }
}

private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
private fun JSONArray.strings() = (0 until length()).map(::getString)
