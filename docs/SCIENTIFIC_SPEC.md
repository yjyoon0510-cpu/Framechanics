# Scientific claim specification

## Purpose and authority

This document defines what Framechanics may call a scientific measurement. `AGENTS.md` remains authoritative. Contracts are in [DATA_CONTRACTS.md](DATA_CONTRACTS.md), status semantics in [UNCERTAINTY_IDENTIFIABILITY.md](UNCERTAINTY_IDENTIFIABILITY.md), and subsystem assumptions in the other specifications.

Framechanics explains observations; it does not manufacture a complete story. The governing rule is:

> A parameter may be reported as a measurement only when the observations and stated assumptions constrain it sufficiently to justify that claim.

For every output, the system must be able to answer: what was observed, which model connects it to the result, what assumptions and calibrations were used, what competing explanations remain, whether the result is identifiable, how uncertainty was quantified, and how the implementation was validated.

## Scientific vocabulary

| Term | Definition | Reporting rule |
|---|---|---|
| Observation | A recorded value or a reproducible extraction tied to source data, a coordinate frame, clock, units, and uncertainty. | State whether raw or derived. Never relabel a latent quantity as observed. |
| Raw observation | Immutable capture-boundary data: encoded media samples, timestamps, metadata, or sensor records as supplied by the device/API. Encoding and calibration limitations remain part of the observation. | Preserve the original representation and digest; parsing creates derived artifacts. |
| Derived measurement | A transformation of observations with a calibrated measurement model, such as an image feature location or a modal-frequency estimate. | Report method, source IDs, units, uncertainty, and known systematic effects. It is not automatically a physical world parameter. |
| Latent variable | An unobserved state introduced to explain observations, such as camera pose, body trajectory, contact time, or mass. | Report only through an estimate plus model, assumptions, uncertainty, and identifiability. |
| Model parameter | A persistent or event-specific quantity controlling a likelihood or physical model, such as distortion, restitution, damping, or noise scale. It may itself be latent. | Never imply universality beyond the data hierarchy that supports it. |
| Prior | Information supplied before the current likelihood, including calibration knowledge or population information. | Identify source, scope, strength, and sensitivity. A prior-dominated posterior is not presented as data-determined. |
| Auxiliary ML inference | An ML-produced observation, component, likelihood feature, association score, or prior. | Label `AUXILIARY_INFERENCE`; ML confidence is not measurement uncertainty. It cannot silently become the final physical number. |
| Identifiable estimate | A quantity whose relevant likelihood/posterior is constrained by the observations and declared assumptions, without an unresolved structural symmetry and with adequate practical information. | May be reported as a measurement with uncertainty, model scope, provenance, and validation status. |
| Weakly identifiable estimate | A quantity that is technically constrained but highly sensitive, broad, boundary-limited, or poorly resolved. | Report cautiously with the full interval/profile and sensitivity; avoid a falsely crisp point estimate. |
| Model-dependent estimate | A quantity constrained only conditional on a substantive, not empirically distinguished model assumption. | Name the assumption in the result and present alternatives when material. |
| Non-identifiable quantity | A quantity admitting observationally equivalent values/models under available evidence. | Report `NOT_IDENTIFIABLE`; report identifiable combinations or bounds instead. |
| Insufficient-data quantity | A potentially identifiable quantity for which the particular recording lacks adequate or usable observations. | Report `INSUFFICIENT_DATA` with the failed evidence requirement. |
| Software validation status | Evidence that the implementation behaves as intended, independent of the scientific identifiability of a particular result. | Use only the validation vocabulary; never promote because an optimizer converged or a unit test passed. |

`DIRECTLY_OBSERVED`, `IDENTIFIABLE`, `WEAKLY_IDENTIFIABLE`, `MODEL_DEPENDENT`, `AUXILIARY_INFERENCE`, `NOT_IDENTIFIABLE`, and `INSUFFICIENT_DATA` are scientific-result categories. `IMPLEMENTED`, `ANALYTICALLY_VERIFIED`, `SYNTHETICALLY_VERIFIED`, `EXPERIMENTALLY_VALIDATED`, `UNVERIFIED`, and `KNOWN_INVALID` describe implementation evidence. Their precise rules are in [UNCERTAINTY_IDENTIFIABILITY.md](UNCERTAINTY_IDENTIFIABILITY.md).

## Claim levels

Framechanics may emit, from strongest to weakest evidential form:

1. **Direct observation:** the preserved raw or explicitly derived observed value, in its observation frame and units.
2. **Identifiable physical estimate:** a constrained physical quantity with uncertainty and validation metadata.
3. **Weak or conditional estimate:** a wide/sensitive estimate or one explicitly conditioned on a named model.
4. **Auxiliary inference:** a useful heuristic/ML product that is not a physical measurement.
5. **Identifiable combination or bound:** for example a mass ratio, projected velocity, or frequency ratio when components are not recoverable.
6. **Scientific refusal:** `NOT_IDENTIFIABLE` or `INSUFFICIENT_DATA`, with reason and evidence that would be required.

