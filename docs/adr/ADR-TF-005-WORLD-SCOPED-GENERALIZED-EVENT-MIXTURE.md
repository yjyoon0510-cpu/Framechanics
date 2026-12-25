# ADR-TF-005: World-scoped generalized event/cause mixture

- Status: accepted for the bounded analytic/synthetic software envelope
- Date: 2026-08-19
- Physical validation status: unchanged; no physical or experimental claim

## Problem

The legacy Gate 4 candidate graph starts from one Gate 3 product. The theory-first world-state layer instead retains competing camera, identity-topology, count, body/nuisance, visibility, depth, and model-adequacy hypotheses. Flattening that mixture before event inference would make an upstream choice using downstream residuals and could turn projected overlap, track loss, or camera error into a false physical event.

## Alternatives considered

1. Select the highest-scoring world hypothesis and run the legacy event graph. Rejected because scores are relative rather than calibrated probabilities and because it destroys identifiable alternatives.
2. Treat every velocity discontinuity or projected overlap as an event. Rejected because those are observations with camera, identity, visibility, depth, nuisance, and no-event explanations.
3. Fit a full Bayesian switching dynamical/contact model now. Deferred because no calibrated generative noise/prior model or Gate 5 contact evidence exists, and a large dependency is not justified for the bounded local envelope.
4. Build a covariance-normalized, world-scoped change/evidence layer that retains event/no-event and competing causes, then hand a strictly unresolved mixture to Gate 5. Selected.

## Decision

`org.framechanics.generalized_event_cause_mixture` version `1.0.0` consumes only the exact lineage-bound `WorldStateEventInput`. For each retained world hypothesis it evaluates irregular-PTS conditional velocity changes using the admitted joint localization covariance, retains visibility/merge/split and model-inadequacy evidence, and clusters overlapping interval-censored evidence without manufacturing an exact event time. Exposure duration and rolling-shutter skew widen the interval where available.

Every candidate interval retains `NO_EVENT`; projected merge/split produces only visibility/tracking/camera/depth alternatives. Normalized motion change may introduce body-body, body-environment, multi-body, hidden/external, support, prolonged, deformation, or unresolved-cause alternatives, but none is established as physical contact. Relative scores remain explicitly nonprobabilistic. Deterministic bounds record every pruned event hypothesis while every upstream world mixture remains represented.

The lineage chain is world-state hypothesis -> change evidence -> event/cause hypothesis -> generalized event mixture. The event-to-mechanics handoff preserves participant completeness, isolation, additional-interaction, support, duration, pre/post support, scale, geometry, camera, topology, uncertainty, and lineage status. The first Gate 5 admission step validates this exact boundary and refuses mechanics because the current generalized events establish neither complete participants, isolation, metric scale, nor interaction geometry.

## Correctness repairs to frozen upstream contracts

The frozen world-state inference decisions were not changed. Its serialization now forwards the already-admitted timing reference, rolling-shutter state, and exposure/blur state required by Gate 4. Generalized event lineage roots use topology-scoped anonymous participant IDs rather than internal segment IDs. Mechanics handoff completeness is the conservative union over participant alternatives rather than the most optimistic alternative.

## Assumptions and limitations

- The current statistic compares admitted conditional image-velocity states with the full cross-observation covariance. It is a bounded local change-point diagnostic, not physical acceleration or a posterior event probability.
- The world-state contract supplies image-domain rather than metric trajectory states; metric mechanics remain inadmissible.
- No calibrated prior, contact geometry, physical isolation, audio association, force, impulse, mass, restitution, friction, or material information is introduced.
- Synthetic/reference agreement does not establish real-video behavior, population calibration, or physical validity.

## Required validation

Maintain the independent 30-case generalized event manifest and reference generator, including no-event, near-pass, artifact, hidden participant, multi-event, prolonged, timing, inadequacy, pruning, numerical-conditioning, runtime, and memory checks. Require Kotlin analytic/adversarial tests, exact-lineage/bypass tests, complete JVM regression, all reference/Python checks, both APK assemblies, and lint before freezing this software envelope. P4 physical validation remains separately deferred and cannot be inferred from these results.
