# Physical Validation V1 zero-additional-cost policy

## Status and product boundary

`physical_validation_zero_cost_policy_v1` is an administrative design policy.
It creates no recording, production Submit, exposure, session, held-out access,
or execution authorization.

```text
PHYSICAL_VALIDATION_COST_POLICY=ZERO_ADDITIONAL_HARDWARE_COST
SPECIALIZED_REFERENCE_HARDWARE_REQUIRED=false
PURCHASED_VALIDATION_EQUIPMENT_REQUIRED=false
PRODUCTION_RUNTIME_REQUIREMENT=SUPPORTED_COMMODITY_CELLPHONE_ONLY
```

Physical V1 core requires an ordinary supported cellphone. It may use ordinary
objects already available to the operator, but neither the product nor core
validation requires the purchase of laboratory hardware. A missing precision
reference narrows a claim; it never licenses invented ground truth, tolerance,
or numerical accuracy.

`ENHANCED_METROLOGY_VALIDATION` is a future optional layer for claims needing
calibrated external timing, trajectory, mass, acoustic, or inertial references.
It is not a prerequisite for normal product operation or Physical V1 core.

## Evidence grades and scoring

| Grade | Evidence | Permitted scoring |
|---|---|---|
| A | Independently known structural truth, such as a defensibly identical-unit count ratio | Exact structural relation, inclusion, direction, or ratio relation; no semantic mass prior |
| B | Ordinary measured truth with a documented method and uncertainty, such as a ruler, standard-size paper, or measured tile | Numerical scoring only if the particular measurement uncertainty supports it |
| C | Frozen evaluator-side independent reference estimate, such as separately implemented modal extraction | Numerical consistency/stability and interval agreement; not metrological traceability |
| D | Qualitative or ordinal truth, such as stationary/moving, before/after, or visible/occluded | Ordering, direction, existence, alternatives, and consistency |
| E | No independent truth | Identifiability, invariant, contamination, and refusal behavior only |

Evaluator artifacts, ordinary measurements, annotations, count constructions,
and reference estimates remain outside production-facing paths and metadata.
Numerical errors are permitted only for Grade A/B/C claims whose stated
uncertainty model supports that metric. Otherwise score structure, inclusion,
ordering, alternatives, invariants, or a preregistered valid refusal.

## Target claim table

| Target | Physical V1 modes | Grade | Core metric | Precision boundary | Core required |
|---|---|---|---|---|---|
| PV1-T01 timestamp integrity | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; `ZERO_COST_REFUSAL_VALIDATABLE`; external accuracy deferred | D/E | PTS monotonicity, ordering, gaps/resets, decoded/metadata consistency, no nominal-FPS substitution | Absolute external/sub-ms accuracy is `DEFERRED_PRECISION_VALIDATION` | yes |
| PV1-T02 trajectory/geometry | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; conditional Grade-B numerical anchor | B/D/E | stationary, straight/reversal/order/path constraint; relative geometry; optional ordinary measured anchor | Calibrated metric trajectory accuracy deferred | yes |
| PV1-T03 occlusion/reconnection | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; `ZERO_COST_REFUSAL_VALIDATABLE` | D/E | retained identity alternatives, reconnection coverage, ambiguity/refusal | No precision claim | yes |
| PV1-T04 camera/body ambiguity | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; `ZERO_COST_REFUSAL_VALIDATABLE` | D/E | alternative set, conditional inference, no false certainty | Camera-motion metrology deferred | yes |
| PV1-T05 event/contact timing | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; `ZERO_COST_REFUSAL_VALIDATABLE` | D/E | event existence, ordering, coarse interval, participant alternatives | Exact external-clock contact time deferred | yes |
| PV1-T06 relative velocity | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; conditional Grade-B numerical anchor | B/D/E | stationary/moving, faster/slower, pre/post ordering, equal-distance/equal-time relation | Metric velocity accuracy deferred | yes |
| PV1-T07 mechanics | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; `ZERO_COST_REFUSAL_VALIDATABLE` | A/D/E | direction/ratio-compatible relationships, external-force alternatives, constrained-quantity validity | Quantified conservation/contact error deferred | yes |
| PV1-T08 mass ratio | `ZERO_COST_NUMERICALLY_VALIDATABLE` only for defensible identical-unit count constructions; structural/refusal otherwise | A/E | 1:1 or 1:2 count relation, manifold/refusal | Arbitrary ratio and absolute mass deferred | yes |
| PV1-T09 acoustic association | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; `ZERO_COST_REFUSAL_VALIDATABLE` | D/E | one/many/null association, contamination alternatives, no nearest-neighbor causation | Emission-time accuracy deferred | yes |
| PV1-T10 modal frequency | `ZERO_COST_NUMERICALLY_VALIDATABLE` as Grade-C independent-reference consistency; structural stability also valid | C/D | repeated frequency consistency, interval agreement, cross-modal consistency | Metrological frequency traceability deferred | yes |
| PV1-T11 audiovisual association | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; `ZERO_COST_REFUSAL_VALIDATABLE` | D/E | association set, null/ambiguous alternative, coarse ordering | Sub-frame/sub-ms absolute AV accuracy deferred | yes |
| PV1-T12 IMU association | `ZERO_COST_STRUCTURALLY_VALIDATABLE` conditional on live phone metadata; refusal valid when absent/ambiguous | D/E | presence, monotonicity, clock-domain association/null handling | Calibrated inertial accuracy deferred | yes |
| PV1-T13 shared-body/cross-gate | `ZERO_COST_STRUCTURALLY_VALIDATABLE`; `ZERO_COST_REFUSAL_VALIDATABLE` | D/E | evaluator-side identity continuity, compatible shared-body alternatives, withholding | Numerical global-parameter accuracy deferred | yes |
| PV1-T14 absolute mass/material | `NOT_VALIDATABLE_UNDER_CURRENT_PRODUCTION_CONTRACT` | E | withholding only | Requires later contract/model and independent anchors | no |
| PV1-T15 camera covariance refusal | `ZERO_COST_REFUSAL_VALIDATABLE` | E | required `NUMERIC_CAMERA_COVARIANCE_NOT_ADMISSIBLE_WITH_CURRENT_RAW_EVIDENCE` behavior | No numeric covariance target | yes |

