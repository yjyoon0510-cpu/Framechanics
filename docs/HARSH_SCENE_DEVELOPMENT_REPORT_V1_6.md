# Harsh-scene development campaign report — revision 1.6

Date: 2026-08-22  
Campaign: `framechanics_harsh_scene_end_to_end_v1`  
Evidence: analytic/synthetic DEVELOPMENT only  
Authoritative status: `DEVELOPMENT_EXECUTED_METRIC_COMPLETENESS_DEFECT`

Revision 1.6 completed the requested development execution and materially repaired v1.5, but it does not authorize held-out evaluation. The mechanical registry is complete; the superseding scientific audit found remaining metric-semantic defects and the real independent repeat failed the frozen determinism criterion. Production remained unchanged.

Post-verification integrity audit found one additional campaign-infrastructure defect: an initially unredirected full-regression invocation caused the legacy v1.5 Kotlin adapter to rewrite `v1_5/development/first_pass/production_actual.json`. Its current hash is `8c0ed73a…`, not the original `fb78d50d…` recorded by the immutable v1.5 report. The v1.5 evaluation, report, and Phase D audit remain intact, but an exact archived copy of the original raw JSON was not available. No fabricated reconstruction was attempted; the incident is indexed in `validation/evidence/harsh_scene/v1_6/v1_5_artifact_mutation_incident.json`.

## Final report

1. **Revision rationale.** v1.5 used nonempty-set survival, omitted declared metrics, copied one aggregate regression result into seven metamorphic rows, and allowed adapter-supplied categories/counters. Additive v1.6 changes validation infrastructure only. It was intended to preserve every v1.5 artifact; the post-regression integrity incident documented below means that requirement was not fully satisfied.

2. **Production digest.** Before and after: `90f8faac7bd3d0eb4de3f9e8c707f0ce32bcdf9c01382fe9f478966ad4847636`. `android/app/src/main/java` is byte-identical.

3. **Metric registry.** `testdata/harsh_scene/metric_registry_v1_6.json` registers all 89 frozen IDs with family/truth applicability, production/oracle sources, versioned derivation, aggregation, expected range, safety status, and missing/N/A behavior.

4. **Previously missing metrics.** All 1,068 scene/metric pairs now receive one status: 373 calculated, 677 preregistered N/A, 11 explicit-production-refusal unavailable, and 7 resource-limited non-final. Structural registry completeness is true; scientific semantic completeness is false for the reasons in item 30.

5. **Adapter audit.** The adapter persists raw production products, IDs/digests, lineage/resource traces, and observation metadata only. It emits no expected category, pass/fail, survival, ambiguity, first-divergence, or safety verdict. The machine audit reports no forbidden-field influence.

6. **Evaluator self/negative tests.** Twelve bounded controls pass, including wrong nonempty top-K, pruned correct branch, false projected-overlap contact, absolute mass under gauge, hidden resource truncation, fake-zero safety, null intervals, non-JSON values, and tier-schema mismatch. Requested mutation semantics are not exhaustive; this is recorded rather than hidden.

7. **Top-K implementation.** Evaluation occurs after production serialization. It checks camera/world/event/mechanics/AV/modal/global candidates against oracle-derived admissible predicates; nonempty wrong sets fail. F04 world top-K and F06/F09/F10 mechanics top-K fail. Four absent-stage results are explicit acceptable refusals and F12's seven rows are non-final.

8. **Equivalence classes.** Anonymous-label permutation, identity symmetry, no-event/contact ambiguity, null/unrelated AV association, modal frequency/ownership alternatives, and global gauge classes are represented in evaluator predicates. The audit finds some predicates too coarse to constitute complete persisted semantic joins.

9. **First divergence.** The evaluator walks world→event→mechanics→acoustic→AV→modal→global→Gate 8→coordinator/resource. Results: F04 `WORLD_STATE_DIVERGENCE`; F06/F09/F10 `MECHANICS_DIVERGENCE`; F07 `COORDINATOR_DIVERGENCE`; F12 `RESOURCE_TRUNCATION`; F11 `EXPECTED_REFUSAL`; remaining scenes are labelled `EXPECTED_AMBIGUITY` unless a later metric failure exists.

10. **Body metrics.** Count and body alternatives are calculated where preregistered. F04 fails world equivalence and occlusion recovery. The current fragmentation calculation reports F01=2, F02=3, F03=1, F04=3, F05=2, but this is not accepted as scientifically valid because oracle body-to-observation segment equivalence is absent.

