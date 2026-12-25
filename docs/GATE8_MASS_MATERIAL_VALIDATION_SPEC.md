# Gate 8 generalized mass/material validation specification

Status: preregistered analytic/synthetic specification; no physical or experimental validation claim.

## Scope and source boundary

Gate 8 is a target transformation over one integrity-verified `framechanics_gate7` global root. It may use only the latent registry, factor values/covariance, dependency graph, connected components, null directions, conflicts, discrete scope, and lineage already frozen in that root. It must not insert an upstream observation, anchor, semantic class, geometry value, or preferred topology. Legacy Gate 8 channel fusion is regression infrastructure and is not authoritative for this path.

The two ordered phases are:

1. mass targets (`ABSOLUTE_MASS`, `RELATIVE_MASS`, `MASS_RATIO`, `MASS_INTERVAL`, `MASS_ORDERING`, `MASS_SCALE_COMPONENT`);
2. continuous material targets (`DENSITY`, elastic/shear/Poisson/loss/effective/anisotropic properties, vectors, or constraint manifolds).

Semantic material labels are outside this freeze envelope.

## Mandatory target audit

For every target and every discrete Gate 7 hypothesis:

- verify that an exactly typed, body/topology-scoped latent exists;
- locate its frozen connected component;
- project the target direction onto every frozen null direction;
- verify anchor locality, purpose, units, uncertainty, dependency, duplication, and conflict;
- preserve the Gate 7 covariance treatment, including withheld uncertainty when cross-covariance is missing;
- retain topology, structural-family, boundary, mode-index, owner, and geometry alternatives separately;
- bind root digest, latent/factor/anchor IDs, component, dependency groups, algorithm version, and derivation digest.

A numerical null-space gauge may be imposed solely to calculate gauge-invariant ratios. It is never an absolute measurement and must be disclosed. Positivity, bounds, priors, and regularization do not contribute measurement rank.

## Preregistered deterministic cases

The shared case registry contains at least these 40 cases, with production Kotlin and a structurally independent Python reference evaluating the declared outcome:

### Mass

1. unanchored two-body ratio -> `RELATIVE_ONLY`;
2. unanchored three-body chain -> `RELATIVE_ONLY`;
3. connected chain plus one uncertain mass anchor -> `ABSOLUTE_IDENTIFIED`;
4. disconnected unanchored component -> `DISCONNECTED`;
5. unrelated anchor -> `DISCONNECTED`;
6. uncertain anchor propagates globally -> `ABSOLUTE_IDENTIFIED`;
7. correlated consistent anchors -> `ABSOLUTE_IDENTIFIED` with joint covariance;
8. conflicting anchors -> `FACTOR_CONFLICT`;
9. topology-dependent masses -> `MULTIPLE_HYPOTHESES`;
10. weak ratio -> `RELATIVE_ONLY` with wide uncertainty;
11. bound-only apparent mass -> `NOT_IDENTIFIABLE`;
12. regularization-only apparent mass -> `NOT_IDENTIFIABLE`;
13. repeated correlated ratios -> no artificial precision;
14. redundant ratio cycle -> no duplicate precision;
15. generalized modal inertia is not translational mass -> `REFUSED`;
16. exact anchor -> `ABSOLUTE_IDENTIFIED`;
17. positivity only -> `NOT_IDENTIFIABLE`;
18. mechanics plus modal combination without an absolute anchor -> `RELATIVE_ONLY` or `NOT_IDENTIFIABLE` for absolute mass;
19. independent stiffness anchor legitimately breaking a represented mass/stiffness gauge -> target-audit-dependent `ABSOLUTE_IDENTIFIED`;
20. deliberately inadequate mass model -> `MODEL_INADEQUATE`.

### Density and geometry

21. identified mass plus metric volume -> `PROPERTY_IDENTIFIED` density;
22. correlated mass/volume -> covariance retained;
23. mass plus relative volume only -> `PROPERTY_NOT_IDENTIFIABLE`;
24. unresolved shape family -> `MULTIPLE_PROPERTY_HYPOTHESES`;
25. metric scale gauge -> `PROPERTY_NOT_IDENTIFIABLE`.

### Elastic and other continuous properties

26. `E/rho` only -> `PROPERTY_MANIFOLD`;
27. `E/rho` plus independent density -> `PROPERTY_IDENTIFIED` E;
28. `E/rho` plus independent E -> density target identified;
29. unresolved boundary -> `BOUNDARY_CONDITIONAL_PROPERTY` alternatives;
30. resolved boundary -> `PROPERTY_IDENTIFIED`;
31. unresolved mode index -> `MODE_INDEX_CONDITIONAL_PROPERTY` alternatives;
32. known mode index -> `PROPERTY_IDENTIFIED`;
33. uncertain thickness -> widened/property-combination result;
34. alternate structural families -> separate hypotheses;
35. weak nonlinear modulus transformation -> bounded/weak result, never Hessian-only confidence;
36. observed effective damping only -> effective loss result, not intrinsic loss;
37. intrinsic damping from acoustic Q alone -> `PROPERTY_NOT_IDENTIFIABLE`;
38. isotropic model inadequate -> `MODEL_INADEQUATE`;
39. anisotropy without adequate directional sensitivity -> `PROPERTY_NOT_IDENTIFIABLE`;
40. effective heterogeneous response -> effective property only;
41. two discrete property branches -> `MULTIPLE_PROPERTY_HYPOTHESES`;
42. incompatible mechanics/modal factors -> `FACTOR_CONFLICT` or `MODEL_INADEQUATE`;
43. semantic material shortcut -> `REFUSED`;
44. object-class mass prior -> `REFUSED`;
45. deliberately inadequate Gate 8 model -> `MODEL_INADEQUATE`.

## False-confidence acceptance criteria

There must be zero accepted claims of absolute mass from ratios, normalization, positivity, bounds, regularization, unrelated/wrong-topology/synthetic anchors, duplicates, unmodelled repeated correlation, modal inertia, frequency alone, typical density, semantic class, plausible topology/material/boundary/index selection, or averaged conflicting anchors. There must likewise be zero claims of density from nonmetric geometry, `E` from `E/rho` without density, intrinsic damping from acoustic Q alone, or a unique material from sparse properties.

## Uncertainty and resources

Linear log-coordinate targets use the exact admitted joint covariance and exact-constraint subspace. Nonlinear physical transforms use an audited transform with intervals in physical coordinates; missing cross-covariance withholds quantitative uncertainty. Discrete branches are never encoded as one covariance.

Default bounds: 256 target results, 128 global hypotheses, 128 latents and 256 factors per hypothesis, 4096 target-factor operations, and an explicit deterministic state-memory estimate. Exceeding a bound refuses or deterministically truncates with provenance; it must not prefer a more identifiable or more plausible answer.

Synthetic interval/bias/coverage studies are finite deterministic diagnostics, not population calibration. Freeze requires focused and full JVM regression, independent Python reference cases, standalone references, APK builds, lint with zero errors, explicit limitations, and no physical status promotion.
