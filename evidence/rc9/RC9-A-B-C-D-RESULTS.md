# RC9 device results and scientific limits

## Candidate and validation scope

Framechanics `0.9.0-release-candidate.9` (version code 42, application ID `org.framechanics.app`) was installed in place on the Nokia C300. The matching test package is `org.framechanics.app.test`; both use signing-certificate SHA-256 `CE70EFB31B8B1D82418666174839036E1A4C713951F0C2838D3C5B17037D614F`. App APK SHA-256: `FDDAAB9BAC23E154799DA04E1E90406F3C5568BAC1DAA0421ACDC7A447E6D03D`. Test APK SHA-256: `1B98408BB1337BF03830BC4C03CF97F92E22FC769F3DC70CB956CD7D1F1626E6`. Build source manifest: 399 files, workspace matched repository, SHA-256 `584DD05965C9FFC21E9027702916D141418944F41072B98C6292D75A42D54066`.

The P34 safeguarded host build and lint passed, as did 84 selected JVM tests (84 passed, 0 failed, 0 skipped). The on-device regression suite passed 24/24 instrumentation tests across eight classes, including imported-media regression (5), conditional mass-ratio fixtures (4), wall impact (2), preserved camera-recording replay (1), camera return (1), history/lifecycle (2), storage integrity (1), and production raw-media submission (8). These establish functional behavior only.

## P7 full-frame transfer optimization

RC8 copied each decoded full-resolution Y plane into a full-size array and immediately downsampled it to the tracker’s 320x180 raster. RC9 uses the existing stride- and crop-aware sampler to write that same center-sampled analysis raster directly, and records the source crop dimensions and source-to-analysis scale. The selected parity test passed as part of the host suite.

I imported the four synthetic finish-kit videos again through Android's normal document picker and compared the complete serialized trajectory, numerical measurement and refusal arrays against RC8. All four arrays matched exactly per clip. A/B retained 126 identical visual trajectories and identical measurement arrays even though their source-unresolved audio event centers differ by exactly 400,000 microseconds. This supports implementation parity and audio-independent visual sampling; it does not validate physical-object identity.

| Input | RC8 analysis | RC9 analysis | RC9 trajectories / measurements | Sampled PSS during RC9 analysis* |
|---|---:|---:|---:|---:|
| A | 53.98 s | 44.59 s | 126 / 189 | one post-analysis sample: 137.5 MiB |
| B | 58.30 s | 43.68 s | 126 / 201 | one post-analysis sample: 102.8 MiB |
| C | 71.29 s | 63.65 s | 142 / 202 | sampled maximum: 121.3 MiB |
| D | 34.48 s | 43.77 s | 0 / 9 | sampled maximum: 121.0 MiB |

The three illuminated clips averaged 61.19 seconds on RC8 and 50.64 seconds on RC9, a 17.2% reduction across these single runs. The dark clip took 9.29 seconds longer on RC9. These are short, synthetic, single-device runs; performance varies, and the change did not improve every case. Even the 44–64 second bright-scene times for three-second clips remain a substantial user-facing delay. PSS values are periodic samples, not guaranteed process peaks; A/B were only sampled after completion.

A fresh RC9 A analysis on Nokia C300 was profiled with 65 seconds of `simpleperf` CPU-cycle sampling: 6,485 samples, zero lost. The largest named production symbols were visual pixel access (`GrayFrame.value`, 5.60% self) and sparse feature patch comparison (`SparseFeatureTracker.patchResidual`, 2.90% self). `StridedLumaSampler.sample`, the RC9 optimization site, was 0.60% self. An unexpanded ART JNI trampoline accounted for 18.86%; string/JSON parsing also appeared. These are self-sample shares, not an additive wall-time decomposition or proof that one stage takes a given number of seconds. The profile does not expose a clear, low-risk second optimization with a defensible end-to-end benefit, so the verified RC9 code is frozen. The sanitized profile summary is `validation/performance/rc9_a_cpu_profile.json`; the raw device report stays private.

## Actual app observations

| Input | App event interval / center | RMS strongest 10 ms bin | App result and limits |
|---|---|---|---|
| A | 1.496146–1.506812 s / 1.501479 s | 1.500–1.510 s, 0.42094 normalized full scale | Feature trajectories and image-space fits; no admissible physical body pair. |
| B | 1.896146–1.906812 s / 1.901479 s | 1.900–1.910 s, 0.42196 normalized full scale | Same video trajectory arrays as A despite the shifted audio; no admissible physical body pair. |
| C | 1.496146–1.506812 s / 1.501479 s | 1.500–1.510 s, 0.42094 normalized full scale | Candidate image motion, but no admissible body pair. |
| D | 1.496146–1.506812 s / 1.501479 s | 1.500–1.510 s, 0.42094 normalized full scale | Zero visual trajectories; `IMAGE_MOTION_INSUFFICIENT_LOW_LIGHT` remains withheld. |

