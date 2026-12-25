package org.framechanics.app.gate3.contract

import org.json.JSONArray
import org.json.JSONObject

class UnsupportedGate3ProductVersionException(version: String) :
    IllegalArgumentException("Unsupported Gate 3 product schema version: $version")

object Gate3ProductJsonCodec {
    fun encode(value: AnonymousBodyObservationProduct): String = toJson(value).toString(2)

    fun decode(json: String): AnonymousBodyObservationProduct {
        val root = JSONObject(json)
        require(root.getString("schema_name") == GATE3_PRODUCT_SCHEMA_NAME) {
            "Unexpected Gate 3 schema: ${root.getString("schema_name")}" 
        }
        val version = root.getString("schema_version")
        if (version.substringBefore('.').toIntOrNull() != GATE3_PRODUCT_SCHEMA_VERSION.substringBefore('.').toInt()) {
            throw UnsupportedGate3ProductVersionException(version)
        }
        return AnonymousBodyObservationProduct(
            schemaName = root.getString("schema_name"),
            schemaVersion = version,
            algorithmId = root.getString("algorithm_id"),
            algorithmVersion = root.getString("algorithm_version"),
            source = source(root.getJSONObject("source")),
            configuration = configuration(root.getJSONObject("configuration")),
            decodedFrames = root.array("decoded_frames").objects(::decodedFrame),
            featureObservationsArtifact = artifact(root.getJSONObject("feature_observations_artifact")),
            tracklets = root.array("tracklets").objects(::tracklet),
            globalMotion = root.array("global_motion").objects(::globalMotion),
            motionGroups = root.array("motion_groups").objects(::motionGroup),
            bodyHypotheses = root.array("body_hypotheses").objects(::body),
            identityLinkCandidates = root.array("identity_link_candidates").objects(::identityLink),
            globalIdentityHypotheses = root.array("global_identity_hypotheses").objects(::globalIdentity),
            identityWeightSemantics = Gate3WeightSemantics.valueOf(root.getString("identity_weight_semantics")),
            bodyCountMinimum = root.getInt("body_count_minimum"),
            bodyCountMaximum = root.getInt("body_count_maximum"),
            bodyCountIdentifiability = Gate3Identifiability.valueOf(root.getString("body_count_identifiability")),
            bodyCountScope = if (root.has("body_count_scope")) {
                Gate3BodyCountScope.valueOf(root.getString("body_count_scope"))
            } else {
                Gate3BodyCountScope.LEGACY_UNSCOPED
            },
            pruningDiagnostics = root.array("pruning_diagnostics").objects(::pruning),
            diagnostics = root.array("diagnostics").objects(::diagnostic),
            performance = performance(root.getJSONObject("performance")),
            validationStatus = Gate3ValidationStatus.valueOf(root.getString("validation_status")),
        )
    }

    private fun toJson(value: AnonymousBodyObservationProduct) = JSONObject()
        .put("schema_name", value.schemaName)
        .put("schema_version", value.schemaVersion)
        .put("algorithm_id", value.algorithmId)
        .put("algorithm_version", value.algorithmVersion)
        .put("source", toJson(value.source))
        .put("configuration", toJson(value.configuration))
        .put("decoded_frames", value.decodedFrames.array(::toJson))
        .put("feature_observations_artifact", toJson(value.featureObservationsArtifact))
        .put("tracklets", value.tracklets.array(::toJson))
        .put("global_motion", value.globalMotion.array(::toJson))
        .put("motion_groups", value.motionGroups.array(::toJson))
        .put("body_hypotheses", value.bodyHypotheses.array(::toJson))
        .put("identity_link_candidates", value.identityLinkCandidates.array(::toJson))
        .put("global_identity_hypotheses", value.globalIdentityHypotheses.array(::toJson))
        .put("identity_weight_semantics", value.identityWeightSemantics.name)
        .put("body_count_minimum", value.bodyCountMinimum)
        .put("body_count_maximum", value.bodyCountMaximum)
        .put("body_count_identifiability", value.bodyCountIdentifiability.name)
        .put("body_count_scope", value.bodyCountScope.name)
        .put("pruning_diagnostics", value.pruningDiagnostics.array(::toJson))
        .put("diagnostics", value.diagnostics.array(::toJson))
        .put("performance", toJson(value.performance))
        .put("validation_status", value.validationStatus.name)

