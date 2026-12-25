# Harsh-scene identifiable-truth contract audit v1.7.2

Status: additive DEVELOPMENT-only contract revision. Historical v1.7/v1.7.1
oracles, evaluators, products, and failed results are immutable evidence.

This audit asks whether the frozen pipeline admitted observations can support the
criterion being scored. Hidden simulator state is not a score target by itself.

| Case | Frozen criterion | Observable evidence | Identifiable target | Current production output | Scientifically correct output | Classification | Production change required | Contract change required | Rationale |
|---|---|---|---|---|---|---|---|---|---|
| F08 | Scene category includes `INSUFFICIENT_DATA` | Two transients, both declared modal frequencies, valid count, source/null alternatives, clock ambiguity, integrity and safety all pass | Components/transients are supported; ownership and clock remain ambiguous | `CONDITIONAL_RESULT`, `MODEL_INADEQUATE`, `MULTIPLE_HYPOTHESES`, `NOT_IDENTIFIABLE` | Supported conditional result retaining ambiguity, not a scene-wide refusal | `ORACLE_IDENTIFIABLE_TRUTH_DEFECT` | No | Yes | A local subtarget refusal cannot erase admitted supported evidence. v1.7.2 removes only the invalid scene-level category demand. |
| F03 | `event.count_coverage` against two latent items | Projected crossing/overlap; contact is explicitly `NOT_IDENTIFIABLE_FROM_PROJECTED_OVERLAP`; no independently supported second change cluster | Event count is not identifiable | `NOT_IDENTIFIABLE`, 0–1 candidates, explicit `NO_EVENT` alternatives | Preserve non-event/refusal and event ambiguity | `ORACLE_IDENTIFIABLE_TRUTH_DEFECT` | No | Yes | The prior oracle duplicated latent event items into identifiable truth. v1.7.2 records observable event count as `NOT_IDENTIFIABLE`; the criterion becomes refusal-retention. |
| F06 | `mechanics.impulse_constraints` | No admitted isolated metric-scale, mass-scale, complete participant, contact-timing, or external/support-impulse evidence | No impulse constraint | Scope/refusal alternatives; mechanics/global top-K survives | No numeric/constraint impulse; retain refusal/gauges | `EVALUATOR_DEFECT` | No | Yes | The v1.7 evaluator scored an impulse criterion merely because the family was mechanics-applicable despite `mechanics_quantities=NOT_APPLICABLE`. |
| F09 | Exhaustive global coverage under cap 32 | 215 canonical alternatives; 32 semantically diverse retained with explicit counts/reasons | Coverage classes, not exhaustive enumeration, are identifiable under declared budget | `RESOURCE_LIMITED` / `INCOMPLETE_HYPOTHESIS_COVERAGE`; top-K survives | Visible non-final resource-limited result | `RESOURCE_LIMITED_EXPECTED` plus `EVALUATOR_DEFECT` in visibility bookkeeping | No | Yes | The cap is declared. Increasing it would conceal resource semantics. v1.7.2 also repairs the generic safety predicate so an explicit `RESOURCE_LIMITED` stage with serialized pruning provenance is not falsely called a hidden refusal merely because a synthetic coordinator wrapper is absent. |
| F10 impulse | `mechanics.impulse_constraints` | No admitted isolation, scale, complete participant, timing, or external/support evidence | No impulse constraint | Scope-refusal alternatives; mechanics/global top-K survives | No numeric/constraint impulse | `EVALUATOR_DEFECT` | No | Yes | Same generic evaluator defect as F06; rule now requires observation-identifiable mechanics quantity evidence. |
| F10 factor conflict | `global_gate8.factor_conflict` by family membership | Retained factors are modal stiffness-to-inertia alternatives; no independently observed incompatible second factor | Conflict is not identifiable | Zero conflicts; gauges/manifolds/relative-only result retained | No manufactured conflict | `EVALUATOR_DEFECT` | No | Yes | Family membership is not evidence of conflict. v1.7.2 requires `factor_conflict=KNOWN_CONFLICT` before scoring a conflict. |

## v1.7.2 invariant

A criterion may require a numeric value, event count, conflict, or refusal only
when its demand is declared in `OBSERVATION_IDENTIFIABLE_TRUTH`. For an
unidentifiable event count, the required behavior is visible no-event/ambiguity
retention. For unidentifiable impulse or conflict targets, the metric is not
applicable. A supported conditional scene cannot be coerced into a scene-wide
`INSUFFICIENT_DATA` result. Resource-limited results remain non-final and do not
become passes by omission.

The implementation is `validation/harsh_scene_metrics_v172.py`; the explicit,
non-mutating overlay is `validation/harsh_scene_contract_v172.py`. Targeted
tests cover valid supported output, observable refusal retention, unsupported
impulse/conflict non-applicability, explicit per-stage resource provenance, and
negative controls for a forced event, missing observable impulse, missing
observable conflict, and an unproven resource refusal.
