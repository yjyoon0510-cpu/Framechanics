# Gate 3 preregistered spatial annotation contract

## Purpose and boundary

This evaluator-only contract records anonymous image-plane visible support for
a future Gate 3 recording. It permits a later evaluator to ask whether a
product's retained observation/hypothesis overlaps support annotated before
the evaluator viewed that product output.

It is not a product input, capture setting, segmentation truth, object class,
physical outline, camera calibration, contact label, depth measurement, or
mass/material assertion. It does not turn spatial overlap into physical
identity and cannot resolve the compound-motion symmetry in
`GATE3_COMPOUND_MOTION_IDENTIFIABILITY.md`.

The P34/P35 temporal-only development annotations remain valid for their
declared temporal scopes, but do not satisfy this contract and must not be
retrofitted from product overlays. They are not localization or spatial
correspondence evidence.

## Schema

The JSON root must contain exactly:

```text
schema_name = "org.framechanics.validation.gate3_spatial_annotation"
schema_version = "1.0.0"
evaluator_only = true
source
production_exposure_boundary
coordinate_system
review_protocol
anonymous_identities
```

`source` binds the annotation to raw-video and independently decoded
timing-index digests. It declares encoded width/height, frame count, and first
/ last presentation timestamp. The validator verifies every observation lies
inside this declared timing/pixel envelope; it cannot verify the source itself.

All `production_exposure_boundary` values must be `false`:

```text
gate3_product_inspected_before_annotation
gate3_instrumented_test_run_before_annotation
ordinary_submit_analysis_inspected_for_this_annotation
```

The declaration is auditable provenance, not proof of reviewer independence.
Coordinates use `NATIVE_ENCODED_PIXELS`, top-left origin, and declared
non-negative spatial/timing uncertainty. They are image observations, never
masks or physical geometry.

Each anonymous identity has an opaque `annotation_body_NNN` ID, timestamp-
ordered observations, and optional unresolved intervals. Visibility states:

| Visibility | Extent | Scoring meaning |
|---|---|---|
| `SEPARATELY_VISIBLE` | required `[x0, y0, x1, y1]` | scoreable support |
| `PARTIALLY_VISIBLE` | required `[x0, y0, x1, y1]` | scoreable support with uncertainty |
| `IDENTITY_UNRESOLVED` | forbidden | ambiguity; never a spatial target |

Extents require positive area inside the native encoded raster. Unresolved
intervals retain inclusive PTS bounds and a reason, but never spatial support.
Unknown fields and semantic/physical/product-answer fields (`semantic_class`,
`material`, `mass_*`, expected output IDs/results, and variants) fail closed.

## Validator and future use

Run locally:

```powershell
python tools/validate_gate3_spatial_annotation.py ANNOTATION.json RECEIPT.json
```

The deterministic receipt preserves source binding, coordinate uncertainty,
anonymous IDs, and scoreable/unresolved counts; it contains no product result.
A failed validation is a protocol failure, not evidence that no body existed.

Before freezing a receipt for a real evaluation, verify the declared bindings
against the actual retained files (the tool is read-only with respect to both
source files):

```powershell
python tools/freeze_gate3_spatial_annotation.py ANNOTATION.json RAW_VIDEO TIMING_INDEX RECEIPT.json
```

This second command recomputes both SHA-256 values and refuses to create the
receipt if either differs from the annotation. Digest verification binds bytes,
not decoded-image correctness, reviewer independence, or clock accuracy.
The receipt path is write-once: a byte-identical rerun is accepted as an
idempotent recheck, while a divergent existing receipt is never overwritten.
Use a new versioned path for a legitimately revised protocol.

The freeze additionally accepts only a compatible Gate 2 observation index
whose video envelope exactly matches the annotation's coded raster, decoded
sample count, and first/last PTS, and whose integrity artifacts contain the
actual raw-video digest. This binds the evaluator's timing source to the same
recording without asserting a camera-to-MP4 clock mapping or decoder accuracy.

## Temporal association boundary

Do not associate an annotated PTS to a decoded frame by nominal FPS or a fixed
nearest-frame tolerance. `simulation/gate3_temporal_support_reference.py`
uses the closed annotation support interval
`[PTS - timing_radius_us, PTS + timing_radius_us]` and the decoded sample's
declared exposure/timing interval. A scorer may claim only:

