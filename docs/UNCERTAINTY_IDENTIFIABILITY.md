# Uncertainty, identifiability, and validation status

## Three separate questions

Every result answers three independent questions:

1. **What range/distribution of values and hypotheses is supported?** This is uncertainty.
2. **Can this quantity be determined from these observations under these assumptions?** This is identifiability.
3. **What evidence shows this software implementation behaves correctly in a declared domain?** This is validation status.

No answer substitutes for another. A tiny uncertainty conditional on a strong model can coexist with structural non-identifiability in the broader candidate set. An identifiable parameter can be produced by `UNVERIFIED` code. An `EXPERIMENTALLY_VALIDATED` estimator can correctly return `INSUFFICIENT_DATA` for a poor recording.

> Optimizer convergence is not evidence of identifiability.

## Uncertainty concepts

| Concept | Meaning | Examples |
|---|---|---|
| Measurement uncertainty | Uncertainty in raw/derived observations and their measurement models. | Feature localization, timestamp quantization, exposure integration, microphone noise, sensor bias. |
| Parameter uncertainty | Remaining uncertainty in a latent/model parameter conditional on a named model, data, priors, and calibration treatment. | Posterior/profile interval for event time, velocity, mass ratio, modal frequency. |
| Model uncertainty | Uncertainty over qualitatively different observation/physical explanations or parameterizations. | Camera artifact versus contact; rigid versus compliant; support mode versus body mode. |
| Structural identifiability | Whether ideal, unlimited noiseless observations of the specified kind uniquely determine the parameter/combination under the model, after declared gauge fixing. | Collision masses share a common scale without an anchor. |
| Practical identifiability | Whether the actual finite/noisy recording constrains a structurally identifiable quantity adequately. | A ratio is structurally identifiable but weak because one velocity change is near zero. |
| Participant/identity uncertainty | Discrete uncertainty over body count, tracklet connection, event participants, and source/body association. | Two equally plausible occlusion reconnects. |
| Event-order uncertainty | Uncertainty over event times and partial/total orders. | Two contacts fall inside one exposure/audio timing interval. |
| Calibration uncertainty | Shared uncertainty in scale, intrinsics, distortion, clock mapping, sensor alignment, microphone response, or reference instruments. | All velocities share scale-factor uncertainty. |
| Model discrepancy | Structured mismatch between real observations and an idealized model, distinct from random measurement noise. | Deformation or hidden support impulse under a rigid isolated model. |
| Numerical uncertainty/error | Approximation from discretization, solver tolerance, sampling error, or pruning. | Monte Carlo error or lost hypothesis mass. It is not measurement uncertainty. |

Correlations and hierarchical sharing must be preserved. Copying one calibration standard deviation independently into every estimate is wrong; it removes common-mode correlation. Identity and model mixtures must not be summarized by a covariance whose mean lies between incompatible modes.

The cross-gate lineage graph makes shared evidence explicit through dependency-group nodes and edges. Two results sharing any trajectory, topology, event, camera/scale/clock calibration, PCM window, spectral fit, or mass anchor cannot be treated as independent merely because they entered through different gates. Current Gate 7/8 production admission refuses overlap it cannot model; it does not invent a zero covariance.

For generalized local acoustics, frequency uncertainty retains finite-window, noise, and sample-clock terms even after peak interpolation; adjacent bins are not independent measurements. Digital amplitude has an explicit source-amplitude × microphone/transfer-gain gauge. Q propagation uses the correlated nonlinear framework only after a local-linearity audit and is withheld for short, clipped, gain/AGC-affected, close-component, cross-window-inconsistent, or inadequate decay evidence. Component count and source role remain discrete alternatives rather than covariance terms. Repeated windows preserve their common PCM, clock, preprocessing, and device dependencies and do not narrow a fingerprint as independent replications.

## Scientific identifiability status

Exactly one primary status is assigned per reported quantity **at a stated scope**, with diagnostics and conditions. Sub-results may have different statuses.

| Status | Definition | Minimum report |
|---|---|---|
| `DIRECTLY_OBSERVED` | Value is a raw observation or a reproducible derived observation in observation units/frame; it is not an inferred world parameter. | Source artifact, extraction/decoding if derived, units/frame/time, measurement uncertainty. |
| `IDENTIFIABLE` | Observations plus declared assumptions/calibrations constrain the target with no material unresolved structural symmetry and adequate practical information in the declared domain. | Estimate/distribution, diagnostics, assumptions, alternatives, uncertainty, provenance. |
| `WEAKLY_IDENTIFIABLE` | Target is constrained in principle but actual information is weak, sensitive, broad/multimodal within one interpretation, near a degeneracy, or dominated by finite resolution. | Full profile/samples/bounds and sensitivity; warning against crisp point use. |
| `MODEL_DEPENDENT` | Target becomes constrained only conditional on a substantive model restriction not distinguished by current evidence. | Conditional estimate and named competing models/assumptions; do not present as unconditional. |
| `AUXILIARY_INFERENCE` | Heuristic or ML output is useful as a proposal, feature, likelihood input, or prior but is not a validated physical measurement. | Method/score calibration and allowed downstream role. |
| `NOT_IDENTIFIABLE` | Available observation type/model admits a structural equivalence or unresolved hypotheses that leave the target non-unique. More samples of the same kind do not resolve it. | Symmetry/equivalence or rank/profile evidence; report identifiable combinations/bounds if any. |
| `INSUFFICIENT_DATA` | Target could be identifiable with this model and additional/cleaner evidence, but this session lacks it or it failed quality requirements. | Missing/failed observation requirement and what new evidence could help. |

Status is not a numeric confidence ladder. `DIRECTLY_OBSERVED` does not imply calibrated world truth; raw timestamps and pixels still have semantics and error. `MODEL_DEPENDENT` can have a narrow conditional interval. `NOT_IDENTIFIABLE` differs from `INSUFFICIENT_DATA`: the former identifies a structural information limitation at the stated observation/model scope; the latter identifies inadequate realization/coverage.

If a broader candidate set makes an apparently identifiable estimate conditional, use `MODEL_DEPENDENT` at the user-facing scope and retain the within-model status in diagnostics.

## Identifiability analysis

### Implemented linearized continuous audit — version 1

`LinearizedIdentifiabilityAnalyzer` implements a reusable local audit for small differentiable continuous parameter blocks. It consumes an explicit forward-model sensitivity, observation standard deviations, parameter local scales, declared gauge directions, and named target combinations. Observation whitening and parameter nondimensionalization precede a one-sided Jacobi SVD. The returned evidence includes numerical rank/tolerance, singular spectrum, constrained condition number, deterministic null directions, declared-gauge residuals, undeclared nullity, target null projection, and local normalized standard deviation.

The rank tolerance is `max(observation_count, parameter_count) * machine_epsilon * largest_singular_value`; it is not fitted to a recording. A target that changes along a null direction is `NOT_IDENTIFIABLE`. A target orthogonal to the null space is only structurally identifiable; without a declared target scale and practical uncertainty requirement it remains `WEAKLY_IDENTIFIABLE`. This engine never removes a gauge because a caller named it, and it never uses parameter bounds or priors to manufacture rank.

The version-1 interface assumes independently whitenable scalar observation rows. Correlated observations must first be transformed by a defensible joint covariance/factor model; copying marginal standard deviations is invalid. Discrete topology, global nonlinear equivalence, nonsmooth contact modes, boundary effects, and model alternatives remain outside this diagnostic and trigger the typed uncertainty/profile machinery or refusal. The local-rank decision is recorded in `ADR-TF-001`.

### Implemented correlated/nonlinear audit — version 1

`CorrelatedUncertaintyBlock` preserves an ordered continuous state, full covariance/cross-covariance, units, session/body/event/frame/clock scope, dependency groups, and exact provenance nodes. Validation checks dimensions, finiteness, symmetry, and positive semidefiniteness. Reused component IDs, dependency groups, or provenance prevent an independence claim. `DiscreteUncertaintyMixture` is a separate type: calibrated probabilities must sum to one, relative scores need not, and neither form is collapsed into a continuous covariance.

`LocalLinearityAuditor` tests analytic Jacobians along full and half covariance-principal standard-deviation perturbations. It reports normalized Taylor remainder, forward/backward slope asymmetry, perturbation-scale behavior, and domain/boundary crossings against an explicit scientific adequacy requirement. Adequate cases use `J C J^T`; smooth inadequate cases may use deterministic spherical-radial cubature; boundary/domain crossings refuse and require a bounded/truncated/profile model. Seeded Gaussian Monte Carlo is retained as a reference method and refuses if samples leave the declared model domain instead of silently conditioning on accepted draws.

`ProfileIdentifiabilityAnalyzer` audits a scalar profile conditional on one named discrete topology. Flat profiles, accepted sets reaching grid/domain boundaries, disconnected accepted sets, and model-regime changes remain respectively unbounded, multimodal, or model-dependent. A finite interval internal to a declared grid is only `BOUNDED_WITHIN_PROFILE_GRID_ONLY`, never proof of global identifiability. These decisions are recorded in `ADR-TF-002`.

Camera inverse v2 runs covariance-aware local rank/null-space analysis separately for every admitted parameterization. Exact covariance-null combinations remain equality constraints. A target that projects onto any continuous null direction is withheld even if robust optimization converges. Relative depth creates a named common scene-depth/camera-translation scale gauge; planar projective coefficients do not become physical pose; pure rotation does not infer depth. Continuous covariance is emitted only for a converged, full-rank positive-covariance conditional model. Discrete camera alternatives are never averaged, and relative information-criterion scores never become probabilities. The present inverse is a local differential model: genuinely nonlinear global trajectory/focal/readout profiles remain outside its validated envelope and must be withheld rather than inferred from a local rank result.

### Correlated whitening and discrete coordination — version 1

