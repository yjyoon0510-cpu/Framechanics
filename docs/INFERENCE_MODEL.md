# Inference model

## Purpose

### Gates 5 and 7 concrete boundaries

Gate 5 version 1 accepts only explicitly metric/time-resolved state changes and reports net impulse-per-mass or, under the isolated two-body model, a mass ratio. Its lineage result version 3 reconstructs the ratio transform and analytic Jacobian from the exact admitted pre/post velocities, carries their full admitted covariance and dependency scope, audits local linearity under an explicit requirement, and binds the common absolute-mass gauge/ratio target analysis into the same result node. Shared component systematics without joint covariance withhold quantitative ratio uncertainty. Its vector extension reports three-dimensional linear impulse-per-mass and, when angular velocity is directly observed, angular impulse-per-inertia; it does not infer a torque, inertia, contact point, or rotation that was not observed. Normal restitution is only `MODEL_DEPENDENT` after an explicit unit normal, resolved candidate contact, resolved contact/rotation regime, and nonzero normal approach/separation evidence; otherwise it remains `NOT_IDENTIFIABLE`. It carries external/joint alternatives and leaves absolute mass and unobserved rotation non-identifiable. Gate 7 version 1 pools repeated ratio observations only under one explicit shared identity topology; topology alternatives refuse pooling and incompatible repeats become model discrepancy. These are software-level constrained estimators, not calibrated posterior claims.

The additive generalized Gate 5 path defines the forward relation before inversion: uncertain pre-state plus conditional mass/inertia, contact geometry/regime, internal impulses, and external/support effects predicts uncertain post-state. It constructs its numerical sensitivity internally from the admitted forward model; callers cannot supply an accepted Jacobian. Pair balance is used only within the isolated, complete, brief, nondeforming branch. Restitution uses relative contact-point normal velocity. Sliding yields an effective tangential/normal impulse ratio; sticking yields only a lower bound. Residual mismatch produces structured model-inadequacy diagnostics. Discrete models remain a relative-score mixture and never update Gate 4 weights.

This document connects observations, latent world state, hypotheses, and results without selecting production algorithms. It complements [WORLD_MODEL.md](WORLD_MODEL.md), [EVENT_CONTACT_MODEL.md](EVENT_CONTACT_MODEL.md), and [UNCERTAINTY_IDENTIFIABILITY.md](UNCERTAINTY_IDENTIFIABILITY.md).

## Generative formulation

For raw/derived observations `Y`, latent continuous state `X`, association/contact/event graph `G`, candidate physical/observation model `M`, calibration `C`, nuisance state `N`, and prior information `P`, the conceptual target is

```text
p(X, G, M, C, N | Y, P)
  proportional to
p(Y | X, G, M, C, N) p(X, G, M, C, N | P).
```

This notation is not a promise that all inference is Bayesian or monolithic. It records dependencies that an approximation must preserve or explicitly sever. Likelihood factors may include image formation, visibility/features, audio mixtures, sensor sampling, clock mappings, body dynamics, contacts, geometry, and calibration observations. Model discrepancy is explicit where ideal physics is inadequate.

Raw data are never modified to improve model fit. Robust likelihoods/outlier variables may discount incompatible observations, but which evidence was downweighted and why remains in diagnostics.

## Hypothesis families

At minimum the working candidate set can contain:

- alternate camera/scene/scale/planarity explanations;
- alternate body count, identity, visibility, and tracklet reconnections;
- no-event, contact, body-environment, external impulse, tracking artifact, and audio false-positive explanations;
- isolated, frictional, rotational, deformable/discrepant, sequential, and simultaneous multi-contact models;
- alternate acoustic source/body/support/room associations;
- alternate persistent-parameter sharing structures across repeated events.

Candidate generation can be computationally bounded. The bound, pruning rule, rejected score mass or surrogate diagnostic, and failure to explore a known alternative are provenance. The easiest solvable model is not automatically the preferred explanation.

## Dependency-preserving staged workflow

1. **Ingest and integrity:** verify artifacts, retain native clocks/units, and enumerate absent/corrupt evidence.
2. **Observation extraction:** create tracklets, flow, geometry, audio components, and sensor observations with calibrated or explicitly provisional uncertainty.
3. **Camera/scene/nuisance hypotheses:** infer background/camera motion, calibration, timing, and geometry alternatives jointly enough to avoid treating pixels as world motion.

The current camera inverse instantiates this stage only over a declared local differential interval. It builds zero-motion, pure-rotation, inverse-depth translation, local 6-DoF twist, and planar-projective residual models from calibrated rays and actual PTS/row timing. Full admitted covariance is whitened; deterministic Huber IRLS supplies robust conditional fits; covariance-aware null-space analysis decides reportable combinations; a small-sample complexity penalty provides relative model evidence. The discrete coordinator retains every admissible model plus stabilization, multiple-layer, and inadequacy alternatives. Robust residuals are observations of mismatch, not automatic bodies. Global trajectory, acceleration, changing focal/distortion, freely estimated readout, and nonlinear scene reconstruction remain withheld outside this local model.
4. **Anonymous body hypotheses:** maintain open-count identities, occlusions, and nuisance assignments.
5. **Event/contact proposals:** fuse temporal/geometry/audio evidence into interval and participant hypotheses without declaring an event from one peak.
6. **Physics hypotheses:** instantiate general contact/dynamic/acoustic models, including external/discrepancy alternatives.
7. **Joint refinement:** optimize/sample/materially couple camera, trajectory, identity, events, physical parameters, acoustics, and calibration where dependencies affect claims.
8. **Identifiability/model audit:** test symmetries, ranks/profiles/sensitivity, practical information, alternatives, numerical validity, and prior dominance.
9. **Analysis by synthesis:** predict withheld frames/features, post-contact trajectories, audio ringdowns, background motion, or sensor observations.
10. **Report or refuse:** emit mixtures/conditional results/identifiable combinations, with uncertainty, validation, provenance, fallbacks, and failure reasons.

Intermediate point summaries cannot be treated as exact inputs downstream. If only a point approximation is computationally possible, the missing propagated dependency is named as a limitation and can force `AUXILIARY_INFERENCE` or `MODEL_DEPENDENT` status.

## Calibration and priors

Calibration variables can be fixed only when uncertainty is negligible for the target claim; otherwise they are propagated or profiled. A value from device metadata may be an observation, not a calibration truth. User/external information is typed and cannot enter both likelihood and validation ground truth.

Priors may regularize ill-conditioned problems but do not remove structural non-identifiability in the data. Diagnostics compare posterior to prior, repeat inference across defensible priors, and disclose when a result is prior-dominated. Semantic object/material predictions, if ever used, are weak auxiliary priors and never mandatory.

## Numerical validity gate

Before scientific reporting, inference records:

- solver/sampler status and stopping diagnostics;
- constraint violations and physically invalid regions;
- conditioning, rank/gauge analysis, and near-zero denominators;
- dependence on initialization, parameterization, bounds, and regularization;
- residual structure and observation groups downweighted;
- profile/sensitivity or posterior multimodality where relevant;
- candidate-model comparison and predictive performance;
- approximation/pruning diagnostics.

Solver convergence is necessary for interpreting a numerical solution but is not evidence of truth, identifiability, calibrated uncertainty, or implementation validation.

## Predictive validation

Fit and prediction use distinct evidence where practical. Examples include holding out frames/tracklets, predicting post-event motion from pre-event/contact estimates, predicting later repeated acoustic ringdowns, and testing whether inferred camera motion explains held-out background observations. Data split rules must respect temporal correlation and repeated observations of the same body; random individual pixels/samples are not necessarily independent holdouts.

Predictive failure lowers confidence, expands the model set, or triggers refusal. Predictive success is supporting evidence but cannot distinguish observationally equivalent models by itself.

## Fusion policy

Independent evidence channels remain separately addressable before fusion. Conditional dependencies—shared geometry, event time, calibration, identity, microphone/camera clock, or training data—are modeled or declared. Compatibility checks precede a joint posterior. When channels disagree beyond their calibrated uncertainty:

1. check data integrity and coordinate/clock/unit transforms;
2. run leave-one-channel-out and posterior predictive diagnostics;
3. introduce plausible systematic/model-discrepancy alternatives;
4. keep channel-specific results separate if no defensible common model exists;
5. never average merely to reduce variance.

Detailed mass fusion is in [MASS_INFERENCE.md](MASS_INFERENCE.md).

## Gate 3 staged visual inference

Gate 3 uses the reversible staged approximation selected in ADR-G3-001: feature observations become tracklets; robust dominant translation produces residual motion evidence; spatial/motion-coherent groups become anonymous-body support segments; and a bounded delayed identity graph represents occlusion reconnections. A segment needs at least three supporting tracklets across at least three observations. This suppresses transient fragmentation but does not prove physical-body existence.

Gate 3's finite `body_count_minimum`/`maximum` values are explicitly scoped to **admitted visual candidate hypotheses**. The lower value is zero because uncalibrated body/nuisance scores cannot prove any candidate is a physical body; the upper value is the maximum concurrent admitted candidate count plus an explicit identity-ambiguity allowance. It is not an upper bound on all scene bodies: stationary, untextured, hidden, merged, outside-frame, or otherwise missed bodies may exist. With no admitted candidate, physical scene count is `INSUFFICIENT_DATA`, never an identified zero. With candidates, physical scene count is `NOT_IDENTIFIABLE`. Version 1.1 Gate 3 products serialize `ADMITTED_VISUAL_HYPOTHESES_ONLY`; legacy products without this scope deserialize as `LEGACY_UNSCOPED` and must not acquire the newer semantics by default.

