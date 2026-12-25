# End-to-end scientific result/refusal coordinator — initial bounded specification

Status: product wiring candidate P1 (2026-09-27). The coordinator and frozen
scientific algorithms are unchanged. `MainActivity` now reaches the existing
strict raw-session Submit boundary after a recording has finalized; it persists
either a lineage-bound bundle or a value-free terminal trace and presents the
outcome. This integration is not scientific REAL or physical validation and
does not upgrade any validation status.

The coordinator may consume only a lineage-bound Gate 8 mass/material mixture. It performs no new inference and cannot insert observations, select a global hypothesis, collapse alternatives, invent a missing quantity, add a semantic material guess, or convert relative scores to probabilities.

Its initial output is a versioned bundle of conditional entries:

- scalar identified/bounded quantities with unit, uncertainty, and conditions;
- mass ratios and relative components with explicit arbitrary common scale;
- orderings only when Gate 8 supports them;
- property equations/manifolds without arbitrary coordinates;
- refusals carrying `NOT_IDENTIFIABLE`, disconnected, conflict, inadequacy, insufficient-data, and assumption reasons.

Every entry binds the exact Gate 8 root digest and corresponding target-result lineage node when present. Discrete hypotheses remain separate entries. A refusal has no numerical value. Generic confidence and semantic completion are forbidden.

The product boundary must continue to admit only a finalized raw session,
preserve raw roots, and surface partial upstream failure as an explicit refusal
rather than a partial numerical result. The P1 UI uses the already-existing
Submit-safe admission, execution, and persistence path; it does not introduce
an alternate inference route or a synthetic fallback.
