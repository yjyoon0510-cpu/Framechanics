# Validation architecture

## Purpose

Validation asks whether an implementation produces scientifically valid results, uncertainties, hypothesis decisions, and refusals within a declared operating envelope. Code execution or low training error is not validation. Synthetic evidence is necessary and never substitutes for controlled experimental evidence.

The independent status vocabulary is defined in [UNCERTAINTY_IDENTIFIABILITY.md](UNCERTAINTY_IDENTIFIABILITY.md). At Gate 0 every proposed implementation remains `UNVERIFIED` because no executable subsystem exists.

## Pre-registered benchmark contract

Before implementing a subsystem, its validation manifest must freeze:

```text
benchmark_id and version
feature/model/implementation under test
scientific claim and operating envelope
required upstream validation status
dataset/simulator/protocol versions and licensing/provenance
train/tune/development/held-out partitions by independent unit
ground-truth quantities, frames, units, uncertainty, and traceability
degradation factors and sampling design
random seeds or acquisition protocol
metrics and confidence intervals
acceptance thresholds and scientific rationale
expected refusal/non-identifiable cases
known exclusions
hardware/OS/configuration
```

Thresholds must come from measurement requirements, analytical limits, pilot studies separated from held-out evaluation, and uncertainty in ground truth. They cannot be chosen after inspecting held-out errors. A change to a model, implementation, threshold, or operating envelope creates a new version and rerun requirement.

Partitioning occurs by the unit that could leak information: body identity, physical specimen, scene/room, session, device, acquisition day, or simulation seed family—not by randomly splitting correlated frames or audio samples.

## Layer A — analytic validation

Use exact or independently derivable cases to validate equations, conventions, units, gauges, and numerical degeneracies.

Minimum case families as their subsystems appear:

- time-base conversion with known offset/drift and irregular timestamps;
- coordinate/frame transform composition, inverse, image origin, and covariance transformation;
- constant position/velocity/acceleration trajectories sampled irregularly, including derivative uncertainty;
- camera projection/distortion special cases and stationary/moving camera equivalences;
- impulse–momentum and angular-impulse balances with explicit external impulse;
- elastic/inelastic, frictionless/frictional special cases as restrictions of the general contact model;
- simultaneous-contact examples with known non-uniqueness and unresolved order;
- mass-ratio scale invariance and disconnected interaction-graph gauges;
- damped sinusoid frequency/damping conventions and limiting cases;
- modal stiffness–mass scaling symmetries;
- uncertainty propagation for linear Gaussian cases and known nonlinear counterexamples;
- contract round-trip, missing-data, version, units/frame/clock, and provenance invariants.

Analytic tests include negative/degenerate cases: zero or near-zero denominators, singular geometry, unobservable rotation, zero approach velocity for restitution, invalid inertia, and non-monotone clocks. The expected output can be a status/failure, not a number.

Passing this layer can support `ANALYTICALLY_VERIFIED` only for the declared cases/domain.

The local mass-network metamorphic reference adds two fixed-seed 60-case
families. Random connected trees compare an anchored log-mass difference
and its full-covariance contrast against an independently traversed
unanchored ratio path, including correlated anchors that must cancel.
Random redundant networks relabel factors to change the fundamental-cycle
basis and reverse selected edge orientations while transforming covariance
signs; the joint closure quadratic must remain invariant. These checks
test algebraic and numerical consistency inside a declared positive-
definite synthetic envelope. They do not calibrate mobile measurement
noise, validate physical masses, or justify a model-selection threshold.
The shared mass-network covariance audit additionally tests exact rank
and positive semidefiniteness for scale-separated positive factors,
semidefinite factors, tiny negative diagonals, and impossible
zero-variance cross terms. Those analytic cases guard against turning a
small declared uncertainty into an exact physical constraint through a
global numerical tolerance.
Near-unit exact-factor regressions compare a ratio of one against its
next representable float, both as parallel graph edges and as repeated
anchors or zero-covariance cycle factors. They must register an exact
contradiction. Seeded graph cases with order-one path products still pass
their arithmetic roundoff audit; the comparison scale tracks accumulated
path magnitudes even when endpoint log potentials cancel near zero.

The modal body-mass structural reference checks exact rational nullspaces
for one and several frequency modes, independent calibration of only one
modal factor, calibrations split across modes, and both factors calibrated
within a single mode. Its mass-target projection may be identifiable while
other modal nuisance gauges remain. These are conditional algebraic cases,
not acoustic mass measurements or experimental validation.
Exact rational null directions are checked against every log-sensitivity
row in both the mode-specific and shared-stiffness references; float
copies remain display-only.
The shared-stiffness extension adds analytic cases with known mode
coefficients and one common stiffness latent. Multiple frequencies plus
all participation calibrations still leave the common stiffness/mass
gauge; stiffness calibration alone leaves participation/mass tradeoffs;
stiffness plus one participation calibration closes the declared full
system for the observed modes. This is a structural result only.
An exhaustive small finite design checks all 64 mode-specific
stiffness/participation calibration combinations for three modes and
all 16 shared-stiffness/participation combinations. The rank result
and exact mass-coordinate null directions match both analytic
identifiability conditions in every case.

