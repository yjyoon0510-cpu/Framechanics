# Conceptual data contracts

## Contract goals

These language-neutral contracts define scientific meaning between capture, observation extraction, inference, validation, storage, and presentation. They are not Kotlin/Python production classes and do not select an encoding. Science objects never reference UI widgets or semantic object classes.

All collections support zero or more entries unless a required invariant says otherwise. Missing is distinct from zero. Multiple hypotheses and non-Gaussian uncertainty are first-class.

## Common conventions

### Identifiers and versions

- IDs are opaque, stable within their declared namespace, and never encode array order or semantics: `session_...`, `artifact_...`, `body_...`, `event_...`.
- Every serialized top-level object has `schema_name` and semantic `schema_version`.
- Methods/configurations have immutable version/content IDs. Randomized procedures record seed/stream when reproducibility permits.
- References are by ID plus expected type; broken references are integrity failures.

### Units and frames

SI is preferred internally: second, metre, kilogram, radian, newton, pascal, hertz, `m/s`, `m/s^2`, `rad/s`, `N*s`, and `kg*m^2`. Radians and dimensionless ratios are named. Image coordinates remain pixels, native audio remains sample code/normalized full scale, and uncalibrated geometry remains explicitly scale-free. Boundary conversions record source value/unit, conversion, calibration ID, and uncertainty.

Every vector/tensor/pose references a `coordinate_frame_id`. Every timestamp references a `clock_domain_id`; converted time retains source and clock-map ID. Quaternion/rotation direction and matrix convention are explicit. See [OBSERVATION_MODEL.md](OBSERVATION_MODEL.md).

### Missing values

A potentially absent field is one of:

```text
Present(value)
Absent(reason, evidence?, impact?)
```

Standard reasons include `NOT_RECORDED`, `API_UNAVAILABLE`, `PERMISSION_DENIED`, `CORRUPT`, `DROPPED`, `UNDECODABLE`, `BELOW_RESOLUTION`, `NOT_APPLICABLE`, and `UNKNOWN`. Serialization `null` alone is insufficient for scientifically material fields.

### Time primitives

```text
TimePoint {
  native_value: integer|rational
  native_unit_or_time_base
  clock_domain_id
  semantics
  session_time_s?: Quantity
  clock_mapping_id?: ID
  uncertainty
}

TimeInterval {
  start: TimePoint
  end: TimePoint
  endpoint_semantics
  uncertainty
}
```

Intervals may be interval-censored or represented by samples/distributions. `start <= end` is checked in a common mapped clock only when that mapping exists.

### Quantity and frame transform

```text
Quantity {
  value: scalar|vector|matrix|samples|symbolic_set
  unit
  coordinate_frame_id?: ID
  parameterization
  uncertainty_id
}

FrameTransform {
  transform_id
  from_frame_id
  to_frame_id
  validity_interval
  transform_value
  uncertainty_id
  method_and_provenance
}
```

A transform cannot silently include scale, crop, image rotation, distortion removal, or a planar assumption; these operations are typed in method/assumptions.

### Hypothesis weights

Every hypothesis set declares `weight_semantics`: `CALIBRATED_PROBABILITY`, `NORMALIZED_APPROXIMATION`, `RELATIVE_SCORE`, `LIKELIHOOD`, or `UNWEIGHTED_SET`. Only calibrated probabilities may be described as probabilities. Exclusivity/exhaustiveness and residual `other` mass are recorded.

## UncertaintyRepresentation

```text
UncertaintyRepresentation {
  uncertainty_id
  kind: STANDARD_DEVIATION | COVARIANCE | INTERVAL | BOUNDS |
        SAMPLES | WEIGHTED_SAMPLES | MIXTURE | CATEGORICAL |
        PROFILE_LIKELIHOOD | FEASIBLE_SET | UNKNOWN
  parameterization
  units
  coordinate_frame_id?
  payload
  level?: number
  level_semantics?: CONFIDENCE | CREDIBLE | COVERAGE_TARGET
  joint_parameter_ids[]
  shared_calibration_ids[]
  assumptions[]
  estimation_method
  diagnostics
}
```

Covariance dimensions and parameter ordering are explicit. Mixture components reference their own uncertainty and model/identity hypotheses. `UNKNOWN` includes why uncertainty could not be quantified; it does not mean zero.

The implemented version-1 continuous block additionally requires stable component IDs and means, one unit and numerical diagnostic scale per component, session/body/event/frame/clock scope, a full ordered covariance matrix, dependency-group IDs, and source-lineage node IDs. Covariance entry `(i,j)` has the product unit of components `i` and `j`. Separate blocks cannot be declared independent when component IDs, dependency groups, or provenance overlap. Discrete alternatives use a distinct mixture contract with either `CALIBRATED_PROBABILITY` or `RELATIVE_SCORE_NOT_PROBABILITY`; they never become between-mode covariance implicitly.

## RecordingSession

```text
RecordingSession {
  session_id
  schema_version
  lifecycle_state
  created_wall_time_provenance
  session_time_origin_definition
  clock_domains[]
  clock_mappings[]
  artifact_refs[]
  video_observation_ids[]
  audio_observation_ids[]
  sensor_stream_ids[]
  metadata_records[]
  calibration_refs[]
  absent_modalities[]
  capture_configuration
  device_and_software_provenance
  integrity_status
  predecessor_or_import_source?
}
```