The RMS value is normalized sample full scale, not dB SPL. An RMS peak is not a collision, onset, resonance or source identity. Feature tracks are not physical-body identities. RC9 withholds absolute mass, force and energy; without scale it withholds metric kinematics. Its UI explicitly labels physical accuracy `UNVALIDATED`.

## Quantitative A/B audit

The preregistered statistic is the unique maximum of nonoverlapping 10 ms RMS bins on decoded container-audio presentation time. The independently decoded synthetic reference places A's maximum in [1.500, 1.510] s and B's in [1.900, 1.910] s. RC9 reports those exact bins, each with 480 decoded sample frames and no tie, so the bin-boundary error is 0 ms on both clips. The measured B−A difference between corresponding bin starts (or centers) is **+400 ms**; error against the independent +400 ms encoded shift is **0 ms**. A bin is a 10 ms time range, not a confidence interval or an onset estimate. If the two within-bin times are unknown, their possible difference is [390, 410] ms.

The app separately reports source-unresolved acoustic candidate centers at 1.501479 s (A) and 1.901479 s (B), each with a retained ±5.333 ms interval. Their shift is also +400 ms. Against the independent decoded 10%-of-peak onset at 1.500021/1.900021 s, each candidate center is +1.458 ms later; the onset lies inside both app intervals. This comparison checks timing on this synthetic tone only. The two methods define different signal statistics, and neither identifies a physical contact or sound source.

C and D reproduce A's exact maximum RMS bin and candidate interval because their encoded AAC is byte-identical to A's. A and B have byte-identical encoded H.264, and RC9 saved the same 126 visual trajectory arrays for them. The application did not reconstruct the reference disks as admissible bodies in A/B/C. Thus image-space feature velocities are real computed outputs, but their error against the verifier's disk velocities cannot be scored as physical-object velocity error. D retained no visual trajectory and explicitly withheld visual motion because its decoded frames were near black.

The Results screen already displays the RMS bin, its unit, sample count, timeline coverage and clock caveat, plus the acoustic interval and refusal. No production presentation correction is justified by this audit.

## Independent synthetic reference (not app output)

The kit verifier independently segments rendered disk colors and fits centers to presentation times at 640x360. It reports A/B teal velocities +149.993 px/s before and +30.007 after, orange -90.003 and +150.010; C teal +149.995 and -30.004, orange -89.998 and +90.029. Under the verifier's imposed isolated-collinear model, its ideal ratios are 2.00036 (A/B) and 1.00016 (C). These are synthetic raster references, not physical measurements or app object tracks. RC9 did not associate a defensible body pair with the reference disks, so object detection recall, identity continuity, localization error, physical velocity error, collision accuracy and mass accuracy remain UNVERIFIED.

## Preservation, failures and release assessment

Before RC9 installation, all 2,194 app-specific external files were hashed and copied into a recoverable tar archive. A separate read-only tar of the app-private data directory was also created. The external archive contains all 2,194 files in the preinstall hash inventory. After installation, tests and A/B/C/D replays, every one of those 2,194 files remained present and byte-identical; 134 new test/replay files were added. No uninstall, data clear or replacement of source recordings occurred. The same installed package and signer remained in place. Post-run logcat contained no Framechanics crash or ANR.

Following additional RC9 performance replays, the final file inventory was 2,339 external files: all 2,194 baseline files still present and byte-identical, 145 new files total. The installed package remained code 42 / `0.9.0-release-candidate.9`; recent logcat again showed zero Framechanics fatal exceptions or ANRs. The original RC9 validation receipt retains the earlier 134-new-file checkpoint, and the final inventory is a later preservation check.

**RC9 is the best verified local candidate, but it is not ready as a scientifically validated final release.** The direct-sampling optimization gives exact output parity and a promising but incomplete bright-scene latency reduction. It does not fix the dominant scientific blocker: A/B/C still yield feature and region evidence without an admissible physical-object pair, and D appropriately refuses visual motion. No independent physical experiment established tracking, metric velocity, collision or mass accuracy. The synthetic suite and passing functional tests do not close that evidence gap.

The 84 host tests were a selected suite, and the 24 Android tests were selected device regressions. A complete JVM suite was not run on RC9. The finish directive refers to 66 earlier full-suite failures, but this RC9 receipt does not contain a per-test reconciliation; those failures remain **unresolved and unclassified as to production versus harness cause**. They are not counted as passing tests or attributed to RC9 without evidence.
