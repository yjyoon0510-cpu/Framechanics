# ADR-G3-002: Compound motion requires an identifiability refusal

## Problem

P35/P36 development evidence showed a large articulated actuator moving with a
transparent, low-texture anonymous target. Sparse image evidence can support a
compound region while failing to provide a distinct target continuation. A
relative-score tracker could otherwise present one association as if additional
optimization had established its identity.

## Alternatives considered

1. Treat persistent/coherent compound motion as target identity.
2. Detect hands or known objects semantically and suppress them.
3. Tune feature/group thresholds against P35.
4. Define a support-graph identifiability boundary and retain/refuse
   unsupported continuation claims.

## Decision

Choose alternative 4. Continuation requires target-exclusive admitted support
before and after overlap. If the target and actuator/compound assignments are
observationally exchangeable, return `NOT_IDENTIFIABLE`; if a pre or post
support phase is absent, return `INSUFFICIENT_DATA`. Multiple compatible
assignments remain alternatives. The independent structural reference is local
Python tooling and does not enter production inference.

## Rationale

Semantic filtering violates anonymous-body requirements, and tuning to one
exposed recording would confuse development evidence with general evidence.
The structural rule makes the actual limitation visible while leaving future
class-agnostic observation improvements possible.

## Limitations and required validation

The support graph is not a calibrated photometric likelihood. A unique
exclusive edge is only weak structural identifiability, not physical identity.
Any production diagnostic based on this ADR requires synthetic false-refusal
and nuisance controls, bounded-resource evidence, and a newly annotated
recording independent of P35/P36 before empirical claims.
