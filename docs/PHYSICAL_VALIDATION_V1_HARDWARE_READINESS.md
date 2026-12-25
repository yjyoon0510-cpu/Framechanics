# Physical Validation V1 hardware/readiness review

## Scope and outcome

This is an administrative, read-only review. No camera/microphone/sensor was
opened, no physical evidence was created, and no production Submit or
held-out access occurred. Only the Android emulator was connected during the
review, so there is no live SM-A426N capability enumeration.

## Primary and secondary device decision

`PRIMARY_DEVICE_SELECTED=SM-A426N` for the future Physical V1 development
campaign, based on the immutable prior envelope
`validation/evidence/p1p2/2026-08-17_sm-a426n_api33/`. It is a selection for
future protocol design, not a transfer of physical validation status.

The prior session `session_fixture_c0e5e87f` establishes:

- Samsung `SM-A426N` / `a42xq`, Android 13/API 33, build
  `TP1A.220624.014`;
- a finalized local capture with independently hash-verified raw artifacts;
- back Camera2 camera `0`, `LEVEL_3`, 1920x1080, requested/selected 30 fps,
  `REALTIME` sensor timestamps, and reported intrinsics/distortion/focal and
  stabilization capabilities;
- 411 MP4 samples with no reversals, duplicates, or large gaps; an independent
  host parser matches 214 exactly and 197 within -1 microsecond, the declared
  90 kHz-to-microsecond quantization effect;
- Gate 2 indexing passed for that finalized session; it retained eight
  uncalibrated Camera2-to-MP4 candidates and correctly reported
  `ASSOCIATION_AMBIGUOUS` / `NOT_IDENTIFIABLE`;
- 48 kHz mono signed-16-bit PCM under the documented `VOICE_RECOGNITION`
  fallback, plus monotonic audio timestamps; and accelerometer/gyroscope
  streams near 407.52 Hz.

`P1_REUSE_CLASSIFICATION=P1_PARTIALLY_REUSABLE`: the evidence is sufficient to
select this exact device/configuration family without repeating basic capture
characterization. It does **not** supply a calibrated physical clock, active
physical camera ID, API-33 readout timestamp, unprocessed audio path, peak
memory measurement, or present-day live capability state. Before execution,
the frozen protocol must bind current device identity/configuration through
non-capturing administrative capability enumeration.

`SECONDARY_DEVICE_DESIGNATION=SM-N960N_LAYER_C_CANDIDATE_ONLY`. It is not a
Physical V1 development prerequisite and receives no transferred result.

## Proposed production capture configuration

The evidence-backed candidate is rear Camera2 ID `0`, 1920x1080,
`[30,30]` target range / requested 30 fps, H.264/AVC in MP4, orientation hint
90 degrees, 48 kHz mono signed-16-bit PCM enabled, and the production-selected
`VOICE_RECOGNITION` fallback if `UNPROCESSED` remains unsupported. Video
stabilization is `OFF_UNLESS_FROZEN_AFTER_CAPABILITY_QUERY`; capability support
is not evidence that a specific stabilization mode was selected. Clip duration
is `UNFROZEN_HARDWARE_BLOCKER` pending trigger/reference arrangement.

Vendor-uncontrolled recorded factors are MP4-to-Camera2 association, API-33
readout timestamp unavailability, active physical camera ID not reported,
audio source fallback/processing, actual capture-result cadence, and any
unreported vendor stabilization behavior. Each remains an evidence field, not
a silently controlled variable.

## Reference stack and hardware mappings

The draft registry is
`validation/physical_validation/physical_validation_v1_instrument_registry.json`.
It supplies no invented numerical specification. `R1`–`R5` are all
`HARDWARE_NOT_IDENTIFIED`; therefore Physical V1 cannot freeze.

| Role | Design decision | Calibration required |
|---|---|---|
| R1 | Shared trigger edge driving visible LED and audio/electrical pulse log | clock/timebase and output-path verification |
| R2 | Prefer two photogates on a measured baseline; encoder second; high-speed reference camera third | detector/timebase and baseline verification |
| R3 | Measured rigid target/reference geometry; explicitly tag evaluator-only or allowed production anchor | geometric verification |
| R4 | Independently checked scale for D02 measured-ratio and missing-anchor control | zero/reference check and repeated-measurement procedure |
| R5 | Independent recorder/microphone with shared trigger and fixed spectral truth extraction | timebase/frequency verification |

