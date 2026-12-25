# ADR-TF-022: Separated-event force windows and clock units

## Problem

Repeated-event mass closure can combine several pre/post velocity jumps
under one persistent body mass. Strict ordering of nominal contact
markers does not ensure that finite interactions are disjoint, that
velocity samples belong to the intended motion phase, or that jumps
from different clock domains have the same physical units.

## Alternatives

1. Treat every P205/P213 affine intersection as an instantaneous
   physical contact and use marker order alone. This can mix force
   histories and contaminated velocity samples.
2. Reject every finite-duration interaction and every cross-clock
   event. This preserves a narrow valid subset but discards cases
   with declared bounded force windows and clock calibration.
3. Admit bounded full-force windows and calibrated clocks, while
   retaining outer support and explicit withholding when phase or
   timing separation cannot be established.

## Decision

Use alternative 3 in the local Python reference. Each event declares
either an instantaneous impulse model or a complete force-time support
interval inside its observation-free search window. A finite window
must contain the pre/post affine intersection support. For finite
interactions that intersection is an effective marker, not a claimed
contact onset. The full force windows must be strictly disjoint after
declared clock mapping.

For every pair of events sharing a body, all earlier post samples must
end before the later full force window begins, and all later pre
samples must begin after the earlier window ends. Sample timestamp
intervals receive the same outer clock mapping as event supports.

Before SI impulse balance, a jump measured in metres per local second
is divided by the positive affine clock rate to the physical reference
second. For rate interval `[r_lo,r_hi]` and local jump interval
`[j_lo,j_hi]`, the corrected outer interval is the minimum and maximum
of the four endpoint quotients `j/r`. A clock offset does not change
velocity magnitude. Named external-impulse biases and independent
mass anchors remain separate selected-model inputs.

## Rationale

Net impulse balance applies across a finite interaction when the
pre/post velocities are measured outside its force window. Strict
interval inequalities make event and sample ordering sound under
bounded clock uncertainty. Endpoint quotient hulls preserve all
values allowed by positive rate and local jump bounds without choosing
a rate midpoint. Reusing the P191 whole-group closure keeps one mass
latent per persistent anonymous body across events.

## Assumptions and limitations

The reference clock's seconds must be explicitly declared physical
SI seconds for nonzero/unknown external impulse and named-bias mass
closure in kilograms. Without that declaration, a separate
pseudo-mass solve may retain only informative ratios `p_i/p_j=m_i/m_j`
with `p=m/s` and no kg anchors in its equations.
An independent kg anchor may be propagated only after the ratio
solve, with outer interval arithmetic and explicit conflict checks.
The pseudo-mass equations themselves remain unanchored in kg. For
exact zero external impulse with no named bias, the
unknown common time conversion cancels; ratios and independently
anchored masses can be projected in a separate scale-free branch.
Event sample
timestamps share their declared event clock domain. A declared finite
window covers the entire force history attributed to that event, and
complete isolated groups exclude hidden participants under the
selected model. These declarations are not experimentally validated.

The finite model admits only cases whose pre/post affine intersection
lies inside the force window. It is not a general finite-contact
estimator. Uncertain rates, jumps, force windows, identity, and source
dependence are retained as outer support; a feasible outer mass point
is not an identified physical mass or calibrated posterior. A hidden
force between sampled phases remains outside this certificate.

## Required validation

Analytic and deterministic synthetic controls must cover separated
and overlapping finite windows, sample-phase contamination, exact
and interval timestamps, calibrated offset and affine rate maps,
negative velocity jumps, and time reparameterization invariance.
Current reference tests cover these selected-model cases; controlled
physical duration, clock, impulse, and mass coverage remain UNVERIFIED.
