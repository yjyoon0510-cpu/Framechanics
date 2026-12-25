# Observation model

## Scope

An observation is evidence produced by the measurement system, not a world-state claim. This specification defines raw and derived video, audio, sensor, and metadata observations. Latent physical state is defined in [WORLD_MODEL.md](WORLD_MODEL.md); serialization and common fields are in [DATA_CONTRACTS.md](DATA_CONTRACTS.md).

Raw artifacts are immutable. Decoding, resampling, stabilization, denoising, feature extraction, synchronization, or unit calibration creates a derived observation linked to the raw source and method version.

## Time conventions

Every time-bearing record contains:

- its original integer timestamp/value and native unit;
- `clock_domain_id` naming the source monotonic clock or media time base;
- timestamp semantics such as exposure start, exposure midpoint estimate, buffer presentation time, audio sample index, or sensor event time;
- a duration or interval when the observation integrates over time;
- a mapping, when estimated, to session time `t_s` in SI seconds;
- offset, drift, jitter, latency, and quantization uncertainty in that mapping;
- an ordering flag if monotonicity or dropped/reordered samples are uncertain.

Session time has arbitrary origin `t_s = 0` at a documented capture event. It is not UTC and must not be treated as a shared physical clock without calibration. Wall-clock time is provenance only. Clock mapping may be affine locally,

```text
t_s = a_clock * t_native + b_clock + epsilon_clock(t),
```

or use a richer drift model when evidence requires it. Raw native values always survive later remapping.

Nominal FPS is recording configuration metadata, not authoritative timing. Frame index is an identifier/order, not time. Exposure is an interval; rolling-shutter rows may have different effective observation times.

## Coordinate conventions

| Frame | Convention | Units | Notes |
|---|---|---|---|
| Encoded/decoded image `image:<stream>:<frame>` | `u` right, `v` down; origin at center of upper-left pixel; pixel centers at half-integers if an API uses corner origin, with conversion recorded. | pixel (`px`) | Never equated with world coordinates. Crops/rotation/mirroring require explicit transforms. |
| Normalized camera `camera_norm:<state>` | Right-handed normalized pinhole coordinates after a named intrinsics/distortion operation. | dimensionless | Exists only with the relevant calibration/model uncertainty. |
| Device `device:<session>` | Android device-coordinate convention as supplied by the API; the exact axis definition and display/camera transforms are recorded. | SI by quantity | Raw axes are not silently rotated to world axes. |
| Sensor `sensor:<stream>` | Native sensor axes if different from device axes. | SI by quantity | A calibrated transform to device frame is optional and uncertain. |
| Microphone channel | Channel index and declared layout; no spatial axis is inferred unless calibrated. | sample code, normalized full scale, or pascal if calibrated | `dBFS` is not sound-pressure level. |
| Session/world | Right-handed Cartesian frame chosen by an explicit geometry hypothesis. | metre (`m`) for metric geometry, otherwise declared scale-free unit | Origin/orientation/scale and transforms are latent or calibrated, never assumed. |

Transforms have IDs, direction, validity interval, method, and uncertainty. A 2D homography is not a general 3D transform and carries an explicit planar-scene assumption.

## Video observations

“Original video” means the preserved capture artifact, including encoded samples/container and native timing/metadata. A decoded pixel raster is a reproducible derived representation because decoder/color conversion can change values. Original encoded frame/sample boundaries remain addressable where the container permits it.

