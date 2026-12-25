package org.framechanics.app.gate7.global

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.identifiability.CorrelatedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.CorrelatedSensitivityBlock
import org.framechanics.app.identifiability.LinearizedIdentifiabilityAnalyzer
import org.framechanics.app.identifiability.LinearizedParameter
import org.framechanics.app.identifiability.LinearizedTarget
import org.framechanics.app.identifiability.ScientificIdentifiabilityStatus
import org.framechanics.app.identifiability.SensitivityObservation
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.uncertainty.UncertaintyScope
import org.json.JSONArray
import org.json.JSONObject

internal object GlobalSystemAnalyzer {
    fun analyze(latents: List<GlobalLatentVariable>, factors: List<GlobalFactor>, adequate: Boolean = true): Triple<GlobalDependencyGraph, GlobalIdentifiabilityAudit, List<GlobalFactorConflict>> {
        require(latents.map { it.latentId }.distinct().size == latents.size) { "DUPLICATE_LATENT_ID" }
        require(factors.flatMap { it.latentIds }.all { id -> latents.any { it.latentId == id } }) { "FACTOR_REFERENCES_UNKNOWN_LATENT" }
        val duplicateIds = duplicateFactorIds(factors)
        val dependencyEdges = factors.flatMap { it.dependencyGroupIds }.distinct().sorted().map { dependency ->
            val members = factors.filter { dependency in it.dependencyGroupIds }
            val crossKnown = members.size < 2 || allCrossCovariancesKnown(members)
            GlobalDependencyEdge(dependency, members.map { it.factorId }, members.flatMap { it.sourceNodeIds }.distinct(), members.size > 1,
                crossKnown, if (members.size < 2) "SINGLE_FACTOR_DEPENDENCY" else if (crossKnown) "JOINT_COVARIANCE_BLOCK" else "PRESERVED_UNCOMBINED_MISSING_CROSS_COVARIANCE")
        }
        val graph = GlobalDependencyGraph(latents.map { it.latentId }, factors.map { it.factorId },
            factors.associate { it.factorId to it.latentIds }, dependencyEdges, duplicateIds,
            factors.all { it.sourceNodeIds.isNotEmpty() && it.dependencyGroupIds.isNotEmpty() }, buildList {
                add("COMPLETE_FACTOR_LATENT_INCIDENCE_RECORDED")
                add("RAW_EVIDENCE_DEPENDENCY_OVERLAP_RECORDED")
                if (duplicateIds.isNotEmpty()) add("DUPLICATE_FACTOR_REFUSED")
                if (dependencyEdges.any { it.rawEvidenceOverlap && !it.crossCovarianceKnown }) add("UNKNOWN_CROSS_COVARIANCE_NOT_DIAGONALIZED")
            })
        val conflicts = exactConflicts(factors, latents)
        val measurementFactors = factors.filter { it.role in setOf(GlobalFactorRole.MEASUREMENT, GlobalFactorRole.DERIVED_MEASUREMENT, GlobalFactorRole.CALIBRATION_ANCHOR) }
        val components = connectedComponents(latents, measurementFactors)
        val unknownCross = dependencyEdges.any { it.rawEvidenceOverlap && !it.crossCovarianceKnown }
        val audit = when {
            duplicateIds.isNotEmpty() -> emptyAudit(latents, components, GlobalSolverStatus.INVALID, "DUPLICATE_FACTOR_SYSTEM_REFUSED")
            conflicts.isNotEmpty() -> emptyAudit(latents, components, GlobalSolverStatus.FACTOR_CONFLICT, "INCONSISTENT_EXACT_CONSTRAINT_SYSTEM")
            measurementFactors.isEmpty() -> emptyAudit(latents, components, GlobalSolverStatus.INSUFFICIENT_DATA, "NO_MEASUREMENT_OR_ANCHOR_FACTORS")
            unknownCross -> structuralAuditWithUnknownCovariance(latents, measurementFactors, components)
            else -> correlatedAudit(latents, measurementFactors, components)
        }
        return Triple(graph, audit.copy(diagnostics = audit.diagnostics + if (adequate) emptyList() else listOf("UPSTREAM_OR_GLOBAL_MODEL_INADEQUATE")), conflicts)
    }