The simultaneous-contact incidence reference checks exact rank and
contact-coordinate nullspace for an isolated pair, three-body chain,
triangle cycle, parallel contacts, explicit environment support, and
disconnected components. Contact/body input permutation and malformed
endpoint refusal are tested. These are structural 1D graph checks; they
do not validate observed impulses, contact geometry, event ordering, or
real multi-body collision accuracy.
The shared-mass/contact linear reference tests the unforced pair gauge,
a forced pair event that still leaves both masses free, two complementary
events that identify positive masses, incompatible exact events,
uniquely nonpositive mass refusal, a locally identifiable disconnected
body, canonical event/body order, and malformed inputs. These are exact
declared-input algebra tests, not calibrated mass measurements.
Additional structural counterexamples show an unknown support reaction
preserving the mass gauge despite a calibrated force, and parallel
contact-impulse gauges coexisting with identifiable shared masses.
Optional anchor tests cover an isolated pair with one exact mass anchor,
disconnected locality, inconsistency with independently calibrated
event forces, parallel-contact impulse ambiguity despite identified
masses, and invalid/nonpositive anchor refusal.
Exact strict-positive feasibility tests include a feasible unforced
pair, a uniquely nonpositive mass, a linearly consistent but impossible
positive three-body family, a two-dimensional infeasible boundary-only
family beside a feasible mixed-sign case, and a resource-cap refusal.
Unilateral-contact tests check a calibrated positive mass with a
uniquely negative reaction, an otherwise identical undeclared contact,
a compatible reaction, parallel contacts with feasible and impossible
nonnegative splits, malformed contact IDs, and mixed strict/weak
resource-limit refusal. No real contact normal or regime is validated.
Mass-projection tests cover an unbounded positive interval, a closed
unilateral lower bound, open two-body bounds, a sign-constrained
singleton alongside a structural mass gauge, and withholding for
infeasible and resource-limited branches. No coverage or mass accuracy
is inferred from these exact algebraic tests.
Follow-up boundary checks verify a closed rational upper mass bound for
an oppositely oriented support reaction and invariance of mass bounds
when all event velocity changes and calibrated impulses share one
positive scale factor.
Event-contact projection tests include two parallel nonnegative
impulses whose split remains in `[0,1]` N s, a unilateral support with
a closed zero lower bound, an undeclared signed support range, opposing
contacts fixed at zero, infeasible-branch withholding, and canonical
contact ordering. These are exact selected-branch algebra checks only.
Interval set-membership tests cover exact point-interval parity, finite
velocity/force support mass ranges, intersection across repeated events,
an unbounded no-scale case, infeasible positive-mass dynamics, an
explicit unilateral support, event permutation, resource refusal, and
malformed intervals/IDs. The suite verifies linear overlap algebra;
it does not calibrate interval coverage or cross-event dependencies.
Shared-force-bias tests compare an independently feasible rectangle
with a jointly impossible common-bias model, verify that repeated
observations with the same bias do not narrow mass support, check an
unassigned event's independent constraint, event-order invariance, and
invalid/missing/unused group refusal. These are exact latent-set tests,
not evidence that a device's force calibration follows this model.
Mass-anchor interval tests check propagation through an exact pair
ratio, locality to its connected component, intersection with event
support, selected-model inconsistency, and nonpositive, reversed,
nonfinite, and unknown-body anchor refusal. These are declared-support
algebra checks without traceable mass calibration evidence.
Constraint-provenance tests verify exact coefficients, strict/weak
flags, units and source IDs for observation overlap, positivity,
unilateral reaction, force bias and anchor rows. Two identical event
rows remain separate provenance entries under canonical permutation,
even when the internal inequality solver deduplicates them.
Image-velocity scale-gauge tests show a calibrated impulse identifying
only `q=s*m`, an unforced pair identifying a ratio but no kg mass,
incompatible event equations, refusal when one common metric scale is
unsupported, event permutation, and malformed inputs. This structural
suite is not camera calibration or physical mass validation.
Scale-handoff tests cover exact independent scale and q singletons,
finite scale-interval division, unbounded q support, open zero
endpoint, undeclared dependence as an outer bound, invalid scale
intervals, and common-scale-model refusal. No real camera metrology or
mass accuracy is established.
The exact image-scale handoff compares a finite q/scale interval
with independent calibration alone versus declared complete joint
`q,s` support; only the latter receives a conditional interval status.
An independently admitted point scale remains conditional without a
joint-dependence declaration; an unadmitted point scale remains outer.
The interval image-motion handoff tests finite px/s and force ranges
through a positive scale interval, an exact conditional singleton, an
open unbounded no-scale mass family, unknown/nonuniform scale refusal,
shared-bias conflict propagation, resource refusal, and malformed
scale declarations. The algebra is synthetic/analytic only and carries
no real camera calibration or interval-coverage evidence.
Delimiter-bearing body-ID tests verify canonical ratio status survives
the exact image-velocity and spatiotemporal handoffs. Unsupported
common scale withholds all canonical ratios without restoring an
ambiguous slash-joined key.
Independent nonpoint scale alone now retains outer status in the
interval image-motion handoff. A complete joint `q,s` declaration is
required before its bounded kg projection is conditional.
An infeasible or resource-limited effective-inertia branch now has a
corresponding conflict or withholding interpretation for kg mass even
when calibration declarations would otherwise permit projection.
The spatiotemporal gauge reference tests exact spatial and camera-rate
calibration, finite interval propagation, missing either calibration,
nonuniform spatial refusal, unbounded effective inertia, dependence
as an outer bound, and invalid time-rate inputs. These are algebraic
checks, not measured camera synchronization or mass accuracy.
An independent-calibration-only case retains outer mass bounds until
complete joint `q,s,r` support is declared; independently admitted
point spatial/time calibrations remain identifiable without a joint
dependence declaration.
An additive negative control supplies point intervals and point scale
but leaves either joint contact support or scale independence
undeclared; the resulting one-number outer envelope must not be
labeled an identifiable mass.
The exact-input contact companion checks an isolated pair with zero and
nonzero component net impulse sums, localizes failure across disconnected
components, preserves an explicit environment alternative, detects a
one-ulp declared-exact mismatch, and refuses incomplete or nonfinite
inputs. It reports no contact impulse vector and makes no real-recording
conservation or force-estimation claim.
The correlated component extension checks analytic pair variance with
positive and negative cross-body covariance, missing within-component
cross terms, separate components with unknown between-component
covariance, explicit environment support, exact zero-variance conflict
and consistency, and invalid covariance/order. These remain conditional
software checks, not calibrated coverage or observed force validation.
The planar translation/rotation rank suite checks body-environment and
body-body signs, exact lever-arm torque coefficients, unresolved
parallel center contacts, split recovery with distinct lever arms and
both angular rows, partial recovery with one angular row, missing
rotation, canonical permutation, and malformed geometry/IDs. These
are exact selected-model algebra checks only; no inertia calibration,
contact-point measurement, impulse uncertainty, or physical validation
is established.
The planar compatibility suite checks two-body translation closure,
lever-arm torque residuals, contradictory parallel-contact angular
data, missing rows, contact-free bodies, an explicit environment
reaction, canonical permutation, delimiter-bearing IDs, and malformed
impulse inputs. The tests establish exact algebraic relation evaluation
and conflict withholding, not noisy-observation calibration or true
contact-graph selection.
The correlated planar suite tests analytic lever-arm torque variance
with a linear/angular cross term, two-body closure with cross-body
covariance, missing support covariance without blocking an unrelated
relation, exact zero-variance conflict and consistency, no-relation
behavior, covariance permutation, and invalid covariance refusal.
These tests do not establish device impulse covariance calibration,
Gaussian residual validity in real recordings, or contact accuracy.
Finite planar geometry-branch tests compare center and offset lever
arms with different nullity, all-resolved branches without a shared
numeric-value claim, equal-rank branches with different torque rows,
canonical permutation, and topology/malformed-branch refusal. These
tests do not validate contact-point localization or establish that the
finite alternatives include the true geometry.
The exact cross-geometry impulse suite has two full-rank lever-arm
branches with different fixed impulse splits, a branch-invariant
single-contact translation, a compatible gauged branch, exact
torque-based branch exclusion, all-branch conflict, canonical input
permutation, and malformed input refusal. These are exact algebra
counterexamples, not measured contact impulse estimates or validated
geometry selection.
The shared planar mass/inertia suite checks an isolated pair's common
mass gauge and unobserved inertias, an off-center contact coupling
mass and inertia while preserving scale, complementary calibrated
events resolving both, a wrong lever arm with no jointly positive
solution, missing angular rows, event permutation, and malformed-map
refusal. These exact algebra tests do not validate contact-point
metrology, rotational tracking, external torque calibration, or
physical mass/inertia accuracy.
Gauge-invariant ratio tests cover an isolated pair's mass ratio despite
absolute scale freedom, an off-center body's `I/m` despite both
absolute coordinates being free, a rotating pair's inertia ratio,
missing rotation withholding `I/m`, and positive-infeasible ratio
refusal. These are exact selected-model identities only.
Delimiter-bearing body-ID tests construct distinct pairs `(a,b/c)` and
`(a/b,c)` with different mass and inertia ratios. The exact and bounded
planar references and their finite branch wrappers retain all pairs by
canonical JSON-array ID while suppressing the ambiguous slash key.
This tests result identity and propagation, not physical ratio accuracy.
The earlier exact whole-group closure retains distinct `1/3` and `1/2`
ratios for those pairs. The one-axis simultaneous-contact reference
retains an identifiable status for one pair and an unidentifiable status
for the other. Both suppress the colliding legacy key.
An event/contact provenance case uses `(a:b,c)` and `(a,b:c)` as distinct
contacts. Their calibrated impulse bounds remain `1` and `2` N s under
canonical pair IDs, and the ambiguous `a:b:c` legacy key is absent.
The planar mass/inertia provenance test uses the same colliding pairs
with different unilateral normals and Coulomb coefficients. Their
canonical normal, coefficient, and impulse-component records remain
distinct; ambiguous colon-joined keys are absent. These tests assess
result identity, not measured contact geometry or friction accuracy.
An interval contact test uses colliding event/body display keys with
different velocity and external-impulse intervals and different named
force-bias assignments. Canonical pair records retain all observations,
ambiguous legacy maps omit the collision, and every constraint row has
a unique structured source identity.
The bounded whole-group velocity reference separately checks two
event/body pairs that serialize to the same `a:b:c` display key. Their
different x/y velocity intervals survive under canonical pair IDs and
the ambiguous display key is omitted.
The separated bounded-event reference checks that unknown physical SI
clock scale relabels both legacy and canonical velocity intervals as
metres per reference unit, in its pseudo-mass and exact-zero-external
branches. A colliding event/body pair retains distinct canonical
observations and a collision listing in both branches; a declared SI clock retains the
metres-per-second field. These are unit/provenance contract tests, not
physical time calibration.
Planar anchor tests show either a mass or inertia anchor resolving
the coupled absolute scale, a disconnected body retaining its gauge,
incompatible anchors rejecting the selected contact model, and
nonpositive/nonfinite/unknown-body anchor refusal. The tests do not
establish traceable inertia metrology or independent calibration.
Declared planar unilateral tests check a positive anchored reaction,
an otherwise algebraically consistent negative reaction, its signed
undeclared counterpart, a feasible nonnegative parallel-contact
split, a non-axis normal, and malformed normal IDs/directions. These
tests validate exact sign-feasibility algebra only; contact normals,
friction regimes and physical reaction measurements remain unverified.
The declared Coulomb-cone suite checks an anchored tangential impulse
inside and outside the coefficient bound, its normal-only counterpart,
non-axis normal scaling, a feasible parallel split, invalid
coefficients/missing normals, and a boundary case where weak cones
collapse a linear gauge. The latter remains explicitly unresolved by
the current equality-rank result. These are exact selected-regime
feasibility checks, not measured friction or slip classification.
Exact planar coordinate-projection tests check a parallel nonnegative
contact split over a closed `[0,1]` N s interval, two weak cones
collapsing the same equality gauge to zero, strict positive mass with
an open zero endpoint and no finite upper bound, an anchored mass
singleton, and withholding for an infeasible cone. These are selected
exact halfspace projections, not interval coverage or device accuracy.
Planar ratio-projection tests check an independent positive-mass ratio
with open zero and no finite upper bound, a rotating pair's fixed
inertia/mass ratios, two unilateral events fixing an otherwise free
mass ratio on a boundary, a finite closed `[1/2,1]` ratio range, and
resource-limit withholding. These are exact selected-model support
sets, not statistical coverage or measured mass accuracy.
The planar shared-point suite checks consistent and inconsistent
two-body center/lever-arm sums, exact signed mismatch provenance,
missing center status, partial/invalid center map refusal, the
environment-only case, and shared inverse withholding on geometry
conflict. These are necessary exact world-point checks, not body
surface or real-contact validation.
Whole-group planar closure tests show an isolated pair mass ratio with
free absolute scale, an angular row coupling one body's inertia to
mass without contact lever arms, anchor propagation to linked
variables, withholding when one rotation is missing, incompatible
external impulse events, positive-mass refusal, canonical permutation
and malformed input rejection. These exact algebra checks do not
validate group isolation, external force metrology or real contact
timing.
Whole-group left-null tests verify satisfied relations for a compatible
pair, a signed relation involving contradictory repeated external
linear impulses, a relation exposing an untransformed angular origin
torque, absence of withheld angular rows, and canonical permutation.
These are exact conflict-provenance checks without covariance or
physical source attribution.
The shared external linear-bias suite checks complementary motion
events identifying a common bias and mass, identical repeats retaining
their joint gauge, an unassigned calibrated event resolving the bias,
identical-motion contradictory readings despite a shared bias,
canonical permutation and invalid group IDs. These are exact latent
systematic algebra checks, not measured sensor-bias calibration.
The shared angular-bias suite checks complementary angular changes
identifying inertia and one common bias, identical repeats retaining
the gauge, an unassigned calibrated row resolving it, contradictory
identical-motion angular readings, incomplete angular-row refusal,
invalid IDs and event permutation. These are exact selected-system
checks without torque calibration or cross-bias covariance evidence.
The finite bias-topology coordinator tests a conflicting no-bias
branch beside a feasible shared-bias branch, a feasible event-specific
bias branch retaining a mass gauge, an anchored ratio invariant across
bias assignments, all-branch conflict, changed-observation refusal,
canonical permutation and resource-branch withholding. These exact
selected-model checks have no branch probabilities or real
calibration-model validation.
Exact coordinate-consensus tests additionally compare two feasible
uniquely identified mass values (`2` and `3/2` kg) and two corresponding
inertia values (`2` and `3/2` kg m2) under distinct bias assignments.
They check refusal of a single number under branch disagreement, exact
value agreement when anchored, and withholding for gauges, conflict,
and resource limits. These values are conditional algebraic examples.
Bounded whole-group external-impulse tests check exact point parity,
feasible overlap of repeated force intervals, disjoint-interval and
nonpositive-mass refusal, marginal-only outer-feasible status,
unbounded components, complete angular-row requirements, colon-bearing
event IDs, canonical permutation, invalid intervals and resource
withholding. They validate exact interval feasibility algebra, not
support coverage or measured force uncertainty.
Bounded whole-group projection tests verify a closed `[1,2]` kg mass
range, open positive unbounded inertia, a finite closed `[1/4,1/2]`
mass ratio, an outer singleton withheld from identification, infeasible
branch withholding and per-target resource refusal. These exact
selected-support projections have no empirical coverage validation.
Bounded shared-bias tests show identical measured repeats retaining
an unbounded mass gauge, complementary motion fixing mass and inertia
with a common bias, shared versus separate bias compatibility,
an unassigned calibrated interval resolving mass, incomplete angular
row refusal and invalid bias-group IDs. These are exact latent
systematic support checks, not calibrated bias or uncertainty coverage.
Joint polyhedral support tests use two events with external impulses
equal to `m` and `2m`. Marginal intervals allow `m` in `[1,3]` kg;
the declared cross-event bound `J_two-J_one<=2` narrows this to
`[1,2]` kg, while `<=0` rejects positive mass. Tests also check outer
support without completeness, canonical bound order, malformed
references and endpoints, and mixed linear/angular unit refusal.
These are exact support-set calculations, not empirical coverage.
Bounded left-null diagnostics tests use disjoint repeated force
intervals to exclude zero in a named necessary relation, overlapping
and unbounded supports to keep it inconclusive, and a shared-bias
repeat to verify that the bias column is included in the relation.
These are conservative algebraic conflict checks, not cause finding.
The seeded joint-support oracle independently divides signed one-body
inequalities for 80 generated two-event cases. It varies both velocity
signs, two nonzero cross-event coefficients, support widths and planted
positive mass, then compares exact rational lower and upper endpoints
and openness. The joint bound strictly narrows at least 20 marginal
mass ranges. This is synthetic algebra validation only.
Shared-bias support tests now project a negative exact linear offset
from complementary events, a finite signed interval, a one-sided open
bound under repeated identical motion, and an outer singleton that is
withheld from identifiability. An angular counterpart checks a
negative exact torque offset. These are exact selected-model support
checks, not measured calibration values.
Homogeneous bounded-support tests certify a positive scale family for
a complete one-sided zero impulse support, withhold the physical
certificate for the same outer support, refuse nonzero-endpoint and
infeasible zero-support controls, and retain signed bias and declared
joint-halfspace variables in the scaling scope. These are exact
selected-support symmetries, not real calibration evidence.
Independent bounded-component tests leave only the second body's mass
scale free when the first has a finite force range, verify named
constraint provenance, show that a declared cross-body joint bound
removes that sufficient certificate, and withhold it for outer and
infeasible supports. These are structural exact-support checks.
The planar uncertain-velocity group suite checks analytic one-body
mass bounds from velocity and force intervals, exact-velocity parity
with the earlier bounded reference, signed velocity crossing zero,
repeated-event intersection without midpoint substitution, shared
bias identification, an isolated-pair mass ratio with free absolute
scale, positive-mass conflict, outer singleton withholding, canonical
permutation and malformed interval refusal. These are exact
set-membership algebra checks, not calibrated mobile velocity support.
The mass-anchor extension checks `[2,3]` kg propagation from one
independently declared body through a two-body isolated ratio-one
event without midpoint substitution, conflict with incompatible
force evidence, refusal of a numerically supplied but independence-
undeclared anchor, and an unanchored disconnected body. Invalid body
names, nonpositive/reversed intervals and malformed declarations are
rejected. These are synthetic support checks, not real mass scale
calibration.
The seeded uncertain-velocity oracle adds 120 one-body cases with
integer planted mass, signed velocity change, bounded velocity
uncertainty and bounded external impulse. It independently intersects
`m*v_hi>=J_lo` and `m*v_lo<=J_hi` by signed scalar division and checks
exact projected endpoints, openness and true-mass containment.
Negative, zero-crossing and finite-upper-bound cases are required by
the deterministic seed. This is analytic/synthetic validation only.
The continuous-event trajectory suite checks irregular exact
pre/post positions yielding a `2` m/s velocity jump, bounded
positions yielding a wider interval, an inconsistent post segment,
missing metric/event-time declarations, insufficient distinct sample
design rank, canonical permutation, invalid observations, and exact
handoff to group mass support. A rational `3/4` m/s jump survives the
handoff without decimal rounding. These tests validate selected
piecewise-linear algebra, not real camera or event-time accuracy. A
consistent position exactly at contact retains the jump and its
constraint provenance; an inconsistent contact position rejects the
selected model. The contact sample does not replace a missing
pre/post observation. Asymmetric 2+1 and 1+2 designs, and one
pre-contact plus contact plus one post-contact position, recover the
exact synthetic jump; 1+1 without contact remains insufficient.
The finite event-time alternatives suite rejects an incompatible
shifted contact time while retaining the exact synthetic time,
recognizes a straight-line zero jump across two compatible times,
withholds a point jump for two bounded compatible time branches,
uses a contact-time position without phase assignment, and tests outer and
insufficient branches, permutation and malformed candidates. These
are finite selected-time checks, not timing coverage calibration.
The axis-wise event-time suite retains an exact `2` m/s x jump with
uncertain y while withholding the full vector; it preserves an exact
zero y jump across two bounded x branches, reports an enclosing x
support hull, and keeps unresolved and outer branches from supporting
exact x claims. This is analytic selected-model validation only.
The exact continuous contact-time suite checks a unique intersection
at `0` seconds and a rational shifted intersection at `1/4` second,
coincident-line time non-identifiability with a zero jump, parallel
disjoint and disagreeing x/y line conflicts, an out-of-window
intersection, a nonaffine segment, missing affine baseline, bounded
or undeclared observations, an in-window sample, permutation and
malformed input. These are exact symbolic trajectory cases, not
real recording timing validation or contact detection.
The bounded continuous-time suite matches the exact intersection
certificate on point tracks, retains a nonzero timing interval under
bounded metric positions, keeps the whole window when pre/post lines
coincide, and detects disjoint lines or incompatible x/y contact
times. Undeclared joint support yields an outer interval; missing
metric/timestamp declarations and unsupported sample designs are
withheld. A seeded 100-case planted-time suite confirms the true
contact time is never excluded under the generating affine model.
These are synthetic algebra checks, not recorded timing calibration.
The uncertain-timestamp outer suite checks a planted contact time
inside surviving cells for a baseline and 40 seeded affine cases,
prunes all cells for contradictory tracks, withholds ambiguous
pre/contact phase order and cell-resource exhaustion, and verifies
time-translation and metric-position affine invariance. It retains
all declared timestamp and position intervals even on resource
refusal. These checks establish sound synthetic pruning under the
generating model, not real timestamp-interval coverage.
An additional 100 seeded cases move the actual sample time to
different points within each declared timestamp interval. Every
planted contact time remains in a surviving cell and every planted
velocity jump remains inside the marginal outer interval.
An adversarial last pre-sample interval remains ordered after the
earlier pre sample but crosses into the contact search window. The
phase admission gate withholds it using the interval's upper endpoint.
The timestamp-aware slope extension checks that all 40 planted
pre/post velocity jumps remain inside their rational outer bounds,
while a conflicting trajectory reports no jump interval. A
two-body opposite-jump event passes those intervals to outer group
mass closure; its ratio support contains the planted value `1`
without an identifiability claim. This remains synthetic support
arithmetic, not physical mass validation.
The four-sample slope extension checks an exact `2` m/s jump and
that 100 planted noisy-track jumps remain inside their rational
marginal intervals. The bounded-time group handoff gives a ratio-one
singleton support for two opposite exact jumps while withholding an
identifiability claim because time/velocity dependence is unresolved.
Broader position intervals retain the planted ratio in outer
support. Missing complete-group declaration, common-time conflict
and a longer-track body without jump support stop the handoff.
These are conservative selected-model calculations, not mass
measurements on recordings.
The event-order suite uses three synthetic events with one early
support and two overlapping later supports. It retains only the
provable early precedence edges, proves order from disjoint outer
supports, labels identical conditional singleton times simultaneous,
and leaves identical outer singleton times unresolved. A withheld
event blocks only pairs touching it. This is interval-logic
validation, not real contact ordering accuracy.
An event-ID delimiter collision control confirms all six pairs of
four events remain distinct even when names contain `|`.
Malformed admitted time supports with reversed bounds or an
identified value inconsistent with its singleton are rejected before
pairwise ordering.
The clock-domain gate retains same-camera pair order while withholding
numerically separated camera/audio pairs and pairs with a missing
domain declaration. With no declared domains it reports no
precedence edges. This tests refusal semantics, not synchronization.
A calibrated-offset test maps an audio-domain event through a typed
interval to the camera reference clock: a narrow offset establishes
strict order, a wide offset leaves it unresolved, and an undeclared
calibration withholds it. Exact cross-clock coincidence remains
unresolved, and malformed reference/offset mappings are rejected.
These checks do not validate any device clock calibration.
The separated-event shared-mass suite gives one anonymous body two
strictly ordered synthetic events: jumps `2` and `1` m/s with
external impulses `4` and `2` N s share a `2` kg outer singleton,
without an absolute-mass identifiability claim. Changing the second
impulse to `3` N s rejects the selected shared-mass model. Overlap,
undeclared persistent identity, incomplete isolation and mismatched
event-order source lineage block closure. A strictly ordered second
event without an impulsive-model declaration also withholds mass
closure. These are algebraic
selected-model checks, not measured mass accuracy.
Two strictly ordered events with entirely disjoint anonymous body
sets withhold repeated-body closure and retain participation counts.
The connected `a-b`, `b-c` pair network admits because `b` appears
twice. This tests structural participation, not physical identity.
The finite-duration control declares full force windows `[-1,1]`
and `[9,11]` seconds around effective affine markers `0` and `10`.
The before/after lines are consistent with uniform acceleration
inside each window, and the bracketing observations admit shared
mass closure. Moving the second marker to `1.5` with window
`[0.5,2.5]` preserves marker order but overlaps force windows, so
closure withholds. Undeclared, unbracketed or marker-excluding
windows refuse or withhold; calibrated cross-clock separation is
also tested. A calibrated offset can preserve strict marker order
while making the full force windows overlap, which withholds mass
closure. This does not validate real force-duration coverage.
An ordered close-event control places the first event's post samples
at and after the second event; it withholds repeated mass despite
strict event-time precedence and otherwise consistent impulse
algebra. A widely separated control passes phase bracketing. A
calibrated cross-clock shift that moves the later pre samples before
the earlier event also withholds. These tests verify sample-phase
logic, not hidden-force detection or clock coverage.
Exact affine clock-rate controls at `1/2` and `1/5` respectively
preserve and violate the sample-phase bracketing condition while
retaining strict event-marker order. They exercise rational rate
mapping without claiming measured drift coverage.
The affine-clock mass control maps a local second through rate
`1/2`; its `1` m/local-s jump becomes `2` m/s. Keeping the old
`2` N s second impulse conflicts with the first event's `2` kg
mass, while an independently supplied `4` N s impulse restores
feasibility. A bounded rate `[1/2,1]` maps a negative local jump
`-1` to `[-2,-1]` m/s without taking a midpoint. An undeclared
rate map withholds closure. These are unit and interval algebra
checks, not measured clock calibration.
The same ordered impulse controls withhold all mass closure when the
reference clock's physical SI-second scale is undeclared. A
non-boolean scale declaration is invalid. The synthetic controls
declare SI seconds explicitly; no real clock calibration follows.
The zero-external `a-b`, `b-c` pair network remains admissible
without a physical SI reference-second declaration. It reports
`a/c = 2` with unbounded absolute masses; an independent `c = 1`
kg anchor propagates `a = 2` kg. A relative `1/2` affine clock map
preserves the ratio without establishing the reference clock's SI
scale. Velocity provenance is labeled per reference clock unit.
A mixed zero-external `a-b` interaction followed by a nonzero
impulse on `b` yields an outer `a/b = 1` ratio without a physical
reference-clock SI calibration. The pseudo-mass result omits all kg
mass bounds. A supplied `a = 100` kg anchor remains recorded but is
not inserted as a pseudo-mass bound, leaving the ratio unchanged.
Post-ratio propagation yields outer `a = b = 100` kg bounds; an
undeclared-independence anchor remains inert, while incompatible
`a = 100`, `b = 200` kg anchors reject the selected ratio branch.
An interval control checks direct `[0,8]` kg outer support with an
open zero endpoint and reciprocal `[3/2,∞)` kg support.
Two compatible anchor intervals `[2,4]` and `[3,5]` kg with a unit
ratio intersect to `[3,4]` kg for each body, retaining both anchor
sources rather than choosing one midpoint.
A one-body nonzero-impulse case has no informative ratio and still
withholds. This tests scale-free algebra, not mass accuracy.
A four-body ratio-key control uses IDs `a`, `a/b`, `b/c`, and `c`.
The pairs `(a,b/c)` and `(a/b,c)` would both produce legacy key
`a/b/c`, yet their independently anchored ratios are `1/3` and
`1/2`. All six canonical JSON-array pair records survive, and the
ambiguous legacy key is suppressed rather than overwritten.
The anchor projection separately uses canonical `(a,b/c)` and
`(a/b,c)` ratios to derive `3` kg for the body named `b/c` and
`4` kg for `c` from their respective independent anchors; the
slash-delimited names do not cross-wire the mass paths.
A time-reparameterization control stretches one event's local time
coordinates by two and halves its local velocity jump, then maps
that clock back with rate `1/2`. The corrected shared mass support
matches the untransformed event. This checks unit invariance under
the declared affine map.
The external-impulse axis gate withholds a nonzero impulse without
declared registration to metric velocity axes. Exact zero vectors
remain admissible without registration. A fully unbounded vector
adds no axis constraint and stays admissible, while an unbounded x
component with an exact zero y component still requires registration.
This validates admission logic, not a physical frame transform.
The multi-body axis control withholds one event in a connected
zero-external pair network when its participant velocity bases are
not declared common. Declaring a common metric basis restores the
ratio-only outer closure. Single-body events need no cross-body
registration. This does not validate a camera-to-world transform.
A P213 uncertain-timestamp event passes phase isolation when placed
far from the first event and withholds when its timestamp intervals
may cross the earlier event. This exercises interval endpoints in
the P220 shared-body gate without interpreting them as exact frames.
An independent synthetic `2` kg anchor narrows a shared `[3/2,5/2]`
kg outer support to a singleton; an undeclared anchor leaves it
unchanged, and a contradictory `4` kg anchor rejects the selected
model. Unknown or nonpositive anchor records refuse input. This
checks constraint admission and consistency, not calibration quality.
Two separated synthetic pair events connect `body_a` to `body_b`
and `body_b` to `body_c`. Their zero-external-impulse closure retains
the `body_a/body_c = 2` mass ratio with all absolute masses unbounded.
An independent `body_c = 1` kg anchor then propagates `2`, `2`, and
`1` kg outer mass points across the connected event graph. This
tests one persistent mass variable per body, not measured masses.
The complete-joint zero-external pair case reports a conditional
global mass-scale gauge, while the same marginal outer case and the
repeated-event pair network report only outer-set homogeneous
symmetry. An admitted mass anchor removes this sufficient gauge;
finite nonzero external impulse also does not receive it. This is a
structural algebra check, not empirical support coverage.
A disconnected linear group control gives `body_c` a calibrated
`2` N s impulse while `body_a/body_b` interact at zero net external
impulse. The complete joint reference certifies a separate positive
scale gauge for `a,b`; the outer reference records only outer-set
symmetry. A `body_a` mass anchor removes that component certificate.
The control does not establish empirical mass or force coverage.
The shared-bias control changes otherwise conflicting `4` and `3`
N s event impulses into a consistent `1` kg shared mass plus a
common `2` N s additive x bias. The no-bias branch still conflicts,
and an empty bias-group ID is invalid. This verifies selected-model
algebra, not a real calibration offset.
The competing-hypothesis control retains that no-bias conflict
beside the feasible shared-bias result. Replacing the second impulse
with `2` N s makes both branches feasible, with no bias detection
claim. The comparator uses the same declared observations and anchor
constraints.
The repeated-event certificate check admits an untampered calibrated
cross-clock strict order, rejects altered pair labels, compared
supports and clock maps, and rejects a forged strict label on
overlapping events. It verifies reproducibility of order evidence,
not calibration coverage.
The affine-clock control maps a negative local audio event through
rate `2` and offset `1` to a separated reference time, then widens
rate to `[2,3]` and confirms the mapped support overlaps the camera
event. Uncalibrated maps withhold; nonpositive rates and duplicate
domain mappings reject. This checks signed interval arithmetic,
not measured drift accuracy.
The bounded common-time suite intersects a wide and narrow body
support, identifies a shared synthetic singleton only under declared
joint support, rejects disjoint body times, and retains an outer
status for either unresolved within-body or cross-body dependence.
Conflicting/withheld body results and mismatched timing windows stop
the coordinator. It does not test physical participant identity or
bounded-time mass inference.
The uncertain-timestamp common-time handoff intersects a P213 outer
hull with a P205 exact singleton without upgrading its status,
rejects a disjoint body time, and propagates a P213 resource refusal.
The event-order suite confirms a separated P213 outer hull still
proves strict precedence. P215 adds a conservative marginal jump
handoff for P213; the earlier timing-only refusal was superseded.
The mixed common-time handoff combines one four-sample body with a
longer-track outer body. It preserves a narrowed outer interval and
refuses to identify even a singleton outer intersection. A P207
global affine conflict blocks the group event. This tests status
propagation, not bounded-time mechanics.
The multi-sample continuous-time suite intersects all nine valid
two-by-two subsets from three pre and three post observations. It
retains the planted time in 50 seeded longer-track cases, permits
extra samples to narrow an outer interval, rejects a gross outlier,
retains P205 conditional status for an exact four-sample case, and
withholds when the subset count exceeds the resource cap. These
checks establish a necessary-support certificate, not sufficient
global affine fit or physical timing coverage.
The resource-cap result still retains the exact declared intervals
and timestamps for every input sample.
A counterexample gives two contradictory exact positions at the same
pre-event time, one additional pre sample and broad post intervals.
Every usable four-sample subset permits the whole timing window,
although no single pre-event affine line fits both exact positions.
The global affine gate now rejects it before subset timing closure.
The focused suite also checks exact row provenance, planted-track
feasibility and explicit withholding under an elimination cap.
Metamorphic timing tests shift all timestamps and the search window
by the same amount, translate metric positions, and multiply them
by a positive scale. The exact P203 intersection, bounded P205
interval and longer-track P207 outer interval retain their statuses;
time endpoints shift only with the time origin. These checks guard
coordinate handling but do not calibrate camera scale or clocks.
The exact affine group handoff checks two opposite body jumps with
one shared `0` second intersection and ratio `1`, while absolute
masses stay unbounded. Distinct body intersections reject the common
event. A coincident-line body contributes no timing constraint;
withheld or nonaffine trajectories stop closure, and mismatched time
windows and invalid force supports refuse. These are conditional
analytic checks, not participant or contact validation.
The multi-body event-time handoff suite uses two anonymous bodies
with opposite exact velocity jumps and zero external impulse. It
retains the compatible contact-time branch, rejects a wrong time,
identifies mass ratio `1`, and refuses absolute masses. A one-body
control identifies a conditional `2` kg mass from a known impulse;
bounded or outer trajectories, insufficient design rank, mismatched candidate
sets and invalid force supports prevent unsupported precision. This
is exact synthetic branch algebra, not observed-body validation.
The event-time mass-anchor extension passes the same independent
`[2,3]` kg body anchor through every branch of a ratio-one event;
the compatible branch bounds both masses to `[2,3]` kg while the
wrong-time branch remains in conflict. An independence-undeclared
anchor leaves absolute mass unbounded, and an unknown body anchor is
rejected. These checks establish branch handoff semantics only, not
calibration lineage or physical event-time coverage.
The finite-time support-hull check gives two compatible one-body
branches mass ranges `[32/21,32/11]` and `[12/7,2]` kg, and confirms
their enclosing hull `[32/21,32/11]` kg without claiming a point
mass. A ratio-one anchored event keeps `[2,3]` kg, a scale-free
branch retains an open zero lower bound and infinite upper bound,
and a phase-unresolved branch withholds a global hull. These are
selected-model interval checks, not timing coverage evidence.
The calibrated modal-mass support suite checks monotone one-mode
interval division, two-mode shared-mass narrowing to a singleton,
disjoint mode conflict, missing stiffness or participation, an
undeclared mode family, an outer singleton with no identifiability
claim, a complete mode alongside an incomplete one, canonical mode
ordering and malformed inputs. These are exact selected-model algebra
tests, not acoustic mass validation on recordings.
The modal independence gate tests that the earlier calibrated results
require both explicit factor-independence declarations. Numeric
stiffness and participation ranges with neither, or only one,
declaration yield no mass support; inconsistent declarations without
corresponding intervals and non-boolean flags are rejected. These
checks prevent a software-level circular inference path but do not
verify calibration provenance.
The body-mode attribution gate withholds a numerically complete,
independently calibrated mode whose ownership is undeclared, while
preserving selected-model results for explicitly attributed modes.
Non-boolean attribution declarations are rejected. These software
checks do not validate physical source association.
The finite modal-alternatives suite keeps an unattributed support-mode
branch from inheriting the body's mass, distinguishes different exact
calibration-family masses, accepts an equal conditional singleton only
across declared complete branches, withholds interval/outer/unselected
families, retains a conflicting branch, and rejects changed frequency
observations or malformed branch lists. This is model-set algebra,
not experimental acoustic attribution.
The dynamic-over-modal-alternatives suite preserves a `[1,3]` kg
dynamic interval in an unattributed support-mode branch while an
attributed body-mode branch narrows to `2` kg. A dynamic singleton
remains invariant across both branches; different body-mode masses
remain model-dependent. It also distinguishes a rejected body-mode
intersection, outer support, dynamic model conflict, missing dynamic
support and malformed channel contracts. These are selected-model
set operations, not validated multimodal measurements.
The uncertain-velocity dynamic/modal handoff tests a `[1,3]` kg
dynamic support from velocity `[1,2]` m/s and force `[2,3]` N s,
its `[2,3]` kg intersection with modal `[2,4]` kg, outer status when
velocity/force joint support is undeclared, propagation through body
and support attribution branches, and an incompatible signed-force
dynamic model conflict. Earlier exact-velocity behavior remains in
the full regression suite.
The dynamic-modal mass triangulation suite intersects `[1,3]` and
`[2,4]` kg into `[2,3]` kg without averaging, rejects disjoint
supports, rejects a modal singleton at an excluded dynamic open
endpoint, withholds singleton identification when either channel or
cross-channel support completeness is undeclared, and refuses
missing independent modal calibration or mismatched body identity.
These are exact conditional set checks, not multimodal empirical
mass accuracy or a posterior calibration study. A separate guard checks that independent evidence lineage
without declared conditional nuisance separability retains outer status,
even for coincident singletons; the finite modal-branch coordinator
propagates this refusal.
Direct fusion controls distinguish dynamic-only, modal-only, and
both-source selected-model conflicts from an unbounded source support
that is merely unavailable.
Modal source tests now require undeclared joint factor dependence to
produce explicit outer singleton or interval support statuses. Fusion
still consumes these as necessary bounds and retains outer status.
Bounded external-impulse and bounded velocity-force tests likewise
distinguish outer singleton and interval projections from complete
joint-support exact sets, including the modal handoff of outer dynamics.
The bounded bias-topology alternatives suite compares feasible
different mass singletons (`2` versus `3/2` kg), equal mass
singletons across different bias assignments, differing angular
inertia singletons, an interval branch, outer-only support, a
conflicting branch, insufficient and resource-limited branches,
permutation, and mismatched observations. These are exact finite
selected-model checks without branch probabilities or coverage.
A targeted resource-semantics case keeps branch feasibility certified
but withholds one mass projection. It verifies that cross-branch mass
consensus reports projection resource exhaustion and does not alter
the independent inertia status.
The seeded bounded-closure analytic oracle adds 120 generated cases:
40 signed one-body force intervals checked against direct mass
division, 40 isolated two-body mass ratios checked against total
momentum, and 40 angular `I/m` ratios checked against an independent
origin-moment formula. Cases vary velocity sign, force width, mass,
lever arm and angular change; every true synthetic value remains in
its exact projected support, with correct endpoint openness and
absolute-scale refusal. This is analytic/synthetic evidence only.
The homogeneous whole-group certificate tests an isolated pair and
multi-event angular closure, scaling of a signed shared bias, anchored
and nonzero-force controls, and a homogeneous system with no positive
body solution. They verify the exact positive-scaling theorem and its
one-way refusal conditions, not physical isolation or experimental
mass identifiability.
The independent component-scale tests verify separate mass gauges for
two disconnected pairs, a mass anchor or nonzero external impulse
breaking only its own component's scale, a shared bias joining those
pairs, and stationary zero-coefficient rows leaving body coordinates
separate. The infeasible homogeneous control emits no positive-scale
family. These are exact structural checks, not empirical calibration.
An analytic nonzero-external-impulse case verifies that translating
centers and external angular impulse to a new origin preserves
mass/inertia and `I/m` solutions. Keeping the old-origin torque with
new-origin centers creates an exact conflict across repeated declared
events. This is algebraic frame-invariance evidence only.
The contact-to-group certificate suite checks exact linear and origin
angular cancellation for a consistent two-body contact, a signed
angular residual from inconsistent lever arms, retained environment
reaction columns, canonical multi-contact permutation, and invalid
center refusal. These are incidence identities, not observed contact
or whole-group isolation validation.
Partial-body contact-rank tests compare full-observation parity with a
three-body chain observed only at the middle or at both endpoints, a
single-observed-body pair, an explicit support contact with one body
missing, an empty observation set, and invalid/permuted body subsets.
They verify that missing rows never become zero-impulse observations or
borrow full-graph conservation equations.
The observed-body left-null extension verifies basis dimension and
annihilation of every contact column for a complete isolated chain,
partial middle-only observation, one complete plus one partial
disconnected component, a contact-free observed body, and an explicit
environment-supported component. The returned equations are not tested
against physical impulse data by this structural suite.
The correlated partial-body extension cross-checks full pair results
against the component closure reference, verifies a partially observed
disconnected graph needs only covariance on its one supported relation,
refuses a middle-only conservation test, withholds missing within-support
cross-covariance, handles exact zero-variance conflict/consistency, and
rejects malformed means, order, and covariance. No joint multi-constraint
probability or real-data calibration is claimed.
The audiovisual timing-gauge reference tests audio-only, visual-only,
delay-only, jointly calibrated, repeated uncalibrated, and split-across-
event calibration cases, plus canonical event order and invalid IDs.
Exact nullspace results prevent microphone onset from being used as
physical contact time or clock calibration without the missing evidence.
They are algebraic tests, not measured synchronization accuracy.
The affine-clock variant tests one, two distinct, and two same-time
propagation calibrations; repeated unknown delays; calibrated and
uncalibrated events; input permutation; and malformed IDs/times. It
checks exact rational rank and event-time clock-map identifiability,
without testing measured drift or acoustic-path accuracy.
The conditional clock GLS reference checks analytic two-event rate and
reference-clock covariance, correlated effective-arrival errors,
three-event residual, near-coincident rate-variance growth, time-origin
and event-order invariance, structural refusal, and invalid/singular
covariance rejection. These tests verify algebra and declared
conditional uncertainty only; they do not validate device clock drift,
visual-time error, propagation calibration, or selected event topology.
The joint audio/path handoff additionally checks independent versus
correlated timing errors, cross-event terms, singular joint covariance
with full-rank difference, event-order permutation, and non-PSD/exact-
zero cross-term rejection. Its covariance algebra is analytically
verified on declared matrices only.
The uncertain-visual-time reference checks rate-scaled variance,
visual/audio and cross-event correlation, the zero-rate algebraic
limit, exact shared-error cancellation, and malformed/non-PSD inputs.
It verifies local covariance algebra, not a clock estimator or
measurement calibration.
The two-event Gaussian ratio reference tests bounded, disjoint
unbounded, all-real, exact point, and empty confidence sets, including
correlated gaps and invalid/indefinite covariance. These are analytic
known-covariance tests, not device timing coverage measurements.
Additive boundary tests verify a one-sided set when the visual gap
equals its critical uncertainty threshold, reversal of both event gaps,
and invariance under a common seconds-to-milliseconds unit change.
A seeded 2,000-draw correlated-Gaussian synthetic check independently
tests whether the known true rate is contained near the declared 95%
frequency under the reference's own known-covariance assumptions.
The joint four-time handoff is checked against independent event errors,
cross-modal covariance, exact common-mode cancellation, event-order
reversal, duplicate IDs, and non-PSD input. It does not estimate the
joint timing covariance from recordings.
An extreme subnormal-variance case checks that two distinct exact
confidence endpoints are refused when both round to one float; a false
point set is not emitted.

