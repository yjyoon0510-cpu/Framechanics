# ADR-TF-015 — Streaming scientific-lineage digest

## Problem

Large, bounded Gate 3 world-state products retain their exact producer JSON for
handoff integrity. The previous lineage identity path then materialized an
additional whole canonical-scientific JSON string in `semanticId`, and the node
factory materialized it again to store a derived duplicate. Under the frozen
resource campaign this caused an out-of-memory failure after valid inference,
while the adapter was constructing its lineage product.

## Frozen digest invariant

For every valid lineage payload `P`, the streaming implementation must produce
exactly the historic scientific digest:

```
SHA-256(UTF-8(ScientificCanonicalJson.scientific(P)))
```

`ScientificCanonicalJson.scientific(P)` means the existing contract, without
exception: object keys are first inserted in Kotlin natural string sort order
into the same `org.json` object representation and then emitted in that
representation's deterministic internal-map iteration order; the established
execution/digest keys are omitted only under the established scientific rules;
arrays retain their original index order; and scalar tokens use the same
`org.json` JSON spelling and escaping. The exact producer payload
and its SHA-256 remain the handoff artifact. This decision changes allocation
strategy only; it does not change scientific fields, omission rules, ordering,
schema versions, lineage derivation semantics, or acceptance criteria.

## Decision

Add a canonical-scientific digest writer that traverses a parsed `JSONObject`
and writes the contract's canonical token sequence directly into an incremental
SHA-256 sink using explicit UTF-8. It must never create a complete canonical
scientific JSON string or byte array. Unknown scalar representations fail
explicitly; there is no truncation, lossy encoding, alternate serialization, or
fallback hash path.

The traversal also recognizes `Collection` and `Map` values because the
historic `org.json` serializer emits them respectively as JSON arrays and JSON
objects. They are canonical containers, not unsupported scalars.

The initial correction applies this path to the root semantic ID, where the
known OOM occurs. The retained exact payload remains authoritative. If a
subsequent allocation trace shows a remaining derived canonical-payload copy is
the next bounded-resource failure, its storage may be replaced only by the
same streaming digest plus explicit reproducibility validation; it must not be
removed silently or reconstructed with changed semantics.

## Required validation

1. Historic materialized canonical digest and streaming digest are exactly
   equal for representative nested scalars, maps, lists, omitted fields,
   Unicode/escaping, and numeric tokens.
2. Permuting object insertion order leaves the digest unchanged; array order
   remains significant.
3. The existing lineage determinism and validator tests remain green.
4. The Gate 3 world-state and preserved 11-input adapter regression establish
   that the resource correction does not create an OOM or change scientific
   products. A remaining allocation failure must be profiled before further
   changes.

## Non-goals

This is not a change to anonymous-body selection, pruning, physical inference,
the frozen evaluator, campaign inputs, held-out policy, or any real-media
processing. Held-out synthetic artifacts remain locked.