    private fun correlatedAudit(latents: List<GlobalLatentVariable>, factors: List<GlobalFactor>, components: List<GlobalConnectedComponent>): GlobalIdentifiabilityAudit {
        val parameters = latents.map { LinearizedParameter(it.latentId, 1.0) }
        val rows = factors.map { factor -> latents.map { latent -> factor.latentIds.indexOf(latent.latentId).let { if (it < 0) 0.0 else factor.coefficients[it] } } }
        val covariance = List(factors.size) { row -> List(factors.size) { column ->
            when {
                row == column -> factors[row].variance
                factors[column].factorId in factors[row].covarianceWithFactorIds -> factors[row].covarianceWithFactorIds.getValue(factors[column].factorId)
                factors[row].factorId in factors[column].covarianceWithFactorIds -> factors[column].covarianceWithFactorIds.getValue(factors[row].factorId)
                else -> 0.0
            }
        } }
        val targets = factors.map { factor -> LinearizedTarget("combination:${factor.factorId}", rows[factors.indexOf(factor)], 1.0, null) }
        val result = CorrelatedIdentifiabilityAnalyzer().analyze(parameters, CorrelatedSensitivityBlock(
            "global_joint_covariance", factors.map { it.factorId }, factors.map { it.unit }, List(factors.size) { 1.0 }, rows,
            covariance, UncertaintyScope("global_factor_system", latents.flatMap { it.ownerIds }.distinct(),
                factors.flatMap { it.scope.eventHypothesisIds }.distinct(), "global_factor_coordinates", null),
            factors.flatMap { it.dependencyGroupIds }.distinct(), factors.flatMap { it.sourceNodeIds }.distinct(),
        ), targets)
        val analysis = result.analysis
        return GlobalIdentifiabilityAudit(analysis.rank, analysis.nullity, analysis.nullDirections.map { it.dimensionlessComponents },
            analysis.constrainedConditionNumber, result.whiteningStatus.name, result.covarianceEigenvaluesDimensionless,
            result.exactConstraintRankContribution, components.map { component -> component.copy(hasUnresolvedScaleGauge =
                component.latentIds.any { id -> analysis.nullDirections.any { direction -> abs(direction.dimensionlessComponents[latents.indexOfFirst { it.latentId == id }]) > 1e-10 } }) },
            factors.mapIndexed { index, factor ->
                val target = analysis.targets.getOrNull(index)
                GlobalIdentifiedCombination("combination:${factor.factorId}", factor.latentIds, factor.coefficients,
                    factor.observedValue, target?.normalizedStandardDeviation, GlobalParameterization.LOG_POSITIVE,
                    target?.status ?: ScientificIdentifiabilityStatus.INSUFFICIENT_DATA,
                    listOf("CONDITIONAL_ON_GLOBAL_DISCRETE_HYPOTHESIS", "NOT_A_PRODUCT_LEVEL_PHYSICAL_ESTIMATE"))
            }, when {
                result.whiteningStatus.name == "SEMIDEFINITE_WITH_EXACT_SUBSPACE" -> GlobalSolverStatus.EXACT_CONSTRAINT_SYSTEM
                factors.any { it.covarianceWithFactorIds.isNotEmpty() } -> GlobalSolverStatus.CORRELATED_SYSTEM
                else -> GlobalSolverStatus.SOLVED_CONDITIONAL_SYSTEM
            }, result.diagnostics + analysis.diagnostics)
    }

    private fun structuralAuditWithUnknownCovariance(latents: List<GlobalLatentVariable>, factors: List<GlobalFactor>, components: List<GlobalConnectedComponent>): GlobalIdentifiabilityAudit {
        val rows = factors.map { factor -> latents.map { latent -> factor.latentIds.indexOf(latent.latentId).let { if (it < 0) 0.0 else factor.coefficients[it] } } }
        val raw = LinearizedIdentifiabilityAnalyzer().analyze(latents.map { LinearizedParameter(it.latentId, 1.0) },
            rows.mapIndexed { index, row -> SensitivityObservation(factors[index].factorId, 1.0, row) },
            factors.mapIndexed { index, factor -> LinearizedTarget("combination:${factor.factorId}", rows[index], 1.0, null) })
        return GlobalIdentifiabilityAudit(raw.rank, raw.nullity, raw.nullDirections.map { it.dimensionlessComponents }, raw.constrainedConditionNumber,
            "CROSS_COVARIANCE_UNKNOWN_STRUCTURAL_RANK_ONLY", emptyList(), 0,
            components.map { component -> component.copy(hasUnresolvedScaleGauge = component.latentIds.any { id ->
                raw.nullDirections.any { direction -> abs(direction.dimensionlessComponents[latents.indexOfFirst { it.latentId == id }]) > 1e-10 }
            }) }, factors.mapIndexed { index, factor -> GlobalIdentifiedCombination("combination:${factor.factorId}", factor.latentIds,
                factor.coefficients, factor.observedValue, null, GlobalParameterization.LOG_POSITIVE,
                raw.targets.getOrNull(index)?.status ?: ScientificIdentifiabilityStatus.INSUFFICIENT_DATA,
                listOf("STRUCTURAL_COMBINATION_ONLY", "CONTINUOUS_UNCERTAINTY_WITHHELD_MISSING_CROSS_COVARIANCE")) },
            GlobalSolverStatus.MISSING_CROSS_COVARIANCE,
            raw.diagnostics + listOf("OVERLAPPING_RAW_EVIDENCE_RETAINED_BUT_NOT_COMBINED", "NO_INDEPENDENCE_ASSUMPTION_OR_COVARIANCE_DIAGONALIZATION"))
    }

    private fun emptyAudit(latents: List<GlobalLatentVariable>, components: List<GlobalConnectedComponent>, status: GlobalSolverStatus, reason: String) =
        GlobalIdentifiabilityAudit(0, latents.size, List(latents.size) { index -> List(latents.size) { if (it == index) 1.0 else 0.0 } },
            null, "NOT_EXECUTED", emptyList(), 0, components.map { it.copy(hasUnresolvedScaleGauge = it.latentIds.isNotEmpty()) },
            emptyList(), status, listOf(reason))

    private fun duplicateFactorIds(factors: List<GlobalFactor>): List<String> {
        val seen = mutableMapOf<String, String>()
        return buildList { factors.forEach { factor ->
            val key = listOf(factor.kind.name, factor.modelId, factor.latentIds.joinToString(","), factor.coefficients.joinToString(","),
                factor.observedValue.toString(), factor.sourceNodeIds.sorted().joinToString(","), factor.dependencyGroupIds.sorted().joinToString(",")).joinToString("|")
            val first = seen.putIfAbsent(key, factor.factorId)
            if (first != null) { add(first); add(factor.factorId) }
        } }.distinct()
    }

    private fun allCrossCovariancesKnown(factors: List<GlobalFactor>): Boolean = factors.indices.all { left ->
        factors.indices.all { right -> left == right || factors[right].factorId in factors[left].covarianceWithFactorIds || factors[left].factorId in factors[right].covarianceWithFactorIds }
    }

