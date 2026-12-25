# ADR-TF-013: Gate 7 bounded retention preserves semantic coverage, not identifiers or answer yield

- **Status:** Accepted for bounded analytic/synthetic implementation
- **Date:** 2026-08-26

## Problem

Gate 7 combines unresolved Gate 5 mechanics and Gate 6 modal alternatives under a bounded resource envelope.  A prior implementation sorted compatible global hypotheses by outcome and a hash-derived identifier.  After Gate 5 correctly retained distinct nonnumeric scope-refusal alternatives, that incidental ordering could fill the cap with factor-free branches and discard every otherwise compatible factor-bearing branch.  The reverse failure--discarding refusals because they do not yield a factor--would be equally invalid.

## Pruning invariant

Before applying a resource cap, Gate 7 must:

1. derive a canonical scientific signature from admitted model/evidence semantics, excluding generated IDs, insertion order, and relative-score values;
2. collapse only exact canonical semantic duplicates, retaining a duplicate-pruning record;
3. derive coverage classes from the surviving candidates: mechanics class (numeric or named nonnumeric/refusal model), factor presence and factor-kind class, outcome/model-adequacy class, and available event/topology/modal structural class;
4. select retained candidates deterministically to cover the greatest number of as-yet-unrepresented semantic classes, with canonical semantic signature as the only tie-breaker;
5. retain both factor-bearing and factor-free/refusal classes when both are present and the configured budget can cover them.  Factor presence is a coverage axis, not an answer-quality score; no class is preferred because it produces a numeric estimate;
6. record generated, retained, and pruned semantic classes and the semantic coverage reason for every pruning decision.

If the budget cannot retain all generated meaningful coverage classes, the product is `RESOURCE_LIMITED` with `INCOMPLETE_HYPOTHESIS_COVERAGE`.  Its retained subset is explicitly non-exhaustive and cannot silently represent the complete scientific alternative set.  This status does not infer a physical event, contact, participant, mass, material, or probability.

## Consequences

The cap remains bounded; it is not enlarged to make a campaign scene pass.  Non-identifiability and null/refusal branches remain first-class candidates.  Exact duplicates do not consume preservation slots.  Provenance IDs remain available for audit but never determine scientific survival.  A later calibrated posterior may use a different, explicitly validated approximation policy; it may not reinterpret relative scores as probabilities.

## Required validation

Regression tests must cover permutation/identifier invariance, duplicate collapse, numeric/factor/refusal diversity, failure to cover under an insufficient cap, and Gate 5-to-7 integration.  Development evaluation must preserve the original criteria; `RESOURCE_LIMITED` is a failure/refusal result unless the frozen evaluator explicitly accepts it for the relevant case.