`HIGH_SPEED_REFERENCE_REQUIRED=false` at design time. R1+R2+R3 can support
D01/D02 timing and interval/velocity truth without camera-to-camera
calibration. A future freeze review must promote it only if the selected
photogate/encoder cannot score a required D01/D02 target; D03/D04 are primarily
discrete-alternative/refusal tests and do not justify it by default.

| Scene | Minimum independent mapping |
|---|---|
| PV1-D01 | R1 trigger, R2 photogate/encoder, R3 metric baseline; no high-speed reference by default |
| PV1-D02 | R1 event marker, R2 pre/post interval/velocity, R3 geometry as needed, R4 mass truth; evaluator-only truth except an explicit allowed anchor |
| PV1-D03 | Opaque evaluator-side identity/visibility schedule plus minimal independent path reference sufficient to know the intended ambiguity; no production truth |
| PV1-D04 | Fixed/known camera actuation or rigid static reference and independent body-motion schedule; production receives neither truth |
| PV1-D05 | R1 shared visual/audio trigger and R5 reference audio; score combined timing without nearest-neighbor truth construction |
| PV1-D06 | R1 controlled excitation plus R5 independent spectral reference and preregistered contamination control; no material label inference |

## Symbolic truth-uncertainty and tolerance policy

All numerical tolerances remain `UNFROZEN_HARDWARE_BLOCKER`. The pre-output
budget must preserve contributors rather than invent aggregate values:

| Target | Required independent contributors | Tolerance status |
|---|---|---|
| PV1-T01 timing | R1 timebase, trigger/LED/audio path latency, truth extraction | unfrozen |
| PV1-T02 position/geometry | R3 dimensions/placement, R2 or reference localization, calibration | unfrozen |
| PV1-T05 event timing | R1, R2 detector or reference interval, contact/trigger definition | unfrozen |
| PV1-T06 velocity | R2 clock and baseline/encoder geometry, trajectory extraction | unfrozen |
| PV1-T08 mass ratio | R4 repeated mass readings, scale calibration/resolution | unfrozen |
| PV1-T10 modal frequency | R5 sample clock, spectral estimator resolution, excitation/contamination | unfrozen |
| PV1-T11 AV association | R1 common edge, R5 clock, propagation geometry, truth extraction | unfrozen |

At freeze, each tolerance needs a target-specific pre-output derivation from
the selected instrument’s traceable uncertainty, reference resolution,
production granularity, and a scientifically meaningful physical scale. No
Framechanics residual may enter that derivation.

## Firewall, partition, evidence, and freeze readiness

The contamination matrix is structurally specified but not instantiable until
instrument IDs/files exist. It must block truth filenames, masses, scene names,
calibration results, reference times, body mappings, trajectory truth, and
event truth from production-facing paths/metadata; only a named
`EXPLICITLY_ALLOWED_PRODUCTION_ANCHOR` may cross the boundary. Production-facing
sessions use opaque IDs such as `PV1S0001`.

The DEVELOPMENT count remains 12. HELD_OUT count is not frozen because its
session construction depends on the same unresolved instrument/envelope
choices. Its future design is a pre-generated parameter schedule plus a sealed
truth manifest hash before DEVELOPMENT exposure; no physical evidence is
generated now.

The physical evidence pipeline is **design complete but implementation/freeze
unready**: its required role set and host-only archive rule are specified in
`PHYSICAL_VALIDATION_V1_DESIGN.md`, but an instrument-bound manifest, truth
artifact paths, and physical export verification test cannot be frozen yet.

```text
PHYSICAL_V1_FREEZE_READY=false
PHYSICAL_PREREGISTRATION_COMPLETE=false
THEORY_SOFTWARE_FROZEN_READY_FOR_PHYSICAL_VALIDATION=false
```

## Zero-cost administrative closure status

The device-independent zero-cost protocol/firewall is closed at static-design
level. The target/score table, contamination matrix, opaque slot structure, and
physical evidence policy are frozen and digest-bound by
`physical_validation_v1_draft.json`. The contamination audit result is
`GROUND_TRUTH_FIREWALL_PASS`; it is a static protocol audit, not an empirical
claim about an unrecorded real session.

`tools/physical_validation_evidence.py` now stages and exports byte-preserving
physical-evidence roles with explicit production versus evaluator/admin access.
Its 10 dummy-only failure/success regressions passed. A dummy source-to-stage-
to-host export reached `HOST_EVIDENCE_EXPORT_VERIFIED`, and host-only
revalidation passed after its temporary dummy source/staging were removed.
This establishes `PHYSICAL_EVIDENCE_PIPELINE_READY`, not a physical campaign
result or authorization.