    private fun exactConflicts(factors: List<GlobalFactor>, latents: List<GlobalLatentVariable>): List<GlobalFactorConflict> {
        val exact = factors.filter { it.exactConstraint }
        if (exact.size < 2) return emptyList()
        val matrix = exact.map { factor -> latents.map { latent -> factor.latentIds.indexOf(latent.latentId).let { if (it < 0) 0.0 else factor.coefficients[it] } } }
        val baseRank = numericalRank(matrix)
        val augmentedRank = numericalRank(matrix.mapIndexed { index, row -> row + exact[index].observedValue })
        return if (augmentedRank > baseRank) listOf(GlobalFactorConflict("exact_constraint_conflict", exact.map { it.factorId },
            "INCONSISTENT_EXACT_CONSTRAINTS", null, listOf("AUGMENTED_RANK_EXCEEDS_FACTOR_RANK", "NO_JITTER_OR_LEAST_SQUARES_COMPROMISE"))) else emptyList()
    }

    private fun numericalRank(rows: List<List<Double>>): Int {
        if (rows.isEmpty()) return 0
        val a = Array(rows.size) { rows[it].toDoubleArray() }
        var rank = 0
        var column = 0
        val tolerance = max(a.size, a[0].size) * Math.ulp(1.0) * max(1.0, a.maxOf { row -> row.maxOf(::abs) })
        while (rank < a.size && column < a[0].size) {
            val pivot = (rank until a.size).maxByOrNull { abs(a[it][column]) }!!
            if (abs(a[pivot][column]) <= tolerance) { column++; continue }
            val swap = a[rank]; a[rank] = a[pivot]; a[pivot] = swap
            val value = a[rank][column]
            for (j in column until a[0].size) a[rank][j] /= value
            for (i in a.indices) if (i != rank) {
                val multiplier = a[i][column]
                for (j in column until a[0].size) a[i][j] -= multiplier * a[rank][j]
            }
            rank++; column++
        }
        return rank
    }

    private fun connectedComponents(latents: List<GlobalLatentVariable>, factors: List<GlobalFactor>): List<GlobalConnectedComponent> {
        val neighbors = latents.associate { it.latentId to mutableSetOf<String>() }
        factors.forEach { factor -> factor.latentIds.forEach { left -> factor.latentIds.filterNot { it == left }.forEach { neighbors.getValue(left).add(it) } } }
        val unvisited = latents.map { it.latentId }.toMutableSet()
        return buildList {
            while (unvisited.isNotEmpty()) {
                val seed = unvisited.minOrNull()!!
                val pending = ArrayDeque<String>().apply { add(seed) }
                val members = mutableSetOf<String>()
                while (pending.isNotEmpty()) { val current = pending.removeFirst(); if (members.add(current)) neighbors.getValue(current).sorted().forEach { if (it !in members) pending.add(it) } }
                unvisited.removeAll(members)
                val memberFactors = factors.filter { factor -> factor.latentIds.any { it in members } }
                add(GlobalConnectedComponent("component:${members.sorted().joinToString("+")}", members.sorted(), memberFactors.map { it.factorId },
                    memberFactors.filter { it.role == GlobalFactorRole.CALIBRATION_ANCHOR }.map { it.factorId }, false))
            }
        }
    }
}