| Observation type | Units and coordinates | Timestamp | Uncertainty representation | Raw/derived | May be absent? |
|---|---|---|---|---|---|
| Video artifact / encoded sample | Bytes; codec/container sample index; no physical coordinate | Native presentation/decode timestamps and time base, if present | Integrity digest; timestamp quantization/semantics; corruption/drop flags | Raw | Entire video may be absent only for an imported multimodal session; individual metadata may be absent. |
| Decoded original frame raster | Integer/float code values in declared color model; image coordinates | Linked encoded timestamp plus decode timing semantics | Quantization, codec/compression provenance, decode/color-conversion version; timing distribution | Derived faithful decode | Yes if undecodable/corrupt. |
| Exposure/readout observation | seconds; optionally row-to-time mapping in image coordinates | Exposure interval in camera clock | interval/distribution for start, duration, skew; metadata accuracy flag | Raw metadata or calibrated derived value | Yes, commonly. |
| Camera metadata sample | Explicit units per field: focal length `m` or `mm`, focus distance `m^-1`, ISO dimensionless convention, sensor/crop sizes `px`/`m`, stabilization state categorical | Native frame/request timestamp | API accuracy/availability; calibration distribution; source field | Raw metadata | Yes per field. |
| Feature/keypoint observation | `(u,v)` px, scale px, orientation rad when defined, descriptor in declared non-physical space | Frame/exposure distribution | 2D covariance, robust likelihood, or samples; detector score kept separately | Derived | Yes. |
| Optical-flow observation | displacement px between explicitly identified exposure intervals, or px/s only after clock mapping | Both source/target intervals | covariance/samples/robust residual; occlusion and aperture flags | Derived | Yes. |
| Image-space geometry | lines/curves/masks/boundaries in px; projective constraints dimensionless | Frame interval or multi-frame support | parameter covariance/samples/set; model hypothesis and support IDs | Derived | Yes. |
| Blur observation | blur extent/direction px, or exposure-integrated kernel parameters | Exposure interval | distribution/set; saturation/compression/defocus ambiguity flags | Derived | Yes. |
| Photometric observation | code values or normalized intensity in declared transfer/color space | Exposure interval | noise/quantization/saturation model; exposure/white-balance uncertainty | Raw metadata plus derived pixels | Yes. |

Compression artifacts, autofocus, auto-exposure, stabilization/cropping, zoom, parallax, lens distortion, rolling shutter, motion blur, frame duplication/drop, variable interval, and camera motion are candidate causes in the observation likelihood. They are not pre-corrected without preserving the source and transformation.

The initial harsh-scene camera kernel implements the forward chain `world point → continuous-time constant-twist camera pose → perspective → calibrated radial/tangential distortion → crop/orientation/known stabilization → row exposure time → finite-exposure centroid/blur path`. Camera2 first-row exposure start, exposure duration, skew, active-row count, and supplied PTS remain distinct inputs. Missing readout/exposure semantics never becomes global shutter, and PTS never becomes exposure start by substitution. Midpoint projection is used only after the shared local-linearity audit; nonlinear smooth paths use deterministic exposure quadrature.

The v2 inverse observation is a timed feature displacement, not a camera state. It retains start/end distorted sensor coordinates and rows, both supplied Gate 2 PTS values, track-fragment identity, conditional static-scene membership, optional relative or metric inverse depth, blur extent, per-observation dependency groups/lineage, and its ordered components in a full joint covariance. Calibration converts pixels to undistorted rays. Known readout changes the elapsed time by the observed row offset; missing readout never implies global shutter. For a forward-audited locally linear blur path, the inverse adds directional uniform-path variance `L^2/12`; nonlinear or inadequately represented blur remains a model diagnostic.

The accompanying scene-motion diagnostic operates on explicitly selected background-under-hypothesis observations with localization standard deviations, relative-depth evidence, dependencies, and lineage. It compares constant image flow with inverse-depth-dependent flow under caller-declared support/residual/depth-span requirements. Planar/narrow-depth, multi-depth parallax, sparse/foreground-dominated, competing, and inadequate global models have separate outcomes. It does not declare background membership truth or convert residual structure into body motion.

Features and flow are coherent-motion evidence, not bodies. They may arise from people, hands, shadows, reflections, background motion, camera motion, or artifacts. Detector/ML scores are auxiliary and cannot be used as localization covariance unless calibrated against errors.

The bounded Gate 3 sparse tracker admits a new feature center only where its source patch is complete at every actual pyramid level, including odd-size downsampling. A complete two-sided search window is not required for admission: near a border, the matcher checks only valid target patches and still requires forward/reverse agreement. This increases the observable image area at the three-level 320×180 raster from the former 32-pixel inset to a patch-valid inset of 12 pixels on even dimensions. It cannot recover motion whose patch leaves the image, nor does a retained edge feature establish a physical body. The 96-feature budget and derived localization/quality metadata remain separate from any camera or body interpretation.

The Gate 3 patch match score is the mean squared centered difference of two equal-size luma patches divided by `255²`. For per-pixel code differences `d_j` over `N` pixels, it is `(N Σd_j² − (Σd_j)²)/(N²·255²)`. Integer accumulation of the numerator preserves the same measurement definition while requiring one pixel pass; it makes a uniform code offset score exactly zero. The score is a deterministic appearance-matching cost, not a calibrated likelihood, localization covariance, or physical uncertainty.

