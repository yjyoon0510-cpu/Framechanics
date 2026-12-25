# Hardware-deferred Gates 4–9 readiness audit

Audit date: 2026-08-17. This is a software/reference audit, not a gate-completion or physical-validation decision. Frozen criteria in `GATE3_VALIDATION_SPEC.md` through `GATE8_VALIDATION_SPEC.md` are not changed.

## Evidence assessed

| Scope | Current evidence | Assessment |
|---|---|---|
| G4 candidate event graph | Integrity-linked Gate 3 admission, versioned event JSON/persistence, fixed and seeded synthetic cases, shared Python/Kotlin fixture parity, interval/support/top-2 metric harness, host envelope. | `IMPLEMENTED_PENDING_PHYSICAL_VALIDATION`; no contact established from image-space overlap. Controlled P4 evidence remains absent. |
| G5 mechanics | Scalar/vector SI combinations, angular-impulse-per-inertia, conditional restitution, refusal tests, scalar/vector shared fixtures, and separate Python analytic/self-consistency checks. | `ANALYTICALLY_VERIFIED`; no calibration/physical accuracy, statistically independent reference, or full contact decomposition claim. |
| G6 acoustics | Bounded local DFT observations, repeated-window consistency, source alternatives, contamination refusal, shared fixtures. | `ANALYTICALLY_VERIFIED`; no validated source separation, pressure calibration, room/support attribution, or phone-acoustic performance claim. |
| G7 global constraints | Topology alternatives, dependency-aware pooling, held-out leakage refusal, shared fixtures. | `ANALYTICALLY_VERIFIED`; no calibrated posterior, identity factor graph, or physical repeated-event claim. |
| G8 mass/material | Absolute-scale blockers, channel residual/status retention, dependency diagnostics, shared fixtures. | `ANALYTICALLY_VERIFIED`; anchor is not channel fusion, and no physical mass/material claim exists. |
| G9 preparation | New-device-only campaign manifest/template validator and P1–P9 protocol. | Prepared only; no evidence envelope, trial, or experimental result exists. |

## Frozen-criterion coverage and remaining gaps

1. G4 fixed cases cover the central no-contact, discontinuity, occlusion, joint/order, camera, identity, timing, persistence, host-envelope behavior, and fixture-level interval/support/top-2 metrics. Missing before a software-completion decision: a controlled P4 set.
2. G5 fixed cases cover C01–C07 reportable/refusal states, now including vector reference cases. Missing: uncertainty coverage under noisy dynamics and a provenance-bearing derived product.
3. G6 covers silence, damped tone, repeated tone, two-tone mixture, an explicit unrelated transient, and seeded broadband noise. Missing: real-device P6 evaluation and source/body/contact attribution validation.
4. G7 covers pooling, held-out prediction, topology alternatives, discrepancy, dependency correlation, and leakage refusal. Missing: a full identity/event factor graph and predictive evaluation on physical repeated events.
5. G8 covers common-scale, calibrated anchor, blockers, incompatibility, retained channel residuals, and typed continuous material constraints/units. Missing: calibrated coverage and P8 experiments.
6. G9’s validator proves campaign metadata structure only. It intentionally cannot prove trial quality, raw integrity, ground-truth correctness, calibration, or experimental validation.

## Cross-gate architectural finding

### Superseding Gate 5 uncertainty update — 2026-08-17

Gate 5 now propagates first-order mass-ratio uncertainty when every scalar pre/post velocity has a declared independent standard deviation. A deterministic 512-draw synthetic SI check verifies its nominal 95% interval covers the known ratio within a broad 0.90–0.99 sanity range. This is not camera, identity, contact-model, or correlated-error coverage, and it cannot identify absolute mass.

Gate 4 is the only later-gate layer with a versioned persisted derived product and explicit Gate 1/Gate 2/Gate 3 integrity admission. A minimal common late-gate envelope now admits and hashes the exact Gate 4 product, carries session/source/configuration identifiers plus unit/clock/identifiability provenance, and writes only outside supplied source roots. It has round-trip, admission, single-write, and derived-root-separation tests. Gates 5–8 still need narrow adapters that serialize their conservative current results into this envelope; until then they remain pure local scientific/reference contracts rather than an end-to-end analysis pipeline.

## Next implementation sequence

### Software/reference audit update — 2026-08-17

The current local audit passes: Gate 4 reference has 5 cases; Gate 5 has 7 scalar and 4 vector SI cases; Gate 6 has 6 local and 3 repeated spectral cases; Gate 7 has 4 topology and 4 dependency cases; Gate 8 has 5 channel/anchor cases; and the Gate 9 campaign validator has 3 tests. Android JVM regression is 159 tests in 44 suites with zero failures, errors, or skips. Debug and Android-test APKs assemble; `lintDebug` has zero errors and 26 existing warnings.

These results support the existing software statuses only: G4 is `IMPLEMENTED_PENDING_PHYSICAL_VALIDATION`; G5–G8 are `ANALYTICALLY_VERIFIED` within their declared synthetic/reference envelopes; G9 infrastructure is prepared. They do not establish calibrated camera/identity/contact/source-association performance, device behavior, or any physical/experimental claim. P1–P9 remain mandatory and the Gate 3 frozen physical criterion remains unchanged.