## Layer B — synthetic simulation

Simulation provides known latent truth and controlled observation formation. It must separate world generation from estimator code and make generated raw-like observations reproducible.

### Ground-truth world

The reusable simulator should eventually support:

- arbitrary body count, persistent identity, geometry, metric/scale-free scenes;
- position/pose, continuous trajectories, velocity, acceleration, orientation, angular state;
- mass, center of mass, inertia, material/mechanical parameters and acoustic modes;
- environment surfaces/supports and camera/microphone/device state;
- contact times/intervals, participant graph, normal/tangential/angular impulses, friction, restitution, deformation/discrepancy, external forces/impulses;
- sequential and simultaneous events with known partial order;
- camera translation/rotation, perspective, distortion, rolling shutter, exposure, blur, autofocus/zoom/stabilization proxies;
- audio excitation, body/support modes, propagation, room/microphone response, AGC/compression approximations, contamination;
- video/audio/sensor clocks with offsets, drift, jitter, sample loss/reordering;
- sensor bias, drift, saturation, and optional absence.

### Observation degradation

Simulation produces clean latent observations first, then independently versioned degradation stages. This allows a factorial or space-filling design and sensitivity attribution. The estimator never receives latent truth or degradation labels unless the test explicitly models supplied calibration.

Use deterministic fixtures for regression and randomized populations for statistical calibration. Simulator parameters, seeds, code version, and ground truth are stored. Multiple simulators or analytic alternatives are required where using the same equations in generation and inference would create an inverse crime.

