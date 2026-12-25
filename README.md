# Framechanics

*What physical information can a smartphone recording reveal about a collision?*

Framechanics is a native, local Android research app that preserves a recording, extracts timed audio and image observations, and reports conditional physical estimates only when its evidence gates allow them. I began the project after learning about characteristic atomic frequencies in physics class and asking whether frequency could reveal absolute mass. Research into the difference between atomic transitions and mechanical resonance led me to audiovisual inverse mechanics: an ideal resonance frequency depends on **effective stiffness and mass together**, so sound alone generally cannot resolve grams.

The verified RC9 app measured a deliberately introduced **400 ms audio delay** across two synthetic videos with identical video content. It also withheld image-motion claims on a near-black control while retaining audio measurements. Constructed video fixtures reached conditional mass-ratio and restitution paths. **Reliable real-object identity, metric collision accuracy, and physical mass accuracy remain unverified.** [Scientific foundations](docs/SCIENTIFIC_FOUNDATIONS.md) · [Actual Results audit](evidence/rc9/RC9-A-B-C-D-RESULTS.md)

<img src="evidence/rc9/RC9-A-Results-screen.png" width="320" alt="Actual RC9 Results screen for synthetic clip A, showing the measured RMS interval and explicit physical-accuracy warning">

*Original Nokia C300 screenshot, synthetic A. It is a long Results view, not a mockup. The Maker Portfolio video is submitted separately through SlideRoom.*

## Results at a glance

| Question | Recorded observation | Scope |
| --- | --- | --- |
| Can the app measure a controlled audio delay? | Its strongest 10 ms RMS windows were **1.500–1.510 s** (A) and **1.900–1.910 s** (B): **+400 ms**, matching a separately decoded reference at the bin-start level. [Archived app fields](evidence/rc9/archived_app_outputs_selected.json) · [independent PCM result](evidence/rc9/independent_ab_pcm_rms.json) · [screens](evidence/rc9/) | Synthetic digital timing; neither peak is a verified contact time. |
| Does poor lighting suppress unsupported vision? | D had **0** visual trajectories and `IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT`; audio remained available. [D screen](evidence/rc9/RC9-D-Results-screen.png) · [archived fields](evidence/rc9/archived_app_outputs_selected.json) | Synthetic near-black control. |
| Do conditional physics paths execute? | **4/4** P12 and **2/2** P22 selected media fixture tests passed, including ambiguous-scene refusals. [P12 log](evidence/physics/P12MassRatioMediaEndToEndTest-RC9-device-log.txt) · [P22 log](evidence/physics/P22WallImpactMediaEndToEndTest-RC9-device-log.txt) | Constructed MP4s; logs do not contain exact inferred values. No real-world accuracy claim. |
| Can it identify a bottle in a retained real recording? | Original selected region overlapped the independently annotated bottle on **0/7** visible frames; two selections were static door/wood. [Audit](evidence/tracking/evaluation_report_v1.json) · [contact sheet](evidence/tracking/P26-original-candidate-contact-sheet.png) | Documented failure. An offline 15-candidate evaluator found overlap on 3/7 frames, leaving four uncovered. [Experiment](evidence/tracking/bounded_retention_evaluation_20261025.json) |
| Did RC9 improve Analyze time? | A/B/C single-run mean changed **61.19→50.64 s** from RC8 to RC9; dark D slowed **34.48→43.77 s**. [Device receipt](evidence/rc9/RC9-device-validation.json) · [performance notes](evidence/rc9/VALIDATION_PERFORMANCE.md) | One Nokia run per clip, not a statistical benchmark. |

![Independent PCM reference and archived RC9 A/B RMS timelines; the peak windows differ by 400 ms](visuals/acoustic_timing.svg)

*Plot generated from [archived app fields](evidence/rc9/archived_app_outputs_selected.json) and [an independent decode](evidence/rc9/independent_ab_pcm_rms.json). The displayed windows are 10 ms wide. [A and B are synthetic](testdata/synthetic_abcd/KIT_PROVENANCE.md) and have identical rendered video.*

## From recording to a defensible result

![RC9 implemented processing path from local media through observations, hypotheses, conditional inference and results](visuals/architecture.svg)

*This diagram follows [production source](docs/ARCHITECTURE.md). Offline evaluators and synthetic references are outside the app.* The app keeps media locally, decodes audio samples and video frames with presentation timestamps, and derives separate acoustic and image observations. Image features and coherent regions are **hypotheses**, not identified physical bodies. A conditional mechanics stage checks participant continuity, timing, geometry and motion fits before presenting a model-dependent result. Results includes units, intervals, provenance and explicit withheld quantities; History reopens persisted analyses. The [implementation walkthrough](docs/IMPLEMENTATION_WALKTHROUGH.md) follows real values and code paths.

