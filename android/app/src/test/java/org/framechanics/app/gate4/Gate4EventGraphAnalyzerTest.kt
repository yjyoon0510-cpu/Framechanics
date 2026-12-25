package org.framechanics.app.gate4

import java.io.File
import org.framechanics.app.gate3.contract.AnonymousBodyHypothesis
import org.framechanics.app.gate3.contract.AnonymousBodyObservationProduct
import org.framechanics.app.gate3.contract.BodyBirthReason
import org.framechanics.app.gate3.contract.BodyStateObservation
import org.framechanics.app.gate3.contract.BodyTerminationReason
import org.framechanics.app.gate3.contract.DecodedSampleIdentityStatus
import org.framechanics.app.gate3.contract.FeatureObservation
import org.framechanics.app.gate3.contract.Gate3AnalysisConfiguration
import org.framechanics.app.gate3.contract.Gate3DerivedArtifactRef
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.gate3.contract.Gate3Performance
import org.framechanics.app.gate3.contract.Gate3SourceRef
import org.framechanics.app.gate3.contract.Gate3ValidationStatus
import org.framechanics.app.gate3.contract.Gate3WeightSemantics
import org.framechanics.app.gate3.contract.GlobalMotionEvidence
import org.framechanics.app.gate3.contract.GlobalMotionQuality
import org.framechanics.app.gate3.contract.GlobalIdentityHypothesis
import org.framechanics.app.gate3.contract.MotionSourceRole
import org.framechanics.app.gate3.contract.ObservationQualityLevel
import org.framechanics.app.gate3.contract.VisibilityState
import org.framechanics.app.gate4.contract.EventCause
import org.framechanics.app.gate4.contract.EventOrderingStatus
import org.framechanics.app.gate4.contract.Gate4ProductJsonCodec
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class Gate4EventGraphAnalyzerTest {
    @Test
    fun `smooth projected crossing produces no-contact near-pass rather than contact`() {
        val product = product(
            body("body_a", listOf(state(0, 0.0), state(1, 10.0), state(2, 20.0))),
            body("body_b", listOf(state(0, 20.0), state(1, 10.0), state(2, 0.0))),
        )

        val result = Gate4EventGraphAnalyzer().analyze(product)

        assertEquals(1, result.events.size)
        assertEquals(listOf(EventCause.NO_PHYSICAL_CONTACT_SUPPORTED), result.events.single().causeHypotheses.map { it.cause })
        assertTrue(result.events.single().contactHyperedges.isEmpty())
        assertEquals(0L, result.events.single().startPresentationTimeUs)
        assertEquals(200_000L, result.events.single().endPresentationTimeUs)
    }

    @Test
    fun `simultaneous three-body changes remain joint and order unresolved`() {
        val states = listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))
        val result = Gate4EventGraphAnalyzer().analyze(product(body("a", states), body("b", states), body("c", states)))

        val event = result.events.single()
        assertTrue(event.causeHypotheses.any { it.cause == EventCause.JOINT_MULTIBODY_CONTACT_CANDIDATE })
        assertEquals(EventOrderingStatus.UNRESOLVED_SIMULTANEOUS_OR_ORDER, event.orderingStatus)
        assertFalse(event.contactHyperedges.single().isPhysicalContactEstablished)
    }

    @Test
    fun `occlusion becomes competing tracking event and not contact`() {
        val result = Gate4EventGraphAnalyzer().analyze(product(body("a", listOf(
            state(0, 0.0), state(1, null, VisibilityState.FULLY_OCCLUDED), state(2, 20.0),
        ))))

        val event = result.events.single()
        assertTrue(event.causeHypotheses.any { it.cause == EventCause.OCCLUSION_OR_TRACKING_ARTIFACT })
        assertTrue(event.causeHypotheses.any { it.cause == EventCause.NO_PHYSICAL_CONTACT_SUPPORTED })
        assertTrue(event.contactHyperedges.isEmpty())
        assertEquals(Gate3Identifiability.NOT_IDENTIFIABLE, event.identifiability)
    }

    @Test
    fun `single discontinuity retains environment and external alternatives`() {
        val result = Gate4EventGraphAnalyzer().analyze(product(body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0)))))

        val event = result.events.single()
        assertTrue(event.causeHypotheses.any { it.cause == EventCause.BODY_ENVIRONMENT_CONTACT_CANDIDATE })
        assertTrue(event.causeHypotheses.any { it.cause == EventCause.EXTERNAL_OR_COMMON_CAUSE })
        assertTrue(event.participantAlternatives.any { it.any { p -> p.participantId == "environment_unresolved" } })
    }

    @Test
    fun `event graph JSON round trip preserves nested alternatives and refusal semantics`() {
        val original = Gate4EventGraphAnalyzer().analyze(product(
            body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))),
            body("b", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))),
        ))

        val decoded = Gate4ProductJsonCodec.decode(Gate4ProductJsonCodec.encode(original))

        assertEquals(original.events, decoded.events)
        assertEquals(original.source, decoded.source)
    }

    @Test
    fun `registered host envelope handles 180 frames and 32 bodies within bounded time`() {
        val bodies = (0 until 32).map { bodyIndex ->
            body("body_$bodyIndex", (0 until 180).map { frame -> state(frame, bodyIndex * 30.0 + frame * 0.1) })
        }
        val start = System.nanoTime()
        val input = product(*bodies.toTypedArray())
        val analyzer = Gate4EventGraphAnalyzer()
        val result = analyzer.analyze(input)
        val elapsedMillis = (System.nanoTime() - start) / 1_000_000L

        assertTrue("elapsed=${elapsedMillis}ms", elapsedMillis <= 2_000L)
        assertTrue("estimated=${analyzer.estimateAdditionalWorkingMemoryBytes(input)} bytes", analyzer.estimateAdditionalWorkingMemoryBytes(input) <= 16L * 1024L * 1024L)
        assertTrue(result.events.flatMap { it.contactHyperedges }.none { it.isPhysicalContactEstablished })
    }

    @Test
    fun `no body input refuses event inference`() {
        val result = Gate4EventGraphAnalyzer().analyze(product())

        assertTrue(result.events.isEmpty())
        assertTrue(result.diagnostics.contains("INSUFFICIENT_DATA_NO_BODY_HYPOTHESES"))
    }

    @Test
    fun `identity ambiguity is propagated to event rather than collapsed`() {
        val ambiguous = body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))).copy(
            identityIdentifiability = Gate3Identifiability.NOT_IDENTIFIABLE,
        )
        val event = Gate4EventGraphAnalyzer().analyze(product(ambiguous)).events.single()

        assertEquals(Gate3Identifiability.NOT_IDENTIFIABLE, event.identifiability)
    }

    @Test
    fun `global identity topology alternatives force event refusal even when segment labels look identifiable`() {
        val input = product(body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0)))).copy(
            globalIdentityHypotheses = listOf(
                GlobalIdentityHypothesis("identity_0", listOf("link_a"), emptyList(), 1.0, Gate3WeightSemantics.RELATIVE_SCORE, Gate3Identifiability.NOT_IDENTIFIABLE),
                GlobalIdentityHypothesis("identity_1", emptyList(), listOf("a"), .9, Gate3WeightSemantics.RELATIVE_SCORE, Gate3Identifiability.NOT_IDENTIFIABLE),
            ),
        )

        val result = Gate4EventGraphAnalyzer().analyze(input)

        assertEquals(Gate3Identifiability.NOT_IDENTIFIABLE, result.events.single().identifiability)
        assertTrue(result.diagnostics.contains("UPSTREAM_GLOBAL_IDENTITY_TOPOLOGY_AMBIGUITY_PROPAGATED"))
        assertEquals(setOf("identity_0", "identity_1"), result.identityTopologies.map { it.topologyId }.toSet())
        assertEquals(setOf("identity_0", "identity_1"), result.events.single().supportingIdentityTopologyIds.toSet())
        assertEquals(2, result.events.single().topologyParticipantAlternatives.size)
        assertTrue(result.identityTopologies.all { it.dependencyGroupIds.isNotEmpty() && it.bodyIdentityMapping.isNotEmpty() })
    }

    @Test
    fun `pair discontinuity retains camera and tracking alternatives when global model is poor`() {
        val poorGlobal = GlobalMotionEvidence("frame_0", "frame_1", "TRANSLATION", null, null, null, null, null, null, emptyList(), GlobalMotionQuality.POOR, false, listOf("synthetic"))
        val input = product(
            body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))),
            body("b", listOf(state(0, 20.0), state(1, 10.0), state(2, 10.0))),
        ).copy(globalMotion = listOf(poorGlobal))

        val event = Gate4EventGraphAnalyzer().analyze(input).events.single()

        assertTrue(event.causeHypotheses.any { it.cause == EventCause.BODY_BODY_CONTACT_CANDIDATE })
        assertTrue(event.causeHypotheses.any { it.cause == EventCause.CAMERA_MODEL_ERROR })
        assertTrue(event.causeHypotheses.any { it.cause == EventCause.OCCLUSION_OR_TRACKING_ARTIFACT })
    }

    @Test
    fun `closely timed changes preserve unresolved order`() {
        val first = body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0)))
        val second = body("b", listOf(state(0, 20.0), state(1, 30.0), state(2, 30.0))).copy(
            bodyStates = listOf(state(0, 20.0), state(1, 30.0).copy(presentationTimeUs = 150_000L), state(2, 30.0).copy(presentationTimeUs = 250_000L)),
        )
        val event = Gate4EventGraphAnalyzer().analyze(product(first, second)).events.single()

        assertEquals(EventOrderingStatus.UNRESOLVED_SIMULTANEOUS_OR_ORDER, event.orderingStatus)
        assertEquals(Gate3Identifiability.NOT_IDENTIFIABLE, event.identifiability)
    }

    @Test
    fun `missing body locations are diagnosed as insufficient data`() {
        val result = Gate4EventGraphAnalyzer().analyze(product(body("a", listOf(state(0, null), state(1, null), state(2, null)))))
        assertTrue(result.diagnostics.contains("INSUFFICIENT_DATA_NO_OBSERVED_BODY_LOCATION"))
    }

    @Test
    fun `event provenance references anonymous body frame and presentation time`() {
        val event = Gate4EventGraphAnalyzer().analyze(product(body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))))).events.single()
        assertTrue(event.supportingBodyStateRefs.all { it.matches(Regex("a:frame_[0-2]:[0-9]+")) })
    }

    @Test
    fun `seeded smooth projected crossings never establish contact`() {
        val random = Random(4_001)
        repeat(32) {
            val projectedOffset = random.nextDouble(-6.0, 6.0)
            val result = Gate4EventGraphAnalyzer().analyze(product(
                body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 20.0))),
                body("b", listOf(state(0, 20.0 + projectedOffset), state(1, 10.0 + projectedOffset), state(2, projectedOffset))),
            ))
            assertTrue(result.events.all { event -> event.contactHyperedges.none { it.isPhysicalContactEstablished } })
            assertTrue(result.events.any { event -> event.causeHypotheses.any { it.cause == EventCause.NO_PHYSICAL_CONTACT_SUPPORTED } })
        }
    }

    @Test
    fun `serialized Gate 4 reference cases agree with production candidate causes`() {
        val cases = JSONObject(referenceFile().readText()).getJSONArray("cases")
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val result = when (case.getString("kind")) {
                "smooth_near_pass" -> Gate4EventGraphAnalyzer().analyze(product(
                    body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 20.0))),
                    body("b", listOf(state(0, 20.0), state(1, 10.0), state(2, 0.0))),
                ))
                "occlusion" -> Gate4EventGraphAnalyzer().analyze(product(body("a", listOf(state(0, 0.0), state(1, null, VisibilityState.FULLY_OCCLUDED), state(2, 20.0)))))
                "single_discontinuity" -> Gate4EventGraphAnalyzer().analyze(product(body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0)))))
                "joint_change" -> Gate4EventGraphAnalyzer().analyze(product(*listOf("a", "b", "c").map { body(it, listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))) }.toTypedArray()))
                "two_body_discontinuity" -> Gate4EventGraphAnalyzer().analyze(product(
                    body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))),
                    body("b", listOf(state(0, 20.0), state(1, 30.0), state(2, 30.0))),
                ))
                else -> error("Unknown reference kind")
            }
            val expected = case.getJSONArray("expected_causes").let { values -> (0 until values.length()).map { EventCause.valueOf(values.getString(it)) }.toSet() }
            assertEquals(case.getString("case_id"), expected, result.events.single().causeHypotheses.map { it.cause }.toSet())
            assertFalse(case.getString("case_id"), result.events.flatMap { it.contactHyperedges }.any { it.isPhysicalContactEstablished })
            if (case.has("reference_time_us")) {
                val participants = case.getJSONArray("top2_participants").let { values -> (0 until values.length()).map { values.getString(it) }.toSet() }
                val metrics = Gate4ValidationMetrics.evaluate(result, listOf(Gate4IdentifiableEventTruth(case.getLong("reference_time_us"), participants)))
                assertEquals(case.getString("case_id"), 1.0, metrics.intervalContainment, 0.0)
                assertEquals(case.getString("case_id"), 1.0, metrics.supportWindowValidity, 0.0)
                assertEquals(case.getString("case_id"), 1.0, metrics.participantTopKRecall, 0.0)
            }
        }
    }

    @Test
    fun `frozen interval and top two participant metrics pass identifiable synthetic cases`() {
        val single = Gate4EventGraphAnalyzer().analyze(product(body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0)))))
        val pair = Gate4EventGraphAnalyzer().analyze(product(
            body("a", listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))),
            body("b", listOf(state(0, 20.0), state(1, 30.0), state(2, 30.0))),
        ))
        val joint = Gate4EventGraphAnalyzer().analyze(product(*listOf("a", "b", "c").map { body(it, listOf(state(0, 0.0), state(1, 10.0), state(2, 10.0))) }.toTypedArray()))
        val reports = listOf(
            Gate4ValidationMetrics.evaluate(single, listOf(Gate4IdentifiableEventTruth(100_000L, setOf("a", "environment_unresolved")))),
            Gate4ValidationMetrics.evaluate(pair, listOf(Gate4IdentifiableEventTruth(100_000L, setOf("a", "b")))),
            Gate4ValidationMetrics.evaluate(joint, listOf(Gate4IdentifiableEventTruth(100_000L, setOf("a", "b", "c")))),
        )
        assertTrue(reports.all { it.intervalContainment == 1.0 && it.supportWindowValidity == 1.0 && it.participantTopKRecall == 1.0 })
    }

    private fun referenceFile(): File = listOf(File("testdata/gate4/reference_cases_v1.json"), File("../testdata/gate4/reference_cases_v1.json"), File("../../testdata/gate4/reference_cases_v1.json")).firstOrNull(File::isFile)
        ?: error("Cannot locate Gate 4 reference fixture")

    private fun state(index: Int, x: Double?, visibility: VisibilityState = VisibilityState.VISIBLE) = BodyStateObservation(
        decodedFrameId = "frame_$index", presentationTimeUs = index * 100_000L,
        visibilityState = visibility, locationObserved = x != null, centerXPx = x, centerYPx = x?.let { 10.0 },
        inferredExtentRadiusPx = 5.0, locationIntervalRadiusPx = 1.0, supportingMotionGroupIds = emptyList(), stateSemantics = "SYNTHETIC",
    )

    private fun body(id: String, states: List<BodyStateObservation>) = AnonymousBodyHypothesis(
        id, emptyList(), emptyList(), states.first().presentationTimeUs, states.last().presentationTimeUs, states,
        BodyBirthReason.UNCERTAIN_ORIGIN, BodyTerminationReason.EVIDENCE_LOST, 1.0, "SYNTHETIC", emptyMap(),
        Gate3WeightSemantics.RELATIVE_SCORE, Gate3Identifiability.IDENTIFIABLE, emptyList(),
    )

    private fun product(vararg bodies: AnonymousBodyHypothesis) = AnonymousBodyObservationProduct(
        source = Gate3SourceRef("session", "g1", "g2", "gate2", "1", "gate2", "1", "video", "video", "UNKNOWN", "NOT_IDENTIFIABLE", false),
        configuration = Gate3AnalysisConfiguration(160, 120, 1, 1, 1, 1, 1, 1, 2, 0),
        decodedFrames = (0..2).map { index -> org.framechanics.app.gate3.contract.DecodedFrameObservation("frame_$index", index.toLong(), index * 100_000L, emptyList(), DecodedSampleIdentityStatus.EXACT_PTS_UNIQUE, 160, 120, 160, 120, 1.0, 1.0, ObservationQualityLevel.GOOD, 1.0, emptyList()) },
        featureObservationsArtifact = Gate3DerivedArtifactRef("features", "features", "jsonl", 0, 0, "hash", emptyList()),
        tracklets = emptyList(), globalMotion = emptyList(), motionGroups = emptyList(), bodyHypotheses = bodies.toList(), identityLinkCandidates = emptyList(), globalIdentityHypotheses = emptyList(),
        identityWeightSemantics = Gate3WeightSemantics.RELATIVE_SCORE, bodyCountMinimum = 0, bodyCountMaximum = bodies.size, bodyCountIdentifiability = Gate3Identifiability.IDENTIFIABLE,
        pruningDiagnostics = emptyList(), diagnostics = emptyList(), performance = Gate3Performance(3, 3, 0, 0, 0, 3), validationStatus = Gate3ValidationStatus.SYNTHETICALLY_VERIFIED,
    )
}