### Monocular motion/parallax ambiguity

Even exact feature tracks and a known camera translation do not always identify
independent object motion when depth and physical size are unknown. For a
pinhole camera, a static textured surface at depth `Z_n` projects as
`u(t)=f(X-C(t))/Z_n`. A second world can place a physically scaled copy at
depth `Z_f` and move it by
`D(t)=C(t)(1-Z_f/Z_n)`, with initial coordinate `X_f=X Z_f/Z_n`. Its projection
is exactly the same `u(t)` at every time. Scaling the surface dimensions and
texture coordinates by `Z_f/Z_n` also preserves the projected boundary and
appearance; the shared background can remain unchanged. Therefore a distinct
image-flow layer, even with boundary/occlusion evidence and known camera
translation, may represent static parallax or physical object motion. An
independent depth/size, force/dynamics, repeated-view, or interaction
constraint is needed to resolve this particular ambiguity. The analytic
reference and tests are in
`simulation/monocular_motion_parallax_gauge_reference.py` and
`validation/test_monocular_motion_parallax_gauge_reference.py`. This is a
structural identifiability result, not a measured error rate.

## Audio observations

The original audio bitstream/sample representation and container timing are preserved. A waveform produced by codec decoding is linked to decoder/version and original byte/sample ranges. Without microphone sensitivity and signal-chain calibration, amplitude is in native sample codes or normalized full scale; it is not acoustic pressure.

| Observation type | Units and coordinates | Timestamp | Uncertainty representation | Raw/derived | May be absent? |
|---|---|---|---|---|---|
| Audio artifact / encoded packet | Bytes; packet/sample index; channel index | Media/native time base | digest, discontinuity, packet loss, and timestamp quantization flags | Raw | Yes. |
| Original captured/decoded waveform | Integer sample code or normalized full scale; channel layout declared; pascal only when calibrated | Sample index plus native start/timestamps | sample-rate/time-base uncertainty, clipping/drop flags, decoder provenance, calibration distribution | Raw when captured PCM; otherwise derived faithful decode | Yes. |
| Transient candidate | strength in declared signal units; time interval; channel evidence | Distribution/interval in audio clock and optionally session time | onset posterior/interval, false-positive score, detector calibration; propagation not removed silently | Derived | Yes. |
| Spectral observation | frequency Hz, time s, amplitude in code/FS/Pa units, phase rad when retained | Window support interval, not just center | resolution kernel, leakage, noise distribution, clipping/AGC flags | Derived | Yes. |
| Modal/ringdown component observation | frequency Hz, exponential damping rate `s^-1`, quality factor dimensionless, amplitude/phase in declared units | Candidate excitation and fit interval | joint covariance only if justified; otherwise samples/profile/mixture; residual model | Derived | Yes. |
| Contamination observation | speech/music/noise/support/room/unknown labels or component IDs with non-physical scores | Supported time-frequency region | categorical probability/calibration diagnostics; unknown class retained | Derived/auxiliary | Yes; “not detected” is not proven absence. |
| Audio clock/synchronization marker | seconds or native ticks | Source and comparison clocks | offset/drift/jitter distribution | Raw marker or derived calibration | Yes. |

A transient is not a contact. Recorded sound is a mixture of contact excitation, multiple bodies, supports, room impulse response, microphone/electronics, AGC/compression, speech, music, and unrelated activity. Acoustic propagation means observed onset can follow contact by distance divided by sound speed, with uncertain source/microphone geometry and environmental sound speed.

P6 additionally retains a bounded 10 ms non-overlapping RMS timeline computed from decoded PCM during the transient-analysis pass. Each bin records normalized sample full-scale amplitude and observed frame count. This is not sound pressure or dB SPL. The strongest bin is an amplitude-window maximum, not an onset, event, body, contact, or resonance. Audio stream time is kept in its own clock domain; imported container PTS does not resolve physical sound propagation/source offset, and separately captured audio is not aligned to camera time without calibration. Gaps and partial bins are explicit; absent samples are never synthesized as silence. The detailed serialization, bounds, and validation specification is [P6_RMS_TIMELINE.md](P6_RMS_TIMELINE.md).

## Mobile sensor observations

Android/native sensor semantics, axes, inclusion/exclusion of gravity, calibration state, batching, and accuracy flags must be retained from official API definitions and device metadata. Values are not silently treated as camera motion.

