# Reproduce archived RC9 evidence

For the current v49 two-object results, use [V49_REPRODUCE.md](V49_REPRODUCE.md). The steps below retain the historical RC9 baseline; RC9's absent A/B/C body pair does not describe v49's later conditional synthetic results.

The included A/B/C/D recordings are **constructed synthetic media**. This page has three distinct verification levels: checking archived RC9 output, independently recomputing from MP4 bytes, and building/running Android code. Only the original [RC9 device receipt](evidence/rc9/RC9-device-validation.json) and [screens](evidence/rc9/) document the historical phone execution. Running a Python script here is **not** a fresh app test.

## 1. Check the retained app output, no extra packages

From this repository root, with Python 3.10+:

```text
python tools/verify_archived_ab.py
```

The script checks A/B/C/D whole-file hashes against [the supplied fixture specification](testdata/synthetic_abcd/verification/encoded_inputs.json), reads the [path-free extract of persisted RC9 output](evidence/rc9/archived_app_outputs_selected.json), and checks A's and B's strongest bins at 1.500–1.510 and 1.900–1.910 s, the +400 ms difference, and D's low-light refusal. It prints `PASS` on agreement and exits nonzero otherwise. It does not verify that a newly installed APK would give the same result; the retained source-file SHA-256 values in the extract identify where the fields originated.

## 2. Independently decode A/B audio

Install Python 3.10+, NumPy and PyAV (which relies on FFmpeg libraries). No Android SDK is needed.

```text
python -m pip install numpy av
python tools/recompute_rms_pyav.py
```

Expected peak bins are **A 1500–1510 ms**, **B 1900–1910 ms**, giving **B−A = +400 ms**. The script decodes the included MP4s and computes digital RMS itself, then compares the bin-start shift with archived RC9 fields. The independent amplitudes can differ slightly from Android's decoder/sample representation. A peak bin measures an amplitude interval, not a sound onset or physical contact.

The kit's original [check_inputs.py](testdata/synthetic_abcd/verification/check_inputs.py) additionally checks encoded-stream and render-specific synthetic truths; it requires NumPy, `ffmpeg` and `ffprobe` on PATH. Its synthetic center extraction is specific to these generated shapes and is not Framechanics tracking.

## 3. Inspect conditional mechanics and failure cases

The [P12 2:1 fixture truth](testdata/p12_e2e/p12_mass_ratio_2_to_1.truth.json) specifies `Δv_A=-30` and `Δv_B=+60 px/s`; the isolated two-body ratio is 2. The [P22 rebound fixture](testdata/p22_e2e/p22_wall_impact_rebound.truth.json) specifies 60→−30 px/s, giving effective normal restitution 0.5 under its constructed assumptions. The [P12](evidence/physics/P12MassRatioMediaEndToEndTest-RC9-device-log.txt) and [P22](evidence/physics/P22WallImpactMediaEndToEndTest-RC9-device-log.txt) selected RC9 device logs record pass/fail, **not the exact app estimates**. The corresponding [Android tests](android/app/src/androidTest/java/org/framechanics/app/p12/P12MassRatioMediaEndToEndTest.kt) use fixture truth only after app analysis and accept estimates within a declared tolerance **or** interval coverage. Do not use the truth JSON as if it were Results.

The [bottle audit](evidence/tracking/P27-original-feature-attribution-evaluation.json) is an independent real-recording reference: 0/7 final selected frames and 3/7 overlap for a separate offline multi-candidate evaluator. The raw personal recording is intentionally absent from this public snapshot, so this audit is inspectable but cannot be freshly replayed from this package.

## 4. Build the Android snapshot

The retained [Gradle configuration](android/app/build.gradle.kts) targets app ID `org.framechanics.app`, version code 42, JDK 17, compile/target SDK 36, min SDK 29, Android Gradle Plugin 8.13.0 and Kotlin 2.2.21. The [wrapper](android/gradle/wrapper/gradle-wrapper.properties) pins Gradle 8.13 and its distribution checksum. No private local path is required by the checked-in build configuration. Set `ANDROID_HOME` or a local, untracked `android/local.properties`.

From `android/`:

```text
./gradlew :app:assembleDebug
# On Windows: gradlew.bat :app:assembleDebug
```

Gradle first resolves dependencies from the configured public repositories, so `--offline` is appropriate only after they are cached. The publication snapshot has **not** been freshly built: the Windows host had about 3.49 GiB free commit, below the established 4 GiB hard floor and 6 GiB projected-build requirement. The earlier P34 build/lint and selected tests were run against the source baseline before this snapshot. [Source scope](evidence/rc9/SOURCE_SCOPE.md) documents the three excluded private-evidence JVM tests. The prepared [GitHub Actions workflow](.github/workflows/ci.yml) has not yet run remotely and is not evidence of a passing build.

## 5. What would a new device run add?

A fresh device execution would need a compatible local build, a test device, and separate preservation checks. The historical device run imported A/B/C/D, opened Results and reopened History; actual times were A 44.59, B 43.68, C 63.65 and D 43.77 seconds. Those are single-run Analyze times. Current screenshots and JSON are **archived output**, not a live service. This publication package contains no signing key, private recording or phone backup.