Read-only ADB inventory on 2026-09-10 listed no attached device. Therefore:

```text
PRIMARY_DEVICE_ADMIN_BINDING_BLOCKED_DEVICE_NOT_CONNECTED
```

No emulator capability or historical P1/P2 metadata substitutes for current
SM-A426N binding. There is no current camera, audio, IMU, storage, or live
capture-support result; all await the actual phone. The sole current core
prerequisite is a live non-capturing administrative binding of that device.
After it succeeds, final Physical V1 preregistration/execution-manifest freeze
is the next administrative action; no R1-R5 procurement/metrology cycle is
needed.

## Zero-additional-cost Physical V1 core readiness supersession

The preceding hardware review is retained as historical enhanced-metrology
provenance. Under `PHYSICAL_VALIDATION_COST_POLICY=ZERO_ADDITIONAL_HARDWARE_COST`,
missing laboratory-reference units do not themselves block Physical V1 core.
Production remains `SUPPORTED_COMMODITY_CELLPHONE_ONLY`; specialized reference
hardware and purchased validation equipment are not required.

| Role | Zero-cost disposition | Physical V1 core role |
|---|---|---|
| R1 shared timing generator | `DEFERRED_PRECISION_VALIDATION` | Internal timestamp semantics, coarse ordering/interval, and refusal replace external-clock accuracy claims. |
| R2 interval/velocity reference | `DEFERRED_PRECISION_VALIDATION` | Structural/ordinal velocity relations replace calibrated metric velocity claims. |
| R3 metric geometry | `ZERO_COST_SUBSTITUTE_AVAILABLE` | Relative constraints and optional documented ordinary anchors replace specialized geometry metrology. |
| R4 mass reference | `ZERO_COST_SUBSTITUTE_AVAILABLE` | Defensible identical-unit count constructions replace precision-scale arbitrary-ratio claims. |
| R5 acoustic reference | `ZERO_COST_SUBSTITUTE_AVAILABLE` | Evaluator-side independent frozen signal analysis yields a reference estimate, not metrological acoustic truth. |

R1-R5 missing identities are therefore zero global core blockers. They remain
required only if a future enhanced-metrology claim needs their historical
precision role. High-speed reference imaging is likewise optional enhanced
metrology, not a core prerequisite.

The current true core blockers are administrative/protocol blockers: (1) live,
non-capturing binding of the selected SM-A426N device/configuration; (2) freeze
of the zero-cost scene/setup, target/score, and ordinary-anchor protocol; (3)
the pre-exposure contamination matrix; (4) physical evidence-manifest/exporter
implementation and dummy host-export verification; and (5) independently
sealed DEVELOPMENT/HELD_OUT definitions and final non-authorizing manifest.
No numerical tolerance is needed to close a structural/refusal target; any
numeric target requires a separately documented Grade-A/B/C uncertainty basis.

The proposed zero-cost matrix is ZC-D01 constrained motion, ZC-D02
identical-unit interaction, ZC-D03 occlusion/identity ambiguity, ZC-D04
camera/body ambiguity, ZC-D05 audiovisual event with distractor, and ZC-D06
repeated modal vibration. It uses 12 proposed DEVELOPMENT and six proposed
HELD_OUT sessions; neither set exists, is frozen, or has been accessed.

```text
ZERO_COST_PHYSICAL_V1_DESIGN_COMPLETE=true
DEFERRED_PRECISION_VALIDATION_DOES_NOT_BLOCK_PHYSICAL_V1_CORE=true
PHYSICAL_V1_FREEZE_READY=false
PHYSICAL_PREREGISTRATION_COMPLETE=false
THEORY_SOFTWARE_FROZEN_READY_FOR_PHYSICAL_VALIDATION=false
```

Blockers are R1–R5 identities/specifications/calibration plans, numerical
operating-envelope bounds, truth uncertainty budgets with actual inputs,
target-specific tolerances, actual contamination matrix, and HELD_OUT count/
sealing manifest. The next checkpoint may select/inspect the device and
instruments and bind their local specification/calibration records, but may
not record, Submit, expose, or access held-out evidence.

## Reference-hardware identification review

The local project-record search found no traceable physical unit for R1, R2,
R3, R4, or R5: no manufacturer/model/serial evidence, local manual or
datasheet, calibration record, instrument export, inventory/receipt, or label
photograph. Generic words in design documents do not identify a unit.

