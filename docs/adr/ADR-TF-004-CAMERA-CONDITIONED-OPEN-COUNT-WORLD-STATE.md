# ADR-TF-004 — Camera-conditioned open-count anonymous world state

- Status: accepted for bounded analytic/synthetic software use
- Date: 2026-08-19
- Scope: camera-to-world-state perception boundary only; no physical validation or Gate 4 contact inference

## Problem

The frozen camera inverse emits several camera-model alternatives and correlated timed image observations. Passing a single stabilized trajectory, equating track fragments with bodies, or greedily fixing identity would erase camera/body, count, nuisance, visibility, and permutation ambiguity before event inference.

## Decision

Add `org.framechanics.camera_conditioned_world_state` version `1.0.0`. Its only admitted input is an accepted `CameraPerceptionHandoff`. The forward interpretation is latent bodies plus nuisance/background structure plus one retained camera hypothesis plus visibility/image formation producing local evidence. The inverse is a bounded delayed-hypothesis graph:

1. retain timed sparse displacements and their exact joint localization covariance as local observations;
2. group only by admitted local track-fragment ancestry;
3. calculate image-motion residuals separately under every camera alternative using the calibrated ray transform;
4. treat each coherent fragment as a latent body-segment candidate with body, stationary-body, background, nuisance, artifact, and unresolved role alternatives;
5. retain open body-count, reconnection, visibility-loss, split/merge, and identity-topology alternatives;
6. use `DiscreteHypothesisCoordinator` with `RELATIVE_SCORE_NOT_PROBABILITY` and deterministic bounded pruning that protects at least one alternative per camera model;
7. serialize continuous covariance inside each conditional state while keeping camera/count/identity alternatives discrete;
8. derive an integrity-bound `org.framechanics.world_state_to_event_handoff` version `1.0.0` containing the complete world-state payload and no contact or later-physics claim.

The lineage chain is exact camera product → local observation → local track fragment → anonymous body hypothesis → identity topology → world-state hypothesis. Caller-created body identities cannot enter the executor.

## Additive M01 anonymous-label permutation invariant — 2026-08-27

Raw track-fragment labels, UUIDs, map insertion order, hash order, and serialization order are provenance identifiers, not scientific evidence. For every bijective relabeling `P` of admitted anonymous fragments, the world-state scientific projection must satisfy `infer(P(observations)) = P(infer(observations))`. The projection includes body-count and role alternatives, associations, topology/reconnection/split-merge alternatives, scores, uncertainty/identifiability, pruning/resource semantics, and the Gate-4 handoff. Raw provenance references may change only consistently with `P`.

Deterministic enumeration therefore sorts distinct fragments, links, topology matchings, role choices, and pruning ties by a canonical key constructed solely from admitted timed measurement support, camera-conditioned geometry, uncertainty-bearing state content, and typed observation semantics. It must not use raw IDs, UUID/hash values, object insertion order, or a score-derived identity claim. Exact observational ties are an equivalence class: the implementation may enumerate a stable representation, but must retain its discrete identity ambiguity (or report `NOT_IDENTIFIABLE`) rather than use an arbitrary representative as a scientific winner. Bounded pruning operates on these canonical scientific semantics; raw identifiers remain in lineage only.

Required regression controls cover two- and three-fragment relabelings, symmetric crossing, occlusion/reappearance, split/merge, nuisance roles, exact semantic ties, UUID and insertion-order changes, and a negative control where changed observed geometry remains distinguishable.

## Alternatives considered

- Semantic detection or a fixed object vocabulary was rejected because unknown objects and out-of-distribution scenes are core requirements.
- A single camera-corrected trajectory was rejected because camera alternatives are not calibrated probabilities and can induce different body explanations.
- Greedy nearest-neighbour identity was rejected because crossings and occlusions can be permutation-symmetric.
- Full dense photometric segmentation and learned embeddings were deferred: the accepted camera handoff currently contains bounded sparse evidence, and no added dependency is justified for this software slice.
- A full probabilistic multi-target posterior was deferred because score calibration is absent; relative evidence plus explicit pruning is scientifically narrower.

## Compatibility repair

The frozen camera handoff omitted the accepted lineage context and the calibrated ray transform already used by the camera inverse. That made a downstream lineage append and camera-specific residual calculation impossible without reconstructing or guessing evidence. The repair exposes only those existing payloads; it does not change camera inference, fitting, thresholds, ranking, or status.

## Limitations and required validation

Sparse point displacements do not establish masks, shape, rigidity, semantic extent, physical existence, metric depth, or world trajectory. Appearance descriptors and region/mask evidence are contract slots but are not supplied by the current handoff. Constant-velocity gap proposals are provisional and use conservative covariance growth. Role and topology scores are uncalibrated. The abstract independent simulator exercises timed identities, visibility, depths, nuisances, camera alternatives, merge evidence, and declared degradations; it is not a photorealistic renderer and does not validate real-video performance. P3–P9 physical validation remains mandatory and unchanged.

## Required checks

Camera-alternative survival; zero/open count; stationary/background ambiguity; no-body refusal; observed-versus-predicted states; monotonic hidden-state covariance growth; projected merge without contact meaning; symmetric topology retention; deterministic pruning with camera protection; five-plus-body resource bound; complete lineage; bypass rejection; versioned Gate 4 handoff; independent 30-scene generation and metrics; full JVM/reference/build/lint regression.
