package org.framechanics.app.production

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** Test-only generic durable state and same-run resume; it never creates campaign evidence. */
internal class ProductionRawLikeCampaignRunStore(private val root: Path) {
    companion object { const val SCHEMA_VERSION = "production_raw_like_run_state_v2"; private const val STATE_FILE = "run_state.json" }
    class Failure(val code: String) : IllegalStateException(code)
    enum class ItemKind { CORE, ORACLE, METAMORPHIC }
    data class Identity(val campaignId: String, val campaignVersion: String, val runId: String, val frozenBinding: String, val executionCoreVersion: String)
    data class RegistryBinding(val digest: String)
    data class CurrentItem(val kind: ItemKind, val id: String, val ordinal: Int)
    data class Recovery(val item: CurrentItem, val reason: String)
    data class CoreCommit(val id: String, val ordinal: Int, val classification: ProductionRawLikeCampaignExecutionCore.CaseClassification, val passed: Boolean, val failureCategory: String?, val sharedValidityLost: Boolean, val failure: String?, val payload: String?)
    data class OracleCommit(val id: String, val caseId: String, val ordinal: Int, val oracleClass: String, val passed: Boolean, val classification: String?, val observed: String?)
    data class MetamorphicCommit(val id: String, val baseCaseId: String, val transformId: String, val ordinal: Int, val passed: Boolean, val firstDivergentField: String?, val classification: String?)
    data class RunState(val schemaVersion: String, val identity: Identity, val registry: RegistryBinding, val lifecycle: ProductionRawLikeCampaignExecutionCore.State, val exposureStarted: Boolean, val current: CurrentItem?, val recoveries: List<Recovery>, val core: List<CoreCommit>, val oracles: List<OracleCommit>, val metamorphic: List<MetamorphicCommit>, val terminalReason: String?, val terminalReportPath: String? = null, val terminalReportSha256: String? = null)
    sealed interface Discovery { data object None : Discovery; data class Active(val state: RunState) : Discovery; data class Terminal(val state: RunState) : Discovery }

    fun registryDigest(cases: List<ProductionRawLikeCampaignExecutionCore.CaseRegistration<*, *>>, comparisons: List<ProductionRawLikeCampaignExecutionCore.ComparisonRegistration<*>>): RegistryBinding {
        val canonical = buildString {
            cases.forEachIndexed { index, c -> append("C|").append(index).append('|').append(c.id).append('|').append(c.seed).append('\n'); c.oracles.forEachIndexed { oi, o -> append("O|").append(index).append('|').append(oi).append('|').append(o.id).append('|').append(o.oracleClass).append('\n') } }
            comparisons.forEachIndexed { index, m -> append("M|").append(index).append('|').append(m.id).append('|').append(m.baseCaseId).append('|').append(m.transform.id).append('\n') }
        }
        return RegistryBinding(sha256(canonical))
    }

    fun createOrDiscover(identity: Identity, registry: RegistryBinding): RunState {
        val matching = allStates().filter { it.identity.campaignId == identity.campaignId && it.identity.campaignVersion == identity.campaignVersion }
        val active = matching.filter { it.lifecycle == ProductionRawLikeCampaignExecutionCore.State.ACTIVE }
        if (active.size > 1) throw Failure("MULTIPLE_ACTIVE_RUNS")
        matching.firstOrNull { it.lifecycle == ProductionRawLikeCampaignExecutionCore.State.TERMINAL }?.let { throw Failure("TERMINAL_RUN_EXISTS") }
        active.firstOrNull()?.let { existing ->
            if (existing.identity.runId != identity.runId) throw Failure("RESUME_REQUIRED")
            verifyResume(existing, identity, registry)
            return existing
        }
        val path = statePath(identity.runId)
        if (Files.exists(path.parent) && !Files.exists(path)) throw Failure("MISSING_RUN_STATE")
        if (Files.exists(path)) { val existing = read(path); verifyResume(existing, identity, registry); return existing }
        val initial = RunState(SCHEMA_VERSION, identity, registry, ProductionRawLikeCampaignExecutionCore.State.NOT_STARTED, false, null, emptyList(), emptyList(), emptyList(), emptyList(), null)
        write(initial)
        return initial
    }

