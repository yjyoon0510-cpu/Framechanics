# ADR-G3-G8-001: Integrity-bound cross-gate scientific lineage

- Status: accepted for software architecture; physical validation remains deferred
- Date: 2026-08-17
- Scope: Gate 3 topology output through Gate 8 result admission

## Problem

The version-1 late-gate envelope authenticated a Gate 4 product and serialized an already-computed result beside its digest. It did not prove that the result was computed from that product, its surviving identity topology, exact observations, calibration artifacts, clock relation, contact/isolation evidence, or dependency groups. Bare Gate 5–8 constructors could therefore create syntactically valid values that bypassed an upstream refusal.

## Decision

Use `org.framechanics.scientific_lineage_graph` version `1.0.0` and `org.framechanics.late_gate_envelope` version `2.0.0`. Gate 4 schema `2.0.0` carries every retained Gate 3 identity topology, topology-local persistent-body mapping, supporting observations, relative weight semantics, pruning provenance, dependency groups, and topology-specific event participants. No highest-score topology becomes truth.

Metric scale, camera calibration, clock relation, absolute-mass anchor, contact/isolation, metric kinematics, and PCM inputs enter the accepted pathway only as admitted `org.framechanics.typed_scientific_evidence` artifacts whose exact local bytes are hashed and whose session/camera/body/event/unit/frame/clock/dependency scope is checked. Synthetic artifacts are explicitly `SYNTHETIC_TEST` and are rejected for `PHYSICAL_INFERENCE`.

The lineage executor reconstructs the narrow Gate 5–8 computation from admitted evidence. Each result node records producing gate/algorithm/version, exact source nodes, body/event scope, unit/frame/clock, calibration and dependency references, assumptions, identifiability, validation status, canonical payload digest, and derivation digest. Only the executor’s non-publicly-constructible bound result can enter the adapter. Envelope decoding revalidates the graph, source digest, result payload, and derivation digest.

Gate 6 outputs remain unassociated acoustic-component observations. The lineage vocabulary can represent future audiovisual/source association, including PCM/component/event/clock/propagation/source/topology/uncertainty references, but this ADR adds no association estimator.

## Consequences and limitations

The pure Gate 5–8 analytic functions remain for frozen reference fixtures, but their return values are not accepted persisted scientific products. A typed evidence artifact proves integrity, scope, and declared provenance; it cannot by software alone prove that a physical measurement protocol was truthful. Physical calibration and model accuracy therefore remain P4–P9 questions. No contact solver, audiovisual matcher, source separator, material inverse model, or posterior sampler is added.

## Required validation

Topology-mixture round trip; graph DAG/reference/digest validation; unit/body/event/session/camera binding; dependency reuse refusal; synthetic-as-physical refusal; ambiguous identity/contact refusal; unassociated acoustic refusal; altered-payload/graph rejection; Gate 4–8 references; full JVM/build/lint regression. Passing these checks does not promote a gate status.