`CorrelatedIdentifiabilityAnalyzer` accepts an ordered sensitivity block with a full covariance, observation units/scales, session/body/event/frame/clock scope, dependencies, and provenance. After nondimensionalization it whitens the positive covariance eigenspace. Semidefinite null-covariance combinations are not dropped or regularized: informative combinations enter structural rank as exact constraints, while uninformative combinations remain diagnostics. Practical standard deviations are withheld for semidefinite cases until exact/noisy subspace covariance is implemented rigorously. Equivalent invertible observation transformations preserve rank, nullity, target status, and singular spectrum in the tested positive-definite envelope.

`DiscreteHypothesisCoordinator` never mixes discrete resolution with within-hypothesis covariance. Relative scores remain relative evidence even with a unique maximum. Calibrated alternatives resolve only for an exhaustive degenerate distribution with one positive-probability retained alternative and no positive pruned mass. Shared dependency groups and pruning provenance remain explicit. An optional predictive moment summary requires an explicit purpose and justification, compatible parameterization/scope, calibrated exhaustive weights, and retention of the original alternatives; it is labeled lossy and cannot confer hypothesis identity.

For every material latent quantity or combination:

1. Define observations, likelihood/equations, parameterization, gauges, assumptions, and nuisance variables.
2. Search analytically/numerically for transformations that preserve predicted observations.
3. Examine local/global rank or information only after removing declared gauge freedoms.
4. Profile the likelihood/posterior across the parameter and defensible priors/bounds.
5. Test sensitivity to calibration, participant identity, event order, camera/scene, and candidate models.
6. Repeat with simulated ground truth and noise/realistic degradations.
7. Identify combinations, ratios, bounds, or predictions that remain constrained when components do not.
8. Assign status and evidence; never allow parameter bounds or regularization alone to upgrade it.

Structural identifiability is model- and observation-design-specific. Practical identifiability includes resolution, signal-to-noise, conditioning, finite duration, and missingness. A Hessian may show local curvature while distant equivalent modes remain.

## Uncertainty representations

The representation is chosen by distribution geometry and intended operations:

- **Standard deviation/covariance:** only for approximately linear, locally Gaussian, unimodal estimates away from boundaries/gauges, with parameterization and cross-covariances declared.
- **Interval/bounds:** for censored values, resolution limits, feasible sets, or one-dimensional confidence/credible intervals; method and coverage meaning declared.
- **Samples/weighted particles:** for nonlinear, skewed, correlated, constrained, or high-dimensional state.
- **Mixture:** for identity, source, event-order, and competing-model modes; each component retains model/association ID.
- **Categorical distribution:** for discrete participants, classes of failure, or order hypotheses, only when scores are calibrated; otherwise use relative scores.
- **Profile likelihood/confidence set:** for weak parameters, nuisance profiling, boundaries, and structural diagnostics.
- **Set/unknown:** when only feasibility or unboundedness is defensible.

Every representation contains parameterization, units/frame, confidence/credible semantics, level if applicable, sample size/effective sample size, and method/config provenance. Bayesian credible intervals and frequentist confidence intervals are labeled rather than conflated.

## Method selection

Linear covariance propagation or a local least-squares covariance is reasonable only when the observation/parameter map is locally differentiable, uncertainties are small relative to curvature scales, the solution is well-conditioned and unimodal, constraints/boundaries are inactive, model/identity is resolved, and residual/noise calibration supports the approximation. These conditions must be diagnosed.

The implemented selector uses first-order covariance only after an adequate explicit local-linearity audit. Smooth curvature routes to spherical-radial cubature; the selected rule is deterministic and has no threshold fitted to recordings. Monte Carlo remains a seeded reference/validation route. No method turns uncalibrated input noise into calibrated output coverage.

Use stronger methods when applicable:

| Situation | Candidate methods |
|---|---|
| Nonlinear transform or uncertain calibration | Monte Carlo propagation, unscented/local alternatives validated against simulation, posterior sampling |
| Correlated trajectory/noise or unknown finite-sample behavior | Block/parametric bootstrap preserving time/event hierarchy |
| Weak parameter, boundary, near-degeneracy | Profile likelihood, sensitivity analysis, constrained confidence sets |
| Multimodal identity/order/model | Mixture posterior, particles, explicit competing-model analysis |
| Structural symmetry | Analytic/numerical gauge analysis; reparameterize to identifiable combinations; no finite covariance claim |
| Complex joint latent state | Posterior sampling/variational or staged approximation benchmarked against trusted tractable cases |
| Potential model misspecification | Posterior predictive checks, residual structure, robust/discrepancy models, model comparison |

Bootstrap resampling units must respect dependencies (frames in a trajectory and events from one body are not iid). Monte Carlo draws must include shared calibration and model uncertainty rather than perturbing only observations.

## Participant and order uncertainty

Association hypotheses form a distribution over global assignments, not independent per-track labels when exclusivity matters. Event order is a partial order with probabilities/sets over valid linearizations, not a forced sorted list. Downstream physical results marginalize over or remain conditional on these hypotheses.

If a result is reported conditional on one identity/order for computational reasons, it includes that condition, its evidence/relative weight, excluded alternatives, and sensitivity. A maximum-probability association is not automatically certain.

## Calibration and model uncertainty

Calibration can enter as:

- a joint random variable propagated with correlations;
- a profile/sensitivity dimension;
- an external fixed value only when its uncertainty is demonstrably negligible for the claim.

Model uncertainty remains explicit through candidate model IDs and mixture/comparison artifacts. Averaging incompatible physical models is allowed only as a clearly defined predictive mixture; it cannot be reported as though a single parameter has the same meaning across models.

## Software validation status

Validation is assigned per **feature + implementation version + configuration + operating envelope**. It is not a property of an equation name alone.

| Status | Definition |
|---|---|
| `UNVERIFIED` | No implementation evidence sufficient even for `IMPLEMENTED` has been recorded, including specification-only work. |
| `IMPLEMENTED` | Executable implementation exists and basic software checks run, but scientific behavior has not met analytic/synthetic validation requirements. |
| `ANALYTICALLY_VERIFIED` | Within a declared domain, implementation passes pre-registered exact/closed-form invariants and cases. This does not cover realistic observation formation. |
| `SYNTHETICALLY_VERIFIED` | Within a declared synthetic operating envelope, implementation meets pre-registered error, coverage, failure, and stress criteria against ground truth. |
| `EXPERIMENTALLY_VALIDATED` | Within a declared real-world operating envelope, held-out controlled experiments with independent traceable ground truth meet pre-registered criteria, in addition to required lower layers. |
| `KNOWN_INVALID` | Evidence demonstrates the implementation/model gives invalid results in a declared condition. This overrides higher positive status for that condition until fixed and revalidated. |

The stored validation record includes all evidence levels attained, so one primary status does not erase analytic/synthetic evidence. `IMPLEMENTED` is not a scientific endorsement. Unit tests may support software correctness or analytic cases but do not alone grant experimental validation. A status never transfers automatically across devices, codecs, model versions, or untested domains.

## Uncertainty calibration

Validation measures point error and uncertainty behavior separately. If nominal 95% intervals are claimed, repeated held-out trials from the declared population must estimate empirical coverage, with binomial confidence bounds and stratification by relevant degradation/device/model conditions. Width/sharpness is reported alongside coverage so trivially huge intervals do not appear useful.

For categorical hypotheses, assess reliability/calibration and proper scores where probabilities are claimed. For abstention/status outputs, measure false-claim rate, correct-refusal rate, and failure-reason accuracy. Selection effects matter: coverage among only non-abstained cases and overall decision performance are both reported.

## Gate 2 timing-association identifiability

Gate 2 separates clock comparability, candidate association, and synchronization:

- `DOCUMENTED_COMPARABLE` means only that platform documentation permits values to be compared in a common underlying timebase. It supplies no measured offset, drift, transport latency, device-specific error, or uncertainty distribution.
- `INFERRED_CANDIDATE` means observed relative cadence supports one or more hypotheses. Candidate scores are uncalibrated relative scores, never probabilities.
- `UNIQUE_CANDIDATE` is at most `WEAKLY_IDENTIFIABLE` and still does not authorize a mapping. `ASSOCIATION_AMBIGUOUS` is `NOT_IDENTIFIABLE`; too little or invalid timing evidence is `INSUFFICIENT_DATA`.
- Definitively unmatched observations are those unmatched under every retained candidate. Candidate-specific unmatched observations remain inside their hypotheses; they are not collapsed into one arbitrary pairing.

The retained SM-N960N sessions have repeated cadence and multiple nearly equivalent offsets, so Camera2-to-MP4 correspondence is structurally non-identifiable from the recorded evidence. Counts of 403 versus 406 and 168 versus 171 are evidence of unmatched boundaries, not proof of which observations correspond. No optimizer precision, nominal FPS, or similar count may override this result.

## Gate 3 uncertainty and identity profile

Gate 3 keeps five concepts separate: decoded-observation quality, local tracklet quality, body-membership support, identity-association score, and global-motion model quality. None is a calibrated probability. Every score field declares `RELATIVE_SCORE`; localization uses `PROVISIONAL_UNCALIBRATED_PIXEL_INTERVAL_NOT_STANDARD_DEVIATION`. A future calibrated model can supersede these fields without changing the observation/tracklet/body hierarchy.

Identity uses `IDENTIFIABLE`, `WEAKLY_IDENTIFIABLE`, `NOT_IDENTIFIABLE`, and `INSUFFICIENT_DATA`. Continuous tracklet support without a gap can be identifiable inside the image-observation model. A unique but model-dependent occlusion continuation is weakly identifiable. Any structurally branched predecessor or successor graph remains not identifiable even if the constant-image-velocity score differs, because that score is uncalibrated and does not exclude hidden motion. No candidates is insufficient evidence, not proof of body death.

