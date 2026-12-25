# Latent world model

## Scope

The world model is a family of physical explanations for observations. It is anonymous, open-count, continuous-time where useful, and explicitly conditional on camera/scene/calibration hypotheses. A moving region is not automatically a body, and an unseen state is not automatically zero.

## Entity and state hierarchy

### Recording-persistent quantities

- session time and clock-mapping functions;
- camera intrinsics/distortion state, possibly time-varying with zoom/focus;
- camera-to-device/sensor transforms and their calibration uncertainty;
- camera continuous-time pose/velocity and rolling-shutter/readout model;
- scene geometry: metric or scale-free landmarks, surfaces, depth hypotheses, gravity direction when supported;
- stationary-environment hypotheses such as support surfaces, walls, fixtures, microphone location, and their uncertainty;
- observation models: noise, compression/blur/exposure behavior, microphone response, room response, sensor bias/drift;
- nuisance/background processes and model-discrepancy processes;
- a population of anonymous body-existence and identity hypotheses whose count is inferred rather than selected.

“Stationary environment” means a candidate reference entity stationary in a specified world frame over an interval. It is not proof that the camera or every background pixel is stationary.

### Body-specific persistent quantities

For each anonymous ID such as `body_001`, with an existence probability and validity interval:

- geometry/shape representation and dimensions, possibly scale-free or deformable;
- mass `m > 0` and center-of-mass location;
- inertia tensor about the center of mass, positive-definite and consistent with mass/geometry when those are constrained;
- material/mechanical parameters such as density, elastic constants, thickness, damping, heterogeneity, and anisotropy only at supported resolution;
- persistent acoustic fingerprint as a distribution over modes and source-association reliability;
- appearance/rigidity/motion features used only as identity evidence;
- hierarchical parameters supported across repeated events, never automatically universal friction/restitution.

Semantic labels may be attached as optional auxiliary priors or interpretations. They do not create identity and are not required by physics or acoustics.

### Body state over time

- existence/visibility/detection state;
- position and pose in a named scene frame;
- continuous-time trajectory with velocity and acceleration as derivatives or jointly estimated state;
- orientation on `SO(3)` or a lower-dimensional, explicitly justified representation;
- angular velocity and angular acceleration;
- deformation state when a rigid model fails and data support a representation;
- forces/torques over resolved intervals and impulses at unresolved short contacts.

Position, velocity, acceleration, orientation, and angular rates are latent even when inferred from image features. Adjacent-frame finite differences are not authoritative. If orientation is unobservable, angular quantities remain unknown rather than zero.

### Event-specific quantities

- event interval/time distribution and unresolved partial order;
- participant set as a distribution over bodies and environment entities;
- one or more contact hypotheses with geometry/contact normal uncertainty;
- normal/tangential impulse, friction regime, restitution condition, angular impulse/torque, deformation/unmodeled energy, and external impulse;
- candidate event model and model discrepancy;
- acoustic excitation/source association and propagation delay;
- pre/post state distributions over intervals rather than arbitrarily chosen frames.

Details are in [EVENT_CONTACT_MODEL.md](EVENT_CONTACT_MODEL.md).

### Observation-specific nuisance variables

- feature association, visibility, occlusion, false detection, nonrigid/background source;
- image noise, motion/defocus blur, rolling-shutter row time, exposure/photometric state, compression artifact;
- audio source activation, speech/music/noise component, room/support contribution, clipping/AGC state;
- timestamp offset/jitter, dropped/duplicated samples, sensor bias/noise;
- local model discrepancy/outlier indicators.

Nuisance variables are not discarded merely because they are not desired outputs. Marginalizing or conditioning on them changes physical uncertainty.

## Anonymous identity, count, and occlusion

Let tracklets or signal components be observation-level entities `q_j`. A body-association variable can take values

```text
A_j in {body_001, body_002, ..., background, person/agent nuisance, artifact, new_body, unresolved}.
```