The scientific distinction matters. For an isolated two-body interaction, measured velocity *changes* can constrain a relative mass ratio under suitable assumptions; multiplying both masses by the same factor leaves the ideal motion unchanged. Absolute mass needs an independent scale or calibrated physical constraint. A sound spectrum supplies candidate frequencies, but a frequency can belong to the body, surface, room or microphone chain. [Identifiability illustration](visuals/identifiability.svg) · [assumptions and derivations](docs/SCIENTIFIC_FOUNDATIONS.md)

## Engineering investigations

### Bottle versus background

The P26/P27 real recording audit found that sparse features were admitted in all seven reviewed visible frames, but only five supported the residual-region stage, three supported an eligible candidate, and **none** supported the final selected bottle track. The original [contact sheet](evidence/tracking/P26-original-candidate-contact-sheet.png) includes later static door/wood selections. [Stage counts](evidence/tracking/P27-original-feature-attribution-evaluation.json) · [annotations](evidence/tracking/manual_visible_object_annotations_v1.json)

![Original P26 candidate contact sheet from the retained bottle recording](evidence/tracking/P26-original-candidate-contact-sheet.png)

*Original diagnostic image from a real indoor recording. The marked motion region is not evidence of bottle identity. The source recording is not distributed here.*

An offline evaluator retained 15 eligible candidates and found bottle overlap in **3/7** reviewed frames, versus **0/7** for its single winner. This demonstrated information loss from early selection, not solved tracking. RC9 production [retains up to 16 anonymous candidates](android/app/src/main/java/org/framechanics/app/p6/P6ProductSubmitController.kt), but the offline 3/7 score was **not measured for RC9's device output** and four frames still lacked candidate overlap. [Experiment record](evidence/tracking/bounded_retention_evaluation_20261025.json) · [stage figure](visuals/tracking_stage.svg)

### Refuse image motion in near-black media

Early image features could be misread as motion when there was too little illumination. The [source correction](evidence/development/diff-near-black-refusal.patch) admits a low-light refusal before visual motion is promoted; the [D device result](evidence/rc9/RC9-D-Results-screen.png) retained acoustic observations while reporting zero visual trajectories. A bright-scene regression is included in the selected device evidence, but this does not calibrate a universal lighting threshold. [Decoded D still](visuals/D-frame45-decoded.png) · [output definition](docs/OUTPUT_REFERENCE.md)

| Supplied synthetic D, decoded frame | Actual RC9 D Results on Nokia |
| --- | --- |
| ![Near-black decoded frame from D](visuals/D-frame45-decoded.png) | ![Original RC9 result screen withholding visual motion on D](evidence/rc9/RC9-D-Results-screen.png) |

*The left image is a decoded synthetic input frame; the right is an unaltered app screenshot. [Provenance](visuals/README.md)*

### A/B timing as an independent control

The bounded [PCM RMS timeline](android/app/src/main/java/org/framechanics/app/p6/P6RmsTimeline.kt) was introduced in the [RC8 source diff](evidence/development/diff-acoustic-rms-timeline.patch). RC9's persisted A/B results give the same 400 ms bin-start difference as the independently decoded files. This validates the tested digital timing path, while the acoustic candidate's **source and physical contact offset remain unknown**. [Reproduce the arithmetic](REPRODUCE.md) · [timeline plot](visuals/acoustic_timing.svg)

![Decoded frame from synthetic A; B has identical rendered video frames](visuals/A-frame45-decoded.png)

*Decoded frame 45 from A. The independent [kit specification and verifier](testdata/synthetic_abcd/verification/encoded_inputs.json) establish A/B's video identity; the sound delay is the intended changed variable.*

### Direct luma sampling and measured cost

The [RC9 diff](evidence/development/diff-rc9-direct-luma.patch) removed a redundant full-resolution Y-plane copy in [visual extraction](android/app/src/main/java/org/framechanics/app/p6/P7BoundedVisualTrackletExtractor.kt). The A/B/C mean fell 17.2% on single runs, while D regressed by 9.29 s. Serialized result arrays matched RC8 for A/B/C/D. No broader speed claim follows from these four runs. [Performance chart](visuals/performance.svg) · [receipt](evidence/rc9/VALIDATION_PERFORMANCE.md)

![Original single-run Nokia Analyze times for RC8 and RC9 on synthetic A through D](visuals/performance.svg)

## Explore the code

