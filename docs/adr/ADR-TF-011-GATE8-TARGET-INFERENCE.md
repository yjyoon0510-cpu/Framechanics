# ADR-TF-011: Gate 8 is target inference over the frozen Gate 7 root

## Problem

Mass and continuous material properties are nonlinear interpretations of a coupled global factor system. Re-fusing mechanics, acoustics, or geometry in Gate 8 would create a second dependency graph and could manufacture absolute scale or collapse discrete alternatives.

## Alternatives

1. Build a new Gate 8 fusion graph from upstream products.
2. Use legacy channel fusion and add semantic priors where a scale is missing.
3. Transform requested target directions over the exact frozen Gate 7 hypothesis/audit and refuse unsupported coordinates.

## Decision

Choose alternative 3. A target request can name only IDs enumerated from an admitted Gate 7 root; it cannot carry numerical evidence. Each result remains conditional on one exact global hypothesis. Absolute mass requires a legitimate translational-mass latent, target-null-space clearance, and compatible gauge-breaking evidence in the same component. Gauge-invariant ratios remain reportable without absolute scale. Continuous material properties are emitted as values, bounds, combinations, or manifolds according to the represented forward factors. Semantic labels are excluded.

Numerical gauge constraints may be used only to evaluate invariant relative targets and are explicitly non-measurement. Gate 7 covariance/dependencies, exact constraints, conflicts, components, and null directions are reused; Gate 8 does not reconstruct structural identifiability.

## Rationale

This preserves the single global scientific truth, prevents downstream answer-driven topology selection, and provides useful relative/manifold results while retaining `NOT_IDENTIFIABLE`, conflict, and inadequacy semantics.

## Assumptions

- Gate 7 root integrity and its rank/null-space audit have already been verified.
- Positive quantities use Gate 7 log coordinates when declared `LOG_POSITIVE`.
- A material target is valid only when its exact forward-model latent/factor exists in the admitted hypothesis.

## Limitations

- The first implementation supports scalar log-coordinate transformations; high-dimensional nonlinear constitutive fields require later model-specific adapters.
- Profile classifications cannot recover information absent from Gate 7.
- Physical/device calibration and experimental accuracy remain unvalidated.

## Required validation

The cases and false-confidence controls in `docs/GATE8_MASS_MATERIAL_VALIDATION_SPEC.md`, independent reference parity, lineage/bypass checks, bounded-resource checks, full regression/build/lint, and no physical validation promotion.
