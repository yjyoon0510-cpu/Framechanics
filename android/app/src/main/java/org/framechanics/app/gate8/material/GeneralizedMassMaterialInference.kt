package org.framechanics.app.gate8.material

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.uncertainty.symmetricEigen
import org.json.JSONArray
import org.json.JSONObject

internal data class Gate8LatentSnapshot(
    val id: String, val kind: String, val owners: List<String>, val topology: String, val unit: String,
    val parameterization: String, val provenance: List<String>, val dependencies: List<String>,
    val calibrations: List<String>, val anchorStatus: String,
)

internal data class Gate8FactorSnapshot(
    val id: String, val kind: String, val role: String, val model: String, val latentIds: List<String>,
    val coefficients: List<Double>, val observed: Double, val unit: String, val variance: Double,
    val exact: Boolean, val covarianceWith: Map<String, Double>, val sources: List<String>,
    val dependencies: List<String>, val calibrations: List<String>, val assumptions: List<String>,
)

internal data class Gate8ComponentSnapshot(
    val id: String, val latentIds: List<String>, val factorIds: List<String>, val anchorFactorIds: List<String>,
    val unresolvedScaleGauge: Boolean,
)

internal data class Gate8AuditSnapshot(
    val rank: Int, val nullity: Int, val nullDirections: List<List<Double>>, val components: List<Gate8ComponentSnapshot>,
    val solverStatus: String, val covarianceStatus: String, val diagnostics: List<String>,
)

internal data class Gate8HypothesisSnapshot(
    val id: String, val topology: String, val eventIds: List<String>, val modalIds: List<String>,
    val geometryIds: List<String>, val boundaryIds: List<String>, val latents: List<Gate8LatentSnapshot>,
    val factors: List<Gate8FactorSnapshot>, val audit: Gate8AuditSnapshot, val conflictIds: List<String>,
    val modelAdequacy: String, val diagnostics: List<String>,
    val worldId: String = "", val cameraId: String = "", val mechanicsIds: List<String> = emptyList(),
    val audiovisualIds: List<String> = emptyList(),
)

internal object FrozenGate7SnapshotParser {
    fun parse(input: GeneralizedMassMaterialInput): List<Gate8HypothesisSnapshot> {
        val root = JSONObject(input.canonicalGlobalProductJson)
        require(root.getString("schema_name") == "org.framechanics.gate7.generalized_global_shared_latent_mixture") { "NOT_FROZEN_GATE7_ROOT" }
        return root.getJSONArray("hypotheses").objects().map(::hypothesis)
    }

    internal fun hypothesis(value: JSONObject): Gate8HypothesisSnapshot {
        val scope = value.getJSONObject("scope")
        val audit = value.getJSONObject("identifiability_audit")
        return Gate8HypothesisSnapshot(
            value.getString("global_hypothesis_id"), scope.getString("identity_topology_id"),
            scope.getJSONArray("event_hypothesis_ids").strings(), scope.getJSONArray("modal_hypothesis_ids").strings(),
            scope.getJSONArray("geometry_hypothesis_ids").strings(), scope.getJSONArray("boundary_hypothesis_ids").strings(),
            value.getJSONArray("latent_variables").objects().map { latent -> Gate8LatentSnapshot(
                latent.getString("latent_id"), latent.getString("kind"), latent.getJSONArray("owner_ids").strings(),
                latent.getString("identity_topology_id"), latent.getString("unit"), latent.getString("parameterization"),
                latent.getJSONArray("provenance_node_ids").strings(), latent.getJSONArray("dependency_group_ids").strings(),
                latent.getJSONArray("calibration_node_ids").strings(), latent.getString("anchor_status")) },
            value.getJSONArray("factors").objects().map { factor -> Gate8FactorSnapshot(
                factor.getString("factor_id"), factor.getString("kind"), factor.getString("role"), factor.getString("model_id"),
                factor.getJSONArray("latent_ids").strings(), factor.getJSONArray("coefficients").doubles(), factor.getDouble("observed_value"),
                factor.getString("unit"), factor.getDouble("variance"), factor.getBoolean("exact_constraint"),
                factor.getJSONObject("covariance_with_factor_ids").keys().asSequence().associateWith { factor.getJSONObject("covariance_with_factor_ids").getDouble(it) },
                factor.getJSONArray("source_node_ids").strings(), factor.getJSONArray("dependency_group_ids").strings(),
                factor.getJSONArray("calibration_node_ids").strings(), factor.getJSONArray("assumptions").strings()) },
            Gate8AuditSnapshot(audit.getInt("rank"), audit.getInt("nullity"), audit.getJSONArray("null_directions").arrays(),
                audit.getJSONArray("connected_components").objects().map { component -> Gate8ComponentSnapshot(
                    component.getString("component_id"), component.getJSONArray("latent_ids").strings(),
                    component.getJSONArray("factor_ids").strings(), component.getJSONArray("anchor_factor_ids").strings(),
                    component.getBoolean("has_unresolved_scale_gauge")) }, audit.getString("solver_status"),
                audit.getString("covariance_whitening_status"), audit.getJSONArray("diagnostics").strings()),
            value.getJSONArray("conflicts").objects().map { it.getString("conflict_id") }, value.getString("model_adequacy"),
            value.getJSONArray("diagnostics").strings(), scope.getString("world_hypothesis_id"), scope.getString("camera_hypothesis_id"),
            scope.getJSONArray("mechanics_hypothesis_ids").strings(), scope.getJSONArray("audiovisual_association_ids").strings(),
        )
    }
}

