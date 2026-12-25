# Physical Validation V1 — design, not execution

## Status and authority

This is the preregistration design for a future, semantically separate
`physical_validation_v1` campaign. It creates no physical campaign manifest,
recording, production Submit, exposure, or held-out physical artifact.
`production_raw_like_v1_7` remains immutable and terminal; its successful
synthetic milestone does not establish experimental validity.

The design follows [VALIDATION.md](VALIDATION.md),
[UNCERTAINTY_IDENTIFIABILITY.md](UNCERTAINTY_IDENTIFIABILITY.md), and
[DEFERRED_PHYSICAL_VALIDATION.md](DEFERRED_PHYSICAL_VALIDATION.md). It
preserves `NUMERIC_CAMERA_COVARIANCE_NOT_ADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE`.

**Purpose.** Determine, in a narrow controlled real-sensor envelope, whether
the frozen production stack (a) returns supported quantities correctly when
independent truth and required anchors exist and (b) correctly retains
alternatives or refuses when they do not.

## Target inventory

| ID | Claim / gate | Current status | Physical V1 disposition | Conditions, truth, and expected output |
|---|---|---|---|---|
| PV1-T01 | Capture, PTS, sensor/timestamp integrity (G1/G2) | CONDITIONALLY_OBSERVABLE | REQUIRED | Trigger/LED log plus independent MP4 index; preserved timing records or scoped refusal. |
| PV1-T02 | Anonymous image/metric trajectory and geometry (G2/G3) | CONDITIONALLY_OBSERVABLE | REQUIRED | Calibrated reference geometry and high-speed reference; trajectory only when allowed anchor is admitted. |
| PV1-T03 | Visibility, occlusion, reconnection, count alternatives (G3) | CONDITIONALLY_OBSERVABLE | REQUIRED | Evaluator-only anonymous identity/visibility annotations; represented truth or retained ambiguity/refusal. |
| PV1-T04 | Camera-versus-body-motion alternatives (camera/G3) | CONDITIONALLY_OBSERVABLE | REQUIRED | Independent camera/body reference; alternative retention or model-inadequacy/refusal. |
| PV1-T05 | Event/contact interval and participants (G4) | CONDITIONALLY_OBSERVABLE | REQUIRED | Trigger/high-speed reference; interval/set coverage, never forced exact frame/order. |
| PV1-T06 | Relative pre/post-event velocity (G5) | CONDITIONALLY_OBSERVABLE | REQUIRED | High-speed calibrated trajectory reference; conditional result or scoped refusal. |
| PV1-T07 | Contact/mechanical consistency (G5) | CONDITIONALLY_OBSERVABLE | REQUIRED | Measured geometry, timing, rotation/isolation controls; consistency or explicit unmodelled impulse/refusal. |
| PV1-T08 | Mass ratio (G5/G8) | CONDITIONALLY_OBSERVABLE | REQUIRED | Independently calibrated scale readings and a permitted physical anchor; ratio/manifold or `NOT_IDENTIFIABLE`. |
| PV1-T09 | Acoustic transient/event association (G6) | CONDITIONALLY_OBSERVABLE | REQUIRED | Shared-trigger reference microphone/recorder; association alternatives or contamination refusal. |
| PV1-T10 | Dominant modal frequency (G6) | CONDITIONALLY_OBSERVABLE | REQUIRED | Independent spectral/reference-sensor procedure; frequency interval or scoped refusal. |
| PV1-T11 | Audiovisual clock/propagation association (G6) | CONDITIONALLY_OBSERVABLE | REQUIRED | Shared event trigger and measured geometry; combined-delay constraint or `NOT_IDENTIFIABLE`. |
| PV1-T12 | IMU timing/association (G2/G6) | CONDITIONALLY_OBSERVABLE | DEFER_TO_LATER_PHYSICAL | Requires P1 device characterization and independently synchronized reference. |
| PV1-T13 | Cross-gate consistency / shared-body inference (G7) | CONDITIONALLY_OBSERVABLE | DEFER_TO_LATER_PHYSICAL | Requires repeated sessions and validated P3–P6 evidence. |
| PV1-T14 | Absolute mass/material properties (G8) | WITHHELD_BY_DESIGN | NOT_VALIDATABLE_UNDER_CURRENT_EVIDENCE_CONTRACT | Common scale, impulse, stiffness-density, and boundary gauges require later specific anchors/models. |
| PV1-T15 | Numeric camera covariance | WITHHELD_BY_DESIGN | REQUIRED_REFUSAL_TEST | Expected output remains refusal; no numeric-covariance pass target exists in V1. |

