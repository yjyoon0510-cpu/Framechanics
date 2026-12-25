# ADR-TF-006: Conditional general mechanics without backward event selection

- Status: accepted for bounded analytic/synthetic software envelope
- Date: 2026-08-19
- Physical validation: deferred; no status promotion

## Problem

Gate 5 must infer only mechanical combinations supported conditional on an exact admitted Gate 4 world/event/camera/identity topology. Mechanical convenience must not select, rewrite, or increase the credibility of an upstream event. Rigid impulse, isolation, contact geometry, friction regime, and participant completeness are hypotheses rather than observations.

## Alternatives

1. Select the best Gate 4 event by mechanical fit. Rejected: backward leakage and overconfident topology collapse.
2. Force every change into an isolated pairwise collision. Rejected: external/support effects, missing participants, prolonged contact, deformation, and simultaneous contact are normal alternatives.
3. Emit a conditional mechanics mixture plus an explicit no-model branch. Chosen.

## Decision

`GeneralizedMechanicsEvidenceAdmission` binds SI pre/post state, full ordered covariance, contact/model scope, dependencies, and artifact hash to the exact Gate 4 root and event. `GeneralizedMechanicsInference` always retains `NO_ADMISSIBLE_MECHANICS_MODEL`; other branches remain conditional and use relative scores, not probabilities. Isolation alone authorizes pair balance. Contact-point restitution uses `v + omega cross r`; unresolved geometry, near-zero approach, external/support effects, prolonged duration, deformation, or incomplete participants withhold it. Multi-contact reports body-net combinations and refuses invented pairwise chronology.

Mass ratios retain a common mass/impulse scale gauge. Angular changes without admitted inertia retain an inertia/angular-impulse gauge. Known admitted mass or diagonal inertia may produce corresponding net impulse combinations, but Gate 5 does not manufacture an anchor. Correlated uncertainty is propagated from the full covariance after a local-linearity audit. A structured balance residual can return `MODEL_INADEQUATE` rather than being absorbed as noise.

## Assumptions and limitations

- The current implementation is a small analytic foundation, not a general constrained nonlinear optimizer.
- Contact-point/normal uncertainty is represented; nonzero geometry uncertainty currently causes restitution abstention rather than joint geometry sampling.
- Full inertia tensors, compliant force histories, rolling-force solutions, network-wide ratio propagation, and separable sequential multi-contact inversion remain future work.
- The 30-case independent framework and JVM tests are analytic/synthetic only. They do not establish physical accuracy or calibrated population coverage.

## Required validation

Before physical claims: admitted physical metric/camera/contact evidence, controlled mass/inertia/contact ground truth, uncertainty coverage, model-discrimination and abstention studies, multi-contact experiments, and device-timing validation under the separately preregistered P5 campaign.
