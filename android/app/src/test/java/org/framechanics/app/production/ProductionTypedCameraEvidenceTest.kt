package org.framechanics.app.production

import java.nio.file.Files
import org.framechanics.app.gate2.contract.*
import org.framechanics.app.lineage.EvidenceArtifactKind
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.ScientificLineageAdmission
import org.framechanics.app.lineage.TypedEvidenceAdmission
import org.framechanics.app.lineage.TypedEvidenceArtifact
import org.framechanics.app.lineage.TypedEvidenceCodec
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProductionTypedCameraEvidenceTest {
    @Test fun `typed evidence codec writes empty and populated generic collections as JSON arrays`() {
        listOf(
            TypedEvidenceArtifact("empty", EvidenceArtifactKind.CLOCK_RELATION, "s", null, "scope", null, null, emptyList(), emptyList(), emptyList(), "second", null, "camera", "video", null, null, "method", "provenance", emptyList(), EvidenceClass.PHYSICAL_MEASUREMENT, "IMPLEMENTED", "{\"relation_state\":\"UNKNOWN_RELATION\"}"),
            TypedEvidenceArtifact("populated", EvidenceArtifactKind.CLOCK_RELATION, "s", null, "scope", 10L, 20L, listOf("body_b", "body_a"), listOf("event_b", "event_a"), listOf("source_b", "source_a"), "second", null, "camera", "video", null, null, "method", "provenance", listOf("dependency_b", "dependency_a"), EvidenceClass.PHYSICAL_MEASUREMENT, "IMPLEMENTED", "{\"relation_state\":\"UNKNOWN_RELATION\"}"),
        ).forEach { artifact ->
            val encoded = JSONObject(TypedEvidenceCodec.encode(artifact))
            listOf("body_ids", "event_ids", "source_ids", "dependency_group_ids").forEach { field -> assertTrue("$field must be a JSON array", encoded.get(field) is JSONArray) }
            val decoded = TypedEvidenceCodec.decode(encoded.toString())
            assertEquals(artifact.bodyIds, decoded.bodyIds); assertEquals(artifact.eventIds, decoded.eventIds)
            assertEquals(artifact.sourceIds, decoded.sourceIds); assertEquals(artifact.dependencyGroupIds, decoded.dependencyGroupIds)
        }
    }

    @Test fun `production clock artifact persists JSON arrays and admits without JSON exception`() {
        val bound = bind(index(clockRelations = listOf(ClockRelationEvidence("camera", "video", ClockRelationEvidenceState.UNKNOWN_RELATION, listOf("z", "a")))))
        val file = bound.directory.resolve("${bound.value.clockIds.single()}.json")
        val root = JSONObject(file.readText())
        listOf("body_ids", "event_ids", "source_ids", "dependency_group_ids").forEach { field -> assertTrue("$field must be a JSON array", root.get(field) is JSONArray) }
        assertTrue(root.getJSONObject("payload").get("supporting_evidence") is JSONArray)
        assertEquals(listOf("a", "z"), root.getJSONObject("payload").getJSONArray("supporting_evidence").let { values -> (0 until values.length()).map(values::getString) })
        assertEquals("production_clock_0", TypedEvidenceAdmission.admit(file, "s", LineageAdmissionPurpose.PHYSICAL_INFERENCE).artifact.evidenceId)
    }

    @Test fun `association payload persists candidates and evidence collections as JSON arrays without selection`() {
        val first = candidate("first", 0.9).copy(unmatchedCameraOrdinals = listOf(7, 3), unmatchedVideoOrdinals = listOf(9, 2), evidence = listOf("z", "a"))
        val second = candidate("second", 0.1).copy(unmatchedCameraOrdinals = listOf(8), unmatchedVideoOrdinals = listOf(4), evidence = listOf("b"))
        val payload = associationPayload(bind(index(candidates = listOf(first, second))))
        listOf("candidates", "unmatched_camera_ordinals", "unmatched_video_ordinals", "supporting_evidence", "missing_evidence_requirements").forEach { field -> assertTrue("$field must be a JSON array", payload.get(field) is JSONArray) }
        val candidates = payload.getJSONArray("candidates")
        assertEquals(2, candidates.length())
        (0 until candidates.length()).forEach { position ->
            val candidate = candidates.getJSONObject(position)
            listOf("unmatched_camera_ordinals", "unmatched_video_ordinals", "supporting_evidence").forEach { field -> assertTrue("candidate $field must be a JSON array", candidate.get(field) is JSONArray) }
        }
        assertEquals(setOf(0.9, 0.1), (0 until candidates.length()).map { candidates.getJSONObject(it).getDouble("relative_score") }.toSet())
        assertFalse(payload.has("selected_candidate_id"))
    }

    @Test fun `raw index binds clock association and unavailable calibration without selection or covariance`() {
        val index = index()
        val context = ScientificLineageAdmission.fromProductionRaw("s", "manifest", "index", "gate3", "g3", "1", "IMPLEMENTED", listOf("dep"))
        val directory = Files.createTempDirectory("production-typed-camera").toFile()
        val bound = ProductionTypedCameraEvidence.bind(index, context, directory)
        assertEquals(1, bound.clockIds.size); assertNotNull(bound.associationId); assertNotNull(bound.calibrationId)
        val clock = JSONObject(directory.resolve("${bound.clockIds.single()}.json").readText()).getJSONObject("payload")
        assertEquals("UNKNOWN_RELATION", clock.getString("relation_state")); assertFalse(clock.getBoolean("numeric_mapping_admitted"))
        val association = JSONObject(directory.resolve("${bound.associationId}.json").readText()).getJSONObject("payload")
        assertEquals("ASSOCIATION_AMBIGUOUS", association.getString("association_status")); assertEquals("RELATIVE_SCORE_NOT_PROBABILITY", association.getString("score_semantics")); assertEquals(2, association.getJSONArray("candidates").length())
        val calibration = JSONObject(directory.resolve("${bound.calibrationId}.json").readText()).getJSONObject("payload")
        assertEquals("NOT_MEASURED", calibration.getString("availability")); assertEquals("UNKNOWN", calibration.getString("intrinsics_knowledge")); assertEquals("UNKNOWN", calibration.getString("distortion_knowledge"))
        assertTrue(bound.context.graph.nodes.any { it.nodeId == bound.associationId })
    }

    @Test fun `documented comparable clock state survives raw transport`() = assertClockState(ClockRelationEvidenceState.DOCUMENTED_COMPARABLE)
    @Test fun `measured mapping clock state survives raw transport without numeric promotion`() = assertClockState(ClockRelationEvidenceState.MEASURED_MAPPING)
    @Test fun `inferred candidate clock state survives raw transport`() = assertClockState(ClockRelationEvidenceState.INFERRED_CANDIDATE)
    @Test fun `unknown relation clock state survives raw transport`() = assertClockState(ClockRelationEvidenceState.UNKNOWN_RELATION)
    @Test fun `invalidated clock state survives raw transport`() = assertClockState(ClockRelationEvidenceState.INVALIDATED)

    @Test fun `clock provenance rename and relation ordering preserve typed scientific projection`() {
        val first = bind(index(clockRelations = listOf(
            ClockRelationEvidence("camera", "video", ClockRelationEvidenceState.UNKNOWN_RELATION, listOf("z", "a")),
            ClockRelationEvidence("other", "third", ClockRelationEvidenceState.DOCUMENTED_COMPARABLE, listOf("b")),
        )))
        val renamed = bind(index(cameraClock = "renamed_camera", videoClock = "renamed_video", clockRelations = listOf(
            ClockRelationEvidence("third", "other", ClockRelationEvidenceState.DOCUMENTED_COMPARABLE, listOf("b")),
            ClockRelationEvidence("renamed_camera", "renamed_video", ClockRelationEvidenceState.UNKNOWN_RELATION, listOf("a", "z")),
        )))
        assertEquals(clockPayloads(first).map { JSONObject(it.toString()).also { copy -> copy.remove("gate2_mapping_applied") }.toString() },
            clockPayloads(renamed).map { JSONObject(it.toString()).also { copy -> copy.remove("gate2_mapping_applied") }.toString() })
        assertEquals("UNKNOWN_RELATION", clockPayloads(first).first { it.getString("relation_state") == "UNKNOWN_RELATION" }.getString("relation_state"))
        assertFalse(clockPayloads(first).all { it.getBoolean("numeric_mapping_admitted") })
    }

    @Test fun `association states survive transport without synchronization selection`() {
        listOf(
            AssociationStatus.UNIQUE_CANDIDATE to AssociationIdentifiability.WEAKLY_IDENTIFIABLE,
            AssociationStatus.ASSOCIATION_AMBIGUOUS to AssociationIdentifiability.NOT_IDENTIFIABLE,
            AssociationStatus.INSUFFICIENT_EVIDENCE to AssociationIdentifiability.INSUFFICIENT_DATA,
            AssociationStatus.INVALID_INPUT to AssociationIdentifiability.INSUFFICIENT_DATA,
        ).forEach { (status, identifiability) ->
            val bound = bind(index(status = status, identifiability = identifiability, candidates = if (status == AssociationStatus.UNIQUE_CANDIDATE) listOf(candidate("a", 0.9)) else emptyList()))
            val payload = associationPayload(bound)
            assertEquals(status.name, payload.getString("association_status"))
            assertEquals(identifiability.name, payload.getString("identifiability"))
            assertFalse(payload.has("selected_candidate_id"))
        }
    }

    @Test fun `candidate permutation and raw identifier rename preserve association projection`() {
        val candidates = listOf(candidate("raw_first", 0.9), candidate("raw_second", 0.1))
        val first = associationPayload(bind(index(candidates = candidates)))
        val transformed = associationPayload(bind(index(candidates = candidates.reversed().mapIndexed { n, value -> value.copy(candidateId = "renamed_$n") })))
        assertEquals(first.toString(), transformed.toString())
        assertFalse(first.has("selected_candidate_id"))
    }

    @Test fun `semantic duplicate remains an unresolved duplicate provenance not independent confirmation`() {
        val duplicate = candidate("raw_a", 0.5)
        val payload = associationPayload(bind(index(candidates = listOf(duplicate, duplicate.copy(candidateId = "raw_b")))))
        assertEquals(2, payload.getJSONArray("candidates").length())
        assertEquals("ASSOCIATION_AMBIGUOUS", payload.getString("association_status"))
        assertFalse(payload.has("selected_candidate_id"))
    }

    @Test fun `relative scores remain uncalibrated alternatives without threshold selection`() {
        val payload = associationPayload(bind(index(candidates = listOf(candidate("high", 0.99), candidate("low", 0.01)))))
        assertEquals("RELATIVE_SCORE_NOT_PROBABILITY", payload.getString("score_semantics"))
        assertEquals(setOf(0.99, 0.01), (0 until payload.getJSONArray("candidates").length()).map { payload.getJSONArray("candidates").getJSONObject(it).getDouble("relative_score") }.toSet())
        assertFalse(payload.has("selected_candidate_id")); assertFalse(payload.has("probability")); assertFalse(payload.has("normalization"))
    }

    @Test fun `association coverage status transports actual truncation without selection`() {
        val base = index(candidates = List(8) { candidate("c$it", 0.5) })
        val complete = associationPayload(bind(base))
        assertEquals("COMPLETE", complete.getString("hypothesis_coverage_status"))
        assertEquals("COMPLETE", complete.getString("resource_status"))
        val truncated = associationPayload(bind(base.copy(cameraMp4Association = base.cameraMp4Association.copy(
            admissibleCandidateCount = 9,
            hypothesisCoverageStatus = AssociationHypothesisCoverageStatus.INCOMPLETE_HYPOTHESIS_COVERAGE,
        ))))
        assertEquals(9, truncated.getInt("admissible_candidate_count"))
        assertEquals("INCOMPLETE_HYPOTHESIS_COVERAGE", truncated.getString("hypothesis_coverage_status"))
        assertEquals("RESOURCE_LIMITED", truncated.getString("resource_status"))
        assertFalse(truncated.has("selected_candidate_id"))
    }

    @Test fun `calibration variants preserve reported absence without defaults`() {
        val absent = bind(index(cameraPresent = false)); assertNull(absent.value.calibrationId)
        val partial = bind(index(reportedMetadata = mapOf("crop" to "reported"), orientation = 90, exposureMin = 100L, exposureMax = 200L, rollingMin = 3L, rollingMax = 4L))
        val payload = calibrationPayload(partial)
        assertEquals("NOT_MEASURED", payload.getString("availability")); assertEquals("UNKNOWN", payload.getString("intrinsics_knowledge")); assertEquals("UNKNOWN", payload.getString("distortion_knowledge"))
        assertEquals(90, payload.getInt("sensor_orientation_degrees")); assertEquals(100L, payload.getLong("exposure_duration_min_nanos")); assertEquals(4L, payload.getLong("rolling_shutter_skew_max_nanos"))
    }

    @Test fun `calibration metadata insertion order preserves scientific projection and absence`() {
        val first = calibrationPayload(bind(index(reportedMetadata = linkedMapOf("crop" to "a", "focus" to "b"))))
        val second = calibrationPayload(bind(index(reportedMetadata = linkedMapOf("focus" to "b", "crop" to "a"))))
        assertEquals(first.toString(), second.toString())
        assertNull(bind(index(cameraPresent = false)).value.calibrationId)
    }

    @Test fun `cross session and altered typed artifact session fail admission`() {
        val foreignContext = context("session_b")
        expectRejected { ProductionTypedCameraEvidence.bind(index(sessionId = "session_a"), foreignContext, Files.createTempDirectory("typed-cross-session").toFile()) }
        val bound = bind(index())
        val file = bound.directory.resolve("${bound.value.clockIds.single()}.json")
        val altered = JSONObject(file.readText()).put("session_id", "session_b")
        file.writeText(altered.toString())
        expectRejected { TypedEvidenceAdmission.admit(file, "s", LineageAdmissionPurpose.PHYSICAL_INFERENCE) }
    }

    @Test fun `structurally altered association and calibration payloads fail closed`() {
        val association = bind(index()); val associationFile = association.directory.resolve("${association.value.associationId}.json")
        val malformedAssociation = JSONObject(associationFile.readText()); malformedAssociation.getJSONObject("payload").put("score_semantics", "PROBABILITY")
        associationFile.writeText(malformedAssociation.toString())
        expectRejected { TypedEvidenceAdmission.admit(associationFile, "s", LineageAdmissionPurpose.PHYSICAL_INFERENCE) }

        val calibration = bind(index()); val calibrationFile = calibration.directory.resolve("${calibration.value.calibrationId}.json")
        val malformedCalibration = JSONObject(calibrationFile.readText()); malformedCalibration.getJSONObject("payload").put("availability", "CALIBRATED")
        calibrationFile.writeText(malformedCalibration.toString())
        expectRejected { TypedEvidenceAdmission.admit(calibrationFile, "s", LineageAdmissionPurpose.PHYSICAL_INFERENCE) }
    }

    @Test fun `blank clock state and caller artifact without admitted source lineage fail closed`() {
        val bound = bind(index()); val clockFile = bound.directory.resolve("${bound.value.clockIds.single()}.json")
        val sourceLessFile = bound.directory.resolve("source-less-clock.json")
        sourceLessFile.writeText(TypedEvidenceCodec.encode(TypedEvidenceCodec.decode(clockFile.readText()).copy(evidenceId = "caller_clock", sourceIds = emptyList())))
        val structurallyValidButUnrooted = TypedEvidenceAdmission.admit(sourceLessFile, "s", LineageAdmissionPurpose.PHYSICAL_INFERENCE)
        expectRejected { bound.value.context.withEvidence(structurallyValidButUnrooted) }
        val malformed = JSONObject(clockFile.readText()); malformed.getJSONObject("payload").put("relation_state", "")
        clockFile.writeText(malformed.toString())
        expectRejected { TypedEvidenceAdmission.admit(clockFile, "s", LineageAdmissionPurpose.PHYSICAL_INFERENCE) }
    }

    @Test fun `association is withheld when no typed clock evidence supports its domains`() {
        val bound = bind(index(clockRelations = emptyList()))
        assertNull(bound.value.associationId)
    }

    private data class BoundFixture(val value: ProductionTypedCameraEvidence.Bound, val directory: java.io.File)
    private fun bind(value: ObservationIndex): BoundFixture { val directory = Files.createTempDirectory("production-typed-camera").toFile(); return BoundFixture(ProductionTypedCameraEvidence.bind(value, context(value.sourceSession.sessionId), directory), directory) }
    private fun context(sessionId: String) = ScientificLineageAdmission.fromProductionRaw(sessionId, "manifest", "index", "gate3", "g3", "1", "IMPLEMENTED", listOf("dep"))
    private fun associationPayload(bound: BoundFixture): JSONObject = JSONObject(bound.directory.resolve("${bound.value.associationId}.json").readText()).getJSONObject("payload")
    private fun calibrationPayload(bound: BoundFixture): JSONObject = JSONObject(bound.directory.resolve("${bound.value.calibrationId}.json").readText()).getJSONObject("payload")
    private fun clockPayloads(bound: BoundFixture): List<JSONObject> = bound.value.clockIds.map { JSONObject(bound.directory.resolve("$it.json").readText()).getJSONObject("payload") }
    private fun assertClockState(state: ClockRelationEvidenceState) { val payload = clockPayloads(bind(index(clockRelations = listOf(ClockRelationEvidence("camera", "video", state, listOf("basis"), 3L, 0.2, true))))).single(); assertEquals(state.name, payload.getString("relation_state")); assertFalse(payload.getBoolean("numeric_mapping_admitted")); assertEquals(3L, payload.getLong("measured_offset_nanos")); assertEquals(0.2, payload.getDouble("measured_drift_ppm"), 0.0) }
    private fun expectRejected(block: () -> Unit) { try { block(); fail("expected rejection") } catch (_: IllegalArgumentException) {} }
    private fun candidate(id: String, score: Double) = AssociationCandidate(id, 0, 1, 3, 1, score, 2.0, 1.0, emptyList(), emptyList(), listOf("e"))

    private fun index(sessionId: String = "s", cameraClock: String = "camera", videoClock: String = "video", clockRelations: List<ClockRelationEvidence> = listOf(ClockRelationEvidence(cameraClock, videoClock, ClockRelationEvidenceState.UNKNOWN_RELATION, listOf("timestamps"))), status: AssociationStatus = AssociationStatus.ASSOCIATION_AMBIGUOUS, identifiability: AssociationIdentifiability = AssociationIdentifiability.NOT_IDENTIFIABLE, candidates: List<AssociationCandidate> = listOf(candidate("raw_b", 0.5), candidate("raw_a", 0.5)), cameraPresent: Boolean = true, reportedMetadata: Map<String, String> = mapOf("crop" to "reported"), orientation: Int? = 90, exposureMin: Long? = null, exposureMax: Long? = null, rollingMin: Long? = null, rollingMax: Long? = null): ObservationIndex {
        val source = SourceSessionProvenance(sessionId, "raw", "manifest", "1", "manifest", "maker", "model", 1, "app")
        val artifact = DerivedArtifactRef("a", "a.json", "application/json", 1, 1, "a", emptyList())
        val video = VideoTrackIndex("v", 0, "video/mp4", videoClock, null, 640, 480, 640, 480, null, null, 2, 0, 1, 1, SequenceDiagnostics(), true, artifact, emptyList(), emptyList())
        val resolvedCamera = if (!cameraPresent) null else CameraIndexSummary(cameraClock, 2, 2, 0, SequenceDiagnostics(), 0, exposureMin, exposureMax, null, null, rollingMin, rollingMax, artifact,
            CameraStaticMetadata("0", null, null, null, orientation, reportedMetadata, emptyList()), emptyList())
        return ObservationIndex(sourceSession = source, integrity = IntegrityEvidence(Gate2IntegrityStatus.VERIFIED, true, emptyList()), video = video, camera = resolvedCamera, audio = null, sensors = emptyList(),
            clockDomains = listOf(ClockDomainEvidence(cameraClock, "camera", "nanosecond", "sensor", null, "unknown"), ClockDomainEvidence(videoClock, "mp4", "microsecond", "pts", null, "unknown")),
            clockRelations = clockRelations,
            cameraMp4Association = CameraMp4Association(status, identifiability, candidates = candidates, unmatchedCameraOrdinals = emptyList(), unmatchedVideoOrdinals = emptyList(), evidence = listOf("timestamps"), missingEvidenceRequirements = emptyList()), diagnostics = emptyList(), missingEvidence = emptyList())
    }
}
