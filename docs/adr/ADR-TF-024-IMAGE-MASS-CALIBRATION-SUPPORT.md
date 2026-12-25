# ADR-TF-024: Joint calibration support for image-derived mass

## Problem

Calibrated impulse combined with image-space velocity can constrain
effective inertia `q=s*m` when `s` is metres per pixel. If velocity is
timed on a camera clock, the constrained combination is `q=m*s/r`,
where `r` is physical seconds per camera-clock second. Independently
supplied marginal intervals for `q`, `s`, and `r` do not by themselves
show that every endpoint combination is jointly feasible. A degenerate
numeric calibration interval also does not establish that its value was
independently admitted as a physical measurement.

## Alternatives

1. Divide or multiply marginal endpoints and call the resulting kg
   interval exact whenever a scale or clock calibration is supplied.
   This confuses a necessary outer bound with complete joint support.
2. Withhold all kg information until a full joint camera/contact model
   is implemented. This loses valid necessary bounds and conflicts.
3. Preserve outer endpoint bounds, require independent calibration
   admission, and distinguish complete joint calibration support from
   marginal provenance. Admit a point calibration without an additional
   joint-support declaration only after independent calibration is
   declared.

## Decision

Use alternative 3 in the local one-scale, spatiotemporal, and interval
image-motion references. The exact one-scale reference projects
`m=q/s`; the spatiotemporal reference projects `m=q*r/s`. A conditional
bounded kg set requires independently admitted calibration and
complete joint support of the effective inertia and calibration
variables. Independently admitted point scale, or point scale and
clock rate, makes the corresponding dependence condition irrelevant.
The interval image-motion reference also requires complete joint
velocity/force support for its effective-inertia set.

Absent these declarations, the endpoint arithmetic is retained as an
outer bound and any singleton remains an outer singleton. A missing
scale or clock rate withholds kg mass. No optimizer output or neural
prediction substitutes for a calibration.

## Rationale

For positive intervals, `q/s` and `q*r/s` are monotone in each factor,
so endpoint arithmetic contains all combinations allowed by the
marginals. It need not equal the projection of an unknown correlated
joint support. A point-valued independently admitted calibration
cannot vary with `q`, so it does not require a Cartesian cross-factor
declaration. A point number without calibration admission has no
measurement provenance sufficient for a conditional physical mass.

## Assumptions and limitations

The declarations are caller-supplied and not established by these
references. They do not establish correct body identity, contact
participants, camera geometry, physical clock rate, or impulse
calibration. The references provide exact rational set arithmetic
under selected models, not posterior coverage or experimental mass
accuracy. Nonuniform perspective or depth breaks the common-scale
model and withholds kg results.

## Required validation

Analytic controls must distinguish independent-only interval
calibration, complete joint support, independently admitted point
calibration, unadmitted point values, missing scale/rate, and source
model conflict. Current Python tests cover those selected-model
branches. Controlled measurements of spatial scale, clock rate,
impulse, and mass remain necessary for experimental validation.