| Temporal overlap count | Output |
|---|---|
| zero | `INSUFFICIENT_DATA` / `NO_TEMPORAL_SUPPORT_OVERLAP` |
| one | `WEAKLY_IDENTIFIABLE` / `UNIQUE_TEMPORAL_SUPPORT_OVERLAP` |
| two or more | `NOT_IDENTIFIABLE` / `MULTIPLE_TEMPORAL_SUPPORT_OVERLAPS` |

The intervals are conservatively closed: an endpoint shared by two samples is
ambiguous, never assigned by an arbitrary tie break. This is a structural timing
association only—not visual identity, a clock calibration, or a reason to
score an `IDENTITY_UNRESOLVED` annotation.

## Frozen-support evaluator

`tools/evaluate_gate3_frozen_spatial_support.py` is the successor evaluator
for a future production-equivalent audit. It accepts a validated annotation,
its immutable byte-verified receipt, and an evaluator-side audit that declares
decoded exposure intervals, native-to-analysis scale, and anonymous candidate
observations. It verifies all source bindings before scoring.

For every scoreable annotation row it first applies the temporal association
rule. Only a unique temporal support association permits an expanded
native-pixel extent (including declared spatial radius) to be transformed into
analysis coordinates and compared with candidate localization intervals. An
ambiguous/no-overlap timing row and every `IDENTITY_UNRESOLVED` row are retained
as explicitly unscorable. The evaluator reports anonymous candidate-support
overlap only; it does not report identity accuracy, body count, contact,
camera calibration, or any mechanics result.
Candidate IDs are opaque but unique so evaluator serialization can be
deterministic. Scientific rows are canonical under harmless input-array
permutations; integrity hashes intentionally still distinguish separately
serialized frozen annotations.

Current temporal uniqueness is explicitly conditional on the audit's declared
decoded-frame set. The evaluator binds the Gate 2 index digest and summary
envelope, but does not yet independently replay the entire timing-sample
artifact to prove that no omitted sample overlaps the annotation interval.
Its `DECLARED_AUDIT_DECODED_FRAME_SET_ONLY` scope is therefore a limitation of
the evaluator result, not a global timing/identity claim.

When both `--observation-index` and `--video-samples` are supplied, the
evaluator first verifies the complete digest-bound Gate 2 JSONL artifact and
associates annotation timing against all container PTS point supports. Spatial
scoring then requires exactly one audit decoded frame carrying the matched Gate
2 sample ID. The resulting scope is
`COMPLETE_VERIFIED_GATE2_VIDEO_SAMPLE_ARTIFACT`, but remains container-PTS
association—not exposure timing, camera synchronization, or identity proof.

Evaluator schema `1.15.0` counts unique temporal support separately from rows
that actually reached spatial scoring, and separately counts unscorable exact
sample-link rows. Temporal uniqueness alone is never labeled spatial success.

All floating spatial evidence is admitted only when finite and representable as
a Python binary64 value. This includes annotation extents and uncertainty,
audit coordinate scales, candidate centers, and localization radii. `NaN`,
infinity, and integer magnitudes that overflow binary64 fail closed; evaluator
and receipt JSON serialization also prohibits non-standard numeric literals.
Every evaluator-owned JSON byte boundary additionally uses strict standard-JSON
admission before semantic validation: duplicate object keys at any nesting
level and the non-standard constants `NaN`, `Infinity`, and `-Infinity` are
rejected. This applies to the annotation, receipt, audit, Gate 3 product,
feature-observation JSONL, Gate 2 observation index, and video-sample JSONL.
UTF-8 with or without a leading BOM remains admissible. This syntax rule removes
last-key-wins ambiguity; it does not establish schema validity, provenance, or
canonical byte identity.
The in-memory evaluator boundary repeats the schema, index/artifact digest,
unique sample-ID, integer point-support, and semantic checks, but labels such a
direct dictionary input `STRUCTURALLY_ADMITTED_CALLER_SAMPLE_SUPPORT`. Only the
CLI path that reads and verifies both files emits
`COMPLETE_VERIFIED_GATE2_VIDEO_SAMPLE_ARTIFACT`; schema validity alone is not
provenance verification.