object GeneralizedGate8TargetCatalog {
    fun requestMass(
        input: GeneralizedMassMaterialInput, globalHypothesisId: String, targetBodyId: String,
        targetType: MassTargetType, relatedBodyId: String? = null,
    ): GeneralizedMassTargetRequest {
        val hypothesis = FrozenGate7SnapshotParser.parse(input).singleOrNull { it.id == globalHypothesisId }
            ?: throw IllegalArgumentException("MASS_TARGET_GLOBAL_HYPOTHESIS_NOT_IN_FROZEN_ROOT")
        require(hypothesis.latents.any { targetBodyId in it.owners }) { "MASS_TARGET_BODY_NOT_IN_FROZEN_HYPOTHESIS" }
        if (targetType in setOf(MassTargetType.MASS_RATIO, MassTargetType.RELATIVE_MASS, MassTargetType.MASS_ORDERING)) {
            require(relatedBodyId != null && relatedBodyId != targetBodyId && hypothesis.latents.any { relatedBodyId in it.owners }) {
                "RELATIVE_MASS_TARGET_REQUIRES_SECOND_FROZEN_BODY"
            }
        }
        val massLatents = hypothesis.latents.filter { it.kind == "MASS" && (targetBodyId in it.owners || relatedBodyId in it.owners) }
        val component = massLatents.firstOrNull()?.let { latent -> hypothesis.audit.components.singleOrNull { latent.id in it.latentIds }?.id }
        val basis = listOf(input.sourceGlobalSha256, hypothesis.id, targetBodyId, relatedBodyId ?: "", targetType.name).joinToString("|")
        return GeneralizedMassTargetRequest.verified("mass_target:${ScientificLineageDigests.sha256(basis.toByteArray()).take(24)}",
            targetBodyId, relatedBodyId, hypothesis.topology, hypothesis.id, component, targetType,
            input.sourceGlobalNodeId, input.sourceGlobalSha256, massLatents.map { it.id })
    }

    fun requestMaterial(
        input: GeneralizedMassMaterialInput, globalHypothesisId: String, targetBodyId: String,
        targetType: MaterialTargetType,
    ): GeneralizedMaterialTargetRequest {
        val hypothesis = FrozenGate7SnapshotParser.parse(input).singleOrNull { it.id == globalHypothesisId }
            ?: throw IllegalArgumentException("MATERIAL_TARGET_GLOBAL_HYPOTHESIS_NOT_IN_FROZEN_ROOT")
        require(hypothesis.latents.any { targetBodyId in it.owners }) { "MATERIAL_TARGET_BODY_NOT_IN_FROZEN_HYPOTHESIS" }
        val kinds = materialKinds(targetType)
        val latents = hypothesis.latents.filter { targetBodyId in it.owners && (it.kind in kinds || targetType == MaterialTargetType.PROPERTY_MANIFOLD) }
        val component = latents.firstOrNull()?.let { latent -> hypothesis.audit.components.singleOrNull { latent.id in it.latentIds }?.id }
        val unit = materialUnit(targetType)
        val basis = listOf(input.sourceGlobalSha256, hypothesis.id, targetBodyId, targetType.name).joinToString("|")
        return GeneralizedMaterialTargetRequest.verified("material_target:${ScientificLineageDigests.sha256(basis.toByteArray()).take(24)}",
            targetBodyId, hypothesis.topology, hypothesis.id, component, targetType, unit,
            input.sourceGlobalNodeId, input.sourceGlobalSha256, latents.map { it.id })
    }

    internal fun defaultMass(input: GeneralizedMassMaterialInput, snapshots: List<Gate8HypothesisSnapshot>): List<GeneralizedMassTargetRequest> = buildList {
        snapshots.forEach { hypothesis ->
            val bodies = hypothesis.latents.filter { it.kind == "MASS" }.flatMap { it.owners }.distinct().sorted()
            bodies.forEach { body ->
                add(requestMass(input, hypothesis.id, body, MassTargetType.ABSOLUTE_MASS))
                add(requestMass(input, hypothesis.id, body, MassTargetType.MASS_SCALE_COMPONENT))
            }
            for (left in bodies.indices) for (right in left + 1 until bodies.size) {
                add(requestMass(input, hypothesis.id, bodies[left], MassTargetType.MASS_RATIO, bodies[right]))
            }
        }
    }

    internal fun defaultMaterial(input: GeneralizedMassMaterialInput, snapshots: List<Gate8HypothesisSnapshot>): List<GeneralizedMaterialTargetRequest> = buildList {
        snapshots.forEach { hypothesis ->
            val bodies = hypothesis.latents.flatMap { it.owners }.distinct().sorted()
            bodies.forEach { body ->
                MaterialTargetType.entries.filterNot { it == MaterialTargetType.PROPERTY_VECTOR }.forEach { type ->
                    val has = hypothesis.latents.any { body in it.owners && it.kind in materialKinds(type) }
                    if (has || type == MaterialTargetType.PROPERTY_MANIFOLD && hypothesis.factors.any { factor ->
                            factor.latentIds.any { id -> hypothesis.latents.any { it.id == id && body in it.owners && it.kind in materialLatentKinds } } }) {
                        add(requestMaterial(input, hypothesis.id, body, type))
                    }
                }
            }
        }
    }
}

