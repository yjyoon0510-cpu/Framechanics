# ADR-TF-008: Typed-clock bounded audiovisual association mixture

- Status: accepted for bounded analytic/synthetic software envelope
- Date: 2026-08-21
- Physical validation: deferred; no status promotion

## Problem

Visual event intervals and acoustic transient intervals are recorded in potentially different clock domains. Their relation also contains emission and source-to-microphone propagation delays. Temporal proximity is therefore not an association rule, and event participants are not automatically acoustic sources.

## Alternatives

1. Select the nearest transient in raw timestamps. Rejected because unknown offset/drift, propagation, emission, silent events, unrelated sounds, and broad intervals make it scientifically invalid.
2. Optimize one clock offset and one one-to-one assignment. Rejected because the offset/propagation/emission gauge and zero/one/many-to-many topologies are structural.
3. Enumerate a deterministic bounded graph conditional on typed clock, propagation, emission, source, and null hypotheses. Chosen.

## Decision

Version `1.0.0` adds admitted audiovisual-clock and acoustic-propagation evidence plus a lineage-bound association-mixture product. Clock hypotheses distinguish identical domain, documented comparability, measured affine mapping, unsupported relation, reset/discontinuity, and `NOT_IDENTIFIABLE`. Similar numeric timestamp magnitudes create no mapping.

Visual and acoustic onset support remains interval-valued. Each candidate edge applies one clock hypothesis and explicit propagation/emission hypotheses, propagates continuous timing uncertainty and dependency groups, and records source-role/location alternatives. The graph always retains all-null, no-sound, no-visual-source, and unrelated-source explanations. It represents one-to-one, one-to-many, many-to-one, and bounded many-to-many alternatives. Scores are relative evidence, never probabilities.

The clock-offset/propagation/emission symmetry is reported as an identifiable sum with two null directions unless every term has independent calibration. Multiple clock maps remain separate conditional alternatives. Deterministic pruning protects null and clock alternatives and records every pruned topology.

The canonical product embeds the exact visual-mixture and acoustic-mixture roots, typed clock/propagation/emission hypotheses, topologies, edges, uncertainty, identifiability, dependencies, resource diagnostics, and derivation lineage. Physical-purpose admission requires already-admitted physical clock and geometry/index evidence; caller-created or synthetic labels refuse. Gate 5 mechanics and material/mode hypotheses have no accepted override route.

## Assumptions and limitations

- Interval overlap establishes compatibility, not causation, contact, or calibrated probability.
- The affine clock form is used only when typed evidence explicitly establishes it.
- Propagation source location, microphone location, path geometry, sound speed, and emission delay may remain broad or `NOT_IDENTIFIABLE`.
- The current global graph is a bounded enumerator, not a calibrated Bayesian posterior or a full repeated-pair clock estimator.
- Event compatibility does not assign a spectral component to a body, support, or material.

## Required validation

The independent 30-case interval/source simulator, JVM lineage/bypass/graph tests, full regression, APK builds, and lint are required for this analytic/synthetic decision. Physical P6/P9 still require controlled common-clock/clock-calibration evidence, source/microphone geometry, environmental sound-speed evidence, harsh mixtures, held-out association truth, calibrated uncertainty, and device resource profiling. No retained recording was inspected or tuned against.
