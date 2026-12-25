# ADR-G4-001: Candidate event hypergraph before mechanics

- Status: accepted for software/reference implementation; physical validation deferred
- Date: 2026-08-17
- Scope: Gate 4 only

## Problem

Gate 3 emits anonymous image-space body hypotheses, visibility states, and delayed identity alternatives. Gate 4 needs interaction structure without silently converting projected crossings, overlap, or tracking artifacts into collisions.

## Decision

Use a time-localized, versioned candidate event hypergraph. An event owns a PTS interval, observation/body-state evidence, participant-set alternatives, relative-score candidate causes, optional contact hypotheses, partial-order alternatives, diagnostics, and independent identifiability/validation status. Candidate causes include no physical contact, occlusion/tracking artifact, camera-model error, external/common cause, body-environment contact, body-body contact, and joint multi-body contact.

The initial production detector is intentionally conservative and image-space only. It proposes intervals from observed state discontinuity, visibility transitions, and temporally clustered changes. Projected geometry can create a *no-contact near-pass* alternative but cannot on its own favor a physical contact. No mechanics parameter, contact normal, impulse, mass, restitution, friction, or acoustic conclusion is emitted.

## Alternatives rejected

Hard-coded collision-type classifiers and exact-frame collision detection were rejected because they require unproved contact/time/geometry evidence. A general mechanics solver was deferred to Gate 5 because it would turn event hypotheses into unjustified parameter estimates. A fully calibrated probabilistic event tracker was deferred: Gate 3 scores are relative, not likelihood-calibrated.

## Consequences

The graph can remain empty or ambiguous. It preserves multi-body and unresolved-order alternatives, and passes identity ambiguity forward. The detector is not a contact detector; physical validation and calibrated participant/event probabilities remain deferred in P4. Gate 5 may consume only the candidate structure and must independently test model identifiability.