object GeneralizedMassMaterialInference {
    fun infer(
        input: GeneralizedMassMaterialInput,
        massTargets: List<GeneralizedMassTargetRequest>? = null,
        materialTargets: List<GeneralizedMaterialTargetRequest>? = null,
        configuration: GeneralizedMassMaterialConfiguration = GeneralizedMassMaterialConfiguration(),
    ): GeneralizedMassMaterialProduct {
        val started = System.nanoTime()
        val hypotheses = FrozenGate7SnapshotParser.parse(input)
        require(hypotheses.size <= configuration.maximumGlobalHypotheses) { "GATE8_GLOBAL_HYPOTHESIS_BOUND_EXCEEDED" }
        require(hypotheses.all { it.latents.size <= configuration.maximumLatentsPerHypothesis && it.factors.size <= configuration.maximumFactorsPerHypothesis }) {
            "GATE8_FROZEN_HYPOTHESIS_RESOURCE_BOUND_EXCEEDED"
        }
        val requestedMass = massTargets ?: GeneralizedGate8TargetCatalog.defaultMass(input, hypotheses)
        val requestedMaterial = materialTargets ?: GeneralizedGate8TargetCatalog.defaultMaterial(input, hypotheses)
        require(requestedMass.size + requestedMaterial.size <= configuration.maximumTargetResults) { "GATE8_TARGET_RESULT_BOUND_EXCEEDED" }
        val operations = (requestedMass + requestedMaterial).sumOf { request ->
            val id = when (request) { is GeneralizedMassTargetRequest -> request.globalHypothesisId; else -> (request as GeneralizedMaterialTargetRequest).globalHypothesisId }
            hypotheses.singleOrNull { it.id == id }?.factors?.size ?: 0
        }
        require(operations <= configuration.maximumTargetFactorOperations) { "GATE8_TARGET_FACTOR_OPERATION_BOUND_EXCEEDED" }
        val masses = requestedMass.map { request ->
            require(request.sourceGlobalNodeId == input.sourceGlobalNodeId && request.sourceGlobalSha256 == input.sourceGlobalSha256) { "MASS_TARGET_ROOT_MISMATCH" }
            Gate8TargetEvaluator.mass(input, hypotheses.single { it.id == request.globalHypothesisId }, request)
        }
        val materials = requestedMaterial.map { request ->
            require(request.sourceGlobalNodeId == input.sourceGlobalNodeId && request.sourceGlobalSha256 == input.sourceGlobalSha256) { "MATERIAL_TARGET_ROOT_MISMATCH" }
            Gate8TargetEvaluator.material(input, hypotheses.single { it.id == request.globalHypothesisId }, request)
        }
        val status = aggregate(masses, materials, hypotheses.size)
        val elapsed = System.nanoTime() - started
        return GeneralizedMassMaterialProduct(input.sourceGlobalNodeId, input.sourceGlobalSha256, masses, materials, status,
            listOf("ONLY_EXACT_FROZEN_GATE7_ROOT_CONSUMED", "TARGET_NULL_SPACE_AUDIT_REUSED", "NO_UPSTREAM_REFUSION_OR_SEMANTIC_PRIOR",
                "DISCRETE_GLOBAL_HYPOTHESES_REMAIN_SEPARATE", "PHYSICAL_VALIDATION_NOT_PERFORMED"),
            GeneralizedMassMaterialPerformance(hypotheses.size, masses.size, materials.size, operations,
                hypotheses.sumOf { it.latents.size * 224L + it.factors.size * 480L } + (masses.size + materials.size) * 512L, elapsed))
    }

    private fun aggregate(mass: List<GeneralizedMassTargetResult>, material: List<GeneralizedMaterialTargetResult>, hypotheses: Int): Gate8Outcome = when {
        hypotheses > 1 -> Gate8Outcome.MULTIPLE_HYPOTHESES
        mass.any { it.resultClass == MassResultClass.FACTOR_CONFLICT } || material.any { it.resultClass == MaterialResultClass.FACTOR_CONFLICT } -> Gate8Outcome.FACTOR_CONFLICT
        mass.any { it.resultClass == MassResultClass.MODEL_INADEQUATE } || material.any { it.resultClass == MaterialResultClass.MODEL_INADEQUATE } -> Gate8Outcome.MODEL_INADEQUATE
        mass.any { it.resultClass in setOf(MassResultClass.ABSOLUTE_MASS_IDENTIFIED, MassResultClass.MASS_RATIO_IDENTIFIED) } || material.any { it.resultClass == MaterialResultClass.PROPERTY_IDENTIFIED } -> Gate8Outcome.IDENTIFIED
        mass.any { it.resultClass == MassResultClass.RELATIVE_MASS_ONLY } || material.any { it.resultClass in setOf(MaterialResultClass.PROPERTY_COMBINATION_ONLY, MaterialResultClass.PROPERTY_MANIFOLD) } -> Gate8Outcome.RELATIVE_OR_COMBINATION_ONLY
        mass.isEmpty() && material.isEmpty() -> Gate8Outcome.INSUFFICIENT_DATA
        mass.all { it.resultClass == MassResultClass.REFUSED } && material.all { it.resultClass == MaterialResultClass.REFUSED } -> Gate8Outcome.REFUSED
        else -> Gate8Outcome.NOT_IDENTIFIABLE
    }
}