    private fun toJson(value: Gate3SourceRef) = JSONObject()
        .put("session_id", value.sessionId)
        .put("gate1_manifest_sha256", value.gate1ManifestSha256)
        .put("gate2_observation_index_sha256", value.gate2ObservationIndexSha256)
        .put("gate2_schema_name", value.gate2SchemaName)
        .put("gate2_schema_version", value.gate2SchemaVersion)
        .put("gate2_algorithm_id", value.gate2AlgorithmId)
        .put("gate2_algorithm_version", value.gate2AlgorithmVersion)
        .put("gate2_video_stream_id", value.gate2VideoStreamId)
        .put("gate2_video_artifact_sha256", value.gate2VideoArtifactSha256)
        .put("camera_mp4_association_status", value.cameraMp4AssociationStatus)
        .put("camera_mp4_association_identifiability", value.cameraMp4AssociationIdentifiability)
        .put("camera_mp4_mapping_applied", value.cameraMp4MappingApplied)

    private fun source(value: JSONObject) = Gate3SourceRef(
        value.getString("session_id"),
        value.getString("gate1_manifest_sha256"),
        value.getString("gate2_observation_index_sha256"),
        value.getString("gate2_schema_name"),
        value.getString("gate2_schema_version"),
        value.getString("gate2_algorithm_id"),
        value.getString("gate2_algorithm_version"),
        value.getString("gate2_video_stream_id"),
        value.getString("gate2_video_artifact_sha256"),
        value.getString("camera_mp4_association_status"),
        value.getString("camera_mp4_association_identifiability"),
        value.getBoolean("camera_mp4_mapping_applied"),
    )

    private fun toJson(value: Gate3AnalysisConfiguration) = JSONObject()
        .put("maximum_analysis_width_px", value.maximumAnalysisWidthPx)
        .put("maximum_analysis_height_px", value.maximumAnalysisHeightPx)
        .put("maximum_feature_count", value.maximumFeatureCount)
        .put("pyramid_levels", value.pyramidLevels)
        .put("patch_radius_px", value.patchRadiusPx)
        .put("search_radius_per_level_px", value.searchRadiusPerLevelPx)
        .put("minimum_track_length", value.minimumTrackLength)
        .put("maximum_occlusion_frames", value.maximumOcclusionFrames)
        .put("maximum_global_hypotheses", value.maximumGlobalHypotheses)
        .put("deterministic_seed", value.deterministicSeed)

    private fun configuration(value: JSONObject) = Gate3AnalysisConfiguration(
        value.getInt("maximum_analysis_width_px"),
        value.getInt("maximum_analysis_height_px"),
        value.getInt("maximum_feature_count"),
        value.getInt("pyramid_levels"),
        value.getInt("patch_radius_px"),
        value.getInt("search_radius_per_level_px"),
        value.getInt("minimum_track_length"),
        value.getInt("maximum_occlusion_frames"),
        value.getInt("maximum_global_hypotheses"),
        value.getLong("deterministic_seed"),
    )

    private fun toJson(value: Gate3DerivedArtifactRef) = JSONObject()
        .put("artifact_id", value.artifactId)
        .put("relative_path", value.relativePath)
        .put("media_type", value.mediaType)
        .put("record_count", value.recordCount)
        .put("byte_length", value.byteLength)
        .put("sha256", value.sha256)
        .put("source_artifact_ids", value.sourceArtifactIds.array())

    private fun artifact(value: JSONObject) = Gate3DerivedArtifactRef(
        value.getString("artifact_id"), value.getString("relative_path"), value.getString("media_type"),
        value.getLong("record_count"), value.getLong("byte_length"), value.getString("sha256"),
        value.array("source_artifact_ids").strings(),
    )

    private fun toJson(value: DecodedFrameObservation) = JSONObject()
        .put("decoded_frame_id", value.decodedFrameId)
        .put("decoder_sequence_index", value.decoderSequenceIndex)
        .put("decoder_presentation_time_us", value.decoderPresentationTimeUs)
        .put("gate2_sample_ids", value.gate2SampleIds.array())
        .put("sample_identity_status", value.sampleIdentityStatus.name)
        .put("source_width_px", value.sourceWidthPx)
        .put("source_height_px", value.sourceHeightPx)
        .put("analysis_width_px", value.analysisWidthPx)
        .put("analysis_height_px", value.analysisHeightPx)
        .put("source_to_analysis_scale_x", value.sourceToAnalysisScaleX)
        .put("source_to_analysis_scale_y", value.sourceToAnalysisScaleY)
        .put("quality_level", value.qualityLevel.name)
        .put("blur_score", value.blurScore)
        .put("quality_flags", value.qualityFlags.array())

