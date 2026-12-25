# P6 audio-visual measurement candidate

P6 is a separately versioned product candidate (`0.9.0-product-candidate.6`). It does not
inherit scientific-validation claims from P5 or the frozen Rev2/V7 records.

## Evidence boundary

The app accepts two local-session origins:

- `CAMERA2_CAPTURE`: the existing Camera2 video and independently captured PCM artifacts.
- `IMPORTED_MEDIA`: a system-picker URI copied once into an app-local immutable raw artifact.

Every P6 submission admits only a finalized session whose raw artifacts pass length and SHA-256
verification. Imported media explicitly records missing Camera2 metadata; it is not relabeled as
a device capture. P6 results are separately persisted and integrity-bound to the raw manifest
and every raw artifact hash. A bad result hash or changed raw artifact fails restoration closed.

## Current measurement model

P6's production path is deliberately Tier 1:

- bounded streaming PCM analysis produces acoustic transient candidates with timing intervals,
  local relative support, spectrum/attack diagnostics, discontinuities, and clipping warnings;
- imported media can receive bounded coarse image-space frame-difference observations around
  retained candidates;
- hypotheses retain source-unresolved and audio-video-offset uncertainty branches;
- visual temporal proximity never establishes contact, collision, participant identity, or a
  calibrated probability.

Camera2's separately captured PCM and video clocks are not fused unless a calibrated relation is
present. Imported container tracks share presentation timestamps, but physical timing offset is
still reported as unresolved. Coarse visual sampling does not supply anonymous-body tracking.

## Explicitly withheld

P6 does not report absolute mass, force, energy, material identity, calibrated event probability,
metric kinematics, collision confirmation, or physical contact time. Those outputs remain
`NOT_IDENTIFIABLE`/unavailable without the independent observations, geometry, timing relation,
and validation required by the scientific specifications.

## Validation status

The bounded acoustic and fusion components have deterministic synthetic JVM tests for impulsive
signals, discontinuities, clipping, bounded retention, unresolved-source behavior, and the
audio-visual non-contact invariant. This is implementation/synthetic evidence only. Real-media
product smoke testing and independent scientific physical validation remain separate work.

## P7 measurement-engine audit (2026-10-06)

P7 is a separately versioned successor candidate.  The table records implemented scope, not
experimental validation.  `FEATURE_TRACKLET` is intentionally weaker evidence than an anonymous
body hypothesis and cannot enable pair mechanics.

| Capability | Status | Current boundary |
|---|---|---|
| Acoustic candidate generation | IMPLEMENTED_AND_TESTED | streaming adaptive energy rise, spectral flux, band novelty, attack/crest behavior and capped alternatives |
| Acoustic quality/SNR assessment | IMPLEMENTED_AND_TESTED | local relative SNR/noise and clipping diagnostics; no calibrated probability |
| Event-time interval | IMPLEMENTED_AND_TESTED | PCM/PTS candidate interval widened for low SNR and declared A/V alignment uncertainty |
| Audio/video offset | PARTIAL | bounded offset interval is propagated; it is not calibrated or learned from a single recording |
| Visual object trajectories | PARTIAL | imported-video exact-codec-PTS feature tracklets; no production body assembler or semantic identity |
| PTS velocity fitting | IMPLEMENTED_AND_TESTED | weighted pre/post image-plane fits use decoder PTS and preserve fit intervals |
| Pre/post segmentation | IMPLEMENTED_AND_TESTED | candidate-centered bounded windows; insufficient visible samples fail closed |
| Camera motion compensation | PARTIAL | accepts independently supplied translation; rotation and automatic camera estimation are withheld |
| Object-pair attribution | PARTIAL | retains explicit anonymous-body pair alternatives in the core; production feature tracklets do not claim bodies |
| Multi-hypothesis / ambiguity | IMPLEMENTED_AND_TESTED | all admissible pairs survive with deterministic ordering; no uncalibrated winner is declared |
| Image-plane velocity / closing / direction change | IMPLEMENTED_AND_TESTED | px/s only, with trajectory and uncertainty provenance |
| Restitution / relative mass ratio | IMPLEMENTED_AND_TESTED | synthetic-core only when anonymous bodies, image normal and isolated common impulse diagnostics are admissible |
| Uncertainty propagation | PARTIAL | localization-fit, candidate and declared clock-offset intervals propagate; no calibrated posterior or camera covariance |
| Long-video two-pass | IMPLEMENTED_AND_TESTED | bounded audio/visual pass-one windows and capped exact-PTS pass-two decode; imported visual windows exclude audio nomination and use bounded deterministic coverage for long activity gaps |
| Imported VFR handling | IMPLEMENTED_AND_TESTED | second-pass trajectory timestamps come from MediaCodec PTS, not nominal FPS |
| Missing audio | IMPLEMENTED_AND_TESTED | bounded visual activity can nominate a visual-only window; output remains source/interaction unresolved where appropriate |
| Structured persistence/presentation | IMPLEMENTED_AND_TESTED | versioned JSON persists trajectories, candidates, hypotheses, measurements, withholds and raw-hash binding; UI renders a concise structured summary |

### P7 retained scientific boundary

The implementation may report only image-space observations and conditional, model-dependent
Tier-2 quantities when an upstream caller supplies actual anonymous-body hypotheses.  The current
import adapter supplies feature tracklets, so production imports can expose PTS image-space
velocities but do **not** elevate tracklets to bodies or report restitution/mass ratio.  Absolute
mass, force, energy, material, metric kinematics, calibrated probabilities, camera rotation and
numeric camera covariance remain withheld.

