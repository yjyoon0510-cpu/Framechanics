package org.framechanics.app.lineage

import java.io.File
import java.nio.file.Files
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.lategate.Gate5LineageRequest
import org.framechanics.app.lategate.Gate6LineageRequest
import org.framechanics.app.lategate.Gate7LineageRequest
import org.framechanics.app.lategate.Gate8LineageRequest
import org.framechanics.app.lategate.LateGateAdapters
import org.framechanics.app.lategate.LateGateEnvelopeCodec
import org.framechanics.app.lategate.LateGateSourceReader
import org.framechanics.app.lategate.LineageScientificExecutor
import org.framechanics.app.uncertainty.LinearityAuditConfiguration
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScientificLineageAdversarialTest {
    @Test fun `A Gate 3 identity not identifiable refuses body-specific Gate 5`() {
        val fixture = fixture(Gate3Identifiability.NOT_IDENTIFIABLE)
        val result = LineageScientificExecutor.gate5(withGate5Evidence(fixture), request())
        assertTrue(JSONObject(result.resultPayloadJson).getJSONArray("diagnostics").getString(0).contains("IDENTITY_NOT_IDENTIFIABLE"))
        assertTrue(JSONObject(result.resultPayloadJson).isNull("mass_ratio_first_over_second"))
    }

    @Test fun `B ambiguous contact cannot become isolated ratio`() {
        val fixture = fixture()
        var context = withCommonEvidence(fixture, includeScale = true, contactEstablished = false)
        val result = LineageScientificExecutor.gate5(context, request())
        val payload = JSONObject(result.resultPayloadJson)
        assertTrue(payload.isNull("mass_ratio_first_over_second"))
        assertTrue(result.warnings.contains("CONTACT_OR_ISOLATION_REMAINS_CONDITIONAL"))
    }

    @Test fun `C missing metric scale artifact refuses metric mechanics`() {
        val fixture = fixture()
        val result = LineageScientificExecutor.gate5(withCommonEvidence(fixture, includeScale = false), request())
        assertEquals("REQUIRED_TYPED_EVIDENCE_NOT_ADMITTED", JSONObject(result.resultPayloadJson).getJSONArray("diagnostics").getString(0))
    }

    @Test fun `D synthetic caller anchor cannot be used as physical mass anchor`() {
        val fixture = fixture()
        val anchor = admit(SyntheticLineageEvidence.massAnchor(fixture.root))
        val context = fixture.source.lineageContext.withEvidence(anchor)
        val result = LineageScientificExecutor.gate8(context, Gate8LineageRequest(null, "mass_anchor", purpose = LineageAdmissionPurpose.PHYSICAL_INFERENCE))
        assertEquals("SYNTHETIC_OR_CALLER_CREATED_ANCHOR_NOT_PHYSICAL", JSONObject(result.resultPayloadJson).getJSONArray("diagnostics").getString(0))
    }

    @Test fun `E duplicated dependency route cannot shrink Gate 7 uncertainty`() {
        val fixture = fixture()
        val gate5 = LineageScientificExecutor.gate5(withGate5Evidence(fixture), request())
        assertNotNull(JSONObject(gate5.resultPayloadJson).opt("mass_ratio_first_over_second"))
        val gate7 = LineageScientificExecutor.gate7(gate5.context, Gate7LineageRequest(listOf(gate5.resultNodeId, gate5.resultNodeId)))
        val payload = JSONObject(gate7.resultPayloadJson)
        assertEquals("NOT_IDENTIFIABLE", payload.getString("status"))
        assertTrue(payload.getJSONArray("diagnostics").getString(0) in setOf("DUPLICATE_OR_INVALID_SHARED_EVENT_ID", "CORRELATED_REPEATED_EVIDENCE_REQUIRES_DEPENDENCY_AWARE_COMBINATION"))
    }

    @Test fun `F unassociated spectral component stays observation and cannot become material evidence`() {
        val fixture = fixture()
        val samples = DoubleArray(64) { index -> kotlin.math.sin(2.0 * Math.PI * 8.0 * index / 64.0) }
        var context = fixture.source.lineageContext.withEvidence(admit(SyntheticLineageEvidence.pcm(fixture.root, samples)))
        context = context.withEvidence(admit(SyntheticLineageEvidence.massAnchor(fixture.root)))
        val acoustic = LineageScientificExecutor.gate6(context, Gate6LineageRequest("pcm", samples, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST))
        val mass = LineageScientificExecutor.gate8(acoustic.context, Gate8LineageRequest(null, "mass_anchor", listOf(acoustic.resultNodeId), emptyList(), LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST))
        assertTrue(mass.warnings.contains("UNASSOCIATED_SPECTRAL_COMPONENT_NOT_ADMITTED_AS_BODY_OR_MATERIAL_EVIDENCE"))
        assertTrue(JSONObject(acoustic.resultPayloadJson).getJSONArray("modes").let { modes -> (0 until modes.length()).all { modes.getJSONObject(it).isNull("body_mode_association") } })
    }

    @Test fun `G calibration from wrong camera or session is rejected`() {
        val fixture = fixture()
        var context = fixture.source.lineageContext
        listOf(SyntheticLineageEvidence.kinematics(fixture.root), SyntheticLineageEvidence.metricScale(fixture.root, "camera_1"), SyntheticLineageEvidence.camera(fixture.root, "camera_0"), SyntheticLineageEvidence.clock(fixture.root), SyntheticLineageEvidence.contact(fixture.root)).forEach { context = context.withEvidence(admit(it)) }
        val result = LineageScientificExecutor.gate5(context, request())
        assertEquals("CALIBRATION_CAMERA_SCOPE_MISMATCH", JSONObject(result.resultPayloadJson).getJSONArray("diagnostics").getString(0))
        var rejected = false
        try { TypedEvidenceAdmission.admit(SyntheticLineageEvidence.metricScale(fixture.root), "another_session", LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST) } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
    }

    @Test fun `H accepted envelope binds exact sources result and derivation digests`() {
        val fixture = fixture()
        val gate5 = LineageScientificExecutor.gate5(withGate5Evidence(fixture), request())
        val envelope = LateGateAdapters.envelope(fixture.source, gate5)
        val decoded = LateGateEnvelopeCodec.decode(LateGateEnvelopeCodec.encode(envelope))
        val graph = ScientificLineageCodec.decode(decoded.lineageGraphJson)
        val resultNode = graph.nodes.single { it.nodeId == decoded.resultNodeId }
        assertEquals(resultNode.derivationSha256, decoded.derivationSha256)
        assertEquals(setOf(SyntheticLineageEvidence.BODY_A, SyntheticLineageEvidence.BODY_B), resultNode.bodyIds.toSet())
        assertEquals(listOf(SyntheticLineageEvidence.EVENT), resultNode.eventIds)
        assertEquals("metre_per_second", resultNode.unit)
        assertTrue(resultNode.calibrationNodeIds.containsAll(listOf("scale", "camera", "clock")))
        assertFalse(resultNode.sourceNodeIds.isEmpty())
        assertTrue(graph.nodes.map { it.producingGate }.containsAll(listOf(LineageGate.GATE1, LineageGate.GATE2, LineageGate.GATE3, LineageGate.GATE4, LineageGate.GATE5)))
    }

    @Test fun `synthetic calibration artifacts are explicitly nonphysical`() {
        val fixture = fixture()
        var rejected = false
        try { TypedEvidenceAdmission.admit(SyntheticLineageEvidence.massAnchor(fixture.root), SyntheticLineageEvidence.SESSION, LineageAdmissionPurpose.PHYSICAL_INFERENCE) } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
    }

    @Test fun `bare downstream results have no accepted envelope adapter route`() {
        val parameterTypes = org.framechanics.app.lategate.LateGateAdapters::class.java.methods.flatMap { it.parameterTypes.toList() }.map { it.name }
        assertFalse(parameterTypes.any { it.endsWith("MechanicsResult") || it.endsWith("AcousticObservationResult") || it.endsWith("SharedRatioResult") || it.endsWith("MassFusionResult") })
    }

    @Test fun `evidence with an unadmitted source cannot enter the lineage graph`() {
        val fixture = fixture()
        val encoded = SyntheticLineageEvidence.metricScale(fixture.root).readText()
        val root = JSONObject(encoded)
        root.put("source_ids", listOf("event:${SyntheticLineageEvidence.EVENT}", "raw:missing_measurement"))
        val altered = File(fixture.root, "scale_orphan_source.json").also { it.writeText(root.toString(2)) }
        val evidence = admit(altered)
        var rejected = false
        try { fixture.source.lineageContext.withEvidence(evidence) } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
    }

    private data class Fixture(val root: File, val source: org.framechanics.app.lategate.AdmittedLateGateSource)
    private fun fixture(identity: Gate3Identifiability = Gate3Identifiability.IDENTIFIABLE): Fixture {
        val root = Files.createTempDirectory("lineage-adversarial").toFile()
        val event = File(root, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct(identity))) }
        return Fixture(root, LateGateSourceReader.admit(event))
    }
    private fun withGate5Evidence(fixture: Fixture) = withCommonEvidence(fixture, true, true)
    private fun withCommonEvidence(fixture: Fixture, includeScale: Boolean, contactEstablished: Boolean = true): ScientificLineageContext {
        var context = fixture.source.lineageContext
        val files = buildList {
            add(SyntheticLineageEvidence.kinematics(fixture.root))
            if (includeScale) add(SyntheticLineageEvidence.metricScale(fixture.root))
            add(SyntheticLineageEvidence.camera(fixture.root)); add(SyntheticLineageEvidence.clock(fixture.root)); add(SyntheticLineageEvidence.contact(fixture.root, contactEstablished))
        }
        files.forEach { context = context.withEvidence(admit(it)) }
        return context
    }
    private fun request() = Gate5LineageRequest(SyntheticLineageEvidence.TOPOLOGY, SyntheticLineageEvidence.EVENT, "kinematics_dep_kinematics", "scale", "camera", "clock", "contact", LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, LinearityAuditConfiguration(0.1, 0.2))
    private fun admit(file: File) = TypedEvidenceAdmission.admit(file, SyntheticLineageEvidence.SESSION, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST)
}
