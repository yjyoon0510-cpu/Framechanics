package org.framechanics.app.gate6.modal

import java.io.File
import kotlin.math.abs
import org.framechanics.app.gate3.contract.Gate3Identifiability
import org.framechanics.app.lineage.EvidenceClass
import org.framechanics.app.lineage.LineageAdmissionPurpose
import org.framechanics.app.lineage.LineageEdgeKind
import org.framechanics.app.lineage.LineageGate
import org.framechanics.app.lineage.LineageNodeKind
import org.framechanics.app.lineage.ScientificLineageDigests
import org.framechanics.app.lineage.ScientificLineageEdge
import org.framechanics.app.lineage.ScientificLineageFactory
import org.json.JSONArray
import org.json.JSONObject

internal object GeneralizedModalEvidenceAdmission {
    fun admit(
        boundary: GeneralizedModalVibrationInput,
        visualFile: File,
        geometryFile: File,
        boundaryFile: File,
        purpose: LineageAdmissionPurpose,
    ): AdmittedModalVibrationEvidence {
        val visualBytes = exactEvidenceBytes(visualFile, "VISUAL_VIBRATION_EVIDENCE")
        val geometryBytes = exactEvidenceBytes(geometryFile, "STRUCTURAL_GEOMETRY_EVIDENCE")
        val boundaryBytes = exactEvidenceBytes(boundaryFile, "STRUCTURAL_BOUNDARY_EVIDENCE")
        val visualRoot = JSONObject(visualBytes.toString(Charsets.UTF_8))
        val geometryRoot = JSONObject(geometryBytes.toString(Charsets.UTF_8))
        val boundaryRoot = JSONObject(boundaryBytes.toString(Charsets.UTF_8))
        requireSchema(visualRoot, GENERALIZED_VISUAL_VIBRATION_EVIDENCE_SCHEMA, "VISUAL_VIBRATION")
        requireSchema(geometryRoot, GENERALIZED_STRUCTURAL_GEOMETRY_EVIDENCE_SCHEMA, "STRUCTURAL_GEOMETRY")
        requireSchema(boundaryRoot, GENERALIZED_STRUCTURAL_BOUNDARY_EVIDENCE_SCHEMA, "STRUCTURAL_BOUNDARY")
        val session = boundary.lineageContext.graph.sessionId
        listOf(visualRoot, geometryRoot, boundaryRoot).forEach { root ->
            require(root.getString("session_id") == session) { "MODAL_EVIDENCE_SESSION_MISMATCH" }
            require(root.getString("source_association_node_id") == boundary.sourceAssociationNodeId) { "MODAL_EVIDENCE_ASSOCIATION_ROOT_MISMATCH" }
        }
        val nodes = boundary.lineageContext.graph.nodes.associateBy { it.nodeId }
        val knownBodies = nodes.values.flatMap { it.bodyIds }.toSet()
        val searchableScope = nodes.values.joinToString("\n") { it.nodeId + "\n" + it.payloadJson }

        val visualClass = EvidenceClass.valueOf(visualRoot.getString("evidence_class"))
        val geometryClass = EvidenceClass.valueOf(geometryRoot.getString("evidence_class"))
        val boundaryClass = EvidenceClass.valueOf(boundaryRoot.getString("evidence_class"))
        val visualSources = sources(visualRoot, nodes, "VISUAL_VIBRATION")
        val geometrySources = sources(geometryRoot, nodes, "STRUCTURAL_GEOMETRY")
        val boundarySources = sources(boundaryRoot, nodes, "STRUCTURAL_BOUNDARY")
        if (purpose == LineageAdmissionPurpose.PHYSICAL_INFERENCE) {
            require(listOf(visualClass, geometryClass, boundaryClass).all { it == EvidenceClass.PHYSICAL_MEASUREMENT }) {
                "SYNTHETIC_MODAL_EVIDENCE_NOT_PHYSICAL"
            }
            require(listOf(visualSources, geometrySources, boundarySources).all { it.isNotEmpty() }) { "CALLER_CREATED_MODAL_EVIDENCE_NOT_PHYSICAL" }
            require((visualSources + geometrySources + boundarySources).map(nodes::getValue).all { it.evidenceClass == EvidenceClass.PHYSICAL_MEASUREMENT }) {
                "MODAL_PHYSICAL_SOURCE_LINEAGE_INCOMPLETE"
            }
            require(visualSources.map(nodes::getValue).any { it.nodeKind in setOf(LineageNodeKind.LOCAL_VISUAL_OBSERVATION,
                LineageNodeKind.GATE3_BODY_OBSERVATION_PRODUCT, LineageNodeKind.INDEXED_OBSERVATION) }) {
                "VISUAL_VIBRATION_PHYSICAL_OBSERVATION_LINEAGE_MISSING"
            }
        }
        val visualDependencies = dependencies(visualRoot, "VISUAL_VIBRATION")
        val geometryDependencies = dependencies(geometryRoot, "STRUCTURAL_GEOMETRY")
        val boundaryDependencies = dependencies(boundaryRoot, "STRUCTURAL_BOUNDARY")

        val coordinateFrame = visualRoot.getString("coordinate_frame_id").also { require(it.isNotBlank()) { "VISUAL_VIBRATION_COORDINATE_FRAME_MISSING" } }
        val clock = visualRoot.getString("clock_domain_id").also { require(it.isNotBlank()) { "VISUAL_VIBRATION_CLOCK_MISSING" } }
        val observations = visualRoot.getJSONArray("observations").objects().map { row ->
            val bodyIds = row.getJSONArray("candidate_body_ids").strings()
            require(bodyIds.isNotEmpty() && bodyIds.all(knownBodies::contains)) { "VISUAL_VIBRATION_BODY_SCOPE_NOT_ADMITTED" }
            val topology = row.getString("identity_topology_id")
            val camera = row.getString("camera_hypothesis_id")
            require(topology.isNotBlank() && searchableScope.contains(topology)) { "VISUAL_VIBRATION_TOPOLOGY_NOT_ADMITTED" }
            require(camera.isNotBlank() && searchableScope.contains(camera)) { "VISUAL_VIBRATION_CAMERA_HYPOTHESIS_NOT_ADMITTED" }
            val start = row.getLong("start_presentation_time_us"); val end = row.getLong("end_presentation_time_us")
            require(start <= end) { "VISUAL_VIBRATION_TIME_INTERVAL_INVALID" }
            val frequency = row.optionalRange("frequency_min_hz", "frequency_max_hz", "VISUAL_FREQUENCY")
            frequency?.let { require(it.start >= 0.0) { "VISUAL_FREQUENCY_NEGATIVE" } }
            val sigma = row.nullableDouble("frequency_standard_deviation_hz")
            require(sigma == null || sigma.isFinite() && sigma > 0.0) { "VISUAL_FREQUENCY_UNCERTAINTY_INVALID" }
            val samplingRate = row.getDouble("sampling_rate_hz")
            require(samplingRate.isFinite() && samplingRate > 0.0) { "VISUAL_SAMPLING_RATE_INVALID" }
            val exposure = row.requiredRange("exposure_min_seconds", "exposure_max_seconds", "EXPOSURE")
            val readout = row.requiredRange("rolling_readout_min_seconds", "rolling_readout_max_seconds", "READOUT")
            require(exposure.start >= 0.0 && readout.start >= 0.0) { "VISUAL_EXPOSURE_OR_READOUT_NEGATIVE" }
            val amplitude = row.nullableDouble("amplitude_image_units")
            val phase = row.nullableDouble("phase_radians")
            require(listOfNotNull(amplitude, phase).all(Double::isFinite) && (amplitude == null || amplitude >= 0.0)) { "VISUAL_AMPLITUDE_OR_PHASE_INVALID" }
            val samples = row.getJSONArray("mode_shape_samples").objects().map { sample ->
                val covariance = sample.getJSONArray("covariance").matrix2()
                require(covariance[0][0] >= 0.0 && covariance[1][1] >= 0.0 &&
                    covariance[0][0] * covariance[1][1] - covariance[0][1] * covariance[1][0] >= -64.0 * Math.ulp(1.0)) {
                    "VISUAL_MODE_SHAPE_COVARIANCE_NOT_POSITIVE_SEMIDEFINITE"
                }
                VisualModeShapeSample(sample.getString("feature_id"), sample.getDouble("image_x"), sample.getDouble("image_y"),
                    sample.getDouble("relative_displacement_real"), sample.getDouble("relative_displacement_imaginary"), covariance,
                    sample.getBoolean("observed")).also { value ->
                    require(listOf(value.imageX, value.imageY, value.relativeDisplacementReal, value.relativeDisplacementImaginary).all(Double::isFinite)) {
                        "VISUAL_MODE_SHAPE_SAMPLE_NONFINITE"
                    }
                }
            }
            val motions = row.getJSONArray("motion_alternatives").strings().map(VisualMotionAlternative::valueOf)
            require(motions.isNotEmpty() && (VisualMotionAlternative.STRUCTURAL_DEFORMATION_CANDIDATE !in motions ||
                motions.any { it != VisualMotionAlternative.STRUCTURAL_DEFORMATION_CANDIDATE })) {
                "VISUAL_DEFORMATION_CANNOT_BE_SOLE_MOTION_ALTERNATIVE"
            }
            val responses = row.getJSONArray("response_alternatives").strings().map(StructuralResponseKind::valueOf)
            require(responses.isNotEmpty()) { "VISUAL_RESPONSE_ALTERNATIVES_MISSING" }
            val aliases = row.optJSONArray("alias_frequency_intervals_hz")?.objectsOrArraysAsRanges().orEmpty()
            val rowDependencies = (visualDependencies + row.optJSONArray("dependency_group_ids").orEmptyStrings()).distinct()
            VisualVibrationObservation(row.getString("observation_id"), bodyIds, topology, camera, start, end, frequency, sigma,
                samplingRate, exposure, readout, amplitude, phase, samples, motions, responses, aliases, rowDependencies,
                row.optJSONArray("diagnostics").orEmptyStrings())
        }
        require(observations.isNotEmpty() && observations.map { it.observationId }.distinct().size == observations.size) { "VISUAL_VIBRATION_OBSERVATIONS_INVALID" }

        val geometryHypotheses = geometryRoot.getJSONArray("hypotheses").objects().map { row ->
            val bodyIds = row.getJSONArray("candidate_body_ids").strings()
            require(bodyIds.isNotEmpty() && bodyIds.all(knownBodies::contains)) { "STRUCTURAL_GEOMETRY_BODY_SCOPE_NOT_ADMITTED" }
            val topologies = row.getJSONArray("identity_topology_ids").strings()
            require(topologies.isNotEmpty() && topologies.all(searchableScope::contains)) { "STRUCTURAL_GEOMETRY_TOPOLOGY_NOT_ADMITTED" }
            val scale = StructuralGeometryScaleStatus.valueOf(row.getString("scale_status"))
            val dimensions = row.getJSONArray("dimensions").objects().map { dimension ->
                val range = dimension.requiredRange("minimum", "maximum", "GEOMETRY_DIMENSION")
                val unit = dimension.getString("unit")
                val anchor = dimension.nullableString("metric_anchor_node_id")
                require(range.start >= 0.0 && unit.isNotBlank()) { "STRUCTURAL_GEOMETRY_DIMENSION_INVALID" }
                if (unit in setOf("metre", "square_metre", "cubic_metre")) {
                    require(scale == StructuralGeometryScaleStatus.METRIC_ANCHORED && anchor != null &&
                        nodes[anchor]?.nodeKind == LineageNodeKind.METRIC_SCALE_CALIBRATION) { "UNANCHORED_METRIC_GEOMETRY" }
                } else require(anchor == null) { "NONMETRIC_GEOMETRY_CANNOT_CARRY_METRIC_ANCHOR" }
                StructuralDimensionEvidence(dimension.getString("quantity"), range, unit,
                    dimension.getString("coordinate_frame_id"), anchor)
            }
            val score = row.getDouble("relative_score")
            require(score.isFinite() && score >= 0.0) { "STRUCTURAL_GEOMETRY_SCORE_INVALID" }
            StructuralGeometryHypothesis(row.getString("hypothesis_id"), bodyIds, topologies,
                row.getJSONArray("shape_family_alternatives").strings(), dimensions, scale, score,
                (geometryDependencies + row.optJSONArray("dependency_group_ids").orEmptyStrings()).distinct(),
                row.optJSONArray("assumptions").orEmptyStrings())
        }
        require(geometryHypotheses.isNotEmpty() && geometryHypotheses.map { it.hypothesisId }.distinct().size == geometryHypotheses.size) {
            "STRUCTURAL_GEOMETRY_HYPOTHESES_INVALID"
        }

        val parsedBoundaryHypotheses = boundaryRoot.getJSONArray("hypotheses").objects().map { row ->
            val bodyIds = row.getJSONArray("candidate_body_ids").strings()
            require(bodyIds.isNotEmpty() && bodyIds.all(knownBodies::contains)) { "STRUCTURAL_BOUNDARY_BODY_SCOPE_NOT_ADMITTED" }
            val topologies = row.getJSONArray("identity_topology_ids").strings()
            require(topologies.isNotEmpty() && topologies.all(searchableScope::contains)) { "STRUCTURAL_BOUNDARY_TOPOLOGY_NOT_ADMITTED" }
            val start = row.nullableLong("start_presentation_time_us"); val end = row.nullableLong("end_presentation_time_us")
            require((start == null) == (end == null) && (start == null || start <= end!!)) { "STRUCTURAL_BOUNDARY_TIME_SCOPE_INVALID" }
            val score = row.getDouble("relative_score")
            require(score.isFinite() && score >= 0.0) { "STRUCTURAL_BOUNDARY_SCORE_INVALID" }
            StructuralBoundaryHypothesis(row.getString("hypothesis_id"), StructuralBoundaryKind.valueOf(row.getString("kind")), bodyIds, topologies,
                row.getJSONArray("support_candidate_ids").strings(), start, end, score, row.getBoolean("directly_known"),
                (boundaryDependencies + row.optJSONArray("dependency_group_ids").orEmptyStrings()).distinct(), row.optJSONArray("assumptions").orEmptyStrings())
        }
        require(parsedBoundaryHypotheses.isNotEmpty() && parsedBoundaryHypotheses.map { it.hypothesisId }.distinct().size == parsedBoundaryHypotheses.size &&
            parsedBoundaryHypotheses.any { it.kind == StructuralBoundaryKind.UNKNOWN_BOUNDARY }) {
            "STRUCTURAL_BOUNDARY_HYPOTHESES_MUST_RETAIN_UNKNOWN"
        }
        // Repeated transport of the same boundary observation is not a new discrete physical
        // alternative. Keep one deterministic representative so a duplicate cannot evade
        // Gate 7's within-system duplicate-factor guard by receiving a fresh ordinal ID.
        val boundaryHypotheses = parsedBoundaryHypotheses.groupBy { hypothesis -> listOf(
            hypothesis.kind.name, hypothesis.candidateBodyIds.sorted().joinToString(","), hypothesis.identityTopologyIds.sorted().joinToString(","),
            hypothesis.supportCandidateIds.sorted().joinToString(","), hypothesis.startPresentationTimeUs.toString(), hypothesis.endPresentationTimeUs.toString(),
            hypothesis.relativeScore.toString(), hypothesis.directlyKnown.toString(), hypothesis.dependencyGroupIds.sorted().joinToString(","),
            hypothesis.assumptions.sorted().joinToString(","),
        ).joinToString("|") }.values.map { equivalents -> equivalents.minBy(StructuralBoundaryHypothesis::hypothesisId) }
            .sortedBy(StructuralBoundaryHypothesis::hypothesisId)

        val visual = GeneralizedVisualVibrationEvidence(visualRoot.getString("evidence_id"), session, boundary.sourceAssociationNodeId,
            coordinateFrame, clock, observations, visualSources, visualDependencies, visualClass, visualRoot.getString("validation_status"),
            visualFile.canonicalPath, ScientificLineageDigests.sha256(visualBytes))
        val geometry = GeneralizedStructuralGeometryEvidence(geometryRoot.getString("evidence_id"), session, boundary.sourceAssociationNodeId,
            geometryHypotheses, geometrySources, geometryDependencies, geometryClass, geometryRoot.getString("validation_status"),
            geometryFile.canonicalPath, ScientificLineageDigests.sha256(geometryBytes))
        val structuralBoundary = GeneralizedStructuralBoundaryEvidence(boundaryRoot.getString("evidence_id"), session, boundary.sourceAssociationNodeId,
            boundaryHypotheses, boundarySources, boundaryDependencies, boundaryClass, boundaryRoot.getString("validation_status"),
            boundaryFile.canonicalPath, ScientificLineageDigests.sha256(boundaryBytes))

        val evidenceNodes = listOf(
            evidenceNode(visual.evidenceId, LineageNodeKind.VISUAL_VIBRATION_EVIDENCE, visualRoot, visual.artifactSha256, visualSources,
                observations.flatMap { it.candidateBodyIds }.distinct(), visualDependencies, visualClass, visual.validationStatus,
                coordinateFrame, clock, listOf("CAMERA_AND_BODY_TOPOLOGY_CONDITIONED", "SUBPIXEL_OUTPUT_NOT_PHYSICAL_ACCURACY")),
            evidenceNode(geometry.evidenceId, LineageNodeKind.STRUCTURAL_GEOMETRY_EVIDENCE, geometryRoot, geometry.artifactSha256, geometrySources,
                geometryHypotheses.flatMap { it.candidateBodyIds }.distinct(), geometryDependencies, geometryClass, geometry.validationStatus,
                "partial_structural_geometry", null, listOf("NO_MONOCULAR_METRIC_FABRICATION", "PARTIAL_GEOMETRY_RETAINED")),
            evidenceNode(structuralBoundary.evidenceId, LineageNodeKind.STRUCTURAL_BOUNDARY_EVIDENCE, boundaryRoot, structuralBoundary.artifactSha256, boundarySources,
                boundaryHypotheses.flatMap { it.candidateBodyIds }.distinct(), boundaryDependencies, boundaryClass, structuralBoundary.validationStatus,
                "latent_boundary_state", clock, listOf("STATIONARY_POINT_NOT_CLAMP_PROOF", "UNKNOWN_BOUNDARY_RETAINED")),
        )
        val edges = evidenceNodes.flatMap { node -> node.sourceNodeIds.map { source -> ScientificLineageEdge(source, node.nodeId,
            if (source == boundary.sourceAssociationNodeId) LineageEdgeKind.DERIVED_FROM else LineageEdgeKind.SUPPORTED_BY) } }
        val context = boundary.lineageContext.appendAll(evidenceNodes, edges)
        return AdmittedModalVibrationEvidence.verified(boundary, visual, geometry, structuralBoundary, context)
    }