Invariant: every artifact has digest/size/type/source, raw artifacts are immutable after finalization, and derived analysis revisions reference rather than replace the session.

## ArtifactRef and provenance

```text
ArtifactRef {
  artifact_id
  role: RAW | DECODED | DERIVED | CALIBRATION | GROUND_TRUTH | VALIDATION_EVIDENCE
  relative_locator
  media_type
  byte_size
  content_digest_algorithm
  content_digest
  creation_method
  source_artifact_ids[]
  immutable
}
```

No contract requires an external URL. Local relative locators are the default. Ground truth and calibration are typed separately to prevent circular validation.

## Gate 1 concrete recording profile

Gate 1 serializes `RecordingSession` as `org.framechanics.recording_session` version `1.0.0` in `manifest.json`. Readers reject an unknown major version, accept compatible minor/patch versions, ignore unknown fields, and never default an absent required field. This profile is deliberately limited to capture evidence; later decoded/derived contracts may use another lossless array encoding while preserving these meanings.

The implemented lifecycle is:

```text
CREATING -> RECORDING -> FINALIZING -> FINALIZED
CREATING  -> FAILED | INTERRUPTED
RECORDING -> FAILED | INTERRUPTED
FINALIZING -> FINALIZATION_FAILED | INTERRUPTED
```

All terminal failure states are distinct from `FINALIZED` and cannot transition into it. On next launch, any readable nonterminal manifest is recovered as `INTERRUPTED`; every still-open artifact is hashed if present and labeled `INCOMPLETE` rather than promoted.

Each artifact entry contains `artifact_id`, `role`, `type`, a session-relative path, media type, concrete format, byte length, `sha256`, artifact state, immutability/read-only evidence, creator, and any error. `FINALIZED` requires a nonempty file and a digest over its content bytes. Deterministic verification returns one of `VERIFIED`, `INCOMPLETE`, `MISSING`, `SIZE_MISMATCH`, `HASH_MISMATCH`, or `INVALID_RELATIVE_PATH`.

The Gate 1 artifact paths are:

```text
raw/video_primary.mp4
metadata/camera_capture_results.jsonl
raw/audio_scientific_s16le.pcm                 # only when microphone capture is attempted
metadata/audio_timestamps.jsonl                # same condition
metadata/audio_configuration.jsonl             # same condition
raw/imu_accelerometer.jsonl                    # only when hardware reports the sensor
raw/imu_gyroscope.jsonl                        # only when hardware reports the sensor
```

`manifest.json` separately stores device/app provenance, storage selection, requested and reported stream configuration, capability probes, clock-domain records, clock relations, timestamp diagnostics, explicit missing fields, fallbacks, warnings, interruptions, and errors. A `null` remains permitted only where a value is non-material or a corresponding capability/missing-field record supplies the reason. Sensor absence and microphone permission denial are explicit records with no fabricated artifact reference.

For repeated records about one sensor stream, the later lifecycle observation supersedes the earlier placeholder for manifest summary fields. This is required so final counts/diagnostics and later `PARTIAL` state cannot be hidden by an initial `CAPTURED` availability record. Raw JSONL remains authoritative evidence and is never rewritten by this summary merge. The behavior is covered by deterministic tests and corrected physical-device sessions in the Gate 1 evidence report.

Clock relations contain documented comparability separately from measured mapping values. Gate 1 leaves `known_offset_nanos`, `measured_offset_nanos`, and `measured_drift_ppm` absent and `mapping_applied=false`; it records `CLOCK_RELATION_UNKNOWN` whenever Android does not document comparability. No session-time conversion is serialized.

## RawVideoObservation

```text
RawVideoObservation {
  video_observation_id
  session_id
  raw_artifact_id
  stream_id
  container_and_codec_description
  encoded_sample_index[] {
    sample_id, byte_or_container_locator,
    presentation_time, decode_time?, duration?, keyframe?, integrity_flags
  }
  declared_dimensions_px?
  native_color_and_orientation_metadata?
  nominal_configuration?       # never authoritative achieved timing
  per_sample_camera_metadata_refs[]
  missing_or_corruption_records[]
  provenance
}
```

Decoded rasters are separate derived observations containing decoder/color transform/version and image-frame IDs. Exposure and row-readout intervals are retained per sample when available.

## RawAudioObservation

```text
RawAudioObservation {
  audio_observation_id
  session_id
  raw_artifact_id
  stream_id
  container_codec_or_pcm_format
  sample_rate_configuration_hz
  channel_count_and_layout
  sample_encoding_and_amplitude_unit
  packet_or_buffer_index[] {
    packet_id, sample_index_range, artifact_locator,
    timestamp, duration?, integrity_flags
  }
  processing_metadata?         # AGC/NS/beamforming/codec when known
  clipping_drop_discontinuity_records[]
  calibration_ref?
  provenance
}
```

If the artifact is compressed, decoded waveform samples are derived and reference decoder/version. `dBFS`/sample code cannot be converted to pascal without a calibration.

## SensorStream