When dominant translation fails its quality gate, Gate 3 retains one complete aggregate of the accepted links and may also retain spatially and displacement-coherent local subsets. The subsets use raw image displacement because no global translation was admitted for subtraction. They are overlapping derived views of the same links, not independent evidence; the aggregate and subsets must not be multiplied as separate likelihoods. Every such subset remains a nuisance/unresolved image-motion observation and has no anonymous-body role. The existing three-link, 32-analysis-pixel spatial, 2.5-analysis-pixel displacement, and 1.25-analysis-pixel minimum-motion gates bound this representation, but do not calibrate motion-source probabilities. This preserves competing flow-layer evidence without inferring a camera pose, depth, rigid body, or world motion. It does not recover regions whose features were never tracked.

Identity-link scoring combines constant image-velocity position residual, velocity continuity, temporal gap, and scale consistency. Patch appearance/orientation evidence is retained upstream but is not yet used authoritatively. Scores rank alternatives only. One predecessor/successor branching forces `NOT_IDENTIFIABLE`; no later physical parameters are consulted. Global matching enforces at most one predecessor and successor, ranks full-cardinality explanations before score, retains top-K (minimum two), and emits deterministic pruning diagnostics.

The current `appearanceEvidenceHash` is a 64-bit exact fingerprint of a small
luma patch. It supports provenance and equality checks, but its numerical or
Hamming difference is **not** an appearance likelihood: a one-code exposure
change can alter the hash arbitrarily. The current identity link therefore
correctly leaves `appearanceDissimilarityScore` absent. A separate local
binary-comparison reference demonstrates limited synthetic tolerance to a
uniform exposure offset, blur, and JPEG compression, while a 90-degree
rotation makes the same patch as dissimilar as unrelated texture. It is
uncalibrated and is not an Android identity score. Future appearance evidence
must retain patch source/provenance, rotation and scale alternatives, shared
valid comparison count, repeated-region support, contamination, and a
validation status; it cannot replace boundary/occlusion evidence or turn a
region into a physical body. Reference:
`validation/real_object_discovery/appearance_descriptor_reference.py`.
The reference can enumerate four right-angle orientation comparisons and
retains all scores plus a multiple-comparison warning; selecting the smallest
distance without accounting for that search would increase accidental
matches. Continuous rotation, scale, and full region-level calibration remain
unimplemented.

The bounded product fallback applies the same epistemic rule at its smaller residual-region scale: it predicts the next image-region center from the last two exact decoder-PTS observations, makes only deterministic one-to-one assignments within a declared local gate, and labels close track-to-region or region-to-track alternatives rather than arbitrarily resolving them. This prevents a nearest-last-position heuristic from fragmenting fast image motion, but it neither calibrates association probability nor supplies object appearance, depth, rigidity, camera pose, or event evidence. Any track surviving that fallback remains `WEAKLY_IDENTIFIABLE` image-region motion until the broader body/identity evidence makes a stronger claim admissible.

This is not a joint physical posterior. The dominant translation can fail, group roles are uncalibrated, the constant-velocity hidden-state model is provisional, and body membership may fragment. These limitations propagate as model quality, intervals, alternatives, warnings, and identifiability rather than being hidden by a best assignment.

## Enforced staged-lineage boundary

Staged Gate 3–8 production inference now has an integrity-checked derivation DAG. A stage cannot convert a caller declaration such as “metric,” “isolated,” “calibrated,” “associated,” or “independent” into eligibility. It resolves exact typed evidence nodes and their session/body/event/topology/unit/frame/clock/dependency scope, runs the narrow registered computation, and creates the result node in the same operation. Incomplete or inconsistent lineage produces a refusal. This enforcement does not make the staged approximation statistically joint and does not eliminate the need to retain mixtures or shared covariance.

The first uncertainty-enabled execution is the isolated-pair Gate 5 ratio. Continuous covariance is conditional on one admitted topology/event/contact model. Alternative identity/contact models remain separate; their relative scores are not probabilities and are never absorbed into the within-model covariance. Local linearization is authorized only by an explicit remainder/asymmetry requirement, and domain/regime crossing routes to refusal/profile analysis rather than sample deletion.

The initial camera workstream follows the same rule. Continuous camera parameters and uncertainty are conditional on one camera/depth/stabilization/background hypothesis. Relative-score or unweighted camera alternatives remain a set and produce `NOT_IDENTIFIABLE` where they cannot be resolved. The forward model evaluates pose at row/exposure time, not nominal frame time. Pure rotation, planar projection, translation with relative-depth parallax, multiple layers, and unknown digital stabilization compete; residual failure produces `MODEL_INADEQUATE`, not automatic foreground/body motion. The first lineage product intentionally withholds a numerical trajectory when its admitted motion-field diagnostic identifies only model families.

## Generalized event inverse profile

The Gate 4 forward concept is pre-event world state plus latent physical/nuisance process plus camera/visibility process producing post-event world evolution and uncertain observations. The implemented inverse profile does not classify those observations directly as contacts. It derives covariance-normalized conditional image-velocity changes, visibility/merge/split transitions, and upstream model-inadequacy evidence separately for every admitted world/camera/topology/count alternative.

Candidate evidence is grouped only when its PTS/exposure/readout intervals overlap within the configured resolution. The result permits zero, one, multiple, overlapping, unresolved-order, and prolonged candidate intervals. Each interval retains `NO_EVENT`, artifact/camera/depth, physical-cause, hidden/environment participant, and cause-not-identifiable alternatives as supported. Relative evidence coordinates hypotheses but never promotes top-1 to truth. Complexity is controlled by deterministic per-world and global limits with explicit pruning records; every world mixture remains present even if all its event branches are pruned.

This is a bounded local change-point foundation. It does not fit force, impulse, contact geometry, conservation, restitution, mass, material, or acoustic event identity. Gate 5 begins only with exact admission and an admissibility audit conditional on the complete Gate 4 mixture.

## Research required before implementation

## Global shared-latent/factor-hypothesis profile

Gate 7 indexes continuous physical quantities by quantity kind, anonymous owner, and admitted identity topology. Two upstream constraints on `mass(body_A)` therefore share one latent within a topology; unresolved identity alternatives receive different latent registries and remain separate global hypotheses. Event, mechanics, audiovisual, modal owner/family/index, geometry, and boundary selections are compatibility variables, not target-dependent choices. Downstream targets cannot send a preferred answer backward to select them.

Verified adapters translate exact mechanics ratios and structural combinations into positive log-coordinate factors. Each factor retains the nonlinear physical interpretation, source nodes, complete dependency groups, covariance/exact status, units, assumptions, and discrete scope. A generalized modal inertia remains distinct from inertial body mass unless the chosen generative model explicitly identifies them. Prior, bound, and regularization roles are excluded from measurement rank.

For each compatible branch, the small-system engine constructs the complete sensitivity/covariance block, retains singular exact subspaces without jitter, and derives rank, nullity, null directions, condition, connected components, and identifiable combinations. Unknown cross-covariance on overlapping raw evidence blocks continuous fusion rather than creating independence. Exact augmented-rank inconsistency becomes `FACTOR_CONFLICT`; inadequate upstream/global families remain `MODEL_INADEQUATE`. Conditional continuous results never absorb between-hypothesis uncertainty.

The Gate 7 output is a factor-hypothesis scientific product, not a mass/material report. Only its exact frozen handoff may enter Gate 8, whose first target audit is absolute versus relative mass identifiability.

## Gate 8 target transformations

For a Gate 7 log-coordinate hypothesis with factor system `A x = y` and frozen null directions `N`, Gate 8 tests a requested scalar direction `t` using `t^T n = 0` for every `n` in `N`. It reports an absolute coordinate only when that test passes and the same connected component contains legitimate gauge-breaking evidence. For relative mass, `t` is a log-mass difference; an arbitrary numerical constraint on `N` may be used to evaluate the invariant difference, but the constraint is explicitly excluded from physical provenance. A target that still projects on `N` is not made identifiable by normalization, positivity, a bound, a prior, or regularization.

The numerical transform jointly whitens the admitted factor covariance, retains zero-variance modes as exact constraints without jitter, and uses the frozen null basis only for invariant-coordinate calculation. If Gate 7 recorded missing cross-covariance, structural target status may remain available but continuous standard deviation is withheld. The physical transform `m = exp(x_m)`, ratios `exp(x_i-x_j)`, density relations, and represented property relations carry physical-coordinate intervals rather than optimizer precision.

The additive exact synthetic mass-network reference `simulation/mass_ratio_graph_reference_v2.py`
checks the special case of positive ratio edges and calibrated mass anchors on
one fixed topology. It derives one common log-mass gauge per unanchored
connected component, including an isolated body with no ratio target. Two
anchors in one component do not calibrate another component. Incompatible
ratio cycles or anchors yield `FACTOR_CONFLICT` without averaging them. It
retains finite log-mass solutions when exponentiation exceeds floating-point
range. These are analytic software checks on ideal exact factors; uncertain,
correlated mobile measurements still require the Gate 7/8 covariance,
dependency, model-discrepancy, and discrete-alternative machinery above.
The companion target query reports an ordered mass ratio inside an unanchored
component because its shared scale cancels. A ratio across two components
requires independent anchors in both; one anchored component is insufficient.
Any conflict in a participating component refuses the target. If the log
ratio is finite but exponentiation exceeds floating-point range, the log
target remains reported while the ordinary ratio is withheld. The query
requires distinct bodies and never treats a trivial `m_i/m_i` identity as a
measured ratio.
Exact-factor consistency uses a roundoff allowance scaled to the magnitudes
of log terms accumulated along each path, rather than a fixed one-log-unit
floor. This preserves ordinary floating evaluation tolerance for long
order-one paths while exposing distinguishable near-unity contradictions
when the path itself contains only near-zero log factors. The exact model
does not convert that arithmetic rule into a physical measurement-error
model; measured factors need declared uncertainty.

