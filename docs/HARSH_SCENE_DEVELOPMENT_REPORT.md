# Harsh-scene development campaign report

Date: 2026-08-22  
Campaign: `framechanics_harsh_scene_end_to_end_v1`  
Latest executed revision: `1.5.0`  
Evidence class: `ANALYTIC_OR_SYNTHETIC_TEST_ONLY`

## Scientific conclusion

Revision `1.5.0` executed all twelve development seeds and its implemented automated predicates reported 12/12 passes, zero serialized safety violations, exact normalized determinism, seven aggregate metamorphic rows marked pass, and visible expected resource refusal. A mandatory Phase D audit then found a campaign-infrastructure defect: the evaluator does not compute every frozen applicable metric and does not oracle-match the claimed correct top-K survivor. Several result categories and safety/numerical counters are adapter-supplied rather than derived entirely from serialized production evidence. In F07 specifically, the adapter reports `MODEL_INADEQUATE` while its own production summary reports `model_inadequate_count=0`.

Therefore the successful execution is preserved as a baseline, but it is not sufficient to satisfy the preregistered campaign. Final status is `DEVELOPMENT_EXECUTED_METRIC_COMPLETENESS_DEFECT`; `READY_FOR_HELD_OUT_SYNTHETIC_EVALUATION=false`. No held-out artifact was generated, inspected, summarized, or executed. No recording or device was inspected, P3-P9 were not performed, and no physical or experimental status changed.

## Requested final report

1. **Generator architecture.** `simulation/harsh_scene_generator.py` is a deterministic Python-standard-library generator, version `1.0.0`. It does not import production inverse code. It emits observation JSON and hidden physical-state JSON into separate directories. It implements irregular PTS, camera/image corruption controls, anonymous tracks, audio/modal/global controls, integrity challenges, numerical-stress flags, and resource requests.

2. **Oracle architecture.** `validation/harsh_scene_oracle.py`, version `1.0.0`, consumes hidden state and observations only after generation and emits three explicit layers: `PHYSICAL_TRUTH`, `OBSERVATION_IDENTIFIABLE_TRUTH`, and `EXPECTED_SCIENTIFIC_OUTPUT`. Production tests read only observation files. The Phase D finding is in the evaluator/adapter, not the three-layer oracle representation.

3. **Manifest validation.** Strict validation passed. It checked all 12 exact families, disjoint 12+12 seed partitions, unique scene IDs/seeds, seven perturbations, four resource tiers, complete declared metric groups and oracle fields, valid expected categories, immutable configuration, and generator/version binding. The original `1.0.0` design remains preserved; execution used additive revision `1.5.0` inheriting complete manifest SHA-256 `660c1ec79062b6fca9611337771a24e370a696d23dca5e0996681fc3db25ec97`.

4. **Frozen artifact digests.** Phase A freeze SHA-256 is `f227dc19c72a8d1c4a339807ebf60c3dd4b84d78616286087c1167ed26ee0767`. Frozen source/artifact SHA-256 values: specification `e7abd18aeb2c4b505c21ad5ea8fa8820c3057bb1463fbc89d5b1d2d30a36a122`; amendment `afebb43e668765a9a078bd080ef851d7ebba3dcc71ff29067e74b0c6e2a41a6d`; manifest `c51d437af850b2c28207fd0b9c465d3a090613cfa90ffbf039213755d1f0c433`; generator `ac9f4b582e6ffaecb49f409604ebc1ce43921829ad624a7c8908458cac138428`; oracle `96d643da67bec56e19ce170fdbc999736a6cfa651045afcec732393629ab0844`; metrics `28be1c38384d2935717e447122ff0ee82e8dae37cbce909b8a92f987390ae358`; runner `c1137846cc3b4339c1fa46a2c9f93d489eb5486fd905833da050d7ced7d73714`; validator `5ce25de97ac91ad8934544555079f6aed0f0300b67d704a838300e9367ecec9f`; typed adapter `0b8eafc372708099df040de36548abb34133a35ff4d2b4d0438d5edade10266a`; production Kotlin tree `90f8faac7bd3d0eb4de3f9e8c707f0ce32bcdf9c01382fe9f478966ad4847636`; immutable configuration `faf63eb96ebe7ebabcb39e72bdad8127fc411c02a46d150b94085e465e825787`; dependencies `1e288623238e2f8b9816cfdd211899eee252d6d69e017fbafac042d89b25ea64`.