    fun discover(campaignId: String, campaignVersion: String): Discovery {
        val matching = allStates().filter { it.identity.campaignId == campaignId && it.identity.campaignVersion == campaignVersion }
        val active = matching.filter { it.lifecycle == ProductionRawLikeCampaignExecutionCore.State.ACTIVE }
        if (active.size > 1) throw Failure("MULTIPLE_ACTIVE_RUNS")
        return when {
            active.size == 1 -> Discovery.Active(active.single())
            matching.any { it.lifecycle == ProductionRawLikeCampaignExecutionCore.State.TERMINAL } -> Discovery.Terminal(matching.first { it.lifecycle == ProductionRawLikeCampaignExecutionCore.State.TERMINAL })
            else -> Discovery.None
        }
    }

    fun reload(runId: String): RunState = read(statePath(runId))
    fun transition(state: RunState, next: ProductionRawLikeCampaignExecutionCore.State, exposureStarted: Boolean): RunState {
        if (state.lifecycle == ProductionRawLikeCampaignExecutionCore.State.TERMINAL) throw Failure("TERMINAL_IMMUTABLE")
        val legal = state.lifecycle == ProductionRawLikeCampaignExecutionCore.State.NOT_STARTED && next == ProductionRawLikeCampaignExecutionCore.State.READY_FOR_EXPOSURE ||
            state.lifecycle == ProductionRawLikeCampaignExecutionCore.State.READY_FOR_EXPOSURE && next == ProductionRawLikeCampaignExecutionCore.State.ACTIVE ||
            state.lifecycle == ProductionRawLikeCampaignExecutionCore.State.ACTIVE && next == ProductionRawLikeCampaignExecutionCore.State.TERMINAL
        if (!legal) throw Failure("ILLEGAL_LIFECYCLE_TRANSITION")
        if (state.exposureStarted && !exposureStarted || next == ProductionRawLikeCampaignExecutionCore.State.ACTIVE && !exposureStarted) throw Failure("EXPOSURE_MONOTONICITY_VIOLATION")
        return state.copy(lifecycle = next, exposureStarted = exposureStarted)
            .also(::write)
    }

    fun begin(state: RunState, item: CurrentItem): RunState {
        if (state.lifecycle != ProductionRawLikeCampaignExecutionCore.State.ACTIVE || state.current != null) throw Failure("INVALID_CURRENT_ITEM")
        return state.copy(current = item).also(::write)
    }
    fun recoverUncommitted(state: RunState): RunState {
        val item = state.current ?: return state
        if (committed(state, item)) throw Failure("CURRENT_ITEM_ALREADY_COMMITTED")
        return state.copy(current = null, recoveries = state.recoveries + Recovery(item, "UNCOMMITTED_ITEM_REPLAY")).also(::write)
    }
    fun commitCore(state: RunState, record: CoreCommit): RunState = commit(state, CurrentItem(ItemKind.CORE, record.id, record.ordinal)) { it.copy(core = it.core + record) }
    fun commitOracle(state: RunState, record: OracleCommit): RunState = commit(state, CurrentItem(ItemKind.ORACLE, record.id, record.ordinal)) { it.copy(oracles = it.oracles + record) }
    fun commitMetamorphic(state: RunState, record: MetamorphicCommit): RunState = commit(state, CurrentItem(ItemKind.METAMORPHIC, record.id, record.ordinal)) { it.copy(metamorphic = it.metamorphic + record) }
    fun terminal(state: RunState, reason: String?): RunState = transition(state.copy(current = null, terminalReason = reason), ProductionRawLikeCampaignExecutionCore.State.TERMINAL, state.exposureStarted)
    fun recordTerminalReport(state: RunState, path: String, sha256: String): RunState { if (state.lifecycle != ProductionRawLikeCampaignExecutionCore.State.TERMINAL || state.terminalReportSha256 != null) throw Failure("TERMINAL_REPORT_FINALIZATION_INVALID"); return state.copy(terminalReportPath = path, terminalReportSha256 = sha256).also(::write) }

