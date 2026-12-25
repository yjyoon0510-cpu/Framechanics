# Harsh-scene DEVELOPMENT freeze v1.7.2

This is a validation-only additive freeze. Production Android scientific code,
the v1.7 campaign partition, registry, resource tiers, and acceptance criteria
are frozen. The evaluator binding is explicit: `1.7.2` selects
`harsh_scene_metrics_v172.py` plus `harsh_scene_contract_v172.py`; no missing
or unknown evaluator revision may fall back to another evaluator.

The runner consumes only the preserved twelve DEVELOPMENT observation JSON files
and their existing evaluator-only DEVELOPMENT oracle JSON files. It does not
invoke the generator or oracle builder. It runs the typed adapter twice over
the preserved observations for strict determinism, then runs seven
development-derived metamorphic pairs using the frozen v1.7.1 comparator and
four declared resource tiers. Its output is a new additive subtree; historical
evidence is read-only.

Before execution, the immutable manifest records source, evaluator, overlay,
registry, comparator, fixture, configuration, development-input, and production
tree digests. It is checked before admission and after execution. Held-out paths
are rejected by the runner and no held-out artifact is generated, inspected,
executed, previewed, or hashed. A completed campaign is necessary but not
sufficient for held-out readiness: the complete freeze-boundary regression
matrix must still pass first.

The manifest records the source-declared contract versions truthfully: Gate 3
and Gate 5 contracts currently declare `1.0.0`; Gate 6, Gate 7, and lineage
declare `1.1.0`. Validation must not relabel a frozen production contract.