```text
SensorStream {
  sensor_stream_id
  session_id
  sensor_type
  source_sensor_and_api
  coordinate_frame_id
  value_units_and_semantics
  clock_domain_id
  requested_and_observed_sampling_metadata
  samples[] {sample_id, native_timestamp, values, accuracy_flags, saturation_flags}
  calibration_ref?
  batching_drop_reorder_records[]
  absence?: Absent
  provenance
}
```

Gyroscope, accelerometer, and orientation streams use separate records. Orientation from sensor fusion names the provider and is not raw gyro orientation.

## ImageFeature and Tracklet

```text
ImageFeature {
  feature_id
  decoded_frame_observation_id
  image_coordinate_frame_id
  position_px
  scale_orientation_descriptor?
  support_region?
  detector_score?
  localization_uncertainty_id
  quality_flags[]
  provenance
}

Tracklet {
  tracklet_id
  ordered_feature_ids[]
  time_support
  motion_observation_summary?
  appearance_or_rigidity_evidence_refs[]
  occlusion_and_termination_hypotheses[]
  source_type_hypotheses[]     # body/background/person/shadow/artifact/etc.
  association_scores
  uncertainty_id
  provenance
}
```

A tracklet is coherent observation evidence, not a `BodyHypothesis` and not necessarily physical.

## BodyHypothesis

```text
BodyHypothesis {
  body_hypothesis_id
  anonymous_body_id
  parent_global_hypothesis_id
  existence_and_validity_interval
  existence_weight
  assigned_tracklet_or_component_hypotheses[]
  alternative_identity_links[]
  visibility_occlusion_state_over_time
  trajectory_state_ref?
  orientation_state_ref?
  geometry_hypotheses[]
  persistent_parameter_estimate_ids[]
  acoustic_fingerprint_ids[]
  nuisance_or_physical_role_hypotheses[]
  uncertainty_id
  provenance
}
```

No semantic class field is required. An optional auxiliary semantic-prior record, if ever present, cannot determine identity or physical properties without explicit inference.

## CameraModelState

```text
CameraModelState {
  camera_state_id
  camera_stream_id
  validity_interval
  intrinsics_and_distortion_hypotheses[]
  camera_pose_trajectory_hypotheses[]
  camera_to_device_transform_ref?
  zoom_focus_stabilization_state?
  exposure_and_rolling_shutter_model?
  projection_model
  scale_gauge_and_constraints
  background_membership_hypotheses[]
  uncertainty_id
  identifiability_result_ids[]
  provenance
}
```

Stationary-camera and perfect-pinhole cases, if considered, are named restricted hypotheses rather than defaults.

The implemented `org.framechanics.camera_state_hypothesis_product` version `1.0.0` retains session and camera module/configuration, Gate 1/Gate 2 source nodes, exact motion/localization/calibration/clock nodes, supplied PTS, candidate camera-model IDs as an unweighted set, model-quality residuals, depth/scale gauges, rolling-shutter/exposure state, intrinsics/distortion state, identifiability, dependencies, algorithm/version, and diagnostics. Version 1 may explicitly emit `continuous_state_status=NOT_INFERRED_BY_VERSION_1_MOTION_DIAGNOSTIC`; it never fabricates a pose to fill the field.

Typed evidence kind `CAMERA_MOTION_FIELD` carries camera module/configuration, pixel frame and clock, exact PTS list, ordered displacement/localization observations, optional relative inverse depth, background-membership condition, per-observation dependencies/lineage, artifact-level dependencies, uncertainty semantics, method, and provenance. Every component dependency must be present at artifact level. Camera calibration must match both module and configuration; lens/module switches require distinct regimes.

For `inverse_payload_version >= 2`, each motion row additionally carries `track_fragment_id`, start/end sensor-pixel coordinates and sensor rows, start/end PTS references contained in the artifact's exact PTS ancestry, optional metric-status for inverse depth, and optional blur extent. `joint_localization_covariance` orders components exactly as `observation_id:du_px`, `observation_id:dv_px`, uses `pixel_squared`, declares dependency groups present at artifact level, and is symmetric. Readout and exposure knowledge are explicit `CALIBRATED`, `PARTIALLY_KNOWN`, or `UNKNOWN` states.

The accepted inverse product `org.framechanics.camera_inverse_hypothesis_product` `2.0.0` contains model IDs and parameterizations, hypothesis-conditional parameter values/covariance, target identifiability and null directions, gauges, unresolved quantities, robust/exact residual diagnostics, bounded optimization diagnostics, relative nonprobabilistic model scores, depth/parallax/readout/exposure/calibration states, assumptions, original camera-conditioned observation hypotheses, the full joint localization covariance, timing reference, dependencies, provenance, and exact lineage. It cannot contain a flattened averaged pose or a supposedly exact camera-corrected trajectory.

## GeometryCalibrationState

```text
GeometryCalibrationState {
  geometry_state_id
  validity_interval
  coordinate_frames[]
  frame_transforms[]
  scene_landmark_and_surface_hypotheses[]
  metric_scale_constraints[]
  planar_or_depth_hypotheses[]
  body_dimension_observations_or_estimates[]
  gravity_direction_estimate?
  calibration_sources[]
  uncertainty_id
  identifiability_result_ids[]
  provenance
}
```

Every planar restriction and metric-scale anchor references evidence. Lack of scale is represented as a gauge/non-identifiability result.

## EventHypothesis