internal object Gate8TargetEvaluator {
    fun mass(input: GeneralizedMassMaterialInput, hypothesis: Gate8HypothesisSnapshot, request: GeneralizedMassTargetRequest): GeneralizedMassTargetResult {
        validateRequest(request.globalHypothesisId, request.identityTopologyId, hypothesis)
        val masses = hypothesis.latents.filter { it.kind == "MASS" }
        val target = masses.singleOrNull { request.targetBodyId in it.owners }
        val related = request.relatedBodyId?.let { body -> masses.singleOrNull { body in it.owners } }
        val component = target?.let { latent -> hypothesis.audit.components.singleOrNull { latent.id in it.latentIds } }
        val relevantFactors = component?.let { c -> hypothesis.factors.filter { it.id in c.factorIds } }.orEmpty()
        val anchors = relevantFactors.filter { it.role == "CALIBRATION_ANCHOR" }
        val base = lineage(input, hypothesis, request.exactLatentIds, relevantFactors, anchors, component)
        fun result(kind: MassResultClass, estimate: Gate8ScalarEstimate? = null, relative: Map<String, Double> = emptyMap(), ordering: String? = null,
            remaining: List<String> = emptyList(), identifiability: ScientificIdentifiabilityStatus = ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            diagnostics: List<String>) = GeneralizedMassTargetResult(request, kind, estimate, relative, ordering, anchors.map { it.id },
            if (anchors.isEmpty()) emptyList() else listOf("COMPATIBLE_COMPONENT_ANCHOR_PRESENT"), remaining,
            relevantFactors.flatMap { it.dependencies }.distinct(), identifiability,
            if (hypothesis.factors.any { factor -> factor.latentIds.any { it in component?.latentIds.orEmpty() } &&
                    factor.role in setOf("PRIOR", "BOUND", "REGULARIZATION") }) "PRESENT_BUT_EXCLUDED_FROM_MEASUREMENT_RANK" else "ABSENT",
            hypothesis.conflictIds, listOf("CONDITIONAL_ON_GLOBAL_HYPOTHESIS_${hypothesis.id}", "NO_SEMANTIC_OR_OBJECT_CLASS_PRIOR"), diagnostics, base)

        if (target == null || (request.relatedBodyId != null && related == null)) return result(MassResultClass.REFUSED,
            diagnostics = listOf("LEGITIMATE_TRANSLATIONAL_BODY_MASS_LATENT_ABSENT", "GENERALIZED_INERTIA_IS_NOT_BODY_MASS"))
        if (semanticShortcut(relevantFactors)) return result(MassResultClass.REFUSED, diagnostics = listOf("SEMANTIC_OR_TYPICAL_VALUE_EVIDENCE_REFUSED"))
        if (hypothesis.conflictIds.isNotEmpty() || hypothesis.audit.solverStatus == "FACTOR_CONFLICT") return result(MassResultClass.FACTOR_CONFLICT,
            diagnostics = listOf("FROZEN_GATE7_FACTOR_CONFLICT_PRESERVED", "CONFLICTING_ANCHORS_NOT_AVERAGED"))
        if ("INADEQUATE" in hypothesis.modelAdequacy.uppercase() || hypothesis.audit.diagnostics.any { "INADEQUATE" in it }) return result(MassResultClass.MODEL_INADEQUATE,
            diagnostics = listOf("FROZEN_GLOBAL_MODEL_INADEQUATE"))
        if (component == null) return result(MassResultClass.INSUFFICIENT_DATA, diagnostics = listOf("MASS_TARGET_COMPONENT_ABSENT"))
        val direction = List(hypothesis.latents.size) { index -> when (hypothesis.latents[index].id) {
            target.id -> 1.0
            related?.id -> -1.0
            else -> 0.0
        } }
        val identifiable = targetIdentified(hypothesis.audit.nullDirections, direction)
        val hasAnchorElsewhere = hypothesis.factors.any { it.role == "CALIBRATION_ANCHOR" }
        val absolute = request.targetType in setOf(MassTargetType.ABSOLUTE_MASS, MassTargetType.MASS_INTERVAL)
        if (absolute && (!identifiable || anchors.isEmpty())) {
            val kind = if (anchors.isEmpty() && hasAnchorElsewhere) MassResultClass.MASS_TARGET_DISCONNECTED_FROM_ANCHOR else MassResultClass.ABSOLUTE_MASS_NOT_IDENTIFIABLE
            return result(kind, remaining = listOf("COMMON_OR_COMPONENT_MASS_SCALE_GAUGE"), diagnostics = buildList {
                add("TARGET_DIRECTION_PROJECTS_ON_FROZEN_GLOBAL_NULL_SPACE")
                if (anchors.isEmpty()) add(if (hasAnchorElsewhere) "ANCHOR_EXISTS_ONLY_OUTSIDE_TARGET_COMPONENT" else "NO_COMPATIBLE_GAUGE_BREAKING_ANCHOR")
                add("POSITIVITY_BOUNDS_PRIORS_AND_REGULARIZATION_ARE_NOT_MEASUREMENTS")
            })
        }
        if (request.targetType in relativeMassTypes - MassTargetType.MASS_SCALE_COMPONENT && !identifiable) {
            return result(MassResultClass.MASS_TARGET_TOPOLOGY_UNRESOLVED,
                remaining = listOf("RELATIVE_TARGET_PROJECTS_ON_ONE_OR_MORE_GLOBAL_NULL_DIRECTIONS"),
                diagnostics = listOf("NUMERICAL_GAUGE_FIXING_CANNOT_CREATE_A_CROSS_COMPONENT_OR_UNCONSTRAINED_RATIO"))
        }
        val solver = TargetLinearSolver.solve(hypothesis, direction, allowNumericalNullGauge = request.targetType in relativeMassTypes)
        if (solver == null) return result(MassResultClass.INSUFFICIENT_DATA, diagnostics = listOf("TARGET_TRANSFORMATION_NUMERICAL_FAILURE_NO_VALUE_REPORTED"))
        if (request.targetType == MassTargetType.MASS_SCALE_COMPONENT) {
            val relative = masses.filter { latent -> latent.id in component.latentIds && (latent.id == target.id || targetIdentified(hypothesis.audit.nullDirections,
                List(hypothesis.latents.size) { index -> when (hypothesis.latents[index].id) { latent.id -> 1.0; target.id -> -1.0; else -> 0.0 } })) }.associate { latent ->
                latent.owners.single() to exp(solver.parameters[hypothesis.latents.indexOf(latent)] - solver.parameters[hypothesis.latents.indexOf(target)])
            }
            if (relative.size < 2) return result(MassResultClass.ABSOLUTE_MASS_NOT_IDENTIFIABLE,
                remaining = listOf("NO_NONTRIVIAL_IDENTIFIED_RELATIVE_MASS_DIRECTION_IN_COMPONENT"),
                diagnostics = listOf("POSITIVITY_OR_NUMERICAL_NORMALIZATION_IS_NOT_A_RELATIVE_MEASUREMENT"))
            return result(MassResultClass.RELATIVE_MASS_ONLY, relative = relative, remaining = listOf("ARBITRARY_COMMON_POSITIVE_SCALE"),
                identifiability = ScientificIdentifiabilityStatus.IDENTIFIABLE,
                diagnostics = listOf("GAUGE_INVARIANT_COMPONENT_RATIOS", "NUMERICAL_NULL_GAUGE_EXCLUDED_FROM_PRODUCT_ABSOLUTE_MASS"))
        }
        val estimate = physicalEstimate(solver.targetValue, solver.targetStandardDeviation,
            if (absolute) "kilogram" else "dimensionless", logPositive = true, solver.uncertaintyTreatment)
        if (absolute) return result(MassResultClass.ABSOLUTE_MASS_IDENTIFIED, estimate, identifiability = ScientificIdentifiabilityStatus.IDENTIFIABLE,
            diagnostics = listOf("TARGET_DIRECTION_CLEAR_OF_ALL_FROZEN_NULL_DIRECTIONS", "ANCHOR_IN_SAME_CONNECTED_COMPONENT", "ANCHOR_UNCERTAINTY_PROPAGATED"))
        val ordering = if (request.targetType == MassTargetType.MASS_ORDERING) ordering(request.targetBodyId, request.relatedBodyId!!, solver.targetValue, solver.targetStandardDeviation) else null
        return result(if (request.targetType == MassTargetType.MASS_ORDERING) MassResultClass.MASS_ORDERING_ONLY else MassResultClass.MASS_RATIO_IDENTIFIED,
            estimate, ordering = ordering, remaining = if (component.unresolvedScaleGauge) listOf("ARBITRARY_COMMON_POSITIVE_SCALE") else emptyList(),
            identifiability = ScientificIdentifiabilityStatus.IDENTIFIABLE,
            diagnostics = listOf("GAUGE_INVARIANT_RELATIVE_MASS_TARGET", "NUMERICAL_NULL_GAUGE_EXCLUDED_FROM_ABSOLUTE_MASS"))
    }

