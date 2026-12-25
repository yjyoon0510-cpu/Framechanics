# Gate 3 physical-device validation protocol and status

## Scope

This protocol validates the Android Gate 3 production path on the Samsung SM-N960N running Android 10/API 29. It does not validate semantic recognition, contact/event detection, metric camera reconstruction, synchronization, or physics. One recording is integration evidence and cannot establish experimentally calibrated identity accuracy or cross-device generalization.

The authoritative frozen thresholds and completion rule remain in `docs/GATE3_VALIDATION_SPEC.md` under benchmark `framechanics_gate3_anonymous_tracking_v1`.

## Required controlled recording

1. Unlock the test device and open Framechanics.
2. Place two ordinary textured objects on a visible surface. Do not identify their semantic classes to the app.
3. Record 4–6 seconds while the objects cross in image projection without physical contact, one object is briefly hidden behind the other, and the phone undergoes a modest pan.
4. Submit normally and retain the finalized Gate 1 session plus its Gate 2 observation index.
5. Create a validation-only annotation that records anonymous pseudonyms, visible/occluded frame or PTS intervals, the crossing interval, entry/exit if present, and annotation uncertainty. Never supply this annotation to production inference.
6. Run `Gate3PhysicalSessionInstrumentedTest` against the finalized session and current application/test APKs.
7. Retain the Gate 3 product, test output, device/build identity, runtime, process-memory measurements, analyzed frame count/resolution, scratch estimate, pruning diagnostics, and before/after Gate 1/Gate 2 digest maps.
8. Score each physical criterion in the frozen specification without changing its thresholds.

## Physical acceptance checks

- The Android decoder and Gate 3 pipeline finish locally without network access or user object/count selection.
- Every decoded and tracklet observation references an exact Gate 2 video sample identity and PTS; no Camera2 frame identity is guessed.
- No collision, contact, event, semantic class, or physical parameter is emitted.
- An annotated continuation remains in the top two hypotheses through the crossing/occlusion interval.
- Ambiguous identity is retained as alternatives and `NOT_IDENTIFIABLE`, rather than forced.
- Global-motion quality, nuisance alternatives, pruning, runtime, memory, frame count, and analysis resolution are explicit.
- Gate 1 raw artifacts and Gate 2 index artifacts remain byte-identical before and after Gate 3.

## Existing static-pan integration smoke

An existing finalized Samsung session (`session_c0d24350…`) contains a largely static desk/cable scene with modest camera motion. It is useful only for decoder, indexing, bounded-memory, provenance, integrity, and false-body smoke checks; it does not satisfy the controlled crossing/occlusion protocol.

The final corrected production run analyzed all 78 exact Gate 2 samples and retained 7,488 feature observations, 1,243 tracklets, 292 motion groups, twelve short body-or-nuisance segment hypotheses, six identity-link candidates, and two global identity alternatives. It returned body count `0..4` / `NOT_IDENTIFIABLE`: the translation-only camera model cannot distinguish local perspective/parallax residuals from physical/nuisance motion in this clip, and no exact count is justified. It completed in 13,695 ms with a process-PSS delta of 17,148,928 bytes and a 2,224,800-byte raster scratch estimate. All eight Gate 1 files and six newly generated Gate 2 files were unchanged. The physical instrumented test passed in 19.972 seconds.

Retained evidence is under `validation/evidence/gate3/2026-08-12_sm-n960n_api29/static_pan_smoke/`. The source recording remains in the retained Gate 1 evidence and is referenced by digest rather than duplicated.

## Current status

The 2026-08-13 device inventory found no newer finalized recording satisfying the controlled two-body protocol; the retained inventory is `validation/evidence/gate3/2026-08-13_sm-n960n_api29/session_inventory.md`. No unsuitable recording was promoted to validation ground truth.

The 76-test JVM suite, local Python reference self-test and Kotlin comparison, build/lint checks, and final physical integration smoke have passed. Controlled Samsung session `f175d62b-3a4e-42c2-9f52-320badfd24a9` was captured, annotated in validation-only PTS/sample ground truth, and analyzed unchanged. Its decoded frames do not establish the preregistered crossing or temporary-occlusion geometry, so the real-video criteria remain `NOT_IDENTIFIABLE`; the physical setup truth (two objects, no intentional contact) is not substituted for image-identifiable tracking truth. Gate 3 is therefore `IN_PROGRESS`; its production validation status remains `IMPLEMENTED`, not `EXPERIMENTALLY_VALIDATED`.

The 2026-11-28 Nokia C300/API 31 P31 attempt
`session_fixture_9e5d6600` passed the parameterized
physical-session Android path 1/1 in 77.702 seconds and preserved all Gate 1
and Gate 2 hashes. Raw-only review shows two separately visible anonymous
objects entering projected overlap, but the occluded object does not reappear
before the recording ends. There is therefore no post-occlusion continuation
to score, and a deliberate modest camera pan is not independently established.
The attempt is retained as integration and negative protocol evidence, not an
identity-accuracy result. Its hash-bound receipt is
`validation/gate3/p33_nokia_c300_occlusion_attempt.json`; Gate 3 remains
`IN_PROGRESS` and `IMPLEMENTED`.

The subsequent P34 Nokia retry correctly included pre-overlap separation,
projected overlap, and 1.666 seconds of post-overlap two-object visibility. Its
raw-only annotation was hash-bound and committed before Gate 3 execution.
However, the recording decoded to 273 frames and therefore violated the frozen
physical-test maximum of 180 frames. Instrumentation correctly failed at that
bound. A product serialized before the assertion is quarantined, unscored, and
non-evidentiary; the threshold was not weakened and the raw capture was not
trimmed. Receipt:
`validation/gate3/p34_nokia_c300_duration_protocol_failure.json`. Gate 3
remains `IN_PROGRESS` / `IMPLEMENTED`.

P35 captured the required geometry within the frozen envelope: 157 decoded
frames, a pre-output hash-bound annotation, projected overlap, and an 18-frame
post-overlap two-object interval. The complete Android test passed 1/1 in
71.428 seconds with unchanged Gate 1/Gate 2 sources and compliant resource
bounds. The physical identity criterion nevertheless failed. A post-output
diagnostic overlay showed that neither retained top-two identity chain follows
the annotated moving-object continuation through overlap and separation;
retained states instead follow large hand/background residual regions. This is
an observation/association undercoverage result, not a reason to weaken the
criterion. Receipt: `validation/gate3/p35_nokia_c300_physical_result.json`.
Gate 3 remains `IN_PROGRESS` / `IMPLEMENTED`.