```text
EventHypothesis {
  event_hypothesis_id
  parent_event_set_hypothesis_id
  time_distribution_or_interval
  participant_set_hypotheses[]
  contact_hypothesis_ids[]
  non_contact_cause_hypotheses[]
  predecessor_successor_partial_order[]
  pre_and_post_state_window_refs[]
  visual_audio_sensor_evidence_refs[]
  candidate_physics_model_ids[]
  weight_and_semantics
  uncertainty_id
  identifiability_result_ids[]
  provenance
}
```

An exact frame is not required. Participant sets can contain any number of bodies/environment entities and `unresolved` alternatives.

### Gate 4 concrete event-graph profile

Gate 4 serializes a derived `org.framechanics.event_contact_graph` product, version `2.0.0`. It references the immutable Gate 1/Gate 2 digests and Gate 3 schema/algorithm/validation status, and records event intervals, supporting state references, all retained Gate 3 identity topologies, topology-local persistent-body mappings, relative weights, pruning provenance, shared-dependency groups, topology-specific participant alternatives, candidate causes, contact hyperedges, ordering, and identifiability. Candidate contacts carry `isPhysicalContactEstablished=false`; mechanics fields are absent by design. The product is a derived revision outside every source root and cannot turn projected overlap or crossing into an established contact.

### Gates 5–8 late-result envelope profile

The common `org.framechanics.late_gate_envelope` profile is version `2.0.0`. It carries an executor-computed Gate 5, 6, 7, or 8 result plus the complete `org.framechanics.scientific_lineage_graph` version `1.0.0`, its digest, exact result-node ID, and result derivation digest. The graph contains stable typed nodes/edges from the admitted Gate 4 product through exact observations, identity topology, event, calibration, dependency, assumptions, and result. Envelope admission recomputes the graph digest, validates its acyclic references, verifies Gate 4/session binding, locates the exact result node, and compares both payload and derivation digests. Supplying a Gate 4 digest beside an unrelated precomputed result is insufficient.

Typed evidence uses `org.framechanics.typed_scientific_evidence` version `1.0.0`. Metric scale, camera calibration, clock relation, absolute-mass anchor, contact/isolation, metric kinematics, and PCM artifacts carry session/experiment/camera/body/event scope, units/frame/clock, method/provenance, uncertainty, dependency groups, evidence class, and an exact admitted artifact digest. `SYNTHETIC_TEST` artifacts support analytic fixtures only and fail physical admission. Accepted adapters consume only the lineage executor's non-publicly-constructible bound result; bare analytic Gate 5–8 result values cannot be persisted as accepted scientific products.

For metric kinematics, every pre/post component dependency ID must also appear in the artifact-level lineage dependency list. An optional `joint_covariance` contains the exact ordered component IDs, `metre_per_second_squared` unit, and full matrix. Repeated component dependencies without that matrix do not authorize diagonalization; Gate 5 retains the ratio if otherwise supported but refuses its quantitative uncertainty. The Gate 5 result payload version 3 binds this covariance to the exact forward-model ID/version, linearity audit, propagation method, common-scale gauge derivation, and target identifiability statuses.

The Gate 8 payload retains the numerator/denominator IDs, ratio value, uncertainty, and dependency group separately from any anchored mass. Missing or shared anchor/ratio dependency declarations cannot produce a precision-bearing linked mass.

An acoustic source-association node, when implemented later, must reference the PCM observation, spectral component, all candidate visual events, clock relation, propagation-delay model, body/support/room/source alternatives, identity topology, uncertainty, and identifiability. A Gate 6 component without that node remains an observation and cannot be admitted as a body mode or material channel.

`LateGateRefusalCoordinator` is the conservative orchestration path when an admitted Gate 4 product is the only later-gate input. It writes separate Gate 5, 6, 7, and 8 envelopes outside all supplied source roots: missing metric velocity, audio observation, shared evidence, and calibrated mass evidence yield explicit refusals. It is deliberately not wired to the capture `Submit` control and does not convert a Gate 4 image-space candidate into a later-stage observation.

### Gate 8 continuous material-constraint profile

A `ContinuousMaterialConstraint` is an optional scalar record with `body_id?`, `parameter_id`, `value?`, `unit?`, typed status, `dependency_group_id?`, and diagnostics. It describes a continuous physical parameter (for example a modulus or density constraint), never a required material-class label. A present value under `IDENTIFIABLE` or `MODEL_DEPENDENT` requires a finite value and nonblank unit; otherwise the record is retained with `INVALID` status and a diagnostic. The record is preserved separately from mass channels and does not become a fusion weight or absolute-mass anchor.

## ContactHypothesis

```text
ContactHypothesis {
  contact_hypothesis_id
  event_hypothesis_id
  participant_roles[]          # body/environment/unresolved, with sign convention
  contact_time_distribution
  contact_geometry_hypotheses[] {
    points_or_regions, normal, tangent_basis, coordinate_frame_id, uncertainty_id
  }
  normal_impulse_estimate?
  tangential_impulse_estimate?
  angular_impulse_or_couple_estimate?
  external_impulse_estimates[]
  friction_regime_and_parameter_estimates?
  restitution_estimate?
  deformation_energy_or_discrepancy_estimate?
  simultaneous_contact_group_id?
  candidate_contact_law
  assumptions_and_validity_checks[]
  uncertainty_id
  identifiability_result_ids[]
  provenance
}
```

