# Framechanics supported operating envelope

Status: RC4 is the current verified Android baseline. The envelope below
separates product behavior from accuracy validation; it is not a release
declaration for a new APK.

## Supported use

Framechanics is currently useful as a local recorder/importer and evidence
review tool. It preserves source media, analyzes available audio and video,
stores results locally, and restores Results/History after navigation or app
restart. RC4 device checks cover those workflows; they do not establish the
accuracy of physical measurements.

For recordings with adequate visual information, the app can report source-time
image-space positions, displacement, and fitted pixel-per-second motion for
feature tracks or anonymous image regions. These values describe image
observations under the selected tracking model. They do not establish that a
region is one physical object, that identity survived an overlap, or that
pixel motion equals world motion. Camera movement, parallax, transparency,
blur, occlusion, reflections, shadows, and hands can invalidate that
interpretation.

Audio results may include source-unresolved transient intervals and persistent
spectral components. A frequency or decay fit is not assigned to a body,
material, stiffness, or mass without separate evidence.

## Experimental outputs

Conditional image-plane rebound, restitution, or relative-mass results remain
model-dependent experimental estimates. They rely on admitted track,
participant, contact, calibration, and mechanics assumptions. Their numerical
intervals describe the stated fit, not calibrated real-world accuracy. Product
presentation must label them as experimental/conditional and state that
physical accuracy is UNVALIDATED.

## Unavailable or withheld

- Metric position or velocity without independently admitted scene scale and
  camera geometry.
- Confirmed object identity where appearance, visibility, or target-exclusive
  support is inadequate.
- Confirmed contact, impact, or event ordering from image/audio coincidence
  alone.
- Absolute mass, energy, or force without their independent calibration and
  identifiability conditions.
- Whole-object mass from acoustic frequency alone.

`UNKNOWN`, `NOT_IDENTIFIABLE`, and `INSUFFICIENT_DATA` remain valid results.

## Reconstruction evidence and release limits

RC4's reserved DAVIS evaluation measured 50/313 moving mask-instance pairs
covered by eligible P23 image regions and 45/313 adjacent identity continuations.
These are image-mask correspondence measures, not physical-object tracking
accuracy. The separate development alternatives receipt found that temporal
grouping and dense flow increase coverage but produce excessive unmatched or
ambiguous proposals and weak localization; no method qualified for production.

A fixed-default MOG2 foreground proposal comparator was also measured on the
three development sequences. It covered 534/598 visible annotated mask frames,
but emitted 18,252 region states: 14,919 centers were outside all annotation
masks, and 463 annotated instance-frames had multiple candidate centers. The
unmatched count is only a diagnostic because the annotations may be
incomplete. The scale of the proposals and duplicates is nevertheless
incompatible with a reliable automatic body reconstruction. See
`validation/real_object_discovery/mog2_motion_regions_dev_v1.json`.

No production tracker is promoted. RC4 remains the unchanged verified baseline;
its valid product claim is local evidence collection and qualified
image/audio observation, not reliable general-purpose physical-object
reconstruction. Metric motion, contact accuracy, and mass accuracy remain
UNVERIFIED. No user-conducted physical experiment is required for this
development phase; public or existing evidence may narrow these limits but
must not be represented as stronger than its annotations and calibration.

## RC6 scoped-device update (2026-12-17)

RC6 (version code 39) now passes scoped non-destructive Android device validation on Nokia C300 [device serial redacted]. The corrected Results screen shows “Analysis in progress” during live camera analysis, completed Results persist, and History restores after force-stop/restart. This adds functional workflow evidence only. RC4 remains preserved as the scientific baseline; RC6 does not improve object reconstruction or validate image-space center/velocity, metric motion, contact, or mass accuracy. See `validation/release/rc6_candidate.json` and `validation/release/rc6_device_result.json`.
## Independent existing-recording image-space diagnostics (2026-12-17)

Two previously analyzed bright phone clips were manually annotated from raw frames before scoring. In the first, the P23 region center fell inside the moving bottle envelope on 4/15 fixed visible samples, with 0/15 within 5 px of the approximate visible-silhouette center; conditional center RMSE was 32.08 analysis px (n=4). In the second, P23 had 0/15 target-envelope matches. A fixed-default MOG2 proposal comparator reached 13/15 envelope coverage on both clips but produced 12,091 / 9,795 region states and 2,347 / 1,822 fragmented IDs; same-ID continuity over the manual sample grid was 0/14 and 1/14. These single-target, one-annotator, previously exposed clips are diagnostic only. They do not establish physical-body, metric-velocity, contact, or mass accuracy. The MOG2 result is not promoted. Detailed uncertainty, per-frame outcomes, source hashes, and limitations: `validation/real_object_discovery/existing_bottle_manual_reference_v1.json` and `existing_bottle_2_manual_reference_v1.json`.