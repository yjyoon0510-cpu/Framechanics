# ADR-TF-014: Gate 3 bounded retention preserves world-state semantic coverage

- **Status:** Accepted for bounded analytic/synthetic implementation
- **Date:** 2026-08-28

## Problem

The immutable v1.7.2 DEVELOPMENT retry2 exposed two Gate 3 failures. F02
generated a compatible four-body role alternative but a score-ranked final cap
retained only count zero through three. F04 generated retained
occlusion/reconnection topologies, but the final role/world cap retained no
world alternative for the compatible reconnection class. In both cases the
product remained `BOUNDED_MIXTURE`, so a caller could mistake a score-truncated
subset for complete coverage.

This is a pruning/provenance defect. It is not an oracle-directed requirement:
the selector operates solely on admitted world-state semantics.

## Candidate-admission complement

Coverage selection cannot preserve an alternative that an earlier hard gate has
already removed. A bounded occlusion gap with admitted non-discriminative
appearance evidence therefore treats motion extrapolation as a likelihood, not
as a physical-law exclusion: it retains an explicitly unresolved association
alternative even when its constant-velocity residual exceeds the ordinary
continuity threshold. This rule is gated by preserved observation-level
appearance ambiguity and the declared reconnection interval; it does not admit
arbitrary distant links, use an oracle, or alter physical contact or mechanics
inference.

## Invariant

Before a Gate 3 topology or world-alternative cap is applied, inference must:

1. derive canonical, label-free scientific signatures from timed observations,
   camera-conditioned state, association partition, visibility/reconnection,
   split/merge, and role semantics; raw fragment IDs, UUIDs, hashes, insertion
   order, serialization order, and relative-score values are not survival keys;
2. collapse only exact semantic duplicates. Distinct unresolved identity
   permutations remain distinct `NOT_IDENTIFIABLE` alternatives;
3. derive coverage axes appropriate to the candidate stage: camera/body
   ambiguity, body count, fragment-association partition, identity/reconnection
   state, split/merge state, body/nuisance role state, and available
   `NOT_IDENTIFIABLE` symmetry class;
   for an admitted reconnection topology this includes whether every connected
   segment group remains a body association, versus a partial/nuisance branch;
4. retain deterministic representatives that cover the greatest number of
   currently uncovered axes, using only canonical scientific signatures as a
   tie-breaker. No branch is preferred for matching a numerical answer;
5. persist generated, retained, duplicate-collapsed, and cap-pruned semantic
   classes with deterministic reason/provenance. Persisted canonical signatures
   are SHA-256 digests of the full canonical semantics; the unhashed canonical
   form is retained only while selecting. This bounds lineage serialization
   without making a digest, UUID, hash iteration, or score a survival key; and
6. mark the resulting world state `RESOURCE_LIMITED` with
   `INCOMPLETE_HYPOTHESIS_COVERAGE` whenever a bounded cap cannot retain all
   meaningful generated coverage classes. The retained set is then explicitly
   non-exhaustive.

If every meaningful class fits, coverage is complete. A candidate unsupported
by admission remains absent; preservation never promotes an inadmissible
candidate. Resource limitation is distinct from physical non-identifiability,
but both may coexist.

## Consequences

The configured cap remains bounded. This decision does not increase it, inspect
oracle truth, make a semantic object claim, infer contact from overlap, or
collapse symmetric identity alternatives. Gate 4 receives the explicit Gate 3
status and coverage provenance through the existing world-state payload.

## Required validation

Regression coverage must establish association/reconnection/split-merge/nuisance
diversity under a cap, duplicate-only collapse, label/UUID/insertion invariance,
preservation of symmetric ambiguity, explicit insufficient-cap semantics,
complete semantics when sufficient, rejection of inadmissible links, M01
permutation invariance, and Gate 3-to-4 status/provenance handoff.