Missing impulse/rotation fields mean absent with reason, not zero. Equal-and-opposite internal impulse is encoded by a common signed contact quantity when that model applies, avoiding inconsistent duplicates.

## AcousticMode

```text
AcousticMode {
  acoustic_mode_id
  frequency_hz_estimate
  damping_rate_per_s_estimate?
  quality_factor_estimate?
  event_channel_amplitude_phase_estimates[]
  fit_time_frequency_support
  candidate_source_associations[]
  mode_family_or_shape_hypothesis?
  excitation_path_room_mic_hypotheses[]
  residual_and_model_order_diagnostics
  uncertainty_id
  identifiability_result_ids[]
  provenance
}
```

Amplitude/phase remain event/channel/path-specific. A frequency component can be observed while its physical source remains unresolved.

## BodyAcousticFingerprint

```text
BodyAcousticFingerprint {
  fingerprint_id
  anonymous_body_id
  identity_hypothesis_id
  contributing_event_and_mode_ids[]
  persistent_mode_distributions[]
  event_specific_excitation_effects[]
  contact_location_direction_effects?
  competing_support_room_source_hypotheses[]
  repeatability_and_predictive_diagnostics
  uncertainty_id
  identifiability_result_ids[]
  validation_status_id
  provenance
}
```

It is a revisable hierarchical physical hypothesis, not a semantic sound label or fixed single-event vector.

## PhysicalParameterEstimate

```text
PhysicalParameterEstimate {
  parameter_estimate_id
  target_entity_or_event_id
  parameter_name_and_definition
  estimate_kind: ABSOLUTE | RATIO | COMBINATION | BOUND | DISTRIBUTION | UNAVAILABLE
  quantity_or_hypothesis_distribution?
  model_id
  source_channel_evidence[]
  assumptions[]
  prior_refs[]
  calibration_refs[]
  uncertainty_id
  identifiability_result_id
  validation_status_id
  compatibility_diagnostics?
  competing_estimate_ids[]
  provenance
}
```

Mass estimates additionally identify the absolute anchor or scale symmetry and keep dynamic, rotational, geometry-density, acoustic, and calibrated channels separately traceable.

## IdentifiabilityResult

The theory-first version-1 numerical profile may attach a `LinearizedIdentifiabilityAnalysis` to this conceptual result:

```text
LinearizedIdentifiabilityAnalysis {
  method_id_and_version
  source_forward_model_and_observation_ids[]
  parameter_ids_and_local_scales[]
  observation_ids_and_standard_deviations[]
  whitening_or_dependency_assumptions[]
  singular_values[]
  numerical_rank_and_tolerance
  constrained_condition_number?
  null_directions[]
  declared_gauge_residuals[]
  undeclared_nullity
  targets[] {
    target_id
    normalized_null_projection
    normalized_standard_deviation?
    practical_requirement?
    identifiability_status
    diagnostics[]
  }
  limitations[]
  derivation_provenance
}
```

Parameter/target scales and observation uncertainties are mandatory and positive. A model-specific executor must derive the sensitivity from lineage-admitted observations/model state; a caller-supplied matrix alone cannot become an accepted physical result.

`ProfileIdentifiabilityResult` contains the method/version, conditional discrete-topology ID, explicit target grid and objective-increase requirement, finite/refused evaluations, accepted interval components, grid/domain-boundary diagnostics, regime IDs, and the conservative profile status. It never treats the supplied grid or parameter bounds as global identifiability evidence.

`CorrelatedSensitivityBlock` contains ordered observation IDs/units/scales, the full sensitivity and covariance matrices, scientific scope, dependency groups, and provenance nodes. Its result separately reports the noisy observed covariance subspace, exact covariance-null subspace, exact structural-rank contribution, covariance condition, and null directions. `ScientificHypothesisSet` contains hypothesis/model/topology IDs, weight semantics, exhaustiveness, calibration provenance where applicable, hypothesis-conditional continuous blocks, dependencies/lineage, retention state, and pruning provenance.

```text
IdentifiabilityResult {
  identifiability_result_id
  target_parameter_or_combination
  scope_model_observations_and_assumptions
  status: DIRECTLY_OBSERVED | IDENTIFIABLE | WEAKLY_IDENTIFIABLE |
          MODEL_DEPENDENT | AUXILIARY_INFERENCE | NOT_IDENTIFIABLE |
          INSUFFICIENT_DATA
  structural_analysis
  practical_diagnostics
  gauge_or_equivalence_transformations[]
  identifiable_combinations_or_bounds[]
  sensitivity_and_prior_influence
  missing_evidence_requirements[]
  competing_model_effects[]
  method_and_provenance
}
```

## ValidationStatus

```text
ValidationStatus {
  validation_status_id
  feature_and_implementation_version
  configuration_and_operating_envelope
  primary_status: UNVERIFIED | IMPLEMENTED | ANALYTICALLY_VERIFIED |
                  SYNTHETICALLY_VERIFIED | EXPERIMENTALLY_VALIDATED |
                  KNOWN_INVALID
  attained_evidence_levels[]
  evidence_artifact_ids[]
  metrics_thresholds_and_results[]
  known_invalid_conditions[]
  validation_date_and_environment
}
```