    private fun evidenceNode(id: String, kind: LineageNodeKind, root: JSONObject, digest: String, sources: List<String>, bodyIds: List<String>,
        dependencies: List<String>, evidenceClass: EvidenceClass, validation: String, coordinateFrame: String?, clock: String?, assumptions: List<String>) =
        ScientificLineageFactory.node(id, kind, LineageGate.GATE6, "org.framechanics.gate6.modal_evidence_admission", "1.0.0",
            (listOf(root.getString("source_association_node_id")) + sources).distinct(), bodyIds, emptyList(), null, coordinateFrame, clock,
            sources, dependencies, Gate3Identifiability.NOT_IDENTIFIABLE, assumptions, validation, evidenceClass,
            JSONObject(root.toString()).put("artifact_sha256", digest).toString())

    private fun requireSchema(root: JSONObject, schema: String, label: String) =
        require(root.getString("schema_name") == schema && root.getString("schema_version") == GENERALIZED_MODAL_VERSION) { "UNSUPPORTED_${label}_EVIDENCE" }

    private fun sources(root: JSONObject, nodes: Map<String, *>, label: String) = root.getJSONArray("source_evidence_node_ids").strings().also { values ->
        require(values.distinct().size == values.size && values.none(String::isBlank) && values.all(nodes::containsKey)) { "${label}_SOURCE_NOT_ADMITTED" }
    }

