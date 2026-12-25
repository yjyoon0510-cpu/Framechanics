package org.framechanics.app.production

/** Pure in-memory control flow for a future manifest-driven campaign runner. */
internal class ProductionRawLikeCampaignExecutionCore<C, O, R>(
    private val cases: List<CaseRegistration<C, O>>,
    private val comparisons: List<ComparisonRegistration<C>>,
    private val caseExecutor: CoreCaseExecutor<C, O, R>,
    private val oracleEvaluator: OracleEvaluator<C, O, R>,
    private val metamorphicExecutor: MetamorphicExecutor<C, O, R>,
    private val comparator: CanonicalComparator<C, R>,
    private val expected: ExpectedCounts,
) {
    enum class State { NOT_STARTED, READY_FOR_EXPOSURE, ACTIVE, TERMINAL }
    enum class CaseClassification { PASS_RESULT, PASS_VALID_REFUSAL, PASS_FAIL_CLOSED, FAILURE }

    data class ExpectedCounts(val cores: Int, val oracles: Int, val comparisons: Int)
    data class ExecutionContext(val state: State, val exposureStarted: Boolean, val completedCoreCases: Int, val completedOracleVerdicts: Int, val completedComparisons: Int)
    data class OracleRegistration<O>(val id: String, val oracleClass: String, val contract: O)
    data class CaseRegistration<C, O>(val id: String, val seed: Long, val input: C, val oracles: List<OracleRegistration<O>>)
    data class TransformRegistration<C>(val id: String, val input: C)
    data class ComparisonRegistration<C>(val id: String, val baseCaseId: String, val transform: TransformRegistration<C>)
    data class CaseResult<R>(val value: R?, val classification: CaseClassification, val passed: Boolean, val failureCategory: String? = null, val sharedValidityLost: Boolean = false, val failure: String? = null)
    data class OracleVerdict(val id: String, val oracleClass: String, val passed: Boolean, val classification: String? = null, val observed: String? = null)
    data class ComparisonVerdict(val id: String, val passed: Boolean, val firstDivergentField: String? = null, val classification: String? = null)
    data class Summary<R>(val state: State, val exposureStarted: Boolean, val exposureTransitionCount: Int, val coreResults: List<Pair<String, CaseResult<R>>>, val oracleVerdicts: List<OracleVerdict>, val comparisons: List<ComparisonVerdict>, val failureCounts: Map<String, Int>, val firstFailure: String?, val milestoneEligible: Boolean, val stopReason: String?) {
        val coreExecutedCount get() = coreResults.size
        val coreClassifications get() = coreResults.map { it.second.classification }
        val oracleExecutedCount get() = oracleVerdicts.size
        val oraclePassedCount get() = oracleVerdicts.count { it.passed }
        val metamorphicExecutedCount get() = comparisons.size
        val metamorphicPassedCount get() = comparisons.count { it.passed }
    }

    fun interface CoreCaseExecutor<C, O, R> { fun execute(registration: CaseRegistration<C, O>, context: ExecutionContext): CaseResult<R> }
    fun interface OracleEvaluator<C, O, R> { fun evaluate(case: CaseRegistration<C, O>, oracle: OracleRegistration<O>, result: CaseResult<R>, context: ExecutionContext): OracleVerdict }
    fun interface MetamorphicExecutor<C, O, R> { fun execute(comparison: ComparisonRegistration<C>, base: CaseResult<R>, context: ExecutionContext): CaseResult<R> }
    fun interface CanonicalComparator<C, R> { fun compare(base: CaseResult<R>, transformed: CaseResult<R>, comparison: ComparisonRegistration<C>, context: ExecutionContext): ComparisonVerdict }

    private var state = State.NOT_STARTED
    private var exposureStarted = false
    private var exposureTransitionCount = 0
    private val coreResults = mutableListOf<Pair<String, CaseResult<R>>>()
    private val oracleVerdicts = mutableListOf<OracleVerdict>()
    private val comparisonVerdicts = mutableListOf<ComparisonVerdict>()
    private var stopReason: String? = null

    fun prepare(): State { require(state == State.NOT_STARTED) { "INVALID_PREPARE_TRANSITION" }; state = State.READY_FOR_EXPOSURE; return state }
    fun startExposure(): State { require(state == State.READY_FOR_EXPOSURE) { "EXPOSURE_REQUIRES_READY" }; exposureStarted = true; exposureTransitionCount += 1; state = State.ACTIVE; return state }

    fun execute(): Summary<R> {
        require(state == State.ACTIVE) { "EXECUTION_REQUIRES_ACTIVE" }
        val byId = linkedMapOf<String, CaseResult<R>>()
        for (registration in cases) {
            val result = boundary { caseExecutor.execute(registration, context()) }
            coreResults += registration.id to result
            byId[registration.id] = result
            registration.oracles.forEach { oracle -> oracleVerdicts += boundaryOracle(oracle) { oracleEvaluator.evaluate(registration, oracle, result, context()) } }
            if (result.sharedValidityLost) { stopReason = result.failure ?: "SHARED_VALIDITY_LOST"; return terminal() }
        }
        for (comparison in comparisons) {
            val base = byId[comparison.baseCaseId] ?: error("MISSING_BASE_CASE:${comparison.baseCaseId}")
            val transformed = boundary { metamorphicExecutor.execute(comparison, base, context()) }
            comparisonVerdicts += boundaryComparison(comparison) { comparator.compare(base, transformed, comparison, context()) }
            if (transformed.sharedValidityLost) { stopReason = transformed.failure ?: "SHARED_VALIDITY_LOST"; return terminal() }
        }
        return terminal()
    }

    private fun context() = ExecutionContext(state, exposureStarted, coreResults.size, oracleVerdicts.size, comparisonVerdicts.size)
    private fun boundary(block: () -> CaseResult<R>): CaseResult<R> = try { block() } catch (t: Throwable) { CaseResult(null, CaseClassification.FAILURE, false, "INFRASTRUCTURE_FAILURE", failure = t.javaClass.simpleName) }
    private fun boundaryOracle(oracle: OracleRegistration<O>, block: () -> OracleVerdict) = try { block() } catch (t: Throwable) { OracleVerdict(oracle.id, oracle.oracleClass, false, "INFRASTRUCTURE_FAILURE", t.javaClass.simpleName) }
    private fun boundaryComparison(comparison: ComparisonRegistration<C>, block: () -> ComparisonVerdict) = try { block() } catch (t: Throwable) { ComparisonVerdict(comparison.id, false, classification = "INFRASTRUCTURE_FAILURE", firstDivergentField = t.javaClass.simpleName) }

    private fun terminal(): Summary<R> {
        state = State.TERMINAL
        val all = coreResults.mapNotNull { (_, result) -> if (!result.passed) result.failureCategory ?: "CASE_FAILURE" else null } +
            oracleVerdicts.mapNotNull { if (!it.passed) it.classification ?: "ORACLE_FAILURE" else null } +
            comparisonVerdicts.mapNotNull { if (!it.passed) it.classification ?: "COMPARISON_FAILURE" else null }
        val counts = all.groupingBy { it }.eachCount()
        val eligible = stopReason == null && coreResults.size == expected.cores && oracleVerdicts.size == expected.oracles && comparisonVerdicts.size == expected.comparisons && all.isEmpty()
        return Summary(state, exposureStarted, exposureTransitionCount, coreResults.toList(), oracleVerdicts.toList(), comparisonVerdicts.toList(), counts, all.firstOrNull(), eligible, stopReason)
    }
}