This record is independent of `IdentifiabilityResult`. `KNOWN_INVALID` is scoped and overrides positive status in affected conditions.

## ScientificResult and provenance

```text
ScientificResult {
  scientific_result_id
  session_id
  analysis_revision_id
  result_type
  subject_and_time_scope
  observation_or_parameter_estimate_refs[]
  event_body_camera_geometry_model_refs[]
  primary_scientific_status
  uncertainty_refs[]
  identifiability_result_refs[]
  validation_status_refs[]
  competing_result_refs[]
  warnings_and_failure_reasons[]
  fallbacks[]
  provenance_graph_id
}

ProvenanceGraph {
  graph_id
  nodes[] {artifact/observation/method/config/model/calibration/prior/result IDs}
  directed_edges[] {used, derived_from, calibrated_by, assumed, supersedes, validated_by}
  environment_and_dependency_versions
  integrity_state
}
```

The graph is acyclic for derivation lineage; iterative algorithms are represented as one method execution node with iteration diagnostics. A fallback creates a new result/model edge and preserves the failed higher-level attempt.

## Contract invariants

Validation must enforce:

1. Raw artifact references are immutable and digest-verifiable.
2. Every numeric physical or observation value has units; every spatial value has a frame.
3. Every time value has a clock domain and semantics; nominal frame rate never substitutes for observed timestamps.
4. Missing values have reasons and are never numeric zero/default objects.
5. Hypothesis weights declare semantics; arbitrary body/contact count and `other/unresolved` alternatives are representable.
6. Derived objects trace to raw artifacts, method/config, assumptions, and calibration/prior sources.
7. Physical parameter results reference both identifiability and validation records.
8. Semantic labels, when present as optional auxiliary data, cannot be required by contract validation.
9. UI state/types cannot occur in scientific contracts.
10. Unknown future fields do not alter the meaning of known fields; incompatible major versions fail explicitly.

## Gate 2 concrete observation-index profile

Gate 2 serializes `org.framechanics.observation_index` version `1.0.0`. Unknown minor/patch fields are ignored by compatible readers; unknown major versions fail. The top-level record includes source-session provenance and manifest hash, pre-index integrity evidence for every raw artifact, derived artifact references, video/camera/audio/IMU summaries, clock domains and relations, Camera2-to-MP4 candidate associations, diagnostics, and explicit missing evidence.

Video sample JSONL rows have stable `stream_id`, `sample_id`, container sample/traversal index, native presentation time/unit/semantics/clock domain, optional next-traversal PTS duration, flags, size when exposed, and decode-test status. The top-level video record contains the platform track index and format/dimensions. Android-unavailable original timescale, decode time/order, and composition offset remain null with `PLATFORM_API_NOT_EXPOSED`; extractor traversal is not relabeled as decode order.

Camera JSONL rows preserve source line/record identity and one of `CAPTURE_STARTED`, `TOTAL_CAPTURE_RESULT`, or `CAPTURE_FAILED`. Total results retain frame number, sensor timestamp, exposure start/end and duration, frame duration, rolling-shutter skew semantics, crop/focal/stabilization metadata, and explicit missing fields. Static metadata preserves camera ID, facing, hardware level, timestamp source, sensor orientation, reported geometry/calibration values, and typed absences.

Audio and IMU rows preserve native timestamps, clock domain, identity, values/ranges/statuses, units, coordinate frame, accuracy/configuration, discontinuities, and diagnostics. Derived summaries never replace raw observations. Clock relations use `DOCUMENTED_COMPARABLE`, `MEASURED_MAPPING`, `INFERRED_CANDIDATE`, `UNKNOWN_RELATION`, or `INVALIDATED`; only a measured relation may carry measured offset/drift, and `mapping_applied` is false throughout Gate 2.

Camera/MP4 association contains status, identifiability, `RELATIVE_SCORE_NOT_PROBABILITY`, all retained candidates, candidate-specific and definitive unmatched ordinals, observed residuals, evidence, and stronger-evidence requirements. Candidate existence does not create per-frame references or a clock map.

## Gate 3 concrete anonymous-body observation profile

Gate 3 serializes `org.framechanics.anonymous_body_observations` version `1.0.0` plus a SHA-256-addressed `feature_observations.jsonl`. Unknown minor/patch fields are ignored; an unknown major is rejected. The product references the admitted Gate 1 manifest digest, Gate 2 observation-index digest/schema/algorithm, Gate 2 video stream, and actual video digest. `camera_mp4_mapping_applied` remains false: decoder output is joined only to Gate 2 MP4 samples having exactly equal presentation times, with `EXACT_PTS_UNIQUE`, `AMBIGUOUS_DUPLICATE_PTS`, or `UNMATCHED_DECODER_PTS` retained per decoded frame.

Decoded observations record decoder sequence identity, decoder PTS, all matching Gate 2 sample IDs, source and analysis raster dimensions/scales, blur/quality evidence, and rolling-shutter limitations. Feature rows record tracklet and decoded-frame IDs, Gate 2 samples and PTS, analysis-image coordinates, a provisional pixel interval, trackability, patch residual, forward/reverse error, orientation, scale support, patch evidence hash, and flags. The interval is explicitly uncalibrated and is not a standard deviation.