| Observation type | Units and coordinates | Timestamp | Uncertainty representation | Raw/derived | May be absent? |
|---|---|---|---|---|---|
| Gyroscope sample | angular rate `rad/s` in declared native sensor/device axes | Native sensor event timestamp | noise density/variance if calibrated; bias/drift distribution; saturation/accuracy/batching flags | Raw | Yes. |
| Accelerometer sample | specific force or API-defined acceleration `m/s^2` in declared axes; semantics recorded | Native sensor event timestamp | noise/bias/scale distribution; gravity/model ambiguity; saturation/accuracy flags | Raw | Yes. |
| Orientation/rotation-vector sample | unit quaternion or rotation matrix with explicit direction/frame convention; dimensionless | Native sensor event timestamp | tangent-space covariance/samples; provider/accuracy flag | Raw when API supplied, otherwise derived | Yes. |
| Other sensor sample | explicit SI/native unit and axes | Native sensor timestamp | sensor-specific accuracy/calibration and clock uncertainty | Raw | Yes. |
| Integrated device pose/motion | translation m only if scale/initial conditions are constrained; rotation quaternion/rad | Continuous session-time state | state covariance/samples including bias, clock, and gravity uncertainty | Derived latent-state observation/product | Yes. |

IMU absence never makes the whole analysis invalid. Long integrations are drift-prone; accelerometer readings include device/specific-force semantics and cannot be double-integrated into authoritative translation without a calibrated state model and constraints.

## Metadata and provenance observations

When a derived observation is indexed by more than one anonymous ID,
preserve the complete ordered IDs as separate fields. A delimiter-joined
display string may be non-injective. Scientific consumers must use a
canonical structured identity and retain each original interval even
when legacy display keys collide.
The bounded whole-group velocity-force reference follows this rule
for each admitted event/body velocity interval. Its canonical pair
records retain intervals hidden from the colliding legacy display map.

| Observation type | Units and coordinates | Timestamp | Uncertainty representation | Raw/derived | May be absent? |
|---|---|---|---|---|---|
| Device/camera properties | Per-field: sensor physical size m, active array px, focal options m, readout info s, hardware/OS/API identifiers categorical | Calibration validity interval or session | manufacturer tolerance, calibration distribution, source/firmware version | Raw reported metadata or external calibration | Yes per field. |
| Recording configuration | resolution px, requested rate Hz, codec/profile, bit/sample rate, stabilization/exposure/focus modes | Session/configuration change interval | requested-versus-achieved distinction; unknown fields explicit | Raw | Yes per field. |
| File provenance | byte size, digest, media/container type, relative path, capture/import source | creation/finalization wall time plus session relation if known | integrity state is categorical, not measurement covariance | Raw manifest | Required for every artifact; source fields may be unknown. |
| Calibration record | Parameter-specific SI/native units and frame transform | Validity interval and acquisition time | covariance/samples/bounds; method, device, environment | External/raw input plus derived calibration estimate | Yes. |
| Annotation/ground truth | Declared units/frame and annotator/instrument | Relevant session interval | instrument/annotation uncertainty and independence flag | External validation observation | Yes in ordinary analysis. |

Externally supplied information is not raw device measurement. It is marked as calibration, ground truth, user assertion, or prior so that circular validation and hidden constraints can be detected.

## Gate 3 visual observation extraction

The production decoder emits one luma observation at a time from `MediaCodec` flexible YUV output. The crop rectangle, row stride, and pixel stride are honored. The observation uses codec output PTS and associates to Gate 2 only by exact MP4 presentation time; output ordinal is not a time model and Camera2 frame number is never inferred. Downsampling is a declared source-to-analysis coordinate transform and original video remains unchanged.

Local features are integer-pixel corner-quality observations with an analysis-image coordinate frame. Candidates that pass the same trackability threshold first receive a bounded deterministic share across a coarse 4-by-3 image grid; unused capacity is then filled by global score. This spatial-balance policy limits domination by one highly textured region but does not fabricate weak features, segment objects, or assign body/background semantics. Pyramidal zero-mean patch registration plus deterministic fine-level refinement produces inter-frame links. Forward/reverse error, normalized patch residual, local structure-tensor score, orientation, patch scale, appearance hash, blur, and boundary flags are evidence. The reported localization radius is a conservative provisional interval derived from these diagnostics; it is not subpixel accuracy, a calibrated covariance, or physical-world position.

