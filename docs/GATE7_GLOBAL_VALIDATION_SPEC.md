# Generalized Gate 7 global shared-latent validation specification

Frozen criteria: `framechanics_generalized_global_shared_latent_v1`, preregistered 2026-08-21 before accepting production results from the global layer. This is an analytic/synthetic software envelope only. It grants no physical or experimental validation status and does not itself report product-level mass or material properties.

## Scientific boundary

Gate 7 coordinates exact lineage-bound constraints that refer to the same topology-conditional latent physical quantities. It does not re-read raw recordings, re-run upstream inference, manufacture observations, average subsystem estimates, or convert a prior, bound, optimizer, or regularizer into identifying evidence. Discrete camera, identity, event, mechanics, audiovisual, source, modal-owner, model-family, mode-index, geometry, and boundary alternatives remain separate global hypotheses. Null/no-event/no-mode/support/room/hidden/model-inadequate branches remain admissible.

Every latent has a stable topology-scoped ID, physical meaning, owner/scope, unit, frame, domain, parameterization, provenance, dependencies, calibration/anchor state, and identifiability. Every factor names its exact latent IDs, model, observation, covariance or exact-constraint status, source lineage nodes, dependency groups, topology scope, assumptions, and measurement/prior role. Caller-created equations and detached copies are forbidden.

## Dependency, uncertainty, and identifiability invariants

- A complete bipartite latent/factor graph plus raw-evidence dependency graph is mandatory. Duplicate source factors are refused. Factors sharing admitted dependencies are represented in a joint covariance block and are never multiplied as independent evidence.
- Covariance whitening retains positive subspaces and zero-variance exact subspaces without diagonalization or jitter. Conflicting exact constraints return `FACTOR_CONFLICT`; incompatible approximate constraints expose residual/model-inadequacy diagnostics rather than a deceptively precise compromise.
- Global rank, nullity, null directions, identifiable combinations, conditioning, connected components, and component-local gauges are derived from the complete compatible factor system. An optimizer solution is not an identifiability result.
- Ratio networks share one mass latent per anonymous body per identity topology, audit cycles, preserve disconnected scale components, and permit an anchor to affect only its connected compatible component.
- Anchors require typed admitted calibration evidence. Priors, bounds, regularization, semantic labels, assumed density, and lookup tables remain model inputs and cannot break a gauge.
- Continuous uncertainty is conditional on a discrete hypothesis. Between-hypothesis uncertainty remains an explicit mixture, not a covariance inflation. Relative upstream scores remain diagnostic relative scores, not probabilities.

## Preregistered analytic/adversarial cases

`testdata/gate7_global/global_cases_v1.json` freezes thirty cases: isolated ratio; two-ratio and three-body chains; disconnected components; one and multiple compatible anchors; incompatible anchors; redundant and correlated ratio cycles; mechanics plus modal stiffness/mass combinations; known stiffness or mass; geometry scale and metric anchor; continuum `E/rho` with neither/either parameter anchored; finite-dimensional `K/M` gauge; shared-raw-source factors; duplicate factor; singular covariance exact constraint; conflicting exact constraints; unresolved identity topology; topology-dependent mass aliasing; boundary alternatives; two global numeric modes; weak nonlinear conditioning; global model inadequacy; and unsupported caller factor refusal.

Expected outcome vocabulary is `COMBINATION_IDENTIFIED`, `RELATIVE_ONLY`, `ANCHORED_IDENTIFIED`, `MULTIPLE_HYPOTHESES`, `DISCONNECTED_SCALE_COMPONENTS`, `NOT_IDENTIFIABLE`, `FACTOR_CONFLICT`, `MODEL_INADEQUATE`, `INSUFFICIENT_DATA`, and `REFUSED`. Correct refusal or preserved ambiguity is not penalized.

Metrics cover expected outcome, global rank/nullity, connected-component and anchor locality, ratio-cycle consistency, correlated-information handling, exact-constraint retention, duplicate/caller-factor refusal, correct-hypothesis top-K retention, ambiguity/null retention, false absolute-mass/material/density/modulus inference, false identification by priors/bounds/regularization, deterministic pruning loss, runtime, and peak traced memory. Seeded finite diagnostics are reproducibility checks, not population calibration.

## Freeze requirements

Freeze requires mandatory complete dependencies; shared topology-conditional body latents; explicit compatibility; duplicate prevention; correlation retention; separate discrete hypotheses; full-system gauges/components/rank; anchor locality; non-identifying priors/bounds/regularization; explicit conflict/inadequacy; exact constraints without jitter; lineage-enforced factor production; all sixteen bypass attempts refusing; the independent thirty-case reference and false-confidence tests passing; bounded deterministic resources; full JVM/Python/reference/APK/lint success; and no physical status promotion. Criteria cannot be weakened after observing results.

## Frozen analytic/synthetic result — 2026-08-21

All thirty preregistered analytic/adversarial cases pass. Expected-outcome accuracy, duplicate/caller-factor refusal, exact/correlated information retention, anchor locality, ratio-cycle consistency detection, correct-hypothesis top-K, ambiguity/null retention, and pruning retention are `1.0`; false absolute-mass inference, false material inference, and false identification by prior/bound/regularization are `0`. The seeded 1,600-trial correlation diagnostic gives empirical cross-covariance `0.0139954`, empirical average sigma `0.123756`, and the falsely diagonalized sigma `0.0919239`; it makes no population-calibration claim. One independent-reference run used about `0.0322 s` and `211,405` peak traced bytes.

The production factor engine preserves explicit covariance blocks and semidefinite exact subspaces without jitter. Shared dependencies with missing cross-covariance return a structural-rank-only audit and withhold combined continuous standard deviations. Typed mass anchors enter only through existing typed-evidence admission, remain component/topology/event scoped, and synthetic anchors cannot claim physical-purpose evidence. The current exact end-to-end fixture has no compatible mechanics mass latent, so its admitted test anchor correctly remains unattached; the analytic connected-component case independently verifies compatible anchor gauge breaking.

Focused testing exposed three new-slice implementation defects before freeze: identical compatibility combinations initially produced duplicate lineage nodes, per-node lineage appends repeatedly revalidated the entire graph, and the declared maximum working-combination limit was initially applied only after hypothesis construction. Stable exact-scope deduplication, one batched derived-subgraph validation, and pre-construction deterministic working-limit pruning with complete provenance fixed them without changing upstream products or scientific criteria.

Final verification passes 396 JVM tests in 75 suites, all 16 standalone reference programs, 47 non-recording Python validation tests, both debug APK assemblies, and lint with zero errors/26 existing warnings. The Gate 2 MP4 validation was deliberately excluded, so no retained recording was inspected. No physical threshold, real video, device, or physical/experimental status changed. This bounded global shared-latent/factor-hypothesis software envelope is frozen; global nonlinear uniqueness beyond exact positive log-ratio transformations, real cross-channel covariance calibration, full continuum factors, calibrated hypothesis probabilities, and physical mass/material accuracy remain unvalidated.