Tracklets contain ordered feature-observation IDs, actual PTS bounds, observed-frame count, image velocity derived from PTS, quality, visibility, termination reason, role alternatives, and declared score semantics. Tracklets are never bodies. Global-motion records contain the fitted image transformation, residual/MAD/inlier/coverage diagnostics, fit quality, whether residualization was applied, supporting tracklets, and limitations. Motion groups contain spatial extent, residual image motion, supporting tracklets, visual-overlap evidence, and simultaneous body/nuisance/unresolved role scores.

Anonymous body hypotheses contain supporting tracklet/group IDs, image-time bounds, observed and inferred states, image location/extent intervals, visibility, birth/termination hypotheses, role and membership scores, identity identifiability, and competing hypotheses. Each body has at most one state per decoded frame; multiple connected same-frame groups are retained in that state's support and marked `MERGED_OBSERVATION`. Reconnection candidates preserve predecessor/successor, gap, position/velocity/scale evidence, an uncalibrated relative score, and assumptions. Global identity hypotheses retain selected links, unassigned segments, relative score semantics, identifiability, plus deterministic pruning records. Body count is an interval with its own identifiability state; weak body-versus-nuisance evidence may lower its minimum to zero without deleting candidate hypotheses.

Gate 3 invariants are: no semantic class is required; no event/contact/physics field exists; image overlap is not physical contact; an inferred occlusion state has `location_observed=false`; no nominal FPS or guessed Camera2 frame identity is serialized; observation, tracklet, body-membership, identity, and model-quality scores remain separate; and every scientific row traces through Gate 2 sample IDs to an integrity-verified immutable Gate 1 video.

## Generalized Gate 5 mechanics and downstream boundary

`org.framechanics.generalized_mechanics_evidence` `1.0.0` binds one SI pre/post body-state and contact/model-scope bundle to an exact generalized Gate 4 event node, session, world, camera, identity topology, coordinate frame, clock, ordered full covariance, dependency groups, evidence class, and artifact hash. Overlapping dependency bundles for one event are rejected rather than double counted. Physical admission rejects synthetic or merely caller-labelled evidence and requires already-admitted physical kinematics, scale, and contact/isolation lineage nodes.

`org.framechanics.generalized_conditional_mechanics_mixture` `1.0.0` serializes conditional model alternatives, body/contact scope, quantities with units and uncertainty method, gauges, residual/model adequacy, dependencies, assumptions, and exact result lineage. Missing quantities remain absent. The Gate 6 handoff carries only unresolved event timing/presence/cause alternatives; the Gate 7 handoff carries only topology/model-conditional ratios, gauges, and dependencies with no global pooling.

`org.framechanics.generalized_pcm_evidence` `1.0.0` binds exact PCM bytes and extent, signed-16 little-endian encoding, sample rate/channels, audio-frame timestamps and clock, source/device/effect states, digital limits, dependencies, evidence class, and provenance to the mechanics/session lineage. `org.framechanics.generalized_local_acoustic_mixture` `1.0.0` binds exact preprocessing/sample windows, processing diagnostics, interval transients, source-unassigned local spectral components, conditional component-specific damping/Q, discrete count alternatives, provisional repeated modal-candidate fingerprints, dependencies, identifiability, adequacy, resource accounting, and derivation nodes. It has no pressure, impact, contact, body, material, or mass field.

`org.framechanics.generalized_acoustic_to_audiovisual_handoff` `1.0.0` exposes transient intervals, component temporal support, source alternatives, dependencies, audio clock, and acoustic root integrity without a visual-event selection. `org.framechanics.generalized_audiovisual_association_input` `1.0.0` joins that handoff with all visual event-timing alternatives only as a pre-evidence admission/refusal boundary. Without typed cross-clock and propagation-delay evidence, its status is `NO_ADMISSIBLE_ASSOCIATION_WITHOUT_CLOCK_AND_PROPAGATION_EVIDENCE`; it contains no paired IDs or association result. Accepted typed evidence proceeds through the separate association contracts below.

## Generalized Gate 4 and Gate 5 admission contracts

`WorldStateEventInput` is constructible only by admission of `org.framechanics.world_state_to_event_handoff` `1.0.0`. It verifies the exact world-state lineage node and digest and exposes every retained world alternative, identity topology and mapping, observation support, body conditional state, role/deformation alternative, joint localization covariance including cross-observation terms, dependency group, PTS interval, exposure/readout state, depth/visibility state, model adequacy, and relative-score semantic.

`org.framechanics.generalized_event_cause_mixture` `1.0.0` contains world-scoped mixtures, baseline and interval-specific event-presence alternatives, interval-censored timing, change evidence and covariance, participant alternatives/completeness, cause alternatives/assumptions, duration/order/model-adequacy/identifiability state, dependency groups, pruning records, performance accounting, algorithm version, and exact lineage. It deliberately has no mechanics or material quantities.

`org.framechanics.generalized_event_to_mechanics_handoff` `1.0.0` binds the canonical event-mixture bytes and digest to per-event admissibility records. `GeneralizedMechanicsInputAdmission` checks exact event scope equality and returns either retained admissible hypotheses or `NO_ADMISSIBLE_MECHANICS_HYPOTHESIS`; it cannot accept caller-created events or the legacy candidate graph. The current generalized Gate 4 envelope produces only the refusal status.

## Research required before implementation