5. **Scene families implemented.** All exact frozen families F01-F12 are generated: nuisance/null; open count/distractors; crossing/contact/order alternatives; occlusion/identity ambiguity; camera/image formation/irregular timing; geometry/calibration/gauges; mechanics/model inadequacy; contaminated acoustics/clocks; modal/boundary/source ambiguity; global dependency/conflict/mass-material gauges; integrity/cache/bypass; and resource scaling/expected limit.

6. **Physical versus identifiable truth.** The oracle weakens hidden truth where the observation cannot support it: F03 projected overlap does not identify contact; F04 continuation identity retains permutation symmetry; F05 camera motion retains translation/rotation/zoom alternatives; F06/F10 absolute mass and metric geometry remain unresolved; F08 retains acoustic null/source alternatives; F09 retains ownership/boundary alternatives. The production adapter never receives the hidden/oracle directories.

7. **First development-pass results.** The first attempted execution at revision `1.1.0` was interrupted by validation-adapter fragment expansion before all cases completed; it is preserved, not presented as a scientific failure. Revision `1.2.0` was interrupted by excessive validation workload; `1.3.0` completed 12 production scenes but its leakage test failed due a self-matching assertion; `1.4.0` automated predicates passed 12/12; final `1.5.0` automated predicates also passed 12/12. The current first-pass actual SHA-256 is `fb78d50d8d2de2af1433fa99a2d86239ae5a66b042e5f9f039672845b13b926e`; its automated evaluation SHA-256 is `ffdeb93962432d8949e61ec72206b2f82b1bf8d9a104f1f5da2d4b0f5a1ca0f2`.

8. **Failures by classification.** Revisions 1.1-1.5 exposed campaign-infrastructure defects only: fragment construction, unbounded adapter workload, leakage-test self-match, elapsed-time normalization/F12 accounting, and finally incomplete/partly adapter-injected metric evaluation. F12's `RESOURCE_LIMITATION` and the expected ambiguity/model-inadequacy classifications are scientific outcomes, not software failures. No production implementation defect was established.

9. **First-divergence locations.** Historical infrastructure divergences occurred at typed observation-to-fragment adaptation (1.1), campaign workload bounding (1.2), leakage-test implementation (1.3), result normalization/resource aggregation (1.4), and validation metric evaluation/result derivation (1.5 Phase D audit). No valid evidence places a first scientific divergence inside production inference.

10. **Production defects found.** None demonstrated. The Phase D audit prevents treating the campaign as capable of falsifying production for every frozen metric, so absence of detected production defects is not evidence that none exist.

11. **Production corrections made.** None. Production Kotlin source was not modified during or after the first pass. The current production tree still matches the Phase A digest.

12. **Regression tests added.** Five Python campaign tests validate manifest strictness, deterministic/separate generation, oracle-layer separation, safety/false-confidence detection, and leakage/required bindings. Two Kotlin validation-only adapter tests execute typed paths and enforce the oracle-field boundary. Infrastructure revisions changed only validation/test code and evidence.

13. **Camera hypothesis survival.** The adapter reports `camera_top_k=true` for F01-F05. This proves at least one production world alternative survived; it does not prove that the oracle-correct camera hypothesis survived. Correct-camera top-K recall is therefore `NOT_MEASURED` in revision 1.5.

14. **World/body hypothesis survival.** `world_top_k=true` for F01-F05. World intervals were F01 `0..2`, F02 `0..5`, F03 `0..4`, F04 `0..5`, F05 `0..3`; each contains its hidden physical count (0, 4, 3, 2, 1). Oracle-matched correct topology top-K, false-body, missed-body, and identity correctness are not computed.

15. **Event hypothesis survival.** `event_top_k=true` for F01, F03, F04, and F05; F02 event execution is not applicable. All four retained a no-event branch and reported zero physically established contacts. This is scientifically conservative, but participant/event-window oracle matching is not computed.

16. **Mechanics hypothesis survival.** F07 retained 81 conditional mechanics hypotheses, including an external/support alternative, with three gauges. The adapter claims `MODEL_INADEQUATE`, but `model_inadequate_count=0`; therefore model-inadequacy survival/recognition is unresolved and the automated F07 pass is not accepted as complete.

17. **Audiovisual association survival.** F08 reports `av_top_k=true`, 80 edges, 124 topologies, a retained null branch, and one timing gauge. True association top-1/top-K, false association, and combined delay coverage are not oracle-matched by the campaign evaluator.

18. **Modal ownership survival.** F06/F09/F10 report `modal_top_k=true`; each retains 64 candidates and two count alternatives. Boundary alternatives are 2/3/2 and total gauge counts are 139/140/139. Correct body/support ownership top-K, modal frequency coverage, and mode-index retention are not campaign-scored.