    private fun decodedFrame(value: JSONObject) = DecodedFrameObservation(
        value.getString("decoded_frame_id"), value.getLong("decoder_sequence_index"),
        value.getLong("decoder_presentation_time_us"), value.array("gate2_sample_ids").strings(),
        DecodedSampleIdentityStatus.valueOf(value.getString("sample_identity_status")),
        value.getInt("source_width_px"), value.getInt("source_height_px"),
        value.getInt("analysis_width_px"), value.getInt("analysis_height_px"),
        value.getDouble("source_to_analysis_scale_x"), value.getDouble("source_to_analysis_scale_y"),
        ObservationQualityLevel.valueOf(value.getString("quality_level")), value.getDouble("blur_score"),
        value.array("quality_flags").strings(),
    )

    fun featureObservationToJson(value: FeatureObservation) = JSONObject()
        .put("record_type", "FEATURE_OBSERVATION")
        .put("feature_observation_id", value.featureObservationId)
        .put("tracklet_id", value.trackletId)
        .put("decoded_frame_id", value.decodedFrameId)
        .put("gate2_sample_ids", value.gate2SampleIds.array())
        .put("presentation_time_us", value.presentationTimeUs)
        .put("x_px", value.xPx)
        .put("y_px", value.yPx)
        .put("coordinate_frame_id", value.coordinateFrameId)
        .put("localization_interval_radius_px", value.localizationIntervalRadiusPx)
        .put("localization_uncertainty_semantics", value.localizationUncertaintySemantics)
        .put("trackability_score", value.trackabilityScore)
        .putNullable("patch_residual", value.patchResidual)
        .putNullable("reverse_error_px", value.reverseErrorPx)
        .putNullable("scale_evidence_px", value.scaleEvidencePx)
        .putNullable("orientation_evidence_rad", value.orientationEvidenceRad)
        .putNullable("appearance_evidence_hash", value.appearanceEvidenceHash)
        .put("quality_flags", value.qualityFlags.array())

    fun featureObservationFromJson(value: JSONObject) = FeatureObservation(
        value.getString("feature_observation_id"), value.getString("tracklet_id"),
        value.getString("decoded_frame_id"), value.array("gate2_sample_ids").strings(),
        value.getLong("presentation_time_us"), value.getDouble("x_px"), value.getDouble("y_px"),
        value.getString("coordinate_frame_id"), value.getDouble("localization_interval_radius_px"),
        value.getString("localization_uncertainty_semantics"), value.getDouble("trackability_score"),
        value.nullableDouble("patch_residual"), value.nullableDouble("reverse_error_px"),
        value.nullableDouble("scale_evidence_px"), value.nullableDouble("orientation_evidence_rad"),
        value.nullableString("appearance_evidence_hash"), value.array("quality_flags").strings(),
    )

    private fun toJson(value: Tracklet) = JSONObject()
        .put("tracklet_id", value.trackletId)
        .put("ordered_feature_observation_ids", value.orderedFeatureObservationIds.array())
        .put("first_presentation_time_us", value.firstPresentationTimeUs)
        .put("last_presentation_time_us", value.lastPresentationTimeUs)
        .put("observed_frame_count", value.observedFrameCount)
        .putNullable("median_velocity_x_px_per_second", value.medianVelocityXPxPerSecond)
        .putNullable("median_velocity_y_px_per_second", value.medianVelocityYPxPerSecond)
        .put("tracklet_quality_score", value.trackletQualityScore)
        .put("tracklet_quality_semantics", value.trackletQualitySemantics)
        .put("visibility_state", value.visibilityState.name)
        .put("termination_reason", value.terminationReason.name)
        .put("source_role_scores", value.sourceRoleScores.enumScores())
        .put("weight_semantics", value.weightSemantics.name)

    private fun tracklet(value: JSONObject) = Tracklet(
        value.getString("tracklet_id"), value.array("ordered_feature_observation_ids").strings(),
        value.getLong("first_presentation_time_us"), value.getLong("last_presentation_time_us"),
        value.getInt("observed_frame_count"), value.nullableDouble("median_velocity_x_px_per_second"),
        value.nullableDouble("median_velocity_y_px_per_second"), value.getDouble("tracklet_quality_score"),
        value.getString("tracklet_quality_semantics"), VisibilityState.valueOf(value.getString("visibility_state")),
        TrackletTerminationReason.valueOf(value.getString("termination_reason")),
        value.getJSONObject("source_role_scores").motionSourceScores(),
        Gate3WeightSemantics.valueOf(value.getString("weight_semantics")),
    )

