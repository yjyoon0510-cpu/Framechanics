package org.framechanics.app.lineage

import java.io.File
import java.nio.file.Files
import kotlin.math.sqrt
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.framechanics.app.lategate.Gate5LineageRequest
import org.framechanics.app.lategate.LateGateSourceReader
import org.framechanics.app.lategate.LineageScientificExecutor
import org.framechanics.app.uncertainty.LinearityAuditConfiguration
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Gate5LineageUncertaintyTest {
    @Test fun `exact admitted model covariance and identifiability derivation are serialized together`() {
        val fixture = fixture()
        val result = LineageScientificExecutor.gate5(withEvidence(fixture), request())
        val payload = JSONObject(result.resultPayloadJson)
        val uncertainty = payload.getJSONObject("mass_ratio_uncertainty_analysis")
        val identifiability = uncertainty.getJSONObject("model_specific_identifiability")

        assertEquals("org.framechanics.gate5.isolated_pair_mass_ratio_from_metric_kinematics", uncertainty.getString("model_id"))
        assertEquals(listOf(SyntheticLineageEvidence.BODY_A, SyntheticLineageEvidence.BODY_B), uncertainty.getJSONArray("body_ids").strings())
        assertEquals("LINEAR_COVARIANCE", uncertainty.getJSONObject("propagation").getString("method"))
        assertEquals(sqrt(0.025), payload.getDouble("mass_ratio_standard_deviation"), 1e-12)
        assertEquals(1, identifiability.getInt("rank"))
        assertEquals(1, identifiability.getInt("nullity"))
        assertEquals(0, identifiability.getInt("undeclared_nullity"))
        assertTrue(identifiability.getJSONArray("declared_gauges").getJSONObject(0).getBoolean("supported"))
        assertEquals("NOT_IDENTIFIABLE", identifiability.getJSONArray("targets").getJSONObject(0).getString("status"))
        assertEquals("WEAKLY_IDENTIFIABLE", identifiability.getJSONArray("targets").getJSONObject(1).getString("status"))
    }

    @Test fun `shared component systematic without joint covariance refuses uncertainty`() {
        val fixture = fixture()
        val original = SyntheticLineageEvidence.kinematics(fixture.root)
        val root = JSONObject(original.readText())
        val changes = root.getJSONObject("payload").getJSONArray("changes")
        for (index in 0 until changes.length()) {
            changes.getJSONObject(index).put("before_dependency_group_id", "shared_velocity_systematic").put("after_dependency_group_id", "shared_velocity_systematic")
        }
        root.put("dependency_group_ids", listOf("dep_kinematics", "shared_velocity_systematic"))
        val altered = File(fixture.root, "kinematics_shared.json").also { it.writeText(root.toString(2)) }
        val result = LineageScientificExecutor.gate5(withEvidence(fixture, altered), request())
        val payload = JSONObject(result.resultPayloadJson)

        assertTrue(payload.isNull("mass_ratio_standard_deviation"))
        assertEquals("REFUSED", payload.getJSONObject("mass_ratio_uncertainty_analysis").getString("status"))
        assertTrue(result.warnings.contains("CORRELATED_KINEMATICS_REQUIRES_JOINT_COVARIANCE"))
    }

    @Test fun `admitted cross covariance changes propagated mass ratio uncertainty`() {
        val fixture = fixture()
        val original = SyntheticLineageEvidence.kinematics(fixture.root)
        val root = JSONObject(original.readText())
        val payload = root.getJSONObject("payload")
        payload.put("joint_covariance", JSONObject()
            .put("component_ids", listOf(
                "${SyntheticLineageEvidence.BODY_A}:before_m_per_s", "${SyntheticLineageEvidence.BODY_A}:after_m_per_s",
                "${SyntheticLineageEvidence.BODY_B}:before_m_per_s", "${SyntheticLineageEvidence.BODY_B}:after_m_per_s",
            ))
            .put("covariance_unit", "metre_per_second_squared")
            .put("matrix", JSONArray(listOf(
                listOf(0.01, 0.005, 0.0, 0.0),
                listOf(0.005, 0.01, 0.0, 0.0),
                listOf(0.0, 0.0, 0.01, 0.005),
                listOf(0.0, 0.0, 0.005, 0.01),
            ).map(::JSONArray))))
        val altered = File(fixture.root, "kinematics_joint_covariance.json").also { it.writeText(root.toString(2)) }
        val result = LineageScientificExecutor.gate5(withEvidence(fixture, altered), request())
        val resultPayload = JSONObject(result.resultPayloadJson)

        assertEquals(sqrt(0.0125), resultPayload.getDouble("mass_ratio_standard_deviation"), 1e-12)
        assertEquals(0.005, resultPayload.getJSONObject("mass_ratio_uncertainty_analysis").getJSONArray("covariance").getJSONArray(0).getDouble(1), 0.0)
    }

    private data class Fixture(val root: File, val source: org.framechanics.app.lategate.AdmittedLateGateSource)

    private fun fixture(): Fixture {
        val root = Files.createTempDirectory("gate5-lineage-uncertainty").toFile()
        val event = File(root, "event.json").also { it.writeText(Gate4ProductJsonCodec.encode(SyntheticLineageEvidence.eventProduct())) }
        return Fixture(root, LateGateSourceReader.admit(event))
    }

    private fun withEvidence(fixture: Fixture, kinematics: File = SyntheticLineageEvidence.kinematics(fixture.root)): ScientificLineageContext {
        var context = fixture.source.lineageContext
        listOf(kinematics, SyntheticLineageEvidence.metricScale(fixture.root), SyntheticLineageEvidence.camera(fixture.root), SyntheticLineageEvidence.clock(fixture.root), SyntheticLineageEvidence.contact(fixture.root)).forEach {
            context = context.withEvidence(TypedEvidenceAdmission.admit(it, SyntheticLineageEvidence.SESSION, LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST))
        }
        return context
    }

    private fun request() = Gate5LineageRequest(
        SyntheticLineageEvidence.TOPOLOGY, SyntheticLineageEvidence.EVENT, "kinematics_dep_kinematics", "scale", "camera", "clock", "contact",
        LineageAdmissionPurpose.ANALYTIC_OR_SYNTHETIC_TEST, LinearityAuditConfiguration(1.0, 1.0),
    )
}

private fun JSONArray.strings() = (0 until length()).map(::getString)