During hidden frames the location interval grows monotonically and `location_observed=false`. Multiple candidate successors produce `IDENTITY_AMBIGUOUS`; a single retained continuation produces `FULLY_OCCLUDED`. Visible group overlap or multiple connected groups in one decoded frame produces one `MERGED_OBSERVATION`, never duplicate simultaneous states for one body; it gives no depth/contact conclusion.

Body count is a separate lower/upper interval. Within-group coherence is not converted into body-membership confidence: body, nuisance, and unresolved role scores are propagated from motion-source evidence. The version-1 lower bound includes only candidates whose relative body support is at least twice their nuisance support; weaker candidates affect only the upper bound. This conservative factor is an uncalibrated decision rule, not a posterior probability or experimental calibration. Body count becomes `NOT_IDENTIFIABLE` whenever its bounds differ or branched identity/evidence permits differing counts.

Version 1 tests correctly confident, correctly uncertain, and incorrectly-confident guard cases. Symmetric cases must retain two global explanations. Deterministic beam pruning ranks full-cardinality matchings before score, retains at least two final alternatives, and records every discarded working hypothesis. These checks demonstrate behavior under synthetic fixtures; they do not calibrate empirical probability or establish broad real-video coverage.

## Generalized event uncertainty and identifiability

Gate 4 continuous uncertainty includes the full admitted localization cross-covariance, derived velocity-change covariance, irregular PTS support, finite exposure, rolling-shutter skew, missing observations, interval onset/duration, and conditional image/depth states. Singular, semidefinite, nonfinite, or poorly shaped covariance cannot produce a precise normalized event magnitude.

Discrete uncertainty remains explicit over world state, camera model, identity topology, count, body/nuisance role, visibility cause, event/no-event, event count, participants, missing/environment participants, causal explanation, duration regime, and ordering. These modes are not collapsed to a confidence scalar or mixture moment. A top relative score is not a probability and does not resolve event presence or cause.

The present envelope deliberately marks candidate causes `NOT_IDENTIFIABLE`: image-domain change cannot distinguish physical interaction from external force, support, missing participant, tracking, camera, depth, deformation, or no-event alternatives. Projected overlap, occlusion, and visibility changes never establish contact. `MODEL_INADEQUATE` is separate from choosing the nearest ontology item. Physical calibration and probability/coverage calibration remain deferred.

## Generalized Gate 5 audit

Continuous covariance is conditional on one exact Gate 4/event/contact/model branch and remains separate from discrete event, topology, geometry, isolation, support, regime, ordering, and model alternatives. The mass-ratio and contact-point restitution transforms derive sensitivities internally, undergo the reusable local-linearity audit, and use correlated nonlinear propagation. A common mass/impulse scale and each unanchored inertia/angular-impulse scale are explicit null directions. Sticking reports a lower bound, unresolved geometry and near-zero approach abstain, and simultaneous-contact impulse distribution remains non-identifiable. The finite seeded study reports bias/spread/empirical coverage only as a synthetic diagnostic; it is not a calibration claim.

## Research required before implementation

## World-state identifiability policy

Version 1 audits camera-versus-body motion, stationary body versus background, body versus nuisance, body count under merged observations, disappearance cause, deformation versus several segments, and identity permutations. A stable software ID is never an identifiability result. Equal-evidence topology shapes are assigned a permutation-symmetry group and remain `NOT_IDENTIFIABLE`; role-induced count ranges are likewise not identifiable. Conditional metric-depth status is inherited only when supplied, otherwise depth remains relative or unknown.

A zero count of admitted Gate 3 visual hypotheses is a detector outcome, not evidence that the physical scene contains zero bodies. Finite admitted-candidate count bounds do not exclude unseen or unresolved bodies, and relative role scores cannot supply a positive physical-body lower bound. Gate 3 version 1.1 marks those numbers as candidate-scoped, returns `INSUFFICIENT_DATA` with no candidates and `NOT_IDENTIFIABLE` otherwise for scene count, and never promotes an unscoped legacy count to physical truth.

Hidden-state covariance is a within-hypothesis image-space approximation and grows monotonically with the PTS gap. It does not quantify discrete reconnection probability or model discrepancy. All camera/topology/role weights are `RELATIVE_SCORE_NOT_PROBABILITY`; no calibration was attempted. The 30-scene manifest includes intentionally `NOT_IDENTIFIABLE`, `INSUFFICIENT_DATA`, and `MODEL_INADEQUATE` outcomes so a confident answer is not the universal success condition.

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| Which structural-identifiability tools handle hybrid discrete/continuous, nonsmooth contact, and changing participant graphs? | Standard differentiable rank tests may be invalid. | Primary identifiability and hybrid-system literature plus analytic examples. | G4–G8 diagnostic implementation. |
| Which interval methods retain calibrated coverage after model/hypothesis selection and abstention? | Selection can make nominal intervals undercover. | Primary selective-inference/conformal/Bayesian calibration literature and simulation. | User-facing interval policy. |
| How should model probabilities or relative scores be calibrated for singular mixture/contact models? | Uncalibrated weights cannot be presented as participant probabilities. | Primary model-comparison/calibration literature and held-out benchmarks. | Hypothesis weight semantics. |
| What on-device approximation preserves coverage within resource limits? | Fast local inference can underrepresent tails/modes. | Primary approximate-inference research plus reference-vs-device experiments. | Production uncertainty representation by subsystem. |

## Generalized audiovisual association audit

Clock offset, propagation delay, and emission delay enter observed onset through their sum. With no independent calibration, the association layer reports two null directions and retains only the identifiable combined delay; optimizer convergence cannot split the terms. Sparse pairings cannot identify drift, comparable clock domains do not imply a map, reset/discontinuity invalidates mapped compatibility, and multiple clock maps stay discrete.

Continuous uncertainty combines visual interval/exposure/readout support, acoustic window/sample timing, clock offset/drift, propagation source/microphone/path/sound-speed interval, and emission delay while retaining shared dependency groups. Discrete uncertainty separately preserves event, transient, clock, propagation, emission, source role/location, null assignment, and global topology. Relative scores are uncalibrated and never converted to posterior probabilities. `NOT_IDENTIFIABLE`, `INSUFFICIENT_DATA`, and `MODEL_INADEQUATE` are successful scientific outcomes in the declared cases.

## Generalized modal/vibration audit

Continuous modal uncertainty remains conditional on one exact owner, identity topology, camera hypothesis, acoustic component/count/source alternative, visual observation, geometry, boundary, structural family, response regime, harmonic interpretation, and mode index. Frequency intervals and covariance, damping adequacy, feature localization covariance/correlation, finite exposure/readout, sampling/aliasing, geometry/scale, and boundary/support dependencies remain inside that branch. Those discrete alternatives are never compressed into a covariance or normalized as probabilities.

For a local linear mode, frequency sensitivity preserves the common `K -> cK`, `M -> cM` null direction. The modal layer therefore reports only a generalized stiffness-to-inertia combination unless an independent downstream anchor breaks the gauge. Continuum gauges are declared conditionally from each selected family rather than applying one universal scaling law; geometry scale/thickness, density/stiffness, boundary stiffness, support coupling, mode index, excitation, microphone gain, projection scale, and normalized mode-shape sign/phase remain explicit where unresolved. Acoustic decay is not promoted to intrinsic material damping.

Projected mode shape is compared only after an arbitrary complex scale/sign/phase gauge and retains sparse/nodal/projection/camera/depth/near-degeneracy limitations. A narrow regularized fit cannot identify owner, boundary, index, stiffness, density, modulus, or mass. `MODE_ASSOCIATION_NOT_IDENTIFIABLE`, partial shape, combination-only, unknown boundary/index, insufficient data, and model inadequacy are valid outputs.

## Generalized global shared-latent audit

Global continuous uncertainty is always conditional on one compatibility-valid discrete world/camera/identity/event/mechanics/audiovisual/modal/geometry/boundary hypothesis. Upstream relative scores stay as a vector of diagnostics; they are neither multiplied nor normalized into probabilities. Discrete alternatives, null branches, and multiple numerical modes are not represented by one covariance.

Within a branch, every measurement factor has exact source lineage and dependency groups. Complete admitted cross-covariance is jointly whitened. A zero covariance eigenvalue is an exact subspace, not a reason to add jitter. Shared raw evidence with unavailable cross-covariance permits a structural sensitivity-rank audit but withholds combined continuous standard deviations. Duplicate source factors are refused before solving.

Rank, nullity, null directions, conditioning, and identified combinations apply to the full compatible factor system. Connected-component analysis localizes independent scale gauges and anchors: an anchor removes only the gauge in its compatible connected component. Priors, bounds, regularization, semantic labels, plausible density ranges, and optimizer convergence never change structural rank. Exact augmented-rank inconsistency is `FACTOR_CONFLICT`; approximate disagreement and missing model families remain explicit model inadequacy/discrepancy rather than a precise average.

Mass ratios, generalized stiffness/inertia combinations, and continuum stiffness/density combinations may be identifiable while absolute properties remain `NOT_IDENTIFIABLE`. In particular, generalized modal inertia is not body mass unless an explicit selected forward model establishes that relationship. Product-level mass, density, modulus, and material interpretation begin only after the strict Gate 7 handoff.

## Gate 8 target-level audit

Gate 8 does not interpret a full-rank optimizer result as target identifiability. It projects each exact target direction onto the frozen full-system null space and records the component and anchor state that removed—or failed to remove—the relevant gauge. One anchor calibrates only its connected component. Multiple anchors retain joint covariance; exact inconsistency remains a factor conflict and is never averaged. A narrow profile caused by positivity, bounds, priors, or regularization remains prior/bound dominated rather than measured.

