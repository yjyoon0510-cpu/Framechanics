# Event and contact model

## Fundamental representation

## Gate 4 concrete boundary

The superseding theory-first input boundary is `org.framechanics.world_state_to_event_handoff` version `1.0.0`, admitted by `WorldStateEventInputAdmission`. Admission verifies the exact world-state lineage node and digest and preserves every camera-conditioned world alternative, identity topology, count alternative, nuisance assignment, covariance/dependency group, visibility/depth state, timing/exposure/readout state, and relative-score semantic. The legacy Gate 3 analyzer remains regression infrastructure; it is not used to flatten this new mixture.

The generalized theory-first output is `org.framechanics.generalized_event_cause_mixture` version `1.0.0`. It is conditional on each world/camera/topology/count hypothesis and separates change evidence, event presence, participants, causes, ordering, duration, and model adequacy. Every interval retains `NO_EVENT`; projected merge/split and occlusion are explicitly nonphysical evidence. Motion changes are normalized by the admitted covariance and irregular timing, and event windows are expanded by available exposure/readout support. Hidden participants and anonymous environment/support participants are first-class alternatives. All scores are relative, not probabilities, and all physical causes remain candidates.

`org.framechanics.generalized_event_to_mechanics_handoff` version `1.0.0` is the strict Gate 5 boundary. Its current records conservatively refuse mechanics because event isolation, complete participants, metric scale, and interaction geometry are not established. See `ADR-TF-005`.

Gate 5 may add a conditional mechanics branch only through typed evidence bound to one exact world/event/camera/topology tuple. It never turns projected overlap into a contact normal or chooses an event based on fit. `NO_ADMISSIBLE_MECHANICS_MODEL`, external/support, missing-participant, unresolved-geometry, prolonged/deforming, regime, and simultaneous-contact alternatives remain discrete. A simultaneous contact graph currently exposes only participant body-net impulse combinations; individual impulses and pairwise chronology remain `NOT_IDENTIFIABLE` unless separability is independently established. See `ADR-TF-006`.

Gate 4 implements `org.framechanics.event_contact_graph` version `1.0.0` as a conservative image-space candidate hypergraph. It consumes integrity-linked Gate 3 anonymous body states and emits PTS intervals, supporting body-state references, participant alternatives, relative-score cause alternatives, unestablished candidate contact hyperedges, ordering status, and inherited identifiability. The implemented causes are no-contact near pass, body-environment candidate, body-body candidate, joint multi-body candidate, occlusion/tracking artifact, camera-model error, external/common cause, and unresolved.

State discontinuity and visibility transitions may propose an event interval; projected overlap/crossing alone can only generate `NO_PHYSICAL_CONTACT_SUPPORTED`. Every contact hyperedge has `isPhysicalContactEstablished=false` and contains no normal, impulse, friction, restitution, mass, or mechanics field. Three-or-more temporally clustered changes remain a joint event with unresolved order rather than a fabricated pairwise chronology. All weights are `RELATIVE_SCORE`, never probabilities. The frozen software benchmark is `framechanics_gate4_event_graph_v1` in `docs/GATE4_VALIDATION_SPEC.md`; physical testing is deferred as P4 in `docs/DEFERRED_PHYSICAL_VALIDATION.md`.

An event is a time-localized hypothesis that one or more physical or nuisance processes explain changes in observations/state. A contact is a candidate physical interaction within an event. Event detection and contact-model selection are distinct: a visual discontinuity or acoustic transient may support an event while the physical cause remains unresolved.

The event/contact representation is a time-dependent probabilistic hypergraph:

- body and environment hypotheses are participant nodes;
- an event node has a time interval/distribution, candidate causes, and partial-order relations;
- each contact hyperedge links one or more participants to a contact geometry and impulse model;
- assignments, participant sets, contact count, and ordering may differ across weighted graph hypotheses;
- arbitrary numbers of bodies, contacts, and distractors are supported.

An event may contain no confirmed contact—for example a tracking discontinuity or audio false positive. A contact may be body–body, body–environment, or unresolved among alternatives.

## Time and state boundaries

