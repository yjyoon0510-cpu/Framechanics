# ADR-G3-G8-002: Deterministic scientific lineage separated from execution telemetry

- Status: preregistered production correction; implementation and validation pending
- Date: 2026-08-25
- Scope: scientific lineage identity and execution metadata from Gate 3 through Gate 8
- Trigger evidence: frozen harsh-scene v1.7 DEVELOPMENT repeat

## Problem

The version-1.0 lineage graph protects exact payload bytes, but several derived result payloads include measured runtime. Root node IDs are hashes of those payloads, so runtime changes alter node IDs, downstream source digests, and derivation digests. The frozen v1.7 repeat classified 1,852 differences as `LINEAGE_DESIGN_DEFECT`. This is a generalized provenance defect: identical scientific inputs and outputs do not have stable scientific identities.

Exact payload integrity and execution telemetry remain valuable. Deleting runtime measurements or broadly ignoring lineage/digest fields would lose evidence rather than repair the architecture.

## Preregistered decision

Introduce `org.framechanics.scientific_lineage_graph` version `1.1.0` additively.

Each version-1.1 node retains:

- the exact canonical serialized payload and its exact SHA-256 integrity digest;
- a canonical scientific payload with execution UUIDs, wall-clock timestamps, elapsed/runtime telemetry, and exact/cache digests excluded;
- a deterministic canonical scientific-payload digest;
- deterministically ordered parent, calibration, dependency, body, event, and assumption fields;
- a scientific derivation digest based on schema/algorithm versions, scientific payload digest, semantic node ID, and ordered ancestry.

Derived semantic IDs use the canonical scientific payload rather than exact execution bytes. Volatile execution UUID, created-at time, elapsed runtime, and optional process/device telemetry live in graph-level `ExecutionRecord` entries. Execution records are integrity-preserved reporting metadata but are not inputs to node identity or scientific derivation.

Version-1.0 graphs remain decodable and are validated with their historical digest rule. No historical artifact is rewritten or promoted to version 1.1.

## Bounded implementation

This correction may change lineage contracts/codecs, generalized stage serialization of runtime, derived-root ID construction, and lineage tests. It must not change inference equations, thresholds, retained hypotheses, uncertainty, identifiability, refusal behavior, or frozen campaign criteria.

Runtime values already measured inside each stage will be retained in an execution record. Scientific product serialization may retain deterministic resource counts/limits/estimated bytes, but elapsed runtime must not remain inside the canonical scientific product.

## Required validation

- Different runtimes/execution UUIDs produce identical scientific node IDs and scientific derivation digests.
- Exact payload mutation still fails integrity validation.
- Scientific payload, ancestry, algorithm version, dependency, or assumption mutation changes the scientific derivation digest.
- Parent/dependency serialization is deterministic under input reordering.
- Version-1.0 graph decode/validation remains supported.
- Anonymous-label and gauge metamorphic semantics are not weakened.
- Frozen v1.7 outputs remain unchanged.
- Strict identical-input DEVELOPMENT repeats contain no scientific or lineage-design differences after evaluator attribution of execution-only records.

Physical validation remains deferred. This decision establishes reproducible software provenance only.