    fun material(input: GeneralizedMassMaterialInput, hypothesis: Gate8HypothesisSnapshot, request: GeneralizedMaterialTargetRequest): GeneralizedMaterialTargetResult {
        validateRequest(request.globalHypothesisId, request.identityTopologyId, hypothesis)
        val targetKinds = materialKinds(request.targetType)
        val target = hypothesis.latents.singleOrNull { request.targetBodyId in it.owners && it.kind in targetKinds }
        val component = target?.let { latent -> hypothesis.audit.components.singleOrNull { latent.id in it.latentIds } }
        val relevant = component?.let { c -> hypothesis.factors.filter { it.id in c.factorIds } }.orEmpty()
        val anchors = relevant.filter { it.role == "CALIBRATION_ANCHOR" }
        val lineage = lineage(input, hypothesis, request.exactLatentIds, relevant, anchors, component)
        fun result(kind: MaterialResultClass, estimate: Gate8ScalarEstimate? = null, manifolds: List<Gate8PropertyManifold> = emptyList(),
            identifiability: ScientificIdentifiabilityStatus = ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE,
            diagnostics: List<String>) = GeneralizedMaterialTargetResult(request, kind, estimate, manifolds,
            hypothesis.boundaryIds.map { "BOUNDARY:$it" } + hypothesis.modalIds.map { "MODE_OR_INDEX:$it" } + hypothesis.geometryIds.map { "GEOMETRY:$it" },
            identifiability, hypothesis.conflictIds, listOf("CONTINUOUS_PHYSICAL_PROPERTY_FIRST", "NO_SEMANTIC_MATERIAL_LABEL_OR_PRIOR"), diagnostics, lineage)

        if (semanticShortcut(hypothesis.factors)) return result(MaterialResultClass.REFUSED, diagnostics = listOf("SEMANTIC_MATERIAL_OR_TYPICAL_PROPERTY_SHORTCUT_REFUSED"))
        if (hypothesis.conflictIds.isNotEmpty() || hypothesis.audit.solverStatus == "FACTOR_CONFLICT") return result(MaterialResultClass.FACTOR_CONFLICT,
            diagnostics = listOf("FROZEN_GATE7_FACTOR_CONFLICT_PRESERVED", "INCOMPATIBLE_PROPERTY_CONSTRAINTS_NOT_AVERAGED"))
        if ("INADEQUATE" in hypothesis.modelAdequacy.uppercase() || hypothesis.audit.diagnostics.any { "INADEQUATE" in it }) return result(MaterialResultClass.MODEL_INADEQUATE,
            diagnostics = listOf("FROZEN_GLOBAL_OR_STRUCTURAL_MODEL_INADEQUATE"))
        if (target == null) {
            val manifolds = manifolds(hypothesis, request.targetBodyId, null)
            return result(if (manifolds.isEmpty()) MaterialResultClass.REFUSED else MaterialResultClass.PROPERTY_MANIFOLD, manifolds = manifolds,
                diagnostics = if (manifolds.isEmpty()) listOf("REQUESTED_MATERIAL_LATENT_NOT_REPRESENTED_BY_FROZEN_GATE7") else listOf("ONLY_PROPERTY_COMBINATION_IS_REPRESENTED"))
        }
        if (request.targetType == MaterialTargetType.DENSITY) {
            val hasMass = component?.latentIds?.any { id -> hypothesis.latents.any { it.id == id && it.kind == "MASS" } } == true
            val hasMetricVolume = component?.latentIds?.any { id -> hypothesis.latents.any { it.id == id && it.kind == "GEOMETRY_VOLUME" && it.unit in setOf("cubic_metre", "m^3") } } == true
            if (!hasMass || !hasMetricVolume) return result(MaterialResultClass.PROPERTY_NOT_IDENTIFIABLE,
                manifolds = manifolds(hypothesis, request.targetBodyId, target.id),
                diagnostics = listOf("DENSITY_REQUIRES_JOINT_MASS_AND_METRIC_VOLUME_IN_SAME_COMPONENT", "RELATIVE_OR_INCOMPLETE_GEOMETRY_NOT_PROMOTED_TO_VOLUME"))
        }
        if (request.targetType == MaterialTargetType.LOSS_PARAMETER && relevant.none { factor ->
                "INTRINSIC_MATERIAL" in factor.model.uppercase() || factor.assumptions.any { "INTRINSIC_MATERIAL" in it.uppercase() } }) {
            return result(MaterialResultClass.PROPERTY_NOT_IDENTIFIABLE,
                diagnostics = listOf("EFFECTIVE_MODAL_OR_ACOUSTIC_DECAY_IS_NOT_INTRINSIC_MATERIAL_LOSS"))
        }
        val direction = List(hypothesis.latents.size) { if (hypothesis.latents[it].id == target.id) 1.0 else 0.0 }
        val identified = targetIdentified(hypothesis.audit.nullDirections, direction)
        if (!identified) {
            val manifolds = manifolds(hypothesis, request.targetBodyId, target.id)
            return result(if (manifolds.isEmpty()) MaterialResultClass.PROPERTY_NOT_IDENTIFIABLE else MaterialResultClass.PROPERTY_MANIFOLD,
                manifolds = manifolds, diagnostics = listOf("TARGET_DIRECTION_PROJECTS_ON_FROZEN_GLOBAL_NULL_SPACE",
                    "PHYSICAL_FEASIBILITY_DOES_NOT_CREATE_IDENTIFIABILITY", "CONSTRAINED_COMBINATION_RETAINED_WHERE_AVAILABLE"))
        }
        val solved = TargetLinearSolver.solve(hypothesis, direction, allowNumericalNullGauge = false)
            ?: return result(MaterialResultClass.INSUFFICIENT_DATA, diagnostics = listOf("TARGET_TRANSFORMATION_NUMERICAL_FAILURE_NO_VALUE_REPORTED"))
        val logPositive = target.parameterization == "LOG_POSITIVE"
        val estimate = physicalEstimate(solved.targetValue, solved.targetStandardDeviation, request.unit, logPositive, solved.uncertaintyTreatment)
        val kind = when {
            hypothesis.boundaryIds.isNotEmpty() -> MaterialResultClass.BOUNDARY_CONDITIONAL_PROPERTY
            hypothesis.modalIds.isNotEmpty() && request.targetType in elasticTargets -> MaterialResultClass.MODE_INDEX_CONDITIONAL_PROPERTY
            else -> MaterialResultClass.PROPERTY_IDENTIFIED
        }
        return result(kind, estimate, identifiability = ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
            diagnostics = listOf("TARGET_DIRECTION_CLEAR_OF_FROZEN_NULL_SPACE", "NONLINEAR_PHYSICAL_COORDINATE_TRANSFORM_AUDITED",
                "RESULT_REMAINS_CONDITIONAL_ON_EXACT_GLOBAL_STRUCTURAL_SCOPE"))
    }

