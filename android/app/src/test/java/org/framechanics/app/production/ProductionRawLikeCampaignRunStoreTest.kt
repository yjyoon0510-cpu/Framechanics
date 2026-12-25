package org.framechanics.app.production

import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProductionRawLikeCampaignRunStoreTest {
    internal data class Fixture(val runner: ProductionRawLikeCampaignPersistentRunner<String, String, String>, val coreCalls: MutableMap<String, Int>, val oracleCalls: MutableMap<String, Int>, val comparisonCalls: MutableMap<String, Int>)

    internal fun fixture(root: Path, runId: String = "run_a", binding: String = "binding_a", order: List<Int> = (1..12).toList(), fail: Int? = null, shared: Int? = null, oracleFail: String? = null, comparisonFail: String? = null): Fixture {
        val coreCalls = linkedMapOf<String, Int>(); val oracleCalls = linkedMapOf<String, Int>(); val comparisonCalls = linkedMapOf<String, Int>()
        val cases = order.map { n -> ProductionRawLikeCampaignExecutionCore.CaseRegistration("dummy_case_$n", n.toLong(), "input_$n", (1..3).map { o -> ProductionRawLikeCampaignExecutionCore.OracleRegistration("oracle_${n}_$o", "dummy_oracle", "contract_${n}_$o") }) }
        val comparisons = (1..11).map { n -> ProductionRawLikeCampaignExecutionCore.ComparisonRegistration("dummy_comparison_$n", "dummy_case_${(n - 1) % 12 + 1}", ProductionRawLikeCampaignExecutionCore.TransformRegistration(if (n == 4) "dummy_transform_resource_order" else "dummy_transform_$n", "transform_$n")) }
        val runner = ProductionRawLikeCampaignPersistentRunner(
            ProductionRawLikeCampaignRunStore(root), ProductionRawLikeCampaignRunStore.Identity("dummy_campaign", "0.0", runId, binding, "generic_core_v1"), cases, comparisons,
            { registration, _ -> val n = registration.input.substringAfterLast('_').toInt(); coreCalls[registration.id] = (coreCalls[registration.id] ?: 0) + 1; ProductionRawLikeCampaignExecutionCore.CaseResult(registration.input, if (n == fail) ProductionRawLikeCampaignExecutionCore.CaseClassification.FAILURE else ProductionRawLikeCampaignExecutionCore.CaseClassification.PASS_RESULT, n != fail, if (n == fail) "DUMMY_FAILURE" else null, n == shared, if (n == shared) "shared" else null) },
            { _, oracle, _, _ -> oracleCalls[oracle.id] = (oracleCalls[oracle.id] ?: 0) + 1; ProductionRawLikeCampaignExecutionCore.OracleVerdict(oracle.id, oracle.oracleClass, oracle.id != oracleFail, if (oracle.id == oracleFail) "TEST_ORACLE_DEFECT" else null, "dummy") },
            { _, base, _ -> base },
            { _, _, comparison, _ -> comparisonCalls[comparison.id] = (comparisonCalls[comparison.id] ?: 0) + 1; ProductionRawLikeCampaignExecutionCore.ComparisonVerdict(comparison.id, comparison.id != comparisonFail, if (comparison.id == comparisonFail) "resource_state" else null, if (comparison.id == comparisonFail) "SCIENTIFIC_CONTRACT_VIOLATION" else null) },
            object : ProductionRawLikeCampaignResultEnvelopeCodec<String> { override fun encode(value: String?) = value; override fun decode(payload: String?) = payload },
            ProductionRawLikeCampaignExecutionCore.ExpectedCounts(12, 36, 11),
        )
        return Fixture(runner, coreCalls, oracleCalls, comparisonCalls)
    }

    @Test fun completeDummyRunPersistsExactCountsAndOrder() = withRoot { root ->
        val f = fixture(root); val summary = f.runner.execute(); val state = ProductionRawLikeCampaignRunStore(root).reload("run_a")
        assertEquals(ProductionRawLikeCampaignExecutionCore.State.TERMINAL, summary.state); assertTrue(summary.exposureStarted); assertTrue(summary.milestoneEligible); assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), state.core.map { it.ordinal }); assertEquals(12, state.core.size); assertEquals(36, state.oracles.size); assertEquals(11, state.metamorphic.size)
    }
    @Test fun committedCoreItemsSkipOnSameRunResume() = withRoot { root ->
        val first = fixture(root); first.runner.execute(stopAfterCommittedCores = 4); val second = fixture(root); val summary = second.runner.execute()
        assertEquals(ProductionRawLikeCampaignExecutionCore.State.TERMINAL, summary.state); assertTrue(summary.exposureStarted); assertEquals("run_a", summary.runId); assertTrue((1..4).all { (first.coreCalls["dummy_case_$it"] ?: 0) == 1 && !second.coreCalls.containsKey("dummy_case_$it") })
    }
    @Test fun uncommittedCoreReplaysWithRecoveryRecord() = withRoot { root ->
        val first = fixture(root); assertFails { first.runner.execute(ProductionRawLikeCampaignPersistentRunner.InterruptAt(ProductionRawLikeCampaignRunStore.ItemKind.CORE, "dummy_case_4")) }; val second = fixture(root); second.runner.execute(); val state = ProductionRawLikeCampaignRunStore(root).reload("run_a")
        assertEquals(1, first.coreCalls["dummy_case_1"]); assertEquals(1, first.coreCalls["dummy_case_3"]); assertEquals(1, first.coreCalls["dummy_case_4"]); assertEquals(1, second.coreCalls["dummy_case_4"]); assertEquals("dummy_case_4", state.recoveries.single().item.id); assertTrue(state.exposureStarted)
    }
    @Test fun committedOraclesAreNotReevaluatedOnResume() = withRoot { root ->
        val first = fixture(root); first.runner.execute(stopAfterCommittedCores = 1); val second = fixture(root); second.runner.execute()
        assertTrue((1..3).all { first.oracleCalls["oracle_1_$it"] == 1 && !second.oracleCalls.containsKey("oracle_1_$it") })
    }
    @Test fun committedMetamorphicsSkipAndInterruptedOneReplays() = withRoot { root ->
        val first = fixture(root); assertFails { first.runner.execute(ProductionRawLikeCampaignPersistentRunner.InterruptAt(ProductionRawLikeCampaignRunStore.ItemKind.METAMORPHIC, "dummy_comparison_4")) }; val second = fixture(root); second.runner.execute()
        assertTrue((1..3).all { first.comparisonCalls["dummy_comparison_$it"] == 1 && !second.comparisonCalls.containsKey("dummy_comparison_$it") }); assertEquals(1, first.comparisonCalls["dummy_comparison_4"]); assertEquals(1, second.comparisonCalls["dummy_comparison_4"])
    }
    @Test fun activeRunRequiresResumeRatherThanSecondRun() = withRoot { root ->
        fixture(root).runner.execute(stopAfterCommittedCores = 1); val second = fixture(root, runId = "run_b"); assertFailure("RESUME_REQUIRED") { second.runner.execute() }
    }
    @Test fun terminalRunConsumesOneShotAllowance() = withRoot { root ->
        fixture(root).runner.execute(); assertFailure("TERMINAL_RUN_EXISTS") { fixture(root, runId = "run_b").runner.execute() }
    }
    @Test fun multipleActiveRunCorruptionFailsClosed() = withRoot { root ->
        fixture(root).runner.execute(stopAfterCommittedCores = 1); val source = root.resolve("run_a").resolve("run_state.json"); val duplicate = root.resolve("run_b").resolve("run_state.json"); Files.createDirectories(duplicate.parent); val json = JSONObject(Files.readAllBytes(source).toString(Charsets.UTF_8)).put("run_id", "run_b"); Files.write(duplicate, json.toString().toByteArray(Charsets.UTF_8)); assertFailure("MULTIPLE_ACTIVE_RUNS") { fixture(root, runId = "run_c").runner.execute() }
    }
    @Test fun bindingMismatchFailsBeforeCallbacks() = withRoot { root ->
        fixture(root).runner.execute(stopAfterCommittedCores = 1); val changed = fixture(root, binding = "binding_b"); assertFailure("BINDING_MISMATCH") { changed.runner.execute() }; assertTrue(changed.coreCalls.isEmpty())
    }
    @Test fun registryMismatchFailsBeforeCallbacks() = withRoot { root ->
        fixture(root).runner.execute(stopAfterCommittedCores = 1); val changed = fixture(root, order = listOf(2, 1) + (3..12).toList()); assertFailure("REGISTRY_MISMATCH") { changed.runner.execute() }; assertTrue(changed.coreCalls.isEmpty())
    }
    @Test fun malformedStateFailsClosed() = withRoot { root ->
        fixture(root).runner.execute(stopAfterCommittedCores = 1); Files.write(root.resolve("run_a").resolve("run_state.json"), "{".toByteArray(Charsets.UTF_8)); assertFailure("MALFORMED_RUN_STATE") { fixture(root).runner.execute() }
    }
    @Test fun unknownSchemaFailsClosed() = withRoot { root ->
        fixture(root).runner.execute(stopAfterCommittedCores = 1); val path = root.resolve("run_a").resolve("run_state.json"); val json = JSONObject(Files.readAllBytes(path).toString(Charsets.UTF_8)).put("schema_version", "unknown_schema"); Files.write(path, json.toString().toByteArray(Charsets.UTF_8)); assertFailure("UNKNOWN_SCHEMA_VERSION") { fixture(root).runner.execute() }
    }
    @Test fun missingStateFileInExistingRunDirectoryFailsClosed() = withRoot { root ->
        Files.createDirectories(root.resolve("run_a")); assertFailure("MISSING_RUN_STATE") { fixture(root).runner.execute() }
    }
    @Test fun terminalMutationAndExposureRegressionFailClosed() = withRoot { root ->
        fixture(root).runner.execute(); val store = ProductionRawLikeCampaignRunStore(root); val terminal = store.reload("run_a"); assertFailure("TERMINAL_IMMUTABLE") { store.transition(terminal, ProductionRawLikeCampaignExecutionCore.State.ACTIVE, true) }
        val activeRoot = Files.createTempDirectory("framechanics-active-"); try { fixture(activeRoot).runner.execute(stopAfterCommittedCores = 1); val active = ProductionRawLikeCampaignRunStore(activeRoot).reload("run_a"); assertFailure("EXPOSURE_MONOTONICITY_VIOLATION") { ProductionRawLikeCampaignRunStore(activeRoot).transition(active, ProductionRawLikeCampaignExecutionCore.State.TERMINAL, false) } } finally { deleteTree(activeRoot) }
    }
    @Test fun isolatedFailureSurvivesInterruptAndSharedFailureStopsDurably() = withRoot { root ->
        val first = fixture(root, fail = 4); first.runner.execute(stopAfterCommittedCores = 5); val summary = fixture(root, fail = 4).runner.execute(); assertFalse(summary.milestoneEligible); assertEquals("DUMMY_FAILURE", ProductionRawLikeCampaignRunStore(root).reload("run_a").core.single { it.id == "dummy_case_4" }.failureCategory)
        val sharedRoot = Files.createTempDirectory("framechanics-shared-"); try { val shared = fixture(sharedRoot, shared = 3); val stopped = shared.runner.execute(); val state = ProductionRawLikeCampaignRunStore(sharedRoot).reload("run_a"); assertEquals(ProductionRawLikeCampaignExecutionCore.State.TERMINAL, stopped.state); assertEquals("shared", state.terminalReason); assertFalse(shared.coreCalls.containsKey("dummy_case_4")); assertFailure("TERMINAL_RUN_EXISTS") { fixture(sharedRoot, runId = "run_b", shared = 3).runner.execute() } } finally { deleteTree(sharedRoot) }
    }

    private fun assertFails(block: () -> Unit) = assertTrue(runCatching(block).isFailure)
    private fun assertFailure(code: String, block: () -> Unit) { val error = runCatching(block).exceptionOrNull() as? ProductionRawLikeCampaignRunStore.Failure; assertNotNull(error); assertEquals(code, error!!.code) }
    private fun withRoot(block: (Path) -> Unit) { val root = Files.createTempDirectory("framechanics-run-store-"); try { block(root) } finally { deleteTree(root) } }
    private fun deleteTree(root: Path) { if (Files.exists(root)) Files.walk(root).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } } }
}