The separate anchored-tree Python reference accepts one calibrated mass and
one ratio per tree edge, all in a fixed body/identity branch. It treats log
anchor mass and log ratios as a jointly Gaussian factor vector only when a
complete ordered covariance is supplied. The unique tree paths give an exact
linear factor-to-log-mass map `T`; conditional log-mass covariance is
`T C T^T`. Exponentiating the Gaussian marginal yields a median and
equal-tailed 95% interval for each body, subject to numeric representability.
An absent cross-factor covariance withholds every interval rather than
declaring independence. This reference does not resolve conflicting loops,
multiple anchors, uncertain topology, or non-Gaussian observation errors;
its intervals are analytic conditional results, not mobile-data coverage
claims or production Gate 8 outputs.
The unanchored companion query uses only ratio edges on a connected tree.
It computes the signed path from denominator to numerator, so the common
absolute-mass scale cancels exactly; a calibrated anchor is unnecessary for
the ratio and absolute masses remain `NOT_IDENTIFIABLE`. Its log-ratio
variance is the path sensitivity `s C s^T` with the full declared edge
covariance, including cross-edge correlations. Missing covariance preserves
the central ratio but withholds a numerical interval. It neither chooses a
body topology nor resolves conflicting redundant loops.
For a query restricted to one target path, only the complete principal
covariance block of factors with nonzero path sensitivity is required.
Off-path factors do not enter that target's estimator, so their unknown
covariance does not block this conditional marginal interval. The result
names its support factors and makes no joint-network or off-path
uncertainty claim. Any missing on-path cross term still withholds the
interval; a malformed or non-PSD on-path block is refused.
A separate one-cycle reference treats an additional ratio edge as a
redundancy check. It forms a deterministic spanning tree, compares the
chord's log ratio with the tree-predicted log ratio, and retains the signed
cycle-closure residual. The residual is never absorbed into fitted masses.
With complete covariance on its factor support, its sensitivity propagates
to closure variance. Positive variance yields only a conditional Gaussian
standardized residual and two-sided tail diagnostic; no automatic
consistency threshold or model probability follows. Zero variance turns
the closure into an exact constraint and a nonzero residual into a factor
conflict, allowing only floating-point roundoff. Missing covariance
withholds statistical judgment. This narrow reference refuses larger
cycle spaces and uncertain topology.
For a connected network with several redundant edges, a separate reference
constructs one fundamental closure row per chord. It preserves the vector
of log-closure residuals and its full covariance `R C R^T`; different
cycles can share tree edges and are therefore correlated even when original
factor errors are independent. A stable positive-definite closure
covariance permits a conditional Gaussian quadratic discrepancy using a
Cholesky solve. Singular or poorly conditioned closure covariance withholds
that joint scalar. For an exactly singular covariance of the admitted binary
float factors, a rational nullspace audit tests zero-variance cycle
combinations without relying on a rounded `R C R^T` rank. A violated exact
combination is reported as a factor conflict; an ill-conditioned but
full-rank block is not called exact. Residuals and covariance remain
available in either case. No p-value, threshold, posterior model weight,
or fitted absolute mass is emitted.
Two calibrated masses on a connected ratio tree provide a separate
compatibility question before mass fusion. The reference expresses each
anchor as a dimensionless ratio to an algebraic 1 kg unit node, which
closes one cycle with the body ratio path. The same support-covariance closure
diagnostic then tests whether the anchors and ratios agree conditionally.
An exact zero-variance contradiction becomes a factor conflict; uncertain
disagreement remains a standardized diagnostic without an acceptance
threshold. No fused body masses or posterior model probabilities are
reported by this compatibility audit.
The cycle variance uses only factors with nonzero cycle sensitivity. A
bridge edge outside the cycle may have unknown covariance without blocking
that local diagnostic. Reported support IDs and rank refer to this
principal covariance block. In a multi-cycle network, the required support
is the union of all cycle rows; bridge factors remain outside the joint
closure block. Two-anchor compatibility inherits the same rule, so
branches outside the anchor-to-anchor path do not enter its variance.
Across two disconnected ratio-tree components, the common scale of each
component is independent until separately calibrated. The cross-component
query therefore requires exactly one anchor in each participating
component; an unanchored side withholds even the central ratio, and
multiple anchors require a compatibility audit before selection. With two
valid anchors, it constructs the signed log-ratio sensitivity over both
anchor-to-target paths. Opposite anchor coefficients preserve cross-anchor
correlation in the conditional variance. Only the target support
covariance is required, so other components remain outside the result.
No absolute masses, redundant-cycle fit, or model probability follows.

Material targets follow the exact selected forward-model coordinates. `log(E)-log(rho)=log(q)` is emitted as a manifold while its common direction is unresolved; independent density or stiffness evidence in the same component can identify the complementary coordinate. Metric volume is typed separately from relative length/shape. Boundary, mode/index, geometry, owner, and family alternatives are never selected using familiar material values and are never averaged across global hypotheses.

The modal body-mass gauge reference uses one declared family
`omega_i^2=k_i/(alpha_i m_body)` with fixed modal coordinate normalization.
It places one row per frequency and adds stiffness or participation rows
only when independently calibrated. Exact rational nullspace projection
decides whether the log-body-mass target is invariant under all remaining
gauges. Frequencies alone, or stiffness and participation calibrations on
different modes, do not identify body mass. A same-mode pair can identify
the target while nuisance gauges in other modes remain. This structural
result does not estimate a mass value or admit an acoustic association.
The shared-stiffness variant replaces separate `k_i` with known modal
coefficients times one latent `k0`. Exact rows still contain the common
`log k0-log m_body` gauge even with several frequencies and all mode
participations known. One independent `k0` calibration plus one
independent participation calibration removes the mass target gauge;
under this selected fully observed family it also resolves the remaining
participations structurally. No quantitative mass follows without values,
uncertainty, and physical validation of those factors and the family.