    private fun validateRequest(id: String, topology: String, hypothesis: Gate8HypothesisSnapshot) {
        require(id == hypothesis.id && topology == hypothesis.topology) { "GATE8_TARGET_TOPOLOGY_OR_HYPOTHESIS_MISMATCH" }
    }

    private fun lineage(input: GeneralizedMassMaterialInput, hypothesis: Gate8HypothesisSnapshot, latents: List<String>,
        factors: List<Gate8FactorSnapshot>, anchors: List<Gate8FactorSnapshot>, component: Gate8ComponentSnapshot?): Gate8TargetLineage {
        val dependencies = factors.flatMap { it.dependencies }.distinct().sorted()
        val basis = JSONObject().put("root", input.sourceGlobalSha256).put("hypothesis", hypothesis.id).put("latents", latents.sorted())
            .put("factors", factors.map { it.id }.sorted()).put("anchors", anchors.map { it.id }.sorted())
            .put("component", component?.id ?: JSONObject.NULL).put("topology", hypothesis.topology)
            .put("algorithm", GENERALIZED_MASS_MATERIAL_ALGORITHM_ID).put("version", GENERALIZED_MASS_MATERIAL_ALGORITHM_VERSION).toString()
        return Gate8TargetLineage(input.sourceGlobalNodeId, input.sourceGlobalSha256, hypothesis.id, latents,
            factors.map { it.id }, anchors.map { it.id }, component?.id, hypothesis.topology,
            hypothesis.geometryIds + hypothesis.boundaryIds + hypothesis.modalIds, dependencies,
            hypothesis.worldId, hypothesis.cameraId, hypothesis.eventIds, hypothesis.mechanicsIds, hypothesis.audiovisualIds,
            hypothesis.modalIds, hypothesis.geometryIds, hypothesis.boundaryIds,
            derivationSha256 = ScientificLineageDigests.sha256(basis.toByteArray()))
    }

    private fun manifolds(hypothesis: Gate8HypothesisSnapshot, body: String, targetId: String?): List<Gate8PropertyManifold> =
        hypothesis.factors.filter { factor -> factor.latentIds.size > 1 && factor.latentIds.any { id ->
            hypothesis.latents.any { latent -> latent.id == id && body in latent.owners && (targetId == null || id == targetId || latent.kind in materialLatentKinds) }
        } }.map { factor -> Gate8PropertyManifold(factor.latentIds.zip(factor.coefficients).joinToString(" + ") { "${it.second}*log(${it.first})" } + " = ${factor.observed}",
            factor.latentIds, factor.coefficients, factor.observed, if (factor.variance > 0.0) sqrt(factor.variance) else 0.0,
            "POSITIVE_PHYSICAL_DOMAIN_CONDITIONAL_ON_FROZEN_MODEL", hypothesis.audit.nullDirections.mapIndexed { index, _ -> "GLOBAL_NULL_DIRECTION_$index" },
            factor.assumptions + "NO_ARBITRARY_MANIFOLD_COORDINATE_REPORTED") }