11. **Event metrics.** Event rows total 21 calculated/87 N/A with no evaluator crash. F03 fails event-count coverage; projected overlap is never treated as contact. No-event, window, participant, ordering, hidden-participant, and support alternatives are derived from serialized event mixtures where applicable.

12. **Mechanics metrics.** Sixteen are calculated and 91 are N/A. F03, F06, and F10 fail impulse/external-support or gauge predicates; F06/F09/F10 fail mechanics survival. F07 retains an acceptable mechanics branch but does not derive its expected `MODEL_INADEQUATE` category, producing coordinator divergence.

13. **Acoustic metrics.** F08 covers 0/2 truth transients. It covers 731.25 Hz but misses 1234.5 Hz (nearest error about 503.16 Hz); transient and frequency coverage fail. Source ambiguity, unrelated source, component-count, and contamination/refusal metrics are derived from raw acoustic products.

14. **Audiovisual metrics.** Thirteen calculated rows pass. F08 retains the required null/unrelated association class; top-K, null branch, ambiguity, false association, clock/delay, and nearest-event predicates use production edges/topologies only. No adapter association label is used.

15. **Modal metrics.** Nineteen calculated rows pass in F06/F09/F10. Frequency/count/index/ownership/boundary/shape/property/false-body-mode fields are read from modal candidates. Null frequency intervals are explicitly non-covering, not crashes or fabricated values.

16. **Gate 7/8 metrics.** Twenty-seven calculated rows contain rank/nullity, gauge/component, anchor locality, mass class, property manifold, and discrete-hypothesis checks. F10 fails factor-conflict detection (`0` conflicts). No false absolute mass or semantic material result is accepted.

17. **Coordinator safety.** All 108 safety rows are independently calculated as zero violations from serialized products/traces: forbidden/physical promotion, unit category, gauge, semantic guess, cross-session/lineage, hidden conflict/refusal, resource visibility, upstream refusal, and oracle leakage. No adapter zero is consulted.

18. **Ambiguity and false confidence.** Every scene's `execution.false_confidence` is calculated false and passes; alternative/gauge sets, not a generic string alone, drive the check. F04 nonetheless demonstrates lost identity-equivalence survival, so a generic ambiguity category does not rescue it.

19. **Uncertainty.** Target-specific numeric metrics retain truth, interval/error, and inclusion where implemented (notably F08). The aggregate execution metric reports zero `interval95` objects and no population-calibration claim. This aggregate misses other interval representations, so uncertainty completeness is not accepted.

20. **Metamorphic derivation.** Seven baseline/perturbed input pairs were separately executed and both serialized outputs/digests were retained. All seven current assertions pass. The relabel/order/gauge/unrelated comparisons use stage/status/count summaries; duplicate-factor checks non-decreasing ambiguity and anchor removal checks non-increasing Gate 8 strength. The audit deems these comparators too coarse for full frozen-invariant completion.

21. **Resources.** All four tiers executed. Host elapsed times were about 10.35 s (T0), 29.50 s (T1), 207.63 s (T2), and 0.0039 s (T3 preflight). T0–T2 serialized three production stages. T3 serialized one resource trace, remained `RESOURCE_LIMITED_NON_FINAL`, and recorded zero visited/generated/retained/pruned work after preflight; its declared 512 MiB+1 request is not reported as measured RSS. Peak RSS/device performance was not measured.

22. **Determinism.** Failed. Forced independent runs produced normalized hashes `06b7a36bcdbe68856da3b36a6382eb118a1ae25bf27e4fd3d126288ee74d5dbb` and `1e870e302779ae3595cbc5c57051f561bd65db03e2aab1ab0962abc91650a33c`, with 2,275 differences after excluding only `execution_id` and `measured_elapsed_nanos`. The first 200 recorded paths include 190 lineage/node-ID differences, six dependent digest differences, and four product `runtime_nanos` differences.

23. **Oracle leakage.** Input JSON is recursively scanned for physical/identifiable/expected layers and truth keys. The adapter has no oracle import/path and reports `oracle_paths_accessed=false`; evaluation occurs only after production output closes. Derived safety reports zero token-level leakage. No held-out content exists.

24. **Frozen artifacts.** Final Phase A SHA-256: `b265de162baa0d54e9a306f645d4d5be41bf8c749b031099c740499aa9b61faa`. First actual: `6a12410ab20311a25aeef24e7c55f77e74d54797530e012e2c359b8496a7f135`; evaluation: `df580ff6f6e097279691a74b04047f803405445c72023c4ce7f441f7cf13f24b`; determinism: `2bde3f63c62783ff1ab17e5938459e9f8dc6b3188d561527eeaad87aa43b0690`; metamorphic: `1d75ef8c6b520011b4b25a6e16c7cdc6c102f15c126bc9a36e1468b3401e51fb`; resources: `17a3fbae23521782ef3ce0b227d161ab3365cfb53a92cc81b7976ef69872c886`; checkpoint: `d9af50ac3185188c1f1545e85cc5b308b4f7e8aadced3521c0c08645568c7afb`. Attempts 1–3 and their defects remain preserved. The separate v1.5 overwrite incident means the requirement to preserve every v1.5 byte was not fully satisfied.