Gate 2 support schema `1.1.0` additionally preserves its nonempty video stream
and presentation-clock-domain IDs. Complete-file verification requires every
sample row to carry that same clock domain, rejects Boolean substitutions for
integer fields, and requires the production profile's container sample index
to equal extractor traversal identity. The evaluator discloses the admitted
clock domain; legacy audit-interval mode emits a null clock domain rather than
inventing one. A matching clock label is not a clock calibration or a mapping
to Camera2, exposure, audio, IMU, sensor, or wall time.

Complete-support admission also recomputes the ordered population's count,
first/last PTS, adjacent reversal count, and adjacent duplicate count. Those
diagnostics must match both the support artifact and the frozen annotation's
source count/envelope. A self-consistent nonempty subset therefore cannot be
presented as complete. Ordering here is extractor traversal only; it is not
relabeled as decode or presentation order, and duplicate PTS rows stay distinct.

Receipt source verification has its own result scope. Direct dictionary calls
and index/sample-only file calls emit
`STRUCTURALLY_ADMITTED_RECEIPT_ASSERTION`, even when the receipt says its source
was verified during freezing. Only the raw-video + observation-index + sample
file entry point rehashes all local inputs, repeats the raw/index semantic
binding, and emits `VERIFIED_LOCAL_SOURCE_FILES_THIS_INVOCATION`. This is byte
and declared-lineage verification only, not decoder, clock, capture,
annotation-independence, or physical validation.

Freeze-time and current-invocation source verification require more than the
raw digest appearing somewhere in the Gate 2 index. The index must have a valid
v1 semantic version, declare globally `VERIFIED` integrity checked before
indexing, and contain a per-artifact `VERIFIED` row whose expected and actual
SHA-256 plus expected and actual byte lengths all match the local raw video.
The video envelope fields must be non-Boolean integers; a one-sample stream must
have equal first/last PTS. These are integrity/provenance checks, not decoder or
physical validation.

The evaluator audit itself uses
`org.framechanics.validation.gate3_frozen_spatial_support_audit` `1.1.0` for
legacy declared intervals, historical `1.2.0` for typed extraction, or current
`1.3.0` for typed extraction with complete product/stream lineage, or current
`1.4.0` with observed-state motion-group cross-links, `1.5.0` with candidate
tracklet lineage, or `1.6.0` with digest-verified feature-observation lineage.
Current `1.9.0` adds incoming camera-motion provenance without feature replay;
current `1.10.0` combines that provenance with feature replay.
Admission requires evaluator-only scope, the annotation's exact observation-
index digest, a syntactically valid Gate 3 product digest, the raw-video
binding, and the existing mirror-equivalence assertion. Results label this
`STRUCTURALLY_ADMITTED_AUDIT_ASSERTION`; they do not claim that the product
file or audit-generation process was reverified. The product digest is a
lineage identifier, not proof that the decoded/candidate rows came from it.

Audit schemas `1.1.0` through `1.10.0` make the current coordinate transform explicit on every
decoded frame: positive source and analysis raster dimensions plus independent
x/y scale. The source raster must equal the frozen annotation's encoded raster,
each scale must equal the corresponding analysis/source dimension ratio within
serialization tolerance, and candidate centers must lie inside the referenced
analysis raster. This admits only the current axis-aligned scale transform;
crop, rotation, distortion, camera geometry, and metric scale remain outside
the model rather than being hidden in arbitrary scale values.

Finite extreme uncertainty remains a scientific state rather than a numerical
crash. Expanded annotation support is clipped to the encoded raster before the
declared scale transform because outside-raster support is unobservable, and
circle/box overlap uses an overflow-safe Euclidean norm rather than squared
huge values. Raster dimensions must themselves be finite when converted for
the transform. Clipping does not turn pixel support into a probability model.

Evaluator schema `1.15.0` also includes strict canonical-JSON SHA-256 digests of
the admitted receipt, audit, and optional complete-support dictionary. Canonical
serialization sorts object keys, uses compact separators and UTF-8, and refuses
non-finite numbers. These hashes bind parsed semantic content for reproducibility;
they are not raw-file hashes or verification claims. Original annotation,
video, index, sample-artifact, and product hashes retain their distinct byte-
identity semantics.