Contact time is represented as a distribution or interval in session time, derived from exposure intervals, variable frame timestamps, audio onset/propagation, sensor timing, and clock uncertainty. A single frame index is not an event time unless its exposure/readout interval and other evidence justify that precision.

Pre- and post-event states are trajectory distributions evaluated over windows chosen outside the possible contact interval. Their uncertainty includes localization, camera/geometry, clock, model fit, and differentiation. If neighboring events overlap these windows, joint inference or an unresolved sequence is required.

Two events are order-resolved only if the posterior probability of their order meets a pre-registered criterion and is robust to timing/calibration alternatives. If their separation is at or below effective timing resolution, the graph retains a simultaneous/joint hypothesis and any plausible partial orders.

## Impulse mechanics

For body `i` across an event interval `[t-, t+]`, the translational balance is conceptually

```text
m_i (v_i+ - v_i-)
  = sum_c J_ic + J_i,external + integral_(t- to t+) F_i,resolved(t) dt + delta_i,model.
```

`J_ic` is the impulse on body `i` due to contact `c`; paired internal impulses are equal and opposite only within a candidate contact model and common frame. `J_i,external` includes unresolved support, active agents, hidden contacts, drag over non-negligible intervals, or other non-isolated effects. `delta_i,model` represents discrepancy and cannot be silently set to zero.

Angular balance about the center of mass is

```text
L_i+ - L_i-
  = sum_c (r_ic - x_i) cross J_ic
    + sum_c K_ic
    + K_i,external
    + deltaL_i,model,
```

with `L = I omega` only in the appropriate body/world representation and with inertia/orientation uncertainty. `K_ic` allows contact couples not represented by a point-force lever arm. Unobserved rotation is marginalized or marked non-identifiable, never fixed to zero merely for solvability.

## Contact components

Given an uncertain unit normal `n_c`, an impulse can be decomposed as

```text
J_c = J_n n_c + J_t,
J_t dot n_c = 0,
J_n >= 0
```

for a unilateral compressive rigid-contact candidate. The sign and constraint depend on the documented participant/normal convention.

- **Normal impulse:** inferred with contact normal uncertainty; nonpenetration/complementarity may constrain it in a rigid model.
- **Tangential impulse:** vector in the contact tangent space; it can change translation and rotation.
- **Friction:** candidate regimes include stick, slip, rolling, or unresolved. A Coulomb bound `||J_t|| <= mu J_n` may identify only a lower bound on `mu` during stick; equality is not imposed unless slip direction/regime is supported.
- **Restitution:** for a resolved, closing rigid contact, event-specific normal restitution may use `e = -v_rel,n+ / v_rel,n-`, where relative velocity is evaluated at the contact points and includes translation, rotation, and surface motion. It is not meaningful when the denominator is near zero, normal/contact time is unresolved, contact is prolonged/multiple, or relative contact-point velocity is not observable. It is not automatically a persistent body-pair constant.
- **Rotation/angular impulse:** lever arms, orientation, inertia, and angular velocity are included when observed or constrained; otherwise corresponding quantities remain uncertain/non-identifiable.
- **Deformation/unmodeled energy:** compliance, plasticity, sound, heat, fracture, and unresolved internal modes may absorb/store energy. A discrepancy or compliant model competes with ideal rigid restitution; kinetic energy is not forced to balance.
- **External impulse:** explicitly competes with an isolated-system explanation. Momentum conservation is a diagnostic conditional on participant completeness and negligible external impulse.

## Participants and simultaneous contacts

Each event carries alternative participant sets such as:

```text
{body_001, body_002}
{body_001, environment_surface_003}
{body_001, body_002, body_003}
{body_001, unresolved_external_agent}
{no_physical_contact; tracking_or_audio_artifact}
```

Probabilities are supplied only if the inference scores are calibrated; otherwise they remain named relative scores. Event-specific estimates are mixtures over material participant uncertainty.

Simultaneous multi-contact is solved as a coupled event when feasible because impulses, constraints, and body states interact. Pairwise decomposition is permitted only as a tested approximation whose ordering is resolved at available time resolution and whose omitted coupling is negligible for the reported quantities. Otherwise order and individual contact impulses may be `NOT_IDENTIFIABLE`, while net momentum change or an event interval may remain constrained.