The local `LateGateRefusalCoordinator` now exercises the admitted Gate 4-to-Gate 5–8 persistence boundary in production code. It writes only explicit later-stage refusals when no metric, audio, shared-body, or calibrated-anchor observations are admitted. This closes the unsafe "no cross-gate execution path" gap without introducing a false image-space-to-physics path; actual Android presentation/orchestration remains future work.

### Superseding serialization update — 2026-08-17

The late-gate envelope work named in the preceding cross-gate finding is now complete at the serialization boundary. Gate 5 scalar/vector, Gate 6 acoustic-observation, Gate 7 shared-ratio, and Gate 8 mass-identifiability adapters serialize already-computed typed results; they do not invoke inference or manufacture missing evidence. They retain field-level refusals, source/topology alternatives, channel assessments, and the admitted Gate 4 source digest. A synthetic empty-event refusal fixture persists Gate 5 `INSUFFICIENT_DATA` outside source roots rather than a mechanics or mass claim. This is a coherent serialization path, not a physical or end-to-end scientific-validation claim.

The next software/reference priority is G5 noisy-dynamics uncertainty coverage. Gate 6 now has deterministic unrelated-transient and seeded-broadband-noise controls; source/body/contact attribution and physical P6 validation remain unresolved. Gate 8 now has typed continuous material constraints/units but still lacks calibrated coverage. P1–P9 remain mandatory physical work.

1. Add Gate 5–8 adapters that serialize their current conservative results into the envelope without inventing missing event, timing, calibration, or source-association evidence.
2. Add a cross-gate end-to-end synthetic fixture and refusal tests for unsupported inputs.
3. Add the G4/G6/G8 fixture gaps above; retain P1–P9 as mandatory physical work.

No item in this audit upgrades G3, G4, G5, G6, G7, G8, or G9 to a physical or experimental status.

## Final adversarial architecture audit update — 2026-08-17

Bounded defects found by the final Gate 3–8 audit were repaired with regression coverage: scalar mechanics now requires complete finite participant state; conditional restitution requires explicit contact-point normal velocities; ratio and absolute-mass results retain body scope; spectral-mixture damping is withheld unless component-specific identification is defensible; repeated/linked evidence requires declared independent dependency groups before uncertainty propagation; Gate 4 propagates unresolved global identity-topology ambiguity; and the Gate 9 manifest requires a non-placeholder statistical design with held-out counts consistent with family minima. Frozen acceptance criteria and gate validation statuses did not change.

The remaining material issue requires a versioned architecture revision before P4–P8 physical validation. A late-result envelope can demonstrate that a caller supplied an admitted Gate 4 digest, but it cannot demonstrate that an already-computed Gate 5–8 value was derived from that exact evidence. It also does not carry the complete Gate 3 global identity topology through Gate 4, typed calibration/isolation/contact evidence, acoustic source/timing associations, or an auditable cross-stage dependency graph. Consequently it is possible for a locally well-formed downstream observation to bypass an upstream refusal or for scientifically correlated evidence to appear unrelated at an API boundary.

P1/P2 raw new-device capture and indexing are still safe preparatory work. P3 on a new phone is useful only as a separately preregistered benchmark: it cannot satisfy the unchanged Samsung-specific frozen Gate 3 criterion by substitution. No current gate claim is upgraded.

## New-phone P1/P2 evidence update — 2026-08-17

The controlled SM-A426N/API-33 session `session_fixture_c0e5e87f` is indexed in the separate evidence envelope `validation/evidence/p1p2/2026-08-17_sm-a426n_api33/`. P1 characterization and P2 production/reference indexing passed for that envelope, including raw hash immutability and a 411/411 independent PTS comparison within 1 us. The device reports camera calibration metadata absent on the historical Samsung, so the Gate 2 instrumentation assertion was generalized and rerun; production analyzer code was unchanged. API-33 readout timestamp support, active physical camera ID, Camera2-to-MP4 absolute mapping, UNPROCESSED audio, and peak memory remain explicitly unresolved. This is preparatory evidence only and does not upgrade Gate 3 or start P3.

## Cross-gate lineage revision update — 2026-08-17

The architecture blocker identified above is corrected at the production admission boundary. Gate 4 schema `2.0.0` preserves weighted Gate 3 topology alternatives and topology-specific participants. The lineage graph and typed-evidence admission bind exact observations, calibration artifacts, scope, dependencies, assumptions, payload, and derivation digest. Only executor-computed bound results can enter envelope `2.0.0`; bare Gate 5–8 results cannot. Adversarial A–H bypass tests cover identity/contact/scale/anchor/dependency/acoustic/scope/integrity failures. Synthetic artifacts are test-only and fail physical admission.

Final verification passed the Gate 4 reference (5 cases), Gate 5 reference (7 scalar and 4 vector cases), Gate 6 reference (6 local and 3 repeated cases), Gate 7 reference (4 topology and 4 dependency cases), Gate 8 reference (5 cases), all 4 Gate 9 validator tests, and a fresh 179-test/46-suite Android JVM regression with no failures, errors, or skips. Both debug APKs assemble; lint has zero errors and the same 26 warnings recorded by the earlier audit.

This is an architecture/software result, not physical validation. P4–P8 are scientifically executable only when future trials actually provide the typed physical evidence required by the executor; absence or invalid scope must still refuse. Existing G3–G9 validation statuses remain unchanged.