Every row carries identifiability and evidence-validation status. A scored
candidate-support intersection is `MODEL_DEPENDENT`; unresolved identity or
multiple temporal supports are `NOT_IDENTIFIABLE`; no temporal support or no
exact sample-to-frame link is `INSUFFICIENT_DATA`. All current audit evidence
is `UNVERIFIED` because audit admission is structural. Separately, the tested
evaluator implementation is `SYNTHETICALLY_VERIFIED`; this never upgrades a
recording or audit to experimental validation. Summary partitions are checked
internally and include all identifiability categories, including zero counts.

`tools/build_gate3_frozen_spatial_support_audit.py` deterministically creates
audit schema `1.9.0` from a byte-matched native Gate 3 v1 product, or schema
`1.10.0` when the digest-referenced feature-observation JSONL is also supplied
and verified. It preserves
decoded frame PTS as `CONTAINER_PTS_POINT_ONLY` with no fabricated exposure
interval, exact Gate 2 sample IDs, source/analysis rasters, and scale. It emits
candidate support only for location-observed anonymous body states. Each support
circle retains body/frame provenance, inferred extent radius, location-interval
radius, and their checked sum; inferred/unobserved occlusion states are excluded.
The builder rejects applied Camera2/MP4 mapping, known-invalid products,
malformed/non-finite geometry, duplicate frame/body identities, and state/frame
PTS disagreement. Point-timing audits require complete Gate 2 support and cannot
enter legacy interval evaluation. Deterministic extraction remains structural
and synthetically verified, not production-execution or physical validation.

Camera2/MP4 source labels must preserve the Gate 2 refusal semantics:
`UNIQUE_CANDIDATE` pairs only with `WEAKLY_IDENTIFIABLE`,
`ASSOCIATION_AMBIGUOUS` with `NOT_IDENTIFIABLE`, and insufficient/invalid input
with `INSUFFICIENT_DATA`. No pair authorizes an applied mapping. This checks
categorical consistency only; it does not replay cadence evidence or establish
a clock map.

Before extraction, the builder requires the complete native Gate 3 v1 top-level
envelope. It validates Gate 1/Gate 2 source lineage and supported versions,
configuration integer domains, the feature-observation artifact digest/count/
size/source references, required collection types, body-count bounds and
identifiability, performance/frame-count consistency, and the complete native
tracklet envelope. Tracklet observation count, velocity availability, quality
semantics, termination/visibility relation, known source roles, bounded finite
relative scores, and `RELATIVE_SCORE` weight semantics must be internally
consistent. Motion groups likewise require their complete version-1 geometry,
residual, coherence, role, weight, and symmetric same-frame overlap structure.
Unknown additional fields remain forward-compatible. This bounded structural
check is not a second implementation of every Kotlin scientific invariant or
score semantic.

The complete dominant image-motion envelope is admitted rather than treated as
an opaque diagnostic list. Each record must name one unique, deterministically
ordered consecutive decoded-frame pair; use the registered
`TRANSLATION_2D_MEDIAN` model; retain sorted unique known tracklet support; and
keep nullable metrics, quality, residual-application, and limitations mutually
consistent. Poor or insufficient evidence cannot be applied to residual motion.
When the feature artifact is replayed, consecutive observations independently
reproduce every frame-pair record, including median translation, residual/MAD,
inlier fraction, 4x3 source-grid coverage, support population, thresholded
quality, application decision, and limitations. This is deterministic replay
of a translation-only image diagnostic, not camera pose, homography, rolling-
shutter correction, or physical foreground separation.

Decoded-frame admission covers the complete native version-1 row. Decoder
sequence identities must be contiguous and serialized in observation order;
analysis rasters stay within the declared configuration and their scale matches
source geometry. Exact, duplicate-PTS, and unmatched Gate 2 sample status is
recomputed from the explicit sample-ID population. The bounded blur/detail
proxy, `GOOD`/`DEGRADED`/`POOR` category, and required identity/low-detail flags
must agree with the production thresholds. Performance analyzed/downsampled
counts are recomputed from the frame population. These are diagnostic contract
checks, not proof of decoder completeness, exposure time, or calibrated blur.

When `--gate3-product`, `--observation-index`, and `--video-samples` are supplied
together, the evaluator reads the product bytes, rebuilds audit `1.9.0`, and
requires exact parsed-content equality with the supplied audit before emitting
`VERIFIED_GATE3_PRODUCT_EXTRACTION_THIS_INVOCATION`. Without that current-run
rebuild, audit admission remains `STRUCTURALLY_ADMITTED_AUDIT_ASSERTION`.
Optional `--raw-video` independently upgrades only the source-file verification
scope. Product-extraction equality proves derived-content provenance, not APK
execution provenance, algorithm correctness, body identity, or experimental
validation.

