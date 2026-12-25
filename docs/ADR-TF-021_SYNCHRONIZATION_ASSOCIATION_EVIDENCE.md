# ADR-TF-021: Synchronization association is first-class lineage evidence

## Decision

Add `SYNCHRONIZATION_ASSOCIATION` as a typed-evidence and lineage-node kind.

## Rationale

Camera2-to-MP4 correspondence is an inferred association supported by raw timestamps, indexed samples, and clock evidence. Raw timestamps alone do not identify which candidate correspondence was retained. The artifact preserves the complete candidate set, its Gate 2 status/identifiability, relative-score semantics, dependency groups, and ancestry.

## Limits

Artifact identity is provenance, not selection. Candidate IDs, list order, filenames, and hashes must not determine scientific choice. This additive transport contract does not alter frozen camera/world inference or authorize covariance, calibration defaults, or a synchronization map.