### Synthetic objectives

- recovery error and bias for identifiable quantities;
- empirical coverage and interval width;
- recovery of ratios/combinations and refusal of absolute components under known symmetries;
- categorical calibration for identity, participants, order, and model alternatives;
- correct detection of missing/invalid observations and domain violations;
- robustness curves over degradation and body/event count;
- held-out observation prediction;
- comparison of Android and reference implementations.

Passing registered analytic and synthetic requirements can support `SYNTHETICALLY_VERIFIED` only within the simulator envelope and does not establish real-device validity.

## Layer C — stress and adversarial testing

Stress tests explore realistic failures, combinations, and incorrect-model traps rather than only textbook cases.

| Dimension | Required variations/examples | Failure behavior to assess |
|---|---|---|
| Timing | frame rate, irregular intervals, jitter, dropped/duplicated frames, exposure length, audio/IMU offset and drift | biased derivatives/events, false ordering, calibrated widening/refusal |
| Image formation | resolution, compression, lighting/exposure, saturation, defocus/motion blur, distortion, perspective | localization bias, lost geometry, honest quality status |
| Camera | translation, rotation, shake, parallax, zoom/focus, stabilization/crop, rolling shutter | body/camera confounding and background residuals |
| Identity | object counts 0/1/2/>2, crossing, full/partial occlusion, appearance twins, entry/exit, track fragmentation | alternate reconnects retained; identity posterior calibration |
| Distractors | people/hands, shadows, reflections, articulated/nonrigid motion, moving background, tracking artifacts | no forced body/contact assignment |
| Events | no contact, body–environment, glancing, sequential below/above resolution, simultaneous multi-body, uncertain participants | interval/order/participant calibration and correct abstention |
| Mechanics | friction, stick/slip/rolling, rotation, unknown spin, deformation, support forces, drag, external/hidden impulse | no forced conservation or false restitution/friction/mass |
| Geometry | absent/wrong scale, planar/non-planar, monocular depth alternatives, bad intrinsics, contact-normal error | scale/depth identifiability correctly classified |
| Audio content | speech, music, claps, footsteps, doors, environmental noise, overlapping events | transient false-alarm/association and contamination refusal |
| Acoustic path | reverberation, support/floor modes, microphone distance, transfer response, bandwidth, clipping, AGC/compression | mode/source/damping bias and explicit limitations |
| Sensors | absent streams, drift/bias/saturation, batching, axes error, synchronization errors | graceful degradation and calibration/status propagation |
| Cross-channel | shared scale/timing bias, one adversarial channel, contradictory evidence | compatibility rejection and no false-precision fusion |
| Compute | long sessions, many hypotheses/bodies/modes, memory/thermal interruption, cancellation | bounded resources without raw loss or silent mode pruning |

Interactions matter. Test combinations such as rolling shutter plus camera rotation, occlusion at simultaneous impact, speech overlapping ringdown, and shared clock drift plus acoustic propagation—not only one-factor degradations. Use targeted adversarial construction to create visually plausible but dynamically impossible identity links and numerically converged but structurally non-identifiable solutions.

Stress acceptance includes performance curves and failure boundaries, not a single average. Outside the validated envelope the result must downgrade, abstain, or expose `UNVERIFIED`/`KNOWN_INVALID` conditions.

## Layer D — experimental validation

Controlled real recordings use ground truth independent of Framechanics outputs and traceable measurement uncertainty.

### Core experimental families

1. **Capture/timing characterization:** LED/photodiode, audible/electrical loopback, motion rig, or other independently timestamped markers to measure frame exposure/readout, audio latency, sensor clock offset/drift, drops, and device/load variation.
2. **Camera/trajectory geometry:** calibrated targets/rigs and high-speed reference video or motion capture to measure camera motion, scale, depth, rolling shutter, blur, trajectories, and rotations.
3. **Controlled contacts:** independently measured masses/dimensions, known surfaces, instrumented force/impulse where feasible, and high-speed reference observations across isolated, frictional, glancing, body–environment, sequential, and simultaneous configurations.
4. **Acoustic/modal:** instrumented modal tests or calibrated reference accelerometer/microphone, varied contact location, supports, rooms, phone placement, speech/noise/overlap, and repeated impacts; specimens and rooms held out from tuning.
5. **Mass/material integration:** traceable scales, geometry metrology, known anchors, varied mass ratios/material/shape/support, and intentionally non-identifiable negative controls.

The app recording and independent instrument data are synchronized through calibrated markers with uncertainty. Ground truth is not inferred using the same observations/model under test. Protocol deviations, failed trials, and exclusions are recorded; inconvenient failures are not silently removed.

### Generalization and replication

Validation partitions hold out physical specimens/body identities, scenes/supports/rooms, sessions/days, and devices as demanded by the claim. Repeat across multiple target device models/OS/API configurations before claiming a broad mobile envelope. Report within-device and cross-device results. Tuning on one demonstration recording never establishes a claim.

`EXPERIMENTALLY_VALIDATED` applies only when lower required layers and pre-registered held-out experimental criteria pass. It names the operating envelope and ground-truth traceability.