Within one discrete hypothesis, admitted joint covariance propagates through log-coordinate target solutions and nonlinear physical transforms. Shared dependencies without cross-covariance withhold a numerical target standard deviation. Across hypotheses, identity topology, boundary, mode/index, geometry, and structural family remain separate alternatives instead of mixture moments. Property manifolds carry their equation, parameter IDs, conditional uncertainty, allowed region, assumptions, and remaining global gauges; no arbitrary point on a manifold is reported.

The anchored mass-tree reference is a narrow exact propagation example:
one positive calibrated anchor plus connected ratio edges removes the
common mass-scale gauge on that tree. A declared full joint covariance of
log anchor and log ratio factors, including their correlations, propagates
as `T C T^T`. Shared anchor uncertainty creates cross-body correlation;
zero-variance subspaces remain exact without jitter. A missing covariance
entry yields `INSUFFICIENT_COVARIANCE`, not a guessed zero. The equal-tailed
95% lognormal mass intervals are conditional on fixed identity/topology,
Gaussian factors, and the supplied covariance. Numerical overflow withholds
unrepresentable physical mass values while retaining finite log-mass means.
This analytic software result has no empirical coverage or Gaussian-noise
validation for mobile recordings.

The unanchored tree target has a different status for central
identifiability and interval availability. Its signed edge path identifies
`log(m_a/m_b)` despite one unconstrained common mass scale. A complete
joint log-ratio covariance gives conditional variance `s C s^T` and a
lognormal interval; unknown cross-edge terms withhold the interval but do
not erase the gauge-invariant central ratio. In an anchored comparison,
anchor covariance and anchor-to-edge correlation cancel from a ratio within
the same tree. This is an analytic identity under a fixed topology, not
evidence that mobile ratio factors have calibrated Gaussian errors.
The exact tree-path sensitivity also localizes covariance requirements:
`s C s^T` uses only rows and columns whose target sensitivity is nonzero.
A complete calibrated covariance principal block on that support suffices
for the target's marginal interval even if covariance for unrelated tree
branches is unknown. This does not infer independence, condition on those
off-path observations, or imply a full-network mass posterior. Missing
cross terms among on-path factors still yield `INSUFFICIENT_COVARIANCE`.

Redundant ratio evidence is audited through a single fundamental cycle
without silently projecting observations onto a consistent mass network.
For closure sensitivity `c`, the conditional variance is `c C c^T` with
the full declared cross-factor covariance. A positive variance supports a
standardized residual and Gaussian tail area only under the stated noise
model; the tail area is not a probability that the physics model is true.
A zero closure variance defines an exact factor constraint, so an observed
nonzero closure beyond arithmetic roundoff is `EXACT_FACTOR_CONFLICT`.
Unknown covariance leaves the residual visible while withholding a
statistical conclusion. Unmodeled bias and alternative topology remain
outside this analytic result.

The multi-cycle extension retains the whole fundamental-cycle residual
vector and joint covariance. Sharing any tree factor creates off-diagonal
cycle covariance even if edge-factor covariance is diagonal, so multiplying
single-cycle tail areas would be invalid. A positive-definite, numerically
stable closure covariance supports one conditional joint quadratic
discrepancy; singular or poorly conditioned covariance withholds it rather
than adding jitter. The diagnostic is neither a model probability nor a
mass estimator. Exact linear combinations in a singular multi-cycle block
receive a rational null-subspace audit using the admitted finite binary
float covariance and integer closure sensitivities. This avoids falsely
classifying a small positive variance as zero merely because floating
projection rounded it away. An exact null projection beyond a log-factor
roundoff allowance yields `EXACT_CYCLE_SUBSPACE_CONFLICT`; a compatible
or ill-conditioned case still withholds the joint quadratic and does not
establish physical model validity. The exact claim is conditional on the
supplied covariance, whose real-world calibration remains unverified.
The local mass-network covariance validator computes PSD and rank by
exact rational elimination of its admitted finite binary-float entries
after reconciling only roundoff-scale asymmetry. A `1e-16` variance beside
a unit variance remains positive and adds rank; a negative variance or a
nonzero cross term from an exactly zero-variance factor is refused even
when its magnitude falls below a global float tolerance. This is
numerical validity for declared inputs, not evidence that measured
covariance is calibrated or exactly known.
Exact ideal-factor conflicts near unit ratios use ulp bounds scaled by
the actual accumulated log-factor magnitudes. A fixed floor of one log
unit would hide a one-ulp near-unity contradiction even with declared
zero covariance. For graph paths, the bound retains the sum of absolute
log edge magnitudes, so cancellation to a near-zero potential does not
erase arithmetic error accumulated along order-one edges. The result is
an arithmetic consistency audit under ideal input assumptions, not a
measurement precision claim for a mobile recording.

The two-anchor compatibility reference maps each calibrated kg anchor to
a ratio against a notional 1 kg unit and audits the resulting cycle. That
unit is a mathematical reference, not another measured body. Anchor
uncertainty and anchor-to-ratio covariance enter the same closure variance;
independence is never inserted implicitly. Two agreeing exact anchors
establish structural scale compatibility within the selected tree, while
two incompatible exact anchors yield `EXACT_FACTOR_CONFLICT` rather than
an averaged mass. With finite uncertainty, a Gaussian standardized
discrepancy is conditional and does not by itself select a model or justify
fusing masses. Missing covariance preserves the discrepancy but withholds
its statistical interpretation.
Single- and multi-cycle covariance requirements can also be localized to
the nonzero closure-sensitivity columns. A graph bridge has zero weight in
every fundamental cycle; missing covariance for that bridge cannot affect
`R C R^T`. A complete principal covariance block across the cycle support
is still required, including shared tree edges and all cross-cycle terms.
The two-anchor closure uses only anchors and ratio factors on the path
between those anchors. These are support-local diagnostics, not joint
network posteriors or conditional updates using off-support observations.
The cross-component ratio query makes independent mass-scale gauges
explicit. One anchor in only one component cannot identify a ratio to a
second unanchored component. An anchor in each participating component
removes both gauges for that ratio, but cross-anchor covariance still
contributes to uncertainty; an unknown cross term withholds the interval.
Multiple anchors in either target component are not silently chosen or
pooled; they require the separate compatibility audit. Factor covariance
in unrelated components is outside this target marginal. The conditional
lognormal interval is an analytic result for the selected topology and
declared factor covariance, not an experimentally validated mass claim.

For the declared modal family `omega_i^2=k_i/(alpha_i m_body)`, each
frequency adds one log-linear row but also brings mode-specific stiffness
and participation unknowns. Exact nullspace analysis shows that arbitrarily
many such frequencies leave a body-mass gauge. Even independent stiffness
calibration for one mode and participation calibration for another leave
that target gauge. A stiffness and participation calibration for the same
mode removes it conditionally on fixed mode identity, structural family,
boundary, and coordinate normalization. Remaining nuisance null directions
do not necessarily make body mass unidentifiable, so the audit projects the
mass target rather than requiring full-system rank. No mass value or
practical uncertainty is reported by the structural reference.
Sharing one stiffness scale across modes reduces nuisance dimension but
does not by itself fix absolute mass: frequencies observe only
`log k0-log m_body-log alpha_i` plus known modal coefficients. Even known
participations across many modes retain the common stiffness/mass gauge.
Independent calibration of `k0` and at least one participation removes it
conditionally. The family and coefficient assumptions cannot be promoted
from a detected spectral peak; alternative structural families and
boundaries remain discrete uncertainties outside this rank audit.

