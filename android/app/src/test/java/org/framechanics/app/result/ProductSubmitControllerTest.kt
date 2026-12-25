package org.framechanics.app.result

import java.io.File
import org.framechanics.app.contract.ArtifactRecord
import org.framechanics.app.contract.ArtifactState
import org.framechanics.app.contract.DeviceProvenance
import org.framechanics.app.contract.ManifestJsonCodec
import org.framechanics.app.contract.SessionLifecycleState
import org.framechanics.app.contract.SessionManifest
import org.framechanics.app.contract.StreamAvailability
import org.framechanics.app.contract.VideoStreamRecord
import org.framechanics.app.storage.IntegrityVerifier
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProductSubmitControllerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `product configuration identifies all unchanged scientific gates`() {
        val configuration = ProductSubmitController.productConfiguration()
        assertEquals("product_submit_p1_2026_09_27", configuration.configurationVersion)
        assertEquals((1..8).map { "gate$it" }.toSet(), configuration.gateAlgorithmVersions.keys)
        assertTrue(configuration.gateAlgorithmVersions.values.all { it == "production-source-unchanged_product-p1" })
    }

    @Test fun `finalized raw session is admitted through the product configuration`() {
        val admission = SubmitScientificExecutionAdmission.admit(
            session("admitted"),
            ScientificExecutionPurpose.PHYSICAL_INFERENCE,
            ProductSubmitController.productConfiguration(),
        )
        assertTrue("admission=$admission", admission is SubmitScientificAdmission.Accepted)
    }

    @Test fun `long capture receives a persisted on device resource refusal without running visual inference`() {
        val session = session("over_budget", captureResultCount = 241)
        val request = accepted(session)

        assertTrue(ProductSubmitController.requiresOnDeviceVisualRefusal(request))
        val presentation = ProductSubmitController().submit(session)

        assertEquals("Analysis complete: no physical measurement reported", presentation.headline)
        assertTrue(presentation.detail.lowercase().contains("record a shorter clip"))
        assertTrue(presentation.persistedAudit)
        assertEquals("Analysis complete: no physical measurement reported", ProductSubmitController.restoreLatest(requireNotNull(session.parentFile))?.headline)
    }

    @Test fun `altered finalized raw session is rejected before product analysis`() {
        val session = session("altered")
        session.resolve("raw/video.mp4").appendBytes(byteArrayOf(9))
        val admission = SubmitScientificExecutionAdmission.admit(
            session,
            ScientificExecutionPurpose.PHYSICAL_INFERENCE,
            ProductSubmitController.productConfiguration(),
        )
        assertTrue("admission=$admission", admission is SubmitScientificAdmission.Rejected)
        assertEquals(ScientificFailureCategory.CORRUPT_EVIDENCE, (admission as SubmitScientificAdmission.Rejected).category)
    }

    @Test fun `terminal refusal trace is persisted without a partial scientific result`() {
        val request = accepted(session("terminal"))
        val persisted = SubmitSafeScientificExecutor.analytic {
            CanonicalScientificPipelineRun(listOf(ScientificStagePropagation.record(
                ScientificStageId.GATE4_EVENT_CAUSE,
                ScientificStageStatus.INSUFFICIENT_DATA,
                ScientificFailureCategory.INSUFFICIENT_DATA,
                listOf("WORLD_STATE_INSUFFICIENT_DATA"),
            )), null)
        }.executeAndPersist(request, ScientificDerivedStore(temporary.newFolder("derived")) { "p1_terminal" })

        assertFalse(persisted.result.finalizable)
        assertEquals(null, persisted.finalProductFile)
        assertTrue(persisted.finalTraceFile?.isFile == true)
        assertTrue(persisted.traceCacheRead is ScientificTraceCacheRead.Hit)
        val presentation = ProductSubmitController.present(persisted)
        assertEquals("Analysis complete: no physical measurement reported", presentation.headline)
        assertTrue(presentation.persistedAudit)
    }

    @Test fun `latest verified terminal trace is restored after reopening`() {
        val session = session("reopen_trace")
        val request = accepted(session)
        val store = ScientificDerivedStore(File(requireNotNull(session.parentFile), "derived_scientific")) { "reopen_trace_run" }
        SubmitSafeScientificExecutor.analytic {
            CanonicalScientificPipelineRun(listOf(ScientificStagePropagation.record(
                ScientificStageId.GATE4_EVENT_CAUSE,
                ScientificStageStatus.INSUFFICIENT_DATA,
                ScientificFailureCategory.INSUFFICIENT_DATA,
                listOf("WORLD_STATE_INSUFFICIENT_DATA"),
            )), null)
        }.executeAndPersist(request, store)

        val presentation = ProductSubmitController.restoreLatest(requireNotNull(session.parentFile))
        assertEquals("Analysis complete: no physical measurement reported", presentation?.headline)
        assertTrue(presentation?.persistedAudit == true)
    }

    @Test fun `altered newest submitted session never falls back to an older saved result`() {
        val session = session("reopen_altered")
        val request = accepted(session)
        val store = ScientificDerivedStore(File(requireNotNull(session.parentFile), "derived_scientific")) { "reopen_altered_run" }
        SubmitSafeScientificExecutor.analytic {
            CanonicalScientificPipelineRun(listOf(ScientificStagePropagation.record(
                ScientificStageId.GATE4_EVENT_CAUSE,
                ScientificStageStatus.INSUFFICIENT_DATA,
                ScientificFailureCategory.INSUFFICIENT_DATA,
                listOf("WORLD_STATE_INSUFFICIENT_DATA"),
            )), null)
        }.executeAndPersist(request, store)
        session.resolve("raw/video.mp4").appendBytes(byteArrayOf(7))

        val presentation = ProductSubmitController.restoreLatest(requireNotNull(session.parentFile))
        assertEquals("Saved analysis unavailable", presentation?.headline)
        assertFalse(presentation?.persistedAudit ?: true)
    }

    @Test fun `latest verified scientific bundle is restored after reopening`() {
        val session = session("reopen_bundle")
        val request = accepted(session)
        val trace = ScientificStagePropagation.trace("bundle_execution", request.sessionId, emptyList())
        val bundle = ScientificResultBundle(
            sourceGate8RootNodeId = "root",
            sourceGate8RootSha256 = "b".repeat(64),
            entries = emptyList(),
            status = "CONDITIONAL_RESULTS",
            diagnostics = emptyList(),
            runtimeNanos = 1,
            deterministicSummary = listOf("MASS_RATIO; IDENTIFIED_RELATIVE_VALUE; conditional_on=scope"),
            targetAvailability = ProductScientificTarget.entries.associateWith { ScientificTargetAvailability.NOT_REQUESTED },
            executionTrace = trace,
        )
        val store = ScientificDerivedStore(File(requireNotNull(session.parentFile), "derived_scientific")) { "reopen_bundle_run" }
        val run = store.createRun(request)
        store.finalize(run, request, SubmitScientificExecutionResult(trace, bundle, true, emptyList()))

        val presentation = ProductSubmitController.restoreLatest(requireNotNull(session.parentFile))
        assertEquals("Analysis complete", presentation?.headline)
        assertEquals(bundle.deterministicSummary.single(), presentation?.detail)
        assertTrue(presentation?.persistedAudit == true)
    }

    @Test fun `persisted scientific bundle is presented only with a verified final result`() {
        val bundle = ScientificResultBundle(
            sourceGate8RootNodeId = "root",
            sourceGate8RootSha256 = "a".repeat(64),
            entries = emptyList(),
            status = "CONDITIONAL_RESULTS",
            diagnostics = emptyList(),
            runtimeNanos = 1,
            deterministicSummary = listOf("MASS_RATIO; IDENTIFIED_RELATIVE_VALUE; conditional_on=scope"),
        )
        val trace = ScientificStagePropagation.trace("execution", "session", emptyList())
        val presentation = ProductSubmitController.present(PersistedSubmitScientificExecution(
            SubmitScientificExecutionResult(trace, bundle, true, emptyList()),
            temporary.newFile("scientific_result.json"),
            ScientificCacheRead.Hit(bundle, "execution"),
        ))

        assertEquals("Analysis complete", presentation.headline)
        assertEquals(bundle.deterministicSummary.single(), presentation.detail)
        assertTrue(presentation.persistedAudit)
    }

    @Test fun `terminal scientific refusal is presented as no measurement without a fabricated value`() {
        val trace = ScientificStagePropagation.trace("execution", "session", listOf(
            ScientificStagePropagation.record(
                ScientificStageId.GATE4_EVENT_CAUSE,
                ScientificStageStatus.INSUFFICIENT_DATA,
                ScientificFailureCategory.INSUFFICIENT_DATA,
                listOf("WORLD_STATE_INSUFFICIENT_DATA"),
            ),
        ))
        val presentation = ProductSubmitController.present(PersistedSubmitScientificExecution(
            SubmitScientificExecutionResult(trace, null, false, listOf("FINALIZATION_WITHHELD")),
            null,
            null,
        ))

        assertEquals("Analysis stopped safely", presentation.headline)
        assertTrue(presentation.detail.contains("World state insufficient data"))
        assertTrue(!presentation.persistedAudit)
        assertTrue(!presentation.detail.contains("kg"))
    }

    @Test fun `terminal trace persistence uses JSON arrays for Android readback`() {
        val trace = ScientificStagePropagation.trace("trace_arrays", "session_arrays", listOf(
            ScientificStagePropagation.record(
                ScientificStageId.GATE4_EVENT_CAUSE,
                ScientificStageStatus.INSUFFICIENT_DATA,
                ScientificFailureCategory.INSUFFICIENT_DATA,
                diagnostics = listOf("NO_RETAINED_WORLD_ALTERNATIVE"),
                sourceNodeIds = listOf("world:arrays"),
            ),
        ))

        val encoded = JSONObject(ScientificResultBundleCodec.encodeTrace(trace)).getJSONObject("trace")

        assertTrue(encoded.get("failure_categories") is JSONArray)
        assertTrue(encoded.get("records") is JSONArray)
        val record = encoded.getJSONArray("records").getJSONObject(0)
        assertTrue(record.get("diagnostics") is JSONArray)
        assertTrue(record.get("source_node_ids") is JSONArray)
        assertEquals(trace, ScientificResultBundleCodec.decodeTrace(JSONObject().put(
            "schema_name", SCIENTIFIC_EXECUTION_TRACE_SCHEMA,
        ).put("schema_version", SCIENTIFIC_EXECUTION_TRACE_VERSION).put("trace", encoded).toString()))
    }

    @Test fun `rejection reasons stay understandable`() {
        assertEquals("Gate1 admission manifest integrity failure", ProductSubmitController.plainReason("GATE1_ADMISSION_MANIFEST_INTEGRITY_FAILURE"))
    }

    private fun accepted(session: File): SubmitScientificExecutionRequest =
        (SubmitScientificExecutionAdmission.admit(
            session,
            ScientificExecutionPurpose.PHYSICAL_INFERENCE,
            ProductSubmitController.productConfiguration(),
        ) as SubmitScientificAdmission.Accepted).request

    private fun session(id: String, captureResultCount: Long = 0): File {
        val directory = temporary.newFolder(id)
        val video = directory.resolve("raw/video.mp4").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeBytes(byteArrayOf(1, 2, 3))
        }
        val camera = directory.resolve("metadata/camera.jsonl").also {
            requireNotNull(it.parentFile).mkdirs()
            it.writeText("{}\n")
        }
        val artifacts = listOf(
            artifact("video", "ENCODED_VIDEO", "raw/video.mp4", video),
            artifact("camera", "CAMERA_CAPTURE_METADATA", "metadata/camera.jsonl", camera),
        )
        val manifest = SessionManifest(
            sessionId = id,
            lifecycleState = SessionLifecycleState.FINALIZED,
            createdWallTimeEpochMillis = 1,
            sessionTimeOrigin = "native clocks",
            storageLocation = "test",
            deviceProvenance = DeviceProvenance("test", 1, "test", "maker", "model", "device", "product", "10", 29),
            artifacts = artifacts,
            video = VideoStreamRecord(
                availability = StreamAvailability.CAPTURED,
                artifactId = "video",
                metadataArtifactId = "camera",
                containerTimestampClockDomainId = "video_clock",
                cameraTimestampClockDomainId = "camera_clock",
                captureResultCount = captureResultCount,
            ),
        )
        directory.resolve("manifest.json").writeText(ManifestJsonCodec.encode(manifest))
        return directory
    }

    private fun artifact(id: String, type: String, path: String, file: File) = ArtifactRecord(
        artifactId = id,
        type = type,
        relativePath = path,
        mediaType = "application/octet-stream",
        format = "test",
        byteLength = file.length(),
        sha256 = IntegrityVerifier.sha256(file),
        state = ArtifactState.FINALIZED,
        immutable = true,
        createdBy = "test",
    )
}