A successful fit does not determine the level. Reporting must account for structural symmetries, calibration uncertainty, alternative models, residual structure, predictive checks, and implementation validation.

## Result envelope

Every physical result must include or reference:

- quantity name, value representation, units, and coordinate frame;
- source observation IDs and their immutable recording/session ID;
- inference method/version and candidate model ID;
- assumptions, calibrations, priors, and fallbacks;
- measurement, parameter, calibration, and model uncertainty as applicable;
- identifiability result with diagnostic evidence;
- software validation status with evidence artifact IDs;
- competing hypotheses and their comparison, or why alternatives were excluded;
- validity domain and warning/failure reasons;
- enough provenance to reproduce the derived artifact from preserved raw data.

Significant figures must follow uncertainty and calibration—not solver print precision. A posterior summary must not hide multimodality; a mixture or set of alternatives is preferred when a mean lies between incompatible explanations.

## Examples

### Permitted

- “Feature `feature_014` was localized at `(812.4, 396.8) px` in image coordinates at camera timestamp `T`, with a stated localization distribution.” This is a derived observation, not world position.
- “Under the calibrated planar-scene hypothesis, projected speed is `v` with interval `I`; the non-planar hypothesis remains plausible.” The estimate is `MODEL_DEPENDENT` and names its condition.
- “The isolated two-participant impulse model constrains `m_1/m_2`, but common scaling `(m_1,m_2) -> c(m_1,m_2)` leaves the observations unchanged.” The ratio may be reported; both absolute masses are `NOT_IDENTIFIABLE`.
- “Two tracklet reconnections have probabilities represented by a categorical posterior; downstream event quantities are a mixture over them.” Identity ambiguity is preserved.
- “A spectral component repeats near a frequency band after several candidate contacts, but body-versus-support association is unresolved.” Report a derived acoustic component and uncertain association, not a body property.

### Forbidden or downgraded

- Pixel displacement divided by nominal FPS reported as metric velocity: timing, camera motion, depth, and scale are missing.
- A loud audio peak declared a collision: speech, room response, clipping, support excitation, and propagation are alternatives.
- Zero angular velocity assigned because orientation was not tracked: missing observability is not zero.
- Masses altered until momentum balances: external impulse, support, camera/tracking error, and unmodeled energy must remain candidates.
- A neural model's 0.93 score reported as 93% physical confidence: score calibration and measurement uncertainty differ.
- A narrow Hessian covariance presented for a parameter with a scale symmetry: local curvature cannot defeat structural non-identifiability.
- An `EXPERIMENTALLY_VALIDATED` label based only on simulation or one tuned demonstration: experimental status requires controlled, independent, held-out evidence.

## Competing explanations and refusal policy

The candidate set is not limited to desired physics. It may include tracking/identity failure, camera artifact, audio false positive, occlusion, external force, support interaction, deformation, simultaneous contact, or inadequate data. Candidate generation can be approximate, but discarded alternatives and pruning criteria must be recorded when they could affect conclusions.

Framechanics must refuse or condition a claim when:

- an unbroken parameter symmetry remains;
- observations do not resolve participant identity or event order material to the quantity;
- required scale, timing, geometry, bandwidth, or calibration is absent;
- the posterior/likelihood is dominated by prior choice;
- plausible models give materially different answers and data cannot distinguish them;
- diagnostics show domain violation, numerical degeneracy, or predictive failure;
- implementation validation is `KNOWN_INVALID` for the case.

Software errors and scientific refusals are separate. A valid analysis can successfully return `NOT_IDENTIFIABLE`; a crash while processing non-identifiable data is still a software failure.

## Assumption discipline

An assumption must be:

1. explicit and typed as measured, calibrated, externally supplied, prior, or model restriction;
2. scoped to the result(s) it affects;
3. testable where possible through sensitivity or competing models;
4. propagated into uncertainty or conditional wording;
5. retained in provenance after any fallback.

Planar motion, stationary camera, isolated system, rigid body, point contact, negligible drag, known gravity direction, shared material parameters, and synchronized clocks are never global defaults. They are candidate restrictions supported or rejected per recording/event.

## Gate 3 claim boundary

Gate 3 may report only reproducible image-space visual observations, tracklets, dominant-motion diagnostics, anonymous body/nuisance hypotheses, visibility/occlusion state, body-count bounds, and relative-score identity alternatives. It cannot report physical events, contact, metric-world motion, mass/material/mechanical parameters, acoustic-content interpretation, semantic identity, final camera pose, or synchronization. Its Kotlin implementation is synthetically verified in the frozen fixture envelope and has one physical-device production smoke result; controlled real two-object validation is still pending, so Gate 3 is not complete or experimentally validated.