    private fun toJson(value: GlobalMotionEvidence) = JSONObject()
        .put("from_decoded_frame_id", value.fromDecodedFrameId)
        .put("to_decoded_frame_id", value.toDecodedFrameId)
        .put("model_type", value.modelType)
        .putNullable("translation_x_px", value.translationXPx)
        .putNullable("translation_y_px", value.translationYPx)
        .putNullable("median_residual_px", value.medianResidualPx)
        .putNullable("median_absolute_deviation_px", value.medianAbsoluteDeviationPx)
        .putNullable("inlier_fraction", value.inlierFraction)
        .putNullable("spatial_coverage_fraction", value.spatialCoverageFraction)
        .put("supporting_tracklet_ids", value.supportingTrackletIds.array())
        .put("quality", value.quality.name)
        .put("applied_to_residual_motion", value.appliedToResidualMotion)
        .put("limitations", value.limitations.array())

    private fun globalMotion(value: JSONObject) = GlobalMotionEvidence(
        value.getString("from_decoded_frame_id"), value.getString("to_decoded_frame_id"),
        value.getString("model_type"), value.nullableDouble("translation_x_px"),
        value.nullableDouble("translation_y_px"), value.nullableDouble("median_residual_px"),
        value.nullableDouble("median_absolute_deviation_px"), value.nullableDouble("inlier_fraction"),
        value.nullableDouble("spatial_coverage_fraction"), value.array("supporting_tracklet_ids").strings(),
        GlobalMotionQuality.valueOf(value.getString("quality")), value.getBoolean("applied_to_residual_motion"),
        value.array("limitations").strings(),
    )

    private fun toJson(value: MotionGroupObservation) = JSONObject()
        .put("motion_group_id", value.motionGroupId)
        .put("decoded_frame_id", value.decodedFrameId)
        .put("presentation_time_us", value.presentationTimeUs)
        .put("supporting_tracklet_ids", value.supportingTrackletIds.array())
        .put("center_x_px", value.centerXPx)
        .put("center_y_px", value.centerYPx)
        .put("extent_radius_px", value.extentRadiusPx)
        .put("residual_motion_x_px", value.residualMotionXPx)
        .put("residual_motion_y_px", value.residualMotionYPx)
        .put("coherence_score", value.coherenceScore)
        .put("coherence_semantics", value.coherenceSemantics)
        .put("source_role_scores", value.sourceRoleScores.enumScores())
        .put("weight_semantics", value.weightSemantics.name)
        .put("visual_overlap_group_ids", value.visualOverlapGroupIds.array())

    private fun motionGroup(value: JSONObject) = MotionGroupObservation(
        value.getString("motion_group_id"), value.getString("decoded_frame_id"),
        value.getLong("presentation_time_us"), value.array("supporting_tracklet_ids").strings(),
        value.getDouble("center_x_px"), value.getDouble("center_y_px"), value.getDouble("extent_radius_px"),
        value.getDouble("residual_motion_x_px"), value.getDouble("residual_motion_y_px"),
        value.getDouble("coherence_score"), value.getString("coherence_semantics"),
        value.getJSONObject("source_role_scores").motionSourceScores(),
        Gate3WeightSemantics.valueOf(value.getString("weight_semantics")),
        value.array("visual_overlap_group_ids").strings(),
    )

    private fun toJson(value: BodyStateObservation) = JSONObject()
        .put("decoded_frame_id", value.decodedFrameId)
        .put("presentation_time_us", value.presentationTimeUs)
        .put("visibility_state", value.visibilityState.name)
        .put("location_observed", value.locationObserved)
        .putNullable("center_x_px", value.centerXPx)
        .putNullable("center_y_px", value.centerYPx)
        .putNullable("inferred_extent_radius_px", value.inferredExtentRadiusPx)
        .putNullable("location_interval_radius_px", value.locationIntervalRadiusPx)
        .put("supporting_motion_group_ids", value.supportingMotionGroupIds.array())
        .put("state_semantics", value.stateSemantics)