## Metrics

Metrics are selected per claim and all material ones are reported:

- scalar/vector/trajectory bias, absolute/relative error, and robust distribution summaries;
- rotation/geodesic error, event-interval overlap and endpoint error, track/identity metrics that retain uncertainty;
- mass-ratio or absolute-mass error only where the corresponding truth is claimed identifiable;
- modal frequency/damping error and source-association/model-order performance;
- likelihood/proper scoring rules and held-out predictive residuals;
- confidence/credible interval empirical coverage and width/sharpness;
- categorical reliability, log/Brier-type proper scores where calibrated probabilities are emitted;
- false-claim, false-refusal, correct-refusal, and failure-reason rates;
- model-selection confusion and probability assigned to the true/adequate model set;
- sensitivity to priors/calibration/model alternatives;
- runtime, peak memory, energy/thermal behavior, cancellation/recovery, and hypothesis/pruning diagnostics;
- raw-artifact integrity, contract validation, and reproducibility success.

A metric cannot average away scientifically distinct regimes. Results are stratified by degradation, body/event count, device, identifiability truth, and abstention. Ground-truth uncertainty is included in evaluation where non-negligible.

## Uncertainty-calibration tests

For a stated approximately 95% interval procedure and declared trial population:

1. run enough independent held-out trials to estimate coverage with a binomial uncertainty interval narrow enough for the acceptance decision;
2. count whether the ground truth lies within each interval/set using compatible frame/unit/parameterization;
3. report empirical coverage and interval width overall and by pre-registered strata;
4. separately report non-abstained conditional coverage and the frequency/correctness of abstention;
5. test coverage under calibration, identity, order, and model mixtures, not only conditional on the true model being selected;
6. investigate both undercoverage and uninformatively excessive width;
7. do not call a Bayesian credible level frequentist coverage without this empirical test.

For categorical 95% claims, use reliability diagrams/calibration error with uncertainty and proper scores. For `NOT_IDENTIFIABLE`/`INSUFFICIENT_DATA`, construct positive and negative controls to measure whether the distinction is made correctly.

## Validation of identifiability and refusals

The shared theory-first identifiability fixture `testdata/identifiability/reference_cases_v1.json` is consumed by the Kotlin production diagnostic and the independent `simulation/identifiability_reference.py` row-space analysis. It covers continuous rank/null-space behavior only. Passing it supports `ANALYTICALLY_VERIFIED` within that local differentiable envelope; it does not validate nonlinear/global, discrete-topology, physical measurement, or uncertainty-calibration behavior.

The correlated/nonlinear uncertainty fixture `testdata/uncertainty/reference_cases_v1.json` is checked independently by `simulation/uncertainty_reference.py` and by Kotlin production tests. Closed-form cases cover correlated affine propagation and the mean/variance of a squared Gaussian; additional cases cover near-singular versus indefinite covariance and a positive-domain boundary. Seeded Monte Carlo is reproducible and agrees with analytic nonlinear moments within the preregistered deterministic tolerance. Profile tests cover flat gauges, internal finite-grid intervals, disconnected modes, regime changes, and domain boundaries. Adversarial lineage tests verify that component dependencies are admitted, missing joint covariance refuses false independence, cross-covariance changes the propagated ratio uncertainty, and the exact model/Jacobian/gauge/targets are serialized together. This supports analytic/reference software verification only, not calibrated coverage or a physical uncertainty claim.

Covariance-aware identifiability tests compare production with an equivalent explicit Cholesky whitening, verify invariance under an invertible observation transformation, retain informative zero-variance combinations as exact constraints, refuse indefinite covariance, and ensure uninformative covariance-null directions add no rank. Discrete tests cover relative top-1, multiple calibrated modes, degenerate resolution, pruned probability mass, shared dependencies, and authorized versus refused lossy moments.

Camera fixture `testdata/camera/reference_cases_v1.json` and independent `simulation/camera_reference.py` check perspective projection under static, translating, and rotating cameras; row-dependent rolling-shutter exposure intervals; and finite-exposure centroid/blur. Kotlin analytic/adversarial tests additionally cover moving bodies, composed body/camera motion, rotation depth invariance, parallax, the common depth/translation scale gauge, missing timing, nonlinear exposure integration, irregular PTS, unknown calibration/stabilization, module/configuration scope, planar/nonplanar adequacy, sparse/foreground-dominated support, competing explanations, structured residual refusal, and lineage/bypass behavior. This does not validate real camera pose, timing accuracy, localization noise, or harsh-scene performance.

Camera inverse v2 adds production tests for zero motion, pure rotation, metric and relative-depth translation, local model rank loss, known distortion, known/unknown readout, finite blur covariance, irregular/dropped observations, correlated and singular covariance, gross mismatches, sparse/foreground-dominated support, narrow-baseline alternatives, unknown focal/distortion/stabilization, explicit multiple layers/model inadequacy, nonprobabilistic coordination, exact lineage, byte tampering, wrong session/module/configuration/clock/PTS/dependency admission, constructor bypass, and the non-flattening perception handoff. `inverse_adversarial_cases_v2.json` preregisters 30 recovery/refusal classes. The structurally independent Python simulator and tests exercise the raw-like formation/corruption stages and 400 seeded trials per numeric uncertainty regime. Coverage is reported separately for linear, nonlinear-ratio, correlated, outlier-contaminated, and weak-geometry regimes; gauge and discrete-model cases abstain from continuous coverage. These sample counts are regression evidence, not a general calibration or physical-validation claim.

Synthetic/analytic cases deliberately include:

- exact common-scale symmetries for collision masses/unknown impulses;
- acoustic `k/m` or `E/rho` couplings;
- monocular scale and depth alternatives;
- unobservable rotation/symmetric appearance;
- unresolved simultaneous order and individual contact impulse;
- identifiable variants produced by adding a known mass, metric geometry, calibrated impulse, additional view, or adequate timing.

The system must report the correct identifiable combination/status, not merely large error bars. Parameter bounds and informative priors are varied to ensure they do not falsely convert a structural gauge into data identifiability.

## Contract and reproducibility validation

- Round-trip each concrete encoding between Kotlin and reference tooling, preserving integer timestamps, units, frames, missing reasons, unknown extensions, mixtures, and provenance.
- Verify raw digests before/after capture finalization, analysis, export/import, cancellation, and storage-failure recovery.
- Use schema-invalid fixtures for missing units/clock/frame, duplicate/broken IDs, illegal covariance dimensions, mislabeled hypothesis weights, and raw mutation.
- Store benchmark manifests, environment/device versions, seeds/protocols, metrics, and result artifacts locally and make them rerunnable offline.
- Compare production/reference outputs using representation-aware tolerances and test correct agreement on refusals and non-identifiability.

The 2026-12-13 release-correctness checks cover hostile generated session and
execution IDs, safe Unicode as a logical session component, duplicate raw
artifact identities and canonical paths, P6 manifest/directory mismatch,
world-state and event-input observation overwrites, and duplicate angular
body evidence. The active P6 persistence tests passed 5/5 and SessionStore
tests 5/5; the targeted five-class Android run had 90/91 passes before an
outdated fake-media production-route expectation was corrected, and its
16-test coordinator class then passed. A subsequent three-class run passed
26/26, including a forged scientific-run path and self-hashed saved-result
session mismatch. The unrestricted JVM task was stopped after failures in
administrative/campaign suites that require separate setup; it is not a
passing full-suite result. These are host contract tests; the
changed Android bytes have not yet been installed or device validated.

## Gate evidence mapping

| Gate | Required validation focus before exit |
|---|---|
| G1 | Raw integrity, session/clock/missing-data contracts, offline capture, interruption/permission/storage failure on device matrix. |
| G2 | Analytic timing/camera cases plus synthetic and controlled timing/calibration/image-observation studies. |
| G3 | Open-count/occlusion/distractor synthetic stress and controlled identity/trajectory data with calibrated hypotheses. |
| G4 | Event intervals, participants, simultaneous/order negative controls, acoustic false positives. |

Gate 4 software validation is frozen as `framechanics_gate4_event_graph_v1` in `docs/GATE4_VALIDATION_SPEC.md`. Its deterministic shared reference fixture is `testdata/gate4/reference_cases_v1.json`, checked by the separate `simulation/gate4_reference.py` self-test. This is cross-implementation regression/self-consistency evidence, not independent physical truth. Required physical validation is deferred as P4 in `docs/DEFERRED_PHYSICAL_VALIDATION.md`; no Gate 4 physical or experimental status is claimed before that campaign.

The 2026-08-17 cross-gate architecture revision adds Gate 4 schema `2.0.0`, scientific-lineage graph `1.0.0`, typed-evidence artifact `1.0.0`, and late-gate envelope `2.0.0`. Validation includes topology-mixture propagation, evidence admission/scope, dependency reuse, synthetic-as-physical rejection, refusal bypasses A–H, result/graph digest tampering, and absence of any bare-result adapter. These are software architecture/regression checks only and do not upgrade any Gate 3–9 validation status.

The final revision check passed 179 Android JVM tests in 46 suites with no failures, errors, or skips; Gate 4–8 reference self-tests; all 4 Gate 9 campaign-validator tests; both debug APK assemblies; and `lintDebug` with zero errors and 26 existing warnings.
| G5 | Analytic mechanics and degeneracies, synthetic uncertainty/identifiability, controlled high-speed/instrumented contacts. |
| G6 | Modal analytic/synthetic mixtures and controlled device/room/support/contamination studies. |
| G7 | Joint/shared-latent recovery, approximation-versus-reference comparisons, held-out prediction. |
| G8 | Channel compatibility, scale-breaking positive controls, structural negative controls, mass interval coverage. |
| G9 | Full pre-registered held-out experimental matrix and documented operating envelope/limitations. |

Exact measurable exit conditions are in the original development plan (omitted from this publication snapshot; see [DEVELOPMENT_HISTORY.md](DEVELOPMENT_HISTORY.md) for the selected RC9 record). A dependent gate cannot inherit a validation status that the upstream feature did not achieve.

## Gate 1 implemented and physical integration evidence

The Gate 1 local suite exercises manifest round-trip/versioning/unknown fields, explicit permission/sensor/metadata absence, independent clock relations, monotonicity/reversal/gap diagnostics, lifecycle legality, interruption recovery, unique directories, relative-path containment, non-overwrite, atomic manifest-write failure, finalized immutability, SHA-256 detection of changed/truncated/missing/mismatched artifacts, later-authoritative sensor records, and controlled external-to-internal storage fallback. The Android instrumented suite exercises storage/manifest behavior in app-private storage and decodes a retained physical MP4 to verify its actual video track and absence of an audio track.

The mandatory [physical-device procedure](GATE1_DEVICE_VALIDATION.md) was executed on 2026-08-12 using one Samsung SM-N960N/API 29. It demonstrated local simultaneous camera/PCM/IMU capture, runtime metadata/timestamps, permission behavior, interruption/recovery, orientation lock, storage, integrity, and non-overwrite after repair of an IMU summary-merge defect. The retained evidence is private Gate 1 device-evidence archive (omitted from this publication snapshot). This establishes single-device integration behavior only. It does not validate physical measurement accuracy, timing offsets, calibration, uncertainty, or cross-device generalization; device capture subsystems remain `IMPLEMENTED`, not `EXPERIMENTALLY_VALIDATED`.

## Gate 2 validation status — 2026-08-12

The Gate 2 suite adds 22 JVM tests while retaining all 22 Gate 1 tests. It covers schema compatibility, explicit absence/provenance, session admission and path/hash failures, derived/raw separation, video sample timing/flags and unsupported-media failure, strategic sync/general decode selection, Camera2 timestamp/exposure/skew/static metadata and failures, IMU/audio diagnostics without transformation, clock relations without mapping, five association regimes including incomplete Camera2 identity, end-to-end indexing, and retained physical-session evidence. The combined 44-test suite passed with zero failures/errors/skips; both APKs assembled; `lintDebug` passed.

The independent local MP4 parser has three passing tests covering native DTS/PTS/composition order, variable duration, sync samples/timescale, no-video, and truncated media. On retained evidence it reports 406/171 video samples, 90 kHz native timescales, variable intervals, zero PTS reversals/duplicates, and 14/6 sync samples. End-to-end retained tests verify all source hashes before indexing, unchanged complete file-hash maps afterward, correct Camera2/audio/IMU counts, explicit Samsung metadata absences, ambiguous associations, and rejection of interrupted/failed sessions.

The physical test then ran on the Samsung SM-N960N/API 29 and passed 2/2 tests. Android production indexing agreed with the independent reference on track presence, dimensions, 406-sample count, duration, first/last PTS, ordering diagnostics, and all 14 sync identities. Across the full PTS series, Android's 223 exact and 183 minus-1-µs values all equal truncation of the reference's 90 kHz native ticks; the reference convenience field rounds instead. Six strategic decode checks passed after repairing and regression-testing sync-selection precedence. Camera2/audio/IMU counts and explicit metadata absence matched retained evidence, the interrupted session was rejected, all 16 source files were byte-identical before/after, and Camera2-to-MP4 association correctly remained `ASSOCIATION_AMBIGUOUS` / `NOT_IDENTIFIABLE` with no mapping.

This supports `ANALYTICALLY_VERIFIED`/deterministically verified contract behavior and single-device Android production/reference integration. It does not validate timestamp accuracy, exact decode-to-capture correspondence, calibration, synchronization, or cross-device generalization. Gate 2 is `COMPLETE` within the documented Samsung SM-N960N/API 29 observation-indexing envelope; see the retained private Gate 2 report (omitted from this publication snapshot).

## Gate 3 benchmark and current evidence

