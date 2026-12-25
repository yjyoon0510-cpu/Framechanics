# Mass inference

## Scope and claim policy

### P12 product-candidate conditional relative-ratio profile

P12 (`0.9.0-product-candidate.12`) is a separate product-candidate path, not a
promotion of Gate 5--8 validation. It reconstructs bounded, anonymous *motion-region body
candidates* from decoded video: a region must have visible spatial extent, persist through
one-to-one temporal association, and retain an identity/occlusion diagnostic. Feature tracklets
alone do not enter this path as bodies. Audio supplies a candidate time interval only where the
audio and video are in an admitted comparable container timebase. A transient, image overlap, or
top-ranked association never establishes contact.

The initial result exists only under a named restricted model: two continuous body candidates,
approximately common local image plane, sufficiently stable background for the stationary-camera
rejection diagnostic, an audio-nominated comparable-clock or video-only interaction interval,
usable PTS pre/post fits, no retained third-body candidate, non-degenerate changes, and a
compatible positive vector momentum residual. It solves
the scale-free least-squares ratio

```text
r = m_A / m_B = - (Delta-v_A dot Delta-v_B) / (Delta-v_A dot Delta-v_A),
```

then evaluates `||r Delta-v_A + Delta-v_B||` and propagates the provisional PTS-fit component
uncertainty through that transform. The interval is conditional on the explicitly recorded fit
independence/local-linearity approximation; it is not calibrated coverage. It is reported as
`MODEL_DEPENDENT`, validation status `IMPLEMENTED`, and always carries the isolated-impulse,
common-plane, camera, participant, external-impulse, rotation and deformation limitations.

Camera2 PCM and encoded-video clocks currently have no measured mapping. P12 therefore refuses
to use a Camera2 acoustic transient as the timing constraint rather than silently aligning both
streams at zero; a separately identified video-only interval may still be admitted with its wider
timing uncertainty. Imported containers may have common presentation timestamps but physical
emission/propagation uncertainty remains in the result scope. Absolute mass is always withheld
from this path. A declared known-reference-mass path is not admitted until its UI/data contract,
uncertainty propagation, and real benchmark evidence are separately implemented.

This profile has no experimental accuracy claim. A search conducted for P12 found real controlled
impact-audio data with contact/force/RGBD annotations (RealImpact), and published real collision
examples with independently measured mass ratios (SMASH), but no openly obtainable, provenance-
complete audiovisual two-body collision benchmark with released pair masses suitable for the P12
production evaluation. This is a documented missing prerequisite, not a synthetic substitute.

### Gate 8 concrete boundary

Gate 8 version 1 is an identifiability guard over named mass evidence channels. Dynamic ratio evidence remains distinct from a calibrated absolute anchor and optional geometry/acoustic constraints. Common mass scaling yields `ABSOLUTE_MASS_NOT_IDENTIFIABLE`; incompatible channels yield `CHANNELS_INCOMPATIBLE` without numeric averaging. Material evidence is retained only as continuous constraint text, not a semantic material classifier. The frozen specification is `docs/GATE8_VALIDATION_SPEC.md`; P8 defers physical validation.

Absolute mass is a primary research objective, not a guaranteed output. Mass is a persistent latent variable for each body identity and is shared across all events linked to that identity hypothesis. Identity ambiguity produces alternative sharing structures. The system reports absolute mass only when at least one defensible absolute-scale constraint breaks all relevant symmetries and calibrated uncertainty/model checks pass.

Otherwise it reports mass ratios, bounds, identifiable combinations, or `NOT_IDENTIFIABLE`/`INSUFFICIENT_DATA`. A neural audio/image prediction may be an explicit auxiliary prior but cannot be the authoritative grams estimate.

## Information channels