object GeneralizedGlobalInference {
    fun infer(input: GeneralizedSharedLatentInput, configuration: GeneralizedGlobalConfiguration = GeneralizedGlobalConfiguration()): GeneralizedGlobalProduct {
        val started = System.nanoTime()
        val modal = JSONObject(input.structuralConstraintMixtureJson)
        val mechanicsNode = input.lineageContext.graph.nodes.singleOrNull { it.nodeKind == LineageNodeKind.GENERALIZED_MECHANICS_MIXTURE }
            ?: return insufficient(input, started, "GENERALIZED_MECHANICS_ANCESTOR_MISSING")
        require(mechanicsNode.payloadSha256 == org.framechanics.app.lineage.ScientificLineageDigests.sha256(mechanicsNode.payloadJson.toByteArray())) {
            "GENERALIZED_MECHANICS_ANCESTOR_INTEGRITY_FAILURE"
        }
        val mechanics = JSONObject(mechanicsNode.payloadJson)
        val mechanicsHypotheses = mechanics.getJSONArray("event_mixtures").objects().flatMap { it.getJSONArray("hypotheses").objects() }
        val modalHypotheses = modal.getJSONArray("body_structural_constraint_alternatives").objects()
        val combinations = mutableListOf<GeneralizedGlobalHypothesis>()
        var compatibleCombinationCount = 0
        mechanicsHypotheses.forEach { mechanicsHypothesis -> modalHypotheses.forEach { modalHypothesis ->
            if (!compatible(mechanicsHypothesis, modalHypothesis)) return@forEach
            compatibleCombinationCount++
            combinations += buildHypothesis(input, mechanicsNode.nodeId, mechanicsHypothesis, modalHypothesis)
        } }
        if (combinations.isEmpty()) return insufficient(input, started, "NO_COMPATIBLE_MECHANICS_MODAL_TOPOLOGY_COMBINATION")
        val semanticCandidates = combinations.map { GlobalSemanticCoverageCandidate(it, it.canonicalSemanticSignature, it.semanticClasses) }
        val working = GlobalSemanticCoveragePruner.select(semanticCandidates, configuration.maximumWorkingCombinations)
        val retainedSelection = GlobalSemanticCoveragePruner.select(working.retained, configuration.maximumGlobalHypotheses)
        val retained = retainedSelection.retained.map { it.value }
        require(retained.all { it.latentVariables.size <= configuration.maximumLatentsPerHypothesis && it.factors.size <= configuration.maximumFactorsPerHypothesis }) {
            "GLOBAL_LATENT_OR_FACTOR_RESOURCE_BOUND_EXCEEDED"
        }
        val pruned = working.pruned.mapIndexed { index, candidate -> candidate.value.toPruningRecord(index + 1,
            "DETERMINISTIC_MAXIMUM_WORKING_COMBINATIONS_SEMANTIC_COVERAGE") } + retainedSelection.pruned.mapIndexed { index, candidate ->
            candidate.value.toPruningRecord(index + 1, "DETERMINISTIC_RESOURCE_BOUND_SEMANTIC_COVERAGE") }
        val coverage = GlobalHypothesisCoverage(
            if (working.complete && retainedSelection.complete) GlobalHypothesisCoverageStatus.COMPLETE else GlobalHypothesisCoverageStatus.INCOMPLETE_HYPOTHESIS_COVERAGE,
            combinations.flatMap { it.semanticClasses }.distinct().sorted(), retained.flatMap { it.semanticClasses }.distinct().sorted(),
            pruned.flatMap { it.semanticClasses }.distinct().sorted(), working.canonicalCount, retainedSelection.retained.size,
            listOf("CANONICAL_SEMANTIC_SIGNATURE_EXCLUDES_INCIDENTAL_IDS_AND_RELATIVE_SCORES", "FACTOR_AND_REFUSAL_CLASSES_ARE_SYMMETRIC_COVERAGE_AXES"))
        val elapsed = System.nanoTime() - started
        val status = when {
            coverage.status == GlobalHypothesisCoverageStatus.INCOMPLETE_HYPOTHESIS_COVERAGE -> GlobalOutcome.RESOURCE_LIMITED
            retained.size > 1 -> GlobalOutcome.MULTIPLE_HYPOTHESES
            else -> retained.single().outcome
        }
        return GeneralizedGlobalProduct(input.sourceModalNodeId, input.sourceModalSha256, retained, pruned, coverage, status,
            listOf("DISCRETE_HYPOTHESES_REMAIN_SEPARATE", "EXACT_SEMANTIC_DUPLICATES_ONLY_DEDUPLICATED",
                "RELATIVE_SCORES_NOT_MULTIPLIED_OR_NORMALIZED", "NO_BACKWARD_HYPOTHESIS_LEAKAGE",
                if (coverage.status == GlobalHypothesisCoverageStatus.INCOMPLETE_HYPOTHESIS_COVERAGE) "INCOMPLETE_HYPOTHESIS_COVERAGE" else "COMPLETE_HYPOTHESIS_COVERAGE",
                "NO_PRODUCT_LEVEL_MASS_MATERIAL_DENSITY_OR_MODULUS_RESULT"), GeneralizedGlobalPerformance(compatibleCombinationCount, retained.size, pruned.size,
                retained.maxOfOrNull { it.latentVariables.size } ?: 0, retained.maxOfOrNull { it.factors.size } ?: 0,
                retained.sumOf { (it.latentVariables.size * 256L) + (it.factors.size * 512L) + (it.dependencyGraph.dependencyEdges.size * 160L) }, elapsed))
    }