For one fixed simultaneous 1D contact hypothesis, the additive contact
reference constructs a signed body-by-contact incidence matrix `B` for
`B J = delta_p`. Body-body edges contribute opposite signs; an explicit
body-environment edge contributes one external impulse channel. Exact
rational nullspace projection checks whether each contact impulse would be
unique *if* exact body net impulses were later admitted. A contact cycle
or parallel edges may leave individual impulses free while body net
impulses remain constrained. Isolated connected components retain their
own net-impulse-sum constraints; an explicit environment contact removes
that component's isolation constraint. The reference neither observes
`delta_p` nor chooses an event order, contact normal, or contact model.
The optional exact-input companion checks the left-null constraints of
that same incidence graph when one signed net impulse in N s is explicitly
supplied for every body. Each connected body-only component must sum to
zero; an explicit environment-contact component has no isolated-sum
constraint. A nonzero constrained sum is reported as signed unexplained
component impulse with external/hidden effect or model failure unresolved.
The reference never adjusts masses or contact impulses to force closure
and never turns the environment alternative into a selected contact.
The additive shared-mass/contact reference couples several such fixed
one-axis events with one mass per anonymous body and separate contact
impulses per event. Its exact declared equations are
`delta_v_event,body * m_body - (B_event J_event)_body = F_event,body`,
where every `F` is an explicitly calibrated external impulse, including
declared zeros. Exact augmented rank checks compatibility and projects
mass coordinates through every null direction. One forced pair event
can constrain only a combination of masses and leave both absolute
masses free; complementary events may remove that gauge. Unique
nonpositive mass solutions are model conflicts. No mass value, contact
impulse, uncertainty posterior, or physical participant claim is emitted.
An unknown body-environment reaction can absorb a calibrated external
impulse and leave mass free. Conversely, parallel contact impulses may
remain individually unidentifiable while shared masses are fixed by
complementary events. Mass and contact-impulse targets are therefore
audited separately.
Optional independently measured mass anchors add exact positive
`m_body = anchor_kg` rows to this same event system. They can resolve
an isolated pair's shared scale without resolving a parallel-contact
impulse split. An anchor in one disconnected component does not anchor
another; an incompatible anchor makes the joint exact model conflict.
The reference withholds all numeric mass values despite these algebraic
identifiability statuses.
For an underdetermined exact system, a separate rational Fourier-Motzkin
audit tests whether any solution has every mass strictly positive. A
linear solution family may exist while no physical positive-mass vector
does; in that case individual mass claims are suppressed, including
coordinates that were uniquely positive in the unconstrained equations.
This check does not impose contact impulse sign or friction conditions.
An optional declared unilateral subset adds nonnegative impulse
inequalities to the same exact affine solution family. The edge
orientation must already agree with the resolved normal/signed axis;
unlisted contacts keep their unrestricted impulse variables. The
reference preserves mass-only feasibility separately, then tests joint
strict-positive mass and nonnegative declared-impulse feasibility.
Infeasible or resource-limited sign branches suppress mass claims, but
an unconstrained contact-cycle split need not prevent mass
identifiability.
The feasible affine family can also be projected onto each mass
coordinate without choosing free impulse variables. Exact rational
Fourier-Motzkin elimination reports lower/upper kg bounds and whether
each endpoint is open. A unilateral sign may create a closed lower
bound, while strict positive masses create open zero bounds. Opposing
sign constraints can make a mass a conditional singleton even when the
unconstrained linear rank retains a gauge; these are separate statuses.
Bounds are withheld when the selected branch is infeasible or the
declared projection work cap is reached. They are algebraic feasible-
set bounds, not confidence intervals or measured mass values.
The same exact projector now retains each event-specific contact
impulse coordinate. It reports conditional N s lower/upper bounds and
open/closed endpoints without selecting a cycle split. Declared
unilateral edges can have closed zero lower bounds; undeclared contacts
may retain signed impulse ranges. A unique zero reaction is still only
an algebraic result of one fixed event/sign branch, not evidence that
the physical contact occurred or that the normal was correctly chosen.
An additive interval set-membership reference replaces each exact
body/event velocity change and calibrated external impulse by finite
ordered support intervals. For positive mass, a possible overlap of
`[v_lo*m-BJ,v_hi*m-BJ]` and `[F_lo,F_hi]` is equivalent to two weak
linear inequalities. Shared masses, event-specific contacts, strict
positive masses, and only declared unilateral signs are projected with
exact rational Fourier-Motzkin elimination. The resulting mass range
contains all values compatible with the declared rectangular support;
it is not a posterior or confidence interval. Without an independently
justified joint rectangle, the output is only a marginal-interval outer
envelope and a feasible rectangle does not establish physical
compatibility. Infeasibility of the outer envelope is stronger: no
subset of that envelope can satisfy the selected linear model.
An optional named additive force-bias variable can be shared by
explicitly assigned body/event force observations. Its finite N s
interval is one joint latent support, and each assigned base force
interval receives the same `+b_group`. The resulting overlap
inequalities remain linear; repeated events cannot each choose an
independent calibration bias. Unassigned event forces retain their
separate base intervals. Only the stated additive bias dependency is
represented; undeclared residual/velocity correlations still make the
result an outer set.
Independent positive mass-anchor intervals can enter the interval
set-membership system as weak lower and upper kg inequalities on a
named anonymous body. They propagate through contact equations and
intersect event-derived feasible mass ranges; an incompatible interval
falsifies the selected joint branch. An anchor in one disconnected
component does not fix the scale of another. No interval midpoint is
substituted for a measurement.
The interval reference now exposes every pre-deduplication constraint
row with its source ID, exact rational coefficients, expression unit,
and strict/weak comparison. It also retains the declared velocity,
force, shared-bias, and anchor support intervals in canonical order.
Algebraically duplicate rows from separate events keep both source
records even though the solver may deduplicate them. This allows a
bound to be audited against the actual declared evidence and priors.
Image-space velocity cannot enter these kg mass equations as if it
were metric m/s. With one unknown positive image-to-world scale `s`
in m/pixel and image velocity change `u`, the impulse equations depend
on `q_i=s*m_i` through `u_i*q_i-BJ=F`. The transformation
`s -> lambda*s`, `m_i -> m_i/lambda` leaves every observation and
calibrated external impulse unchanged. An additive structural reference
can therefore audit conditional effective-inertia `q` and mass-ratio
statuses under a declared common-scale planar branch, while every
absolute kg mass remains non-identifiable. If perspective/depth makes
the common scale unsupported, even the `q` audit is withheld.
An independently supplied positive m/pixel scale interval can break the
free-scale gauge conditionally. For effective inertia bounds `q` and
scale range `[s_lo,s_hi]`, the positive mass outer bounds are
`[q_lo/s_hi,q_hi/s_lo]`, retaining open endpoints and infinity. A
singleton requires both the effective-inertia and scale intervals to
collapse under the selected exact branch. Unknown q bounds or a
nonuniform image scale still withhold kg mass. The reference keeps a
separate dependency flag because shared calibration between q and s
would make the interval division an outer envelope.
The interval image-motion handoff carries px/s velocity-change support
and N s force support through the interval contact inequalities as
effective inertia `q=s*m` in kg m/pixel. Only after q is projected does
a positive metric scale interval yield a necessary kg mass bound.
Conditional exact support requires independently admitted scale and
complete joint `q,s` support, or an independently admitted point scale
that makes dependence irrelevant. Independently calibrated
nonpoint scale alone retains outer status. The handoff preserves shared force-bias groups and
rectangular-support limitations from the interval model. Missing scale,
nonuniform image geometry, an infeasible contact branch, or a resource
limit withholds kg bounds; no point mass estimate is emitted.
The exact image-velocity and spatiotemporal adapters preserve the
underlying one-axis solver's canonical JSON-array body-pair ratio
records. Unsupported common scale withholds every canonical ratio;
colliding slash-joined legacy keys remain suppressed.
The interval image-motion variant requires complete velocity/force
support and independent scale calibration. For nonpoint scale it also
requires complete joint `q,s` support; point scale removes that
dependence condition. Otherwise its kg projection remains outer.
If image velocity is measured in pixels per *camera-clock* second,
spatial scale alone is insufficient. With spatial conversion `s` in
m/pixel and camera-to-physical time rate `r` in physical seconds per
camera second, dynamics constrain `q=m*s/r`. A separate exact-input
reference withholds kg mass until positive intervals for both `s` and
`r` are supplied; it then projects
`m=q*r/s` with rational open/closed endpoints. Unknown drift or an
unsupported common time-rate model invalidates this selected branch;
P130-P135 timing algebra is not itself device clock calibration.
For nonpoint calibration intervals, independent provenance of `s` and
`r` does not establish complete joint support with `q`. Conditional
mass bounds require independent calibration admission and a complete
joint `q,s,r` support declaration; otherwise endpoint propagation is
outer. Independently admitted point-valued `s` and `r`
make dependence irrelevant under the selected exact-input model.
The calibration admission and joint-support decision is recorded in
[ADR-TF-024](adr/ADR-TF-024-IMAGE-MASS-CALIBRATION-SUPPORT.md).
With estimated body net impulses and an explicitly calibrated joint
covariance, the conditional companion propagates each isolated component's
sum using every within-component cross-body term. A positive variance
supports only a standardized Gaussian discrepancy and two-sided tail
diagnostic, with no acceptance threshold. Zero variance is an exact
subspace and a nonzero declared mean sum becomes a conflict. Unknown
within-component covariance withholds the statistic but retains the sum;
between-component covariance is unnecessary for separate component
diagnostics and no joint cross-component score is computed.
When some bodies have no admissible net impulse observation, the partial
contact rank query removes exactly those rows of `B`. It does not insert
zero momentum change for a hidden body and does not reuse conservation
constraints from the full observation graph. Conditional contact-impulse
identifiability is recomputed from the observed-row nullspace: in a
three-body chain, observing only the middle body leaves both contact
impulses coupled, whereas observing both endpoints can identify both
under the fixed one-axis graph. No numeric impulses or physical contact
selection are produced.
The additive planar contact-rank reference extends this fixed-graph
structural question to a signed 2D impulse vector per contact. For each
body with independently admissible linear net contact impulse, it adds
two translation rows; for each body with independently admissible
angular net contact impulse, it adds a torque row with coefficients from
`r_x J_y - r_y J_x`. Noncontact impulses must be absent or already
subtracted. Exact metric center-of-mass lever arms are declared, not
reconstructed. Distinct lever arms and two angular rows can resolve the
split between parallel contacts that translation alone cannot. Angular
velocity change without independently known inertia supplies no such
row. The reference projects the exact nullspace onto each impulse
component and emits no impulse value, contact point, or uncertainty.
The planar compatibility companion evaluates the exact left-null
relations of those declared rows against separately supplied net
contact linear/angular impulses. A nonzero relation residual rejects
the selected graph and suppresses conditional contact-impulse
identifiability. Missing body components contribute no zero row;
an explicit environment contact can explain nonzero system impulse.
The signed residual identifies a violated model relation, not which
camera, inertia, external-force, contact, or observation assumption
failed. No contact impulse vector is fitted.
The correlated planar companion applies each left-null relation to
declared net contact impulse means and propagates its variance from the
full supported joint covariance. This includes cross-body and
linear/angular terms with coefficient units inherited from the lever
arms. Positive variance produces only a conditional Gaussian
standardized residual and two-sided tail diagnostic. An exact
zero-variance subspace may conflict; missing supported covariance
withholds that relation's statistic. It emits no joint contact-model
score or fitted impulse, and no observed covariance calibration is
claimed.
Finite planar geometry alternatives retain a separate exact rank and
nullspace for every declared metric lever-arm branch under one oriented
contact topology. A contact component is called conditionally unique
across the supplied branches only when every branch has no gauge for
that component. This does not show that its numerical impulse value
would agree between branches. The alternatives carry no probabilities
or exhaustiveness claim; an omitted contact geometry can invalidate
the finite-set conclusion.
With exact declared net contact impulses, a follow-on reference solves
each compatible branch's rational affine contact system and compares
only components fixed within that branch. Different exact values in
otherwise full-rank branches are `MODEL_DEPENDENT`; a gauge in any
compatible branch withholds the cross-branch value. A component is
reported as algebraically invariant only if every compatible declared
branch fixes the same value. Exact inconsistent branches are retained
as conflicts and excluded from that comparison. No averaging, branch
probabilities, or noisy-data branch exclusion is performed.
The additive shared planar mass/inertia reference places one positive
mass and one positive center-of-mass polar inertia latent on each body
across all selected events. Each event adds its own signed 2D contact
impulses; admitted metric translation gives `m Δv`, admitted rotation
gives `I Δω`, and declared calibrated external linear/angular impulses
remain separate right-hand sides. Missing rotation contributes no
angular equation. Exact rational affine solving exposes common scale
and contact gauges, while a joint strict-positive feasibility check
can reject lever-arm/torque branches with no positive mass and inertia
vector. The reference emits statuses and null directions, never
device-measured masses or inertia values.
The same affine solution family is projected onto mass/mass,
inertia/inertia, and same-body inertia/mass ratios. Exact cross-product
tests of the numerator and denominator coefficient vectors identify
ratios that remain fixed along every admissible linear gauge direction.
`I/m` is reported in m²; it is a radius-of-gyration-squared constraint,
not a semantic shape or material label. Ratios are withheld when the
whole selected system is inconsistent, lacks jointly positive mass and
inertia, or exceeds the feasibility resource bound.
Optional exact positive mass and center-of-mass polar-inertia anchors
enter the same rational system as separate calibrated rows. A mass
anchor can resolve an inertia coupled by off-center contact, and an
inertia anchor can resolve mass under the same selected model.
Incompatible anchors reject that branch rather than forcing a latent
contact impulse or changing the anchor. Anchors for a disconnected
body do not fix another component's scale. Right-hand-side provenance
distinguishes event external impulses from anchor equations.
An event can separately declare an oriented unilateral normal for a
named contact. The shared planar solver then requires `n·J ≥ 0`
jointly with every body's strict positive mass and inertia; undeclared
contacts remain signed. For body-body contacts `J` acts on the right
participant, while for an environment contact it acts on the named
body. Normal magnitude is irrelevant to this sign condition, but the
direction must be nonzero and externally justified. Feasible parallel
contacts can still retain impulse-split gauges. No tangential friction
cone, contact regime detection, or real contact normal is inferred.
When exact metric body centers at the event time are supplied, the
planar rank reference checks the necessary body-body geometry equation
`center_left+r_left = center_right+r_right`. A mismatch marks that
selected geometry as a model conflict and suppresses conditional
impulse and shared mass/inertia claims. With no centers, the check is
explicitly unverified; an environment-only contact has no two-body
shared-point test. Equality is only a necessary geometric condition,
not proof that either surface touched there.
A separately declared nonnegative event-specific Coulomb coefficient
adds two planar halfspaces for `|t·J| ≤ μ(n·J)`, where
`t=(-n_y,n_x)`. The normal-only and cone-constrained feasibility
results remain separate. The coefficient and regime are supplied, not
estimated. Because weak unilateral/friction inequalities may collapse
an equality null direction onto a boundary, coordinates and ratios
that vary along an equality null direction receive
an unresolved constrained status until feasible-set projection is
performed; they are not automatically called non-identifiable.
The coordinate projection now eliminates affine free variables from
the exact positive mass/inertia, unilateral and Coulomb halfspaces.
It reports rational open/closed bounds for every global mass, inertia
and event contact impulse component. A singleton can identify a
component even when the equality system has a null direction; a
non-singleton shows constrained ambiguity. Ratios varying along the
equality family are projected separately. For a strictly positive
denominator, a Charnes-Cooper reciprocal transformation converts each
mass/mass, inertia/inertia or inertia/mass query into a rational linear
halfspace projection. The result retains open/closed endpoints and
can identify a ratio on a weak-cone boundary, bound it without
identifying it, or leave it unbounded. Resource exhaustion withholds
the ratio bound.
The complementary whole-group planar closure eliminates internal
point-contact impulses algebraically for a declared complete isolated
participant group. Each event supplies two total linear rows
`sum_i m_i delta_v_i = J_external_net`. If every participant has an
admissible angular change and metric center at the event time, and
external angular impulse about the same origin is calibrated, it adds
`sum_i (I_i delta_omega_i + center_i cross m_i delta_v_i)
= K_external_origin`. This angular row is withheld if any required
input is missing; a missing rotation is never zero. Shared masses and
inertias span events, while no contact point or pairwise order is
chosen. Exact rank, positivity and optional anchors determine only
conditional coordinates and gauge-invariant ratios. A failed closure
does not identify whether isolation, participants, timing, camera,
force calibration or the impulsive approximation failed.
When every admitted external right-hand side is exactly zero, there
are no positive mass/inertia anchors, and the system has a strictly
positive body-latent solution, the exact equations certify a common
absolute-scale gauge. Multiplying every mass, inertia and optional
signed bias by any positive factor preserves all rows and positivity.
The reference names the affected variable scope and refuses every
absolute body coordinate. This is a sufficient one-way structural
certificate; a nonzero right-hand side does not prove scale is fixed.
The whole-group reference also partitions its latent columns by
nonzero co-occurrence in admitted equality rows. Each connected
component with at least one body latent and zero right-hand side in
every touching row has its own positive scale symmetry, provided the
full system admits strictly positive masses and inertias. An anchor or
nonzero external impulse can fix the scale of one component while
another remains freely scalable. Shared bias columns can connect
otherwise separate body groups. Zero-coefficient rows make no link.
This component certificate is sufficient and does not enumerate every
possible null direction or nonlinear model ambiguity.
Under a shift of world origin by `d`, every center in the angular
closure becomes `c-d` and the calibrated external angular impulse
about the new origin becomes `K-d cross J_external`. Both sides of
the angular equation then change by the same combination of the two
linear closure rows, leaving admissible mass/inertia solutions
unchanged. A torque declared about a different origin without this
transformation can make repeated events incompatible.
The whole-group reference also reports the exact left-null relations
among its admitted equations. Each relation names its contributing
event/axis/anchor rows and a signed rational residual. A nonzero
residual certifies incompatibility of that selected exact system but
does not identify which observation, external impulse, participant,
isolation or timing assumption failed. Missing angular rows cannot
appear in a reported relation.
The whole-group closure can optionally assign several events to one
named additive external linear-impulse bias. It adds one signed x/y
latent per group so `sum_i m_i delta_v_i + b_group = J_external_measured`
in those events. An unassigned event still uses its independently
declared calibrated external impulse. Identical repeats with one
shared bias do not spuriously narrow mass scale; complementary motion
and force rows can identify both mass and bias under the exact model.
The bias is not applied to angular impulse about origin, which must
remain separately calibrated. No bias value is reported as a physical
sensor calibration.
An angular closure row can separately join a named shared additive
origin-angular-impulse bias group, with one signed N m s latent per
group. The row becomes `sum_i (I_i delta_omega_i + c_i cross m_i delta_v_i)
+ b_angular_group = K_external_origin_measured`. A group is refused
when rotation, centers or measured origin torque are incomplete.
Identical repeated angular observations retain a common inertia/bias
gauge; complementary angular changes or an unassigned calibrated row
can resolve the selected algebraic model. Linear and angular biases
remain distinct latents with no assumed correlation. If linear
external impulse is biased, origin translation requires the unknown
true external impulse, so the no-bias frame transform cannot be
applied using the measured linear impulse alone.
A finite whole-group bias-topology coordinator runs the exact closure
independently for different named linear/angular bias assignments over
the same declared observations and common anchors. It retains each
branch's rank, positivity, conflict relations and gauges. A body
coordinate fixed in a feasible branch receives its exact rational
conditional value; gauged coordinates receive no value. Mass, inertia
and ratios are called invariant only when every feasible declared
branch fixes the same exact value. If every branch fixes a coordinate
but the values differ, it is explicitly model-dependent with no
consensus number. A resource-limited branch blocks consensus; no
probabilities or exhaustive model claim are supplied. Exact identified
coordinates are algebraic selected-model results, not measured masses.
A separate bounded external-impulse reference consumes the same
whole-group linear/angular coefficient rows but replaces each exact
external right-hand side with an explicitly supplied interval. It
tests whether any jointly positive shared mass/inertia vector lies in
all admitted supports using exact rational halfspaces and a bounded
elimination solver. A feasible intersection is an exact selected-set
claim only when joint rectangular support across components/events is
declared; otherwise it is an outer feasible set with unresolved
dependency. An empty outer set rejects the selected branch even under
unknown dependence. This first stage reports feasibility and
constraint provenance, not mass bounds, fitted values or coverage.
The follow-on exact projection now reports open/closed mass and
inertia support bounds, plus mass/mass and same-body inertia/mass
ratio bounds, from the same positive interval halfspaces. A declared
joint rectangle can yield a conditional exact singleton or interval.
Marginal-only supports produce outer bounds; even an outer singleton
does not receive an identifiability claim. Infeasible, insufficient
and resource-limited branches withhold affected bounds. No point
estimate or posterior is emitted.
Bounded group events may also name shared signed external linear or
angular impulse bias groups. The same latent bias column appears in
every assigned event constraint; positivity applies only to body mass
and inertia, never to a calibration offset. Identical biased repeats
can leave mass or inertia unbounded even when their measured intervals
overlap exactly. Complementary motion or an unassigned calibrated event
can resolve the selected model. A shared bias can also make identical
motion with contradictory interval readings infeasible, while separate
bias groups may admit it. Angular bias is allowed only with a complete
angular closure row.
The bounded reference can additionally impose named linear bounds on
combinations of admitted external impulse components across events.
The joint coefficient row substitutes through the same whole-group
sensitivity matrix, including any shared bias columns. Each bound
combines only linear components (N s) or only angular components
(N m s); mixing these units is refused. Marginal intervals plus these
halfspaces form a conditional exact support set only when the entire
joint polyhedron is explicitly declared. Otherwise their intersection
is an outer support and cannot justify identifiability. A joint
rectangle declaration is incompatible with coupled bounds.
For every exact left-null relation of the selected whole-group
sensitivity matrix, the bounded reference also computes the signed
interval hull of its external-impulse combination from the declared
marginal supports. A hull excluding zero certifies that the selected
row model and supports cannot coexist. A hull containing zero is
inconclusive, especially when joint constraints further couple the
impulses. The reported relation identifies contributing equations;
it does not assign fault to an observation or infer an omitted force.
The same feasible halfspace set also projects each named signed
external linear and angular bias coordinate. A shared offset may have
a finite interval, an exact conditional singleton or an unbounded
range. No positivity restriction is placed on it. Bias support keeps
the same joint-polyhedron, rectangle or outer-set interpretation as
body support; it is not emitted as a calibrated sensor correction.
When every finite marginal or joint impulse endpoint is zero, the
bounded feasible set is homogeneous in all body and signed bias
latents. If it is nonempty with positive bodies and the whole joint
support is explicitly declared complete, positive scaling of all
latents certifies that no absolute mass or inertia coordinate is
identified. With only marginal/partial support, the outer set has
the symmetry but the unknown true joint set may not; the reference
reports that weaker fact without an identifiability certificate.
Nonzero endpoints or infeasibility withhold this sufficient theorem.
The bounded reference also partitions latent columns by nonzero
co-occurrence in each inequality. Under a feasible explicitly complete
joint support, any component whose touching inequalities all have
zero constants can scale independently of the others. This can leave
one body's mass scale free even while another body's force interval
is finite. A cross-event joint bound or shared signed bias may join
their columns and remove this sufficient component certificate.
Each certified scope records its variables and source constraints.
A separate linear-only whole-group reference admits bounded metric
velocity changes instead of exact derivatives. For each event axis,
positive masses make the achievable total internal-free group impulse
span the mass-weighted sum of lower to upper velocity endpoints plus
any named shared external bias. Existence of a compatible external
impulse interval is represented by two rational linear overlap
halfspaces. Shared masses, ratios and signed biases are projected from
their common feasible set without choosing velocity midpoints.
Complete rectangular velocity/force support yields a conditional
exact set for this linear-only selected model; otherwise it is an
outer set. Angular rows are deliberately absent because the same
uncertain velocity components enter both linear and orbital angular
terms, requiring a coupled joint observation model.
Both bounded whole-group references label their nested coordinate and
ratio projections as outer bounds when complete joint input support is
undeclared. Exact rational endpoints do not make the feasible set exact.
Dynamic-modal fusion accepts these necessary bounds for compatibility
checks while retaining outer status.
The set semantics and conditional nuisance factorization are recorded
in [ADR-TF-023](adr/ADR-TF-023-MULTIMODAL-MASS-SET-SEMANTICS.md).
Independent positive kg mass-anchor intervals may enter that same
uncertain-velocity feasible set as two weak bounds on one global body
mass. Their full range propagates through all event constraints and
mass ratios; no midpoint is substituted. An anchor with no explicit
independent-calibration declaration remains recorded but is not
admitted. Contradictory admitted anchors reject the selected model,
while an anchor in one disconnected component does not calibrate
another component. A complete joint support declaration must cover
anchor dependence as well as velocity and external-force support.
Each whole-group mass ratio is indexed by a canonical JSON array
of its two complete body IDs. The older slash-joined ratio key is
emitted only when unique across all body pairs; colliding legacy
keys are withheld and listed. Downstream anchor propagation uses
the canonical pair identity, never a parsed slash key.
The bounded planar mass/inertia reference and the exact shared planar
mass/inertia reference use the same pair identity for mass ratios. The
exact reference also uses it for inertia ratios. Their finite branch
wrappers preserve canonical ratio status and, where available, exact
values or support hulls. A slash-joined legacy key is omitted from all
corresponding maps when two distinct pairs would share it; this is an
identity safeguard and does not change the selected physics model.
The exact whole-group planar closure and one-axis simultaneous-contact
mass rank also emit canonical body-pair ratio records. Their older
slash-key maps omit ambiguous keys and enumerate those collisions.
The one-axis simultaneous-contact reference indexes event/contact
impulse bounds and unilateral declarations by a canonical JSON array
of the complete event and contact IDs. Colliding colon-joined legacy
keys are omitted; the solver's contact columns remain distinct.
The exact planar mass/inertia reference applies the same identity rule
to event/contact unilateral normals and friction coefficients, and to
event/contact-component impulse statuses. Canonical records retain the
complete IDs; ambiguous colon-joined display keys are suppressed and
listed. This protects provenance even when the internal tuple-indexed
solver is unaffected.
For a feasible complete joint velocity/force support with every
external impulse component exactly zero and no admitted mass anchor,
the linear system is homogeneous in all masses and any named signed
biases. Positive common rescaling gives a conditional structural
absolute-mass scale gauge. With only marginal outer support, the
same rescaling is reported solely as outer-set symmetry. An anchor,
nonzero/uncertain external interval, or infeasible branch cannot
receive this sufficient certificate; absence of the certificate
does not imply scale identification.
The linear whole-group system also partitions mass and named-bias
columns by co-occurrence in its rational inequalities. A feasible
component containing mass columns and touched only by zero-constant
constraints has an independent positive scale parameter. The
reference records its variables and source rows. Under declared
complete joint support this is a conditional structural component
gauge; otherwise it is only an outer-set symmetry. A finite force or
anchor in a disconnected component does not remove the gauge.
The selected continuous-event trajectory reference supplies a route
to such velocity-change support from metric position intervals. For
each axis it fits one event position, a pre-event velocity and a
velocity jump to irregularly timed samples, enforcing the same event
position before and after contact. This is an exact linear support
projection under an explicitly declared event time, metric geometry
and constant-velocity segment model. Model conflict, insufficient
design rank and missing calibration produce named refusal. The three
latents per axis can be constrained by two distinct pre-contact and
one post-contact time, the reverse 1+2 pattern, or one time on each
side plus an event-time position sample. A 1+1 design without the
event sample cannot identify a velocity jump.
Exact rational jump endpoints pass to the bounded group reference
without conversion to a rounded velocity midpoint. Event-time
uncertainty and continuous acceleration still require alternatives or
a richer trajectory model.
The finite event-time coordinator partitions the same metric position
observations around each candidate time, runs the continuous
trajectory reference separately, and retains every compatible,
conflicting or withheld branch. A metric position sample exactly at
contact time constrains the shared continuous event position, with
no pre/post velocity assignment. With one sample on each side it can
complete the selected linear design.
An exact jump is called invariant
only if all nonconflicting declared times fix the same x/y vector.
Bounded or outer branches prevent a point result. An event-time
position inconsistent with the selected continuous trajectory
rejects that candidate branch.
The finite-time trajectory result also reports x/y jump support
separately. An exact x jump can remain invariant when y is bounded
or unresolved, while the full jump vector remains non-identifiable.
Each axis has a rational hull over compatible declared times with
open/infinite endpoints; the hull can include gaps between branch
supports and is not a continuous-time uncertainty interval.
The finite candidates do not exhaust a continuous timing interval.
An exact-data analytic reference handles a different conditional case:
all metric positions and timestamps are declared exact, and an
observation-free search interval separates two affine trajectory
segments. Two distinct times on each side determine pre/post lines
per axis. Their common x/y line intersection fixes contact time only
when at least one axis changes slope, the other axis agrees, and the
intersection lies inside the declared interval. Coincident lines
leave time unidentifiable; parallel disjoint or inconsistent-axis
lines reject the selected continuous model. The intersection is not
independent evidence that a physical contact occurred. Bounded or
unverified positions are withheld from this exact certificate.
A bounded-position continuous-time reference covers the selected
four-sample case: exactly two metric position intervals before and
two after an observation-free timing gap. Extrapolating either affine
side to a candidate contact time gives lower and upper position
functions linear in time. Pre/post interval overlap on x and y gives
four linear inequalities whose intersection with the timing gap is
the continuous contact-time support. Point intervals reproduce the
exact line-intersection result; bounded positions can leave a time
interval. The support is conditional only when rectangular joint
position support across samples and axes is declared, otherwise it
is an outer bound. No midpoint, grid or physical-contact claim enters.
When sample timestamps themselves have declared finite intervals,
an interval-arithmetic reference requires guaranteed strict order
of two pre and two post samples around the contact-time search
window. For each dyadic contact-time cell, it encloses the pre/post
affine extrapolated position intervals using rational arithmetic.
A cell is removed only if the x or y position intervals cannot meet.
Surviving cells and their hull are outer support, regardless of cell
width, because repeated time variables and position/time dependence
are over-enclosed. An unprocessed cell cap withholds the result;
eliminating every cell rejects the selected affine model. No point
contact time is identified by a finite partition.
After a nonempty timestamp-aware time support, each strictly ordered
sample pair also bounds its affine slope by rational interval
division of position difference by time difference. The post-minus-
pre slope interval encloses the velocity jump. This ignores the
joint timestamp/position/contact-time constraints and is outer.
P211 admits those P213 marginal jumps beside P205 jumps, always
passing joint completeness false to planar group mass closure.
The same four position intervals also enclose each affine side's
velocity by signed interval subtraction divided by its positive
sample-time separation. Subtracting the pre and post slope intervals
encloses the velocity jump, without selecting a contact time.
This marginal jump interval ignores its dependence on the common
contact-time constraint. A separate whole-group handoff therefore
requires an explicit complete isolated group declaration and passes
all bodies' jump intervals to P191 with joint completeness false.
Mass and ratio bounds from that handoff remain outer even when the
common time is a conditional singleton. Longer-track P207 timing
results have no admitted jump interval in this handoff.
Across multiple event supports, strict nonoverlap of two intervals
establishes their temporal precedence under the selected models,
even if one interval is outer. Overlapping intervals leave their
ordering unresolved. Identical conditional singleton times support
selected-model simultaneity; identical outer singleton bounds do not.
The event-order reference retains a partial graph of proven
precedence and unresolved pairs, with no forced total chronology or
pairwise impulse decomposition.
Pair IDs use canonical JSON arrays of the two event IDs, so event
names containing separators cannot overwrite another pair's result.
For repeated separated events, one reference requires the event-order
result to preserve the same P206 timing sources and to certify
strict precedence for every pair. It also requires explicit
persistent anonymous body identity and complete isolated-group
declarations per event. At least one anonymous body must participate
in two events; disjoint body sets are not repeated-mass evidence.
Each event must declare either a selected
instantaneous impulse model or a complete finite interaction-time
support contained in the observation-free search window and covering
the P205/P213 affine intersection support. The latter time is only
an effective pre/post affine marker, not a claim about physical
contact onset. Strict ordering of full finite force windows is
checked on the same calibrated clocks; ordered markers alone do not
exclude prolonged overlapping interactions. All P205/P213 marginal
velocity jumps then
enter one P191 whole-group closure with one shared mass latent per
body across events. Incompatible impulse evidence rejects the
selected shared-mass model; outer jump/time dependence prevents an
exact mass claim even when the algebraic mass interval is a point.
For every strictly ordered pair sharing a body, the earlier event's
post-velocity samples must finish before the later complete force
window, and the later event's pre-velocity samples must begin after
the earlier force window. Exact or interval sample times are mapped
through the same declared clock relation as the events. Failure
withholds closure, because a slope containing another interaction
is not an event-local velocity jump.
For an affine event clock `t_ref = r t_local + b`, P205/P213 jumps
in metres per local second are divided by positive `r` before the
common-reference-time impulse equations. Exact rational endpoint quotients form an
outer interval when rate or jump is bounded. Offset-only clocks
have unit rate. A present but undeclared affine calibration withholds
mass closure. A separate explicit declaration must identify the
reference clock's second as a physical SI second; relative rate maps
alone do not establish that absolute time scale. Without it,
nonzero or unbounded external impulse and named-bias kg mass closure
is withheld. A separate time-scale pseudo-mass solve can retain
informative physical mass ratios: if physical time is `s` SI seconds
per reference unit, define `p_i=m_i/s`; then
`J=Σ p_i Δv_ref+b` and `p_i/p_j=m_i/m_j`. This `p` differs from
the spatial-scale `q` above. The pseudo solver excludes kg anchors,
exposes only ratio support and source constraints, and never labels
`p` as kilograms. With one body or no informative ratio it withholds.
After the pseudo solve, independently declared positive kg anchors
may be propagated through canonical body-pair ratio intervals as
necessary outer kg bounds. Direct and reciprocal positive interval
arithmetic retain open and unbounded endpoints. Multiple anchor
bounds intersect on each target; an empty intersection rejects the
selected branch. This post-ratio projection never constrains `p`
with a kg anchor and never treats a ratio hull as a posterior.
If every event has exact zero external impulse and no
named bias, the common unknown time scale cancels from each
homogeneous momentum equation. Ratios remain outer, and an
independent kg mass anchor can propagate absolute mass through those
ratios. The solver's velocity provenance is relabeled as metres per
reference clock unit in this branch; no SI velocity is claimed.
The same relabeling applies to canonical event/body velocity records
in both unknown-SI branches, including the nonzero-impulse pseudo-mass
ratio branch. Their component field is
`components_exact_m_per_reference_unit`; `components_exact_mps` is
reserved for an explicitly SI-declared reference clock. Ambiguous
colon-joined display keys are suppressed while canonical pair IDs and
the collision list preserve distinct observations.
The shared rate across samples, axes and events remains dependent,
so the rectangular whole-group result stays outer.
Nonzero or partially constrained external impulse components enter
the event's x/y balance only with a declaration that their axes are
registered to the metric velocity axes. An exact zero impulse vector
is rotation invariant, and a fully unbounded vector supplies no
axis-wise constraint; neither needs that declaration. Missing
registration withholds rather than rotating a measured impulse
implicitly. No transform is estimated by this reference.
Multi-body event closure also requires a declaration that every
participant's metric velocity components share one event x/y basis.
Without it, mass-weighted component summation is withheld even for
an exact zero external impulse. A single-body event needs no
cross-body axis registration. The declaration does not validate
scene calibration or camera-motion compensation.
Optional positive body mass-anchor intervals enter the same persistent
mass vector once across all separated events. Only independently
calibrated anchors contribute constraints; undeclared anchors remain
visible in provenance. Incompatible admitted anchors reject the
selected shared-mass model rather than changing an event impulse.
Events may explicitly share a named signed x/y additive external-
impulse calibration bias. The same bias latent enters each event in
that group; distinct names remain independent. An unnamed event has
no such free bias. This selected model can explain a repeated-event
discrepancy without forcing incompatible masses, but an unconstrained
bias may also weaken mass identifiability.
When a named shared bias is selected, the reference also evaluates
the same evidence with all named biases fixed to zero. Both full
constraint results remain visible. A feasible bias branch does not
establish that a bias occurred; if both branches are feasible, the
evidence does not select between them.
Before repeated-event closure, the P212 order certificate is
recomputed from its preserved P206 event-time sources, clock domains,
and exact offset/affine calibration records. A changed pair status,
compared support, or clock map cannot be used to assert separation.
Pairwise event-time comparison also requires an explicit matching
clock-domain declaration. Missing domains or distinct clock IDs
withhold numerical ordering even when interval numbers are far
apart; this reference has no cross-clock transform inference.
It can consume externally calibrated offset intervals to one named
reference clock. Interval addition maps each cross-domain event
support into outer reference-time support. Strictly disjoint mapped
intervals certify precedence under those declarations; overlapping
ones leave order unresolved. Even exact mapped coincidence across
domains is not promoted to simultaneity by this reference. Missing
or calibration-undeclared offsets keep cross-clock pairs withheld.
For a declared affine clock map, positive rate and offset intervals
transform each signed event-time interval by rational interval
multiplication and addition. This encloses possible drift over the
selected session. The offset-only P217 map is the rate-one special
case. Wide mapped intervals can erase an apparent order; strict
disjointness still certifies precedence under the declared support.
For a simultaneous multi-body event, a separate coordinator
intersects each body's P205 continuous contact-time support over the
same declared search window. Disjoint supports reject that selected
common-time event; a singleton or interval remains conditional on
complete joint support across bodies. Undeclared cross-body position
dependence, including shared camera error, makes the intersection an
outer bound even if its endpoint interval is a singleton. This
timing coordinator makes no bounded-time mass claim.
The same common-time coordinator also admits P207 longer-track
necessary timing support. It intersects P205 and P207 body intervals
over their common search window but preserves an outer result if any
body is outer. A singleton intersection with a longer-track outer
support does not become an identified contact time. P207 global
affine conflict and resource withholding propagate to the group.
P213 uncertain-timestamp surviving-cell hulls may enter the same
coordinator as outer body time support. Their retained source result
keeps the individual cells, while the group interval uses the hull
and may include pruned gaps. A P213 phase or resource withholding
blocks the corresponding common-time inference. Disjoint event-time
hulls can still establish strict order under the selected models.
For longer tracks under the same affine selected model, a necessary
continuous-time certificate intersects P205 supports from every
two-pre/two-post subset. Any full trajectory must satisfy every
subset, so an empty subset or empty intersection rejects the model.
A nonempty intersection remains an outer support because different
subsets may require incompatible latent affine lines. Only the
original two-plus-two case with complete rectangular joint support
retains P205's conditional exact-set status. A declared subset cap
withholds the result before enumeration rather than truncating it.
All declared sample intervals and timestamps remain in the result
even when the subset resource cap withholds projection.
Before combining subset times, a global per-side/per-axis feasibility
gate asks whether one affine intercept and slope can satisfy all
position intervals at their exact timestamps. Rational linear
elimination rejects a contradictory segment, including simultaneous
positions with disjoint support. Feasible separate segments do not
prove that they meet at one common time; a surviving multi-sample
timing interval remains outer. Elimination resource exhaustion is
reported as withholding, not as feasibility.
The exact whole-group handoff requires the same search interval for
every anonymous body. Each body with a unique line intersection must
agree on one common contact time; a body whose pre/post lines
coincide supplies no timing constraint. Trajectory conflict,
withholding or different identified body times prevents dynamic
closure. Otherwise exact per-body velocity jumps enter the planar
whole-group interval reference with the declared external impulse.
An isolated two-body event can identify a mass ratio while leaving
the common absolute mass scale free. The common intersection is still
conditional on the selected trajectories and complete group scope.
A multi-body event-time handoff aligns each anonymous body's
trajectory alternatives on the same finite candidate contact times.
For each branch, compatible x/y jump intervals from every participant
enter one whole-group bounded linear closure with the same external
impulse support. A trajectory conflict or unresolved design remains a
branch conflict or withholding; it is never replaced by another
body's preferred time. A declared complete joint rectangle across
body trajectories and force is required for conditional mass or ratio
identifiability. Across branches, only the same exact singleton in
every compatible declared time is invariant. An isolated two-body
event may identify a mass ratio while retaining absolute mass scale.
The same optional independently declared body mass-anchor intervals
enter every admitted event-time branch. An anchor constrains one
persistent body's mass across those alternative contact times; it is
not refitted separately in each branch. Independence-undeclared
anchors remain visible but supply no mass inequality. An anchor may
bound mass in a compatible branch without producing a point mass
invariant across the finite time candidates.
The coordinator also reports a rational interval hull of projected
mass and ratio support over compatible declared times. It takes the
smallest lower and largest upper branch endpoint, preserving infinite
and open boundaries. This hull can fill gaps between disjoint branch
supports, so it is not an exact union. An unresolved time branch or
failed branch projection withholds a complete hull. Outer trajectory
or group support leaves only an outer hull. Even a conditional hull
covers the declared finite candidate list, not all possible times.
For a separately declared small-vibration modal family, complete
independent supports for generalized stiffness, participation factor,
and angular-frequency squared can yield a conditional whole-body mass
support. Positive interval division gives one support per mode; one
shared body mass must lie in their intersection. Missing calibration
withholds that mode's mass constraint, and disjoint admitted supports
falsify the selected family. An undeclared mode family withholds all
mass support. The calculation is an explicitly calibrated constraint
channel, never mass inferred from a spectrogram alone.
Supplying a stiffness or participation number is not enough to admit
that channel: the caller must explicitly declare each factor's
calibration independent of the same resonance. Missing declarations
withhold its mass constraint and prevent circular inversion. These
flags record a selected assumption, not verified calibration lineage.
The modal support channel separately requires declared attribution of
each admitted mode to the target anonymous body. Frequency resolution
and independent factor calibrations do not establish modal source
ownership. An unattributed support, room or device candidate cannot
constrain body mass under this reference.
A finite modal coordinator keeps attribution and calibrated-family
alternatives over identical frequency observations separate. A branch
that assigns a mode to support rather than the body leaves that body
mass unconstrained and blocks model-invariant absolute mass. Only the
same exact conditional singleton across every nonconflicting,
complete-support declared branch can be reported as finite-set
invariant. Disagreement is model-dependent, not averaged.
The dynamic-over-modal-branches reference then uses the same bounded
dynamic mass support in every declared modal branch. A branch without
an admitted body mode contributes the dynamic support alone. An
admitted body-mode branch intersects dynamic and modal supports using
the explicit cross-channel dependence rule. A modal or dynamic
selected-model conflict remains named, while an unsupported dynamic
channel is withheld. Cross-branch exact mass requires the same
conditional singleton in every nonconflicting branch; interval,
outer or unresolved branches prevent a one-number result.
Both selected dynamic-modal fusion and the modal-branch coordinator
now accept either the exact-velocity bounded whole-group support or
the interval-velocity whole-group support. The source method and its
complete-versus-outer declaration remain in the result. A velocity
interval is not silently replaced by a point derivative during this
handoff; an interval-velocity model conflict remains a conflict in
every affected multimodal branch.
The dynamic-modal mass triangulation reference keeps the bounded
whole-group dynamic result and calibrated modal result intact, checks
that they name the same anonymous body, and intersects their rational
mass supports with open endpoints preserved. An empty intersection
rejects the selected joint explanation; it is not repaired by
averaging. A nonempty intersection is conditional exact support only
if both channels declared complete joint support and their nuisance
lineage was explicitly declared independent **and** their nonmass
nuisance variables were declared conditionally private given the shared
mass. Independent recordings alone do not establish this factorization:
geometry, body attribution, or calibration variables may constrain both
channels. Otherwise the intersection is an outer
bound, including an outer singleton. Missing admissible support in
either channel withholds triangulation. A selected-model conflict in a
dynamic or modal source remains an explicit conflict, including when
both sources conflict; it is not relabeled as missing support. No
posterior is constructed.
The modal source distinguishes exact conditional sets from necessary
outer bounds in its nested support status. Dynamic-modal fusion may
intersect an outer modal bound to test compatibility, but cannot promote
that intersection to an exact joint set.
A finite bounded bias-topology coordinator then runs the bounded
reference separately on identical declared observations and shared
support constraints. It retains every branch's full projected sets,
including disconnected alternatives; it never substitutes a convex
hull for their union. Mass, inertia and ratio coordinates get a common
exact value only when every feasible branch with complete declared
joint support has the same singleton. Different singletons are
model-dependent. Feasible intervals, outer supports, insufficient
data and resource-limited branches block a consensus number. Branches
are unweighted and the list is not claimed exhaustive.
The contact-to-group certificate sums each selected event's exact
body contact-incidence columns. Internal body-body columns cancel in
total x/y impulse. About a common origin, adding each body's
`center cross contact_linear_impulse` to its center-relative contact
torque also cancels when paired lever arms reach the same world point.
An inconsistent point leaves an explicit angular residual coefficient;
an environment edge retains external reaction coefficients instead of
being silently included in isolated whole-group closure. This is an
equation identity certificate, not evidence that a contact occurred.
The partial reference also computes the exact left nullspace of the
observed-body incidence matrix. Each returned direction `w` defines a
necessary relation `w^T delta_p_observed=0` if that fixed contact graph
and one-axis model were correct. Full observation of an isolated chain
recovers its total-impulse sum; observing only a middle body yields no
such relation. A fully observed disconnected component retains its own
relation even when another component is partly hidden. No relation is
evaluated against measured impulses by this structural operation.
The correlated partial-body companion evaluates only those observed-row
left-null directions. Each necessary linear relation retains its support
bodies, exact central residual, and full within-support covariance. A
positive variance produces a conditional Gaussian standardized/tail
diagnostic; zero variance is an exact constraint; a missing support cross
term withholds its statistic. If the observed rows imply no relation, no
conservation test is emitted even when an unobserved full graph would have
one. Separate constraint tail areas are not multiplied into a model score.

