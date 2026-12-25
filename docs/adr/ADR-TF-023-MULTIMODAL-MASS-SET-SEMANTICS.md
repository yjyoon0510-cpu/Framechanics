# ADR-TF-023: Multimodal mass set semantics

## Problem

Dynamic impulse balance and calibrated modal observations can each
project a possible mass range. Their intersection may be narrower, but
independent observations do not imply that geometry, material,
attribution, or calibration nuisance variables can be chosen
independently for every mass in that intersection. A projected bound
from incomplete joint input support is necessary, not the exact
selected-model feasible set. Labeling an outer singleton as an exact
mass would overstate identifiability.

## Alternatives

1. Treat every nonempty intersection of rational endpoint intervals
   as exact. This can admit mass values that no common nuisance state
   supports.
2. Withhold all cross-channel information unless a full joint model
   is implemented. This discards valid necessary compatibility bounds.
3. Intersect necessary bounds for conflict checks, but require complete
   within-channel support and explicit conditional nuisance
   separability before claiming the intersection as an exact set.

## Decision

Use alternative 3 in the local Python references. The dynamic and
modal sources distinguish exact conditional sets from outer bounds in
their nested support statuses. Direct fusion accepts either as a
necessary mass constraint. It reports an exact conditional joint set
only when both sources declare complete joint support, independent
evidence lineage, and channel-private nuisance variables conditional
on the shared body mass. Finite modal-source alternatives propagate
this condition branch by branch.

An empty intersection of necessary source bounds rejects their
selected joint explanation. A source model's own infeasibility remains
an explicit dynamic or modal conflict, distinct from missing support.

## Rationale

If channel A has feasible states `(m,u)` and channel B has `(m,v)`,
the joint mass projection equals the intersection of their mass
projections when `u` and `v` are conditionally private given `m` and
both source projections are complete. Shared nuisance variables add
cross-channel constraints that the two marginal projections omit.
With incomplete support, each projected interval contains every
admissible mass but can include impossible values. Intersecting such
intervals remains a necessary outer bound, including if its two
endpoints happen to coincide.

## Assumptions and limitations

The declaration of conditional nuisance separability is supplied by
the caller; the reference does not establish it from data. Statistical
independence of recordings alone is insufficient. A declared complete
support is still conditional on the selected forward models, body
identity, mode attribution, metric calibration, and impulse model.
No posterior probabilities or empirical coverage are inferred.

## Required validation

Analytic tests must distinguish exact and outer singleton/interval
sets, missing support, one- or two-channel model conflicts, and finite
modal branches. Current Python tests cover those selected-model
semantics. Controlled audiovisual recordings with independently
measured mass, geometry, modal calibration, and impulse remain needed
before any experimental mass-accuracy claim.