The simultaneous contact incidence reference separates body net impulse
from individual contact impulse identifiability. For a fixed resolved
one-axis graph, null directions of `B` leave all body net impulses
unchanged; an individual contact is reportable from exact body net
impulses only if its coordinate is zero in every such direction. Cyclic
and parallel contacts can be unidentifiable even if an optimizer returns
one precise impulse vector. Each body-only connected component imposes a
separate isolated total-impulse constraint; an explicit environment edge
changes that structure rather than being hidden in a conservation fit.
No net impulses, masses, contact geometry, timing, covariance, or
physical contact claim are inferred by this structural audit.
Across several fixed simultaneous-contact events, shared body masses
enter one exact linear system with event-specific contact impulses.
Nullspace projection checks each mass separately, so a calibrated
external impulse does not automatically anchor all masses. Exact
incompatibility or a uniquely nonpositive mass is a model conflict;
underdetermined positive-mass feasibility remains unassessed. All
statuses are conditional on exact velocity changes, complete calibrated
external impulses, fixed topology, and a resolved 1D axis. Camera,
tracking, identity, event, and force uncertainty are absent from this
rank reference and prevent a real absolute-mass claim.
Independent exact mass-anchor rows can remove a component's scale gauge
and are checked against all event equations. A conflicting anchor is a
model discrepancy, not permission to adjust event impulses or masses
until equations close. Anchor locality and unresolved contact-cycle
impulses remain explicit; real anchor uncertainty and shared calibration
dependencies are not represented by this exact reference.
The exact shared-mass reference now projects strict `m_i > 0`
inequalities through its affine nullspace. It distinguishes linear
inconsistency, no positive mass vector, positive feasibility, and a
declared Fourier-Motzkin resource-limit refusal. Positivity can rule out
a whole branch; it must not be used to invent a unique mass in a
strictly positive open family. The check remains conditional on exact
declared dynamics and does not validate unilateral contact forces.
When a candidate event explicitly supplies a resolved unilateral
normal and oriented contact ID, the same exact inequality audit can
require its signed impulse to be nonnegative. Mixed strict mass and
weak contact inequalities are kept distinct through elimination.
Positive masses alone may be feasible while every allowed contact
impulse split violates a declared unilateral sign. This is a
conditional branch conflict, not evidence of a different contact
model, and unknown orientation must not trigger the sign constraint.
Mass-coordinate projection retains endpoint openness and infinity from
the mixed strict/weak feasible family. An interval or singleton is
conditional on the selected contact-sign and exact-measurement model;
it is not an uncertainty posterior. A singleton caused only by
inequalities is distinguished from structural rank identifiability.
Projection resource exhaustion withholds that target's bounds and does
not narrow them heuristically.
Contact impulse projections are event-specific and preserve parallel-
edge/cycle ambiguity even when all masses are identified. Their exact
feasible bounds are distinct from measured impulses or uncertainty
intervals. Infeasible and resource-limited branches withhold bounds;
the selected contact graph and orientation remain discrete
model-dependent assumptions.
Interval-valued velocity and calibrated-force evidence can retain
support uncertainty without replacing it by point inputs. The
set-membership reference uses existential overlap inequalities and
reports exact rational mass bounds with open/closed endpoints. If only
marginal intervals are known, correlations and shared camera/force
calibrations make its rectangular feasible set an outer envelope;
mass bounds cannot be called calibrated uncertainty or physical
identifiability. A declared joint rectangular support is a separate
strong assumption. Resource exhaustion withholds the affected bounds.
Named shared additive force-bias groups retain one latent N s offset
across assigned body/event constraints. This can prevent false support
narrowing from repeats or falsify a model that separate marginal force
intervals would admit. A declared group does not imply independence of
the remaining residual intervals or make their bounds probabilistic.
The output distinguishes a fully declared latent rectangle from a
partial joint outer set.
An independently sourced mass-anchor interval can bound the shared
absolute scale without claiming an exact mass. Its endpoints are
support limits, not a coverage interval or a Gaussian standard error.
Multiple anchors or shared anchor/force/trajectory calibration would
need joint dependency constraints before a fused set could be called
exact; the current optional map admits one interval per body and
otherwise remains an outer envelope when dependence is unknown.
Constraint provenance in the interval reference includes all overlap,
positive-mass, unilateral-sign, shared-bias and anchor rows before
deduplication. Exact coefficient vectors and ordered latent variables
make each reported bound reproducible from its declared support.
Repeated identical rows retain distinct source IDs; they are not
independent measurements merely because the solver accepted both.
The image-velocity contact reference distinguishes effective inertia
`q=s*m` (kg m/pixel) from inertial mass `m` (kg). Even calibrated N s
impulses can identify `q` while absolute mass retains a positive
camera-scale gauge. A common scale cancels in mass ratios, so some
ratios can be structurally identified when individual `q` coordinates
are not. Nonuniform perspective/depth scale removes even that simple
reparameterization; no metric scale or kg mass is fabricated.
A separately calibrated positive scale interval can turn q support
into necessary kg mass bounds by interval division. These bounds
are exact feasible-set projections only if independent calibration is
admitted and complete joint `q,s` support is declared, or independently
admitted scale is point-valued. Independent calibration
provenance alone does not establish rectangular joint support.
Otherwise the quotient is an outer
bound, not a posterior or validated confidence interval. An exact
scale plus exact q may yield an algebraic singleton without implying
experimental mass validation.
For a finite non-singleton q/scale range, undeclared scale dependence
is reported as an outer-bound-only status. An independently declared
scale calibration with complete joint support permits a conditional
interval claim in this exact-input reference. Endpoint equality can still establish an
algebraic singleton when both admitted supports are exact points.
The interval image-motion variant retains velocity/force support before
scale division. A result labeled a conditional joint-set projection
requires declared joint support for the interval contact inputs and an
independent metric-scale calibration, plus complete joint `q,s`
support when scale is nonpoint. Otherwise the kg interval is an
outer bound with unmodeled dependency, even if both endpoint numbers
are finite. A finite outer bound is not a posterior or an accuracy
claim; an infeasible shared-force-bias branch remains a model conflict.
Even if an outer envelope collapses to one number, unresolved joint
support or shared scale calibration prevents an identifiability claim;
the singleton is retained only as an outer-set boundary diagnostic.
Camera timebase rate contributes a second multiplicative gauge when
image velocities are px per camera-clock second. If either spatial
m/pixel scale or physical-seconds-per-camera-second rate is unknown,
calibrated impulses can at most constrain `q=m*s/r`, not kg mass.
Dividing/multiplying q interval bounds by separately supplied positive
scale/rate intervals gives a conditional kg interval only under the
declared complete joint `q,s,r` support with independent calibrations,
or when both independently admitted calibrations are point-valued and
dependence is irrelevant. Merely declaring independent
calibration provenance does not make the joint support rectangular.
Shared calibration dependence
leaves an outer bound. Clock offset alone cannot fix rate; drift and
latency alternatives remain outside the common-rate reference.
The planar contact-rank reference distinguishes missing rotational
evidence from a measured zero angular impulse. Its exact sensitivity
matrix contains only declared admissible body translation and torque
rows. Independent angular net impulse information can remove a
parallel-contact split gauge when known metric lever arms differ; one
angular row may resolve just one of two planar impulse components.
An angular velocity measurement alone does not fix angular impulse
without calibrated inertia, and unmodeled external torque invalidates
the selected rows. This is structural identifiability conditional on
exact geometry and net contact impulse inputs; it has no covariance,
numeric impulse estimate, or physical contact validation.
Evaluating the planar left-null equations against exact declared net
contact impulses is a necessary selected-model compatibility check.
One nonzero relation makes the selected exact contact graph inconsistent;
structural rank remains a diagnostic but its conditional component
claims are withheld. Zero residuals show only algebraic consistency.
With noisy or correlated estimates, exact equality is inappropriate
until a calibrated joint uncertainty and discrepancy model is supplied.
The correlated planar reference checks each necessary relation using
its complete supported principal covariance block. Unknown covariance
outside that relation's support is irrelevant to its individual
diagnostic; a missing supported cross term blocks it. A positive
variance gives a conditional Gaussian standardized residual and
two-sided tail area, never a probability that the graph is true. A
zero-variance relation is an exact subspace and can conflict. The
reference deliberately computes no joint score because different
left-null relations can share uncertainty. Metric lever-arm
coefficients determine each relation's effective units; covariance
entries may mix linear and angular impulse units. No empirically
calibrated covariance or physical contact validation is claimed.
Finite lever-arm alternatives keep geometry uncertainty separate from
within-branch impulse rank. If one supplied branch retains a contact
impulse null direction, that component is not identifiable across the
declared set. If every supplied branch has full component rank, only
conditional structural uniqueness in each branch follows; without
right-hand-side solutions and cross-branch agreement there is no
branch-invariant impulse value. Branch probabilities are unavailable,
and the finite list is not an exhaustive geometry posterior.
The exact-input cross-geometry companion separates within-branch
structural uniqueness from value invariance. A unique contact impulse
in two branches can differ because their torque sensitivities differ.
Only an identical rational component across all exactly compatible
declared branches receives an algebraic invariance status; that is
conditional on the finite branch set and exact net impulse inputs.
Neither exact branch rejection nor an invariant algebraic value is a
calibrated mobile measurement or proof that all plausible contact
points were enumerated.
The shared planar inverse adds rotational inertia as a persistent
latent variable rather than assuming missing rotation has zero change.
An isolated contact can couple mass and inertia without fixing their
common scale. Complementary calibrated external linear/angular
impulses across repeated events can remove that algebraic gauge.
All mass and inertia coordinates must admit a jointly strictly positive
solution; linear-system consistency or a narrow numerical solution
alone cannot override positive-physics infeasibility. The reference
uses exact declarations and reports no covariance, calibrated mass,
inertia measurement, or real contact inference.
Affine proportionality can identify `m_a/m_b`, `I_a/I_b`, or `I_i/m_i`
even when each numerator and denominator has a common unanchored scale.
The ratio check follows the joint positive-feasibility check so a
formally proportional but physically impossible solution cannot yield
a claim. Exact rational ratios are conditional algebraic values under
the supplied geometry, motion and calibrated-impulse assumptions; no
measurement coverage or cross-model invariance follows.
An independently calibrated positive mass or inertia anchor can break
a planar shared-scale gauge, but only within the connected selected
event/geometry system. Conflicting anchors remain model conflicts;
unobserved rotation and disconnected bodies retain their own gauges.
The exact-anchor reference does not represent shared calibration error
between anchors, trajectory, and external impulse inputs; such data
would require a joint uncertainty model before physical estimation.
Declared unilateral planar normal directions add weak nonnegative
impulse projections to the exact feasible set. A model may admit
positive masses and inertias but fail once an anchored contact demands
a negative normal reaction. Such failure is a selected contact-regime
conflict, not evidence for a particular alternative. The normal
orientation is an assumption and undeclared contacts remain signed;
friction and slip are not inferred. Constraint resource exhaustion
withholds ratio and coordinate claims.
The optional planar Coulomb impulse envelope adds `μ n·J ± t·J ≥ 0`
for a declared nonnegative event coefficient and contact normal. It
does not infer a coefficient, stick/slip law or material. Normal-only
feasibility is retained separately so cone failure is localized.
Weak inequalities can force a linear gauge to a single feasible
boundary point; therefore equality-nullspace variation alone cannot
prove constrained non-identifiability. Exact coordinate projections
now distinguish feasible-set singletons from open/closed intervals for
mass, inertia and impulse components, with resource-limit withholding.
Ratios varying along the equality family are now projected through a
positive-denominator linear-fractional transform. Weak constraints
can yield a singleton ratio or a finite/open/unbounded interval;
equality-invariant ratios remain invariant under added constraints.
The reciprocal variable is strictly positive, preserving unattained
limits at infinity as open endpoints. Resource exhaustion withholds
the projected ratio rather than reporting a partial range.
These bounds are exact selected-model support sets, not calibrated
confidence intervals or posterior uncertainty.
The planar shared-contact-point check uses supplied metric center
positions and both center-relative lever arms. Exact mismatch is a
selected-geometry conflict before any impulse or mass/inertia claim.
Missing center positions leave the necessary condition unverified;
they do not imply coincident contact points. Exact equality does not
establish body surface intersection, contact occurrence or timing.
No center-position uncertainty is represented in this structural
reference, so noisy mobile positions cannot be judged by exact equality.
Whole-group planar momentum closure can constrain shared masses and
inertias without identifying individual contact points. Total linear
balance may fix a mass ratio but not its common scale. Complete
angular observations and event-time centers can link inertia to mass;
one missing angular change withholds the entire angular closure row.
External torque is about the same fixed origin and must be calibrated,
including an explicitly declared zero. The exact-input rank and
positive-feasibility outputs are conditional on complete isolated
participants and the impulsive approximation; they are not calibrated
uncertainty or evidence that the group was actually isolated.
The homogeneous positive-scale certificate formalizes a global
absolute-mass and inertia gauge for the feasible, unanchored,
zero-external-right-hand-side exact model. Signed shared biases scale
with the body latents. Even a full-rank numerical fit elsewhere cannot
override this structural result. Failure to obtain this particular
certificate does not certify absolute scale; other null directions or
model alternatives may remain. Infeasible positive systems do not
claim a family of physically admissible solutions.
Independent component-scale certificates prevent a calibrated event
for one disconnected body group from being treated as a mass anchor
for another. The partition is based on actual nonzero coefficients,
including shared signed bias columns and angular coupling. Each
certified component lists its variables and touching equations, and
every body latent in it must remain rank-unidentified. A component
without this certificate may still have a different gauge; absence of
the certificate does not establish an absolute mass or inertia scale.
The whole-group left-null diagnostic separates equation conflict from
parameter non-identifiability. A signed residual of an exact necessary
relation is model discrepancy, not a fitted external impulse or an
automatic outlier label. Relation coefficients may combine linear
and angular rows and carry corresponding effective units. In noisy
mobile estimates, exact nonzero residuals would require a calibrated
joint covariance and discrepancy model before statistical rejection.
Named whole-group external linear-impulse bias groups preserve a
shared signed x/y systematic across their assigned events. Treating
the same bias as a fresh independent error per repeat can create
false mass precision. A shared bias may itself remain gauged with mass
under identical motion; differing motion or an independently calibrated
unassigned event can resolve the selected algebraic model. Identical
motion with contradictory measured forces cannot be rescued by one
common bias. This reference has no estimated bias distribution,
covariance or traceable device calibration.
Named whole-group angular-impulse bias groups preserve a shared
origin-torque systematic across admitted complete angular rows.
Identical repeats may leave inertia and bias jointly unidentifiable;
complementary angular changes or an independent calibrated row can
resolve that exact selected system. The angular bias is distinct from
linear x/y bias. Translating the angular-momentum origin when linear
external impulse carries an unknown bias requires its true value and
joint calibration; the measured biased impulse is insufficient for
the P164 origin conversion. No torque-bias distribution or real
calibration is inferred.
Finite whole-group bias assignments are competing selected models.
An exact no-bias branch may conflict while a shared-bias branch is
feasible, or an event-specific bias branch may retain a mass gauge
that a shared-bias branch resolves. Consensus mass/inertia status
requires every feasible declared branch to identify the coordinate;
the exact rational coordinate value must also agree across those
branches. The same rule applies to ratios. Different identified values
are model-dependent and produce no consensus number. A gauged feasible
branch or resource-unresolved branch cannot be dropped to improve
identifiability, and the finite list is not an exhaustive posterior.
Bounded whole-group external impulses are support sets rather than
exact point forces. Exact rational positive-feasibility checks can
show that repeated intervals are jointly incompatible without forcing
a mass estimate to fit either reading. If supplied intervals are only
marginal supports, their rectangular intersection is an outer set;
nonempty outer feasibility does not prove the unknown joint support
contains a valid parameter vector. A declared joint rectangle permits
conditional set-feasibility, never statistical coverage. No mass or
inertia interval is projected by this stage, and resource exhaustion
withholds the conclusion.
The bounded whole-group companion now projects mass, polar inertia,
mass ratio and inertia/mass supports with exact endpoint openness.
Only a declared joint rectangular support can make a singleton a
conditional set-identifiability claim. If the inputs are marginal
intervals with unknown dependence, the same rational endpoints form
an outer envelope, not an exact joint feasible set; a one-number
outer envelope remains non-promoted. Positive denominator ratio
projection preserves open limits. These supports are not calibrated
confidence intervals or mass accuracy evidence.
In the bounded whole-group model, a named signed bias stays shared
across assigned external-impulse intervals. Repeated intervals with
one offset cannot be treated as independent mass information. Exact
projected bounds reflect the declared bias topology; changing from
one shared group to event-specific offsets can change feasibility and
identifiability. Biases remain unconstrained in sign and may preserve
an unbounded positive mass/inertia family. The joint rectangle versus
outer-envelope distinction still applies to measured interval support,
and no bias covariance or real calibration is inferred.
Named cross-event external-impulse halfspaces can express known linear
dependency that marginal intervals lose. Their joint-support status
is explicit: a declared complete polyhedron permits conditional set
projections, while partial joint bounds plus marginals remain outer
support. An empty outer intersection rejects the selected model even
without a complete joint-support declaration. These exact bounds do
not imply statistical coverage or measured force calibration.
Marginal interval hulls of exact left-null impulse relations provide
sound necessary-model conflict diagnostics. If zero lies outside a
relation's hull, no dependency among those marginals can rescue that
selected closure. If zero remains inside, the relation alone says
nothing about joint feasibility, positivity, or model correctness.
These basis-level interval checks are not exhaustive explanations of
an infeasible polyhedron or statistical significance tests.
Projected shared-bias bounds expose calibration-model uncertainty
instead of hiding it inside mass support. They retain signed values
and open endpoints, including an unbounded lower direction when a
positive mass can grow without limit. A singleton in an outer set is
not an identified bias. Even a singleton under a declared complete
joint support is conditional on that calibration topology and exact
motion rows, without a traceable sensor calibration claim.
Finite bounded bias alternatives expose calibration-topology model
uncertainty separately from each branch's external-impulse support.
An exact singleton in one selected branch does not identify a shared
physical quantity if another feasible branch has an interval or a
different singleton. A branch with outer-only support cannot certify
model-invariant identification. Conflicting branches may be rejected
under the selected exact motion/support assumptions; resource and
insufficient branches cannot be discarded merely to narrow a result.
No branch probabilities or empirical support coverage are inferred.
Homogeneous bounded-support scaling is a structural absolute-scale
certificate only for a feasible explicitly complete joint rectangle
or polyhedron. Strict positivity is preserved by every positive
scale factor, including when signed bias columns co-scale. A
homogeneous outer approximation alone does not prove the true joint
support has the same symmetry. Failure of this sufficient test does
not establish absolute-scale identification.
Independent homogeneous components of a complete bounded support
carry separate positive scale gauges. A nonzero force endpoint in a
disconnected component does not calibrate another body's mass.
Cross-component support constraints can couple scales, but absence
of this simple certificate still does not prove an absolute body
coordinate identifiable. Outer or infeasible supports do not receive
a physical component-scale claim.
The linear whole-group velocity/impulse reference separately reports
the sufficient global gauge when its feasible declared joint support
is homogeneous with exact zero external impulses and no admitted mass
anchor. For an outer rectangle it labels only homogeneous outer-set
symmetry, even if mass-ratio bounds are singleton. This avoids
promoting a marginal approximation into physical identifiability.
The linear whole-group reference can also certify independent
homogeneous mass components. A nonzero impulse or anchor in one
disconnected component does not calibrate another. Components are
formed from shared inequality columns, including signed bias
latents. With marginal outer support, only outer component symmetry
is reported. This sufficient partition does not replace a full
nonlinear identifiability analysis.
Metric velocity-change support cannot be collapsed to a midpoint
before inverse mass inference. In the linear whole-group interval
reference, positivity converts event-wise velocity support into exact
lower/upper possible group impulses for a fixed mass vector, and
their overlap with external-force support into linear constraints.
The bounds are conditional on complete declared rectangular joint
support across axes, bodies and events. Correlated camera or timing
errors make marginal rectangles outer approximations. Rotation and
angular closure remain withheld rather than treating uncertain
linear and angular rows as independent.
Independently declared mass-anchor intervals can break a dynamic
mass-scale gauge in connected body groups without claiming a point
calibration. An uncalibrated or circular anchor is retained as a
withheld input and contributes no inequality. The `independent`
declaration is not experimental proof; its lineage and interval
coverage remain external validation requirements. Disconnected
bodies retain their own scale freedom.
The continuous piecewise-linear event reference projects a velocity
jump jointly from all admitted pre/post position intervals rather
than differencing two noisy adjacent frames. Event position continuity
is an explicit selected-model constraint. A narrow interval from
exact event time and metric position rectangles is conditional on
those declarations; with unknown joint position dependence it is an
outer bound. A failed trajectory model does not locate the fault in
tracking, camera correction, event time or acceleration. Exact
rational jump endpoints are preserved through the P191 handoff.
Finite event-time branches make timing model uncertainty visible.
Exact position tracks may reject a wrong event time while retaining a
compatible one; several compatible bounded branches withhold a
precise jump. Under the continuous-position model, a sample at the
declared contact time constrains the shared event position; its
pre/post velocity phase is irrelevant. Such a sample cannot resolve
a missing observation on either side, but with one observation on
each side it can complete the rank-three trajectory design. A 2+1
or 1+2 pre/post design also has full rank without an event sample.
Exposure and timestamp
uncertainty still need to be represented in the supplied support.
Even an invariant
value across the finite list is conditional on having included the
physically correct time and on the other trajectory assumptions.
Axis-wise jump status is separate from two-dimensional vector status:
an uncertain y component cannot erase an independently identified x
component. The reported per-axis hull encloses the declared finite
branch union but may include unsupported gaps. A withheld branch
prevents a complete hull; unresolved joint support makes it outer.
The exact affine intersection certificate removes the finite-grid
approximation only under declared exact metric positions, exact
timestamps, affine pre/post motion and an observation-free timing
window. A unique common intersection is identifiable within that
selected model. Coincident lines preserve a free event-time gauge
even though their velocity jump is zero. Parallel displacement,
different x/y intersections, a nonaffine segment or an intersection
outside the window is model conflict. This certificate has no
measurement-coverage or physical-contact validation claim.
For exactly two samples on each side of an observation-free gap,
bounded position intervals produce affine extrapolation intervals.
The contact-time support is their x/y overlap set intersected with
the gap, computed with rational weak inequalities. A singleton is
conditionally identifiable only with declared complete rectangular
joint position support; undeclared cross-sample or cross-axis
dependence makes the same interval an outer bound. A nonempty width
is timing uncertainty under this selected affine model, not an
empirically calibrated confidence interval.
Bounded sample timestamps enter a separate outer calculation. It
prunes time cells only when interval extrapolation proves pre/post
position support disjoint. Interval arithmetic intentionally
over-encloses repeated timestamp variables, so surviving cells may
include impossible times. A narrow surviving cell is not a point
identification or calibrated confidence interval. If timestamp
ranges do not establish pre/contact/post phase order, or a partition
resource cap is reached, the calculation withholds the time bound.
If every cell is safely pruned, the selected affine model conflicts
with the declared time and position supports.
Once a nonempty timestamp-aware time support survives, interval
division yields outer pre/post slope and jump bounds from the four
uncertain sample times and positions. These marginal bounds ignore
their dependence on the contact-time cells. Any group mass or ratio
support using them remains outer and cannot establish a point mass.
Uncertain-timestamp surviving cells can enter a multi-body event as
outer time support. The group's interval uses their hull and may
fill pruned gaps. A singleton remains outer. Disjoint
outer event hulls still suffice for strict temporal precedence under
the selected models.
The four-sample reference's marginal pre/post slope intervals give
a conservative jump interval. It is not joint support with contact
time: feasible slope and time values can be correlated by continuous
position. Whole-group mass closure using these marginal jump bounds
is explicitly outer, even if the timing support is a singleton and
the external impulse is exact. The group must be declared complete
and isolated; a singleton outer mass ratio is not identified.
For two event-time supports, strict separation of their intervals
is sufficient to order them under the selected model, including
when a support is outer. Touching or overlapping supports do not
resolve order. Selected-model simultaneity requires equal exact
conditional singleton times for both events; an outer singleton
cannot establish simultaneity. Pairwise order decisions do not
impose a total sequence on unrelated or unresolved event pairs.
Numerical event-time intervals are comparable only inside one
declared clock domain. Matching IDs do not themselves calibrate
offset, drift or interval coverage. Different or missing domains
withhold pairwise order and simultaneity until a calibrated clock
relation is supplied.
An externally declared offset interval to one reference clock can
support cross-domain strict order if the transformed event intervals
remain disjoint. Interval sums are outer under possible dependence
and drift. Wide offsets can erase apparent order; an exact
transformed coincidence does not establish cross-clock simultaneity
here. A typed declaration is an admission condition, not evidence
that the interval covers real latency or drift.
An affine clock relation adds uncertain positive rate as well as
offset. Mapping a signed local time uses all endpoint products,
since multiplying a negative time by a larger rate moves it earlier
in the reference clock. The transformed range is outer; a wide
rate interval can turn apparent precedence into unresolved overlap.
Rate/offset support coverage remains an external calibration claim.
Repeated-event mass closure uses a single persistent mass variable
for each anonymous body only after declared identity and strict
event-time separation plus an explicit impulsive-event model or a
complete bounded finite force window for each interaction. Finite
windows must sit inside the pre/post observation gap and enclose
the effective affine intersection marker. Their full supports must
strictly separate on declared calibrated clocks. The marker is not
treated as physical contact onset. Ordered markers do not establish
disjoint force histories if contacts may last. Overlapping or cross-clock-unordered events
cannot be treated as independent sequential impulses. If separate
events demand incompatible masses, selected-model conflict is
reported; masses are not adjusted to force agreement. Even a
singleton mass support from marginal P205/P213 jumps is outer and
does not establish absolute mass identifiability.
The pre/post samples for each shared body must also remain in their
own velocity phase relative to all other modeled interactions.
Pairwise mapped timestamp intervals are checked against full force
windows with strict inequalities. If a sample may cross another
interaction, mass closure is withheld rather than counting its
velocity jump twice. This does not detect hidden forces.
Clock-rate uncertainty also changes velocity units. A jump measured
per local second is divided by the calibrated positive rate to the
physical reference second before impulse balance. Endpoint quotient
hulls retain rate/jump dependence as unresolved outer support. An
offset changes order but not velocity magnitude. Reference-clock SI
calibration and affine-map coverage remain external declarations.
The mass handoff requires an explicit physical-SI-second declaration
for nonzero or unknown external impulse and named-bias models.
Without it, an unknown common time scale can trade against absolute
mass under known nonzero impulse; relative clock maps do not remove
that gauge. Positive time-scale pseudo-masses `p=m/s` can still
constrain ratios because their common unknown scale cancels in
`p_i/p_j`; the pseudo solver suppresses absolute kg fields and
does not insert a kg anchor as a pseudo-mass constraint.
Independent kg anchors can subsequently project outer mass bounds
through those ratio intervals; an incompatible intersection rejects
the selected branch. The projection retains open and infinite
endpoints and cannot recover the full joint ratio/anchor posterior.
Its absolute-scale status is model-dependent anchored outer support,
not the unanchored clock-scale gauge; a contradictory anchor branch
withholds the scale claim entirely.
Exact zero external impulses with no named bias are
homogeneous, so one common positive time conversion cancels and
mass ratios remain available. An independent kg anchor can set the
absolute mass scale through those ratios without clock calibration.
The declaration does not verify device clock accuracy or coverage.
An external impulse expressed in an unregistered instrument frame
cannot constrain component-wise metric velocity jumps. The
separated-event reference requires a same-axis declaration for
nonzero or partially bounded impulse vectors. Exact zero vectors
need no orientation, and fully unbounded vectors add no axis
constraint. The declaration does not validate spatial calibration.
An event with multiple bodies also requires their velocity jumps to
share a metric x/y basis. Exact zero net external impulse does not
repair mismatched participant axes. The reference withholds such a
group without a common-axis declaration and retains the declaration
as a selected-model assumption, not a calibration result.
An independently declared mass-anchor interval can narrow the shared
outer support across events, but the reference does not validate its
calibration independence or coverage. An undeclared anchor is inert.
Even an anchored singleton remains an outer bound under unresolved
time/velocity dependence, not a measured posterior.
A named shared additive impulse bias remains a latent calibration
quantity across its events. It may reconcile apparent mass conflict,
but assigning each event an independent free bias can leave mass
unbounded. Bias-group membership requires external justification;
the reference does not validate a measurement device or its drift.
The zero-bias comparator uses the same motion, impulse and anchor
evidence as the named-bias branch. Feasibility of both leaves the
bias explanation unresolved. Feasibility of only the bias branch
rejects the zero-bias selected model, but is not a probability or
proof of a real calibration offset.
Repeated-event mass closure checks the internal event-order
certificate against its timing and clock inputs. This guards against
provenance mismatch; it does not turn declared clock coverage into
empirically verified timing uncertainty.
Intersecting body-specific continuous time supports can tighten a
common event window without choosing a favored body. Empty
intersection is selected-model conflict. A singleton intersection is
conditionally identifiable only when every body's time support and
the cross-body position dependence are declared complete. Shared
camera or tracking errors can make marginal intersections merely
outer; no participant association or physical contact follows from
interval overlap alone.
The common-time intersection may mix exact conditional four-sample
body supports with longer-track necessary outer supports. One outer
body support leaves the shared time outer, even if the resulting
intersection has a single rational endpoint. A longer-track global
affine conflict rejects the selected common event; resource
withholding cannot be converted into a precise group time.
With more than two samples per side, intersection of all four-sample
timing supports supplies a necessary outer interval. Pairwise
consistency does not prove that one shared pre line and one shared
post line fit every observation simultaneously. The outer interval
may be a singleton and still must not become an identified event
time. A conflicting subset is sufficient to reject the selected
affine model; a resource cap must withhold unexamined subsets.
Global affine-segment feasibility across all samples can reject a
track even when each admissible four-sample timing subset is
nonempty. It constrains one intercept and slope per side and axis,
and carries exact row provenance. Passing that gate still leaves
pre/post meeting and cross-axis dependence unresolved; it cannot
upgrade the multi-sample time support from outer to exact.
For multiple bodies, a unique shared exact time requires at least
one body to constrain time and every other time-constraining body to
agree. Coincident-line bodies provide zero jump but cannot turn a
free group time into an identified one. Different body intersections
falsify the selected common-time event even when each individual
trajectory fit is exact. A shared time alone does not identify
absolute mass: isolated group dynamics may retain a global scale
gauge, and flat bodies may remain unconstrained.
The multi-body handoff keeps one common event-time branch for all
participants. Body-specific trajectory conflict, insufficient design or
outer position support cannot be silently replaced by a different
time or a precise mass ratio. A complete joint rectangle declaration
must cover cross-body position/velocity and external impulse support;
the separate body trajectory flags alone do not establish it. The
finite-time consensus remains conditional and does not settle body
identity, isolation or event-time coverage.
An independently declared mass-anchor interval is shared across all
finite event-time branches for the same anonymous body. Branchwise
group inference propagates its interval, then the coordinator asks
whether any exact mass is invariant across compatible times. A bounded
calibration does not become an exact mass by selecting a contact time.
Independence-undeclared anchors contribute no support constraint, and
the declaration itself does not verify measurement lineage.
The finite-time mass and ratio hull retains bounds when compatible
branches each have broad support. It never turns the convex hull of
a branch union into an exact support set: gaps can be physically
excluded within the selected finite alternatives. Missing branches
or resource-limited projections withhold a global hull. A branch
with unresolved joint dependence makes the hull an outer bound.
Open endpoints remain open only when every branch attaining that
extremum excludes it; unbounded endpoints remain unbounded.
Conditional modal mass support requires separately supplied positive
stiffness and participation-factor supports for at least one admitted
mode. Frequency alone leaves the mass/stiffness gauge intact. Multiple
complete modes can narrow the shared body mass or expose selected-
model conflict. Without a declared complete joint product support,
even a one-number marginal intersection remains an outer bound. A
complete-support singleton is conditional on mode identity, boundary
and coordinate convention; it is not an experimentally validated
mass measurement.
The modal reference distinguishes a missing numeric factor from a
factor with no declared independent calibration. Both leave the
absolute-mass scale unresolved for that mode. A supplied stiffness
inferred from the same frequency cannot be reused as independent
mass evidence. This admission rule does not validate the truth of a
declaration; its provenance and accuracy remain experimentally open.
The modal body-attribution gate is separate from calibration
independence. A complete numeric mode with calibrated stiffness and
participation still provides no body-mass constraint unless its
ownership by the target body is explicitly declared. The declaration
does not resolve real source ambiguity; competing support/body mode
assignments must remain visible in any applied inference.
The finite modal-alternatives coordinator treats unresolved source
ownership as model uncertainty rather than a larger error bar around
one chosen mass. An unattributed or unselected-family branch has no
body mass support and blocks consensus; a different exact singleton
is model-dependent; an interval or outer-support branch withholds a
precise invariant. Rejected selected-family branches remain visible.
The finite branch list has no calibrated probabilities and cannot
establish physical mode ownership.
Across modal attribution branches, dynamic mass evidence is retained
even when an acoustic candidate belongs to support or room. That
branch supplies no extra body-mass equation; it does not erase an
independently identifiable dynamic mass. Conversely, a body-mode
singleton in one branch cannot override a broader dynamic-only
branch. Model conflicts remain distinct from missing support, and
cross-channel independence remains an unverified declaration.
Interval-velocity dynamic support can enter the same set-based modal
fusion contract as point-velocity dynamic support. Its forward-model
method remains distinct, and outer velocity/force support prevents a
conditional exact multimodal claim even if the modal channel is
complete. The handoff does not calibrate derivative uncertainty or
joint camera/timing dependence.
Dynamic and calibrated modal mass supports are separate evidence
channels. Their intersection is a compatibility test and a set
operation, never a weighted average or a posterior. Empty
intersection can reject the two selected models together even when
individual channels remain feasible; it does not identify which
channel, calibration, contact, or mode assumption failed. Cross-
channel separability is an explicit unverified declaration. Without
it, or without complete support in either channel, a nonempty
intersection remains outer-only and a singleton is not identified.
Open support endpoints remain open during this test.
Feasible bounded branches can still have a resource-limited projection
for one target. The finite-branch coordinator marks that target as
computationally unresolved and withholds its consensus value, while
other targets retain their own statuses. A failed elimination must not
be called physical non-identifiability.
The exact contact-to-group certificate makes the relationship between
the selected internal contact model and whole-group closure explicit.
Zero residual columns follow only from complete paired action and
reaction at a common world point. A body-environment contact leaves
reaction columns, so isolated closure cannot be imposed unless those
impulses are independently included in the external total. A nonzero
angular residual from mismatched lever arms is a geometry conflict,
not a measured torque. No uncertainty calibration follows from this
structural identity.
For explicitly exact supplied body net impulses, the same reference can
check each isolated component's left-null zero-sum equation using exact
rational representations of finite binary floats. A violated equation is
`ISOLATED_MODEL_CONFLICT` with a signed unexplained impulse; it does not
identify whether an external force, wrong participant/contact topology,
camera error, timing error, or mass error caused the mismatch. An explicit
environment edge removes that component's isolation constraint rather
than silently adding an unknown reaction to every model. This exact-input
check has no covariance and is not admissible for noisy mobile estimates
without a separate uncertainty/model-discrepancy treatment.
The correlated component companion requires a complete principal
covariance block of body net impulses for each isolated component. The
variance of its impulse sum includes all cross-body terms, so treating
body estimates as independent would be unjustified. Unknown within-
component covariance yields `INSUFFICIENT_COVARIANCE`; unknown covariance
between separately reported components does not block their local checks
but forbids a joint statistic. Positive variance gives a conditional
Gaussian standardized residual, not a probability of contact or model
truth. Exactly zero closure variance is an exact supplied subspace;
nonzero mean residual then signals conflict without adding jitter.
Occluded or otherwise unobserved bodies remove equations from the
simultaneous-contact incidence matrix. The partial-body rank query
projects each contact coordinate against null directions of this
observed-row matrix, never against the complete graph's equations.
An unobserved body change is not zero, and a full-graph isolated-sum
constraint cannot be asserted from a partial measurement set. Contact
identifiability can depend on which bodies are observed, not merely on
their count. The result is structural and conditional on participant,
contact, and axis hypotheses; no covariance or identity uncertainty is
compressed into its nullspace.
The transpose nullspace of the observed-body incidence gives the exact
number and basis of necessary observed net-impulse constraints. Its
dimension is `observed_body_count - rank(B_observed)`. These constraints
are derived only from present observation rows, so an unobserved body
cannot contribute to a conservation equation. A support/environment
edge can remove a component sum constraint. The basis is structural;
testing it with noisy estimated momentum changes would require a joint
covariance and explicit model-discrepancy analysis.
The correlated partial-body reference supplies that narrow conditional
linear check only when central net impulses and a complete covariance
principal block are declared for each observed-body constraint support.
Its variance is `w^T C w`, retaining cross-body terms. Unknown covariance
outside a constraint's support is irrelevant to that local marginal;
unknown cross terms inside the support refuse a numerical statistic.
Zero variance is audited as an exact supplied subspace without jitter.
Multiple constraint diagnostics remain separate because their dependence
and model alternatives are not resolved by multiplying tail areas.

