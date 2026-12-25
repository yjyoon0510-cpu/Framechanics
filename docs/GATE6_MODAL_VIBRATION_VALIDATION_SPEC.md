# Generalized Gate 6 modal/vibration validation specification

Frozen criteria: `framechanics_generalized_modal_vibration_v1`, preregistered 2026-08-21 before production modal results were accepted. This is an analytic/synthetic software envelope only. It grants no physical or experimental validation status and does not authorize material-property or mass inference.

## Scientific boundary and forward model

An acoustic spectral component, visual oscillation, event-associated transient, repeatable frequency, and structural mode are distinct hypotheses. Event participation never implies body-mode ownership. The conditional finite-dimensional forward model is `M q_ddot(t) + C q_dot(t) + K q(t) = B u(t)` with `K phi_j = omega_j^2 M phi_j` only for an admitted local linear free-mode hypothesis. Continuum alternatives use `rho u_ddot = div(sigma) + f`, with constitutive law, partial geometry, and boundary state kept separate.

The visual measurement operator includes projection, camera/body/world alternatives, feature sampling, localization covariance, exposure integration, rolling readout, sampling/aliasing, quantization/compression, and an arbitrary mode-shape amplitude/sign/phase gauge. The acoustic operator retains excitation, body/support/room/device mixture, microphone/processing, component-count, damping-adequacy, and timing dependencies. Missing visible vibration is not evidence of no vibration.

## Input and output invariants

- Inputs are the exact generalized audiovisual-to-modal handoff plus admitted visual-vibration, partial-geometry, and boundary/support artifacts. Physical-purpose admission requires pre-existing physical lineage; caller labels and synthetic artifacts cannot establish physical evidence.
- Visual observations are scoped to exact session, body candidates, identity topology, camera hypothesis, coordinate frame, PTS clock, exposure/readout, feature observations, and covariance. Rigid translation/rotation, deformation, camera residual, tracking artifact, background, multi-body motion, and inadequacy remain alternatives.
- Geometry distinguishes metric anchored, relative-only, scale-free, partial, and unavailable evidence. A monocular silhouette cannot manufacture metric dimensions or full 3-D geometry.
- Boundary conditions include free, clamped-like, simply-supported-like, elastic/point/distributed/contact support, body-body/body-support coupled, unknown, and time-varying alternatives. A stationary feature is not a clamped boundary.
- The modal mixture preserves body/support/coupled/room-device/unresolved/no-mode ownership; generic/SDOF/MDOF/string/beam/plate/shell/coupled/nonlinear/inadequate families; free/forced/time-varying/nonlinear response; harmonic and coincidental alternatives; count/index alternatives; gauges; covariance/dependencies; relative-score semantics; pruning provenance; and exact lineage.
- Outputs may contain frequency, admitted damping candidates, projected mode-shape evidence, and model-conditioned stiffness-to-mass or continuum-combination constraints. They contain no semantic material label and no final mass, density, modulus, stiffness, energy, force, or calibrated displacement.

## Preregistered cases and metrics

`testdata/gate6_modal/modal_cases_v1.json` freezes 30 cases: clean/unknown/one-known-parameter SDOF; separated and nearly-degenerate modes; equal-frequency distinguishable shapes; acoustic-only, visual-only, matched and coincidental frequencies; harmonic confusion; body/support and coupled modes; changing/unknown boundary; metric/relative/unanchored geometry; beam/plate and continuum gauge; unknown mode index; sparse/nodal shape sampling; exposure attenuation; camera contamination; continued forcing; nonlinear/time-varying response; and deliberate model inadequacy.

Metrics are modal-frequency error and interval coverage; damping coverage where admitted; projected mode-shape similarity after optimal sign/phase/scale gauge; identifiable top-1 and top-K owner association; body/support ambiguity retention; mode-count/index and boundary-hypothesis coverage; identifiable-combination interval coverage; false material and mass inference counts; false-confidence collapse; pruning loss; runtime; and peak memory. Correct ambiguity or refusal is not penalized as classification failure. Finite seeded studies are diagnostics, not population calibration.

## Freeze requirements

Freeze requires all invariants above, all sixteen bypass routes refusing, the independent 30-case reference and uncertainty/false-confidence studies passing, deterministic bounded resources, full JVM/Python/reference/APK/lint success, no recording inspection or physical tuning, and no physical status promotion. Acceptance criteria cannot be weakened after observing results.

## Frozen analytic/synthetic result — 2026-08-21

All 30 preregistered cases pass. Frequency/interval/damping, gauge-aware shape, identifiable owner top-1/top-K, ambiguity/count/index/boundary, and identifiable-combination metrics are `1.0`; false material inference, false mass inference, false-confidence collapse, and pruning loss are `0`. The finite seeded diagnostic reports mean frequency error `0.0185055 Hz`, empirical sigma `0.811253 Hz`, and nominal-95 interval inclusion `0.94`, without a population-calibration claim. One measured independent-reference run took about `0.0223 s` and used `125,418` peak traced bytes.

Final verification is 381 JVM tests in 74 suites, 15 standalone references, 41 Python validation tests, both debug APKs, and lint with zero errors/26 existing warnings. No device or recording was inspected and no physical/experimental status changed. The declared modal/vibration software envelope is frozen; physical mode/owner accuracy, device uncertainty calibration, and real-world resource behavior remain deferred.
