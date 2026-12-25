# Gate 4 validation specification — `framechanics_gate4_event_graph_v1`

## Status and freeze

Frozen on 2026-08-17 before Gate 4 production implementation. This benchmark validates candidate event/contact-graph representation from Gate 3 anonymous-body observations. It does not validate physical contact, collision laws, impulses, mass, friction, restitution, or acoustic inference.

## Operating envelope and inputs

Input is a verified Gate 1 session, verified Gate 2 index, and an integrity-linked Gate 3 anonymous-body product. Gate 4 consumes only the documented image-space body states, visibility, relative identity hypotheses, timing, and camera-motion diagnostics. All score weights are `RELATIVE_SCORE`, not probabilities.

## Registered cases

| ID | Scenario | Required result |
|---|---|---|
| G4-C00 | no bodies | empty graph and `INSUFFICIENT_DATA` diagnostic |
| G4-C01 | smooth isolated body | no event false positive |
| G4-C02 | body-environment abrupt image-space change | interval event with body/environment and external/tracking alternatives; no impulse estimate |
| G4-C03 | two-body near pass / projected crossing with smooth motion | explicit no-contact candidate; no body-body contact favored solely by crossing/overlap |
| G4-C04 | two-body candidate with simultaneous discontinuity | body-body contact, external/common cause, and tracking/camera alternatives retained |
| G4-C05 | temporary occlusion and continuation | occlusion/tracking explanation retained; no contact caused by visibility loss |
| G4-C06 | three-body same-resolution changes | one joint multi-participant event; no fabricated pairwise order |
| G4-C07 | two close event intervals below timing resolution | unresolved simultaneous/order alternatives |
| G4-C08 | one changing body plus camera-model-poor diagnostic | camera-model/tracking alternative retained |
| G4-C09 | fragmented identity alternatives | event graph branches/identifiability propagated; no forced body label |
| G4-C10 | missing/duplicate timing or missing position | explicit refusal/insufficient-data behavior |

## Metrics and pass thresholds

All fixtures must be deterministic and record their seed/configuration. Metrics are evaluated only where their fixture truth makes the corresponding target identifiable.

- Event-interval containment: every identifiable synthetic event reference time lies within the emitted interval; no interval endpoint is narrower than the two supporting observation times.
- Participant-set recall: 1.0 for identifiable C02/C04/C06 fixtures at top-2 relative-score alternatives.
- No-contact specificity: zero contact-only output for C01/C03/C05; C03 must retain `NO_PHYSICAL_CONTACT_SUPPORTED`.
- Simultaneous/order honesty: 1.0 C06/C07 retain joint or unresolved-order representation; zero invented pairwise chronology.
- Occlusion/tracking honesty: 1.0 C05/C08 retain the registered non-contact alternative.
- Identity propagation: 1.0 C09 retains ambiguity and `NOT_IDENTIFIABLE` where body identity is structurally branched.
- Provenance/integrity: all source hashes match; every event references body-state IDs/times and source product ID; source artifacts remain unchanged.
- Determinism: repeated execution yields byte-equivalent semantic products for fixed input/configuration.
- Host resource envelope: 180-frame / 32-body synthetic product completes in <= 2 s and estimated additional working memory <= 16 MiB on the reference host. Device resource claims are deferred to P4.

## Refusal rules

An event time is an interval, never a fabricated exact frame. Image overlap, projected path crossing, temporal proximity, or a visual merge alone cannot establish physical contact. Missing state support returns `INSUFFICIENT_DATA`; structurally ambiguous participant/identity/order cases return `NOT_IDENTIFIABLE`. Gate 4 scores are never serialized as calibrated probabilities.

Audit correction: ambiguity in Gate 3 global identity-topology alternatives forces every affected Gate 4 proposal to remain `NOT_IDENTIFIABLE`, even if an individual segment label appears identifiable. Gate 4 schema `2.0.0` now serializes every retained topology, topology-local body mapping, supporting observations, relative-weight semantics, pruning provenance, dependency groups, and topology-specific event participants. This closes the representation gap but does not validate tracking identity or physical contact.

## Separate theory-first generalized profile

The 2026-08-19 `org.framechanics.generalized_event_cause_mixture` `1.0.0` profile consumes the later world-state mixture and has its own 30-case analytic/synthetic manifest in `testdata/gate4_generalized/`. It extends representation and software coverage; it does not replace, weaken, reinterpret, or retroactively change any criterion or threshold frozen above for `framechanics_gate4_event_graph_v1`. The legacy benchmark and physical P4 status remain unchanged.

## Deferred physical validation

Physical validation is P4 in `docs/DEFERRED_PHYSICAL_VALIDATION.md`. It is mandatory before a physical-device or experimental Gate 4 claim, but absence does not block software/reference development.