This notation does not impose a finite global maximum; an implementation may use a bounded working candidate set while retaining pruning diagnostics. A global hypothesis contains body count, existence intervals, assignments, and continuous states. Multiple global hypotheses carry normalized weights/probabilities when calibrated, or unnormalized scores explicitly labeled otherwise.

Temporary absence updates visibility/detection state but does not terminate identity. During occlusion, dynamics predict a distribution, uncertainty normally grows, and mutually exclusive reconnections remain separate. Evidence may include motion, position uncertainty, shape/scale/appearance, orientation, acoustic modes, event history, and physical feasibility. Physics can reject an association that requires impossible motion, but it cannot force a unique reconnection when several are plausible.

Identity-dependent estimates are mixtures over association hypotheses. If collapsing the mixture materially changes the result, no single body label may be reported without the lost probability and decision rule.

## Camera and scene as latent state

The image likelihood composes world geometry, body state, camera pose, intrinsics/distortion, exposure/readout, visibility, and noise. Therefore:

```text
pixel motion != body world motion
```

Camera translation, rotation, shake, zoom, focus/intrinsics changes, lens distortion, parallax, rolling shutter, stabilization/crop, exposure, blur, and compression may be latent or observed/calibrated. Background tracks help estimate camera/scene motion only under uncertain static-scene membership.

The camera-to-perception boundary is a set of camera-conditioned observation hypotheses. Each retains the original timed feature displacement, localization covariance and dependencies, depth/parallax state, exposure/readout references, camera-model alternative, continuous uncertainty when valid, gauges, residual/model-inadequacy diagnostics, and exact lineage. A downstream body/world-state estimator must condition on or marginalize these alternatives. It must not receive a single falsely exact camera-corrected trajectory.

Scene scale is a gauge until a metric constraint is observed. Planarity is a candidate scene/body-motion restriction, not a global property. Monocular observations can retain multiple depth and camera-motion explanations. Scale-free or projective state representations are valid fallbacks and must propagate non-identifiability to metric results.

## Environment, forces, and nuisance motion

Environment entities may participate in contacts and can have uncertain pose, compliance, friction, acoustic modes, and motion. Infinite-mass or perfectly fixed surfaces are limiting candidate models, not defaults.

External force/impulse terms cover gravity, support, friction, drag, active agents/hands, hidden contact, and unresolved forcing. A broad discrepancy term can reveal model failure but must not be misnamed as a specific physical force without evidence.

Nuisance motion includes people/hands, shadows, reflections, screens, articulated/nonrigid objects, moving background, and camera artifacts. A nuisance hypothesis can later be promoted to an anonymous physical body if evidence supports persistent physical behavior; semantic classification is unnecessary.

## Physical constraints and representations

- Mass is positive; inertia is physically admissible in its declared frame.
- Poses/transforms declare direction and coordinate frames; quaternion sign equivalence is handled.
- Geometry may be point, rigid primitive, mesh, contour, implicit surface, or uncertain support; representation choice is model-dependent.
- Contact nonpenetration, impulse laws, and restitution/friction are applied only within candidate model validity.
- Continuous forces integrate over time; impulses represent durations unresolved by observations. The boundary is resolution/model-dependent.
- Units are SI when metric calibration exists; otherwise explicit image, angular, ratio, or scale-free units are retained.
- Shared body parameters are global across events only when the identity hypothesis links those events; identity uncertainty induces a mixture over sharing structures.

## Identifiability examples

- A textured rotating body can constrain projected orientation change while its rotation about a symmetry axis remains `NOT_IDENTIFIABLE`.
- A calibrated plane can make in-plane metric trajectory `MODEL_DEPENDENT` on planarity while out-of-plane motion remains unresolved.
- A stable background can constrain camera rotation, yet translation/depth scale may remain coupled.
- Repeated acoustic modes may support a persistent fingerprint, while body-versus-support association and underlying stiffness/density remain weak or non-identifiable.
- An occluded body state can be predicted with large uncertainty; prediction is latent, not a direct observation.