Optional `--feature-observations` requires `--gate3-product` and rebuilds audit
`1.10.0` instead. The builder reads the feature bytes once, verifies their
SHA-256, byte length, and row count against the product, and parses strict UTF-8
JSONL. Feature IDs must be globally unique and exactly equal the population
declared by tracklets; row ownership, decoded-frame identity, exact Gate 2
sample links, and container PTS must agree. Finite feature centers must lie in
the declared analysis raster. Candidate feature lineage is limited to verified
observations on that candidate state's frame, avoiding future/past tracklet
observations being presented as state-local evidence.

Current audits also preserve the feature artifact's unique source artifact IDs.
On the combined product + observation-index + sample-artifact path, the
evaluator requires that set to equal exactly the Gate 2 video-samples artifact
ID and the unique verified integrity artifact ID whose expected/actual digest
matches the product's Gate 1 video digest. Evaluator `1.15.0` labels this
`VERIFIED_GATE2_INDEX_ARTIFACT_IDS_THIS_INVOCATION`; dictionary-only evaluation
keeps a structural assertion scope. This verifies identifiers inside the
digest-bound index, not that the derivation code actually ran.

The combined raw + index + samples + product path may therefore emit three
simultaneous but independent provenance statements: verified local source
files, complete verified Gate 2 sample artifact, and verified Gate 3 product
extraction. Even this composition retains `evidence_validation_status` as
`UNVERIFIED`; provenance composition is not experimental validation. Synthetic
tests include the all-file positive control and raw-byte tamper refusal.

Audit `1.3.0` and later preserve the supported Gate 3 product schema/version,
algorithm/version, and exact Gate 2 video-stream ID. Complete support must name
that same stream before sample IDs or PTS are compared. This closes a lineage
gap where equal timestamps from another stream in the same index could
otherwise be mistaken for the product's observations. Stream-label agreement
is necessary provenance, not decoder or body-identity proof.

Audit `1.4.0` additionally preserves the unique supporting motion-group IDs for
every observed body-state candidate. The builder requires those groups to exist
on the same decoded frame and PTS, to belong to the body's declared support,
and to be nonempty and unique. Unobserved/predicted states must carry no observed
motion-group support. These checks establish internal product lineage only;
they do not validate grouping or membership correctness.

Audit `1.5.0` extends each candidate's provenance through its motion groups to
the declared Gate 3 tracklet IDs. Tracklet and group IDs must be unique; every
group has nonempty known tracklet support; and each body must retain the union
of tracklets supporting its groups. Without `--feature-observations`, the
feature JSONL remains only digest-referenced, so audit `1.5.0` alone does not
establish tracklet-to-feature correctness. Current feature-replay paths perform
the stronger checks described below.

Audit `1.6.0` is emitted only after the separate feature artifact is replayed.
Each candidate then carries nonempty, unique
`supporting_feature_observation_ids` for its exact decoded frame, and the audit
retains the verified feature-artifact SHA-256. This establishes byte-bound
internal lineage, not detector correctness, localization calibration,
tracklet/body membership correctness, or physical validation. The evaluator
therefore continues to report recording evidence as `UNVERIFIED`.

