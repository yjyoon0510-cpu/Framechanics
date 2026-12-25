# Harsh-scene campaign amendment 1.6

Status: development-only metric-infrastructure repair.  
Supersedes: `testdata/harsh_scene/campaign_v1_5.json`.  
Does not authorize held-out generation or execution.

## Reason

Revision 1.5 executed all twelve development seeds, but its Phase D audit found a `CAMPAIGN_INFRASTRUCTURE_DEFECT`: the evaluator checked nonempty hypothesis sets rather than oracle-compatible top-K survival, several frozen metrics were declared but not derived, and some categories/counters originated in the validation adapter rather than persisted production evidence.

Revision 1.6 repairs only that validation boundary. It preserves the original specification, all twelve families, development seeds `41001`-`41012`, held-out seed identifiers `91001`-`91012`, oracle expectations, exact rates, zero-tolerance invariants, seven metamorphic perturbations, four resource tiers, and normalization fields. Generator `1.0.0`, oracle `1.0.0`, production pipeline `theory_first_pipeline_1.0.0`, and scientific coordinator `1.0.0` remain unchanged.

## Additive decisions

1. A machine-readable registry binds every frozen metric to production fields, oracle fields, a versioned derivation, aggregation, applicability, range/direction, and explicit missing/refusal behavior.
2. The revision 1.6 adapter may persist only observation metadata, canonical serialized production products, lineage/resource/pruning records, and mechanical digests. It may not emit expected categories, pass/fail, oracle compatibility, hypothesis survival, ambiguity, false confidence, first divergence, or safety verdicts.
3. Oracle equivalence classes and all metric decisions exist only in the evaluator. A nonempty candidate set is insufficient for top-K success.
4. Every scene/metric pair must end in exactly one declared status: `CALCULATED`, `NOT_APPLICABLE_BY_PREREGISTRATION`, `UNAVAILABLE_DUE_TO_EXPLICIT_PRODUCTION_REFUSAL`, or `RESOURCE_LIMITED_NON_FINAL`.
5. The static completeness gate, negative/mutation tests, adapter-field audit, and oracle-leakage audit must pass before Phase A freeze and development execution.
6. Each metamorphic row is based on paired serialized production outputs. Resource evidence records actual production work visited; declared tier limits are not misrepresented as measured allocation or saturated work.

## Scientific invariants

No acceptance criterion is weakened or changed. Missing production semantics block or explicitly refuse a metric; they are never replaced with an adapter guess. Projected overlap does not establish contact, acoustic proximity does not establish association, an unanchored gauge does not establish an absolute quantity, and resource truncation remains visibly non-final.

No v1.5 artifact or result is overwritten. A v1.6 development failure may expose a production limitation or defect hidden by v1.5, and must be reported before any production change.

