package org.framechanics.app.p12

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * A declared-independent, scale-free constraint m[first] / m[second] = ratio.
 * It is deliberately separate from a contact claim and can be pooled only when
 * callers establish independent observation/dependency groups.
 */
data class P12MassRatioConstraint(
    val firstBodyId: String,
    val secondBodyId: String,
    val ratioFirstOverSecond: Double,
    val sigmaLogRatio: Double,
    val dependencyGroupId: String,
    val provenanceIds: List<String>,
)

data class P12NormalizedRelativeMass(
    val bodyId: String,
    val ratioToAnchor: Double,
    val lower: Double,
    val upper: Double,
)

data class P12RelativeMassGraphResult(
    val anchorBodyId: String?,
    val normalizedMasses: List<P12NormalizedRelativeMass>,
    val standardizedResidualRms: Double?,
    val diagnostics: List<String>,
) {
    val admitted: Boolean get() = anchorBodyId != null && normalizedMasses.isNotEmpty()
}

/**
 * Small log-mass graph solver for sequential pairwise interactions. It never
 * supplies an absolute scale. Disconnected, duplicate-dependency, singular,
 * or mutually inconsistent systems are withheld instead of regularized.
 */
object P12RelativeMassGraphSolver {
    fun solve(constraints: List<P12MassRatioConstraint>): P12RelativeMassGraphResult {
        val valid = constraints.filter {
            it.firstBodyId.isNotBlank() && it.secondBodyId.isNotBlank() && it.firstBodyId != it.secondBodyId &&
                it.ratioFirstOverSecond.isFinite() && it.ratioFirstOverSecond > 0.0 &&
                it.sigmaLogRatio.isFinite() && it.sigmaLogRatio > 0.0 && it.dependencyGroupId.isNotBlank() &&
                it.provenanceIds.isNotEmpty() && it.provenanceIds.all { provenanceId -> provenanceId.isNotBlank() }
        }
        if (valid.size != constraints.size) return withheld("P12_MASS_GRAPH_INVALID_CONSTRAINT")
        if (valid.size < 2) return withheld("P12_MASS_GRAPH_AT_LEAST_TWO_INDEPENDENT_CONSTRAINTS_REQUIRED")
        if (valid.map { it.dependencyGroupId }.toSet().size != valid.size) return withheld("P12_MASS_GRAPH_DEPENDENCY_GROUPS_NOT_INDEPENDENT")
        val bodies = valid.flatMap { listOf(it.firstBodyId, it.secondBodyId) }.distinct().sorted()
        if (bodies.size < 3) return withheld("P12_MASS_GRAPH_AT_LEAST_THREE_BODIES_REQUIRED")
        if (!connected(bodies, valid)) return withheld("P12_MASS_GRAPH_DISCONNECTED_COMPONENTS")
        val anchor = bodies.first()
        val variables = bodies.drop(1)
        val index = variables.withIndex().associate { it.value to it.index }
        val normal = Array(variables.size) { DoubleArray(variables.size) }
        val rhs = DoubleArray(variables.size)
        valid.forEach { constraint ->
            val row = DoubleArray(variables.size)
            index[constraint.firstBodyId]?.let { row[it] += 1.0 }
            index[constraint.secondBodyId]?.let { row[it] -= 1.0 }
            val weight = 1.0 / (constraint.sigmaLogRatio * constraint.sigmaLogRatio)
            val observation = ln(constraint.ratioFirstOverSecond)
            for (i in row.indices) {
                rhs[i] += weight * row[i] * observation
                for (j in row.indices) normal[i][j] += weight * row[i] * row[j]
            }
        }
        val estimate = solve(normal, rhs) ?: return withheld("P12_MASS_GRAPH_SINGULAR_OR_UNIDENTIFIABLE")
        val inverse = inverse(normal) ?: return withheld("P12_MASS_GRAPH_COVARIANCE_UNAVAILABLE")
        val chiSquare = valid.sumOf { constraint ->
            val predicted = (index[constraint.firstBodyId]?.let { estimate[it] } ?: 0.0) -
                (index[constraint.secondBodyId]?.let { estimate[it] } ?: 0.0)
            val residual = (predicted - ln(constraint.ratioFirstOverSecond)) / constraint.sigmaLogRatio
            residual * residual
        }
        val degreesOfFreedom = valid.size - variables.size
        val standardizedRms = if (degreesOfFreedom > 0) sqrt(chiSquare / degreesOfFreedom) else 0.0
        if (!standardizedRms.isFinite() || standardizedRms > MAXIMUM_STANDARDIZED_RESIDUAL_RMS) {
            return withheld("P12_MASS_GRAPH_CONSTRAINTS_INCONSISTENT", standardizedRms)
        }
        val masses = buildList {
            add(P12NormalizedRelativeMass(anchor, 1.0, 1.0, 1.0))
            variables.forEachIndexed { variableIndex, bodyId ->
                val logMass = estimate[variableIndex]
                val sigma = sqrt(inverse[variableIndex][variableIndex].coerceAtLeast(0.0))
                add(P12NormalizedRelativeMass(bodyId, exp(logMass), exp(logMass - 1.96 * sigma), exp(logMass + 1.96 * sigma)))
            }
        }
        return P12RelativeMassGraphResult(
            anchor,
            masses,
            standardizedRms,
            listOf(
                "P12_SEQUENTIAL_RELATIVE_MASS_GRAPH_SCALE_FREE",
                "P12_ABSOLUTE_MASS_WITHHELD_WITHOUT_REFERENCE",
                "P12_DECLARED_INDEPENDENT_CONSTRAINT_GROUPS_REQUIRED",
            ),
        )
    }