An apparently identical object is not automatically equal mass. Grade-A ratio
truth is allowed only when the evaluator records a defensible identical-unit or
same-standardized-component construction. Similarity alone becomes Grade E.

## Physical V1 core scene matrix

The proposed, unfrozen zero-cost matrix retains six orthogonal families and at
most one essential adverse/control variant per family.

| ID | Title | Essential variants | Target coverage |
|---|---|---|---|
| ZC-D01 | Static and constrained straight-line motion | ordinary-anchor absent/unknown control | T01, T02, T06, T12, T15 |
| ZC-D02 | Defensible identical-unit interaction | 1:1 versus count-based 1:2, or missing-defensibility control | T05, T07, T08, T13, T15 |
| ZC-D03 | Occlusion and identity ambiguity | continuous path versus deliberately ambiguous occlusion | T03, T05, T13 |
| ZC-D04 | Camera/body-motion alternatives | phone-static/body-moving versus phone-moving/body-static/low-information case | T02, T04, T12, T15 |
| ZC-D05 | Natural audiovisual event with distractor | plausible event versus extra sound/no true event | T05, T09, T11 |
| ZC-D06 | Repeated ordinary-object vibration | repeated excitation versus support/noise contamination | T09, T10, T11 |

The proposed DEVELOPMENT count is 12 opaque sessions: one core and one
essential adverse/control session for each family. The proposed HELD_OUT count
is six opaque sessions, one per family. Both counts are design inputs only;
they require later independent sealing and authorization. The held-out design
varies ordinary geometry/object arrangement, nuisance sound, camera/body motion,
occlusion, and modal setup without purchased equipment.

## Claim and evidence safeguards

- Timestamp validation establishes internal media/sensor consistency only. It
  does not establish external-clock accuracy.
- Geometry distinguishes relative constraints from metric geometry with an
  explicitly documented allowed ordinary anchor. Tiles are measured, never
  assumed.
- Velocity separates ordinal/relative relations from metric velocity. A metric
  error exists only where Grade-B uncertainty supports it.
- Event/contact scoring never equates a visible cue or trigger with physical
  contact time.
- Audio/AV scoring preserves one/many/null alternatives and contamination;
  neither claims calibrated emission or absolute AV timing.
- Modal evaluation uses a separately implemented, frozen evaluator-side method
  over preserved raw evidence. Its output is an `INDEPENDENT_REFERENCE_ESTIMATE`,
  not automatic ground truth.
- Discrete hypotheses pass when truth is represented or ambiguity/refusal is
  scientifically warranted; top-1 selection is never required for an
  unidentifiable case.
- Real-world metamorphics may rename opaque evaluator provenance/identity but
  may not alter raw evidence in a way that changes the phenomenon.

## Core readiness and evidence requirements

R1/R2 are `DEFERRED_PRECISION_VALIDATION`; R3/R4/R5 have
`ZERO_COST_SUBSTITUTE_AVAILABLE` dispositions. They are not Physical V1 core
freeze blockers. Their historical requirements remain in the instrument
registry for optional enhanced metrology.

Core readiness still requires: live non-capturing SM-A426N administrative
binding; final scene/setup and target-score table freeze; contamination matrix
covering ordinary anchors, count truth, annotations, filenames, session titles,
and evaluator signal analysis; a physical evidence manifest/exporter; a dummy
host-export verification; and independent DEVELOPMENT/HELD_OUT sealing.

The future archive still preserves original phone recording, sensor metadata,
ordinary measurement records, evaluator annotations/references, run state,
terminal report, source/APK bindings, evaluator result, and host hash manifest.
No validation-only external device becomes a product runtime dependency.

```text
DEFERRED_PRECISION_VALIDATION_DOES_NOT_BLOCK_PHYSICAL_V1_CORE=true
PHYSICAL_V1_FREEZE_READY=false
PHYSICAL_PREREGISTRATION_COMPLETE=false
THEORY_SOFTWARE_FROZEN_READY_FOR_PHYSICAL_VALIDATION=false
```
