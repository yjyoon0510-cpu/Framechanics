# RC9 validation and performance

The installed app is `org.framechanics.app` version code 42 / `0.9.0-release-candidate.9`. Its APK SHA-256 is `FDDAAB9BAC23E154799DA04E1E90406F3C5568BAC1DAA0421ACDC7A447E6D03D`; the matching instrumentation APK and signer are identified in `RC9-device-validation.json` in the deliverables folder. Installation was a non-destructive in-place update.

| Gate | Observed result | Scope |
|---|---|---|
| Host build and lint | Passed | Safeguarded P34 build |
| JVM tests | 84/84 passed | Selected regression classes; full RC9 suite not run |
| Android instrumentation | 24/24 passed | Eight selected classes, including production media, History, navigation, lifecycle and storage |
| Actual A/B audio shift | +400 ms, 0 ms bin-boundary error | Synthetic media, decoded on the installed app |
| Low-light D | Zero visual trajectories; visual motion withheld | Synthetic near-black control |
| Device data | 2,194 original files present, 0 changed | Hash comparison after additional replays |
| Recent app stability | Zero Framechanics fatal exceptions or ANRs found | Recent logcat window, not a lifetime guarantee |

| Synthetic clip | RC8 Analyze | RC9 Analyze | RC9 sampled PSS |
|---|---:|---:|---|
| A | 53.98 s | 44.59 s | 137.5 MiB, one post-analysis sample |
| B | 58.30 s | 43.68 s | 102.8 MiB, one post-analysis sample |
| C | 71.29 s | 63.65 s | 121.3 MiB sampled maximum |
| D | 34.48 s | 43.77 s | 121.0 MiB sampled maximum |

Bright A/B/C average: 61.19 s on RC8, 50.64 s on RC9 (17.2% lower across single runs). D was slower. Sampled PSS is not a true peak. The fresh RC9 A CPU profile collected 6,485 samples, zero lost; the largest named production symbols were `GrayFrame.value` (5.60% self) and `SparseFeatureTracker.patchResidual` (2.90% self), while the direct luma sampler was 0.60%. These percentages are CPU self samples, not wall-time stage totals.

The finish directive notes 66 earlier full-suite JVM failures. No per-test reconciliation is present in the RC9 receipt; their production-versus-harness cause remains unresolved. The selected passes cannot be described as a complete-suite pass. Physical body tracking, metric velocity, collision and mass accuracy remain unverified.

An additional exact pixel-indexing edit was investigated for the tracker, but the Windows machine had only about 4.0–4.2 GiB free commit during the final pass, below the established two-sample 6 GiB prebuild requirement. It was not built, installed, timed or accepted. RC9 is retained as the fastest **device-verified** candidate; the table above is the measured before/after comparison for the prior RC8→RC9 luma optimization. No performance benefit is claimed for the untested edit.

After repository cleanup, the current launcher verified that the 399 build inputs in its D: staging workspace matched the repository, then stopped before Gradle because two Windows samples measured only 3.51 and 3.52 GiB free commit. The launcher and source path wiring therefore ran, but this was **not a fresh post-cleanup build or test pass**. The installed and packaged RC9 APK is still the earlier device-verified binary.

The four supplied MP4 whole-file hashes were rechecked against `verification/encoded_inputs.json` after cleanup: A/B/C/D all matched. A fresh invocation of the kit's deeper `check_inputs.py` could not start because `ffprobe` is absent from this Windows PATH. Its earlier independent reference results remain recorded separately; this failed invocation is not counted as a new verifier pass.

The reorganized repository's 399 Android build inputs were compared by SHA-256 with the original device-verified RC9 build manifest: **399/399 byte-identical**, 0 missing. This verifies that cleanup did not change production source or Gradle inputs. It does not replace the blocked fresh build.