    private fun ordering(left: String, right: String, logRatio: Double, sd: Double?): String = when {
        sd == null -> "ORDERING_NOT_IDENTIFIABLE_WITHOUT_QUANTITATIVE_UNCERTAINTY"
        logRatio - 1.96 * sd > 0.0 -> "$left>$right"
        logRatio + 1.96 * sd < 0.0 -> "$left<$right"
        else -> "ORDERING_NOT_IDENTIFIABLE_INTERVAL_INCLUDES_EQUAL_MASS"
    }
}

private data class TargetSolve(
    val parameters: DoubleArray, val targetValue: Double, val targetStandardDeviation: Double?, val uncertaintyTreatment: String,
)

private object TargetLinearSolver {
    fun solve(hypothesis: Gate8HypothesisSnapshot, target: List<Double>, allowNumericalNullGauge: Boolean): TargetSolve? {
        val measurementRoles = setOf("MEASUREMENT", "DERIVED_MEASUREMENT", "CALIBRATION_ANCHOR")
        val factors = hypothesis.factors.filter { it.role in measurementRoles }
        if (factors.isEmpty() || target.size != hypothesis.latents.size) return null
        val design = factors.map { factor -> DoubleArray(hypothesis.latents.size) { column ->
            factor.latentIds.indexOf(hypothesis.latents[column].id).let { if (it < 0) 0.0 else factor.coefficients[it] }
        } }.toTypedArray()
        val observed = factors.map { it.observed }.toDoubleArray()
        val covariance = Array(factors.size) { row -> DoubleArray(factors.size) { column -> when {
            row == column -> factors[row].variance
            factors[column].id in factors[row].covarianceWith -> factors[row].covarianceWith.getValue(factors[column].id)
            factors[row].id in factors[column].covarianceWith -> factors[column].covarianceWith.getValue(factors[row].id)
            else -> 0.0
        } } }
        val whitened = whiten(design, observed, covariance) ?: return null
        val gauges = if (allowNumericalNullGauge) hypothesis.audit.nullDirections.map(List<Double>::toDoubleArray).toTypedArray() else emptyArray()
        val exactA = whitened.exactDesign + gauges
        val exactY = whitened.exactObservation + DoubleArray(gauges.size)
        val solved = constrainedLeastSquares(whitened.noisyDesign, whitened.noisyObservation, exactA, exactY) ?: return null
        val targetValue = target.indices.sumOf { target[it] * solved.parameters[it] }
        val variance = solved.covariance?.let { cov -> target.indices.sumOf { i -> target.indices.sumOf { j -> target[i] * cov[i][j] * target[j] } } }
        return TargetSolve(solved.parameters, targetValue, variance?.coerceAtLeast(0.0)?.let(::sqrt), when {
            hypothesis.audit.solverStatus == "MISSING_CROSS_COVARIANCE" -> "WITHHELD_MISSING_CROSS_COVARIANCE"
            whitened.exactDesign.isNotEmpty() -> "JOINT_COVARIANCE_WITH_EXACT_SUBSPACE_NO_JITTER"
            else -> "JOINT_COVARIANCE_LINEAR_LOG_TARGET"
        }).let { if (hypothesis.audit.solverStatus == "MISSING_CROSS_COVARIANCE") it.copy(targetStandardDeviation = null) else it }
    }

    private data class Whitened(val noisyDesign: Array<DoubleArray>, val noisyObservation: DoubleArray,
        val exactDesign: Array<DoubleArray>, val exactObservation: DoubleArray)

    private fun whiten(a: Array<DoubleArray>, y: DoubleArray, covariance: Array<DoubleArray>): Whitened? {
        val eigen = symmetricEigen(covariance)
        if (!eigen.converged || eigen.values.any { !it.isFinite() }) return null
        val largest = eigen.values.maxOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val tolerance = max(1, covariance.size) * Math.ulp(1.0) * max(1.0, largest)
        if (eigen.values.any { it < -tolerance }) return null
        val positive = eigen.values.indices.filter { eigen.values[it] > tolerance }
        val exact = eigen.values.indices.filterNot(positive::contains)
        fun row(mode: Int) = DoubleArray(a.first().size) { column -> a.indices.sumOf { r -> eigen.vectors[r][mode] * a[r][column] } }
        fun value(mode: Int) = y.indices.sumOf { r -> eigen.vectors[r][mode] * y[r] }
        return Whitened(positive.map { mode -> row(mode).map { it / sqrt(eigen.values[mode]) }.toDoubleArray() }.toTypedArray(),
            positive.map { value(it) / sqrt(eigen.values[it]) }.toDoubleArray(), exact.map(::row).toTypedArray(), exact.map(::value).toDoubleArray())
    }

    private data class Solved(val parameters: DoubleArray, val covariance: Array<DoubleArray>?)

    private fun constrainedLeastSquares(a: Array<DoubleArray>, y: DoubleArray, c: Array<DoubleArray>, d: DoubleArray): Solved? {
        val p = a.firstOrNull()?.size ?: c.firstOrNull()?.size ?: return null
        val size = p + c.size
        val matrix = Array(size) { DoubleArray(size) }
        val rhs = DoubleArray(size)
        for (row in a.indices) for (i in 0 until p) {
            rhs[i] += a[row][i] * y[row]
            for (j in 0 until p) matrix[i][j] += a[row][i] * a[row][j]
        }
        for (row in c.indices) for (i in 0 until p) {
            matrix[i][p + row] = c[row][i]; matrix[p + row][i] = c[row][i]; rhs[p + row] = d[row]
        }
        val parameters = solve(matrix, rhs)?.copyOfRange(0, p) ?: return null
        val inverseColumns = (0 until size).map { column -> solve(matrix, DoubleArray(size) { if (it == column) 1.0 else 0.0 }) ?: return Solved(parameters, null) }
        val covariance = Array(p) { row -> DoubleArray(p) { column -> inverseColumns[column][row] } }
        return Solved(parameters, covariance)
    }