| Channel | Potential constraint | Required observations/assumptions | Frequent ambiguity |
|---|---|---|---|
| Collision kinematics | Mass ratios and impulse-to-mass | Correct participants; pre/post velocities in common frame; isolated/contact model or explicit external impulse | Common mass/impulse scale, camera/metric scale, hidden contacts, rotation |
| Calibrated impulse/dynamics | Absolute mass from known force-time/impulse and velocity change | Independently calibrated force/impulse, timing, frame, complete force model | Force calibration, unmodeled support/drag, contact duration |
| Rotational dynamics | Inertia/mass ratios; lever-arm constraints | Orientation/angular velocity, contact point, geometry/inertia model, impulse coupling | Inertia–mass–geometry and contact-point/tangential-impulse tradeoffs |
| Geometry and volume | Volume and shape-dependent inertia | Metric scale, 3D geometry/thickness/occlusion model | Monocular depth/scale, hollow/heterogeneous body |
| Density/material | Mass via `m = integral rho dV` | Independently supported density field/prior and volume | Semantic label variability, heterogeneity, geometry error, prior dominance |
| Acoustic modes | Stiffness-to-mass/density combinations, damping, mode identity | Source association, geometry, boundary conditions, mode family, device/room model | Stiffness–density–geometry coupling; excitation/path/mic gain |
| Visible vibration | Mode frequency/shape and source association | Spatiotemporal resolution above detection limit, camera/timing model | Aliasing, rolling shutter, subpixel amplitude, projection |
| Repeated interactions | Shared mass and improved ratios/calibration | Reliable identity and sufficiently diverse excitation/partners | Repeated same degeneracy, correlated errors, changed contact conditions |
| Multiple interacting bodies | Network of pairwise/joint mass ratios | Connected interaction graph and valid event models | Global scale remains free without an anchor; simultaneous event non-uniqueness |
| Known environment/body | Absolute anchor or calibrated response | Independent known mass/compliance/force/geometry with uncertainty | Environment not fixed/isolated, calibration transfer |

Gravity-only free fall or projectile acceleration does not identify mass because `a = g` is mass independent. Metric trajectory scale alone also does not break collision mass scaling when impulses are unknown.

## Collision mass-ratio ambiguity

For an isolated two-body event in a common inertial frame,

```text
m_1 Delta v_1 + m_2 Delta v_2 = 0.
```

If the measured velocity changes are consistent with the model and nonzero, projection along a well-conditioned direction can constrain

```text
m_1 / m_2 = - (Delta v_2 dot q) / (Delta v_1 dot q),
```

with a joint vector model preferred in multiple dimensions. Near-zero denominators, non-collinearity beyond uncertainty, rotation/contact/external impulse, and participant uncertainty invalidate the simple ratio or require richer models.

Image-space velocity changes support this ratio only under a justified common projection/scale relation for both bodies over the event. Different depths, perspective changes, camera motion, or out-of-plane motion can destroy that relation even though the pixel tracks look precise.

For every `c > 0`, replacing

```text
(m_1, m_2) -> (c m_1, c m_2)
```

leaves the momentum equation and all kinematic observations unchanged. In an impulse formulation, scaling all unknown masses and contact/external impulses by `c` also preserves velocity changes. Restitution based only on relative velocities is scale-free. Therefore ordinary isolated collision kinematics can identify a ratio but not grams.

With many bodies and resolved interactions, ratios can connect a graph of masses. A connected graph determines masses only up to one common positive scale unless a known mass, calibrated absolute impulse/force response, or other independent absolute channel anchors it. Disconnected components have separate scales. Simultaneous contacts can leave even some ratios non-unique.

## Rotational constraints

For a rigid body,

```text
m Delta v = J,
I Delta omega = r cross J + K.
```

If geometry determines `I = m I_shape`, combining translation and rotation can constrain contact lever arm, dimensionless inertia shape, or impulse direction. But under `(m, I, J, K) -> c(m, I, J, K)`, the same kinematics remain possible. Rotation supplies absolute mass only with an independently calibrated torque/impulse/inertia component or another absolute anchor. Unknown contact point, unobserved spin axis, deformation, and tangential impulse can create further ambiguities.

## Geometry–density channel

If metric 3D volume `V` and a homogeneous density `rho` are independently constrained, `m = rho V`. More generally `m = integral_V rho(x) dV`. Monocular image scale/depth, hidden thickness, hollow structure, heterogeneity, and deformation can dominate uncertainty. A semantic material label does not supply a measurement-quality density; at most a documented population prior whose influence is shown.

Scale matters strongly: for geometrically similar reconstruction with unknown length scale `s`, volume scales as `s^3`, so mass inferred from fixed density also scales as `s^3`. A narrow image-space shape posterior cannot identify metric mass without `s`.

## Acoustic modal coupling

A lumped mode illustrates the core ambiguity:

```text
f = (1 / 2 pi) sqrt(k / m).
```

Frequency constrains `k/m`, not `k` and `m` separately. Scaling `(k,m) -> (c k,c m)` preserves `f`.

For an ideal Euler–Bernoulli beam mode,

```text
f_n proportional to (1 / L^2) sqrt(E I / (rho A)),
```

conditional on geometry, boundary conditions, and mode identity. Frequencies often constrain combinations such as `E/rho` and geometric ratios. Since `m = rho A L`, neither density nor mass follows without independent stiffness/material and metric geometry information. Different structures have different equations but similar coupled eigenvalue ambiguities.

