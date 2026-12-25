# Harsh-scene campaign infrastructure amendment 1.1

Date: 2026-08-22  
Status: frozen before generation or execution  
Supersedes for execution: `testdata/harsh_scene/campaign_v1.json`  
Preserved original: campaign schema/revision `1.0.0`, `DESIGN_FROZEN_NOT_EXECUTED`

## Defect

The preregistered `1.0.0` manifest deliberately ended at design and contains `execution_authorized: false`. The subsequently authorized campaign procedure requires a strict validator to prove generator, oracle, metric, runner, immutable-configuration, and per-scene expectation bindings before execution. Those fields do not exist in `1.0.0`; consequently, executing it exactly while also satisfying the mandatory validator is impossible.

This was detected by static inspection before any development or held-out scene was generated, executed, summarized, or scored. It is a campaign-infrastructure defect, not a scientific-result-driven revision.

## Resolution

Revision `1.1.0` is a purely additive execution envelope in `testdata/harsh_scene/campaign_v1_1.json`. It:

- preserves all 12 family names and their order;
- preserves development seeds `41001` through `41012` and held-out seeds `91001` through `91012` exactly;
- preserves all exact-rate requirements, zero-tolerance requirements, seven metamorphic transformations, four resource tiers, and normalization exclusions;
- binds generator, oracle, metric, runner, production pipeline, configuration, and dependency versions;
- makes every per-scene oracle section and metric applicability explicit;
- authorizes development execution only and continues to prohibit held-out and physical execution.

No scientific acceptance criterion or threshold is added, removed, weakened, or selected from results. The immutable `1.0.0` file remains the historical preregistration. Any later change to generator, oracle, metrics, runner semantics, partitions, expectations, or configuration requires another versioned amendment and preserved evidence.
