package org.framechanics.app.result

import java.io.File
import java.lang.reflect.Modifier
import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.gate6.generalized.GeneralizedModalSyntheticFixture
import org.framechanics.app.gate6.modal.GeneralizedModalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalHandoffFactory
import org.framechanics.app.gate7.global.GeneralizedGlobalLineageExecutor
import org.framechanics.app.gate7.global.GeneralizedSharedLatentInputAdmission
import org.framechanics.app.gate8.material.GeneralizedMassMaterialInputAdmission
import org.framechanics.app.gate8.material.GeneralizedMassMaterialLineageExecutor
import org.framechanics.app.gate8.material.LineageBoundGeneralizedMassMaterialProduct
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScientificCoordinatorValidationTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `derived execution IDs cannot be path components or reserved names`() {
        val request = accepted(session("synthetic_session"))
        val derived = temporary.newFolder("unsafe_execution_ids")
        for (id in listOf(".", "..", "a/b", "../escape", "CON", "é")) {
            assertThrows(IllegalArgumentException::class.java) {
                ScientificDerivedStore(derived) { id }.createRun(request)
            }
        }
        assertFalse(File(derived.parentFile, "escape").exists())
    }

    @Test fun `strict submit admission binds exact finalized raw session and configuration`() {
        val session = session(); val config = configuration()
        val admission = SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, config)
        assertTrue(admission is SubmitScientificAdmission.Accepted)
        val request = (admission as SubmitScientificAdmission.Accepted).request
        assertEquals(session.name, request.sessionId); assertEquals(64, request.cacheKey.length); assertEquals(64, request.rawRootDigest.length)
        assertTrue(SubmitScientificExecutionRequest::class.java.declaredConstructors.none { Modifier.isPublic(it.modifiers) })
        session.resolve("raw/video.mp4").appendBytes(byteArrayOf(9))
        assertTrue(SubmitScientificExecutionAdmission.admit(session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, config) is SubmitScientificAdmission.Rejected)
    }

    @Test fun `preregistered registry has fixed forty five cases and required families`() {
        val registry = listOf(File("../testdata/coordinator/cases_v1.json"), File("../../testdata/coordinator/cases_v1.json"),
            File("testdata/coordinator/cases_v1.json")).first { it.isFile }
        val root = JSONObject(registry.readText())
        val cases = root.getJSONArray("cases"); assertEquals(45, cases.length())
        val templates = (0 until cases.length()).map { cases.getJSONObject(it).getString("template") }.toSet()
        assertTrue(templates.containsAll(setOf("complete_scalar", "relative_mass", "property_manifold", "multiple_hypotheses",
            "scientific_refusal", "not_identifiable", "model_inadequate", "resource_limited", "interrupted", "stale_cache",
            "corrupt_evidence", "forbidden_promotion", "manual_bypass", "unit_violation", "gauge_violation", "implementation_failure")))
    }

    @Test fun `failure taxonomy and optional branches propagate without conflation`() {
        val cases = listOf(
            ScientificStageStatus.NOT_IDENTIFIABLE to ScientificFailureCategory.NOT_IDENTIFIABLE,
            ScientificStageStatus.INSUFFICIENT_DATA to ScientificFailureCategory.INSUFFICIENT_DATA,
            ScientificStageStatus.MODEL_INADEQUATE to ScientificFailureCategory.MODEL_INADEQUACY,
            ScientificStageStatus.REFUSED to ScientificFailureCategory.SCIENTIFIC_REFUSAL,
            ScientificStageStatus.RESOURCE_LIMITED to ScientificFailureCategory.RESOURCE_LIMIT,
            ScientificStageStatus.FAILED_IMPLEMENTATION to ScientificFailureCategory.IMPLEMENTATION_FAILURE)
        cases.forEach { (status, category) ->
            val trace = ScientificStagePropagation.trace("e", "s", listOf(ScientificStagePropagation.record(
                ScientificStageId.GATE5_MECHANICS, status, category)))
            assertTrue(category in trace.failureCategories)
            if (status == ScientificStageStatus.FAILED_IMPLEMENTATION) assertEquals(status, trace.overallStatus)
        }
        val optional = ScientificStagePropagation.trace("e", "s", listOf(
            ScientificStagePropagation.record(ScientificStageId.GATE1_ADMISSION, ScientificStageStatus.COMPLETE),
            ScientificStagePropagation.record(ScientificStageId.GATE6_ACOUSTICS, ScientificStageStatus.NOT_APPLICABLE),
            ScientificStagePropagation.record(ScientificStageId.GATE8_MASS_MATERIAL, ScientificStageStatus.PARTIAL)))
        assertFalse(ScientificFailureCategory.IMPLEMENTATION_FAILURE in optional.failureCategories)
    }

    @Test fun `resource pruning is explicit and never exhaustive`() {
        val pruning = ScientificPruningAccounting(ScientificStageId.GATE7_GLOBAL, 100, 12, 88,
            listOf("DECLARED_RESOURCE_BUDGET"), "log_evidence_not_probability", false)
        val trace = ScientificStagePropagation.trace("e", "s", listOf(ScientificStagePropagation.record(ScientificStageId.GATE7_GLOBAL,
            ScientificStageStatus.RESOURCE_LIMITED, ScientificFailureCategory.RESOURCE_LIMIT, pruning = pruning)))
        assertEquals(ScientificStageStatus.RESOURCE_LIMITED, trace.overallStatus); assertTrue(trace.incompleteHypothesisCoverage)
    }

    @Test fun `Gate8 result preserves full condition scope and roundtrips exactly`() {
        val bundle = ScientificResultCoordinator.coordinate(gate8())
        assertTrue(bundle.entries.isNotEmpty()); assertTrue(bundle.entries.all { it.conditionSet.globalHypothesisId == it.globalHypothesisId })
        assertTrue(bundle.entries.all { it.sourceScientificNodeIds.isNotEmpty() && it.derivationSha256.length == 64 })
        assertTrue(bundle.auditDiagnostics.contains("UNIT_AND_GAUGE_SAFETY_VERIFIED"))
        val decoded = ScientificResultBundleCodec.decode(ScientificResultBundleCodec.encode(bundle))
        assertEquals(bundle, decoded)
        assertEquals(bundle.deterministicSummary, ScientificResultSummarizer.summarize(bundle.copy(entries = bundle.entries.reversed())))
    }

    @Test fun `submit executor finalizes analytic chain but production route cannot accept intermediates`() {
        val request = accepted(session("synthetic_session"))
        val records = ScientificStageId.entries.filter { it !in setOf(ScientificStageId.DERIVED_PERSISTENCE, ScientificStageId.RESULT_COORDINATOR) }
            .map { ScientificStagePropagation.record(it, if (it == ScientificStageId.GATE1_ADMISSION) ScientificStageStatus.ADMITTED else ScientificStageStatus.COMPLETE) }
        val result = SubmitSafeScientificExecutor.analytic { CanonicalScientificPipelineRun(records, gate8()) }.execute(request)
        assertTrue(result.finalizable); assertTrue(result.bundle != null); assertEquals(ScientificStageStatus.COMPLETE, result.trace.overallStatus)
        assertTrue(SubmitSafeScientificExecutor::class.java.declaredConstructors.none { Modifier.isPublic(it.modifiers) && !it.isSynthetic })
        val production = SubmitSafeScientificExecutor.production().execute(request)
        assertFalse(production.finalizable)
        assertTrue(production.bundle == null)
        assertTrue(production.trace.failureCategories.contains(ScientificFailureCategory.CORRUPT_EVIDENCE))
    }

    @Test fun `derived store is atomic immutable cache bound and interruption safe`() {
        val request = accepted(session("synthetic_session")); val derived = temporary.newFolder("derived")
        val store = ScientificDerivedStore(derived) { "fixed_execution" }; val run = store.createRun(request)
        assertTrue(store.reusableWorkingState(run.directory, request)); assertTrue(store.readFinal(run.directory, request) is ScientificCacheRead.Miss)
        val records = ScientificStageId.entries.filter { it !in setOf(ScientificStageId.DERIVED_PERSISTENCE, ScientificStageId.RESULT_COORDINATOR) }
            .map { ScientificStagePropagation.record(it, ScientificStageStatus.COMPLETE) }
        val result = SubmitSafeScientificExecutor.analytic { CanonicalScientificPipelineRun(records, gate8()) }.execute(request)
        val outside = temporary.newFolder("forged_run_${request.cacheKey}")
        assertThrows(IllegalArgumentException::class.java) {
            store.finalize(run.copy(directory = outside), request, result)
        }
        assertFalse(File(outside, "scientific_result.json").exists())
        val output = store.finalize(run, request, result); assertTrue(output.isFile)
        val hit = store.readFinal(run.directory, request); assertTrue(hit is ScientificCacheRead.Hit)
        assertEquals(result.bundle, (hit as ScientificCacheRead.Hit).bundle)
        output.appendText("altered"); assertTrue(store.readFinal(run.directory, request) is ScientificCacheRead.Rejected)
        assertTrue(run.directory.canonicalPath.startsWith(derived.canonicalPath)); assertFalse(run.directory.canonicalPath.startsWith(request.admittedSession.sessionDirectory.canonicalPath))
    }

    @Test fun `submit safe transaction performs audited derived only finalization`() {
        val request = accepted(session("synthetic_session")); val derived = temporary.newFolder("transaction_derived")
        val records = ScientificStageId.entries.filter { it !in setOf(ScientificStageId.DERIVED_PERSISTENCE, ScientificStageId.RESULT_COORDINATOR) }
            .map { ScientificStagePropagation.record(it, ScientificStageStatus.COMPLETE) }
        val transaction = SubmitSafeScientificExecutor.analytic { CanonicalScientificPipelineRun(records, gate8()) }
            .executeAndPersist(request, ScientificDerivedStore(derived) { "transaction_execution" })
        assertTrue(transaction.result.finalizable); assertTrue(transaction.finalProductFile?.isFile == true)
        assertTrue(transaction.cacheRead is ScientificCacheRead.Hit)
        assertEquals(ScientificStageStatus.COMPLETE, transaction.result.trace.records.single { it.stage == ScientificStageId.DERIVED_PERSISTENCE }.status)
    }

    @Test fun `terminal refusal trace persists immutably without becoming a partial scientific result`() {
        val request = accepted(session("refusal_session")); val derived = temporary.newFolder("refusal_derived")
        val records = listOf(
            ScientificStagePropagation.record(ScientificStageId.GATE1_ADMISSION, ScientificStageStatus.ADMITTED),
            ScientificStagePropagation.record(ScientificStageId.GATE4_EVENT_CAUSE, ScientificStageStatus.NOT_IDENTIFIABLE,
                ScientificFailureCategory.NOT_IDENTIFIABLE, listOf("EVENT_CAUSE_ALTERNATIVES_RETAINED")),
            ScientificStagePropagation.record(ScientificStageId.GATE5_MECHANICS, ScientificStageStatus.REFUSED,
                ScientificFailureCategory.SCIENTIFIC_REFUSAL, listOf("METRIC_SCALE_NOT_ADMITTED")),
        )
        val transaction = SubmitSafeScientificExecutor.analytic { CanonicalScientificPipelineRun(records, null) }
            .executeAndPersist(request, ScientificDerivedStore(derived) { "refusal_execution" })
        assertFalse(transaction.result.finalizable); assertTrue(transaction.result.bundle == null)
        assertTrue(transaction.finalProductFile == null); assertTrue(transaction.finalTraceFile?.isFile == true)
        assertTrue(transaction.traceCacheRead is ScientificTraceCacheRead.Hit)
        val trace = (transaction.traceCacheRead as ScientificTraceCacheRead.Hit).trace
        assertEquals(ScientificStageStatus.PARTIAL, trace.overallStatus)
        assertEquals(ScientificStageStatus.COMPLETE, trace.records.single { it.stage == ScientificStageId.DERIVED_PERSISTENCE }.status)
        assertTrue(trace.records.single { it.stage == ScientificStageId.GATE4_EVENT_CAUSE }.diagnostics.contains("EVENT_CAUSE_ALTERNATIVES_RETAINED"))
        transaction.finalTraceFile!!.appendText("altered")
        val run = transaction.finalTraceFile!!.parentFile
        assertTrue(ScientificDerivedStore(derived).readFinalTrace(run, request) is ScientificTraceCacheRead.Rejected)
    }

    /** V5 executable binding for RV06; deliberately excludes the RV08 mutation. */
    @Test fun `RV06 terminal refusal persists without partial scientific result`() {
        val transaction = refusalTraceTransaction("rv06")
        assertFalse(transaction.result.finalizable); assertTrue(transaction.result.bundle == null)
        assertTrue(transaction.finalProductFile == null); assertTrue(transaction.finalTraceFile?.isFile == true)
        val trace = (transaction.traceCacheRead as ScientificTraceCacheRead.Hit).trace
        assertEquals(ScientificStageStatus.PARTIAL, trace.overallStatus)
        assertEquals(ScientificStageStatus.COMPLETE, trace.records.single { it.stage == ScientificStageId.DERIVED_PERSISTENCE }.status)
        assertTrue(trace.records.single { it.stage == ScientificStageId.GATE4_EVENT_CAUSE }.diagnostics.contains("EVENT_CAUSE_ALTERNATIVES_RETAINED"))
    }

    /** V5 executable binding for RV08; changes bytes only after finalization, never its digest. */
    @Test fun `RV08 altered terminal trace fails integrity readback`() {
        val request = accepted(session("rv08_bound_session")); val derived = temporary.newFolder("rv08_bound_derived")
        val bound = SubmitSafeScientificExecutor.analytic { CanonicalScientificPipelineRun(refusalRecords(), null) }
            .executeAndPersist(request, ScientificDerivedStore(derived) { "rv08_bound_execution" })
        assertTrue(bound.traceCacheRead is ScientificTraceCacheRead.Hit)
        val boundFile = requireNotNull(bound.finalTraceFile); boundFile.appendText("altered")
        val rejected = ScientificDerivedStore(derived).readFinalTrace(boundFile.parentFile, request)
        assertTrue(rejected is ScientificTraceCacheRead.Rejected)
        assertEquals("ALTERED_EXECUTION_TRACE", (rejected as ScientificTraceCacheRead.Rejected).reason)
    }

    @Test fun `RV07 terminal trace persistence roundtrip preserves semantic identity`() {
        val request = accepted(session("rv07_roundtrip_session")); val derived = temporary.newFolder("rv07_roundtrip_derived")
        val records = listOf(
            ScientificStagePropagation.record(ScientificStageId.GATE1_ADMISSION, ScientificStageStatus.ADMITTED,
                diagnostics = listOf("RAW_PROVENANCE_BOUND"), sourceNodeIds = listOf("raw:rv07")),
            ScientificStagePropagation.record(ScientificStageId.GATE4_EVENT_CAUSE, ScientificStageStatus.NOT_IDENTIFIABLE,
                ScientificFailureCategory.NOT_IDENTIFIABLE, listOf("EVENT_CAUSE_ALTERNATIVES_RETAINED", "RELATIVE_SCORES_NOT_PROBABILITIES"),
                sourceNodeIds = listOf("world:rv07"), resultNodeIds = listOf("event:rv07"),
                pruning = ScientificPruningAccounting(ScientificStageId.GATE4_EVENT_CAUSE, 4, 2, 2, listOf("DECLARED_EVENT_BUDGET"),
                    "RELATIVE_SCORE_NOT_PROBABILITY", false)),
            ScientificStagePropagation.record(ScientificStageId.GATE5_MECHANICS, ScientificStageStatus.REFUSED,
                ScientificFailureCategory.SCIENTIFIC_REFUSAL, listOf("METRIC_SCALE_NOT_ADMITTED"), sourceNodeIds = listOf("event:rv07")),
        )
        val transaction = SubmitSafeScientificExecutor.analytic { CanonicalScientificPipelineRun(records, null) }
            .executeAndPersist(request, ScientificDerivedStore(derived) { "rv07_roundtrip_execution" })

        val original = transaction.result.trace
        val read = transaction.traceCacheRead as ScientificTraceCacheRead.Hit
        val restored = read.trace
        assertEquals(original, restored)
        assertEquals(original.executionId, restored.executionId); assertEquals(original.sessionId, restored.sessionId)
        assertEquals(original.overallStatus, restored.overallStatus); assertEquals(original.failureCategories, restored.failureCategories)
        assertEquals(original.incompleteHypothesisCoverage, restored.incompleteHypothesisCoverage)
        assertEquals(original.records, restored.records)
        assertTrue(restored.records.single { it.stage == ScientificStageId.GATE4_EVENT_CAUSE }.diagnostics
            .contains("EVENT_CAUSE_ALTERNATIVES_RETAINED"))
        assertEquals(original.records.single { it.stage == ScientificStageId.GATE4_EVENT_CAUSE }.pruning,
            restored.records.single { it.stage == ScientificStageId.GATE4_EVENT_CAUSE }.pruning)
        assertTrue(transaction.finalTraceFile!!.isFile)
    }

    private fun refusalTraceTransaction(label: String): PersistedSubmitScientificExecution {
        val request = accepted(session("${label}_session")); val derived = temporary.newFolder("${label}_derived")
        return SubmitSafeScientificExecutor.analytic { CanonicalScientificPipelineRun(refusalRecords(), null) }
            .executeAndPersist(request, ScientificDerivedStore(derived) { "${label}_execution" })
    }

    private fun refusalRecords() = listOf(
        ScientificStagePropagation.record(ScientificStageId.GATE1_ADMISSION, ScientificStageStatus.ADMITTED),
        ScientificStagePropagation.record(ScientificStageId.GATE4_EVENT_CAUSE, ScientificStageStatus.NOT_IDENTIFIABLE,
            ScientificFailureCategory.NOT_IDENTIFIABLE, listOf("EVENT_CAUSE_ALTERNATIVES_RETAINED")),
        ScientificStagePropagation.record(ScientificStageId.GATE5_MECHANICS, ScientificStageStatus.REFUSED,
            ScientificFailureCategory.SCIENTIFIC_REFUSAL, listOf("METRIC_SCALE_NOT_ADMITTED")),
    )

    @Test fun `terminal trace codec rejects an unknown schema version`() {
        val trace = ScientificStagePropagation.trace("trace", "session", listOf(ScientificStagePropagation.record(
            ScientificStageId.GATE4_EVENT_CAUSE, ScientificStageStatus.INSUFFICIENT_DATA,
            ScientificFailureCategory.INSUFFICIENT_DATA, listOf("NO_RETAINED_WORLD_ALTERNATIVE"))))
        val encoded = JSONObject(ScientificResultBundleCodec.encodeTrace(trace)).put("schema_version", "999.0.0")
        try {
            ScientificResultBundleCodec.decodeTrace(encoded.toString())
            org.junit.Assert.fail("unknown trace schema version must fail closed")
        } catch (expected: IllegalArgumentException) {
            assertEquals("TRACE_VERSION_MISMATCH", expected.message)
        }
    }

    @Test fun `cross session scientific product is refused before coordination or persistence`() {
        val request = accepted(session("different_session"))
        val result = SubmitSafeScientificExecutor.analytic { CanonicalScientificPipelineRun(emptyList(), gate8()) }.execute(request)
        assertFalse(result.finalizable); assertTrue(result.bundle == null)
        assertTrue(ScientificFailureCategory.CORRUPT_EVIDENCE in result.trace.failureCategories)
        assertTrue("CROSS_SESSION_SCIENTIFIC_PRODUCT_REFUSED" in result.diagnostics)
    }

    @Test fun `twenty caller bypass patterns remain impossible or rejected`() {
        val checks = listOf(
            SubmitScientificExecutionRequest::class.java.declaredConstructors.none { Modifier.isPublic(it.modifiers) },
            SubmitSafeScientificExecutor::class.java.declaredConstructors.none { Modifier.isPublic(it.modifiers) && !it.isSynthetic },
            ScientificPipelineConfiguration::class.java.methods.none { it.name.contains("intermediate", true) },
            SubmitScientificExecutionRequest::class.java.declaredFields.none { it.name.contains("gate8Product") },
            SubmitScientificExecutionRequest::class.java.declaredFields.none { it.name.contains("massValue") },
            SubmitScientificExecutionRequest::class.java.declaredFields.none { it.name.contains("materialValue") },
            SubmitScientificExecutionRequest::class.java.declaredFields.none { it.name.contains("confidence") },
            ProductScientificTarget.entries.none { it.name.contains("SEMANTIC") },
            ScientificUncertaintyKind.entries.none { it.name == "CONFIDENCE" },
            ScientificStageStatus.entries.contains(ScientificStageStatus.NOT_IDENTIFIABLE),
            ScientificStageStatus.entries.contains(ScientificStageStatus.FAILED_IMPLEMENTATION),
            ScientificFailureCategory.entries.contains(ScientificFailureCategory.CORRUPT_EVIDENCE),
            ScientificFailureCategory.entries.contains(ScientificFailureCategory.RESOURCE_LIMIT),
            ScientificTargetAvailability.entries.contains(ScientificTargetAvailability.NOT_REQUESTED),
            ScientificResultStrength.entries.contains(ScientificResultStrength.PROPERTY_MANIFOLD),
            ScientificResultStrength.entries.contains(ScientificResultStrength.MULTIPLE_CONDITIONAL_HYPOTHESES),
            SubmitScientificExecutionRequest::class.java.methods.none { it.name.startsWith("set") },
            ScientificResultCoordinator::class.java.methods.filter { it.name == "coordinate" }.all { it.parameterCount == 1 },
            ScientificDerivedStore::class.java.methods.none { it.name.contains("raw", true) && it.name.contains("write", true) },
            ScientificResultBundle::class.java.declaredFields.none { it.name == "confidencePercentage" })
        assertEquals(20, checks.size); assertTrue("failed bypass checks=${checks.withIndex().filterNot { it.value }.map { it.index + 1 }}", checks.all { it })
    }

    private fun configuration() = ScientificPipelineConfiguration(gateAlgorithmVersions = (1..8).associate { "gate$it" to "frozen-1.0.0" })
    private fun accepted(session: File): SubmitScientificExecutionRequest = (SubmitScientificExecutionAdmission.admit(
        session, ScientificExecutionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, configuration()) as SubmitScientificAdmission.Accepted).request

    private fun gate8(): LineageBoundGeneralizedMassMaterialProduct = frozenGate8

    private fun session(id: String = "session_${System.nanoTime()}"): File {
        val directory = temporary.newFolder(id); val video = directory.resolve("raw/video.mp4").also { requireNotNull(it.parentFile).mkdirs(); it.writeBytes(byteArrayOf(1,2,3)) }
        val camera = directory.resolve("metadata/camera.jsonl").also { requireNotNull(it.parentFile).mkdirs(); it.writeText("{}\n") }
        val artifacts = listOf(artifact("video", "ENCODED_VIDEO", "raw/video.mp4", video), artifact("camera", "CAMERA_CAPTURE_METADATA", "metadata/camera.jsonl", camera))
        val manifest = SessionManifest(sessionId = id, lifecycleState = SessionLifecycleState.FINALIZED,
            createdWallTimeEpochMillis = 1, sessionTimeOrigin = "native clocks", storageLocation = "test",
            deviceProvenance = DeviceProvenance("test", 1, "test", "maker", "model", "device", "product", "10", 29), artifacts = artifacts,
            video = VideoStreamRecord(availability = StreamAvailability.CAPTURED, artifactId = "video", metadataArtifactId = "camera",
                containerTimestampClockDomainId = "video_clock", cameraTimestampClockDomainId = "camera_clock"))
        directory.resolve("manifest.json").writeText(ManifestJsonCodec.encode(manifest)); return directory
    }

    private fun artifact(id: String, type: String, path: String, file: File) = ArtifactRecord(artifactId = id, type = type,
        relativePath = path, mediaType = "application/octet-stream", format = "test", byteLength = file.length(),
        sha256 = IntegrityVerifier.sha256(file), state = ArtifactState.FINALIZED, immutable = true, createdBy = "test")

    private companion object {
        val frozenGate8: LineageBoundGeneralizedMassMaterialProduct by lazy {
            val modal = GeneralizedModalSyntheticFixture.execute()
            val global = GeneralizedGlobalLineageExecutor.execute(GeneralizedSharedLatentInputAdmission.admit(GeneralizedModalHandoffFactory.toGlobal(modal)))
            GeneralizedMassMaterialLineageExecutor.execute(GeneralizedMassMaterialInputAdmission.admit(GeneralizedGlobalHandoffFactory.toMassMaterial(global)))
        }
    }
}