    private fun dependencies(root: JSONObject, label: String) = root.getJSONArray("dependency_group_ids").strings().also { values ->
        require(values.isNotEmpty() && values.distinct().size == values.size && values.none(String::isBlank)) { "${label}_DEPENDENCIES_INVALID" }
    }
}

private fun JSONArray.strings() = (0 until length()).map(::getString)
private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)
private fun JSONArray?.orEmptyStrings() = if (this == null) emptyList() else strings()
private fun JSONObject.nullableDouble(name: String) = if (!has(name) || isNull(name)) null else getDouble(name)
private fun JSONObject.nullableLong(name: String) = if (!has(name) || isNull(name)) null else getLong(name)
private fun JSONObject.nullableString(name: String) = if (!has(name) || isNull(name)) null else getString(name)
private fun JSONObject.optionalRange(low: String, high: String, label: String): ClosedFloatingPointRange<Double>? {
    val minimum = nullableDouble(low); val maximum = nullableDouble(high)
    require((minimum == null) == (maximum == null)) { "${label}_INTERVAL_INCOMPLETE" }
    if (minimum == null) return null
    require(minimum.isFinite() && maximum!!.isFinite() && minimum <= maximum) { "${label}_INTERVAL_INVALID" }
    return minimum..maximum
}
private fun JSONObject.requiredRange(low: String, high: String, label: String) =
    requireNotNull(optionalRange(low, high, label)) { "${label}_INTERVAL_MISSING" }
private fun JSONArray.matrix2(): List<List<Double>> {
    require(length() == 2) { "COVARIANCE_DIMENSION_MISMATCH" }
    val matrix = (0 until 2).map { row -> getJSONArray(row).let { values ->
        require(values.length() == 2) { "COVARIANCE_DIMENSION_MISMATCH" }
        (0 until 2).map { column -> values.getDouble(column).also { require(it.isFinite()) { "COVARIANCE_NONFINITE" } } }
    } }
    require(abs(matrix[0][1] - matrix[1][0]) <= 16.0 * Math.ulp(maxOf(1.0, abs(matrix[0][1]), abs(matrix[1][0])))) { "COVARIANCE_NOT_SYMMETRIC" }
    return matrix
}
private fun JSONArray.objectsOrArraysAsRanges() = (0 until length()).map { index ->
    val row = getJSONArray(index)
    require(row.length() == 2) { "ALIAS_INTERVAL_INVALID" }
    val low = row.getDouble(0); val high = row.getDouble(1)
    require(low.isFinite() && high.isFinite() && 0.0 <= low && low <= high) { "ALIAS_INTERVAL_INVALID" }
    low..high
}