## P10 deterministic digital characterization (2026-10-08)

The accepted P10 source was characterized with 76 deterministic P6/P7 rows and 25 independent
idealized Tier-2 body-model rows. The durable per-case records are
`validation/evidence/p10_temporal_generalization_20261008`. This is validation of known decoded
PCM/PTS and synthetic image coordinates, not a physical-world accuracy claim.

For clean, translated, gain-varied, hop-phase, decoded-buffer-boundary, and nonzero-PTS PCM
rows, retained sample-local onsets had a signed error of `-125 us` (one 8 kHz sample), with all
applicable truth intervals covered. The tested two-event resolution boundary was 80 ms: 40 and
60 ms rows were intentionally represented as unresolved close support, while 80 ms through
500 ms rows retained both events. Under a deliberately low-SNR low-frequency background the
extractor produced no candidate rather than a precise timestamp. Plausible quieter events
survived before, after, and among louder distractors. A start-of-stream source-unresolved
candidate can still be retained as an alternative and is never contact confirmation.

Exact-PTS image-space velocity rows were exact for two irregular PTS schedules and had errors
of `-0.209 px/s` (pre) and `+0.749 px/s` (post) for the moderate deterministic-noise schedule.
The 25 idealized anonymous-body cases had maximum numerical restitution error
`1.56e-15` and relative-mass-ratio error `6.67e-15`; those quantities remain synthetic-core only.

Consequently, the product may present source-unresolved media-relative acoustic candidate time
and interval, audio quality diagnostics, feature-tracklet `px/s` motion/direction observations,
and retained alternatives as `VALIDATED_DIGITAL_MEASUREMENT` within these tested digital
conditions. They are not real contact truth, SI velocity, body mechanics, mass, force, energy,
material identity, calibrated probability, or camera covariance; those remain withheld.

## P11 product presentation boundary (2026-10-08)

P11 is a separately versioned presentation/lifecycle candidate. It renders only fields already
persisted by the P6/P7 result contract: retained source-unresolved acoustic-event intervals,
PTS-fitted feature-tracklet image-space motion and fit intervals, interaction alternatives, and
explicit withholdings. The UI states that timing agreement does not establish physical contact,
that a feature tracklet is not a physical-body identity, and that unavailable metric quantities
remain unavailable without physical scale. It separately labels an integrity-admission failure
as invalid media/session evidence and an admitted result with no retained evidence as no usable
event evidence.

P11 adds no observation, candidate, fusion, timing, threshold, or mechanics inference. It does
not change the P10 digital characterization or inherit it as a P11 physical validation claim.
The lifecycle guard prevents starting Record, Upload, or another Analyze operation while a local
analysis is active; persisted results remain raw-hash-bound and fail closed on tampering.
The active Submit/store path also refuses a manifest session ID that differs
from its directory, duplicate artifact identities or canonical paths, and
analysis directories that escape the local derived root. History applies the
same identity binding before showing a saved result. These are integrity
guards, not evidence that physical accuracy was established.

On 2026-10-20, ordinary Nokia C300 product smoke checks exercised P11's real system-picker
import, immutable fixture import, Camera2/AudioRecord capture, one-at-a-time analysis guard, and
force-stop/background restoration. They confirm local product behavior and presentation only.
They do not establish real contact, metric accuracy, a calibrated timing relation, mechanics, or
any REAL/held-out/physical-validation status.

## Near-black visual admission (RC2 candidate)

The RC1 Nokia test capture exposed a false-positive visual path: 390 decoded frames
of a nearly black scene (sampled 8-bit luma 99th percentile at most 15)
produced two short anonymous image-motion trajectories. Their apparent motion
cannot be separated from sensor/compression noise by the current tracker.

The bounded visual-activity prepass now also records a sampled luma 99th
percentile for each retrieved frame. If at least four frames were assessed and
**every** assessed frame has 99th-percentile code value at most 24, Submit
withholds visual motion, trajectories, body/contact branches, and image-space
physics. Audio observations may remain, with their source unresolved. The
result carries the sampled maximum, sample count, threshold, and an explicit
`IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT` refusal. Original media is unchanged.

This is a conservative near-black refusal, not a general visual-quality score
or a calibrated noise model. Sparse bright motion between the bounded samples
can be missed; the refusal does not assert that no physical motion occurred.
The threshold was checked against the exposed RC1 dark recording and bright
development fixtures, not a held-out population. Device replay and independent
low-light validation are pending for the RC2 candidate.

## Physical accuracy display boundary (2026-12-17)

P6 Results now retain a visible `Physical accuracy status: UNVALIDATED` line.
Conditional relative-mass and image-plane restitution outputs are labeled as
experimental and model-dependent; anonymous image-region motion is named as
such. This wording preserves measured pixel/audio observations while separating
digital regression status from real-world object identity and physical
measurement accuracy. The current supported scope and quantitative tracker
limits are in [SUPPORTED_OPERATING_ENVELOPE.md](SUPPORTED_OPERATING_ENVELOPE.md).


### P7 imported-media luma sampling

The imported-video P7 extractor samples the decoded luma plane directly into the same bounded analysis raster used by SparseFeatureTracker (at most 320x180). The sample locations must remain byte-identical to the previous full-crop copy followed by GrayFrame.downsample; crop origin, row stride, pixel stride and source-to-analysis scale remain part of the observation mapping. This avoids allocating a full-resolution luma array that would immediately be reduced. It is an implementation optimization only: it does not change feature-to-body semantics, event identity, or physical validation status. Device trajectory parity and C300 latency improvement remain required validation gates for this implementation.