    private fun commit(state: RunState, expected: CurrentItem, mutate: (RunState) -> RunState): RunState {
        if (state.current != expected || committed(state, expected)) throw Failure("INVALID_COMMIT_BOUNDARY")
        return mutate(state).copy(current = null).also(::write)
    }
    private fun committed(state: RunState, item: CurrentItem): Boolean = when (item.kind) { ItemKind.CORE -> state.core.any { it.id == item.id }; ItemKind.ORACLE -> state.oracles.any { it.id == item.id }; ItemKind.METAMORPHIC -> state.metamorphic.any { it.id == item.id } }
    private fun verifyResume(state: RunState, requested: Identity, registry: RegistryBinding) {
        if (state.schemaVersion != SCHEMA_VERSION) throw Failure("UNKNOWN_SCHEMA_VERSION")
        if (state.identity != requested || state.identity.frozenBinding != requested.frozenBinding) throw Failure("BINDING_MISMATCH")
        if (state.registry != registry) throw Failure("REGISTRY_MISMATCH")
        if (state.exposureStarted && state.lifecycle != ProductionRawLikeCampaignExecutionCore.State.ACTIVE && state.lifecycle != ProductionRawLikeCampaignExecutionCore.State.TERMINAL) throw Failure("EXPOSURE_LIFECYCLE_INCONSISTENCY")
    }
    private fun allStates(): List<RunState> {
        if (!Files.exists(root)) return emptyList()
        Files.list(root).use { dirs -> return dirs.filter { Files.isDirectory(it) }.map { directory -> val state = directory.resolve(STATE_FILE); if (!Files.exists(state)) throw Failure("MISSING_RUN_STATE"); read(state) }.toList() }
    }
    private fun statePath(runId: String): Path { if (runId.isBlank() || runId.contains('/') || runId.contains('\\')) throw Failure("INVALID_RUN_ID"); return root.resolve(runId).resolve(STATE_FILE) }
    private fun write(state: RunState) {
        validate(state); val path = statePath(state.identity.runId); Files.createDirectories(path.parent)
        val temporary = Files.createTempFile(path.parent, "run_state_", ".tmp")
        try { FileChannel.open(temporary, WRITE).use { channel -> channel.write(ByteBuffer.wrap(toJson(state).toString().toByteArray(Charsets.UTF_8))); channel.force(true) }; try { Files.move(temporary, path, ATOMIC_MOVE, REPLACE_EXISTING) } catch (e: AtomicMoveNotSupportedException) { throw Failure("ATOMIC_MOVE_UNSUPPORTED") } } finally { Files.deleteIfExists(temporary) }
    }
    private fun read(path: Path): RunState = try { if (!Files.exists(path)) throw Failure("MISSING_RUN_STATE"); fromJson(JSONObject(Files.readAllBytes(path).toString(Charsets.UTF_8))) } catch (e: Failure) { throw e } catch (_: Exception) { throw Failure("MALFORMED_RUN_STATE") }
    private fun validate(s: RunState) { if (s.schemaVersion != SCHEMA_VERSION) throw Failure("UNKNOWN_SCHEMA_VERSION"); if (s.identity.campaignId.isBlank() || s.identity.campaignVersion.isBlank() || s.identity.frozenBinding.isBlank() || s.registry.digest.isBlank()) throw Failure("INVALID_RUN_STATE"); if (s.lifecycle == ProductionRawLikeCampaignExecutionCore.State.ACTIVE && !s.exposureStarted) throw Failure("EXPOSURE_LIFECYCLE_INCONSISTENCY"); if (s.lifecycle == ProductionRawLikeCampaignExecutionCore.State.TERMINAL && s.current != null) throw Failure("TERMINAL_CURRENT_ITEM") }
    private fun toJson(s: RunState) = JSONObject().put("schema_version", s.schemaVersion).put("campaign_id", s.identity.campaignId).put("campaign_version", s.identity.campaignVersion).put("run_id", s.identity.runId).put("frozen_binding", s.identity.frozenBinding).put("execution_core_version", s.identity.executionCoreVersion).put("lifecycle", s.lifecycle.name).put("exposure_started", s.exposureStarted).put("registry_digest", s.registry.digest).put("current", s.current?.let { currentJson(it) } ?: JSONObject.NULL).put("recoveries", JSONArray(s.recoveries.map { JSONObject().put("item", currentJson(it.item)).put("reason", it.reason) })).put("core", JSONArray(s.core.map { JSONObject().put("id", it.id).put("ordinal", it.ordinal).put("classification", it.classification.name).put("passed", it.passed).put("failure_category", it.failureCategory ?: JSONObject.NULL).put("shared_validity_lost", it.sharedValidityLost).put("failure", it.failure ?: JSONObject.NULL).put("payload", it.payload ?: JSONObject.NULL) })).put("oracles", JSONArray(s.oracles.map { JSONObject().put("id", it.id).put("case_id", it.caseId).put("ordinal", it.ordinal).put("oracle_class", it.oracleClass).put("passed", it.passed).put("classification", it.classification ?: JSONObject.NULL).put("observed", it.observed ?: JSONObject.NULL) })).put("metamorphic", JSONArray(s.metamorphic.map { JSONObject().put("id", it.id).put("base_case_id", it.baseCaseId).put("transform_id", it.transformId).put("ordinal", it.ordinal).put("passed", it.passed).put("first_divergent_field", it.firstDivergentField ?: JSONObject.NULL).put("classification", it.classification ?: JSONObject.NULL) })).put("terminal_reason", s.terminalReason ?: JSONObject.NULL).put("terminal_report_path", s.terminalReportPath ?: JSONObject.NULL).put("terminal_report_sha256", s.terminalReportSha256 ?: JSONObject.NULL)
    private fun currentJson(i: CurrentItem) = JSONObject().put("kind", i.kind.name).put("id", i.id).put("ordinal", i.ordinal)
    private fun fromJson(j: JSONObject): RunState {
        val identity = Identity(j.getString("campaign_id"), j.getString("campaign_version"), j.getString("run_id"), j.getString("frozen_binding"), j.getString("execution_core_version")); val state = RunState(j.getString("schema_version"), identity, RegistryBinding(j.getString("registry_digest")), ProductionRawLikeCampaignExecutionCore.State.valueOf(j.getString("lifecycle")), j.getBoolean("exposure_started"), nullableObject(j, "current")?.let(::currentFromJson), array(j, "recoveries").map { Recovery(currentFromJson(it.getJSONObject("item")), it.getString("reason")) }, array(j, "core").map { CoreCommit(it.getString("id"), it.getInt("ordinal"), ProductionRawLikeCampaignExecutionCore.CaseClassification.valueOf(it.getString("classification")), it.getBoolean("passed"), nullableString(it, "failure_category"), it.getBoolean("shared_validity_lost"), nullableString(it, "failure"), nullableString(it, "payload")) }, array(j, "oracles").map { OracleCommit(it.getString("id"), it.getString("case_id"), it.getInt("ordinal"), it.getString("oracle_class"), it.getBoolean("passed"), nullableString(it, "classification"), nullableString(it, "observed")) }, array(j, "metamorphic").map { MetamorphicCommit(it.getString("id"), it.getString("base_case_id"), it.getString("transform_id"), it.getInt("ordinal"), it.getBoolean("passed"), nullableString(it, "first_divergent_field"), nullableString(it, "classification")) }, nullableString(j, "terminal_reason"), nullableString(j, "terminal_report_path"), nullableString(j, "terminal_report_sha256")); validate(state); return state
    }
    private fun currentFromJson(j: JSONObject) = CurrentItem(ItemKind.valueOf(j.getString("kind")), j.getString("id"), j.getInt("ordinal"))
    private fun array(j: JSONObject, field: String): List<JSONObject> { val a = j.getJSONArray(field); return (0 until a.length()).map { a.getJSONObject(it) } }
    private fun nullableObject(j: JSONObject, field: String): JSONObject? = if (j.isNull(field)) null else j.getJSONObject(field)
    private fun nullableString(j: JSONObject, field: String): String? = if (j.isNull(field)) null else j.getString(field)
    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02X".format(it) }
}