    private fun buildHypothesis(input: GeneralizedSharedLatentInput, mechanicsRootId: String, mechanics: JSONObject, modal: JSONObject): GeneralizedGlobalHypothesis {
        val topology = mechanics.getString("identity_topology_id")
        val scope = GlobalDiscreteScope(mechanics.getString("world_hypothesis_id"), mechanics.getString("camera_hypothesis_id"), topology,
            listOf(mechanics.getString("source_event_hypothesis_id")), listOf(mechanics.getString("mechanics_hypothesis_id")), emptyList(),
            listOf(modal.getString("mode_hypothesis_id")), modal.strings("geometry_hypothesis_ids"),
            listOfNotNull(modal.nullableString("boundary_hypothesis_id")))
        val mechanicsHypothesisNode = input.lineageContext.graph.nodes.singleOrNull { it.nodeKind == LineageNodeKind.GENERALIZED_MECHANICS_HYPOTHESIS &&
            it.payloadJson.contains("\"mechanics_hypothesis_id\":\"${mechanics.getString("mechanics_hypothesis_id")}\"") }
            ?: throw IllegalArgumentException("MECHANICS_FACTOR_SOURCE_NODE_MISSING")
        val modalHypothesisNode = input.lineageContext.graph.nodes.singleOrNull { it.nodeKind == LineageNodeKind.STRUCTURAL_MODE_HYPOTHESIS &&
            it.payloadJson.contains("\"mode_hypothesis_id\":\"${modal.getString("mode_hypothesis_id")}\"") }
            ?: throw IllegalArgumentException("MODAL_FACTOR_SOURCE_NODE_MISSING")
        val latents = linkedMapOf<String, GlobalLatentVariable>()
        val factors = mutableListOf<GlobalFactor>()
        mechanics.getJSONArray("quantities").objects().filter { it.getString("quantity_id").startsWith("mass_ratio:") }.forEach { quantity ->
            val bodies = quantity.strings("body_ids")
            val ratio = quantity.nullableDouble("scalar_value") ?: return@forEach
            if (bodies.size != 2 || ratio <= 0.0) return@forEach
            val ids = bodies.map { body -> "mass:$topology:$body" }
            bodies.zip(ids).forEach { (body, id) -> latents.putIfAbsent(id, GlobalLatentVariable.verified(id, GlobalLatentKind.MASS,
                "topology-conditional inertial mass of anonymous body", listOf(body), topology, scope.eventHypothesisIds, "kg",
                "conditional_metric_world", "positive", GlobalParameterization.LOG_POSITIVE, listOf(mechanicsHypothesisNode.nodeId),
                quantity.strings("dependency_group_ids"))) }
            val standard = quantity.nullableDouble("standard_deviation")
            val variance = if (standard == null || standard <= 0.0) 0.0 else (standard / ratio) * (standard / ratio)
            factors += GlobalFactor.verified("factor:ratio:${mechanics.getString("mechanics_hypothesis_id")}:${bodies.joinToString(":")}",
                GlobalFactorKind.MASS_RATIO, GlobalFactorRole.DERIVED_MEASUREMENT, "log_mass_ratio_from_generalized_mechanics", ids,
                listOf(1.0, -1.0), ln(ratio), "dimensionless_log_ratio", variance, variance == 0.0, null, emptyMap(),
                listOf(mechanicsRootId, mechanicsHypothesisNode.nodeId), quantity.strings("dependency_group_ids"), emptyList(), scope,
                quantity.strings("assumptions") + "MECHANICS_MODEL_AND_EVENT_CONDITIONAL", ScientificIdentifiabilityStatus.valueOf(quantity.getString("identifiability")))
        }
        val bodies = modal.strings("candidate_body_ids")
        if (bodies.size == 1) modal.getJSONArray("constraints").objects().filter { it.getString("constraint_id") == "stiffness_to_inertia_combination" }.forEach { constraint ->
            val interval = constraint.optJSONArray("interval") ?: return@forEach
            if (interval.length() != 2 || interval.getDouble(0) <= 0.0 || interval.getDouble(1) < interval.getDouble(0)) return@forEach
            val body = bodies.single()
            val stiffness = "generalized_stiffness:$topology:$body:${modal.getString("mode_hypothesis_id")}:${modal.getString("structural_model_family")}:${modal.nullableString("boundary_hypothesis_id") ?: "unknown_boundary"}"
            val inertia = "generalized_inertia:$topology:$body:${modal.getString("mode_hypothesis_id")}:${modal.getString("structural_model_family")}:${modal.nullableString("boundary_hypothesis_id") ?: "unknown_boundary"}"
            val dependencies = constraint.strings("dependency_group_ids")
            latents.putIfAbsent(stiffness, GlobalLatentVariable.verified(stiffness, GlobalLatentKind.GENERALIZED_STIFFNESS,
                "model-family and boundary-conditional generalized modal stiffness", listOf(body), topology, scope.eventHypothesisIds,
                "model_conditioned_stiffness", "body_structural_coordinates", "positive", GlobalParameterization.LOG_POSITIVE,
                listOf(modalHypothesisNode.nodeId), dependencies))
            latents.putIfAbsent(inertia, GlobalLatentVariable.verified(inertia, GlobalLatentKind.GENERALIZED_INERTIA,
                "model-family and mode-normalization-conditional generalized modal inertia; not silently equated to mass", listOf(body), topology,
                scope.eventHypothesisIds, "model_conditioned_inertia", "body_structural_coordinates", "positive",
                GlobalParameterization.LOG_POSITIVE, listOf(modalHypothesisNode.nodeId), dependencies))
            val low = interval.getDouble(0); val high = interval.getDouble(1); val centre = sqrt(low * high)
            val sigma = if (high == low) 0.0 else (ln(high) - ln(low)) / 4.0
            factors += GlobalFactor.verified("factor:modal:${modal.getString("mode_hypothesis_id")}", GlobalFactorKind.MODAL_STIFFNESS_TO_INERTIA,
                GlobalFactorRole.DERIVED_MEASUREMENT, "log_generalized_stiffness_to_inertia_from_modal_interval", listOf(stiffness, inertia),
                listOf(1.0, -1.0), ln(centre), "dimensionless_log_ratio", sigma * sigma, sigma == 0.0, null, emptyMap(),
                listOf(input.sourceModalNodeId, modalHypothesisNode.nodeId), dependencies, emptyList(), scope,
                constraint.strings("assumptions") + listOf("GENERALIZED_INERTIA_NOT_BODY_MASS_WITHOUT_EXPLICIT_FORWARD_EQUIVALENCE",
                    "INTERVAL_LOCALLY_REPRESENTED_AS_PLUS_MINUS_TWO_SIGMA_FOR_CONDITIONAL_AUDIT"),
                ScientificIdentifiabilityStatus.valueOf(constraint.getString("status")))
        }
        val geometryNode = input.lineageContext.graph.nodes.singleOrNull { it.nodeKind == LineageNodeKind.STRUCTURAL_GEOMETRY_EVIDENCE }
        geometryNode?.let { node ->
            require(node.payloadSha256 == ScientificLineageDigests.sha256(node.payloadJson.toByteArray())) { "STRUCTURAL_GEOMETRY_ROOT_INTEGRITY_FAILURE_FOR_GLOBAL" }
            val geometryRoot = JSONObject(node.payloadJson)
            geometryRoot.getJSONArray("hypotheses").objects().filter { it.getString("hypothesis_id") in scope.geometryHypothesisIds &&
                topology in it.strings("identity_topology_ids") }.forEach { geometry ->
                geometry.strings("candidate_body_ids").filter { it in bodies }.forEach { body ->
                    geometry.getJSONArray("dimensions").objects().forEachIndexed { index, dimension ->
                        val low = dimension.getDouble("minimum"); val high = dimension.getDouble("maximum")
                        val unit = dimension.getString("unit"); val quantity = dimension.getString("quantity")
                        val anchorNodeId = dimension.nullableString("metric_anchor_node_id")
                        val latentId = "geometry:$topology:$body:${geometry.getString("hypothesis_id")}:$quantity:$index"
                        latents.putIfAbsent(latentId, GlobalLatentVariable.verified(latentId, GlobalLatentKind.GEOMETRY_LENGTH,
                            "topology-conditional partial structural geometry dimension", listOf(body), topology, scope.eventHypothesisIds,
                            unit, dimension.getString("coordinate_frame_id"), if (low > 0.0) "positive" else "nonnegative",
                            if (low > 0.0) GlobalParameterization.LOG_POSITIVE else GlobalParameterization.LINEAR, listOf(node.nodeId),
                            geometry.strings("dependency_group_ids"), listOfNotNull(anchorNodeId),
                            if (anchorNodeId == null) GlobalAnchorStatus.UNANCHORED else GlobalAnchorStatus.CALIBRATION_ANCHORED,
                            if (anchorNodeId == null) ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE else ScientificIdentifiabilityStatus.MODEL_DEPENDENT))
                        if (anchorNodeId != null && low > 0.0 && unit in setOf("metre", "square_metre", "cubic_metre")) {
                            val calibration = input.lineageContext.graph.nodes.singleOrNull { it.nodeId == anchorNodeId && it.nodeKind == LineageNodeKind.METRIC_SCALE_CALIBRATION }
                                ?: throw IllegalArgumentException("METRIC_GEOMETRY_CALIBRATION_NOT_ADMITTED_FOR_GLOBAL")
                            val centre = sqrt(low * high); val sigma = if (high == low) 0.0 else (ln(high) - ln(low)) / 4.0
                            factors += GlobalFactor.verified("factor:geometry:${geometry.getString("hypothesis_id")}:$quantity:$index",
                                GlobalFactorKind.GEOMETRY, GlobalFactorRole.DERIVED_MEASUREMENT,
                                "metric_geometry_interval_conditioned_on_admitted_scale_calibration", listOf(latentId), listOf(1.0), ln(centre),
                                "log_$unit", sigma * sigma, sigma == 0.0, null, emptyMap(), listOf(node.nodeId, calibration.nodeId),
                                geometry.strings("dependency_group_ids"), listOf(calibration.nodeId), scope,
                                geometry.strings("assumptions") + "PARTIAL_GEOMETRY_NOT_FULL_SHAPE", ScientificIdentifiabilityStatus.MODEL_DEPENDENT)
                        }
                    }
                }
            }
        }
        val boundaryNode = input.lineageContext.graph.nodes.singleOrNull { it.nodeKind == LineageNodeKind.STRUCTURAL_BOUNDARY_EVIDENCE }
        boundaryNode?.let { node ->
            require(node.payloadSha256 == ScientificLineageDigests.sha256(node.payloadJson.toByteArray())) { "STRUCTURAL_BOUNDARY_ROOT_INTEGRITY_FAILURE_FOR_GLOBAL" }
            JSONObject(node.payloadJson).getJSONArray("hypotheses").objects().filter { it.getString("hypothesis_id") in scope.boundaryHypothesisIds &&
                topology in it.strings("identity_topology_ids") && it.getString("kind") !in setOf("FREE_FREE", "FIXED_OR_CLAMPED_LIKE", "SIMPLY_SUPPORTED_LIKE")
            }.forEach { boundary -> boundary.strings("candidate_body_ids").filter { it in bodies }.forEach { body ->
                val support = boundary.strings("support_candidate_ids").sorted().joinToString("+").ifBlank { "unresolved_support" }
                val latentId = "boundary_parameter:$topology:$body:${boundary.getString("hypothesis_id")}:$support"
                latents.putIfAbsent(latentId, GlobalLatentVariable.verified(latentId, GlobalLatentKind.BOUNDARY_STIFFNESS,
                    "model-conditional effective boundary or support parameter; value unobserved", listOf(body), topology,
                    scope.eventHypothesisIds + support, "model_conditioned_boundary_parameter", "body_support_coordinates", "positive_or_model_discrete",
                    GlobalParameterization.LOG_POSITIVE, listOf(node.nodeId), boundary.strings("dependency_group_ids"),
                    identifiability = ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE))
            } }
        }
        input.lineageContext.graph.nodes.filter { it.nodeKind == LineageNodeKind.ABSOLUTE_MASS_ANCHOR }.forEach { anchorNode ->
            val body = anchorNode.bodyIds.singleOrNull() ?: return@forEach
            val massLatentId = "mass:$topology:$body"
            val latent = latents[massLatentId] ?: return@forEach
            if (anchorNode.eventIds.isNotEmpty() && anchorNode.eventIds.none { it in scope.eventHypothesisIds }) return@forEach
            require(anchorNode.unit in setOf("kg", "kilogram")) { "ABSOLUTE_MASS_ANCHOR_UNIT_NOT_KILOGRAM" }
            val admitted = input.lineageContext.admittedEvidence[anchorNode.nodeId]
                ?: throw IllegalArgumentException("ABSOLUTE_MASS_ANCHOR_NOT_TYPED_ADMITTED_EVIDENCE")
            require(admitted.artifactSha256 == ScientificLineageDigests.sha256(admitted.artifactFile.readBytes())) {
                "ABSOLUTE_MASS_ANCHOR_FILE_CHANGED"
            }
            val payload = JSONObject(anchorNode.payloadJson)
            val kilograms = payload.getDouble("kilograms")
            val sigmaKg = payload.getDouble("standard_deviation_kg")
            require(kilograms.isFinite() && kilograms > 0.0 && sigmaKg.isFinite() && sigmaKg > 0.0) {
                "ABSOLUTE_MASS_ANCHOR_VALUE_OR_UNCERTAINTY_INVALID"
            }
            latents[massLatentId] = GlobalLatentVariable.anchored(latent, anchorNode.nodeId)
            factors += GlobalFactor.verified("factor:anchor:${anchorNode.nodeId}:$topology", GlobalFactorKind.CALIBRATION_ANCHOR,
                GlobalFactorRole.CALIBRATION_ANCHOR, "typed_absolute_mass_anchor_log_observation", listOf(massLatentId), listOf(1.0),
                ln(kilograms), "dimensionless_log_kg", (sigmaKg / kilograms) * (sigmaKg / kilograms), false, null, emptyMap(),
                listOf(anchorNode.nodeId), anchorNode.dependencyGroupIds, listOf(anchorNode.nodeId), scope,
                listOf("TYPED_MEASUREMENT_ANCHOR", "MEASUREMENT_METHOD:${payload.getString("measurement_method")}",
                    "PROVENANCE:${payload.getString("provenance")}"), ScientificIdentifiabilityStatus.MODEL_DEPENDENT)
        }
        val (graph, audit, conflicts) = GlobalSystemAnalyzer.analyze(latents.values.toList(), factors,
            mechanics.optString("model_adequacy", "ADEQUATE") != "MODEL_INADEQUATE" && modal.optString("model_adequacy", "ADEQUATE") != "INADEQUATE")
        val outcome = classify(latents.values.toList(), factors, audit, conflicts)
        val idSeed = listOf(scope.worldHypothesisId, scope.cameraHypothesisId, topology, scope.mechanicsHypothesisIds.joinToString(), scope.modalHypothesisIds.joinToString()).joinToString("|")
        val id = "global:${org.framechanics.app.lineage.ScientificLineageDigests.sha256(idSeed.toByteArray()).take(24)}"
        val semanticClasses = semanticClasses(mechanics, modal, factors, outcome)
        return GeneralizedGlobalHypothesis(id, scope, latents.values.toList(), factors, graph, audit, conflicts, outcome,
            mapOf("mechanics" to mechanics.optDouble("relative_score", 0.0), "modal" to modal.optDouble("relative_score", 0.0)),
            "VECTOR_OF_UPSTREAM_RELATIVE_SCORES_NOT_PROBABILITY", modal.optString("model_adequacy", "UNKNOWN"), buildList {
                add("TOPOLOGY_CONDITIONAL_SHARED_LATENTS")
                add("GENERALIZED_MODAL_INERTIA_DISTINCT_FROM_BODY_MASS")
                if (factors.isEmpty()) add("NO_SUPPORTED_CONTINUOUS_FACTOR_IN_COMPATIBLE_BRANCH")
                if (audit.solverStatus == GlobalSolverStatus.MISSING_CROSS_COVARIANCE) add("OVERLAP_PRESERVED_WITHOUT_FALSE_PRECISION")
            }, semanticClasses, canonicalSemanticSignature(mechanics, modal, factors, outcome))
    }

