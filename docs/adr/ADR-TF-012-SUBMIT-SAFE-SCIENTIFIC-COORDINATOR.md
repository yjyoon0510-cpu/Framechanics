# ADR-TF-012: Submit-safe staged scientific coordination

Status: accepted and frozen for the bounded analytic/synthetic envelope on 2026-08-22.

## Problem

A successful downstream calculation can hide an earlier refusal, gauge, ambiguity, conflict, or pruned alternative if orchestration treats Submit as one all-or-nothing calculation or copies only convenient numeric fields.

## Alternatives

1. Run a monolithic best-hypothesis pipeline and return one summary.
2. Accept caller-provided intermediate products and combine whatever is present.
3. Admit only an immutable finalized session, execute/admit canonical stages in an explicit DAG, retain conditional/refusal state, audit cross-gate consistency, and atomically persist a lineage-bound derived bundle.

## Decision

Choose alternative 3. Public Submit admission accepts no scientific intermediates. Every stage records status and failure category independently; branches may terminate without invalidating useful independent branches. Result strength is evaluated per target and never selects a global hypothesis. Finalization requires integrity, unit/gauge/promotion, session/scope/dependency, validation, and pruning audits. Derived working state is non-final and stored outside raw evidence.

## Rationale

This preserves scientific meaning under partial evidence and software faults, prevents post-hoc numeric insertion, and permits deterministic recovery without changing immutable measurements.

## Assumptions and limitations

The initial device-independent implementation exercises canonical stage adapters with analytic/synthetic fixtures. Android media decoding and physical performance are not validated. Some upstream generalized paths are not yet wired from production raw capture, so a stage may correctly end with an explicit unsupported/not-implemented record rather than a fabricated scientific result.

## Required validation

`COORDINATOR_VALIDATION_SPEC.md`, the shared case manifest, refusal and bypass matrices, unit/gauge and forbidden-promotion controls, metamorphic tests, persistence/cache/interruption corruption tests, independent reference, complete regression/build/lint, and no physical-status promotion.
