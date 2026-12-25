# ADR-TF-018 - Explicit workspace-local Gradle cache for adapter execution

## Problem

The second held-out recovery attempt failed in the Gradle wrapper before its
test worker started. The wrapper fell back to `%USERPROFILE%\\.gradle` and could
not open its distribution lock. This was independent of the partition label,
observation bytes, scientific inference, evaluator, and oracle.

## Decision

Every serialized harsh-scene adapter invocation now validates and forwards an
explicit provisioned Gradle user home under the repository root. Missing,
nonlocal, and unprovisioned cache paths are explicit infrastructure failures.
The cache path is process transport configuration only; it is not exposed to
the adapter's scientific `execute` function, product payload, evaluator, or
oracle.

## Alternatives

Relying on the ambient user cache was rejected because wrapper lock permissions
can fail before adapter startup. Changing the Gradle wrapper, scientific
production code, evaluator, resource envelope, or campaign criteria was out
of scope and rejected.

## Validation

Use development/mock-only launcher tests for explicit cache forwarding and all
invalid cache states. Run the existing development-versus-held_out-label mock
adapter regression, then a new complete DEVELOPMENT freeze and boundary matrix
before writing recovery readiness. No held-out payload is opened for this
validation.

## Limitation

This removes the default-user-cache dependency but does not guarantee that a
valid workspace-local cache has every offline dependency. Such a condition is
reported explicitly as infrastructure failure, not as a scientific result.