## Camera-conditioned world-state and event handoff

`org.framechanics.camera_conditioned_world_state` version `1.0.0` serializes configuration; local observations and the complete joint pixel covariance; track fragments; anonymous body-segment hypotheses with role/birth/termination/deformation alternatives; camera-conditional observed or inferred states; identity links and global topologies; count alternatives and bounds; joint camera/topology/role alternatives; pruning records; diagnostics; resource accounting; dependencies; and lineage.

Accepted production construction is restricted to `WorldStateLineageExecutor(CameraPerceptionHandoff, configuration)`. The lineage DAG adds `LOCAL_VISUAL_OBSERVATION`, `LOCAL_TRACK_FRAGMENT`, `ANONYMOUS_BODY_HYPOTHESIS`, `WORLD_IDENTITY_TOPOLOGY`, and `WORLD_STATE_HYPOTHESIS` nodes. The final payload digest must equal the exact admitted root node. `org.framechanics.world_state_to_event_handoff` version `1.0.0` can be created only from that bound result and forwards the complete canonical payload, camera/topology IDs, count bounds, diagnostics, digest, and lineage context. It contains no exact-body flattening or later-gate physics.

## Generalized audiovisual association contracts

`org.framechanics.generalized_audiovisual_clock_evidence` and `org.framechanics.generalized_acoustic_propagation_evidence`, both `1.0.0`, bind exact admitted clock hypotheses, offset/drift/uncertainty/validity/reset state, propagation distance/delay/sound-speed/microphone/source-location alternatives, emission-delay/no-emission alternatives, dependencies, evidence class, and artifact hash.

`org.framechanics.generalized_audiovisual_association_mixture` `1.0.0` binds the exact source visual and acoustic roots, typed hypotheses, interval-compatible edges, zero/one/many topology alternatives, unmatched/unrelated assignments, delay gauges, relative evidence, continuous uncertainty, dependencies, pruning, adequacy, resources, and exact lineage. It contains no body mode, impact truth, mechanics override, material, mass, stiffness, or density.

`org.framechanics.generalized_audiovisual_to_modal_handoff` `1.0.0` carries event/acoustic/component candidates and their uncertainty/source alternatives but sets component-to-body assignment to absent. Only the subsequent modal/vibration layer may attempt that association.

## Generalized modal/vibration contracts

`org.framechanics.generalized_visual_vibration_evidence`, `org.framechanics.generalized_structural_geometry_evidence`, and `org.framechanics.generalized_structural_boundary_evidence`, all `1.0.0`, bind exact session and audiovisual-association scope. Visual evidence is additionally bound to candidate anonymous bodies, identity topology, camera hypothesis, coordinate frame, PTS clock, exposure/readout, sampling/alias alternatives, body-local complex displacement samples, localization covariance, response alternatives, and rigid/deformation/camera/artifact alternatives. Geometry retains partial dimensions, units, shape-family alternatives, uncertainty interval, scale status, and metric anchor. Boundary evidence retains free/support/contact/coupled/unknown/time-varying alternatives and time scope. Physical-purpose admission rejects caller-created/synthetic evidence and requires already-admitted physical source lineage; metric units require an admitted metric-scale node.

`org.framechanics.generalized_modal_vibration_mixture` `1.0.0` serializes conditional structural candidates, body/support/coupled/room-device/hidden/unresolved/no-mode ownership, component/visual/event/camera/topology scope, structural family, boundary, free/forced/nonlinear response, interval/harmonic/alias/coincidental relation, damping provenance, projected mode-shape gauge, mode-index and mode-count alternatives, model-derived structural combinations, null gauges, dependencies, adequacy, relative scores, pruning, resources, and exact lineage. It explicitly serializes final material-property and absolute-mass estimates as absent/forbidden.

`org.framechanics.generalized_modal_to_global_handoff` `1.0.0` forwards only body/topology/event/source/model/boundary-conditioned structural constraints, alternatives, gauges, dependencies, uncertainty/identifiability, and exact modal-root integrity. It contains no independently solved material property or absolute mass. Global combination must audit shared dependencies before using the constraints.

`org.framechanics.generalized_shared_latent_input` `1.0.0` is presently a strict admission/refusal boundary. It verifies the exact modal root and complete generalized event, mechanics, acoustic, audiovisual, visual-vibration, geometry, and boundary ancestry, then returns `NO_ADMISSIBLE_GLOBAL_COMBINATION_WITHOUT_COMPLETE_FACTOR_DEPENDENCY_GRAPH`. It appends no factor, posterior, material-property, or mass lineage node.

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| Which concrete schema/array encodings provide lossless integer timestamps, efficient media indices/samples, versioning, and Kotlin/Python support? | Conceptual correctness can be lost in a weak encoding. | Official format specs, library docs, license review, round-trip prototypes. | G1/G2 serialization selection. |
| Which content-digest and transactional-manifest strategy is robust on Android local/scoped storage under interruption? | Raw evidence integrity and recoverability depend on it. | Official Android storage docs and failure-injection tests. | G1 artifact/finalization implementation. |
| How should very large posterior samples/hypothesis graphs be summarized without erasing modes or exhausting storage? | Mobile constraints can pressure false Gaussian summaries. | Primary posterior-compression research and benchmark prototypes. | G3–G8 uncertainty serialization. |