`framechanics_gate3_anonymous_tracking_v1` was frozen in [GATE3_VALIDATION_SPEC.md](GATE3_VALIDATION_SPEC.md) before algorithm selection. The reusable local generator [gate3_reference.py](../simulation/gate3_reference.py) produces twelve deterministic ground-truth cases and optional PGM rasters; the retained [reference fixture](../testdata/gate3/reference_cases_v1.json) is consumed by Kotlin production/reference parity tests. JVM tests additionally vary contrast, illumination, deterministic image noise, quantization, blur, feature budget, missing frames, variable PTS, crossing, spacing, occlusion, merge, entry/exit, fragmentation, camera pan, and parallax.

The clean single-transition tracker fixture meets median localization error at most 1 pixel, p95 at most 2.5 pixels, link recall at least 0.90, and false-link fraction at most 0.05. Direct controlled identity tests cover admitted candidate counts 0/1/2/3/6 without identifying the complete physical scene count, zero identity switches in supported crossing, unique occlusion with nonshrinking hidden-state intervals, symmetric occlusion with two `NOT_IDENTIFIABLE` explanations, one-body fragmentation count, explicit merge state, lifecycle semantics, relative-score labeling, deterministic pruning, and incorrectly-confident branching protection. The host 90-frame 320-by-180 envelope completes below 10 seconds and reports raster scratch far below 96 MiB.

The complete JVM suite now contains 76 tests in 29 suites with zero failures, errors, or skips; both APK targets assemble and lint reports zero errors. The actual Android production path also passed on a retained 78-frame SM-N960N/API 29 camera-motion clip, with exact Gate 2 PTS/sample association, source hashes unchanged, runtime/memory within the frozen device envelope, and no event/contact/physics output. The final run produced 7,488 feature observations, 1,243 tracklets, 292 motion groups, twelve short body-or-nuisance segment hypotheses, six reconnection candidates, and two global alternatives in 13,695 ms. Process-PSS growth was 17,148,928 bytes and estimated scratch was 2,224,800 bytes.

Hardware-deferred continuation added Gate 4 candidate-event graph, Gate 5 constrained impulse combinations, Gate 6 acoustic observations, Gate 7 shared-body constraints, and Gate 8 mass/material identifiability guards. Their focused and full JVM results are software/analytic evidence only; `docs/DEFERRED_PHYSICAL_VALIDATION.md` remains authoritative for P1–P9 before physical or experimental claims.

The generalized Gate 8 continuation supersedes the legacy channel helper for future product inference. Its preregistered registry has 45 abstract mass, density/geometry, elastic, damping, anisotropy/effective-property, conflict, ambiguity, and shortcut-refusal cases. Production regressions exercise target-null-space projection, component-local anchors, gauge-invariant ratios, disconnected-ratio refusal, correlated/exact covariance, missing-cross-covariance withholding, property manifolds, metric-volume density, boundary/index conditioning, effective-versus-intrinsic damping, strict root/lineage, bypass surfaces, and deterministic resource refusal. The structurally separate standard-library Python reference evaluates the same declared outcomes and a seeded finite uncertainty diagnostic without calling production inference. This is analytic/synthetic software evidence only and does not validate physical mass, density, modulus, material, device runtime, or population coverage.

Final Gate 8 plus initial result-coordinator verification passed 412 JVM tests in 77 suites with zero failures/errors/skips, all 17 standalone reference programs, and all 50 non-recording Python validation tests. Both APKs assembled and lint reported zero errors/26 existing warnings. The independent Gate 8 reference had 45/45 declared outcomes, and its 2,000-system diagnostic reported relative bias `0.0009393` and nominal-95 inclusion `0.9495`; a measured 45-case run took about `0.0201 s` with `88,580` peak traced bytes. These finite host results do not establish device performance, physical accuracy, or calibrated population coverage. No retained recording was inspected and no physical/experimental status changed.

On 2026-08-17, the subsequent Gate 4–8 regression contains 143 JVM tests in 42 suites with zero failures, errors, or skips. The Gate 4 registered 180-frame/32-body host case completed within its 2 s threshold and its deterministic conservative additional-working-set estimate is below 16 MiB. Gates 4–8 use shared versioned JSON reference fixtures: Kotlin production tests and separate local Python self-tests consume the same fixed cases. Those checks are analytic or cross-implementation regression/self-consistency evidence, not statistically independent experimental/reference truth. They also have fixed-seed analytic/synthetic checks for no-contact crossings, scalar/vector scale-symmetric exchanges, exact-bin spectra, repeated shared observations, and linked anchored masses. Gate 5’s vector layer reports only `Δv = J_net/m` and, where directly observed, `Δω = K_net/I`; incomplete vector participant states refuse rather than being reinterpreted as one-body events. Its normal restitution output remains `MODEL_DEPENDENT` and requires a resolved unit normal, candidate contact, regime/rotation flag, and nonzero normal approach/separation. Gate 6 now retains repeatable local-frequency components only across distinct windows and keeps their source/body/contact attribution unresolved, including declared contamination. Gate 7 dependency groups prevent correlated repeated evidence from shrinking uncertainty; held-out group overlap is refused as leakage. Gate 8 retains every channel’s standardized residual/status and dependency group while never averaging channel values into the calibrated anchor. `assembleDebug`, `assembleDebugAndroidTest`, and `lintDebug` also pass; both APKs are present, and lint has zero errors (26 existing warnings). Gate 9 now has a local campaign-manifest template and validator which rejects historical Samsung-evidence reuse, train/held-out leakage, and premature experimental status. This is not a physical/device result: source audio remains uncalibrated, image-space candidate events do not establish contact, shared topology remains conditional, and absolute mass is withheld for every declared unresolved symmetry. Samsung Gate 1/Gate 2 evidence remains unchanged; P1–P9 remain mandatory for any physical or experimental status.

This clip is a perspective desk/cable scene, not the pre-registered uniform-translation synthetic control and not a controlled moving-body experiment. Translation residuals therefore cannot identify whether local coherent motion is parallax, a physical body, or another nuisance. The product conservatively reports body count `0..4` / `NOT_IDENTIFIABLE`, retains body/nuisance alternatives, and reports 70 `GOOD` plus seven `DEGRADED` per-transition translation fits without claiming camera pose. An earlier run exposed that group coherence was incorrectly being converted into body-membership confidence and that a connected segment could contain duplicate same-frame states. Source role scores are now preserved, the lower count requires body support to dominate nuisance support, same-frame branches become one `MERGED_OBSERVATION`, and regression tests cover both defects. This remains integration/smoke evidence only.

Gate 3 remains `IN_PROGRESS` until a new, manually annotated 2+ object Samsung recording containing crossing, temporary occlusion, and modest camera motion is run through the final production build and compared with annotation. Synthetic success and a static/pan phone clip do not substitute for that evidence.

### Superseding deferred-development regression update — 2026-08-17

The current full Android JVM suite contains 151 tests in 44 suites with zero failures, errors, or skips. It includes the versioned late-result envelope, typed Gate 5 scalar/vector, Gate 6, Gate 7, and Gate 8 serialization adapters, and an end-to-end synthetic refusal fixture. Gate 6 additionally has deterministic unrelated-transient and seeded-broadband-noise controls: the transient remains source-unassigned and broadband noise produces no modal claim. Gate 8 now retains typed continuous scalar constraints with body scope, parameter identifier, unit, status, dependency group, and diagnostics; invalid values/units remain `INVALID` and the records do not change mass fusion. The fixture demonstrates that an empty Gate 4 candidate-event product retains a Gate 5 `INSUFFICIENT_DATA` refusal and cannot create a mechanics or mass claim. These are local serialization and regression results only; Samsung evidence is unchanged and P1–P9 remain mandatory before physical or experimental status.

## Generalized Gate 4 analytic/synthetic envelope â€” 2026-08-19

`testdata/gate4_generalized/adversarial_cases_v1.json` preregisters exactly 30 event/world-history cases and the requested event/no-event, interval, participant, cause, count, ordering, ambiguity, inadequacy, nuisance/camera false-event, pruning, runtime, and memory metrics. `simulation/generalized_gate4_reference.py` is structurally independent of the Kotlin production code and keeps physical truth distinct from whether the generated observations identify it. It covers smooth/no-event, projected crossing, near miss, body/environment/hidden/multi-body candidates, sequential and unresolved-order events, prolonged/sliding/rolling/deformation cases, camera/tracking/occlusion/depth artifacts, missing support, finite exposure, rolling shutter, unresolved camera/topology/role, and deliberate model inadequacy.

The deterministic reference reports 30/30 expected categories, identifiable-event recall `1.0`, false-event rate `0.0`, no-event retention `1.0`, event-window coverage `1.0`, maximum reference window width `8,000 us`, participant set/top-K, cause top-K, event-count interval, identifiable ordering, ambiguity retention, and model-inadequacy detection all `1.0`; false-confidence collapse, nuisance/camera false-event rate, and pruning loss are `0.0`. Estimated state is `3,072 bytes` and measured host runtime is far below the preregistered 2 s/16 MiB bounds. These deterministic values are regression invariants, not population calibration or physical validation.

Kotlin coverage includes smooth motion, covariance-normalized change, exposure-aware timing, projected merge without contact, simultaneous three-body/hidden participants, prolonged and cross-event ordering alternatives, model inadequacy, deterministic pruning, irregular/weak timing, singular/semidefinite/highly correlated covariance, forbidden mechanics fields, exact lineage and bypass prevention, conservative Gate 5 handoff, and strict Gate 5 no-mechanics admission. Final verification passed 303 JVM tests in 66 suites, all 12 standalone reference programs, all 21 Python validation tests, both APK assemblies, and lint with zero errors/26 existing warnings. No recording, device, retained evidence, physical tuning, or validation-status promotion is part of this envelope.

## Generalized Gate 5 analytic/synthetic envelope (2026-08-19)

The additive Gate 5 envelope is evaluated with exact-lineage JVM tests and a structurally independent standard-library reference over the 30 preregistered analytic/adversarial cases. It tests conditional isolation, participant/scale/contact refusals, contact-point restitution, friction regime outputs, linear/angular impulse combinations, scale gauges, correlated covariance, model inadequacy, multi-contact/order preservation, dimensional output, tamper resistance, physical-purpose rejection of synthetic/wrong-session evidence, duplicate dependencies, and private result construction. The seeded 1,200-trial ratio study is explicitly finite synthetic diagnostics, not general coverage calibration. No recording, retained evidence, device, or threshold tuning was used; physical P5 remains mandatory and no experimental status changed.

Final verification: 321 JVM tests in 68 suites passed with zero failures/errors/skips; 13 standalone reference programs and 25 Python validation tests passed; debug and Android-test APKs assembled; lint reported zero errors and 26 existing warnings. The independent Gate 5 reference used about 0.058 seconds and 59,392 peak traced bytes on this host. Its finite seeded study reported bias `-0.0004758`, empirical standard deviation `0.0139532`, and empirical 95% fraction `0.9483`; these numbers characterize only that synthetic generator.

The additive generalized Gate 6 profile is local analytic/synthetic software only. Its independent standard-library reference covers the 30 preregistered signal/source/contamination/refusal cases without calling production FFT or inference code. The production JVM suite covers off-bin frequency bounds, component-specific damping and conditional Q, separated and unresolved modes, count ambiguity, transient intervals, clipping/AGC refusal, silence/nonstationarity, repeated dependency retention, audio-clock isolation, exact lineage, twelve bypass classes, deterministic long-PCM resource bounds, strict audiovisual/modal handoffs, and the audiovisual no-association boundary. Physical P6, real harsh-audio accuracy, calibrated uncertainty coverage, and device resource behavior remain deferred.

Final generalized Gate 6 verification passed 340 JVM tests in 70 suites, all 13 standalone reference programs, 29 Python validation tests, both APK assemblies, and lint with zero errors/26 existing warnings. The independent acoustic reference reported 30/30 expected outcomes. Its off-bin maximum absolute error was `0.245266 Hz` and mean bias `-0.081697 Hz` versus `2 Hz` finite-window resolution, with no zero padding. Its seeded 200-trial diagnostic reported bias `0.036549 Hz`, empirical sigma `0.544178 Hz`, and empirical 95% inclusion `0.94`; this is finite synthetic regression evidence, not calibrated coverage. A measured run took `13.709 s` with `346,031` peak traced Python bytes. No physical or experimental status changed.

## Research required before implementation

## Camera-conditioned world-state synthetic envelope — 2026-08-19

The world-state profile is validated only as local analytic/synthetic software. Kotlin tests cover every-camera survival, evidence-versus-body separation, open count including zero, stationary-body/background ambiguity, observed/visible/existing separation, hidden-state covariance growth, projected merge with no contact semantics, camera-model inadequacy, deterministic camera-protecting pruning, five-body resource bounds, insufficient-support refusal, forbidden semantics/physics, complete lineage, caller-identity bypass prevention, and the versioned Gate 4 handoff.

The structurally separate `simulation/worldstate_reference.py` does not call Kotlin or the production camera kernel. It produces abstract timed observations plus separate physical truth for count, identity, visibility, image motion, camera motion, depth layer, and nuisance/artifact status. `testdata/worldstate/adversarial_cases_v1.json` preregisters the required 30 scene outcomes and all requested metrics. Its executable reference case retains both symmetric reconnect topologies: top-1 recall `0.5`, top-K recall `1.0`, ambiguity retention `1.0`, false-confidence collapse `0.0`, body-count interval `[0,3]` covering truth, zero identity switches/false births/false deaths/nuisance false bodies/camera-body attribution errors, localization RMSE about `0.0113 px`, estimated state `5,184 bytes`, and runtime far below the registered 2 s/16 MiB host bounds. These deterministic metrics are reference invariants, not population estimates or probability calibration.

This evidence does not exercise photorealistic image formation, learned appearance, dense flow, masks, full nonrigid geometry, mobile thermal behavior, or real-video generalization. It does not inspect recordings and does not change P3–P9 or any physical/experimental status.

Final regression for this slice passed 281 Android JVM tests in 62 suites with no failures, errors, or skips, including 20 world-state/new-Gate-4-boundary tests. All 11 standalone reference programs and all 17 Python validation tests passed. `assembleDebug`, `assembleDebugAndroidTest`, and `lintDebug` passed; lint reports zero errors and the same 26 warnings present before this slice.