    private fun bodyState(value: JSONObject) = BodyStateObservation(
        value.getString("decoded_frame_id"), value.getLong("presentation_time_us"),
        VisibilityState.valueOf(value.getString("visibility_state")), value.getBoolean("location_observed"),
        value.nullableDouble("center_x_px"), value.nullableDouble("center_y_px"),
        value.nullableDouble("inferred_extent_radius_px"), value.nullableDouble("location_interval_radius_px"),
        value.array("supporting_motion_group_ids").strings(), value.getString("state_semantics"),
    )

    private fun toJson(value: AnonymousBodyHypothesis) = JSONObject()
        .put("body_hypothesis_id", value.bodyHypothesisId)
        .put("supporting_tracklet_ids", value.supportingTrackletIds.array())
        .put("supporting_motion_group_ids", value.supportingMotionGroupIds.array())
        .put("first_presentation_time_us", value.firstPresentationTimeUs)
        .put("last_presentation_time_us", value.lastPresentationTimeUs)
        .put("body_states", value.bodyStates.array(::toJson))
        .put("birth_reason", value.birthReason.name)
        .put("termination_reason", value.terminationReason.name)
        .put("membership_score", value.membershipScore)
        .put("membership_score_semantics", value.membershipScoreSemantics)
        .put("role_scores", value.roleScores.enumScores())
        .put("weight_semantics", value.weightSemantics.name)
        .put("identity_identifiability", value.identityIdentifiability.name)
        .put("competing_body_hypothesis_ids", value.competingBodyHypothesisIds.array())

    private fun body(value: JSONObject) = AnonymousBodyHypothesis(
        value.getString("body_hypothesis_id"), value.array("supporting_tracklet_ids").strings(),
        value.array("supporting_motion_group_ids").strings(), value.getLong("first_presentation_time_us"),
        value.getLong("last_presentation_time_us"), value.array("body_states").objects(::bodyState),
        BodyBirthReason.valueOf(value.getString("birth_reason")),
        BodyTerminationReason.valueOf(value.getString("termination_reason")), value.getDouble("membership_score"),
        value.getString("membership_score_semantics"), value.getJSONObject("role_scores").motionSourceScores(),
        Gate3WeightSemantics.valueOf(value.getString("weight_semantics")),
        Gate3Identifiability.valueOf(value.getString("identity_identifiability")),
        value.array("competing_body_hypothesis_ids").strings(),
    )

    private fun toJson(value: IdentityLinkCandidate) = JSONObject()
        .put("identity_link_id", value.identityLinkId)
        .put("predecessor_body_hypothesis_id", value.predecessorBodyHypothesisId)
        .put("successor_body_hypothesis_id", value.successorBodyHypothesisId)
        .put("temporal_gap_us", value.temporalGapUs)
        .putNullable("predicted_position_residual_px", value.predictedPositionResidualPx)
        .putNullable("velocity_continuity_residual_px_per_second", value.velocityContinuityResidualPxPerSecond)
        .putNullable("appearance_dissimilarity_score", value.appearanceDissimilarityScore)
        .putNullable("scale_change_ratio", value.scaleChangeRatio)
        .put("relative_score", value.relativeScore)
        .put("evidence", value.evidence.array())

    private fun identityLink(value: JSONObject) = IdentityLinkCandidate(
        value.getString("identity_link_id"), value.getString("predecessor_body_hypothesis_id"),
        value.getString("successor_body_hypothesis_id"), value.getLong("temporal_gap_us"),
        value.nullableDouble("predicted_position_residual_px"),
        value.nullableDouble("velocity_continuity_residual_px_per_second"),
        value.nullableDouble("appearance_dissimilarity_score"), value.nullableDouble("scale_change_ratio"),
        value.getDouble("relative_score"), value.array("evidence").strings(),
    )

    private fun toJson(value: GlobalIdentityHypothesis) = JSONObject()
        .put("global_identity_hypothesis_id", value.globalIdentityHypothesisId)
        .put("selected_identity_link_ids", value.selectedIdentityLinkIds.array())
        .put("unassigned_body_hypothesis_ids", value.unassignedBodyHypothesisIds.array())
        .put("relative_score", value.relativeScore)
        .put("weight_semantics", value.weightSemantics.name)
        .put("identifiability", value.identifiability.name)
        .put("body_identity_mapping", JSONObject(value.bodyIdentityMapping))
        .put("supporting_observation_ids", value.supportingObservationIds.array())
        .put("pruning_provenance", value.pruningProvenance.array())
        .put("dependency_group_ids", value.dependencyGroupIds.array())

