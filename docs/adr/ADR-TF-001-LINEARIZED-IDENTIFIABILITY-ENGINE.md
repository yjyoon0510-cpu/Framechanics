# ADR-TF-001: Whitened linearized identifiability before parameter fitting

- Status: accepted for analytic/reference implementation; model-specific production admission pending
- Date: 2026-08-17
- Scope: cross-cutting continuous identifiability diagnostics for Gates 3–8

## Problem

Gate-specific refusals recognize several known symmetries, but the repository lacked reusable machinery to audit a local continuous sensitivity model, expose its null space, verify declared gauges, and determine whether a requested parameter combination changes along unresolved directions. Optimizer convergence, finite bounds, or one gate-specific formula must not substitute for this analysis.

## Generative and measurement boundary

For a differentiable local forward model `y = h(theta) + epsilon`, the subsystem consumes the sensitivity `J = dh/dtheta`, observation standard deviations, parameter local scales, declared gauge directions, and target-combination gradients. It constructs the dimensionless whitened matrix

```text
J_w[i,j] = J[i,j] * parameter_scale[j] / observation_sigma[i].
```

This representation makes rank and conditioning invariant to consistent changes of observation and parameter units. Correlated observations require prior whitening by a valid joint uncertainty model; the version-1 diagonal interface must refuse rather than pretend correlations are independent.

## Decision

Use a dependency-free one-sided Jacobi SVD for small on-device parameter blocks. Numerical rank uses the standard scale-aware rule `max(m,n) * machine_epsilon * largest_singular_value`. Right-singular vectors below that tolerance define the local continuous null space. A target is structurally identifiable only when its normalized gradient is orthogonal to every unresolved null direction within a machine-precision-derived orthogonality tolerance.

Declared gauges are tested against predicted-observation residual rather than deleted by assertion. Independent supported gauges explain matching null dimensions; remaining nullity is reported as undeclared. Practical uncertainty is computed from the retained singular directions of the whitened local model. A structurally identifiable target remains `WEAKLY_IDENTIFIABLE` unless the caller supplies both a meaningful target scale and an explicit maximum normalized standard-deviation requirement. Bounds, priors, or regularization do not enter the rank calculation.

## Alternatives

- Normal-equation eigenanalysis was rejected because squaring the condition number loses numerical information near degeneracy.
- A fixed condition-number threshold was rejected because practical adequacy depends on target scale, uncertainty calibration, and intended claim.
- Automatic gauge fixing was rejected because it can turn a symmetry into a falsely unique parameter estimate.
- A large numerical dependency was deferred; the small pure-Kotlin kernel is testable and sufficient for the bounded local blocks currently implemented.

## Limitations

This is local, differentiable, continuous analysis. It does not establish global nonlinear identifiability, discrete identity/contact/source topology, nonsmooth mode changes, boundary identifiability, prior influence, or interval coverage. It is not yet an accepted physical-result pathway: each gate must construct its sensitivity from exact admitted evidence and bind the analysis node through the scientific-lineage executor. Stronger profile, bounded, Monte Carlo, or sampling methods remain required when the local conditions fail.

## Validation

Analytic and shared-reference cases cover full rank, common collision-mass and stiffness/mass gauges, identifiable ratios, disconnected scale components, unit rescaling, near-singular practical weakness, missing practical requirements, unsupported gauge declarations, nonfinite inputs, and deterministic null directions. The independent Python reference uses row-space/rank algebra rather than the production SVD.
