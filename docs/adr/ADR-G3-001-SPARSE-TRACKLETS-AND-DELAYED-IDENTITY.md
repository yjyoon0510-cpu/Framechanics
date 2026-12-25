# ADR-G3-001: Sparse visual tracklets, explicit dominant motion, and delayed identity hypotheses

- Status: accepted and synthetically verified for Gate 3 version 1; controlled real-video validation pending
- Date: 2026-08-12
- Scope: Gate 3 only
- Pre-registration dependency: [`framechanics_gate3_anonymous_tracking_v1`](../GATE3_VALIDATION_SPEC.md), frozen before this decision

## Problem

Gate 3 needs object-class-agnostic visual observations, tracklets, open-count body/nuisance hypotheses, occlusion, and ambiguous reconnection on an Android 10 phone. It must retain Gate 2 PTS/sample provenance, avoid full-video memory, expose poor camera/global-motion fit, and preserve multiple identities without claiming calibrated probabilities. Bounding-box detectors and semantic vocabularies cannot be the foundation.

## Evidence reviewed

- Lucas and Kanade's local image-registration method motivates local gradient/patch motion rather than dense semantic detection: [*An Iterative Image Registration Technique with an Application to Stereo Vision*](https://idl.uw.edu/living-papers-paper/lucas-kanade/).
- Shi and Tomasi explicitly couple feature selection to trackability and discuss monitoring occlusion/disocclusion: [*Good Features to Track*](https://publications.ri.cmu.edu/good-features-to-track).
- Dense polynomial-expansion flow is a viable alternative but computes a field over image neighborhoods: Farnebäck, [*Two-Frame Motion Estimation Based on Polynomial Expansion*](https://www.diva-portal.org/smash/get/diva2%3A273847/fulltext01.pdf).
- Robust consensus fitting is designed for measurements with gross outliers: Fischler and Bolles, [*Random Sample Consensus*](https://www.resea.org/10.1145/358669.358692).
- Reid's multi-hypothesis tracker retains dependent alternatives for new, missing, false, and existing-target reports instead of accepting only one association: [*An Algorithm for Tracking Multiple Targets*](https://graphics.stanford.edu/courses/cs428-03-spring/Papers/readings/CollaborativeProcessing/Reid_MHT_ieee_trans_ac_1979.pdf).
- Learned dense flow and open-world/segment-anything work show useful future observation proposals, but require trained models and do not remove open-set or calibration concerns: [PWC-Net](https://openaccess.thecvf.com/content_cvpr_2018/html/Sun_PWC-Net_CNNs_for_CVPR_2018_paper.html), [Segment Anything](https://arxiv.org/abs/2304.02643), and [Unseen Unknowns](https://openaccess.thecvf.com/content/ICCV2023/html/Gasperini_Segmenting_Known_Objects_and_Unseen_Unknowns_without_Prior_Knowledge_ICCV_2023_paper.html).
- Android documents `MediaExtractor.getSampleTime()` as presentation microseconds and `MediaCodec.getOutputImage()` as a read-only decoded frame. Flexible YUV output is supported through the codec API: [`MediaExtractor`](https://developer.android.com/reference/android/media/MediaExtractor), [`MediaCodec`](https://developer.android.com/reference/android/media/MediaCodec), and [`CodecCapabilities`](https://developer.android.com/reference/android/media/MediaCodecInfo.CodecCapabilities.html).
- OpenCV is Apache-2.0 licensed and officially supports an Android AAR, but the 4.12.0 Maven artifact is 117,745,028 bytes before APK packaging: [license](https://opencv.org/license/), [Android distribution](https://opencv.org/opencv4android-usage-models/), and [Maven artifact](https://repo1.maven.org/maven2/org/opencv/opencv/4.12.0/).

## Alternatives considered

### Semantic detector plus bounding-box tracker

Rejected as the core. It imposes a training vocabulary, treats a region as the identity primitive, commonly makes greedy or detector-dependent associations, and cannot guarantee unknown-object behavior. A future learned observation proposal may be optional and `AUXILIARY_INFERENCE` only.

### Dense optical flow

Deferred. Dense flow can preserve arbitrary shapes and texture-poor motion better than sparse features, but version 1 would pay per-pixel memory/compute and still needs calibrated occlusion, aperture, and model-residual handling. It is a future benchmark candidate, not a silent fallback.

### Full multi-model projective motion segmentation

Deferred. Multiple homography/fundamental/affine models can address parallax but add model-selection and degeneracy burdens beyond the smallest Gate 3 foundation. Version 1 deliberately fits only a robust dominant translation diagnostic and must return `GLOBAL_MOTION_MODEL_POOR` when its residual/coverage tests fail. It never calls that model camera pose or universal stabilization.

### Full probabilistic MHT/JPDA

Deferred because calibrated detection, clutter, survival, and motion likelihoods do not yet exist. Normalizing heuristic costs would fabricate probabilities. The selected bounded delayed graph retains top alternatives using `RELATIVE_SCORE`, deterministic pruning, and explicit `other/unexplored` diagnostics.

### OpenCV Android dependency

Deferred for version 1. OpenCV supplies mature feature/flow/robust-fitting kernels and remains a defensible future option, but the general AAR is large relative to the narrow required operations. A small pure-Kotlin implementation makes the exact observation model testable on host and device without native ABI/package overhead. This decision must be revisited if registered accuracy/performance fails; thresholds will not be weakened to protect it.

### Learned segmentation/flow/appearance runtime

Rejected for the core version-1 path. No model has yet demonstrated the registered unknown-object, ambiguity-calibration, offline-size, and Samsung/API29 envelope. The fallback is classical observation evidence and honest insufficiency, not cloud inference.

## Decision

1. Decode video incrementally with Android `MediaExtractor` + `MediaCodec` flexible YUV output. Match each decoder output PTS to Gate 2 sample PTS; duplicate/missing matches remain ambiguous. Do not pair by Camera2 frame number or nominal FPS.
2. Downsample only into a declared derived grayscale analysis raster. Preserve original dimensions, scale transform, decoder name/format, PTS, sample candidate IDs, and quality flags.
3. Detect integer-coordinate corner-like features using a local structure-tensor trackability score with spatial non-maximum suppression. Among candidates already passing the same threshold, admit a bounded deterministic share across a 4-by-3 grid before filling unused capacity by the existing global score order. This observation-diversity policy responds to P35 development undercoverage without adding semantic masks, fabricating features, or suppressing nuisance alternatives. The score is observation quality, not localization probability.
4. Form short tracklets using coarse-to-fine bidirectional local patch registration. Retain match residual, reverse error, texture/trackability, boundary/blur flags, and explicit termination reason. Integer estimates do not claim subpixel precision.
5. Estimate a robust dominant **translation** from accepted local displacements using deterministic median/residual/coverage diagnostics. Use it to express residual image motion only when quality is adequate. Poor/parallax cases retain raw motion and a warning as unresolved/nuisance motion-field evidence; uncorrected raw flow cannot receive an anonymous-body-candidate role.
6. Group tracklets through multi-frame residual-motion coherence, spatial support, temporal overlap, and relative-geometry stability. Similar instantaneous velocity alone is insufficient.
7. Create motion-source candidates before body hypotheses. Roles include dominant/background, body candidate, nuisance, artifact, and unresolved. Persistent coherent support can yield an anonymous body hypothesis while retaining nuisance alternatives.
8. Manage entry, exit, loss, occlusion, merged evidence, and reappearance with a bounded delayed identity graph. Keep at least the top two materially distinct reconnection/global hypotheses, label weights `RELATIVE_SCORE`, and record every deterministic pruning decision.
9. Separate observed locations from predicted occlusion regions. Prediction uncertainty/extent must not shrink without new observation evidence.
10. Serialize a versioned derived product outside Gate 1 and Gate 2 roots with complete provenance, algorithm/config ID, validation status, diagnostics, and no event/contact/physics fields.

## Rationale

This architecture is the smallest one that keeps the scientific hierarchy intact: pixels/features → tracklets → motion-source groups → anonymous bodies → identity hypotheses. Sparse evidence is computationally bounded and individually traceable; robust dominant translation reduces camera-pan false births while declaring its limited model; delayed top-K association preserves structural identity ambiguity without inventing probabilities. Pure Kotlin keeps reference-like deterministic tests and avoids a large native dependency before evidence demonstrates it is necessary.

## Assumptions and limitations

- Local brightness/patch consistency is approximate and degrades with illumination, defocus, deformation, repetitive texture, and compression.
- Sparse features can miss texture-poor bodies and cannot define full object masks.
- Translation-only dominant motion cannot represent general rotation, zoom, homography, rolling shutter, or parallax. A poor fit disables correction.
- Motion-source role is not semantic relevance. A persistent person/hand can remain a physical-body or nuisance alternative.
- Appearance patches are uncertain evidence and cannot become calibrated identity probabilities.
- Version 1 does not estimate final camera pose, 3D geometry, contact, or physical trajectory.

## Dependency decision

No production or test dependency is added. Android framework media APIs, Kotlin/JDK, `org.json` already present in the app/test configuration, and JUnit already present are sufficient for the selected version-1 implementation. Operation is offline. The fallback for unsupported decoder output is an explicit decode/source failure, not a cloud or learned service.

## Required validation

- Every frozen synthetic/negative-control case and threshold in `GATE3_VALIDATION_SPEC.md`.
- Contract/version/unknown-field/broken-reference and immutable-derived-store tests.
- Decoder PTS/sample matching including duplicate, missing, and reordered output.
- Feature localization/track survival, dominant-pan success, parallax poor-fit, grouping, lifecycle, occlusion growth, symmetric ambiguity, and deterministic pruning tests.
- Reference/production agreement on selected serialized feature-level fixtures.
- Samsung/API29 real recording, production execution, top-K annotation comparison, runtime/heap measurement, and before/after Gate 1/Gate 2 digest equality.

Failure of the frozen accuracy, ambiguity, or performance criteria requires Gate 3 to remain `IN_PROGRESS` or a versioned architecture revision. It does not justify post-hoc threshold changes.
