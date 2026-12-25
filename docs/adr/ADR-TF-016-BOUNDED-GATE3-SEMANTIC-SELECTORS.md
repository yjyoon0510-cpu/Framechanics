# ADR-TF-016 — Bounded exact Gate 3 semantic selectors

## Problem and trace

Gate 3 semantic-coverage selection formerly represented a role choice by
concatenating the complete semantic string for every selected body and nuisance
body. Topology and world selectors embedded those strings again. At R1 of the
preserved 11-input resource adapter, repeated `bodyScientificKey` and
`roleChoiceScientificKey` `joinToString` calls exhausted the heap after M01–M07
and R0 had completed. This is repeated-tree serialization: local body state is
linear, each role choice serializes a body set, and many intermediate choices
rebuild that same serialized subtree; it is not a scientific admission or cap
defect.

## Three separate concepts

1. **Scientific semantics** are the complete local observation, body,
   association, reconnection, role, topology, and world fields that decide
   exact duplicate equivalence.
2. **Selector representation** is a bounded, deterministic Merkle-like
   fingerprint plus local semantic nodes used to enumerate, order, and prune.
   It must never redefine equivalence.
3. **Raw provenance** (fragment/body/topology IDs and source references) remains
   available for lineage and lookup but is excluded from scientific ordering and
   cannot be a selector tie-breaker.

## Decision

Each local selector node has a domain tag, bounded local semantic tokens, and
fixed-width fingerprints of its relevant children. Unordered children are
ordered by an exact semantic comparator. The selector fingerprint is produced
by streaming canonical tokens into SHA-256; no selector recursively concatenates
all child semantics.

Digest equality is never scientific equality. For every comparison, including a
test-forced fingerprint collision, Gate 3 streams the historic canonical
semantic character sequence for both nodes and compares it lexicographically
without constructing either complete string. Equal streams are exact semantic
duplicates; the first differing character determines deterministic order.

The historic canonical character sequence is retained solely as a lazy,
bounded-memory comparison protocol for manageable-equivalence compatibility.
It is not stored in a selector node. Existing provenance continues to record a
digest of that same semantic stream, so scientific output and pruning semantics
are unchanged.

## Scope and asymptotics

Fragment, body, link/reconnection, role choice, topology, world, union-root,
and pruning-class selectors use local tokens plus fixed-width child fingerprints.
Immutable body selectors may be cached for lookup reuse; cache lookup IDs are
not semantic inputs or ordering keys. Selector storage is O(local fields +
child fingerprints), rather than the repeated recursive serialized-tree size.
Exact collision comparison uses only iterator/chunk state proportional to local
token emission, not the total recursive serialization length.

## Required guards

- No truncation, count-only representation, sampled children, Java `hashCode`,
  UUID, insertion order, or raw ID ordering.
- Exact duplicate collapse remains exact, including forced digest collisions.
- Distinct symmetric identity alternatives remain retained and
  `NOT_IDENTIFIABLE`; deterministic storage order is not identity certainty.
- Resource caps, coverage classes, explicit `RESOURCE_LIMITED`, and lineage
  provenance remain unchanged in meaning.