## Gate 3 concrete anonymous-body state

Gate 3 instantiates only an image-space precursor to the full latent world. Persistent candidates are anonymous, open-count hypotheses supported by many tracklets and motion groups. A hypothesis has a temporal interval, birth and termination hypotheses, observed or inferred image states, extent evidence, body/nuisance/unresolved role alternatives, competing segment identities, and an identity identifiability state. It has no semantic class, mass, material, metric depth, or physical trajectory.

`VISIBLE`, `MERGED_OBSERVATION`, `FULLY_OCCLUDED`, and `IDENTITY_AMBIGUOUS` distinguish measurement from prediction. A body hypothesis has at most one state per decoded frame; connected split groups in one frame are combined as an unresolved merged observation rather than simultaneous duplicate states. Tracklet loss supplies `EVIDENCE_LOST` or occlusion hypotheses; it never asserts that the physical body stopped existing. Body count is allowed to change through entry, exit, observation loss, merge, split evidence, and reconnection, and is serialized as bounds when it cannot be resolved. Motion coherence does not erase body/nuisance alternatives, and weak role evidence can yield a zero lower count with a positive candidate upper bound.

Global image translation, nuisance motion, transient artifacts, unresolved moving regions, and body candidates coexist in the state description. These labels are evidence roles, not semantic object categories. Image-region overlap has no contact meaning. Event/contact graph construction remains entirely deferred to Gate 4.

## Research required before implementation

## Camera-conditioned world-state software profile

`org.framechanics.camera_conditioned_world_state` version `1.0.0` is the first executable open-count mixture over the frozen camera handoff. Its generative direction is latent anonymous bodies and nuisance/background structures, conditioned on a camera hypothesis and visibility/image formation, producing local feature/track evidence. Its inverse direction never treats an observation or track fragment as a physical body.

Each camera alternative has its own conditional image state. Body existence, visibility, and direct observation are separate fields: an occlusion proposal can assert only conditional existence, `FULLY_OCCLUDED`, `location_observed=false`, and an inferred state whose covariance grows with the unobserved interval. Body, stationary-body, background, nuisance, artifact, and unresolved-region roles coexist. Count is an interval plus discrete alternatives, and global identity topologies retain one-to-one reconnection and permutation ambiguity. Projected merge is visibility evidence only and has no contact semantics.

This profile contains no semantic category, mass, material, contact, collision, impulse, or metric trajectory. It is bounded software/synthetic infrastructure described by [ADR-TF-004](adr/ADR-TF-004-CAMERA-CONDITIONED-OPEN-COUNT-WORLD-STATE.md), not a broad claim that arbitrary real objects have been recovered.

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| Which continuous-time motion/state representations yield calibrated derivatives under irregular exposure timing and occlusion? | Velocity/acceleration uncertainty is sensitive to trajectory prior and timing. | Primary state-estimation/smoothing literature and targeted simulations. | G2/G3 trajectory representation. |
| Which open-count multi-target hypothesis approximations retain meaningful identity probabilities within mobile compute limits? | Aggressive association pruning can hide ambiguity. | Primary multi-target tracking literature plus calibrated stress benchmarks. | G3 hypothesis manager and pruning diagnostics. |
| Under what phone-video conditions are camera motion, scene depth, and object motion jointly observable? | Confounding directly affects every metric dynamic claim. | Primary multibody structure-from-motion/dynamic-scene research and controlled experiments. | G2/G3 camera/background decomposition. |
| Which deformable-body abstractions are inferable at consumer temporal/spatial resolution? | Overly rich models are unidentifiable; rigid models may bias impulses/modes. | Primary contact/deformation system-identification work and high-speed comparisons. | G5 deformation/discrepancy model family. |
