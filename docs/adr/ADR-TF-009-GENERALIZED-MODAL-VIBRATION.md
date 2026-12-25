# ADR-TF-009: Generalized modal/vibration candidates precede material and mass inversion

- **Status:** Accepted for bounded analytic/synthetic implementation
- **Date:** 2026-08-21

## Problem

Acoustic peaks and projected oscillations can arise from structural modes, forcing, rigid/camera motion, supports, coupled systems, rooms/devices, nonlinearities, and artifacts. Event association does not establish body ownership. A direct frequency-to-material or frequency-to-mass path would erase these alternatives and violate structural identifiability.

## Decision

Introduce a lineage-bound modal mixture after audiovisual association. Admit three independent typed evidence classes: camera/topology-conditioned visual vibration, partial geometry with explicit scale status, and latent boundary/support alternatives. Generate bounded structural candidates under explicit finite-dimensional or continuum forward families and modality-specific measurement operators. Preserve owner, family, boundary, response, harmonic, count, index, camera/topology, and null alternatives as discrete hypotheses. Preserve correlated continuous uncertainty and named gauges within each branch.

The layer may report structural parameter combinations but cannot report a semantic material, absolute mass, density, modulus, or separately identified stiffness. Its downstream product is a strict constraint handoff for a later global shared-latent system, which must audit dependencies before combining mechanics, geometry, acoustic, and modal evidence.

## Alternatives rejected

- Assign every event-associated component to an event participant: source ownership is not observed.
- Match the closest visual/acoustic frequencies: uncertainty, aliases, harmonics, multiplicity, and coincidence make this non-generative.
- Select one beam/plate/string model from appearance: semantic shape is not adequate geometry/boundary evidence.
- Regularize stiffness and mass to a unique solution: regularization does not remove the `K/M` gauge.
- Delay all modal contracts until physical data: that would leave an unsafe downstream boundary and make later evidence tuning likely.

## Limitations and required validation

This version is local, low-order, and interval based. It does not solve full continuum inverse problems, nonlinear system identification, calibrated owner probabilities, dense phase-based motion extraction, or physical device validation. The independent analytic/synthetic suite must verify gauges, ambiguity retention, measurement effects, lineage/bypass refusal, and resource bounds before the software envelope freezes.
