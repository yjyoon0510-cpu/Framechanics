# ADR-G7-001: Shared-body constraints only under an identity hypothesis

- Status: accepted for software/reference implementation; physical validation deferred
- Date: 2026-08-17

Repeated evidence is pooled only when an explicit identity topology says it belongs to the same anonymous body. The initial global layer combines independent declared ratio observations with uncertainty and returns held-out residual diagnostics. Competing topology/identity alternatives prevent a single shared result; incompatible observations surface discrepancy. It is a small factor-graph equivalent for one persistent latent combination, not a claim of calibrated posterior inference.

## Dependency-aware extension â€” 2026-08-17

The shared-combination helper requires an explicit parameter ID and dependency-group ID. Measurements within one dependency group may be fully correlated, so they are first checked for compatibility and contribute at most one conservative (maximum-uncertainty) group constraint; only distinct groups can reduce the reported uncertainty. A held-out observation sharing a training dependency group is not predictive validation and is returned as `NOT_IDENTIFIABLE`. Identity-topology or parameter alternatives remain separate rather than being pooled. This is software/reference evidence only; P7 remains mandatory for physical global-inference claims.