Tracklet velocity uses observed PTS differences. Non-positive time or decoder-sequence gaps terminate local evidence explicitly. Missing/blurred frames are not zero motion. Patch loss, low texture, boundary loss, frame gaps, and end-of-recording have distinct termination semantics. A tracklet is a chain of local observations and may support, fragment across, or coexist inside a later body hypothesis.

Dominant motion is the median linked-feature translation with residual, MAD, inlier, and 4-by-3 spatial-coverage evidence. It is not a camera trajectory. Residual groups require spatial proximity and motion agreement and are not formed from velocity similarity alone. Overlap is computed only among body-candidate groups; the spatially broad dominant-background group cannot manufacture a merged-body state.

Residual motion is defined only when the declared global nuisance model passes
its quality gate and is actually applied. If that model is poor or otherwise
not applied, raw local displacements remain an unresolved motion-field group
with nuisance/model-ambiguity roles. They MUST NOT receive an anonymous-body
candidate role merely because uncorrected camera, parallax, zoom, rolling
shutter, stabilization, or multi-layer flow is nonzero.

The product fallback may retain residual-region observations across consecutive exact decoder PTS values using a constant-image-velocity prediction and a deterministic one-to-one assignment. The first prediction is initialized only from the same region's already observed raw feature displacement over its actual PTS interval; later predictions use successive retained region centers. This is an association aid, not an observation replacement: the retained center remains a region summary of current feature observations, its gate expands only from recorded localization radii and a declared bound, and a close assignment alternative marks identity ambiguous. Its local affine reference is a background/camera-motion nuisance model, not camera pose, depth, homography truth, or static-scene membership. A temporally associated anonymous region is therefore still not a physical-body, object-class, contact, or metric-motion claim.

Rolling-shutter skew remains Gate 2 metadata evidence. Gate 3 flags it and does not apply row-time correction. Rotation-compatible orientation and patch geometry are retained, but angular velocity is not inferred. Blur degrades observation quality without automatically producing new bodies.

## Observation uncertainty

Uncertainty attaches to values and to their semantics. Supported conceptual forms include standard deviation/covariance, interval/bounds, samples, robust/heavy-tailed likelihood, categorical probabilities, mixture hypotheses, and unknown/unbounded. Covariance is used only for a locally linear, approximately unimodal representation in a declared parameterization.

Correlations matter: features in one frame share camera/exposure error; timestamps share clock offset/drift; audio bins share windowing and room response; IMU samples share bias. A common calibration ID or joint uncertainty block records shared uncertainty rather than copying independent variances.
The planar whole-group uncertain-velocity reference accepts metric
velocity-change intervals in m/s, one x/y rectangle per anonymous
body and event. They must come from a calibrated camera/scene/timing
observation model; image-space px/s intervals cannot be substituted.
The reference does not generate or validate those intervals from
recordings. Shared camera, timing and trajectory errors may couple
the intervals across bodies and events; unless their complete joint
rectangular support is justified, resulting physical bounds remain
outer support only.
The continuous event trajectory reference consumes already calibrated
metric position intervals with actual irregular sample times on each
side of one explicitly declared exact event time. It does not derive
metric positions, event time or interval coverage from video. A shared
continuous event position and separate constant pre/post velocities
form a selected motion model. Two distinct times on one side and one
on the other can constrain its three per-axis latents; one sample on
each side plus a contact-time position can do the same. Rank-deficient
time designs withhold the velocity jump. Position rectangles with unknown
cross-frame camera/timing dependence yield outer support, even if the
piecewise-linear equations fit.
Finite event-time alternatives may run that same selected trajectory
reference at several candidate contact times over one identical set
of raw position intervals. A position sample exactly at a candidate
time constrains the shared continuous event position, without a
pre/post velocity label. This finite list is not a calibrated continuous
contact-time distribution.
The uncertain-timestamp reference consumes four metric position
intervals and four finite timestamp intervals, two on each side of
an observation-free contact-time search window. Timestamp ranges
must guarantee the sample phase order; overlapping phase ranges
withhold the result. It propagates the supplied time and position
intervals through affine extrapolation using rational interval
arithmetic, producing only outer contact-time cells. The reference
does not derive timestamp interval coverage, exposure placement or
metric calibration from recordings.
In particular, the entire last pre-sample timestamp interval must
end before the contact search window begins. An interval that starts
before but extends into the window is phase unresolved and withheld.
Event-time supports retain their source clock domain. Pairwise
ordering across events requires explicitly matching domain IDs;
numerically separated timestamps from different or undeclared
clocks have no temporal order until a cross-clock transform with
uncertainty is established.
An optional typed clock-offset interval may state
`t_reference = t_domain + offset` for one selected session. The
reference domain has implicit zero offset. A numeric offset without
an explicit calibrated-relation declaration is withheld; even a
declared interval requires independent coverage validation.
A typed affine relation may additionally bound a strictly positive
clock rate, using `t_reference = rate * t_domain + offset`. Its
rate and offset ranges must cover the selected session; the
reference code does not estimate or validate them from recordings.