    private fun compatible(mechanics: JSONObject, modal: JSONObject): Boolean {
        val topologies = modal.strings("identity_topology_ids")
        val cameras = modal.strings("camera_hypothesis_ids")
        val events = modal.strings("event_hypothesis_ids")
        return mechanics.getString("identity_topology_id") in topologies && mechanics.getString("camera_hypothesis_id") in cameras &&
            (events.isEmpty() || mechanics.getString("source_event_hypothesis_id") in events)
    }

    private fun classify(latents: List<GlobalLatentVariable>, factors: List<GlobalFactor>, audit: GlobalIdentifiabilityAudit, conflicts: List<GlobalFactorConflict>): GlobalOutcome = when {
        conflicts.isNotEmpty() -> GlobalOutcome.FACTOR_CONFLICT
        audit.diagnostics.any { "INADEQUATE" in it } -> GlobalOutcome.MODEL_INADEQUATE
        factors.isEmpty() -> GlobalOutcome.INSUFFICIENT_DATA
        audit.connectedComponents.size > 1 && audit.connectedComponents.any { it.hasUnresolvedScaleGauge } -> GlobalOutcome.DISCONNECTED_SCALE_COMPONENTS
        audit.nullity == 0 && factors.any { it.role == GlobalFactorRole.CALIBRATION_ANCHOR } -> GlobalOutcome.ANCHORED_IDENTIFIED
        audit.nullity > 0 && factors.all { it.kind == GlobalFactorKind.MASS_RATIO } -> GlobalOutcome.RELATIVE_ONLY
        audit.identifiedCombinations.any { it.identifiability != ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE } -> GlobalOutcome.COMBINATION_IDENTIFIED
        latents.isNotEmpty() -> GlobalOutcome.NOT_IDENTIFIABLE
        else -> GlobalOutcome.INSUFFICIENT_DATA
    }

