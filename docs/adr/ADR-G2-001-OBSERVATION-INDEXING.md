# ADR-G2-001: Read-only observation indexing and ambiguous camera/media association

- Status: accepted; physical production/reference comparison complete for the Samsung SM-N960N/API 29 indexing envelope
- Date: 2026-08-12
- Scope: Gate 2 only

## Problem

Gate 2 needs sample-level media timing and sidecar indices without changing a Gate 1 recording or silently converting unlike clocks into one timeline. Android's public media API exposes presentation timestamps but not every ISO-BMFF timing field. The retained Gate 1 capture also has no encoder-buffer identifier tying a Camera2 result to an MP4 sample.

## Alternatives considered

1. Use frame index divided by nominal FPS. Rejected because achieved frame intervals are observed to vary and nominal FPS is configuration, not time.
2. Pair Camera2 results and encoded samples by ordinal. Rejected because start/stop buffering, dropped output, and repeated cadence make ordinal equality unproven.
3. Parse MP4 boxes directly in production. Deferred because a new production parser would increase compatibility, security, and maintenance burden. A bounded, dependency-free parser is retained only as independent local validation tooling.
4. Use Android `MediaExtractor` for production sample enumeration, preserve unavailable fields as unavailable, and retain candidate associations. Selected.

## Decision

- Admit only supported-major, `FINALIZED` Gate 1 manifests after every declared artifact passes path, size, and SHA-256 verification.
- Treat the raw session as immutable. Write regenerable JSON/JSONL products only to a caller-supplied derived root outside the source session.
- Use `MediaExtractor` in Android production code for video track format, extractor traversal identity, sample presentation time in microseconds, sample size, and flags. Preserve original timescale, decode time/order, and composition offset as explicit missing evidence because that API does not expose them.
- Use strategic `MediaMetadataRetriever` checks as decode diagnostics only. Its time-seek result does not prove exact sample identity and no decoded raster is persisted.
- Preserve Camera2 capture-start, total-result, and failure records. Interpret `SENSOR_TIMESTAMP` as first-active-array-row exposure start; preserve exposure duration, frame duration, and rolling-shutter skew without selecting a single corrected frame time.
- Preserve clock domains separately. A documented common Android timebase produces `DOCUMENTED_COMPARABLE`, not a measured offset, drift, latency, or synchronization map.
- Compare Camera2 and MP4 adjacent timing intervals only to generate relative-score ordinal-offset candidates. The score is not a probability. Multiple viable offsets, gaps, or insufficient cadence yield ambiguity/insufficient evidence; no mapping is applied.
- Stream JSONL sidecars and store compact timestamp/summary state. Do not resample, interpolate, filter, integrate, or fuse IMU/audio timing.

## Rationale

This is the smallest Android-native design that exposes the evidence Gate 2 can actually observe while keeping stronger timing claims reversible. It prevents convenient ordinal or nominal-rate assumptions from becoming undocumented synchronization.

## Consequences and limitations

- The Android index is less container-detailed than the local ISO-BMFF reference: MP4-native timescale, DTS, and composition offsets are absent from production output.
- A `UNIQUE_CANDIDATE`, if one occurs, is at most `WEAKLY_IDENTIFIABLE`; it is not a measured clock relation.
- The retained Samsung sessions produce eight near-equivalent candidates each and are `ASSOCIATION_AMBIGUOUS`.
- Exact Camera2-to-encoded-sample identity requires stronger capture evidence such as recorded buffer identity or a controlled optical marker and device-specific offset/drift characterization.
- API 29 does not provide the API 34 readout-start capability field or API 33 output timestamp-base control used by newer devices.

## Required validation

- Deterministic contract, integrity, indexing, corruption, timestamp pathology, and association tests.
- Independent reference parsing of retained MP4 files.
- On-device `MediaExtractor` and strategic-decode comparison against the reference index.
- Repeated physical-device coverage before any device-independent claim.

## Authoritative API sources

- Android [`MediaExtractor`](https://developer.android.com/reference/android/media/MediaExtractor): `getSampleTime()` is presentation time in microseconds; sample flags and sizes are separately exposed.
- Android [`CaptureResult`](https://developer.android.com/reference/android/hardware/camera2/CaptureResult): `SENSOR_TIMESTAMP`, timestamp-source, exposure, frame-duration, and rolling-shutter-skew semantics.
- Android [`CameraCharacteristics`](https://developer.android.com/reference/android/hardware/camera2/CameraCharacteristics): readout timestamp capability is API 34.
- Android [`OutputConfiguration`](https://developer.android.com/reference/android/hardware/camera2/params/OutputConfiguration): encoder/recorder timestamp-base behavior and newer API 33 controls.
