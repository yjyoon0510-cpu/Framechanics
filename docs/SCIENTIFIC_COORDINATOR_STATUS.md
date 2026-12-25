# Scientific result/refusal coordinator status

Status date: 2026-08-22  
Software status: `FROZEN_ANALYTICALLY_SYNTHETICALLY_VERIFIED`  
Physical/experimental status: unchanged; no recording or device evidence was inspected.

## Implemented boundary

The public admission route accepts only an integrity-verified `FINALIZED` Gate 1 session. The request constructor is not public and binds the manifest, exact artifact inventory, device metadata, calibration inventory, pipeline/configuration versions, raw-root digest, requested target registry, and resource budget into a deterministic cache key. Product callers cannot provide body identities, events, mechanics, acoustic components, global hypotheses, Gate 8 products, or physical values.

The staged trace distinguishes admission, timing/indexing, camera, world/identity, event/cause, mechanics, acoustics, audiovisual association, modal/vibration, global inference, mass/material targets, consistency audit, derived persistence, and result coordination. Status and failure category remain separate. Missing optional evidence, scientific refusal, non-identifiability, insufficiency, model inadequacy, resource limitation, corrupt evidence, and implementation failure cannot be conflated.

## Results and refusal semantics

Every Gate 8 entry now carries its target-local result strength; availability; units; typed uncertainty form; gauges; assumptions; dependencies; validation status; algorithm/version; derivation digest; source scientific nodes; and the exact world, camera, identity, event, mechanics, audiovisual, modal, geometry, boundary, and global condition set. All conditional hypotheses remain separate. Relative mass cannot be labelled as kilograms, a property manifold cannot become a scalar, a surviving gauge blocks an absolute value, and synthetic evidence cannot be promoted to physical validation.

The deterministic summary is sorted by typed target, canonical condition set, and entry ID. It exposes values, ratios, orderings, manifolds, alternatives, or explicit refusal reasons without generic confidence percentages or semantic guesses.

## Persistence, cache, restart, and resources

Working state is explicitly `WORKING_NON_FINAL` and contains no scientific result. Final output is written only below `scientific/<session>/<cache-key>/<execution-id>/`, outside the raw session; bytes are flushed and atomically renamed where supported, then bound by an immutable finalization record. A complete hash-binding pair is required on read. Changed raw/configuration/calibration/pipeline identity yields a cache miss; altered derived bytes or root binding are rejected. Interrupted working state can be reused only for an identical verified cache key and is never exposed as final.

Stage resources count visited video/PCM frames, camera/world/event/mechanics/acoustic/association/modal/global/target hypotheses or components, elapsed time, and estimated peak working bytes. Pruning records generated, retained, and pruned counts, reasons, score semantics, and whether exhaustive coverage was established. Any resource truncation yields `RESOURCE_LIMITED` plus incomplete hypothesis coverage and cannot finalize.

## Validation evidence

- Shared preregistered registry: 45 fixed cases, zero independent-reference outcome mismatches.
- Bypass surface: 20 caller/post-hoc insertion attempts checked.
- JVM: 422 tests in 78 suites; zero failures, errors, or skips.
- Python validation: 58 passed.
- Standalone analytic/synthetic simulation/reference scripts: 19 passed.
- Android: debug app and debug Android-test APKs assembled.
- Lint: 0 errors, 26 pre-existing warnings.

The tests cover the required refusal/failure matrix, optional branch survival, unit/gauge safety, condition retention, resource limitation, interruption, immutable finalization, stale cache, altered derived bytes, exact serialization roundtrip, and hypothesis-reordering invariance. This is analytic/synthetic software evidence only.

## Defects found and repaired

1. Frozen Gate 8 target lineage omitted material upstream world/camera/event/mechanics/association/modal/geometry/boundary conditions. The smallest additive contract/codec repair now copies those IDs from the exact frozen global hypothesis; inference and acceptance criteria are unchanged.
2. Initial coordinator serialization sorted entries during encoding, violating exact order-preserving roundtrip. Encoding now preserves the already deterministic product order; summaries remain independently canonicalized.
3. Pre-persistence execution was initially classified partial because the persistence stage had not yet run. Persistence is now an execution-following optional stage for trace completeness, while finalization still requires the derived store and its integrity record.

## Freeze decision and next task

The public production executor safely re-admits raw evidence and rejects changes after Submit, but the repository does not yet provide the Android media adapters that construct the generalized Gate 4-8 lineage chain from that admitted raw session. It therefore returns `FAILED_IMPLEMENTATION` and no bundle. This remains a functional product limitation but is outside the requested device-free analytic/synthetic freeze envelope.

The same-session internal analytic route verifies finalized session admission, exercises the staged frozen lineage chain, performs final audits, atomically persists derived-only output, and immediately verifies the finalization record. Cross-session products are refused. All frozen criteria pass, so coordinator version `1.0.0` is frozen for the bounded analytic/synthetic envelope. No physical or experimental validation status changed.

Harsh-scene campaign design has begun and is frozen as `framechanics_harsh_scene_end_to_end_v1`; it has not been executed. The exact next task is to implement the independent generator/oracle and manifest validator, freeze artifact digests, and execute development seeds only. The Android raw-to-generalized adapter remains a separate future product integration task.