Absence has a reason such as `NOT_RECORDED`, `API_UNAVAILABLE`, `PERMISSION_DENIED`, `CORRUPT`, `DROPPED`, `UNDECODABLE`, `BELOW_RESOLUTION`, or `NOT_APPLICABLE`. Missing is never encoded as numeric zero.

## Observation quality and failure semantics

Quality diagnostics are evidence, not automatic truth filters. Saturation, clipping, low texture, aperture ambiguity, codec corruption, duplicated frames, timing reversal, excessive blur, missing calibration, speech contamination, and sensor saturation must be preserved and routed into likelihood choice, uncertainty inflation supported by calibration, competing models, or refusal.

Fallback example:

```text
metric camera reconstruction unsupported
-> retain image-coordinate tracklets with native timing
-> image-space event evidence remains available
-> depth- and metric-scale-dependent quantities are NOT_IDENTIFIABLE
```

## Gate 1 Android capture semantics

The Gate 1 adapter preserves the following native records without constructing session time:

- Camera2 `onCaptureStarted.timestamp` and `CaptureResult.SENSOR_TIMESTAMP` are labeled exposure start of the first active-array row. When `SENSOR_INFO_TIMESTAMP_SOURCE` is `REALTIME`, their underlying time base is recorded as Android boot time and documented comparable to `elapsedRealtimeNanos`; when it is `UNKNOWN` or absent, the camera domain is a separate unknown epoch and its cross-stream relation is `CLOCK_RELATION_UNKNOWN`.
- Camera exposure time, frame duration, and rolling-shutter skew are per-capture metadata only when reported. Skew is not expanded into row times or used to correct imagery in Gate 1. Static intrinsics, distortion, sensor size/active array, focal options, readout support, stabilization options, and hardware level are capability records; absence has a reason.
- MP4 presentation timing remains in the container's native media time base. Gate 1 does not claim a frame-number/sample mapping between the MP4 and Camera2 result sidecar.
- PCM uses signed 16-bit little-endian sample codes. Sample index is exact within the written PCM file; `AudioTimestamp` pairs a reported audio-frame position with an estimated capture timestamp in requested `TIMEBASE_BOOTTIME`. Read-completion `elapsedRealtimeNanos` markers are retained separately. No pressure, onset, contact time, or video alignment is inferred.
- `SensorEvent.timestamp` is stored as an integer nanosecond value in the documented `elapsedRealtimeNanos` time base. `TYPE_ACCELEROMETER` values remain Android API acceleration values in device axes, including the API's gravity semantics; `TYPE_GYROSCOPE` values remain angular rate in device axes. Accuracy values and API 33+ discontinuity flags are preserved. No orientation, camera-motion interpretation, interpolation, filtering, resampling, or fusion occurs.

Timestamp diagnostics count observations, first/last native values, reversals, duplicates, and configured large gaps. They never repair timestamps or establish a cross-clock mapping. A documented common base is recorded as `DOCUMENTED_COMPARABLE` with unknown offset/drift/uncertainty until measured.

The 2026-08-12 SM-N960N/API 29 integration run observed a `REALTIME` camera timestamp source, successful `TIMEBASE_BOOTTIME` audio timestamps, and accelerometer/gyroscope event timestamps without reversals or duplicates in the representative session. Runtime camera results contained exposure, frame duration, rolling-shutter skew, focal length, crop, and stabilization state. Intrinsics/distortion were not reported, `UNPROCESSED` audio support was absent, and newer readout/zoom fields were API-unavailable; each absence remained explicit. These observations establish preservation on one device only and do not establish synchronization or calibrated measurement accuracy.

