# ADR-TF-020: Explicit recovery-readiness binding

## Decision

Held-out recovery admission is selected only by an explicit readiness-manifest
ID and the caller-supplied SHA-256 of that exact file. A static, auditable
registry maps an ID to one exact path and one freeze builder. The registry does
not scan directories, use timestamps, or provide a mutable `current` alias.

Admission fails closed for an unknown or superseded ID, a missing file, a digest
mismatch, a non-immutable/non-ready manifest, invalid attempt lineage, a
freeze-digest mismatch, or any current frozen-stack mismatch. The binding layer
is content-blind and receives neither observations nor oracle data.

## Consequences

Every future recovery readiness manifest declares its own manifest ID. Its file
digest is deliberately supplied at invocation time, avoiding a self-referential
hash field while retaining an exact, auditable binding. Superseded manifests
remain registered only to produce an explicit rejection.
