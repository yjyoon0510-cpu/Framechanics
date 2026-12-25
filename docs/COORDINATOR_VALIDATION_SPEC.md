# End-to-end scientific result/refusal coordinator validation specification

Status: frozen analytic/synthetic software envelope as of 2026-08-22. No recording, device, physical, or experimental validation was performed or authorized.

## Role and boundary

The coordinator executes or admits the canonical scientific DAG after a strict finalized-session admission, preserves every scientifically admissible branch, exposes the strongest valid result per target, and persists only finalized derived science outside immutable Gate 1 storage. It introduces no physical model, observation, calibration, semantic prior, hypothesis preference, or confidence percentage.

The public Submit request is constructed only by verifying a finalized Gate 1 session directory with its manifest, artifact inventory, hashes, device/session metadata, pipeline/configuration versions, calibration digest, and deterministic raw-root digest. It cannot contain caller-created intermediate products. Analytic tests may inject canonical stage adapters only through module-internal test hooks; that route is unavailable to product callers and cannot claim physical-purpose evidence.

## Stages and status taxonomy

The explicit DAG contains Gate 1 admission, Gate 2 indexing/timing, camera, world/Gate 3, Gate 4 event/cause, Gate 5 mechanics, Gate 6 acoustics, audiovisual association, modal/vibration, Gate 7 global inference, Gate 8 target inference, consistency audit, persistence, and coordinator finalization.

Stage status is one of `NOT_STARTED`, `ADMITTED`, `RUNNING`, `COMPLETE`, `PARTIAL`, `NOT_APPLICABLE`, `NOT_IDENTIFIABLE`, `INSUFFICIENT_DATA`, `MODEL_INADEQUATE`, `REFUSED`, `RESOURCE_LIMITED`, or `FAILED_IMPLEMENTATION`. Failure category separately distinguishes scientific refusal, implementation failure, resource limit, corrupt evidence, unsupported-device evidence, model inadequacy, non-identifiability, and insufficient data. Optional-modality absence and scientific abstention are never implementation failures.

## Result contract

Each entry binds a typed target, strength, condition set, source scientific nodes, Gate 8/root digest when applicable, body/topology/event/model/association/modal/geometry/boundary scope, typed units, uncertainty form, gauges, assumptions, dependencies, identifiability, validation status, algorithm/version, derivation hash, and pruning/exhaustiveness state. Missing targets are represented by an explicit availability status (`NOT_REQUESTED`, `NOT_APPLICABLE`, `NO_EVIDENCE`, `NOT_IDENTIFIABLE`, `REFUSED`, or `MODEL_INADEQUATE`) rather than a zero/null physical value.

The strength ordering is target-local: absolute value, relative value, bounded value, ordering, identified combination, manifold, multiple conditional alternatives, then scientific refusal/insufficiency/inadequacy. It is never used to select a global hypothesis or discard a weaker valid result.

## Safety invariants

- relative mass is never labelled kilograms;
- image coordinates are never metric length;
- microseconds are never seconds without a declared conversion;
- normalized mode amplitude is never displacement;
- digital PCM is never pascal;
- `E/rho` is never `E`;
- generalized inertia is never translational mass;
- an event candidate is never confirmed contact;
- a transient is never automatically impact;
- compatibility is never ownership;
- a surviving gauge blocks the corresponding absolute value;
- discrete alternatives are never averaged by default;
- later results retain all material upstream conditions, refusals, conflicts, validation state, dependencies, and pruning.

## Persistence and cache

Derived paths are `scientific/<session>/<pipeline-cache-key>/<execution-id>/`. The cache key covers the raw-root digest, pipeline/configuration versions, calibration digest, and exact admitted upstream root digest where present. Working checkpoints are explicitly non-final and contain no finalized scientific payload. Finalization writes canonical bytes to a temporary file, fsyncs, atomically renames where supported, then writes a hash-binding finalization record. Existing finalized output is immutable. Restart may reuse only integrity-verified deterministic nodes with an identical cache key. Raw/session roots are never written.

## Resource and pruning requirements

The execution report tracks visited video/PCM frames, hypothesis/component/target counts across every stage, estimated peak working memory, per-stage and total elapsed time, and generated/retained/pruned counts plus reasons and score semantics. Limit-triggered truncation yields `RESOURCE_LIMITED` and `INCOMPLETE_HYPOTHESIS_COVERAGE`; it never masquerades as exhaustive completion.

## Preregistered cases

The shared `testdata/coordinator/cases_v1.json` registry contains at least 45 cases spanning identified/relative/bounded/ordering/manifold results; conditional and multimodal alternatives; every required upstream refusal; missing optional modalities; conflict/covariance/resource/interruption/cache/integrity/session/bypass failures; exact constraints; unit/gauge safety; and deterministic ordering. Expected stage, finalization, and output semantics are fixed before production implementation.

## Freeze criteria

Freeze requires strict Submit admission, canonical staged execution hooks, immutable raw roots, derived-only atomic finalization, distinct working/final states, cache invalidation, refusal/ambiguity propagation, target-local strength, unit/gauge/promotion audits, visible conflicts/inadequacy/pruning/resource limits, validation separate from identifiability, mandatory lineage, 40+ shared cases, full refusal matrix, 20 bypass attempts, metamorphic invariants, roundtrip integrity, independent reference agreement, and full JVM/Python/reference/APK/lint success. Physical status remains pending.

## Frozen result

All criteria above pass for the bounded device-free analytic/synthetic envelope. Evidence is recorded in `SCIENTIFIC_COORDINATOR_STATUS.md`: 45 shared cases, 20 bypass attempts, 422 JVM tests in 78 suites, 58 Python tests, 19 standalone references, both debug APKs, and lint with zero errors. The public production media adapter remains explicitly unimplemented and cannot emit or persist a partial product; device execution was not required by this slice. No acceptance criterion or physical/experimental status changed.