    private fun semanticClasses(mechanics: JSONObject, modal: JSONObject, factors: List<GlobalFactor>, outcome: GlobalOutcome): List<String> = listOf(
        "mechanics:${if (mechanics.getJSONArray("quantities").length() == 0) "NONNUMERIC" else "NUMERIC"}:${mechanics.getString("model")}",
        "factor:${if (factors.isEmpty()) "FACTOR_FREE" else "FACTOR_BEARING:${factors.map { it.kind.name }.distinct().sorted().joinToString("+")}"}",
        "outcome:${outcome.name}:${mechanics.optString("model_adequacy", "UNKNOWN")}:${modal.optString("model_adequacy", "UNKNOWN")}",
        "structure:${modal.optString("owner_kind", "UNKNOWN")}:${modal.optString("structural_model_family", "UNKNOWN")}:${modal.optString("frequency_relation", "UNKNOWN")}",
        "topology:mechanics_participants=${mechanics.getJSONArray("participant_ids").length()}:contacts=${mechanics.getJSONArray("contact_ids").length()}:modal_bodies=${modal.getJSONArray("candidate_body_ids").length()}:modal_events=${modal.getJSONArray("event_hypothesis_ids").length()}",
    ).sorted()

    private fun canonicalSemanticSignature(mechanics: JSONObject, modal: JSONObject, factors: List<GlobalFactor>, outcome: GlobalOutcome): String = listOf(
        mechanics.getString("model"), mechanics.optString("model_adequacy", "UNKNOWN"), mechanics.optString("identifiability", "UNKNOWN"),
        mechanics.getJSONArray("quantities").objects().map { quantity -> listOf(quantity.optString("quantity_id").substringBefore(':'), quantity.optString("unit"),
            quantity.optString("identifiability"), quantity.optString("scalar_value"), quantity.optString("standard_deviation")).joinToString(":") }.sorted().joinToString(","),
        modal.optString("owner_kind", "UNKNOWN"), modal.optString("structural_model_family", "UNKNOWN"), modal.optString("frequency_relation", "UNKNOWN"),
        modal.getJSONArray("constraints").objects().map { constraint -> listOf(constraint.optString("constraint_id"), constraint.optString("unit"),
            constraint.optString("status"), constraint.optString("interval")).joinToString(":") }.sorted().joinToString(","),
        factors.map { factor -> listOf(factor.kind.name, factor.role.name, factor.modelId, factor.coefficients.joinToString(","), factor.observedValue,
            factor.unit, factor.variance, factor.exactConstraint).joinToString(":") }.sorted().joinToString(","), outcome.name,
    ).joinToString("|")

