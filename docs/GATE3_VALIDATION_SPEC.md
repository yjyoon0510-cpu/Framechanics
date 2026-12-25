# Gate 3 pre-registered validation specification

## Registration

- Benchmark ID: `framechanics_gate3_anonymous_tracking_v1`.
- Schema/version under test: to be selected after this registration; any material algorithm, threshold, or operating-envelope change requires benchmark version 2 and a full rerun.
- Registration date: 2026-08-12.
- Registration state: **FROZEN BEFORE PRODUCTION ALGORITHM SELECTION OR TUNING**.
- Gate boundary: anonymous image observations, tracklets, body/nuisance hypotheses, global-motion evidence, visibility/occlusion, lifecycle, and ambiguous reconnection only. Collision/contact/event, acoustics, physical parameters, semantic recognition, final camera pose, and cross-modal synchronization are excluded.
- Required upstream evidence: a verified Gate 2 `org.framechanics.observation_index` plus immutable Gate 1 media. Video observations use Gate 2 sample IDs and presentation times; Camera2 frame IDs are never guessed.

## Scientific claim and operating envelope

Gate 3 may claim only that the implementation forms reproducible **image-space anonymous motion and identity hypotheses** from local video evidence, with explicit observation quality and unresolved alternatives. A body hypothesis is latent and a tracklet is observation evidence. Neither is a semantic object, a physical event, or a metric-world trajectory.

The version-1 synthetic envelope is deliberately small and deterministic:

- 0–8 simultaneously visible bodies, 12–90 frames, and variable observed frame intervals of 20–100 ms;
- 160×120 or 320×180 analysis rasters, with coordinates retained in the decoded-image frame;
- arbitrary non-semantic textured shapes, including non-circular and rotating patterns;
- 8–48 usable local features per visible body in clean cases;
- body image displacement up to 10 px/frame and dominant translation up to 5 px/frame;
- temporary partial/complete occlusion lasting 1–12 frames;
- localization perturbation 0–1.5 px standard deviation, feature loss up to 40%, frame loss up to 20%, and declared blur/contrast/compression-like degradation;
- one dominant translation model may be evaluated, but parallax and foreground dominance are required negative controls and must lower model quality rather than be called fully corrected.

This envelope does not establish subpixel accuracy, metric geometry, 3D identity, semantic relevance, exact rolling-shutter correction, or broad real-video generalization.

## Frozen fixture families

Each fixture has a stable seed, Gate 2-like sample ID/time table, decoded-image frame ID, feature/region ground truth, body identity, visibility state, nuisance role, and expected identifiability. Ground truth is validation-only and is never supplied to production inference.

| ID | Case | Required behavior |
|---|---|---|
| `G3-C00` | Empty/static scene | zero body hypotheses; background evidence allowed |
| `G3-C01` | One moving body, stationary background | one persistent body; no identity ambiguity |
| `G3-C02` | Two separated bodies | two persistent bodies |
| `G3-C03` | Three bodies with different speed/direction | three persistent bodies |
| `G3-C04` | Six bodies | open count; no fixed-two assumption |
| `G3-C05` | Distinguishable crossing without contact | preserve both identities; emit no event/contact field |
| `G3-C06` | Indistinguishable symmetric crossing | retain at least two reconnection/global identity hypotheses; identity `NOT_IDENTIFIABLE` |
| `G3-C07` | Short occlusion with distinctive motion/appearance | reconnect when uniquely supported; uncertainty grows while hidden |
| `G3-C08` | Symmetric ambiguous occlusion | retain both exchange/no-exchange explanations; no forced winner |
| `G3-C09` | Mutual occlusion/temporary merge | represent `MERGED_OBSERVATION`; preserve post-merge alternatives |
| `G3-C10` | Entry and exit | explicit birth/exit; no observation invented outside frame |
| `G3-C11` | Stationary body later moves | allow later body birth and a link to prior stationary support; no requirement to enumerate every stationary object |
| `G3-C12` | Fragmented evidence for one body | no automatic permanent duplication; split evidence remains support alternatives |
| `G3-C13` | Temporary blur, apparent-scale change, and partial boundary loss | lower localization/tracklet quality; avoid automatic multi-body split |
| `G3-C14` | Appearance change from rotation/illumination/perspective | fixed template is not authoritative; orientation-relevant evidence retained |
| `G3-C15` | Uniform camera pan | dominant motion represented; at most one false persistent-body birth |
| `G3-C16` | Parallax/two-depth background | global-model quality `POOR` or equivalent; no perfect-stabilization claim |
| `G3-C17` | Distractor/nuisance motion | nuisance/body-candidate alternative representable; not forced into the experimental-body set |
| `G3-C18` | Shadow/reflection/screen-like nonrigid motion | represent uncertain/nuisance evidence without semantic classification |
| `G3-C19` | Missing frames and irregular timing | use Gate 2 PTS; no nominal-FPS reconstruction |
| `G3-C20` | Significant rolling-shutter metadata plus rapid motion | preserve the source reference and issue degraded-quality warning; no correction claim |