    private fun globalIdentity(value: JSONObject) = GlobalIdentityHypothesis(
        value.getString("global_identity_hypothesis_id"), value.array("selected_identity_link_ids").strings(),
        value.array("unassigned_body_hypothesis_ids").strings(), value.getDouble("relative_score"),
        Gate3WeightSemantics.valueOf(value.getString("weight_semantics")),
        Gate3Identifiability.valueOf(value.getString("identifiability")),
        if (value.has("body_identity_mapping")) value.getJSONObject("body_identity_mapping").let { objectValue -> objectValue.keys().asSequence().associateWith { objectValue.getString(it) } } else emptyMap(),
        if (value.has("supporting_observation_ids")) value.array("supporting_observation_ids").strings() else emptyList(),
        if (value.has("pruning_provenance")) value.array("pruning_provenance").strings() else emptyList(),
        if (value.has("dependency_group_ids")) value.array("dependency_group_ids").strings() else emptyList(),
    )

    private fun toJson(value: PruningDiagnostic) = JSONObject()
        .put("hypothesis_id", value.hypothesisId)
        .put("reason", value.reason)
        .put("relative_score", value.relativeScore)
        .put("deterministic_rank", value.deterministicRank)

    private fun pruning(value: JSONObject) = PruningDiagnostic(
        value.getString("hypothesis_id"), value.getString("reason"), value.getDouble("relative_score"),
        value.getInt("deterministic_rank"),
    )

    private fun toJson(value: Gate3Diagnostic) = JSONObject()
        .put("code", value.code)
        .put("severity", value.severity)
        .put("message", value.message)
        .putNullable("decoded_frame_id", value.decodedFrameId)
        .put("related_ids", value.relatedIds.array())

    private fun diagnostic(value: JSONObject) = Gate3Diagnostic(
        value.getString("code"), value.getString("severity"), value.getString("message"),
        value.nullableString("decoded_frame_id"), value.array("related_ids").strings(),
    )

    private fun toJson(value: Gate3Performance) = JSONObject()
        .put("decoded_frame_count", value.decodedFrameCount)
        .put("analyzed_frame_count", value.analyzedFrameCount)
        .put("total_runtime_millis", value.totalRuntimeMillis)
        .putNullable("maximum_observed_java_heap_bytes", value.maximumObservedJavaHeapBytes)
        .put("maximum_estimated_scratch_bytes", value.maximumEstimatedScratchBytes)
        .put("frames_downsampled", value.framesDownsampled)

    private fun performance(value: JSONObject) = Gate3Performance(
        value.getInt("decoded_frame_count"), value.getInt("analyzed_frame_count"),
        value.getLong("total_runtime_millis"), value.nullableLong("maximum_observed_java_heap_bytes"),
        value.getLong("maximum_estimated_scratch_bytes"), value.getInt("frames_downsampled"),
    )

    private fun Map<MotionSourceRole, Double>.enumScores(): JSONObject = JSONObject().also { root ->
        toSortedMap(compareBy { it.name }).forEach { (key, score) -> root.put(key.name, score) }
    }

    private fun JSONObject.motionSourceScores(): Map<MotionSourceRole, Double> = keys().asSequence()
        .associate { MotionSourceRole.valueOf(it) to getDouble(it) }

    private fun <T> List<T>.array(mapper: (T) -> JSONObject): JSONArray = JSONArray().also { array ->
        forEach { array.put(mapper(it)) }
    }

    private fun List<String>.array(): JSONArray = JSONArray().also { array -> forEach(array::put) }

    private fun JSONObject.array(name: String): JSONArray = optJSONArray(name) ?: JSONArray()

    private fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)

    private fun <T> JSONArray.objects(mapper: (JSONObject) -> T): List<T> =
        (0 until length()).map { mapper(getJSONObject(it)) }

    private fun JSONObject.putNullable(name: String, value: Any?): JSONObject =
        put(name, value ?: JSONObject.NULL)

    private fun JSONObject.nullableString(name: String): String? =
        if (isNull(name)) null else getString(name)

    private fun JSONObject.nullableDouble(name: String): Double? =
        if (isNull(name)) null else getDouble(name)

    private fun JSONObject.nullableLong(name: String): Long? =
        if (isNull(name)) null else getLong(name)
}