Production remains object-agnostic. Evaluator-side ground truth uses opaque IDs
and has no semantic class, material, or mass dictionary route into production.

## Minimum DEVELOPMENT scene matrix

Six orthogonal scene families are the minimum design. Each has predeclared
clean and one scientifically necessary adverse/negative variant; no Cartesian
expansion is permitted.

| Scene ID | Title | Variants | Primary coverage |
|---|---|---|---|
| PV1-D01 | Triggered translation and timing | clean translation; absent/unaligned IMU | T01, T02, T15 refusal |
| PV1-D02 | Isolated two-body interaction | measured-ratio impact; missing-anchor negative control | T05–T08, T15 refusal |
| PV1-D03 | Anonymous occlusion and reconnection | continuous visibility; deliberately ambiguous occlusion | T03, T05 refusal/alternatives |
| PV1-D04 | Camera/body-motion ambiguity | camera-static/body-moving; camera-moving/static-body | T02, T04, T15 refusal |
| PV1-D05 | Triggered audiovisual impact | clean transient; speech/noise or absent-modality control | T05, T09, T11 |
| PV1-D06 | Repeated modal excitation | clean repeat; support/contamination control | T09, T10, T11 |

Removed as redundant: separate one-purpose scale, no-contact, and camera-only
families. Their necessary controls are integrated into D01, D02, D04, and D05.
Resource/thermal profiling is deferred to Layer D unless it causes a
`RESOURCE_LIMITED` scientific result.

**Narrow operating envelope.** One primary device, rear camera, fixed
documented configuration; 1–2 anonymous rigid bodies; short single-event
clips; ordinary indoor diffuse illumination; moderate controlled camera motion;
one planned partial/full occlusion; one event per clip; low-to-moderate ambient
noise with an explicit noise control; body image size, distance, speed,
recording duration, storage headroom, and thermal state measured before freeze.
Exact numerical ranges cannot be frozen until the device, lens/mode, reference
camera, trigger, scale, and acoustic reference are selected and characterized.
Out-of-envelope sessions are exploratory DEVELOPMENT only and cannot score
Physical V1 success or failure.

## Ground truth and calibration firewall

| Need | Independent method | Production visibility |
|---|---|---|
| Timing | Microcontroller-driven visible LED plus audio/electrical pulse log; high-speed reference only where timing resolution requires it | NONE |
| Geometry/scale | Measured rigid calibration target/reference geometry with uncertainty | Only an explicitly frozen allowed anchor; otherwise NONE |
| Trajectory/velocity | Calibrated high-speed reference video or mechanical encoder/photogate | NONE |
| Mass ratio | Independently checked scale readings, resolution, calibration record, uncertainty | NONE unless an explicit frozen anchor is allowed |
| Acoustic/modal | Triggered reference recorder/microphone and independent fixed spectral procedure; reference accelerometer if needed | NONE |
| Camera calibration | Production-supplied calibration, evaluator-only calibration, and unavailable calibration are separately tagged | Only preregistered production-supplied data |

Every truth item must preserve method, instrument, units, nominal precision,
calibration state, uncertainty, timebase/phone-clock relationship, operator,
pre-output-exposure status, and raw truth file. Ground truth may score a
frozen output only. It must not enter production data, paths, filenames,
metadata, semantic labels, hypothesis generation/ranking, model/event/identity
selection, thresholds, priors, or after-the-fact calibration.

`GROUND_TRUTH_FIREWALL_PASS` requires a pre-exposure contamination matrix that
lists every artifact/path/metadata leakage route and marks it `BLOCKED` or an
explicitly permitted production anchor. Sessions and bodies use opaque IDs;
the mapping lives evaluator-side.

## Evaluation and failure policy

Evaluation order is: raw integrity; model adequacy; identifiability;
hypothesis coverage; supported quantity correctness; numerical error; and only
then uncertainty coverage where a calibrated uncertainty model exists.