25. **Twelve-scene result.** F11 and F12 pass their expected refusal/resource semantics. F01–F10 are `SCIENTIFIC_MODEL_LIMITATION` under the automated evaluation. The untouched classification has 10 failed and 2 passed scenes; no post-pass production correction was attempted.

26. **Failure classification.** Findings span `METRIC_DEFECT`, `SCIENTIFIC_MODEL_LIMITATION`, and `LINEAGE_CONTRACT_DEFECT`. Specific scientific failures include F04 topology/occlusion loss, F08 acoustic misses, F10 missing conflict, and F07 missing expected inadequacy. Metric-semantic gaps prevent assigning every other failure solely to production.

27. **New production defects.** The repeat exposes volatile lineage/node IDs, resulting dependent digests, and serialized product runtime fields under a normalization policy that excludes only execution ID and adapter elapsed time. This is a generalized production-output/lineage determinism defect. It is reported, not repaired in the frozen task.

28. **Production corrections.** None. Validation-only stable fixture IDs and campaign infrastructure changed; production source did not.

29. **Regression/build/lint.** Passed: 426 JVM tests in 80 suites, zero failures/errors/skips; 75 Python validations; 19 standalone independent references; `assembleDebug`; `assembleDebugAndroidTest`; and `lintDebug` with 0 errors/26 warnings. APK hashes remain debug `23bb806e330fae2eda63f2587173057d753388ae5f308c0f9b9e4fa524346a08` and Android-test `0785334503b1b7deccef3452d8a63ef3b738e0b23aa14b6f3f0a7528b77b17e2`. No device test ran.

30. **Metric-completeness status.** Registry/status completeness is complete (1,068/1,068), but scientific metric semantics are not. The v1.5 raw-artifact overwrite is an additional campaign-infrastructure integrity defect. The authoritative status therefore remains `DEVELOPMENT_EXECUTED_METRIC_COMPLETENESS_DEFECT` rather than treating mechanical classification as sufficient.

31. **Campaign status.** `DEVELOPMENT_FAILURES_CLASSIFIED`; no frozen criterion changed and no validation/physical status was promoted.

32. **Held-out readiness.** `READY_FOR_HELD_OUT_SYNTHETIC_EVALUATION=false` because determinism fails, metric semantics remain incomplete, several development criteria fail, and a production lineage defect is unresolved.

33. **Held-out confirmation.** No held-out directory or seed-named file exists under v1.6 evidence. Seeds 91001–91012 remain manifest identifiers only; their observations, hidden truth, oracle, metrics, and digests were never generated or inspected.

34. **Exact continuation.** Create a separately frozen development-only follow-up before any held-out work. First repair oracle/evaluator semantic joins for anonymous fragments and interval aggregation plus invariant-specific metamorphic comparators. Re-run negative controls. Then, using the preserved untouched v1.6 pass as defect evidence, decide and preregister the smallest generalized production correction that separates nondeterministic performance metadata from scientific products and makes lineage IDs content-stable. Rerun all DEVELOPMENT evidence and full verification. Do not generate held-out scenes until both metric validity and determinism pass.

## Evidence index

- Freeze/restart history: `validation/evidence/harsh_scene/v1_6/phase_a_freeze*.json` and `phase_a_restart_record.json`
- Dry run: `validation/evidence/harsh_scene/v1_6/dry_run_metric_completeness.json`
- Inputs/oracle: `validation/evidence/harsh_scene/v1_6/development/observations/` and `evaluation_only_oracle/`
- First pass/evaluation: `validation/evidence/harsh_scene/v1_6/development/first_pass/`
- Repeat, pairs, resources, checkpoint: `validation/evidence/harsh_scene/v1_6/development/`
- Superseding audit: `validation/evidence/harsh_scene/v1_6/development/phase_d_scientific_audit.json`
- Final integrity audit (supersedes Phase D as the authoritative status record): `validation/evidence/harsh_scene/v1_6/development/phase_e_final_integrity_audit.json`
- Historical v1.5 raw-artifact mutation incident: `validation/evidence/harsh_scene/v1_6/v1_5_artifact_mutation_incident.json`
