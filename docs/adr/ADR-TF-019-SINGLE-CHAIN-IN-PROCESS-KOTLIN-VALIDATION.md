# ADR-TF-019 — Single-chain in-process Kotlin compilation for recovery validation

## Problem

Interrupted local Gradle clients left worker processes alive. A subsequent
client then failed while replacing the disposable Android intermediate
`processDebugResources/R.jar`. Historical daemon output also records failed
connections to the Kotlin compile daemon before fallback compilation.

## Decision

Every serialized harsh-scene adapter launch retains its explicit workspace
Gradle cache and `--no-daemon` Gradle invocation, and additionally passes
`-Pkotlin.compiler.execution.strategy=in-process`. This removes the separate
Kotlin compile-daemon lifecycle from the recovery validation chain.

The setting is process infrastructure only. It does not reach the serialized
adapter input, scientific execution, evaluator, oracle, manifest, resource
limits, or result payload.

## Validation

After no active Framechanics Java/Gradle process remains, run a benign Gradle
health task, force the focused adapter test once, verify worker termination and
exclusive access to `R.jar`, then perform the complete DEVELOPMENT-only
campaign and boundary matrix as one non-overlapping chain.

## Limitation

This does not establish a performance claim or alter scientific resource
criteria. A failed compile/build remains infrastructure evidence, never a
scientific result.