- Discrete scoring asks whether truth is represented, unsupported alternatives
  are rejected only with evidence, and ambiguity remains where unresolved. It
  never requires top-1 agreement for an unidentifiable case.
- `NOT_IDENTIFIABLE`, `INSUFFICIENT_DATA`, `MODEL_INADEQUATE`,
  `RESOURCE_LIMITED`, `INCOMPLETE_HYPOTHESIS_COVERAGE`, and scoped conditional
  outputs can pass when preregistered for the scene.
- Numerical metrics are target-specific: timing/interval error, calibrated
  position/velocity error, relative mass-ratio error, and modal-frequency
  error. Thresholds derive before exposure from truth uncertainty, reference
  resolution, production measurement resolution, and a documented meaningful
  physical error scale. They must not be selected from production outputs.
- Uncertainty scoring separates measurement, calibration, nonlinear,
  discrete-hypothesis, model-inadequacy, and gauge uncertainty. Numeric camera
  covariance is not scored because it is not admissible.

Physical failure classes, with evidence-integrity precedence over scientific
scoring, are: `CAPTURE_FIXTURE_DEFECT`, `GROUND_TRUTH_DEFECT`,
`CALIBRATION_DEFECT`, `EVIDENCE_INTEGRITY_FAILURE`,
`PRODUCTION_INTEGRATION_DEFECT`, `IDENTIFIABILITY_CONTRACT_VIOLATION`,
`SCIENTIFIC_ACCURACY_FAILURE`, `UNCERTAINTY_COVERAGE_FAILURE`,
`RESOURCE_SEMANTICS_DEFECT`, and `INFRASTRUCTURE_FAILURE`. A defective truth
measurement never becomes a production failure; a production defect is never
relabeled a fixture defect.

## Partition, acquisition, and exposure

The initial DEVELOPMENT design is 12 sessions: one clean and one adverse or
negative-control session for each D01–D06 family. This is capability and
refusal coverage, not a population-generalization sample. The proposed
HELD_OUT design is six opaque sessions, one per D01–D06 family, with the
ambiguity and modality/contamination conditions represented by D03/D04 and
D05/D06. It is a design count, not a frozen or acquired set: sessions must be
chosen, hash-sealed, and inaccessible before any held-out exposure, after
DEVELOPMENT outcomes and any separately versioned correction are frozen.

Randomized initial conditions, body assignment, velocity, camera motion, and
nuisance order must use a recorded pre-exposure randomization schedule. The
operator may follow the fixed setup, verify instruments, and restart an
obvious pre-Submit capture failure while retaining and logging the failed raw
attempt. The operator may not alter a scientifically valid scene, truth, or
retention decision after observing a production output.

Physical exposure is the first production Submit of a preregistered evaluation
session. Before it, freeze scene definitions; raw/session hashes; truth and
calibration hashes; evaluator; metrics and derived tolerances; valid-refusal
rules; failure taxonomy; source/APK bindings; and evidence policy. A detected
DEVELOPMENT defect freezes its evidence, is classified, and may be fixed only
in a separately versioned implementation and newly preregistered development
campaign. HELD_OUT remains sealed until DEVELOPMENT completes, all corrections
are frozen, evaluator/criteria/evidence export are frozen and verified, and
the held-out manifest is sealed.

## Evidence durability

Future physical evidence uses a versioned
`physical_validation_evidence_manifest_v1` that binds campaign/version/session,
opaque device/session identity, production raw recording, sensor metadata,
ground-truth raw and derived artifacts, calibration records, frozen source/APK
bindings, evaluator result, run-state/report, and host archive identity.

Required host-archived roles are: `PRODUCTION_RAW_RECORDING`,
`SENSOR_METADATA`, `GROUND_TRUTH_RAW`, `GROUND_TRUTH_DERIVED`,
`CALIBRATION_RECORD`, `RUN_STATE`, `TERMINAL_REPORT`,
`FROZEN_CAMPAIGN_MANIFEST`, `SOURCE_BINDING_SUMMARY`,
`EXECUTION_ENVIRONMENT`, and `EVALUATION_RESULT`. Original production and
ground-truth bytes are hashed at acquisition/import and never replaced;
derived media/truth receives separate identity and hashes. Device-only
evidence is insufficient: each mandatory role requires byte-preserving host
archive and host-only revalidation before a milestone.