    private fun insufficient(input: GeneralizedSharedLatentInput, started: Long, reason: String) = GeneralizedGlobalProduct(input.sourceModalNodeId,
        input.sourceModalSha256, emptyList(), emptyList(), GlobalHypothesisCoverage(GlobalHypothesisCoverageStatus.COMPLETE,
            emptyList(), emptyList(), emptyList(), 0, 0, listOf("NO_COMPATIBLE_HYPOTHESIS")), GlobalOutcome.INSUFFICIENT_DATA,
        listOf(reason, "NO_PRODUCT_LEVEL_MASS_OR_MATERIAL_RESULT"), GeneralizedGlobalPerformance(0, 0, 0, 0, 0, 0, System.nanoTime() - started))
}

internal data class GlobalSemanticCoverageCandidate<T>(val value: T, val canonicalSemanticSignature: String, val semanticClasses: List<String>)

internal object GlobalSemanticCoveragePruner {
    data class Selection<T>(
        val retained: List<GlobalSemanticCoverageCandidate<T>>,
        val pruned: List<GlobalSemanticCoverageCandidate<T>>,
        val canonicalCount: Int,
        val complete: Boolean,
    )

    fun <T> select(candidates: List<GlobalSemanticCoverageCandidate<T>>, cap: Int): Selection<T> {
        require(cap > 0) { "GLOBAL_HYPOTHESIS_CAP_MUST_BE_POSITIVE" }
        val canonical = candidates.groupBy { it.canonicalSemanticSignature }.toSortedMap().map { entry ->
            entry.value.first()
        }
        val required = canonical.flatMap { it.semanticClasses }.toSet()
        val retained = mutableListOf<GlobalSemanticCoverageCandidate<T>>()
        val covered = mutableSetOf<String>()
        val remaining = canonical.toMutableList()
        while (remaining.isNotEmpty() && retained.size < cap) {
            if (covered.containsAll(required)) {
                val fill = remaining.sortedBy { it.canonicalSemanticSignature }.take(cap - retained.size)
                retained += fill
                remaining.removeAll(fill)
                break
            }
            val next = remaining.minWith(compareBy<GlobalSemanticCoverageCandidate<T>>({ candidate ->
                -candidate.semanticClasses.count { it !in covered }
            }, { it.canonicalSemanticSignature }))
            retained += next
            covered += next.semanticClasses
            remaining.remove(next)
        }
        val duplicatePruned = candidates.groupBy { it.canonicalSemanticSignature }.toSortedMap().flatMap { entry ->
            entry.value.drop(1)
        }
        val complete = remaining.isEmpty()
        return Selection<T>(retained, duplicatePruned + remaining, canonical.size, complete)
    }
}

private fun GeneralizedGlobalHypothesis.toPruningRecord(rank: Int, reason: String) = GlobalPruningRecord(
    globalHypothesisId, rank, upstreamRelativeScores, reason, semanticClasses, canonicalSemanticSignature,
)

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONObject.strings(name: String): List<String> = optJSONArray(name)?.let { array -> (0 until array.length()).map { array.getString(it) } } ?: emptyList()
private fun JSONObject.nullableString(name: String): String? = if (!has(name) || isNull(name)) null else getString(name)
private fun JSONObject.nullableDouble(name: String): Double? = if (!has(name) || isNull(name)) null else getDouble(name)

private fun ScientificIdentifiabilityStatus.toGate3() = when (this) {
    ScientificIdentifiabilityStatus.DIRECTLY_OBSERVED, ScientificIdentifiabilityStatus.IDENTIFIABLE -> Gate3Identifiability.IDENTIFIABLE
    ScientificIdentifiabilityStatus.WEAKLY_IDENTIFIABLE, ScientificIdentifiabilityStatus.MODEL_DEPENDENT,
    ScientificIdentifiabilityStatus.AUXILIARY_INFERENCE -> Gate3Identifiability.WEAKLY_IDENTIFIABLE
    ScientificIdentifiabilityStatus.NOT_IDENTIFIABLE -> Gate3Identifiability.NOT_IDENTIFIABLE
    ScientificIdentifiabilityStatus.INSUFFICIENT_DATA -> Gate3Identifiability.INSUFFICIENT_DATA
}