internal interface ProductionRawLikeCampaignResultEnvelopeCodec<R> { fun encode(value: R?): String?; fun decode(payload: String?): R? }

internal class ProductionRawLikeCampaignPersistentRunner<C, O, R>(private val store: ProductionRawLikeCampaignRunStore, private val identity: ProductionRawLikeCampaignRunStore.Identity, private val cases: List<ProductionRawLikeCampaignExecutionCore.CaseRegistration<C, O>>, private val comparisons: List<ProductionRawLikeCampaignExecutionCore.ComparisonRegistration<C>>, private val caseExecutor: ProductionRawLikeCampaignExecutionCore.CoreCaseExecutor<C, O, R>, private val oracleEvaluator: ProductionRawLikeCampaignExecutionCore.OracleEvaluator<C, O, R>, private val metamorphicExecutor: ProductionRawLikeCampaignExecutionCore.MetamorphicExecutor<C, O, R>, private val comparator: ProductionRawLikeCampaignExecutionCore.CanonicalComparator<C, R>, private val codec: ProductionRawLikeCampaignResultEnvelopeCodec<R>, private val expected: ProductionRawLikeCampaignExecutionCore.ExpectedCounts) {
    data class InterruptAt(val kind: ProductionRawLikeCampaignRunStore.ItemKind, val id: String)
    class SimulatedInterruption : RuntimeException("SIMULATED_INTERRUPTION")
    data class Summary(val state: ProductionRawLikeCampaignExecutionCore.State, val runId: String, val exposureStarted: Boolean, val coreCount: Int, val oracleCount: Int, val metamorphicCount: Int, val milestoneEligible: Boolean, val stopReason: String?)
    private val registry = store.registryDigest(cases, comparisons)

