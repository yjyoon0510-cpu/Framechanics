# Production raw-evidence adapter

Status: implementation started; structurally unverified.

## Purpose and admission

The production adapter is the only Submit entrypoint from an Android capture session into scientific orchestration. It accepts a session directory only through `SubmitScientificExecutionAdmission`, which reuses `Gate2SessionReader` to require a supported, `FINALIZED` manifest; safe artifact paths; required video and Camera2 metadata; and valid byte-length/SHA-256 evidence. It re-admits before execution, so a changed raw session fails closed.

The adapter has no API that accepts bodies, object classes, events, contacts, kinematics, mechanics, acoustic components, global hypotheses, mass/material targets, evaluator labels, oracle data, or a precomputed scientific result.

## Transport contract

`org.framechanics.production_raw_evidence` `1.1.0` is a derived transport summary, created only from an admitted Gate 1 session and its exact Gate 2 observation index. It binds:

- raw-manifest and artifact-inventory digests;
- the exact indexed video sample stream and its PTS clock domain (not nominal FPS);
- all retained Camera2-to-MP4 association candidates, status, identifiability, and relative-score semantics, with `mapping_applied=false`;
- Camera2 metadata artifact integrity;
- PCM artifact integrity, sample rate/channels/frame count and its clock domain;
- accelerometer/gyroscope (and any other indexed sensor) stream identity, units, Android sensor coordinate frame, timestamps/clock-domain provenance, artifact digest, and missing-data state;
- every indexed clock domain and relation, including unassociated/reset/offset/drift states and whether any mapping was actually applied;
- Gate 2 missing evidence and, when Gate 3 succeeds, its explicitly candidate-scoped visual count diagnostic and scene-count identifiability. Legacy unscoped Gate 3 products retain their product digest and `LEGACY_UNSCOPED` marker, but the adapter does not export their numerical count as an authoritative scene bound.

The transport is not a camera pose, synchronization transform, body identity, event, impact, mode, material, or mass inference. It does not contain semantic object categories.

## Current execution boundary

Production Submit now performs raw admission, actual Android `MediaExtractor` indexing, Camera2/audio/IMU sidecar indexing, and Gate 3 anonymous visual observation extraction. It passes all of those channels into the transport and execution trace.

The frozen camera inverse requires a typed calibrated clock relation and camera calibration. Raw capture/index evidence commonly establishes neither. The adapter therefore records `NOT_IDENTIFIABLE`, preserves candidate mappings and missing calibration, and withholds the camera-to-world handoff. Gate 4 through Gate 8 then receive explicit refusal/not-applicable trace records; no event, contact, body acceleration, audiovisual association, scale, or mass is fabricated. PCM remains preserved for the future independently admissible Gate 6 boundary; phone IMU remains device/camera evidence, never body acceleration.

This is intentional fail-closed behavior. A complete result bundle is not persisted unless the frozen coordinator can receive a valid later chain.

## Lineage and resources

The trace begins at the Gate 1 manifest and Gate 2 observation-index digest, retains raw-source hashes, and refers to the Gate 3 product digest. Derived Gate 2 and Gate 3 runs are written outside the raw session roots. Large media are indexed/decoded through existing streaming components; the transport holds identifiers/digests and summaries rather than duplicate media bytes.

No raw evidence is overwritten. Resource exhaustion must surface through the existing trace/resource state rather than by sampling away timestamps, alternatives, or uncertainty.

## Required next extension

Before the adapter may claim a full `raw-session -> generalized Gates 3–8` execution, it needs a lineage-bound camera measurement adapter that can express unavailable calibration/clock mapping as typed nonnumeric evidence accepted by the frozen camera/world boundary. That extension must not encode an arbitrary zero offset, one-to-one Camera2/MP4 alignment, default intrinsics, metric scale, or a semantic object prior. PCM and IMU adapters must likewise reach their existing typed admissions only with their exact raw artifacts and valid cross-clock/progression evidence.