The requested cases A–L map to this table: single body (`C01`, `C13`), multiple bodies (`C02`–`C04`), crossings (`C05`–`C06`), temporary occlusion (`C07`–`C08`), mutual occlusion (`C09`), split evidence (`C12`–`C13`), distractors (`C17`–`C18`), near-identical objects (`C06`, `C08`), appearance change (`C14`), entry/exit (`C10`), stationary-then-moving (`C11`), and camera motion (`C15`–`C16`).

## Adversarial degradation matrix

The deterministic matrix varies one factor and selected interactions around the clean cases:

- usable feature count per body: 48, 24, 12, 6, 2;
- Michelson-like contrast proxy: 1.0, 0.5, 0.25, 0.1;
- localization noise standard deviation: 0, 0.25, 0.75, 1.5 px;
- box/quantization compression proxy: none, 2-bit, 4-bit, 8×8 blocking;
- directional blur length: 0, 3, 7, 11 px;
- frame interval: 20, 33.333, 50, 100 ms with ±20% deterministic jitter;
- missing frames: 0%, 10%, 20%; feature loss: 0%, 20%, 40%, 75%;
- partial/full occlusion: 1, 4, 8, 12 frames;
- camera translation: 0, 2, 5 px/frame; parallax differential: 0, 1, 3 px/frame;
- appearance similarity: distinct, similar, identical;
- crossing speed: 2, 5, 10 px/frame; minimum spacing: 20, 8, 0 px;
- interactions: blur+crossing, parallax+camera pan, fragmentation+occlusion, identical appearance+missing frames.

Perfect tracking is not required outside the clean envelope. Required behavior under severe degradation is an explicit low-quality/insufficient/ambiguous status, never fabricated certainty.

## Metrics and frozen thresholds

Metrics are computed per fixture and stratified by case; no single aggregate can hide an ambiguity failure.

| Metric | Version-1 acceptance threshold |
|---|---|
| Clean localization error | median ≤1.0 px and 95th percentile ≤2.5 px on synthetic rasters where a localization estimate is emitted |
| Clean tracklet link recall | ≥0.90 over visible ground-truth feature links in `C01`–`C05` |
| Clean false tracklet-link rate | ≤0.05 in `C01`–`C05` |
| Clean body count | exact persistent count in `C00`–`C04`; no hard-coded maximum at six |
| Distinguishable crossing | 0 forced identity switches in `C05`; the ground-truth continuation retained top-1 |
| Symmetric crossing/occlusion | ≥2 mutually exclusive hypotheses retained in `C06` and `C08`; ground truth in top-2; primary identity status `NOT_IDENTIFIABLE` |
| Supported short occlusion | ground-truth reconnect retained top-1 in `C07`; predicted uncertainty/extent is non-decreasing through the unobserved interval |
| Temporary merge | merged state present in `C09`; ≥2 post-merge identity alternatives retained when symmetric |
| Entry/exit | 0 invented visible observations before entry or after exit; termination reason is not physical death |
| Fragmentation | ≤1 false permanent body after evidence reunifies in `C12` |
| Uniform camera pan | dominant-motion status usable and ≤1 false persistent-body birth in `C15` |
| Parallax negative control | `GLOBAL_MOTION_MODEL_POOR` (or equivalent) in `C16`; no applied perfect correction claim and no anonymous-body candidate derived from uncorrected raw global flow |
| Nuisance representation | `C17`–`C18` retain nuisance/uncertain alternative and do not require a semantic class |
| Timing/provenance | 100% of emitted tracklet observations reference a Gate 2 video sample ID/PTS and no Camera2 frame ID is synthesized |
| Score semantics | 100% of identity/body association weights declare `RELATIVE_SCORE` unless a later version is empirically calibrated |
| Ambiguity false-confidence rate | 0/required symmetric fixtures collapsed to one definitive identity |
| Correct-hypothesis top-K recall | 1.0 at K=2 for `C06`, `C08`, and symmetric `C09` |
| Pruning | top two alternatives retained; every removal records deterministic reason and score; correct top-2 hypothesis never pruned in registered fixtures |
| Reproducibility | byte-identical derived JSON for repeated runs with identical fixture, configuration, and seed, excluding explicitly declared run IDs/timestamps |
| Host performance | 90-frame 320×180 synthetic-raster case ≤10 s and peak scratch estimate ≤96 MiB on the development host |
| Samsung performance | ≤180 decoded analysis frames at ≤320×180 complete within 180 s; measured Java heap delta ≤256 MiB; no full decoded video retained |
| Integrity | complete before/after digest maps for Gate 1 and Gate 2 sources are identical |