For audiovisual timing, microphone arrival is a sum of physical contact
time, shared clock offset, and event-specific propagation delay. Exact
structural null directions show that repeated arrivals do not resolve
clock offset when every event has its own unknown travel delay. Visual
contact timing fixes an event time only within its exposure/readout and
camera-clock model; propagation calibration fixes a delay only within its
geometry/sound-speed/path model. The reference treats those calibration
rows as independent declarations for a rank audit, not as admitted
measurements, and reports no timing covariance or contact-time value.

The affine-clock extension treats visual times as exact supplied row
coefficients only for structural rank. One known propagation delay fixes
`a*t_i+b`, but admits a rate/offset null direction. Two independently
known delays at distinct visual times remove that direction. This does
not quantify uncertainty in visual time, audio onset, path, or clock
drift. An arbitrarily short separation is structurally distinct but can
be weakly identifiable once measurement uncertainty is admitted; a
numeric clock claim needs a separate conditioning and covariance audit.

The conditional affine-clock GLS reference supplies that local numerical
audit only when effective audio-minus-propagation arrivals have a full
positive-definite joint covariance, including cross-event and
audio/path cross terms. The returned rate/reference-clock covariance is
conditional on exact visual times, fixed associations, fixed calibrated
paths, an affine clock, and the supplied covariance. Its rate variance
grows as calibrated times approach one another even though exact rank
remains two. Singular covariance, visual timing uncertainty, and model
alternatives are outside this reference; neither a small residual nor a
narrow conditional covariance establishes physical validation.