| Implementation | Why it matters |
| --- | --- |
| [P6RmsTimeline.kt](android/app/src/main/java/org/framechanics/app/p6/P6RmsTimeline.kt), [P6AudioEvidenceReader.kt](android/app/src/main/java/org/framechanics/app/p6/P6AudioEvidenceReader.kt) | Decode and accumulate PTS-aligned, normalized sample RMS bins. |
| [BoundedAcousticAnalyzer.kt](android/app/src/main/java/org/framechanics/app/p6/BoundedAcousticAnalyzer.kt), [GeneralizedLocalAcousticInference.kt](android/app/src/main/java/org/framechanics/app/gate6/generalized/GeneralizedLocalAcousticInference.kt) | Produce transient and spectral/modal **candidates** without claiming a physical source. |
| [P7BoundedVisualTrackletExtractor.kt](android/app/src/main/java/org/framechanics/app/p6/P7BoundedVisualTrackletExtractor.kt), [P23DominantMotion.kt](android/app/src/main/java/org/framechanics/app/p23/P23DominantMotion.kt) | Build sparse feature tracks and score anonymous motion regions; the former contains the direct-luma optimization. |
| [P6ProductSubmitController.kt](android/app/src/main/java/org/framechanics/app/p6/P6ProductSubmitController.kt) | Apply dark-scene admission, bounded candidate retention, conditional analysis, Results wording and persistence. |
| [P12RelativeMassEngine.kt](android/app/src/main/java/org/framechanics/app/p12/P12RelativeMassEngine.kt), [P22WallImpactEngine.kt](android/app/src/main/java/org/framechanics/app/p22/P22WallImpactEngine.kt) | Fit assumption-gated ratio/restitution estimates and refuse unsupported cases. |
| [P12 media test](android/app/src/androidTest/java/org/framechanics/app/p12/P12MassRatioMediaEndToEndTest.kt), [P22 media test](android/app/src/androidTest/java/org/framechanics/app/p22/P22WallImpactMediaEndToEndTest.kt) | Send constructed MP4s through import, decode, reconstruction, analysis and persistence. |

## Reproduce and inspect

With Python 3.10+ and no Android tools, run `python tools/verify_archived_ab.py` to hash the synthetic inputs and check the **archived** app's A/B timing and D refusal. For a fresh independent PCM calculation, install NumPy and PyAV and run `python tools/recompute_rms_pyav.py`. These commands do **not** execute the app. [Exact steps and expected output](REPRODUCE.md)

The Android project uses JDK 17, SDK 36, Gradle 8.13, AGP 8.13.0 and Kotlin 2.2.21. Build from [`android/`](android/) with `./gradlew :app:assembleDebug` (or `gradlew.bat` on Windows). The publication snapshot itself has **not** received a fresh Gradle build because the local Windows commit-memory gate was below its safe threshold. The retained P34 receipt records the earlier verified RC9 build, lint, **84/84 selected JVM tests** and **24/24 selected Android tests**. A complete RC9 JVM suite was not run; **66 earlier full-suite failures are unreconciled**. The [narrow CI workflow](.github/workflows/ci.yml) is prepared but has not run remotely. [Source scope](evidence/rc9/SOURCE_SCOPE.md) · [validation record](evidence/rc9/VALIDATION_PERFORMANCE.md)

## Status, provenance and authorship

RC9 is a device-verified research candidate with useful digital acoustic measurements, conditional constructed-fixture behavior, local recording/import/History, and explicit scientific refusals. It is **not** an independently validated instrument for real-object tracking, collision identification, metric velocity, restitution on real objects, or mass. [Limitations](LIMITATIONS.md) · [term-by-term Results reference](docs/OUTPUT_REFERENCE.md)

This is a sanitized RC9 **source snapshot**, not a rewritten Git history. The original RC9 source commit is `a453352aa7e1586d0ab7cdeb49c9c826acea6e31`; source integrity and omissions are documented in [SOURCE_SCOPE.md](evidence/rc9/SOURCE_SCOPE.md). [Development timeline](docs/DEVELOPMENT_HISTORY.md) and [evidence index](evidence/INDEX.md) identify authentic diffs, diagnostics and original hashes.

**I originated the question, researched the mechanisms, set scientific and functional requirements, examined results, tested on physical devices, and directed revisions. ChatGPT and Codex substantially assisted mathematical formulation, architecture, implementation, debugging, validation, documentation and presentation.** [Full attribution and dependencies](ATTRIBUTION.md). RC9's scientific limitations remain [explicit](LIMITATIONS.md); this repository grants no additional open-source license.