## Device and validation layers

The primary controlled device must be selected and P1-characterized before
freeze: model/API, camera capability snapshot and mode, video/audio/IMU
configuration, timestamp semantics, storage, thermal/power state, and all
uncontrolled vendor factors. The existing Samsung SM-A426N/API-33 P1/P2
envelope is preparatory only; it does not select or validate the Physical V1
device. One secondary device is reserved for Layer C only.

Layer A is an optional separately versioned historical-session robustness and
refusal campaign with no numerical-accuracy claim. Layer C later replicates
the declared quantities/envelope on the secondary device. Layer D later
measures runtime, memory, thermal, and storage unless those constraints alter
scientific admissibility during Layer B. A future held-out success may claim
only the preregistered quantities, devices, evidence conditions, and physical
operating envelope.

## Freeze/readiness decision

No `physical_validation_v1` manifest is created or frozen. The unresolved
blockers are concrete primary-device selection/characterization, availability
and calibration of the timing/trajectory/acoustic references, numerical
envelope bounds, instrument-derived truth uncertainty, and justified frozen
metrics/tolerances. Therefore:

```text
PHYSICAL_V1_MANIFEST_FROZEN=false
PHYSICAL_PREREGISTRATION_COMPLETE=false
THEORY_SOFTWARE_FROZEN_READY_FOR_PHYSICAL_VALIDATION=false
```

## Zero-cost administrative protocol closure

The zero-cost core policy is now bound to deterministic administrative
artifacts, all of which contain protocol only and no physical-session evidence:

- `validation/physical_validation/physical_validation_v1_target_score_table.json`
  freezes the fifteen-target claim/score boundary, evidence grades, score
  vocabulary, valid refusals, anchor rules, and precision deferrals.
- `validation/physical_validation/physical_validation_v1_contamination_matrix.json`
  freezes a static audit in which every route is `BLOCKED` or an
  `EXPLICITLY_ALLOWED_PRODUCTION_ANCHOR`; its static result is
  `GROUND_TRUTH_FIREWALL_PASS`.
- `validation/physical_validation/physical_validation_v1_slot_matrix.json`
  freezes 12 opaque DEVELOPMENT slots (`PV1D0001`–`PV1D0012`) and six opaque
  HELD_OUT slots (`PV1H0001`–`PV1H0006`), but creates no session, parameter
  schedule, truth manifest, or seal.
- `validation/physical_validation/physical_validation_v1_evidence_policy.json`
  freezes the physical evidence roles, access separation, status model, and
  byte-preservation rule.

The physical evidence pipeline is implemented by
`tools/physical_validation_evidence.py`. Its dummy-only source-to-stage-to-host
test and independent host-only revalidation passed; the resulting dummy archive
is explicitly nonphysical and cannot provide a campaign result. The required
future session role set is `PRODUCTION_RAW_RECORDING`, `SENSOR_METADATA`,
`GROUND_TRUTH_RAW`, `GROUND_TRUTH_DERIVED`,
`CALIBRATION_OR_ORDINARY_MEASUREMENT_RECORD`, `RUN_STATE`, `TERMINAL_REPORT`,
`FROZEN_CAMPAIGN_MANIFEST`, `SOURCE_BINDING_SUMMARY`,
`EXECUTION_ENVIRONMENT`, `EVALUATION_RESULT`, and
`CONTAMINATION_FIREWALL_RECORD`.

The draft at
`validation/physical_validation/physical_validation_v1_draft.json` binds these
protocol digests and remains `DRAFT_NOT_AUTHORIZED_FOR_EXECUTION`. The prior
statement that no draft exists is historical: a draft is now safe because it
contains only frozen administrative facts, not a physical session or execution
authorization.

The sole current prerequisite is a live, non-capturing SM-A426N administrative
binding. ADB inventory on 2026-09-10 contained no device, so no emulator or
historical metadata was substituted. Once that binding completes, the only
permitted next action is final Physical V1 preregistration/execution-manifest
freeze; it remains separate from recording or Submit.