| Role | Closure | Exact blocker | Minimum selection/procurement requirement |
|---|---|---|---|
| R1 | IDENTIFICATION_PENDING | No common-trigger unit or path characterization | One identifiable common-edge device that produces visible LED and audio/electrical events with a machine-readable log and verifiable output behavior. |
| R2 | IDENTIFICATION_PENDING | No photogate, encoder, or independent reference unit | A traceable two-point interval reference with documented timebase/detector behavior and a measurable/aligned baseline. |
| R3 | IDENTIFICATION_PENDING | No traceable rigid target/measurement chain | Rigid reference geometry with dimensions, placement, measuring method, and calibration/uncertainty provenance. |
| R4 | IDENTIFICATION_PENDING | No identified balance/scale | Unit identity plus range/resolution, calibration/check, zeroing, and repeated-measurement procedure. |
| R5 | IDENTIFICATION_PENDING | No independent acoustic chain | Unit identity plus documented sample clock, processing state, shared-trigger relationship, and fixed truth-extraction procedure. |

These are functional/provenance requirements, not invented numerical
specifications. No actual R1–R5 uncertainty is known, so every numerical
truth budget and tolerance remains `UNFROZEN_HARDWARE_BLOCKER`. Photogate
passage is not contact-time truth; D02 additionally needs a traceable contact
definition/channel. D04 needs independently established camera and body
motion. D03 needs an evaluator-side identity/visibility mechanism with a
frozen independent annotation protocol.

`PRIMARY_DEVICE_FREEZE_STATUS=PRIMARY_DEVICE_ADMIN_BINDING_REQUIRED`: SM-A426N
is selected from reusable historical P1/P2 evidence, but its current identity,
capabilities, and configuration have not been non-capturingly bound because it
is not connected. The historical configuration is evidence-backed; its live
support matrix is therefore `UNVERIFIED_DEVICE_BLOCKER`, not contradicted.

Metrology readiness is `METROLOGY_BLOCKED` for D01–D06: D01 awaits R1/R2/R3;
D02 awaits a distinct contact-time channel plus R1/R2/R3/R4; D03 awaits its
independent annotation protocol; D04 awaits camera/body-motion reference; D05
awaits R1/R5; and D06 awaits R1/R5. The numerical operating envelope is also
blocked because physical ranges must follow selected references rather than
desired application behavior.

The proposed held-out design is six sessions, one opaque sealed session per
D01–D06 family, with D03/D04 carrying ambiguity conditions and D05/D06
carrying modality/contamination conditions. This is a design count only, not a
frozen or acquired set. Before development exposure, parameter schedules must
be generated from a recorded method, the resulting truth manifest must be
hash-bound and inaccessible, and opening must require separate authorization.

No physical manifest draft is created: binding unresolved names as if they
were instruments would be misleading. A dummy physical evidence export remains
mandatory before future execution, but it cannot be run until an expanded,
instrument-bound physical evidence schema and role-specific exporter contract
exist. Existing v1.7 export evidence does not automatically prove this.

## R1 shared-hardware timing reference identification review

### Result and provenance

This R1-only review searched local project records and user-provided local
attachments for a controller, timing generator, DAQ, oscilloscope/function
generator setup, or comparable unit with traceable identity. The search found
only design requirements and prior instructions, not a manufacturer, exact
model, revision, serial/unit ID, ownership record, local manual/datasheet,
firmware/toolchain record, or calibration evidence for an actual R1 unit.

```text
R1_ACTUAL_UNIT_IDENTIFIED=false
R1_AVAILABILITY=UNKNOWN_BLOCKER_NO_TRACEABLE_LOCAL_UNIT
R1_CLOSURE_STATE=R1_IDENTIFICATION_PENDING
```

Accordingly, no numerical R1 specification is frozen. Timebase identity,
nominal frequency, timer resolution/width, clock tolerance and temperature
dependence, output jitter, output-generation mode, LED response, electrical
path, and event-log format are all `UNKNOWN_BLOCKER`. No generic controller
property or internet recollection is treated as a specification source.

### Required architecture and timing model

The future R1 must use one hardware timing domain. A timer/compare event at
`t0` must produce both a Channel V LED transition and a Channel A externally
inspectable electrical pulse through a deterministic hardware relationship;
unrelated software threads/clocks are not timing truth. The required future
paths are:

```text
Channel V: controller output -> LED driver -> LED -> phone/reference observation
Channel A: controller output -> electrical pulse node -> reference measurement
```

The record must retain separate quantities rather than collapse them:

```text
t_LED         = t0 + delta_LED
t_ELECTRICAL  = t0 + delta_E
t_SOUND_EMIT  = t_ELECTRICAL + delta_transducer
t_MIC         = t_SOUND_EMIT + distance / c + delta_microphone
```

No LED driver, LED, electrical coupling, transducer, or reference apparatus is
identified. Therefore LED-path latency, electrical-path latency, and relative
LED/electrical skew are `UNKNOWN_BLOCKER`; acoustic-emission and microphone
arrival are additionally `CONDITIONAL_ON_R5`. GPIO-to-GPIO characterization
does not establish GPIO-to-optical-LED-onset timing.

### Event logging, calibration, and uncertainty design

The future event record must contain event ordinal, timer tick/hardware
timestamp, channel state, configured pulse duration, and sequence identity.
It is evaluator/admin evidence; it must not be exposed to production.
`R1_TRUTH_LEAKAGE_BLOCKED` is required for future freeze but is not yet an
implemented or tested control.

No calibration apparatus is available in traceable records, so none is
selected. The lowest-complexity *sufficient* future method depends on the
actual equipment: a logic analyzer or equivalent can establish only
GPIO-to-GPIO relationship; actual visual timing requires a photodiode and an
independently timed electrical reference, preferably observed with an
oscilloscope or equivalent synchronized measurement system. A transducer and
microphone path, if used for D05 numeric timing, remains an R5-dependent
calibration problem.

The designed, empty calibration record schema is
`physical_validation_r1_calibration_v1`. It requires instrument/hardware
identity, firmware/toolchain, calibration date, timer/output configuration,
apparatus, raw-evidence hashes, channel offsets, repeatability, uncertainty
components, material environmental conditions, validity interval, invalidation
criteria, operator, and specification provenance. It must be invalidated for
firmware/toolchain, clock/timer configuration, output-circuit, LED, relevant
transducer, or calibration-apparatus changes, and for unexplained drift.

No total uncertainty is combined. The symbolic components
`u_clock`, `u_timer_quantization`, `u_output_jitter`, `u_LED_path`,
`u_electrical_path`, `u_relative_skew`, and `u_reference_detection` are
`UNKNOWN_BLOCKER`; `u_transducer` and `u_propagation` are `CONDITIONAL_ON_R5`.

### Capability derivation and target roles

The minimum requirement follows from the need to discriminate real timing
structure beneath the 30-fps production-video granularity for D01/D05, while
retaining the production timestamp semantics as observations. R1 must therefore
be capable of a repeatable, calibrated reference substantially finer than that
video granularity. This is a qualitative derivation only: no numerical timing
threshold, pass tolerance, or aggregate error budget is frozen.

Because no unit exists, current support is `NOT_SUPPORTED` for PV1-T01,
PV1-T05, PV1-T09, and PV1-T11. After identification and calibration, the
intended classification is: T01 `NUMERIC_TRUTH_SUPPORTED`; T05
`EVENT_REFERENCE_ONLY` (not collision-contact truth); T09 `CONDITIONAL_ON_R5`;
and T11 `CONDITIONAL_ON_R5`.

- D01: R1 provides the hardware LED/event-time reference only; R2 and R3
  remain responsible for interval/velocity and metric geometry truth.
- D02: R1 provides synchronization only unless a separately identified,
  independently calibrated contact sensor defines actual contact time.
- D05: R1 can freeze its common-trigger/electrical path independently; final
  audiovisual truth still requires R5's independent acoustic observation and
  path characterization.

The future host-only archive must retain R1 hardware identity, documentation
source, firmware/source digest, raw calibration evidence, calibration result,
uncertainty record, and trigger/event logs.

### Acquisition priority and remaining state

R1 is the first Physical V1 hardware identification/procurement priority. The
required unit is an identifiable, locally available timing controller with a
documented timer/timebase, two deterministically related hardware outputs,
externally inspectable electrical edges, programmable repeatable pulses,
deterministic event logging, LED and electrical/audio interfaces, and adequate
documentation for calibration/uncertainty analysis. This is a capability and
provenance requirement, not a product selection.

R2-R5, the current SM-A426N administrative binding, target-specific numerical
budgets/tolerances, contamination matrix instantiation, and evidence-export
implementation remain independently blocked. No physical recording, Submit,
physical exposure, campaign execution, or held-out access occurred in this
review.

```text
PHYSICAL_V1_FREEZE_READY=false
PHYSICAL_PREREGISTRATION_COMPLETE=false
THEORY_SOFTWARE_FROZEN_READY_FOR_PHYSICAL_VALIDATION=false
```