## Special cases emerge from the general model

| Familiar case | General-model restriction, inferred rather than selected by user |
|---|---|
| 1D collision | Two participant hypotheses; velocities and contact normal constrained to one axis; rotation/tangential impulse negligible with supporting evidence; external impulse/discrepancy small. |
| 2D collision | Motion and contact geometry supported on a plane; impulses resolved in that plane; out-of-plane alternatives tested or explicitly conditioned away. |
| Glancing collision | Nonzero tangential relative motion/lever arms; normal plus tangential/angular impulse model preferred to a normal-only alternative. |
| Bounce | One body plus an environment surface, with a supported contact normal and pre/post relative normal velocity. Surface motion/compliance may remain latent. |
| Sequential collision | Multiple event nodes with timing evidence sufficient to resolve order and fit intermediate states. |
| Multi-body collision | One event hypergraph with three or more body/environment participants and coupled contacts; pairwise chronology is not invented. |

## Evidence that distinguishes event models

| Evidence | Supports or challenges | Important confounders |
|---|---|---|
| Trajectory change with uncertainty | Impulse time, participants, external forcing | Camera motion, blur, occlusion, tracking swap, smooth force |
| Relative geometry/contact gap | Contact feasibility, normal, participant pair | Monocular depth, segmentation error, deformation, rolling shutter |
| Rotation/orientation change | Tangential impulse, lever arm, torque | Texture symmetry, view change, unobserved axis |
| Multiple bodies changing state within one timing interval | Joint contact or common external event | Timing jitter, hidden participant, identity error |
| Repeated pre/post behavior | Persistent parameters or event family | Changed contact point/surface state/velocity, selection bias |
| Acoustic transient/ringdown | Candidate excitation time and vibrating sources | Speech, clap, room/support modes, propagation, AGC |
| IMU/camera motion | Camera shake or device contact | Clock offset, sensor bias, rolling shutter |
| Momentum/energy residual patterns | Missing external impulse, rotation, deformation, wrong participants/model | Scale/calibration and trajectory uncertainty |
| Held-out post-event prediction | Dynamic model adequacy | Overfitting, correlated holdout, wrong identity |

Model comparison uses observation likelihood/predictive performance, complexity/prior sensitivity, residual structure, and physical feasibility. Conservation cannot be enforced by changing mass or deleting uncertainty. If models are statistically indistinguishable, the result reports the shared constrained quantities and unresolved alternatives.

## Identifiability and failure cases

- Net impulse divided by mass may be observable as velocity change while mass and impulse are jointly scale-ambiguous.
- Individual simultaneous impulses can be non-unique even when total impulse on a body is constrained.
- Restitution is undefined or unstable for near-zero approach velocity and model-dependent for prolonged/compliant/multi-contact events.
- A friction coefficient may be bounded rather than identified when no slip transition is observed.
- Contact point and tangential impulse can trade off in angular balance.
- Participant and order ambiguity propagates to mass ratio, restitution, friction, and energy results.
- When camera/scale/trajectory uncertainty overwhelms state change, report `INSUFFICIENT_DATA`, not a zero impulse.

## Research required before implementation

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| Which multi-contact formulations remain physically consistent and numerically stable with interval-censored mobile observations? | Rigid simultaneous impact can be non-unique and law-dependent. | Primary contact-mechanics/nonsmooth dynamics literature plus analytic benchmarks. | G5 candidate contact laws and solver. |
| Which event-time and change-point methods preserve exposure/timestamp uncertainty and correlated trajectories? | Exact-frame event assignment biases pre/post state. | Primary statistical change-point/state-space research and simulation. | G4 event interval estimator. |
| Under what evidence can Coulomb friction or restitution be identified from video with uncertain contact normals and rotation? | Naive formulas overclaim parameters. | Primary system-identification/contact research and controlled experiments. | G5 reporting gates. |
| How should competing external-impulse, compliant-contact, and tracking-failure models be parameterized without making them unfalsifiably flexible? | An overly broad discrepancy can explain everything. | Primary robust model-discrepancy/model-selection literature and pre-registered tests. | G4/G5 candidate-model design. |