## P12 multiple-body and sequential relative-mass boundary

P12 retains PTS-indexed motion-region observations as anonymous body candidates
only after one-to-one association. Its association prediction may extrapolate
from a candidate's own preceding observed PTS samples to reduce a fast-crossing
identity swap, but it never invents an unobserved position. Competing
assignments within the declared gate are marked ambiguous and remain excluded
from body-level mechanics; a brief evidence gap is a visibility diagnostic, not
evidence of continued identity.

For one isolated, complete two-body interaction with two continuous body
candidates and bounded camera motion, P12 may report a conditional image-plane
relative mass ratio with fit uncertainty. Absolute mass remains
`NOT_IDENTIFIABLE`. Separate pairwise ratios can form a scale-free sequential
mass graph only when each complete interaction supplies a declared independent
dependency group, the graph is connected and full-rank after fixing an
arbitrary normalization, and standardized residuals are compatible. Reused or
unknown-correlated raw evidence, disconnected components, ambiguous tracks,
and inconsistent cycles withhold the graph rather than being regularized. The
normalization is computational only and never an absolute-mass claim.

## P22 single-body environment-impact candidate boundary

P22 is an implementation candidate for a practical stationary-background recording in which one
anonymous motion-region body approaches and then rebounds from a presumed stationary environment.
It may retain source-bound PTS trajectories, pre/post image-plane velocity fits, a video timing
interval, and a comparable-container-audio nominated interval when one exists. An audio transient
is timing evidence only: it neither proves an impact nor identifies a wall.

An effective normal restitution can be reported only as `MODEL_DEPENDENT` when one continuous body
identity has adequate pre/post coverage, no local extra-body/identity alternative remains, the
background-stability diagnostic passes, one timing alternative remains, the velocity reverses
along the image-plane velocity-change normal, and tangential change is compatible with the stated
model. Its interval propagates conditional local fit uncertainty but does not calibrate camera,
normal-direction, rotation, deformation, or model discrepancy. The result is not a material
constant, a semantic bottle/wall classification, or proof of physical contact.

Rotation, deformation, occlusion/tracking loss, multiple timing windows/secondary impacts,
external impulse, and camera motion remain explicit alternatives. P22 retains partial pre/post
kinematics when they are observed but withholds restitution if these gates fail. Absolute mass,
force, and impulse are `NOT_IDENTIFIABLE` from this one-body image-space rebound path absent
separate admissible mass and metric calibration. Synthetic decoded-media fixtures verify only the
local implementation path; a user bottle-wall recording requires independent real-world validation
before any accuracy claim.

## P23 dominant coherent image-motion boundary

P23 is a Level-A fallback for a bounded Camera2 clip when P12's paired motion-boundary body
model cannot form an admissible identity. It reads the immutable video through MediaCodec, keeps
decoder PTS, tracks local features, compares each local displacement with a robust affine
background-flow reference, and may retain one uniquely dominant coherent residual-feature region.
Its trajectory, image-space displacement, and PTS-weighted image velocity are observations of an
anonymous image region with conservative fit intervals. The background-flow reference is not a
calibrated camera pose or a world transform.

P23 never calls that region a bottle, physical body, contact, wall impact, or collision. It does
not infer interaction time, restitution, mass, impulse, force, metric velocity, or material
properties. Broad/global flow, inadequate feature support, fragmented association, or multiple
comparably supported regions produce an explicit withholding. P23 cannot replace an admitted P12
mass relationship or P22 wall-impact result; those models retain their own stricter gates.

The P12 and P23 decoders may copy luma directly from their cropped, strided
image planes at the analysis-raster sample coordinates. The sample map must
be byte-identical to full cropped luma followed by the declared
`GrayFrame.downsample` map;
decoder PTS and original source dimensions remain separate from analysis-raster
dimensions. This transfer optimization cannot alter feature observations,
physical admission, uncertainty, or validation status. Device output parity
and latency remain to be measured before any deployment.

## Research required before implementation

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| What minimum evidence and diagnostics should promote a conditional estimate to an identifiable measurement for each model family? | A single generic threshold cannot capture model-specific degeneracy. | Primary identifiability literature plus pre-registered simulation/experimental studies. | Per-subsystem reporting gates. |
| How should prior influence be quantified and exposed for weak mobile inverse problems? | Prior-dominated outputs can look falsely measured. | Primary Bayesian sensitivity literature and empirical calibration studies. | Result schema diagnostics and UI wording later. |
| Which model-comparison criteria remain reliable for singular/non-regular contact and mixture models? | Standard asymptotic criteria may fail at boundaries or changing dimension. | Primary statistical literature and targeted simulations. | Competing-hypothesis ranking method. |