    private fun solve(input: Array<DoubleArray>, rhsInput: DoubleArray): DoubleArray? {
        if (input.isEmpty() || input.any { it.size != input.size } || rhsInput.size != input.size) return null
        val a = Array(input.size) { input[it].copyOf() }; val b = rhsInput.copyOf()
        val tolerance = input.size * Math.ulp(1.0) * max(1.0, a.maxOf { row -> row.maxOf(::abs) })
        for (column in a.indices) {
            val pivot = (column until a.size).maxByOrNull { abs(a[it][column]) } ?: return null
            if (abs(a[pivot][column]) <= tolerance) return null
            val temp = a[column]; a[column] = a[pivot]; a[pivot] = temp
            val tb = b[column]; b[column] = b[pivot]; b[pivot] = tb
            val divisor = a[column][column]
            for (j in column until a.size) a[column][j] /= divisor
            b[column] /= divisor
            for (row in a.indices) if (row != column) {
                val multiplier = a[row][column]
                for (j in column until a.size) a[row][j] -= multiplier * a[column][j]
                b[row] -= multiplier * b[column]
            }
        }
        return b.takeIf { it.all(Double::isFinite) }
    }
}

private fun targetIdentified(nullDirections: List<List<Double>>, target: List<Double>): Boolean =
    nullDirections.all { direction -> abs(direction.indices.sumOf { direction[it] * target[it] }) <= 1e-8 }

private fun physicalEstimate(logValue: Double, logSd: Double?, unit: String, logPositive: Boolean, treatment: String): Gate8ScalarEstimate {
    val value = if (logPositive) exp(logValue) else logValue
    val standard = logSd?.let { if (logPositive) value * it else it }
    val interval = logSd?.let { sd -> if (logPositive) exp(logValue - 1.96 * sd)..exp(logValue + 1.96 * sd) else (logValue - 1.96 * sd)..(logValue + 1.96 * sd) }
    return Gate8ScalarEstimate(value, unit, standard, interval, if (logPositive) "LOG_POSITIVE_TO_PHYSICAL" else "LINEAR", treatment)
}

private val relativeMassTypes = setOf(MassTargetType.RELATIVE_MASS, MassTargetType.MASS_RATIO, MassTargetType.MASS_ORDERING, MassTargetType.MASS_SCALE_COMPONENT)
private val elasticTargets = setOf(MaterialTargetType.YOUNGS_MODULUS, MaterialTargetType.SHEAR_MODULUS, MaterialTargetType.BULK_MODULUS,
    MaterialTargetType.POISSON_RATIO, MaterialTargetType.EFFECTIVE_STIFFNESS, MaterialTargetType.ANISOTROPY_PARAMETER)
private val materialLatentKinds = setOf("DENSITY", "ELASTIC_MODULUS", "SHEAR_MODULUS", "BULK_MODULUS", "POISSON_RATIO",
    "LOSS_PARAMETER", "EFFECTIVE_STIFFNESS", "ANISOTROPY_PARAMETER", "GENERALIZED_STIFFNESS")

private fun materialKinds(type: MaterialTargetType): Set<String> = when (type) {
    MaterialTargetType.DENSITY -> setOf("DENSITY")
    MaterialTargetType.YOUNGS_MODULUS -> setOf("ELASTIC_MODULUS")
    MaterialTargetType.SHEAR_MODULUS -> setOf("SHEAR_MODULUS")
    MaterialTargetType.BULK_MODULUS -> setOf("BULK_MODULUS")
    MaterialTargetType.POISSON_RATIO -> setOf("POISSON_RATIO")
    MaterialTargetType.LOSS_PARAMETER -> setOf("LOSS_PARAMETER")
    MaterialTargetType.EFFECTIVE_STIFFNESS -> setOf("EFFECTIVE_STIFFNESS", "GENERALIZED_STIFFNESS")
    MaterialTargetType.ANISOTROPY_PARAMETER -> setOf("ANISOTROPY_PARAMETER")
    MaterialTargetType.PROPERTY_VECTOR, MaterialTargetType.PROPERTY_MANIFOLD -> materialLatentKinds
}

private fun materialUnit(type: MaterialTargetType): String = when (type) {
    MaterialTargetType.DENSITY -> "kilogram_per_cubic_metre"
    MaterialTargetType.YOUNGS_MODULUS, MaterialTargetType.SHEAR_MODULUS, MaterialTargetType.BULK_MODULUS,
    MaterialTargetType.EFFECTIVE_STIFFNESS -> "pascal_or_model_specific"
    MaterialTargetType.POISSON_RATIO, MaterialTargetType.LOSS_PARAMETER, MaterialTargetType.ANISOTROPY_PARAMETER,
    MaterialTargetType.PROPERTY_VECTOR, MaterialTargetType.PROPERTY_MANIFOLD -> "dimensionless_or_model_specific"
}

private fun semanticShortcut(factors: List<Gate8FactorSnapshot>): Boolean = factors.any { factor ->
    val text = (factor.model + " " + factor.assumptions.joinToString(" ")).uppercase()
    listOf("SEMANTIC_MATERIAL", "OBJECT_CLASS", "TYPICAL_DENSITY", "TYPICAL_MASS", "TYPICAL_MODULUS").any { it in text }
}

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.strings() = (0 until length()).map { getString(it) }
private fun JSONArray.doubles() = (0 until length()).map { getDouble(it) }
private fun JSONArray.arrays() = (0 until length()).map { getJSONArray(it).doubles() }