| Exact question | Why it matters | Required source | Decision depending on it |
|---|---|---|---|
| What traceable instruments/protocols can establish sub-frame camera/audio/IMU timing and rolling-shutter ground truth across phones? | Timing error dominates events and derivatives. | Official metrology/device guidance and peer-reviewed timing validation methods, followed by pilot experiments. | G1/G2 experimental rigs and uncertainties. |
| How many independent trials/strata are required to assess interval and categorical calibration at target tolerances? | Small studies cannot support 95% coverage claims. | Primary statistical power/coverage literature and pilot variance estimates. | Pre-registered sample sizes. |
| Which simulators/renderers/contact/acoustic solvers are sufficiently independent of inference models and appropriately licensed? | Inverse crime and licensing can invalidate synthetic evidence. | Official solver documentation, primary validation papers, and license review. | Simulation stack dependencies. |
| Which ground-truth systems can measure simultaneous contact impulse, rotation, and deformation with adequate bandwidth? | Consumer video cannot validate its own hardest contact claims. | Instrument manufacturer metrology specs and primary experimental mechanics methods. | G5/G9 experimental scope. |

## Generalized audiovisual association analytic/synthetic profile

The additive profile is specified in `GATE6_AUDIOVISUAL_VALIDATION_SPEC.md`. Its independent interval/source graph uses 30 preregistered cases with physical truth separated from identifiable truth. Required metrics cover top-1/top-K, null assignments, false association, ambiguity retention/collapse, clock and combined-delay coverage, topology coverage, pruning, runtime, and memory.

The production boundary is tested for typed clock/propagation admission, interval mapping, delay gauges, null/unrelated and many-valued topologies, multiple clocks, deterministic pruning, exact lineage, and fourteen caller-bypass classes. This remains analytic/synthetic evidence only; no recording, device result, real threshold tuning, physical association accuracy, or validation-status promotion is included.

Final verification passed 360 JVM tests in 72 suites with zero failures/errors/skips, all 14 standalone reference programs, and 33 Python validation tests. Both APKs assembled and lint reported zero errors/26 existing warnings. The 30-case association reference reported top-1/top-5/null/ambiguity/clock/combined-delay/topology coverage `1.0`, false-association/missed-null/false-confidence-collapse/pruning-loss `0.0`, about `0.0095 s` runtime, `71,453` peak traced bytes, and maxima of 3 retained edges/8 topologies. These values are finite synthetic diagnostics, not calibrated probabilities, device resource results, or experimental validation. No frozen criterion was weakened or changed.

## Harsh-scene development campaign audit — 2026-08-22

The independent generator/oracle boundary and strict manifest validator were implemented without inspecting recordings or using production inverse code to generate truth. Versioned campaign revisions preserve infrastructure failures through revision `1.5.0`. Its final development execution produced 12/12 passing implemented category/refusal predicates, zero serialized safety counters, exact deterministic output after excluding only execution ID and measured elapsed time, and visible `RESOURCE_LIMITED_NON_FINAL` refusal at the exceeding tier. Full regression passed 424 JVM tests in 79 suites, 63 Python tests, all 19 standalone references, both APK builds, and lint with zero errors/26 existing warnings.

The Phase D scientific audit does not accept the automated held-out-ready flag. Correct top-K survival is checked only as nonempty rather than matched to evaluation-only truth; many declared per-target metrics are not computed; some categories and safety/numerical fields are adapter-supplied; the seven metamorphic rows reuse one aggregate regression result; and resource tiers T0-T2 are contract-accounting rows rather than executed full workloads. The preserved baseline is therefore `DEVELOPMENT_EXECUTED_METRIC_COMPLETENESS_DEFECT`, and held-out execution remains forbidden pending a revision `1.6.0` infrastructure repair and complete development restart. No acceptance criterion, production algorithm, physical status, or experimental status changed. See `HARSH_SCENE_DEVELOPMENT_REPORT.md` and `validation/evidence/harsh_scene/v1_5/development/phase_d_scientific_audit.json`.

Revision `1.6.0` completed that development-only restart and repaired structural metric accounting: 89 registered metrics classify all 1,068 scene/metric pairs; adapter-supplied outcomes were removed; all safety checks are evaluator-derived; oracle-aware survival rejects nonempty wrong branches; seven paired executions and four tier executions exist; and a forced independent repeat was performed. The result is not held-out-ready. Only 2/12 scenes pass, the repeat has 2,275 non-excluded differences, and Phase D finds remaining semantic defects in anonymous-fragment matching, aggregate interval coverage, and several survival/metamorphic comparators. A final integrity audit also records that an initially unredirected regression invocation rewrote the legacy v1.5 first-pass raw-production JSON (`fb78d50d...` recorded original; `8c0ed73a...` current), with no exact archived original available; the v1.5 evaluation/report/audit remain intact. The authoritative status therefore remains `DEVELOPMENT_EXECUTED_METRIC_COMPLETENESS_DEFECT`, with the additional classification `CAMPAIGN_INFRASTRUCTURE_EVIDENCE_INTEGRITY_DEFECT`. Production is unchanged, no held-out artifact exists, and no physical status changed. See `HARSH_SCENE_DEVELOPMENT_REPORT_V1_6.md`, `validation/evidence/harsh_scene/v1_6/development/phase_e_final_integrity_audit.json`, and `validation/evidence/harsh_scene/v1_6/v1_5_artifact_mutation_incident.json`.

## RC1 Nokia product campaign and RC2 near-black correction (2026-12-13)

The authorized RC1 in-place installation on Nokia C300 `[device serial redacted]` preserved the
original installation and all 1,072 pre-install files: the local backup and
post-test device copies matched by SHA-256, with zero missing or changed files.
The app and matching test package were installed without uninstall or storage
clear. The exact receipt is `validation/release/rc1_device_result.json`.

Device instrumentation passed 11 of 11 P8/P12/P22 media fixture tests, 8 of 8
generalized raw-media tests, and 4 of 4 navigation/lifecycle/storage tests.
The preserved-camera replay persisted all 12 currently eligible anonymous
regions, including the previously discarded early region; its test failed only
because it asserted an obsolete exact count of 15. The corrected source now
asserts retention completeness, but a revised test APK has not been installed.

Ordinary UI Record/Submit and system-picker Import/Submit both produced locally
persisted numerical Results and History entries. Force-stop/reopen restored the
latest result after its asynchronous History read. A home/foreground transition
left the imported and new camera results listed in History; recent logcat had
no app fatal exception. The imported rendered fixture
produced pixel-space and acoustic values; it is not independent physical
accuracy evidence. A new 390-frame Camera2 recording produced 12 numerical
measurements and withheld metric motion, contact, impulse, and mass, but visual
inspection and sampled 8-bit luma P99 at most 15 showed a near-black scene
without a discernible moving object. Its two short apparent image-motion
regions are false-positive visual evidence. Analysis completed about 229
seconds after finalization; the highest sampled app PSS was 183,042 KiB. RC1 is
therefore not release ready.

RC2 introduces a narrow sampled near-black refusal in the existing visual
prepass. Its host run passed 55 focused JVM tests, both APK assemblies, and
lint with zero errors. Exposed bright fixtures and a preserved bright camera
recording had sampled P99 values well above the refusal threshold. An offline
16-frame approximation of the screen also classified one near-black clip from
the existing ten-recording development corpus as uninformative (maximum P99
17), while the other nine exceeded the threshold. Visual inspection of that
clip found a near-black frame. This is a development control, not held-out
sensitivity validation or a substitute for Android retriever output. The new
Android replay test copies the dark raw session before analysis and requires no visual
trajectory or `px/s` value. RC2 has not been installed or device validated.
Neither campaign establishes physical-body tracking accuracy or independent
mass accuracy.

### RC2 Nokia device validation

The authorized RC2 app (code 35) and original matching test APK were verified
by SHA-256, package, version, and signing certificate, then installed in place
on Nokia C300 `[device serial redacted]`. The app's first-install time did not change. A full
pre-update backup contained 1,199 files. After all device tests and UI work,
all 1,199 remained present and hash-identical; these include the 1,072 files
previously verified before RC1. P30/P36 rollback APK hashes also matched.

The near-black replay passed 1/1 Android test in 21.004 seconds. It copied
the original capture, verified its video hash, and persisted zero trajectories
and zero pixel velocity measurements. Android sampled 30 decoded frames and
found maximum luma P99 code 18, below the refusal threshold 24. Source-unresolved
acoustic components remained; physical contact, body identity, and mass were
not inferred. A fresh UI Record/Stop/Analyze capture gave the same visual
refusal and completed 14.252 seconds after finalization. This resolves the
specific RC1 false visual-motion claim. It does not validate sensitivity to
dim but usable motion or independent physical accuracy.

Four exposed-recording test classes passed 12/12 in 522.243 seconds: P8
import, P12 conditional relative mass, P22 conditional wall impact, and the
corrected P23 preserved-camera replay. The latter retained 12 of 12 eligible
anonymous regions, 24 pixel-velocity measurements, and no metric/body/contact/
absolute-mass claim. It completed 156.318 seconds after replay session creation,
compared with 158.070 seconds under RC1. The original RC1 dark recording's
228.9-second run decoded up to 360 frames through the P23 fallback; the bright
replay decoded 162 frames and produced 8,875 feature links. The source path
copies 1920x1080 luma and executes 320x180 bidirectional sparse tracking per
frame. These measurements support a bounded computational cost explanation,
not a hang or RC2 performance regression. The 156-second bright analysis is
still a significant usability limitation. A tracking optimization needs
numerical-output parity and physical-admission checks before deployment.

The first raw/capture/lifecycle group passed 13/14. Its sole failure was an
obsolete Gate 2 test assertion requiring every indexed sensor to have samples.
The recorded manifest correctly marks gyroscope `ABSENT` with zero samples,
and the derived observation index retains it with explicit missing evidence;
the accelerometer has 6,155 samples. The assertion was corrected to compare
each index entry with its raw manifest and require missing evidence for absent
sensors. After separate authorization, the corrected test-only APK was
verified and installed in place. The corrected gyroscope regression passed,
the raw/capture/lifecycle group passed 14/14, and the dark/exposed media group
passed 13/13 again. The selected relevant device suite is green; the broader
administrative Android suite is not claimed. The production app APK was not
reinstalled or changed.

UI Import/Analyze produced 48 anonymous trajectories and 440 pixel-unit
measurements from an illuminated rendered fixture in 58.698 seconds. The
Results view showed pixel velocities and uncertainty intervals while
withholding metric motion and absolute mass. Results and History were restored
after force-stop/reopen, Home/foreground, and navigation/back. Recent device
logcat contained no app fatal exception or ANR. Highest observed app PSS was
129,851 KiB after UI import; during the bright replay, 57 periodic samples
reached 93,176 KiB PSS and 170,288 KiB RSS. These are samples, not guaranteed
peaks. The receipt is `validation/release/rc2_device_result.json`.

After the corrected test-package rerun, all 1,199 pre-RC2 files again remained
present and hash-identical. The installed production APK hash remained
`CA76FAC7A88AD68FEE39D32FEAEDAF71BD8421A1A732E0292C19463AE10CC226`,
version code 35, with unchanged first-install time. No new app fatal exception
or ANR appeared in recent logcat. The RC2 functional device-validation
milestone is closed.

No controlled real recording with independent body trajectories, calibrated
scale, or mass ground truth has validated physical accuracy. RC2 remains below
the final release gate despite the dark-refusal correction and functional tests.

### Post-RC2 source-only latency correction

A 60-second `simpleperf` CPU-cycle profile during the unchanged RC2 preserved
bright replay recorded 3,472 samples with none lost. The P12 full-resolution
luma copy and repeated direct-buffer/image-plane access dominate attributable
mid-analysis symbols. A separate 15-second tail profile captured JSON parsing,
so it is not used as the full-run bottleneck. The raw profile reports and exact
percentages are in `validation/performance/rc2_bright_latency_diagnosis.json`.
The profiled replay passed in 170.609 seconds; profiler overhead and run
variation prevent using that time as a new unprofiled baseline.

The source-only change replaces full cropped-luma copy followed by 320x180
downsampling in P12 and P23 with a shared direct sampler at exactly the same
source coordinates. A focused JVM parity test compares byte arrays across
1920x1080 and smaller crops, offsets, row/pixel strides, and direct-buffer
positions. The parity test plus P12 reconstruction, P23 assembler, and sparse
tracker tests passed 23/23. Two local JVM transfer runs measured 3.61x and
4.10x for that transfer only. The changed app
has not been installed. Device-wide latency, persisted-result parity, and
physical accuracy remain unverified for this source revision.

The source revision is packaged as RC3 code 36, SHA-256
`F456A40FC0A71BC824264E137CD3692234FDFB65CECD7B6344CB689217EDCAB9`,
with the same signer as installed RC2. App assembly and lint passed with zero
errors and 64 warnings. Two copied RC2 replay results agreed exactly on all 16
non-session-specific persisted P6 fields, including raw artifact hashes,
measurements, trajectories, refusals, and diagnostics; a deliberate measurement
mutation was detected by `tools/compare_p6_replay_results.py`. A fresh backup
of the current 1,492 phone files under `[local path redacted]` was verified against
device SHA-256 values with zero missing or changed files. RC3 remains uninstalled
pending separate authorization. See `validation/release/rc3_performance_candidate.json`.

## RC3 device validation and external image-region benchmark (2026-12-14)

The user-authorized RC3 app APK (version code 36, SHA-256
`F456A40FC0A71BC824264E137CD3692234FDFB65CECD7B6344CB689217EDCAB9`)
was installed in place on Nokia C300 `[device serial redacted]`. The corrected RC2 test-only
APK remained installed. Selected device tests passed 27/27. The preserved
162-frame bright replay persisted in 81.27 seconds after copied-session
creation, versus 156.318 seconds on RC2. Dark replay and illuminated replay
matched the RC2 scientific payload on all 16 non-session-specific fields;
two manual illuminated imports did the same. The original 1,492 files remained
present and SHA-256-identical after testing. UI Results and History restored
after force-stop. No new app fatal exception or ANR was observed. The device
receipt is `validation/release/rc3_device_result.json`. This closes RC3
functional device validation only; it does not validate physical accuracy.

