# Harsh-scene campaign infrastructure amendment 1.5

Date: 2026-08-22  
Status: final development restart required by deterministic-normalization audit

Revision `1.4.0` completed and passed its development run, repeat, metamorphic matrix, and full regressions. A final evidence audit found that the adapter serialized measured elapsed time as `runtime_nanos`, while the frozen manifest permits normalization of `measured_elapsed_nanos` only. Runner `1.0.3` improperly excluded both spellings. The same audit found that F12 carried the correct production pruning record (`generated=1025`, `retained=0`, `pruned=1025`) but copied only the pruned count into the aggregate resource object, and used `pruning_visible` to mean “no pruning” even though all counts/reasons were serialized.

Classification: `CAMPAIGN_INFRASTRUCTURE_DEFECT`. No scientific output mismatch, production defect, or acceptance-criterion change.

Adapter `1.0.4` uses the exact frozen `measured_elapsed_nanos` key, copies F12 generated/retained/pruned counts consistently, and reports pruning visibility from the presence of explicit accounting. Runner `1.0.4` excludes exactly and only the two manifest keys. Generator, oracle, metrics, seeds, families, expectations, thresholds, production source, and resource limits are unchanged. Revision `1.4.0` evidence is preserved; all development scenes restart under a new Phase A freeze.
