# Gate 5 validation specification — `framechanics_gate5_general_mechanics_v1`

Frozen on 2026-08-17 before Gate 5 implementation. Gate 5 is a model-conditioned mechanics layer; it does not make metric claims from uncalibrated Gate 3 image coordinates.

| ID | Synthetic/analytic case | Required outcome |
|---|---|---|
| G5-C01 | isolated two-body one-axis impulsive exchange with known masses | recover mass ratio; both absolute masses `NOT_IDENTIFIABLE` under common scaling |
| G5-C02 | same exchange with injected external impulse | retain external-impulse model; do not force isolated conservation or report ratio |
| G5-C03 | one body/environment velocity change, unknown mass | report acceleration/impulse-per-mass combination only |
| G5-C04 | near-zero approach speed | restitution `NOT_IDENTIFIABLE` |
| G5-C05 | unobserved rotation | no zero angular velocity/torque assumption; rotational outputs `NOT_IDENTIFIABLE` |
| G5-C06 | simultaneous three-body impulse | retain joint net constraints; no unique pairwise impulse chronology |
| G5-C07 | missing metric scale or timing | refuse metric mechanics with `INSUFFICIENT_DATA` |

Acceptance: analytic conservation and scale-symmetry checks pass exactly in declared SI test inputs; every non-isolated/unobserved case retains the specified competing model/refusal; dimension tags prevent pixel/metre or microsecond/second mixing; deterministic reference fixtures agree with production on the reportable combination/status. For an isolated scalar ratio, the lineage executor now consumes either a validated full pre/post velocity covariance or distinct declared component dependencies, audits the exact nonlinear ratio transform under an explicit adequacy requirement, and serializes the chosen first-order/cubature/refusal result with its common-scale gauge analysis. Same declared uncertainty dependency group without joint covariance causes interval abstention rather than an independence assumption. Analytic/seeded-reference moment agreement is checked separately; it is not a calibrated-coverage claim. This still does not cover camera, identity, contact-model, or unrecorded correlated-error uncertainty. Physical validation is P5 in `docs/DEFERRED_PHYSICAL_VALIDATION.md`.

Production admission revision: accepted Gate 5 results must be computed by the lineage executor from a specific Gate 4 event/topology plus admitted metric-kinematics, metric-scale, camera-calibration, clock-relation, and contact/isolation evidence artifacts. `metricScaleEstablished`, isolated-contact, resolved-contact, and similar booleans remain reference-function inputs only; they cannot create a persisted accepted result. Ambiguous identity/contact, missing or mismatched calibration, unresolved support/additional contact/external impulse, or synthetic evidence requested as physical produces refusal or a conditional model result.

Audit correction: the scalar path must admit every declared participant with a unique nonblank body ID and finite pre/post metric velocity. A missing/nonfinite participant refuses the whole observation; it cannot be dropped so that a three-body event becomes an apparent isolated pair. Numerically negligible denominators and nonfinite ratios also refuse.

Normal restitution is defined from relative normal velocity at the contact points. A unit normal plus center-of-mass velocities and a Boolean regime flag are insufficient when rotation/lever arms may contribute; version 1 now requires explicit resolved pre/post contact-point normal velocities or returns `NOT_IDENTIFIABLE`.

Every emitted mass ratio retains explicit numerator and denominator anonymous-body IDs; input-list order is never the only serialized identity of the ratio.

## Additive generalized conditional-mechanics profile (2026-08-19)

This profile does not weaken or replace `framechanics_gate5_general_mechanics_v1`. It exercises schemas `org.framechanics.generalized_mechanics_evidence` and `org.framechanics.generalized_conditional_mechanics_mixture`, both `1.0.0`, only after exact generalized Gate 4 lineage admission. The frozen Gate 4 refusal/no-event branch remains present in every mixture. Acceptance additionally requires all 30 named cases in `testdata/gate5_generalized/analytic_cases_v1.json`, production JVM contract/bypass tests, deterministic bounded pruning, SI-only mechanics output, exact evidence/result hashes, and strict Gate 6/Gate 7 handoffs.

The profile covers conditional vector mass ratios and scale gauges, net linear/angular impulse combinations, contact-point restitution, sliding ratio, sticking lower bound, external/support alternatives, multi-contact net constraints, prolonged/deformation refusal, correlated uncertainty, and explicit model inadequacy. It does not claim full network solving, full inertia-tensor recovery, compliant-force inversion, joint uncertain contact geometry, physical validation, or calibrated synthetic coverage. Frozen criteria and thresholds changed: **none**.