An additive handoff derives effective-arrival covariance from an ordered
joint audio/path covariance instead of assuming independent timing
errors. Its exact linear transform retains `-Cov(audio,path)` and its
transpose and all cross-event terms. A singular joint covariance is
admissible if its audio-minus-path projection supports a positive-
definite fit. An impossible cross term on an exact zero-variance row or
a non-PSD joint covariance is refused. The supplied covariance still
requires external calibration and correct event/path dependencies.

Visual-time uncertainty changes the affine residual covariance to
`Σ_yy + a²Σ_tt - a(Σ_ty+Σ_yt)` at a declared rate. The additive exact
linear transform retains cross-event terms and admits semidefinite
joint covariance, including perfectly shared errors that cancel in a
residual. It reports no rate estimate or parameter covariance. Treating
this local covariance as if it fixed errors-in-variables bias or model
ambiguity would be invalid.

For a pair of events with jointly Gaussian gap estimates and known
covariance, test inversion gives a clock-rate confidence set rather than
the conditional exact-visual-time GLS covariance. Its quadratic can be
unbounded when the visual denominator is weak, or empty if an exact
zero visual gap conflicts with the audio gap. Correlation enters the
cross term. The returned set is over all real rates for algebraic
transparency; physical clock-rate positivity and model/association
alternatives need a later audit. This follows the ratio-interval
principle of [Fieller (1954)](https://academic.oup.com/jrsssb/article/16/2/175/7026708),
specialized here to known rather than estimated covariance.
The exact quadratic discriminant governs set topology. If distinct
mathematical endpoints collapse to the same floating-point value during
serialization, the reference refuses numerical endpoints rather than
mislabeling a bounded interval as an exact point.
The four-time handoff uses the full covariance of two visual and two
effective audio event-time estimates. Its gap transform keeps cross-
event and cross-modal correlation, including exact common-mode
cancellation. A singular joint matrix is acceptable if it is positive
semidefinite; no independence is inferred from separate event records.