    private fun connected(bodies: List<String>, constraints: List<P12MassRatioConstraint>): Boolean {
        val adjacency = bodies.associateWith { mutableSetOf<String>() }
        constraints.forEach { constraint ->
            adjacency.getValue(constraint.firstBodyId) += constraint.secondBodyId
            adjacency.getValue(constraint.secondBodyId) += constraint.firstBodyId
        }
        val reached = mutableSetOf(bodies.first())
        val pending = ArrayDeque<String>().also { it.addLast(bodies.first()) }
        while (pending.isNotEmpty()) {
            adjacency.getValue(pending.removeFirst()).filter { reached.add(it) }.forEach { pending.addLast(it) }
        }
        return reached.size == bodies.size
    }

    private fun inverse(matrix: Array<DoubleArray>): Array<DoubleArray>? {
        val columns = Array(matrix.size) { DoubleArray(matrix.size) }
        for (column in matrix.indices) {
            columns[column] = solve(matrix, DoubleArray(matrix.size) { row -> if (row == column) 1.0 else 0.0 }) ?: return null
        }
        return Array(matrix.size) { row -> DoubleArray(matrix.size) { column -> columns[column][row] } }
    }

    private fun solve(source: Array<DoubleArray>, rhs: DoubleArray): DoubleArray? {
        val size = rhs.size
        val augmented = Array(size) { row -> DoubleArray(size + 1) { column -> if (column < size) source[row][column] else rhs[row] } }
        for (column in 0 until size) {
            val pivot = (column until size).maxByOrNull { kotlin.math.abs(augmented[it][column]) } ?: return null
            if (kotlin.math.abs(augmented[pivot][column]) <= 1e-12) return null
            val swap = augmented[column]; augmented[column] = augmented[pivot]; augmented[pivot] = swap
            val divisor = augmented[column][column]
            for (index in column..size) augmented[column][index] /= divisor
            for (row in 0 until size) if (row != column) {
                val factor = augmented[row][column]
                for (index in column..size) augmented[row][index] -= factor * augmented[column][index]
            }
        }
        return DoubleArray(size) { augmented[it][size] }
    }

    private fun withheld(reason: String, residual: Double? = null) = P12RelativeMassGraphResult(
        anchorBodyId = null,
        normalizedMasses = emptyList(),
        standardizedResidualRms = residual,
        diagnostics = listOf(reason, "P12_RELATIVE_MASS_GRAPH_WITHHELD"),
    )

    private const val MAXIMUM_STANDARDIZED_RESIDUAL_RMS = 3.0
}