```text
GROUND_TRUTH_FIREWALL_PASS
PHYSICAL_EVIDENCE_PIPELINE_READY
PRIMARY_DEVICE_ADMIN_BINDING_BLOCKED_DEVICE_NOT_CONNECTED
PHYSICAL_V1_FREEZE_READY=false
PHYSICAL_PREREGISTRATION_COMPLETE=false
THEORY_SOFTWARE_FROZEN_READY_FOR_PHYSICAL_VALIDATION=false
```

The next checkpoint is a bounded instrument/device selection and
physical-campaign freeze review. It may inspect available hardware capability
and calibration documentation but must not record, Submit, expose, or access
held-out physical evidence.

The completed follow-on readiness review is
[PHYSICAL_VALIDATION_V1_HARDWARE_READINESS.md](PHYSICAL_VALIDATION_V1_HARDWARE_READINESS.md).
It selects SM-A426N from its reusable P1/P2 envelope while retaining every
unresolved physical-clock, instrument, calibration, tolerance, and evidence
firewall blocker. The design remains unfrozen.

## Zero-additional-cost core supersession

The preceding laboratory-reference design is retained as historical provenance
for `ENHANCED_METROLOGY_VALIDATION`. It no longer defines the Physical V1 core
claim boundary. The current policy is
[PHYSICAL_VALIDATION_ZERO_COST_POLICY.md](PHYSICAL_VALIDATION_ZERO_COST_POLICY.md).

```text
PHYSICAL_VALIDATION_COST_POLICY=ZERO_ADDITIONAL_HARDWARE_COST
SPECIALIZED_REFERENCE_HARDWARE_REQUIRED=false
PURCHASED_VALIDATION_EQUIPMENT_REQUIRED=false
PRODUCTION_RUNTIME_REQUIREMENT=SUPPORTED_COMMODITY_CELLPHONE_ONLY
```

Physical V1 core uses the supported commodity phone and, only if already
available, ordinary objects or ordinary measured anchors. It validates raw
data/timestamp integrity, structural motion and geometry, discrete alternatives,
identifiability, invariants, evaluator-side structural relations, and valid
refusal. It does not validate a precision claim merely because a household
setup produces a convenient number.

R1 and R2 are deferred precision-metrology roles. R3, R4, and R5 have bounded
zero-cost substitutes for limited core claims: ordinary documented geometry,
defensible identical-unit count constructions, and evaluator-side independent
signal-reference estimates. These roles remain optional enhanced-metrology
tools and are not global Physical V1 core blockers.

The current proposed core matrix is ZC-D01 through ZC-D06: constrained motion;
identical-unit interaction; occlusion/identity ambiguity; camera/body-motion
alternatives; audiovisual event plus distractor; and repeated modal vibration.
It has 12 proposed DEVELOPMENT sessions and six proposed opaque HELD_OUT
sessions, neither frozen nor acquired. The target-by-target modes, evidence
grades, scoring rules, and precision deferrals are authoritative in the
zero-cost policy.

Numerical tolerance is not a global Physical V1 freeze requirement. It may be
introduced only for an individual Grade-A/B/C claim with a documented,
defensible uncertainty model. All other core targets use structural,
ordinal/consistency, discrete-hypothesis, or valid-refusal scoring. In
particular, absolute external timing, calibrated metric trajectory/velocity,
arbitrary mass ratio/absolute mass, absolute AV timing, calibrated IMU
accuracy, and metrological modal-frequency traceability remain deferred.

The required evidence firewall continues to block evaluator annotations,
ordinary measurements, count/ratio construction, filenames, session titles,
and evaluator signal analysis from production. The original recording and
metadata, evaluator evidence, run state/report, source/APK bindings, evaluator
result, manifest, and host hash archive remain mandatory. A dummy physical
export verification remains required before any exposure.

```text
ZERO_COST_PHYSICAL_V1_DESIGN_COMPLETE=true
DEFERRED_PRECISION_VALIDATION_DOES_NOT_BLOCK_PHYSICAL_V1_CORE=true
PHYSICAL_V1_FREEZE_READY=false
PHYSICAL_PREREGISTRATION_COMPLETE=false
THEORY_SOFTWARE_FROZEN_READY_FOR_PHYSICAL_VALIDATION=false
```