Replay also verifies each tracklet's declared count and first/last PTS against
its ordered feature population. Feature frames must be unique and consecutive
in decoder-sequence identity, with strictly increasing observed PTS. Every
feature names its exact `image:<decoded-frame-id>:analysis_raster` coordinate
frame and the production provisional pixel-interval uncertainty semantics.
Trackability and optional diagnostics are finite and domain-checked; nullable
diagnostics remain nullable rather than being fabricated. These constraints
admit the native version-1 serialization contract only. They do not assert
that a patch correspondence is scientifically correct or that its interval is
calibrated.
The byte-verified path also reconstructs the provisional localization radius
as the maximum of 0.5 pixel and 0.5 pixel plus reverse error plus four times
the square root of patch residual, treating absent diagnostics as zero only in
this native formula. A narrower or wider serialized interval is rejected.
This is deterministic construction replay, not empirical interval coverage.
The feature's scale-evidence field must equal the configured native patch
width, `2 * patch_radius_px + 1`; it is neither an object dimension nor an
absolute scene-scale estimate.
Version-1 feature centers must be integer-valued analysis-raster coordinates,
as produced by the native sparse tracker. Fractional serialized centers are
rejected as unsupported precision. This does not make the feature's true
location exact; the provisional localization interval remains separate.
The patch-orientation diagnostic must be finite within `[-pi/2, pi/2]`, the
range of the native half-`atan2` structure-tensor calculation. It is not body
orientation. A present appearance hash must use one to sixteen lowercase
hexadecimal characters, matching the native unsigned 64-bit rendering. Hash
format alone does not verify image content or a patch correspondence.
The first ordered feature of a tracklet has no predecessor match, so both
patch residual and reverse error must be null. Its provisional radius is the
half-pixel baseline and its quality equals trackability. The builder rejects
invented birth-match diagnostics; it does not rerun the detector or matching.
Every later feature in a retained tracklet must have both finite match
diagnostics: normalized patch residual at most 0.12 and reverse error at most
1.5 analysis pixels. Values outside those native admission bounds cannot
support a serialized successful link. Passing these bounds does not prove the
two patches belong to the same physical point.
Because the current matcher returns integer analysis-pixel positions, the
admitted reverse error can only be 0, 1, or square root of 2 pixels. The
builder rejects an in-between serialized value such as 0.1 pixel. This
discreteness reflects matcher output, not a calibrated precision claim.

Feature replay also reconstructs tracklet-level kinematics and quality. Each
successive displacement is divided by its actual positive container-PTS delta;
the component-wise medians must equal the serialized image velocities, while a
single observation requires both velocity fields to remain null. Per-feature
quality is recomputed from the registered trackability, normalized patch-
residual, and forward/reverse factors and averaged exactly at the tracklet.
These values remain uncalibrated image-space diagnostics: they are not world
speed, instantaneous derivatives, covariance, or physical trajectory evidence.
On the byte-verified path, source-role scores must also follow the native
minimum-track-length rule exactly. Short tracklets retain transient and
unresolved alternatives; sufficiently long tracklets retain anonymous-body,
nuisance, and unresolved alternatives. The scores are fixed uncalibrated
heuristics, not class probabilities or a physical body determination. Without
feature bytes, role fields receive only structural admission.

When byte-verified feature rows are supplied, tracklet termination is replayed
from the last observed feature and next decoded frame. A final-frame endpoint
must be `ACTIVE_AT_RECORDING_END`; a nonpositive next PTS is `FRAME_GAP`; a
feature outside the configured patch boundary is `OUT_OF_FRAME`; otherwise a
missing match is `PATCH_MATCH_FAILED`. Visibility must be `VISIBLE` only for
active-at-end and `LOST` otherwise. This reproduces endpoint classification;
it does not rerun image matching.

Feature quality flags are likewise exact deterministic diagnostics rather than
free-form labels. Replay preserves the native order and derives them from low
trackability, elevated patch residual, forward/reverse disagreement, patch-
radius boundary proximity, and low combined observation quality. This makes
contradictory serialization fail closed without treating any threshold as
calibrated scientific uncertainty.

For each declared motion group with byte-verified incoming links, replay then
reconstructs member displacements. It subtracts dominant translation only when
the admitted global-motion record says correction was applied; poor or
insufficient models retain raw displacement. Component medians reproduce the
group residual, and median radial dispersion reproduces its bounded coherence
transform. This closes diagnostic lineage without validating that the declared
cluster is the correct physical segmentation.

The same verified-link path also replays the complete native motion-group
partition on every frame with an incoming global-motion record. When global
translation is refused, all incoming links must form one unresolved group.
When applied, links below the 1.25-pixel residual threshold form a dominant
group only with at least three members. Remaining links form connected
components using at most 32 pixels of final-position separation and at most
2.5 pixels of residual-vector separation; components with fewer than three
links are omitted. The replay checks deterministic group IDs, exact tracklet
membership, and source-role scores, including absent groups. With verified
feature bytes, frames without incoming links must contain no motion groups;
an isolated feature does not produce a residual group. Without feature bytes,
group population retains structural admission only. These thresholds are
native image-space heuristics, not calibrated separation of bodies from
camera motion or proof of object identity.