Recorded amplitude usually does not fix the scale because contact excitation, location, radiation efficiency, microphone/room transfer, AGC, and damping are unknown. Multiple modes/events can improve combination estimates and model checks without necessarily breaking the absolute scale. Acoustic evidence enters mass inference only through a physically specified, validated likelihood and explicit nuisance state.

## Repeated and multimodal inference

Repeated interactions help when they add independent geometry, partners, excitation, or calibration. Merely repeating the same underconstrained event narrows numerical estimates only under assumed noise; it does not break a structural symmetry. One body mass remains shared across repeated events, while restitution, friction, excitation, contact position, and support state are event-specific unless a hierarchical persistent model earns support.

An illustrative conceptual posterior is

```text
p(m, geometry, density, stiffness, inertia,
  trajectories, contacts, identities, calibration, model | observations)
proportional to
  L_visual * L_dynamic * L_rotational * L_acoustic * L_calibration
  * p(shared body parameters, event parameters, nuisance, models).
```

The displayed product does not assert conditional independence: shared geometry, identity, calibration, event timing, and observations must be represented once or through explicit conditional factors. Channel-specific marginal likelihood/posterior artifacts are retained before fusion:

- dynamic mass-ratio/impulse evidence;
- rotational evidence;
- geometry–density evidence;
- acoustic-modal evidence;
- calibrated external/known-body evidence.

## Compatibility before fusion

For every proposed joint mass result:

1. compare units, coordinate/clock/calibration lineage and shared data to prevent double counting;
2. compare channel-specific likelihood/posterior support over common mass or identifiable combinations;
3. use posterior predictive and leave-one-channel-out checks;
4. quantify sensitivity to density, stiffness, geometry, event, identity, and systematic-error priors;
5. test an explicit discrepancy/outlier-channel model rather than silently inflating or averaging;
6. inspect whether fusion actually breaks a structural symmetry or merely concentrates a prior;
7. retain separate results and decline fusion when models remain incompatible.

Agreement does not prove correctness if channels share a biased calibration. Disagreement can indicate wrong identity, geometry, source association, contact model, sensor timing, or underestimated uncertainty. It must reduce confidence or expand competing models.

## Reporting requirements

A mass-related result states:

- body identity hypothesis and all linked events;
- whether value is absolute mass, ratio, bound, or parameter combination;
- unit/scale calibration and any known anchor;
- channel-specific evidence and shared dependencies;
- model assumptions, priors, and prior-to-posterior sensitivity;
- uncertainty representation, multimodality, and compatibility diagnostics;
- structural/practical identifiability result;
- validation status and operating envelope;
- competing models and failure/fallback reasons.

No mass is emitted solely because an optimizer returns a positive number. Parameter bounds cannot create identifiability: a likelihood-flat mass clipped to a plausible range is prior/bound-determined.

## Parameters conditionally or generally non-identifiable

- Absolute masses from unanchored isolated collision kinematics: structurally non-identifiable; ratios may be identifiable.
- Absolute masses in a connected collision network without one absolute anchor: one global scale remains; disconnected networks retain one scale each.
- Mass and unknown impulse/force scale from velocity change alone: jointly scale-ambiguous.
- Mass from modal frequency with unknown stiffness: only stiffness-to-mass/density combinations are constrained.
- Density, elastic modulus, and mass from modes with unknown geometry/boundary: generally more severely coupled.
- Mass from acoustic amplitude with unknown excitation/path/microphone response: generally non-identifiable.
- Geometry-density mass with unknown metric scale or hidden volume: non-identifiable or strongly model-dependent.
- Rotational absolute mass with unknown impulse/torque scale: common scaling persists.

## Research required before implementation

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| Which calibrated mobile-observable interactions can supply an absolute impulse/force or known-mass anchor without compromising usability? | Absolute collision mass needs a scale-breaking observation. | Primary metrology/contact literature and controlled apparatus studies. | G8 supported absolute-mass pathways. |
| Which geometry/body families allow structurally identifiable mass or density from combined modal and visual observations? | Generic modal inversion is coupled and shape/boundary dependent. | Primary structural dynamics/inverse eigenvalue literature with symbolic/numerical identifiability analysis. | Acoustic/geometry mass models admitted in G8. |
| How should dependent channel conflict be tested when channels share trajectories, scale, event identity, or training data? | Naive combination double-counts evidence and creates false precision. | Primary evidence-synthesis/model-discrepancy literature and simulations. | Compatibility and fusion rule. |
| What controlled experiments establish interval coverage and domain transfer across bodies, supports, rooms, and phones? | Synthetic identifiability does not establish real accuracy. | Pre-registered experimental protocols with traceable mass/geometry/force standards. | G8 claim envelope and G9 validation. |
