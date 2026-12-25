# ADR-TF-017 — Partition-neutral serialized-adapter admission

## Problem

The first held-out execution attempt was preserved as
`HELD_OUT_IMPLEMENTATION_FAILURE_INCOMPLETE`. Admission verification and an
exposure record succeeded, but the serialized adapter rejected the first input
before inference because it asserted `partition == "development"` and always
serialized `partition: "development"`. No held-out scientific product,
evaluator result, or oracle access occurred.

## Decision

The adapter admits exactly the explicit evaluation-partition set
`{development, held_out}`. It requires a non-empty, single partition label
across a batch, preserves that admitted label in the output provenance, and
rejects every other value explicitly. It does not relabel observations.

Partition is read only at the adapter boundary. The scientific execution
function accepts only an observation and its integrity digest; it does not
receive a partition argument and contains no partition-dependent branch. A
partition-label metamorphic test compares the normalized scientific projection
and its digest, while treating raw input hashes and top-level partition labels
as provenance rather than scientific state.

## Oracle and evaluator boundary

The production adapter continues to reject recursively supplied oracle/hidden
keys, exposes `oracle_paths_accessed: false`, and produces no pass/fail or
expected-result field. Oracle files remain evaluator-only and are not an input
to adapter admission or inference. The DEVELOPMENT freeze harness remains
DEVELOPMENT-only; allowing a label at the adapter boundary does not authorize
this session to execute held-out data.

## Required validation

Use only DEVELOPMENT or synthetic fixture content to prove allowed-label
equivalence, distinct provenance, unknown-label refusal, oracle boundary,
strict determinism, safety/integrity, existing metamorphic/resource behavior,
and complete affected build/reference checks. Record a new additive freeze
after this adapter change; no prior readiness manifest is reused.
