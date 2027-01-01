# Reproduce the v49 public evidence

This is a clean-checkout procedure for **constructed-video software evidence**. It does not rerun an Android phone analysis or validate physical mass. The original saved [Android records](evidence/v49/records/), [A–D MP4s](testdata/synthetic_abcd/media/), [silent H MP4](testdata/synthetic_two_object_h/H.mp4), [independent score](evidence/v49/v49_saved_results_score.json), and [screens](evidence/v49/) are checked in. H's first v47 failure and v48 regression are [preserved](evidence/v49/development/).

## Check archived RC9 and recompute v49 references

Use Python 3.12. The v49 publication check was run in a fresh Windows Python 3.12.6 environment with NumPy 2.6.0, OpenCV headless 5.1.0.95 and Pillow 13.0.0. The pinned [requirements](validation/two_object/requirements.txt) are also installed by CI. Create the environment **outside** this checkout and run from the repository root:

```text
python -m venv PATH_TO_EXTERNAL_VENV
PATH_TO_EXTERNAL_VENV/Scripts/python -m pip install -r validation/two_object/requirements.txt
PATH_TO_EXTERNAL_VENV/Scripts/python tools/verify_archived_ab.py
PATH_TO_EXTERNAL_VENV/Scripts/python validation/two_object/verify_published_score.py
```

On macOS/Linux use `PATH_TO_EXTERNAL_VENV/bin/python` in place of `Scripts/python`. `verify_archived_ab.py` checks the old RC9 selected extract and original A–D file hashes. `verify_published_score.py` verifies all five original media hashes against their saved Android records, recomputes independent color-center references, compares **exact keys, IDs, counts and classifications** with the archived v49 score, and compares floating-point fields with relative tolerance `1e-6` and absolute tolerance `1e-5`. It also checks A/B visual equality and the +400,000 µs RMS-bin shift, C's interval crossing one, D's zero visual paths with retained sound, H's absent audio, pre/post samples for each positive body, and the ordered <10% synthetic ratio-error criterion. The reference program knows the rendered colors; [production Android code](android/app/src/main/java/org/framechanics/app/) does not.

To inspect the freshly calculated JSON directly:

```text
PATH_TO_EXTERNAL_VENV/Scripts/python validation/two_object/score_saved_results.py evidence/v49/manifest.json
```

The [original kit verifier](testdata/synthetic_abcd/verification/check_inputs.py) can additionally inspect encoded streams with NumPy, `ffmpeg` and `ffprobe`. The kit's expected values are [here](testdata/synthetic_abcd/verification/encoded_inputs.json). To test the H generator, pass an **unused path outside this checkout** to [generate_silent_holdout.py](validation/two_object/generate_silent_holdout.py). It refuses to overwrite. Different encoders can yield different bytes; keep the supplied H MP4 as the scored original.

## Android source and historical device evidence

The [Android wrapper](android/gradlew) pins the Gradle distribution; [app configuration](android/app/build.gradle.kts) declares version code 49, SDK versions and test dependencies. With JDK 17 and Android SDK 36 installed and dependencies available, a new debug build can be requested from `android/` with `./gradlew :app:assembleDebug` or `gradlew.bat :app:assembleDebug` on Windows. The normal [CI workflow](.github/workflows/ci.yml) runs selected source build, lint, host tests and the above Python checks. A new APK may differ byte-for-byte from the historical device APK because signing and build environment affect it.

The [v49 device summary](evidence/v49/DEVICE_VALIDATION.md) describes the original guarded P39 build, selected phone tests, persistence and integrity evidence. Running Python here is a **fresh public-source reference check**, not a new Android test. The sanitized public tree omits private-evidence host tests; [source scope](V49_SOURCE_SCOPE.md) explains that boundary. No APK or private phone backup is distributed here.