    fun execute(interruptAt: InterruptAt? = null, stopAfterCommittedCores: Int? = null): Summary {
        var state = store.createOrDiscover(identity, registry)
        if (state.lifecycle == ProductionRawLikeCampaignExecutionCore.State.NOT_STARTED) state = store.transition(state, ProductionRawLikeCampaignExecutionCore.State.READY_FOR_EXPOSURE, false)
        if (state.lifecycle == ProductionRawLikeCampaignExecutionCore.State.READY_FOR_EXPOSURE) state = store.transition(state, ProductionRawLikeCampaignExecutionCore.State.ACTIVE, true)
        if (state.lifecycle == ProductionRawLikeCampaignExecutionCore.State.TERMINAL) return summary(state)
        state = store.recoverUncommitted(state)
        cases.forEachIndexed { index, registration ->
            val existing = state.core.firstOrNull { it.id == registration.id }
            val result = if (existing != null) caseResult(existing) else {
                state = store.begin(state, ProductionRawLikeCampaignRunStore.CurrentItem(ProductionRawLikeCampaignRunStore.ItemKind.CORE, registration.id, index))
                val value = boundaryCase { caseExecutor.execute(registration, context(state)) }
                if (interruptAt == InterruptAt(ProductionRawLikeCampaignRunStore.ItemKind.CORE, registration.id)) throw SimulatedInterruption()
                state = store.commitCore(state, ProductionRawLikeCampaignRunStore.CoreCommit(registration.id, index, value.classification, value.passed, value.failureCategory, value.sharedValidityLost, value.failure, codec.encode(value.value))); value
            }
            registration.oracles.forEachIndexed { oi, oracle -> if (state.oracles.none { it.id == oracle.id }) { val ordinal = index * 1000 + oi; state = store.begin(state, ProductionRawLikeCampaignRunStore.CurrentItem(ProductionRawLikeCampaignRunStore.ItemKind.ORACLE, oracle.id, ordinal)); val verdict = boundaryOracle(oracle) { oracleEvaluator.evaluate(registration, oracle, result, context(state)) }; if (interruptAt == InterruptAt(ProductionRawLikeCampaignRunStore.ItemKind.ORACLE, oracle.id)) throw SimulatedInterruption(); state = store.commitOracle(state, ProductionRawLikeCampaignRunStore.OracleCommit(oracle.id, registration.id, ordinal, oracle.oracleClass, verdict.passed, verdict.classification, verdict.observed)) } }
            if (result.sharedValidityLost) return finish(state, result.failure ?: "SHARED_VALIDITY_LOST")
            if (stopAfterCommittedCores != null && state.core.size >= stopAfterCommittedCores) return summary(state)
        }
        comparisons.forEachIndexed { index, comparison -> if (state.metamorphic.none { it.id == comparison.id }) { val base = state.core.firstOrNull { it.id == comparison.baseCaseId } ?: throw ProductionRawLikeCampaignRunStore.Failure("MISSING_BASE_CASE"); state = store.begin(state, ProductionRawLikeCampaignRunStore.CurrentItem(ProductionRawLikeCampaignRunStore.ItemKind.METAMORPHIC, comparison.id, index)); val transformed = boundaryCase { metamorphicExecutor.execute(comparison, caseResult(base), context(state)) }; val verdict = boundaryComparison(comparison) { comparator.compare(caseResult(base), transformed, comparison, context(state)) }; if (interruptAt == InterruptAt(ProductionRawLikeCampaignRunStore.ItemKind.METAMORPHIC, comparison.id)) throw SimulatedInterruption(); state = store.commitMetamorphic(state, ProductionRawLikeCampaignRunStore.MetamorphicCommit(comparison.id, comparison.baseCaseId, comparison.transform.id, index, verdict.passed, verdict.firstDivergentField, verdict.classification)); if (transformed.sharedValidityLost) return finish(state, transformed.failure ?: "SHARED_VALIDITY_LOST") } }
        return finish(state, null)
    }
    private fun finish(state: ProductionRawLikeCampaignRunStore.RunState, reason: String?): Summary = summary(store.terminal(state, reason))
    private fun context(state: ProductionRawLikeCampaignRunStore.RunState) = ProductionRawLikeCampaignExecutionCore.ExecutionContext(state.lifecycle, state.exposureStarted, state.core.size, state.oracles.size, state.metamorphic.size)
    private fun caseResult(record: ProductionRawLikeCampaignRunStore.CoreCommit): ProductionRawLikeCampaignExecutionCore.CaseResult<R> = ProductionRawLikeCampaignExecutionCore.CaseResult(codec.decode(record.payload), record.classification, record.passed, record.failureCategory, record.sharedValidityLost, record.failure)
    private fun boundaryCase(block: () -> ProductionRawLikeCampaignExecutionCore.CaseResult<R>): ProductionRawLikeCampaignExecutionCore.CaseResult<R> = try { block() } catch (t: Throwable) { ProductionRawLikeCampaignExecutionCore.CaseResult(null, ProductionRawLikeCampaignExecutionCore.CaseClassification.FAILURE, false, "INFRASTRUCTURE_FAILURE", failure = t.javaClass.simpleName) }
    private fun boundaryOracle(oracle: ProductionRawLikeCampaignExecutionCore.OracleRegistration<O>, block: () -> ProductionRawLikeCampaignExecutionCore.OracleVerdict) = try { block() } catch (t: Throwable) { ProductionRawLikeCampaignExecutionCore.OracleVerdict(oracle.id, oracle.oracleClass, false, "INFRASTRUCTURE_FAILURE", t.javaClass.simpleName) }
    private fun boundaryComparison(comparison: ProductionRawLikeCampaignExecutionCore.ComparisonRegistration<C>, block: () -> ProductionRawLikeCampaignExecutionCore.ComparisonVerdict) = try { block() } catch (t: Throwable) { ProductionRawLikeCampaignExecutionCore.ComparisonVerdict(comparison.id, false, t.javaClass.simpleName, "INFRASTRUCTURE_FAILURE") }
    private fun summary(state: ProductionRawLikeCampaignRunStore.RunState): Summary { val failures = state.core.filter { !it.passed }.map { it.failureCategory ?: "CASE_FAILURE" } + state.oracles.filter { !it.passed }.map { it.classification ?: "ORACLE_FAILURE" } + state.metamorphic.filter { !it.passed }.map { it.classification ?: "COMPARISON_FAILURE" }; val eligible = state.lifecycle == ProductionRawLikeCampaignExecutionCore.State.TERMINAL && state.terminalReason == null && state.core.size == expected.cores && state.oracles.size == expected.oracles && state.metamorphic.size == expected.comparisons && failures.isEmpty(); return Summary(state.lifecycle, state.identity.runId, state.exposureStarted, state.core.size, state.oracles.size, state.metamorphic.size, eligible, state.terminalReason) }
}