Same-frame visual-overlap topology is also replayed exactly. An edge exists
only when both groups retain anonymous-body-candidate support and their
image-space support circles intersect; all other pairs must remain absent. The
edge is symmetric and feeds the explicit merged-observation state semantics.
It is a conservative ambiguity diagnostic, not a segmentation, occlusion,
same-object, or physical-contact assertion.

Candidate geometry is also replayed through its deterministic construction
chain. Every observed body state must equal the support-count-weighted center,
maximum enclosing group extent, coherence-derived provisional interval, and
merged/visible state semantics of its same-frame motion groups. Unobserved
states cannot carry observed group support. They may retain a complete finite
constant-image-velocity prediction with explicit inferred semantics, or no
geometry; either form remains excluded from candidate scoring. With feature replay,
every group tracklet must have exactly one feature on the group frame; group
center and extent are recomputed from those coordinates. Thus a product cannot
change only its body-state or group circle and still enter the evaluator. This
is construction-lineage verification, not evidence that the grouped features
belong to one physical body.

Each body hypothesis must also carry the complete native version-1 envelope.
Its group and tracklet support are exact rather than permissive subsets; its
first/last PTS equal its group envelope; observed states cover every declared
group; and state order follows nondecreasing observed PTS. Body role scores are
recomputed as group-wise uncalibrated relative-score averages, with missing
roles contributing zero exactly as in production. Membership equals the
anonymous-body-candidate role and remains explicitly uncalibrated. Lifecycle,
weight, identifiability, and symmetric competitor references are structurally
checked without treating any maximum score as a selected physical identity.

Lifecycle labels are also replayed rather than trusted as prose. The first
observed state is `ENTERED_FRAME` at the image boundary,
`NEWLY_MOVING_PRIOR_STATIONARY_SUPPORT` when its retained tracklet history
precedes that state, `NEWLY_OBSERVABLE_REGION` when it first appears after the
first decoded frame, or otherwise `UNCERTAIN_ORIGIN`. The final observed state
is `RECORDING_ENDED` at the final decoded frame unless a retained outgoing
continuation makes it `FULLY_OCCLUDED`; earlier boundary loss is `LEFT_FRAME`,
and other earlier loss is `EVIDENCE_LOST`. These are deterministic image-stream
evidence categories, not claims that an object entered, exited, appeared, or
ceased to exist physically.

Geometry-bearing unobserved states are replayed from the retained outgoing
identity-link topology. From the last observed state, intervening decoded frames
receive the registered constant-image-velocity center, retained extent, and
linearly growing provisional interval; multiple outgoing continuations require
`IDENTITY_AMBIGUOUS`, otherwise `FULLY_OCCLUDED`. On the feature-bound path,
the complete unobserved-state frame population must equal those native gap
predictions; an extra geometry-free state is rejected. The structural path
still admits geometry-free unresolved refusals without producer-equivalence
claims. An unlinked or altered geometry-bearing prediction is rejected rather
than being silently treated as a measurement. Neither form is scored as
spatial overlap or interpreted as a physical trajectory.

The builder recomputes the production version-1 body-count interval from the
retained state population, the declared two-to-one body-versus-nuisance support
rule, and the extra ambiguity allowance for non-identifiable identities. The
declared interval and its `IDENTIFIABLE`/`NOT_IDENTIFIABLE` status must match.
This reproduces a deterministic product contract; it is not a calibrated count
posterior and does not establish real-scene counting accuracy.

Gate 3 diagnostics retain their exact native record fields and may reference
only known frames or retained sample/tracklet/group/body/link IDs. For
diagnostics whose predicate is fully represented in this product, the builder
replays presence, severity, message, and related IDs from those retained
fields. This currently covers sample-PTS ambiguity, poor global translation,
weak visual-tracklet support, identity branching, body-count bounds, blur and
observation quality, large image translation, lost tracklets, and fixed camera
pose/score limitations. Decoder end-of-stream is not serialized in the product,
so `DECODE_LIMIT_REACHED` remains outside replay scope. This checks diagnostic
provenance; it does not validate decoder correctness or calibrate thresholds.