The audiovisual timing-gauge reference uses one shared audio-minus-visual
clock offset, one physical contact time, and one acoustic propagation
delay per associated event. Microphone arrival rows constrain their sum.
Independently timed visual contact rows and independently calibrated
propagation rows remove only the corresponding terms. Exact nullspace
projection identifies each contact time and the common clock offset
separately; calibrations split across different events do not generally
fix the offset because their event times/delays remain free. No numeric
alignment or association is inferred by this structural reference.

The affine extension fixes independently known visual contact times
and includes clock rate, offset, and one propagation delay per event.
Rows for independently calibrated delays remove their event-specific
gauges. Exact nullspace projection then checks rate, offset, and the
clock map at each event time. Distinct calibrated times are required
to separate rate and offset. This is conditional structural inference;
near-coincident times, incorrect event association, and non-affine
device latency can defeat a usable numerical clock estimate.

Conditional numerical calibration uses `y_i=t_mic,i-tau_prop,i` and
`y_i=a(t_visual,i-t_ref)+c+error_i`, with a full positive-definite
covariance for the effective `y_i`. Cholesky-whitened generalized least
squares gives `a`, clock value `c` at observed `t_ref`, their covariance,
and a weighted residual. It is deliberately separate from the rank
audit: the fit requires calibrated propagation and exact visual times
as conditional inputs and makes no event/path/model selection claim.

