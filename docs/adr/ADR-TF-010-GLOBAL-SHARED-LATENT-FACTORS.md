# ADR-TF-010: Global inference uses topology-conditional shared latents and lineage-bound factors

- **Status:** Accepted for bounded analytic/synthetic implementation
- **Date:** 2026-08-21

## Problem

Mechanics, modal, geometry, boundary, and calibration paths can constrain the same body property while sharing raw observations, camera states, clocks, identities, and preprocessing. Combining subsystem estimates after the fact can duplicate evidence, erase gauges, collapse discrete alternatives, and create false absolute mass or material certainty.

## Decision

Introduce a Gate 7 factor-hypothesis layer. A versioned registry provides one latent ID per physical quantity, owner, and admitted identity topology. Only verified adapters over exact upstream lineage products may emit typed factors. Each global hypothesis is a compatibility-valid combination of unresolved upstream alternatives with a complete factor/dependency graph. Correlated rows are jointly whitened; singular covariance directions remain exact constraints without jitter. Rank, nullspace, gauges, connected components, identifiable combinations, conflicts, and conditional uncertainty are computed on the full compatible system.

Anchors are admitted measurement/calibration factors, never caller constants. Priors, bounds, and regularization are recorded separately and cannot change structural rank. Gate 7 exposes symbolic/conditional latent constraints and identifiability, not polished mass or material results. Its downstream handoff is the sole input to Gate 8 mass/material inference.

## Alternatives rejected

- Average event-wise mass ratios or modal estimates: ignores shared latents and dependencies.
- Select one identity/model branch first: hides topology uncertainty and permits backward leakage.
- Add small covariance jitter: destroys exact constraints and changes scientific meaning.
- Use priors or plausible bounds as anchors: manufactures identifiability.
- Build one monolithic posterior with multiplied upstream scores: relative scores are not calibrated probabilities.

## Limitations and required validation

The first implementation is a bounded small-system log-linear/locally linear factor engine. It does not establish global nonlinear uniqueness, calibrated model probabilities, real-device covariance calibration, full continuum inversion, or physical mass/material accuracy. Independent analytic cases, bypass tests, false-confidence cases, lineage integrity, and resource bounds are required before the software envelope freezes.