Audit `1.7.0` and later preserve each candidate body's identity
identifiability and competing body-segment IDs. The builder admits complete
identity-link records, requires unique known forward-time endpoints, verifies
the link gap against body temporal envelopes, and replays its canonical ID,
constant-image-velocity position residual, velocity residual, scale ratio, gap
tolerance, relative score, and fixed non-semantic evidence declaration. Incident links deterministically reproduce each
body's competitor population. More than one incoming or outgoing continuation
is `NOT_IDENTIFIABLE`; one retained link is `WEAKLY_IDENTIFIABLE`; an unlinked
segment is `IDENTIFIABLE` within this topology only.

With byte-verified feature observations, body-segment population is replayed
from the admitted motion groups. Only groups with an anonymous-body-candidate
role and at least three supporting tracklets enter the native segment search.
Groups on consecutive decoded frames join when they share at least two
tracklets, their centers are within 40 analysis pixels, and their residual
vectors differ by at most three pixels. Transitive components require support
on at least three distinct frames. The replay checks the exact surviving
group partition and deterministic body IDs; omitted, extra, split, merged, or
relabeled segments fail closed. Without feature bytes, body segmentation is
structurally admitted only. These finite thresholds are uncalibrated image
heuristics and do not establish physical identity or a true body count.

The builder also reconstructs the full candidate-link pair population from
observed body endpoints. A successor must begin later, have at least one and
at most the configured number of intervening decoded frames, and lie within
the native constant-image-velocity tolerance. Every eligible pair must have
one retained link, and every retained link must be eligible. This closes
omission and out-of-window injection within the registered search rule; it
does not establish that the upstream body segments are complete, that the
search rule is physically adequate, or that a link denotes one real object.

Evaluator schema `1.15.0` keeps anonymous-support overlap separate from identity
status. A spatially overlapping candidate can still yield
`NOT_IDENTIFIABLE` when its retained body topology is ambiguous, and two or more
overlapping candidates are likewise non-identifiable. A unique non-ambiguous
overlap remains `MODEL_DEPENDENT`, never upgraded to `IDENTIFIABLE`. The result
serializes the overlapping candidates' identity status/competitors so the
reason is auditable. None of these labels calibrates link scores or proves
physical persistence.

Current audits `1.9.0` and `1.10.0` also attach the unique incoming dominant-
motion quality, translation-model label, application decision, source frame,
and structural-versus-feature-replayed scope to each candidate. Evaluator
`1.15.0` exposes that provenance for every overlap. A candidate produced where
the model reported `POOR` or `INSUFFICIENT_EVIDENCE` and refused residual
correction is `NOT_IDENTIFIABLE`, even if its circle overlaps the annotation.
`GOOD` or `DEGRADED` remains only `MODEL_DEPENDENT`; no incoming record is
reported as `NOT_AVAILABLE` and is not silently recast as either success or
failure. These rules propagate an explicit camera/body-separation limitation;
they do not make dominant translation a calibrated camera model.

The product's complete global identity population is replayed from the admitted
ranked link list and `maximum_global_hypotheses` configuration. Replay applies
the native predecessor/successor compatibility rule, deterministic link-count/
score/ID ordering, intermediate beam limit, final retained limit, and exact
pruning ranks/reasons. Each retained alternative must reproduce its selected
links, unassigned bodies, additive relative score, topology-local connected-
component mapping, complete supporting observation IDs, pruning provenance,
dependency ID, and identifiability. Empty-link products still retain the single
`INSUFFICIENT_DATA` topology; close-score or structurally branched alternatives
remain `NOT_IDENTIFIABLE`. This guards against silently deleting alternatives
but does not show that the correct real-world correspondence survived the beam.

In complete-artifact mode every audit frame must carry an explicit set of
`gate2_sample_ids`. IDs must be unique and present in the verified artifact; an
empty set is retained as unmatched decoder evidence and is unscorable, while a
missing/malformed/unknown link is evaluator-input corruption.
Every linked sample's container PTS must also equal that audit frame's declared
PTS, matching the production exact-PTS join. A contradictory ID/PTS pair is
corrupt audit evidence, not a second timing hypothesis. This consistency check
still does not interpret PTS as exposure time or Camera2 time.

For a later physical run: preserve raw data and timing index; annotate from raw
evidence before product access; validate/freeze annotation and receipt; run a
fixed product once; then compare only scoreable support. Retain unresolved rows
and alternatives. This improves the information content of a future recording
but does not remove the need for independent real-world evidence.