For real-image reconstruction, `validation/real_object_discovery/davis2017_visual_benchmark_v1.json`
froze three development and three untouched evaluation sequences from the
official DAVIS 2017 480p archive before any production output exposure. The
Android Gate 3 host runner receives only JPEG-derived grayscale frames; the
indexed instance masks are opened by the separate evaluator. No semantic
target, first-frame box, original timestamp, audio, camera calibration, or
physical measurement is supplied. Frozen development body-center coverage is
63/216 on `hockey`, 30/222 on `longboard`, and 50/80 on `hike`, totaling
143/518 visible instance frames. Moving instance-frame coverage is 52/285;
adjacent-frame identity continuation is 36/285. `hike` has no adjacent pairs
meeting the frozen 2-analysis-pixel image-centroid movement rule. These are
strict image-region correspondence measures, not object ontology or physical
trajectory accuracy. The v1 evaluation sequences have not been run through
production or scored; their JPEGs were later decoded only to check archive
equivalence, so they are no longer literally unopened image data.

Stage diagnostics and a held-out-feature/column-holdout affine-flow prototype
are recorded in [ADR-G3-002](adr/ADR-G3-002-REAL-VIDEO-MOTION-MODEL-ALTERNATIVES.md).
The original column-holdout computation was mislabeled "spatial block" in
the frozen v1 result. A separate twelve-cell leave-one-cell-out correction
uses actual two-dimensional image cells; the frozen historical receipt is
preserved rather than rewritten. Corrected median image-prediction errors
(translation/affine, analysis px) are 1.00/1.25 on v1 `hockey` and 3.00/1.65
on v1 `longboard`. Official unsupervised v2 gives 1.00/1.37, 2.91/1.69, and
0.00/0.34 on `hockey`, `longboard`, and near-static `hike`. The zero median is
an image-coordinate fit diagnostic, not a physical precision claim. The
versioned correction is `validation/real_object_discovery/davis_spatial_holdout_correction_v1.json`.
The prototype does not change the installed app or establish a sufficient
reconstruction improvement. Release remains blocked by real-object reliability
and missing controlled physical ground truth.

The app's active P23 fallback already uses robust affine image flow, so a
separately frozen protocol tests its pure feature-to-region core on the same
JPEG-only development sequences. The source refactor shares P23's tracker
configuration and link adaptation between Android and the host runner; no APK
was installed for this work. Eligible P23 region-center coverage is 22/216
`hockey`, 22/222 `longboard`, and 0/80 `hike`, totaling 44/518 visible
instance frames. Moving-frame coverage is 24/285 and adjacent region-identity
continuation is 15/285. Pre-eligibility residual-region centers cover 23/216,
39/222, and 3/80 respectively. These results locate most loss before a
persistent eligible region exists and do not justify relaxing the final filter.
The frozen P23 receipt is
`validation/real_object_discovery/davis2017_p23_development_result_v1.json`.
The v1 external evaluation split has not been scored. P23's synthetic equal frame
spacing and host JPEG luma prohibit claims about decoder timing, numerical
velocity accuracy, or physical-body identity.

**Annotation-policy correction (2026-12-14).** Both frozen v1 DAVIS protocols
used the official *semi-supervised* TrainVal archive. The trackers received no
first-frame prompt, but the evaluator masks reflect targets selected for that
track. The DAVIS download page explicitly distinguishes the unsupervised
TrainVal annotations, despite identical video sequences. The v1 counts remain
valid correspondence diagnostics for those masks, but cannot be interpreted
as official unsupervised object-discovery recall. A separate protocol must
bind the unsupervised annotations before opening them. Neither annotation
policy supplies physical-body or metric-motion truth. Source:
https://davischallenge.org/davis2017/code.html

The separate official unsupervised protocol is frozen at commit `8151dda`:
`validation/real_object_discovery/davis2017_unsupervised_visual_benchmark_v2.json`
and its P23 companion. Archive SHA-256 is
`725BDB1A4C4E20B19C15B0C96971770CDB2CD0E66E4B0B9B81B772D04AA612A3`.
Its development scenes are `hockey`, `longboard`, and `hike`; its new reserved
evaluation scenes are `dancing`, `scooter-black`, and `loading`, selected by
the manifest rule before annotation inspection. The unsupervised archive's
JPEG pixels differ from the semi-supervised archive, so new luma and core
outputs are required. No physical truth is supplied by this protocol.

The v2 development receipt is
`validation/real_object_discovery/davis2017_unsupervised_development_result_v2.json`.
The unchanged Gate 3 core covers 161/598 visible image-region frames and
continues an anonymous ID on 27/291 moving adjacent pairs. The active P23
pure core covers 39/598 and continues on 15/291. Its `longboard` feature
continuation reaches 155/173 moving pairs, but affine-outlier feature support
appears on only 68/173. The new three-video evaluation split has not been
opened. These are algorithmic correspondence diagnostics against official
unsupervised video-object masks, not physical-body or metric-motion accuracy.

A frozen-parameter dense-flow reference passed two deterministic synthetic
controls, then scored only on the v2 development masks. It yielded 13, six,
and three four-frame candidate tracks on `hockey`, `longboard`, and `hike`;
center coverage was 41/216, 8/222, and 37/160 respectively. The `longboard`
flow reference had broad residual mismatch and missed most masks. This
reference is not an Android algorithm change or a physical validation result.
See `validation/real_object_discovery/davis2017_unsupervised_dense_flow_diagnostic_v1.json`.

A separate reference retains anonymous affine flow layers but assigns no
physical roles. It found multiple layers on 57/74 `hockey`, 51/51 `longboard`,
and 5/79 `hike` frame pairs. Five `longboard` pairs reached its three-layer
cap with support remaining unassigned. These numbers diagnose model
complexity; they are not detected body counts.

An external-data suitability audit checked the publicly released IRIS
`parameters.json` at revision `d880e23b` without downloading its videos. The
dataset card lists 240 controlled 4K/60-fps clips and scene parameters, but
the 75 metadata parameter records all carry `std=0` and do not include mass,
contact impulse, event restitution, per-frame body trajectories, or physical
measurement uncertainty. Those zeros describe fixed settings in the card;
they cannot be treated as zero instrument uncertainty. IRIS may support a
future narrowly preregistered scene/trajectory study, but this metadata alone
cannot close Gate 9 or validate RC3 physics. Receipt:
`validation/real_object_discovery/iris_metadata_suitability_v1.json`.

The consolidated post-RC3 scientific release assessment is
`validation/release/post_rc3_scientific_assessment_20261214.json`. RC3's
functional device milestone is closed, but release is blocked by the failed
preserved phone-object continuation, weak external image-region continuation,
missing independently measured physical trajectories/scale/mass for numerical
claims, and remaining analysis latency. The research references above are
source-only; no additional app or test APK was installed.

## Existing-recording P23 stage diagnosis (2026-12-17)

A read-only offline proxy of P23 evidence stages was run on two previously exposed phone recordings, using raw-video hashes and manually authored silhouette-center references. This proxy is not the Android production implementation; parity is not established. In clip 1, checked frames in the motion window have only 1–6 affine residual outliers among 64 features and median global residual 0.225–0.382 px versus a 2.5 px minimum threshold. The proxy yields three fragments, none eligible; its longest contains three observations over 66.645 ms and 6.101 px. In clip 2, one six-observation candidate persists for 399.866 ms and moves 28.1 px, but at frames 74 and 86 its center is approximately 38.8 px and 53.4 px from interpolated independent bottle-silhouette centers, around the cap/hand region. This indicates at least two distinct problems: residual support scarcity/fragmentation and sub-object localization despite persistence. It does not establish the exact production failure stage.

Do not lower residual thresholds globally or treat temporal coherence as physical-body identity. Investigate object-boundary proposals with appearance/shape persistence while keeping scene nuisance alternatives. These clips are development evidence only; sampled exact-frame coverage is not continuous recall, false-positive rate is not estimable, and image-space silhouette tracking does not establish metric velocity, contact, or mass. The full source/result/artifact hashes and limitations are in `validation/real_object_discovery/p23_existing_recording_stage_diagnostic_v1.json`. RC4, RC6, and frozen held-out evidence remain unchanged; no production correction is accepted.
### Production output cross-check

The persisted P6 analysis records were also verified against the raw video hashes. Clip 1's production P23 result contains six anonymous tracks / 43 states and withholds a dominant track because candidates are comparable; exact fixed-frame target-envelope coverage remains 4/15 and center-within-5-px 0/15. Clip 2 contains two tracks / nine states and retains a dominant coherent region, while the fixed-frame reference score is 0/15. The latter is sparse sampling, not continuous recall: persisted trajectory states do not necessarily coincide with each annotated frame. These production outputs support a residual-feature-to-region localization problem: P23 forms regions but they do not consistently represent the whole object and may center on sub-object or nuisance motion. The offline proxy suggests how support fragmentation can arise, but is not production-parity proof. No production correction is accepted.
### Production P23 per-state image localization

A reproducible score now interpolates the independent manual bottle-silhouette center to every P23 production state within the annotated time interval. Raw-video and saved-analysis hashes are checked, and source PTS is mapped to nearest decoded frame. Clip 1 has only 4/43 states inside the reference interval; all four errors are 22.2–39.7 px (mean 31.47, RMSE 32.08), with 39 later states unscored. Clip 2 has 9/9 states inside the interval and mean error 42.28 px (RMSE 42.81, median 44.81, p90 49.70, max 50.76); none are within 10 px. Thus production candidate tracks can persist while their region centers remain far from the independently annotated visible-object center. The ±4 px, single-annotator reference itself is approximate. This is image-space localization evidence only; physical identity/COM, metric velocity, contact, and mass remain unvalidated. Reproduce with `validation/real_object_discovery/score_production_trajectory_reference.py`; full source/per-sample lineage is in `validation/real_object_discovery/p23_existing_recording_stage_diagnostic_v2.json`.
### Frame-difference proposal alternative

An affine-compensated luminance-difference prototype was evaluated on the three predeclared unsupervised DAVIS development sequences, with evaluator masks withheld from candidate generation and untouched evaluation scenes unopened. Uncapped output improved mask-center coverage over P23 (305/598 visible frames, 157/291 moving pairs, 101/291 identity continuations versus 39/598, 25/291, 15/291) but emitted 8,490 frame regions / 1,404 tracks / 984 eligible tracks / 7,569 states. It had 108 multi-candidate instance-frames and 7,114 unmatched states against incomplete labels. A top-64-longest post-hoc cap per sequence reduced output to 2,683 states and ambiguity to 48, but coverage fell to 205/598 and moving-pair identity continuation was 78/291; importantly, the cap did not reduce upstream region generation. Host processing was about 4.40 seconds across these small clips, not Android timing. The alternative is rejected for production. Unmatched annotation counts are not verified false positives; these masks are not physical-body truth. Full per-sequence, artifact-hash, baseline, and cap-sensitivity metrics: `validation/real_object_discovery/frame_difference_proposals_dev_v1.json`.
The same per-state scorer computes adjacent same-ID region-centroid displacement residuals against the derivative of piecewise-linear manual centers: mean 4.68 px/frame for three pairs in clip 1 and 5.14 px/frame for seven pairs in clip 2 (mean image-rate residuals 140 and 154 px/s). This is only a sparse-reference image-space derivative check. Manual annotations are about 0.4 seconds apart with ±4 px center uncertainty, and short feature-region jumps dominate the derivative; it is not independent instantaneous or metric velocity ground truth.
### Learned segmentation feasibility

No model was run or downloaded. The local Python environment has ONNX Runtime but no `torchvision`, and PyTorch fails during native import; no model weight files are present under local build artifacts, and the Android module has no ONNX Runtime dependency. MobileSAM's [official project](https://github.com/ChaoningZhang/MobileSAM) and [Qualcomm model card](https://huggingface.co/qualcomm/MobileSam) describe point/box-prompted segmentation and float encoder/decoder sizes of about 26.6/23.7 MB. Reported NPU performance on newer Snapdragon phones cannot predict Nokia C300 performance. Prompted masks alone do not identify a physical mover or resolve a hand, shadow, reflection, or parallax explanation; automatic grid prompts risk an excessive proposal count. No model download, dependency, device install, or production change is warranted from this evidence. See `validation/real_object_discovery/learned_segmentation_suitability_v1.json`.
### MobileSAM prompt-expansion evaluation

As a follow-up to the feasibility review, pinned Apache-2.0 MobileSAM ONNX encoder/decoder weights were verified and run on the two existing bottle clips. Each P23 production region center served as the positive point prompt; references were not used for prompt generation. All 13 prompts landed inside the manual bottle envelope, but the predicted mask-bounding-box center error worsened versus P23: 31.47→39.65 px (clip 1, n=4) and 42.28→50.95 px (clip 2, n=9). Mean bbox-IoU proxy against the manually marked silhouette envelope was 0.069/0.073 (not pixel mask IoU). Masks often selected texture patches or overly broad regions. A label-informed single-frame probe could center a narrow mask on the label, while multi-point prompts had variable extent; those oracle prompts are not operational evidence. Host CPU image-encoder time was 1.51–1.59 s per unique frame at 1024 square, excluding decode/scoring and without C300 measurement. The correction is practical: MobileSAM does not solve the observed body-extent problem under available production prompts, so it remains rejected. No APK, dependency, or app change. Model [paper](https://arxiv.org/abs/2306.14289), [official project](https://github.com/ChaoningZhang/MobileSAM), and [Qualcomm model card](https://huggingface.co/qualcomm/MobileSam). Full receipt: `validation/real_object_discovery/mobilesam_p23_expansion_dev_v1.json`.