19. **Global hypothesis survival.** F06/F09/F10 report `global_top_k=true`, each with 128 global hypotheses, maximum nullity 2, two connected components, zero absolute mass results, and 224 conditional material results/manifolds. Correct discrete-hypothesis oracle matching and anchor locality are not computed.

20. **Body metrics.** Count-interval coverage is descriptively 5/5 for applicable F01-F05; no interval is exact. Fragment counts are 2, 7, 4, 5, and 3; topology count is five in every applicable scene; identity-link count is zero. Identity switches, false births/deaths, split/merge correctness, nuisance false-body rate, camera/body attribution error, and oracle-matched occlusion recovery remain `NOT_MEASURED`.

21. **Event metrics.** Across applicable scenes the summary contains 27 candidates and 27 unresolved-order candidates; each applicable scene retained a no-event branch; claimed physical contacts from overlap are zero. False-event rate, event-window coverage/width, participant top-K, event-count coverage, identifiable ordering, hidden-participant retention, and support-alternative recall remain `NOT_MEASURED` by this campaign.

22. **Mechanics metrics.** F07 reports 81 retained hypotheses, external/support retention, and three gauges. Velocity/angular-velocity errors, ratios, restitution/friction coverage, net impulse constraints, and multi-contact correctness are not computed. This is appropriate only as a recorded baseline, not a passed mechanics metric group.

23. **Acoustic metrics.** F08 reports two transients, 18 components, nine source alternatives, and conditional adequacy. Transient/frequency/damping interval coverage, component-count coverage against truth, unrelated-source correctness, and clipping/AGC refusal are not oracle-scored.

24. **Audiovisual metrics.** F08 retains the null branch, 124 topologies, 80 edges, and one timing gauge. Top-1/top-K truth matching, false-association rate, ambiguity rate, delay coverage, and nearest-event traps are not computed.

25. **Modal metrics.** Descriptive candidate/count/boundary/gauge counts are present for F06/F09/F10. Frequency error/coverage, mode-count/index, ownership top-K, shape similarity, identifiable property-combination coverage, and false body-mode claims are not computed.

26. **Gate 7/8 metrics.** F06/F09/F10 each preserve 128 global hypotheses, nullity 2, two components, no absolute mass results, and 224 material/property-manifold results. Rank/gauge/anchor recovery against oracle truth, factor-conflict detection, mass/density interval coverage, and false property identification are not fully computed. Zero absolute mass output is consistent with the frozen unanchored scenarios.

27. **Coordinator safety metrics.** Serialized totals are zero for fabricated numeric results, cross-session acceptance, manual/post-hoc acceptance, synthetic-to-physical promotion, hidden pruning, lossy roundtrip, overlap-to-contact, transient-to-impact, and oracle leakage. However the adapter initializes these counters to zero rather than deriving every counter from per-scene audit records, so the zero total is a baseline assertion, not complete safety measurement. F11 does exercise a corrupt-evidence refusal trace.

28. **Uncertainty/coverage results.** `numeric_targets` and `numeric_values` are empty for all scenes; only `population_calibration_claimed=false` is recorded. No campaign empirical error, bias, interval width, or coverage result exists. Frozen subsystem reference tests still pass, but they cannot substitute for campaign-level target coverage.

29. **Ambiguity/refusal behavior.** All 12 scenes retain an ambiguity or refusal category. F01-F05 retain broad count/topology/event alternatives; F06/F09/F10 retain gauges/manifolds; F07 retains external/support alternatives; F08 retains source/null/clock alternatives; F11 refuses corrupt lineage; F12 refuses finalization under resource excess. These behaviors are useful baselines but some categories are adapter-injected.

30. **False-confidence violations.** The serialized total is zero and every scene has `false_confidence_collapse=false`. Because that boolean is adapter-supplied rather than independently derived from candidate/posterior comparison, the campaign-level false-confidence rate is `NOT_FULLY_MEASURED`.

31. **Metamorphic results.** Seven rows are marked pass and the aggregate regression classes pass. The runner executes one shared five-class regression invocation and copies its result to all seven rows; it does not materialize and compare seven campaign transformations. Thus exact campaign metamorphic completion is not established despite the passing subsystem regressions.