The optional joint audio/path covariance handoff applies the linear
map `[I,-I]` to the ordered arrival/delay means and covariance before
the clock fit. It preserves cross-event and arrival/delay correlation;
the effective covariance is `L Σ Lᵀ`. Exact positive-semidefinite
admission of the joint binary-float matrix precedes numerical fitting.
This does not estimate a path or resolve an association.

When visual event times are uncertain, the first-order residual for a
declared affine rate is `delta_y-a*delta_t`. The local covariance
reference transforms the ordered joint visual/effective-audio matrix
with `[-aI,I]`. Its output is rate dependent and is not passed into
the exact-visual-time GLS estimator. A proper errors-in-variables or
joint latent-event-time inference is needed for a clock estimate.

The two-event Gaussian ratio reference uses observed gap estimates
`x=Δt_visual`, `y=Δt_effective_audio` and their full 2x2 known
covariance. Candidate clock rates satisfy
`(y-a*x)^2 <= z^2(Var(y)-2*a*Cov(x,y)+a^2*Var(x))`.
The quadratic can yield bounded, disjoint unbounded, one-sided, all-
real, point, or empty sets. It is conditional on one event/path pairing
and known Gaussian covariance; it is not a production clock estimator.
An additive handoff applies `[t2-t1,y2-y1]` to the ordered joint
four-event-time mean/covariance and passes its exact linear projection
to that two-gap test. Reversing event order negates both gap means but
leaves their covariance and rate confidence set invariant.

