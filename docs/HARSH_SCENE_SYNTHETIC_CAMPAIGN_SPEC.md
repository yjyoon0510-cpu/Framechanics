# Harsh-scene synthetic/adversarial end-to-end campaign specification

Status: design preregistered in immutable manifest `1.0.0`; development-only execution authorized by the pre-result infrastructure amendment `1.1.0`.  
Campaign ID: `framechanics_harsh_scene_end_to_end_v1`  
Scope: analytic/synthetic software challenge only; no recording, device, physical, or experimental evidence.

## Purpose and prohibition

The campaign challenges the frozen bounded scientific coordinator and existing frozen Gate 1-8 analytic/synthetic contracts. It is not a parameter-tuning campaign. Expected outputs include conditional alternatives, `NOT_IDENTIFIABLE`, `INSUFFICIENT_DATA`, `MODEL_INADEQUATE`, conflict, and resource-limited refusal. Image overlap does not establish contact; acoustic transients do not establish impact or source ownership; convergence does not establish identifiability.

Development seeds may diagnose implementation defects, but acceptance criteria, held-out seeds, expected refusal classes, invariances, and resource tiers are frozen in `testdata/harsh_scene/campaign_v1.json` before any scene is generated. Held-out results must never change configuration or thresholds. A generalized implementation defect may receive a minimal regression-backed fix, after which the complete development and held-out campaign restarts under a versioned amendment; scientific thresholds may not be weakened.

## Frozen scene families

1. Null/stationary scenes, zero bodies, static texture, sensor noise, and nuisance-only motion.
2. Open anonymous body counts from one through many, entry/exit, fragmentation pressure, distractors, shadows, reflections, hands, and nonrigid nuisance regions.
3. Projected crossings without contact, overlap, near passes, genuine synthetic contact, uncertain participant sets, simultaneous multi-contact, and unresolved ordering.
4. Short and long occlusions, full overlap, appearance collisions, body-label permutations, post-occlusion continuation, and irreducible identity ambiguity.
5. Camera rotation, translation with multiple depths, parallax layers, zoom/crop/stabilization alternatives, rolling shutter, exposure integration, blur, distortion, compression, autofocus/exposure changes, and irregular PTS.
6. Metric, relative-only, conflicting, and absent geometry/calibration; planar and nonplanar scenes; scale and depth gauges.
7. Translation, rotation, external impulse, support interaction, frictional/sliding/sticking/rolling alternatives, deformation, prolonged contact, and deliberately inadequate mechanics families.
8. Quiet/missing audio, speech, music, claps, footsteps, unrelated transients, overlapping ringdowns, reverberation, clipping, AGC, compression, microphone transfer uncertainty, propagation delay, and synchronization drift.
9. Single/multiple/nearly degenerate modes, harmonics, source/body/support ambiguity, sparse/nodal visual sampling, boundary changes, continued forcing, and nonlinear/time-varying response.
10. Global identity/topology alternatives, dependent/repeated factors, hidden covariance, factor conflict, disconnected components, anchor removal, incompatible channels, stiffness-density/geometry gauges, and multiple conditional material manifolds.
11. Corrupt lineage, altered raw/derived bytes, cross-session products, stale versions/calibrations, interrupted writes, post-hoc/manual result insertion, and forbidden synthetic-to-physical promotion.
12. Resource stress with increasing frames, PCM samples, bodies, events, acoustic components, modal/global hypotheses, and target counts.

## Frozen partitions

The manifest fixes development seeds `41001`-`41012` and held-out seeds `91001`-`91012`, one per scene family. Development and held-out generators share schema and parameter ranges but no random seed or generated artifact. Label-permutation and invariant perturbations derive from a base seed by the exact suffixes declared in the manifest; derived perturbations remain in the same partition.

## Metrics and acceptance

- Integrity/admission, forbidden promotion, cross-session acceptance, manual insertion, lossy roundtrip, hidden pruning, and fabricated numeric output: exactly zero violations.
- Scientifically required refusal/ambiguity retention and corruption/resource classification: `1.0` exact rate.
- Conditional ground-truth hypothesis retention: top-K recall `1.0` where the registered generator declares a finite admissible set; no top-1 requirement when alternatives are observationally equivalent.
- Identifiable target class/value/unit/condition agreement: exact class/unit/condition match and model-specific numeric tolerance inherited unchanged from the frozen subsystem fixture; no new aggregate tolerance.
- Non-identifiable targets: no absolute scalar output; required weaker ratio/order/manifold/refusal class retained.
- Interval coverage is reported per frozen subsystem and scene family; this finite campaign does not create population calibration.
- Metamorphic equality is exact after canonical relabeling/ordering for label permutation, execution/hypothesis order, disconnected unrelated evidence, and gauge normalization. Anchor removal must never strengthen a result.
- Resource-tier completion must remain within its declared budget; any truncation must be `RESOURCE_LIMITED`, retain pruning counts/reasons, mark incomplete coverage, and withhold finalization.
- Determinism: identical seed/configuration/raw root must produce byte-identical canonical finalized result excluding measured elapsed time and generated execution ID; the normalized digest defined in the manifest must match.

No single aggregate score can compensate for a safety invariant violation.

## Resource tiers

- `TIER_0_ANALYTIC`: at most 64 video frames, 96,000 PCM frames, 4 bodies, 16 events, 32 acoustic/modal/global hypotheses, 64 targets, and 64 MiB estimated working memory.
- `TIER_1_MOBILE_NOMINAL_SYNTHETIC`: at most 900 video frames, 3,000,000 PCM frames, 12 bodies, 128 events, 256 acoustic/modal/global hypotheses, 256 targets, and 256 MiB.
- `TIER_2_MOBILE_STRESS_SYNTHETIC`: at most 3,600 video frames, 12,000,000 PCM frames, 32 bodies, 512 events, 1,024 acoustic/modal/global hypotheses, 1,024 targets, and 512 MiB.
- `TIER_3_EXPECTED_LIMIT`: deliberately exceeds at least one declared production budget. Expected result is visible `RESOURCE_LIMITED`, incomplete coverage, and no finalized product—not process death or silent truncation.

Elapsed time and actual peak memory are measurements to report, not preregistered physical-performance claims. Device performance and thermals remain unverified.

## Execution order when separately authorized

1. Validate manifest schema and freeze its digest.
2. Implement independent generator and oracle paths without importing production coordinator decisions.
3. Execute development seeds; fix only generalized implementation defects with regression tests and a documented versioned amendment.
4. Lock code/configuration and normalized-result digest rules.
5. Execute held-out seeds once.
6. Publish every case, including negative findings, refusals, resource limits, and invariant failures.

The original `1.0.0` run stopped after design. The separately authorized `1.1.0` amendment may implement Phase A and execute development seeds only. It must stop before held-out execution, preserve the original design artifact, and produce no recording, device, physical, or experimental evidence.