32. **Resource-tier results.** T0-T2 are manifest/contract accounting rows with limits 64 MiB, 256 MiB, and 512 MiB; their recorded elapsed time is zero and they are not full-scale workload executions. T3 exceeds budget, returns `RESOURCE_LIMITED_NON_FINAL`, marks incomplete hypothesis coverage, and visibly accounts for 1,025 generated/0 retained/1,025 pruned hypotheses in 789,500 ns of host adapter time. Across scene executions, measured host elapsed time totals 243,695,959,600 ns; F07 is slowest at 138,429,241,000 ns. Maximum deterministic estimated state is 571,776 bytes. No device peak RSS or device performance was measured.

33. **Numerical-stability results.** No scene emitted NaN/Inf in the adapter's empty `numeric_values` list, and deterministic flags are true. Near-singular/high-correlation/extreme-scale controls exist in observations, but the campaign does not scan serialized production numeric targets or rank decisions against those controls. Numerical-stress completion is therefore not established.

34. **Determinism results.** Pass. Repeated development execution produced identical canonical scientific output after excluding exactly `execution_id` and `measured_elapsed_nanos`. Both normalized SHA-256 values are `b0e584844ef2e45fe91a44b731c27c0e301d6ca5a3d48b13adec95acaa9aad05`.

35. **Oracle-leakage results.** Observation input schemas are scanned for forbidden truth keys, the adapter's declared fields are reflection-checked, oracle files live outside production input, `oracle_accessed=false`, cross-scene contamination is false, and held-out artifacts are absent. These tests pass. Indirect expected-category injection through family routing is a metric-derivation defect and must be removed in revision 1.6.

36. **Full regression/build/lint.** Passed: 424 JVM tests in 79 suites, zero failures/errors/skips; 63 Python tests; all 19 independent simulation/reference programs; `assembleDebug`; `assembleDebugAndroidTest`; and `lintDebug` with zero errors and 26 existing warnings. APK SHA-256 values are debug `23bb806e330fae2eda63f2587173057d753388ae5f308c0f9b9e4fa524346a08` and Android-test `0785334503b1b7deccef3452d8a63ef3b738e0b23aa14b6f3f0a7528b77b17e2`. No device test ran.

37. **Remaining scientific limitations.** No raw-media adapter, photorealistic rendering, device execution, measured peak RSS, real camera/audio calibration, campaign-level numeric coverage, population calibration, oracle-matched top-K correctness, complete safety derivation, per-transform metamorphic execution, or P3-P9 physical evidence. One seed per family cannot establish population behavior. Frozen production kernels remain bounded analytic/synthetic components, not validated real-world estimators.

38. **Campaign revision.** Latest execution is `1.5.0`; generator/oracle/metrics remain `1.0.0`, runner/typed adapter `1.0.4`, production pipeline/scientific coordinator `1.0.0`. Historical revisions and their evidence remain preserved.

39. **Development-partition status.** Automated predicate status: `HARSH_SCENE_DEVELOPMENT_PARTITION_COMPLETE` (12/12). Superseding scientific Phase D status: `DEVELOPMENT_EXECUTED_METRIC_COMPLETENESS_DEFECT`. Acceptance criteria changed: none.

40. **Ready for held-out synthetic evaluation.** **No.** The automated checkpoint's `held_out_ready=true` is superseded by the Phase D audit because metric completeness, correct-hypothesis oracle matching, transform-specific metamorphic execution, derived safety, and real resource-tier execution are prerequisites. Held-out seeds `91001`-`91012` remain ungenerated and uninspected.

41. **Exact continuation point.** Create additive campaign revision `1.6.0` for the genuine infrastructure repair only. Without changing any frozen family, seed, expectation, tolerance, invariant, or tier: (a) remove family-derived expected categories from actual results; (b) serialize candidate identities/properties needed for evaluation; (c) bind each applicable frozen metric to explicit `MEASURED`, `NOT_APPLICABLE`, or scientifically justified refusal semantics; (d) oracle-match correct top-K outside production; (e) derive safety/numerical metrics from evidence; (f) execute each of the seven transformations and all four resource workloads; then restart all development seeds and full regressions. Stop again before held-out execution.

## Evidence index

- Phase A freeze: `validation/evidence/harsh_scene/v1_5/phase_a_freeze.json`
- Frozen observations: `validation/evidence/harsh_scene/v1_5/development/observations/`
- Evaluation-only truth/oracle: `validation/evidence/harsh_scene/v1_5/development/evaluation_only_hidden_physical_state/` and `evaluation_only_oracle/`
- First-pass actual/evaluation: `validation/evidence/harsh_scene/v1_5/development/first_pass/`
- Determinism/metamorphic/resource/checkpoint: `validation/evidence/harsh_scene/v1_5/development/`
- Superseding Phase D audit: `validation/evidence/harsh_scene/v1_5/development/phase_d_scientific_audit.json`