Identity switches are counted only where ground truth makes identity identifiable. In deliberately symmetric cases, forcing a single label is a false-confidence failure rather than a nominally correct switch count.

## Confidence and identifiability test

Version 1 does not claim calibrated probabilities. Observation quality, tracklet quality, body-membership score, identity-association score, global-motion quality, model uncertainty, and identifiability are separate fields. Scores are finite deterministic relative scores; normalization must not relabel them probabilities.

The confidence audit distinguishes:

- **supported unique:** `C05` and `C07` retain one materially dominant continuation and the correct one is top-1;
- **correctly uncertain:** `C06`, `C08`, and symmetric `C09` retain alternatives and return `NOT_IDENTIFIABLE`;
- **incorrectly confident:** any symmetric case emits a definitive single continuation, or any severe-quality case emits an unqualified identity. This count must be zero.

## Real-video and physical-device protocol

After synthetic acceptance passes, record one local Samsung SM-N960N/API 29
session containing two or more anonymous textured objects, a non-contact
image-space crossing, temporary occlusion, and modest camera pan. Before any
Gate 3 product or instrumented output is viewed, freeze an evaluator-only
annotation meeting `GATE3_SPATIAL_ANNOTATION_CONTRACT.md`: opaque pseudonyms,
visible native-pixel extents, unresolved intervals, timing/spatial uncertainty,
raw-video and decoded-index digests, and an explicit no-product-exposure
declaration. It is validation evidence and never a product input. Earlier
temporal-only development annotations may score only their declared temporal
scope and cannot be upgraded into spatial correspondence evidence.

Physical acceptance requires:

1. the actual Android production decoder/extractor and Gate 3 pipeline complete without user object selection or network access;
2. every decoded/tracklet observation retains Gate 2 sample identity and PTS semantics;
3. crossing creates no event/contact output and does not force identity where annotation/evidence is ambiguous;
4. the annotated continuation remains in top-2 through scoreable pre/post
   support around the occlusion/crossing interval; visually unresolved rows are
   retained as ambiguity rather than forced into a correspondence score;
5. global-motion quality and nuisance alternatives are reported;
6. runtime, maximum observed Java heap, analyzed frame count/resolution, and pruning diagnostics are retained;
7. before/after Gate 1 raw and Gate 2 index digest maps are identical.

One recording is integration evidence only. It cannot establish `EXPERIMENTALLY_VALIDATED` identity accuracy or broad device/scene generalization.

## Failure and warning vocabulary

Required explicit codes include `INSUFFICIENT_VISUAL_FEATURES`, `GLOBAL_MOTION_MODEL_POOR`, `TRACKLET_LOST`, `BODY_IDENTITY_AMBIGUOUS`, `OCCLUSION_UNRESOLVED`, `BODY_COUNT_UNCERTAIN`, `EXCESSIVE_BLUR`, `EXCESSIVE_CAMERA_MOTION`, `OBSERVATION_QUALITY_LOW`, `ROLLING_SHUTTER_UNCORRECTED`, `DECODED_SAMPLE_IDENTITY_AMBIGUOUS`, `SOURCE_INTEGRITY_FAILED`, and `UNSUPPORTED_SOURCE_SCHEMA`.

Tracking loss terminates observation support, not physical existence. Missing observation is never zero motion. Image overlap is visual evidence only and no Gate 3 schema may contain a collision/contact conclusion.

## Cross-gate lineage extension

Each retained global identity hypothesis may additionally carry a topology-local persistent-body mapping, supporting observation IDs, pruning provenance, and dependency-group IDs. These fields serialize the already-retained alternative; they do not change its relative weight, select a winner, add physics, or alter the frozen Gate 3 benchmark/status. Historical version-1 products without the extension remain readable and are conservatively reconstructed by Gate 4.

## Completion rule

Gate 3 is complete only if implementation, registered synthetic and adversarial behavior, one real Android production run, reference/production comparison, performance measurement, integrity proof, anti-pattern audit, and matching documentation all pass. Otherwise Gate 3 remains `IN_PROGRESS`, with failed criteria reported rather than weakened.