## Bounded delayed world-state hypothesis graph

The world-state executor implements a light delayed-commitment approximation. It forms camera-specific local states, proposes one-to-one identity links using PTS, conditional residual velocity, position covariance, and a preregistered squared-Mahalanobis limit, enumerates bounded global matchings per camera, and expands body-versus-nuisance role alternatives. `DiscreteHypothesisCoordinator` validates that relative scores are not probabilities. Deterministic enumeration and pruning ties use canonical timed/geometry/uncertainty observation semantics, never raw anonymous labels, UUIDs, hash/map order, or serialization order; exact observational symmetries remain discrete identity alternatives rather than arbitrary identity assignments. Pruning records every removed hypothesis and reserves one retained world alternative for every admitted camera hypothesis.

Continuous localization and predicted-state covariance stay within a camera/topology component. Camera model, body count, role, disappearance cause, and identity topology stay discrete. No mixture moment is substituted for the retained alternatives. Identity links use no event/contact or later physics. An empty or under-supported observation set returns `INSUFFICIENT_DATA`; unresolved camera models propagate `MODEL_INADEQUATE` or explicit ambiguity instead of manufacturing motion.

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| Which staged approximation preserves enough cross-modal and identity uncertainty for each mobile workload? | Passing point estimates can create false precision. | Primary approximate-inference literature and comparisons against tractable joint reference cases. | G3–G8 stage interfaces and pruning rules. |
| Which diagnostics reliably detect singular gauges and multimodality in mixed discrete/continuous contact models? | Local Hessians can miss structural alternatives. | Primary inverse-problem/statistical-computation literature and simulation studies. | Identifiability gate implementation. |
| How should correlated cross-modal holdouts be constructed for analysis-by-synthesis? | Leakage can make predictive validation meaningless. | Primary validation/time-series literature and pre-registered simulation protocols. | Validation split design. |
