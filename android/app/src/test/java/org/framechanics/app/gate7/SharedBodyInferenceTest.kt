package org.framechanics.app.gate7

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SharedBodyInferenceTest {
    private val inference = SharedBodyInference()
    @Test fun `shared repeated evidence reduces uncertainty and predicts held out`() {
        val result = inference.combine(listOf(legacy("e1", "topology_a", 2.0, .2), legacy("e2", "topology_a", 2.2, .2)), legacy("e3", "topology_a", 2.1, .2))
        assertEquals(2.1, result.value!!, 1e-12); assertTrue(result.standardDeviation!! < .2); assertEquals(0.0, result.heldOutResidual!!, 1e-12)
        assertEquals(HeldOutPredictionStatus.PREDICTED, result.heldOutPredictionStatus)
    }
    @Test fun `alternate identities refuse pooling`() {
        val result = inference.combine(listOf(legacy("e1", "a", 2.0, .2), legacy("e2", "b", 2.0, .2)))
        assertEquals(GlobalInferenceStatus.NOT_IDENTIFIABLE, result.status)
    }
    @Test fun `incompatible repeated evidence is discrepancy not average`() {
        val result = inference.combine(listOf(legacy("e1", "a", 1.0, .1), legacy("e2", "a", 3.0, .1)))
        assertEquals(GlobalInferenceStatus.MODEL_DISCREPANCY, result.status)
    }
    @Test fun `topology alternatives are retained rather than silently selected`() {
        val result = inference.combine(listOf(legacy("e1", "a", 2.0, .2), legacy("e2", "b", 3.0, .2)))
        assertEquals(GlobalInferenceStatus.NOT_IDENTIFIABLE, result.status)
        assertEquals(listOf("a", "b"), result.topologyAlternatives.map { it.identityTopologyId })
        assertTrue(result.topologyAlternatives.all { it.status == GlobalInferenceStatus.IDENTIFIABLE })
    }
    @Test fun `held out evidence from different identity topology is not scored as prediction`() {
        val result = inference.combine(
            listOf(legacy("e1", "a", 2.0, .2), legacy("e2", "a", 2.2, .2)),
            legacy("e3", "b", 2.1, .2),
        )
        assertEquals(GlobalInferenceStatus.IDENTIFIABLE, result.status)
        assertEquals(HeldOutPredictionStatus.NOT_IDENTIFIABLE, result.heldOutPredictionStatus)
        assertEquals(null, result.heldOutResidual)
    }
    @Test fun `failed comparable held out prediction is model discrepancy`() {
        val result = inference.combine(
            listOf(legacy("e1", "a", 2.0, .2), legacy("e2", "a", 2.2, .2)),
            legacy("e3", "a", 4.0, .2),
        )
        assertEquals(HeldOutPredictionStatus.MODEL_DISCREPANCY, result.heldOutPredictionStatus)
    }
    @Test fun `seeded repeated identifiable observations reduce uncertainty without topology collapse`() {
        val random = Random(7_001)
        repeat(32) {
            val trueRatio = random.nextDouble(.2, 5.0)
            val sigma = random.nextDouble(.05, .2)
            val first = trueRatio - sigma * .25
            val second = trueRatio + sigma * .25
            val result = inference.combine(listOf(legacy("e1", "topology", first, sigma), legacy("e2", "topology", second, sigma)))
            assertEquals(GlobalInferenceStatus.IDENTIFIABLE, result.status)
            assertEquals(trueRatio, result.value!!, 1e-12)
            assertTrue(result.standardDeviation!! < sigma)
        }
    }
    @Test fun `independent dependency groups reduce uncertainty and support held out prediction`() {
        val result = inference.combineDependencyAware(
            listOf(combo("e1", 2.0, .2, "g1"), combo("e2", 2.2, .2, "g2")),
            combo("e3", 2.1, .2, "g3"),
        )
        assertEquals(GlobalInferenceStatus.IDENTIFIABLE, result.status)
        assertEquals(2.1, result.value!!, 1e-12)
        assertTrue(result.standardDeviation!! < .2)
        assertEquals(HeldOutPredictionStatus.PREDICTED, result.heldOutPredictionStatus)
    }
    @Test fun `same dependency group does not falsely reduce uncertainty`() {
        val result = inference.combineDependencyAware(listOf(combo("e1", 2.0, .2, "g1"), combo("e2", 2.2, .2, "g1")))
        assertEquals(2.1, result.value!!, 1e-12)
        assertEquals(.2, result.standardDeviation!!, 1e-12)
        assertEquals(1, result.alternatives.single().independentDependencyGroupCount)
    }
    @Test fun `held out dependency group leakage is not predictive validation`() {
        val result = inference.combineDependencyAware(listOf(combo("e1", 2.0, .2, "g1")), combo("e2", 2.0, .2, "g1"))
        assertEquals(HeldOutPredictionStatus.NOT_IDENTIFIABLE, result.heldOutPredictionStatus)
        assertTrue(result.diagnostics.contains("HELD_OUT_DEPENDENCY_GROUP_LEAKS_TRAINING"))
    }
    @Test fun `dependency aware topology alternatives remain uncollapsed`() {
        val result = inference.combineDependencyAware(listOf(combo("e1", 2.0, .2, "g1", topology = "a"), combo("e2", 3.0, .2, "g2", topology = "b")))
        assertEquals(GlobalInferenceStatus.NOT_IDENTIFIABLE, result.status)
        assertEquals(listOf("a", "b"), result.alternatives.map { it.identityTopologyId })
    }
    @Test fun `incompatible evidence within one dependency group is discrepancy`() {
        val result = inference.combineDependencyAware(listOf(combo("e1", 1.0, .1, "g1"), combo("e2", 3.0, .1, "g1")))
        assertEquals(GlobalInferenceStatus.MODEL_DISCREPANCY, result.status)
    }
    @Test fun `legacy pooling refuses uncertainty reduction without declared independence`() {
        val result = inference.combine(listOf(
            RatioObservation("e1", "a", 2.0, .2),
            RatioObservation("e2", "a", 2.1, .2),
        ))
        assertEquals(GlobalInferenceStatus.NOT_IDENTIFIABLE, result.status)
        assertTrue(result.diagnostics.contains("EVIDENCE_INDEPENDENCE_NOT_DECLARED"))
    }
    @Test fun `legacy pooling refuses repeated dependency group`() {
        val result = inference.combine(listOf(
            legacy("e1", "a", 2.0, .2, "shared"),
            legacy("e2", "a", 2.1, .2, "shared"),
        ))
        assertEquals(GlobalInferenceStatus.NOT_IDENTIFIABLE, result.status)
        assertTrue(result.diagnostics.contains("CORRELATED_REPEATED_EVIDENCE_REQUIRES_DEPENDENCY_AWARE_COMBINATION"))
    }
    @Test fun `explicit graph admits only topology-connected parameter evidence`() {
        val graph = SharedEvidenceGraph(
            listOf(SharedIdentityTopology("a_b", setOf("a", "b"))),
            listOf(SharedParameterNode("mass_ratio:a_over_b", setOf("a", "b"))),
            listOf(edge("e1", 2.0, "g1"), edge("e2", 2.2, "g2")),
        )
        val result = SharedEvidenceGraphInference().combine(graph, edge("e3", 2.1, "g3"))
        assertEquals(GlobalInferenceStatus.IDENTIFIABLE, result.status)
        assertEquals(HeldOutPredictionStatus.PREDICTED, result.heldOutPredictionStatus)
    }
    @Test fun `graph rejects parameter body not represented by topology`() {
        val graph = SharedEvidenceGraph(
            listOf(SharedIdentityTopology("a_only", setOf("a"))),
            listOf(SharedParameterNode("mass_ratio:a_over_b", setOf("a", "b"))),
            listOf(SharedEvidenceEdge("e1", "a_only", "mass_ratio:a_over_b", 2.0, .2, "g1")),
        )
        val result = SharedEvidenceGraphInference().combine(graph)
        assertEquals(GlobalInferenceStatus.NOT_IDENTIFIABLE, result.status)
        assertTrue(result.diagnostics.contains("EDGE_PARAMETER_BODIES_NOT_IN_TOPOLOGY_e1"))
    }
    @Test fun `graph topology alternatives remain separate rather than selected`() {
        val graph = SharedEvidenceGraph(
            listOf(SharedIdentityTopology("a_b", setOf("a", "b")), SharedIdentityTopology("c_d", setOf("c", "d"))),
            listOf(SharedParameterNode("ratio", setOf("a", "b")), SharedParameterNode("ratio_cd", setOf("c", "d"))),
            listOf(SharedEvidenceEdge("e1", "a_b", "ratio", 2.0, .2, "g1"), SharedEvidenceEdge("e2", "c_d", "ratio_cd", 2.0, .2, "g2")),
        )
        val result = SharedEvidenceGraphInference().combine(graph)
        assertEquals(GlobalInferenceStatus.NOT_IDENTIFIABLE, result.status)
        assertEquals(2, result.alternatives.size)
    }
    private fun combo(event: String, value: Double, sigma: Double, group: String, topology: String = "a") = SharedCombinationObservation(event, topology, "mass_ratio:a_over_b", value, sigma, group)
    private fun legacy(event: String, topology: String, value: Double, sigma: Double, group: String = event) = RatioObservation(event, topology, value, sigma, group)
    private fun edge(event: String, value: Double, group: String) = SharedEvidenceEdge(event, "a_b", "mass_ratio:a_over_b", value, .2, group)
}
