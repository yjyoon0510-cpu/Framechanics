# ADR-TF-002: Typed correlated uncertainty and audited nonlinear propagation

- Status: accepted for the theory/software analytic envelope
- Date: 2026-08-17
- Scope: continuous/discrete uncertainty, local-linearity decisions, profile diagnostics, and lineage-bound Gate 5 execution

## Problem

Marginal standard deviations cannot represent shared calibration or trajectory errors, and a Jacobian covariance can be badly misleading under curvature, boundaries, gauges, regime changes, or discrete identity/model alternatives. A caller-created covariance or sensitivity matrix also cannot establish the provenance of a physical result.

## Decision

Continuous inputs are represented as a typed joint block with an ordered component list, full covariance, units, session/body/event/frame/clock scope, dependency groups, and source lineage nodes. Covariance validation requires finite dimensions, symmetry, and positive semidefiniteness. Blocks cannot be combined as independent when component IDs, dependency groups, or provenance overlap. Discrete hypotheses remain explicit alternatives with declared calibrated-probability or relative-score semantics; they are not collapsed into a covariance.

Before first-order propagation, the forward model is evaluated along full and half covariance-principal standard-deviation directions. The audit records normalized Taylor remainder, forward/backward slope asymmetry, scale sensitivity, and domain/regime crossings against an explicit caller-declared adequacy requirement. An adequate audit permits `J C J^T`. A smooth inadequate audit routes to deterministic spherical-radial cubature. A boundary/domain crossing refuses Gaussian propagation and requires a bounded/truncated/profile model. Seeded Gaussian Monte Carlo is a validation/reference method and refuses rather than silently discarding invalid samples. It does not create empirical coverage claims.

The scalar profile-grid analyzer is conservative: accepted sets reaching a grid or unresolved domain boundary remain unbounded within the examined grid; disconnected sets and regime changes remain multimodal or model-dependent. A bounded interval inside a finite grid is explicitly not proof of global identifiability. Priors, regularization, parameter bounds, and optimizer success never upgrade identifiability.

Gate 5 is the first production lineage binding. Its executor reconstructs the isolated-pair mass-ratio map, Jacobian, covariance ordering, common-mass-scale gauge, and target audit from the exact admitted metric-kinematics artifact. Component dependency IDs must be present in that artifact's lineage. Repeated/shared component dependencies without an admitted joint covariance cause uncertainty refusal. The result node serializes the exact model/version, scope, covariance, linearity audit, propagation, sensitivity derivation, gauge, and target statuses. No arbitrary caller sensitivity/covariance result enters this path.

## Alternatives rejected

- Treating every marginal uncertainty as independent: double-counts shared evidence and creates false precision.
- Always using linear propagation: fails under curvature, boundaries, and regime changes.
- Always using Monte Carlo: wastes mobile compute, does not solve model misspecification or structural non-identifiability, and can conceal invalid-sample truncation.
- A generic unscented transform in this slice: spherical-radial cubature supplies the required deterministic smooth-transform comparison with fewer policy choices; further sigma-point schemes require a demonstrated case.
- Merging discrete alternatives into one mean/covariance: erases topology/model ambiguity and can place the mean in an unsupported state.
- Calling a finite bounded profile globally identifiable: the conclusion would be created by the chosen grid/bounds.

## Validation and limits

Analytic fixtures cover correlated affine propagation, a nonlinear Gaussian square transform, near-singular and indefinite covariance, positive-domain boundaries, flat gauges, bounded local profiles, disconnected modes, and regime changes. Kotlin behavior is compared with `simulation/uncertainty_reference.py` over `testdata/uncertainty/reference_cases_v1.json`, and seeded Monte Carlo is compared with closed-form nonlinear moments. This is `ANALYTICALLY_VERIFIED`/synthetic-reference software evidence only. It does not establish calibrated noise, interval coverage, a physical covariance, global nonlinear uniqueness, or experimental validity. P1–P9 and all retained recordings remain unchanged.