## Gate 2 implemented indexing semantics

Android `MediaExtractor.getSampleTime()` is indexed as platform-reported presentation time in microseconds. Extractor traversal order is an observed enumeration identity, not asserted decode order. Sample duration is present only as a labeled positive delta to the next traversed sample. Original MP4 timescale, DTS, composition offset, and a separately proven presentation-order index are unavailable through this production API and remain explicit absences. Nominal frame rate is retained only as format/configuration metadata.

`SENSOR_TIMESTAMP` is first-active-array-row exposure start. Gate 2 derives exposure end only by adding a reported exposure duration in the same Camera2 domain. `SENSOR_ROLLING_SHUTTER_SKEW` remains the interval from first-row exposure start to one-past-last active-array-row exposure start; no row-time correction is applied. Frame duration remains separately labeled. Missing exposure/skew/intrinsics/distortion/crop fields are never replaced with defaults.

Camera, video presentation, audio frame/timestamp, IMU sensor, elapsed-realtime marker, and wall-clock domains remain distinct. Android documentation can justify comparability between Camera `REALTIME`, BOOTTIME audio, sensor event time, and elapsed realtime; this does not measure per-path latency, offset, drift, accuracy, or uncertainty. MediaRecorder/encoder output timestamps are not assumed to equal Camera2 result timestamps, especially for the API 29 capture stack where newer output timestamp-base controls are unavailable.

Camera2-to-MP4 association compares adjacent relative intervals for possible fixed ordinal offsets. It retains score/residual/overlap and unmatched evidence. Regular cadence, repeated near-equal scores, missing records, reversals, or inadequate overlap cause ambiguity/insufficient evidence rather than a forced map. Both retained Samsung sessions are `ASSOCIATION_AMBIGUOUS` with eight retained candidates.

## Research required before implementation

## World-state local visual evidence profile

The version-1 world-state layer consumes only observations already admitted by `CameraPerceptionHandoff`: stable observation and track-fragment IDs, exact from/to PTS, sensor-pixel endpoints, indices into the unchanged joint localization covariance, conditional inverse-depth evidence, blur extent when supplied, static-scene membership hypothesis, dependency groups, and lineage nodes. It adds no decoded frame and does not invent descriptor, scale, orientation, mask, contour, or region evidence when those channels are absent. Those are versioned contract capabilities for future admitted observations, not current measurements.

For each retained camera model, the calibrated ray transform maps the local camera parameterization to a predicted image displacement. The residual and its Mahalanobis diagnostic are camera-conditional evidence. Compatibility with a static-scene prediction does not prove background membership, and incompatibility does not prove a physical body. Unknown stabilization or model inadequacy yields an unresolved residual rather than a foreground label.

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| What are the precise timestamp, exposure, stabilization, and rolling-shutter semantics exposed by candidate Android camera APIs and codecs? | A mislabeled timestamp biases all dynamics and event times. | Current official Android/API documentation and device timing experiments. | Raw video contract adapter and clock semantics. |
| Can audio capture timestamps be related to camera/sensor monotonic clocks with bounded offset/drift on target devices? | Cross-modal association and propagation delay depend on it. | Official audio timestamp docs plus loopback/physical marker studies per device. | G1 clock records and G2 synchronization estimator. |
| Which metadata fields are trustworthy measurements versus requests/estimates on each hardware level? | Requested FPS/exposure/focus must not masquerade as achieved values. | Official hardware-level documentation and calibration experiments. | Metadata confidence and supported-device policy. |
| Which uncertainty models calibrate feature/flow/blur errors under compression, occlusion, rolling shutter, and repeated texture? | Downstream derivatives and events require realistic likelihoods. | Primary CV measurement-error studies plus synthetic/controlled benchmarks. | G2 observation likelihoods. |


### P7 imported-media luma sampling

The imported-video P7 extractor samples the decoded luma plane directly into the same bounded analysis raster used by SparseFeatureTracker (at most 320x180). The sample locations must remain byte-identical to the previous full-crop copy followed by GrayFrame.downsample; crop origin, row stride, pixel stride and source-to-analysis scale remain part of the observation mapping. This avoids allocating a full-resolution luma array that would immediately be reduced. It is an implementation optimization only: it does not change feature-to-body semantics, event identity, or physical validation status. Device trajectory parity and C300 latency improvement remain required validation gates for this implementation.
