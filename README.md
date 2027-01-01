# Framechanics

**Can a phone video tell which object is heavier?**

Framechanics is a local Android research app. Record a scene or import a video, tap **Analyze**, and it saves timestamped image and sound observations with its Results and History. When two moving regions can be followed through a change in motion, it may report a **conditional** mass ratio. When the picture or motion evidence is inadequate, it explains why it withheld the estimate.

On a Nokia C300, the verified v49 app reported ratios for four **constructed** two-disk videos and refused visual motion on a near-black control. The reference program identifies disks by their synthetic colors; the app does not receive those colors or reference values. [Original saved Android records](evidence/v49/records/) · [independent score](evidence/v49/v49_saved_results_score.json) · [device summary](evidence/v49/DEVICE_VALIDATION.md)

[<img src="evidence/v49/v49-H-results.png" width="440" alt="Actual Nokia Results screen for silent synthetic H: initially right appears heavier; left-to-right ratio 0.663 with conditional range 0.572 to 0.762">](evidence/v49/v49-H-results.png)

*Actual phone Results screen restored from History for **silent simulation H**. [Open the full image](evidence/v49/v49-H-results.png). This is a model-dependent image-space result, not a measured physical mass.*

| Clip | Independent color-based reference, initially left / right | Saved phone estimate [conditional range] | Interpretation |
| --- | ---: | --- | --- |
| [A](evidence/v49/records/v49-A.json) | 2.00036 | 1.99746 [1.83802, 2.18022] | Initially left appears heavier. |
| [B](evidence/v49/records/v49-B.json) | 2.00036 | 1.99746 [1.83802, 2.18022] | Same visual result as A; strongest 10 ms sound window moved **400 ms later**. |
| [C](evidence/v49/records/v49-C.json) | 1.00016 | 1.02712 [0.95487, 1.10499] | Range includes 1; neither side is called heavier. |
| [D](evidence/v49/records/v49-D.json) | No usable visual reference | Withheld | Near-black picture; sound measurement retained. |
| [H](evidence/v49/records/v49-H.json) | 0.66606 | 0.66279 [0.57155, 0.76241] | Initially right appears about 1.5 times as heavy, conditionally; no audio. |

The table compares **application output** with a separate decoded-video reference. Its largest relative ratio error is 2.70% across these development motions; that is **not** a general or physical accuracy rate. A and B have identical encoded pictures and different sound timing. The 400 ms observation compares starts of the strongest 10 ms RMS windows, not contact times. [Detailed score and image-space velocity errors](evidence/v49/COMPARISON.md)

## How the estimate works

For an isolated interaction viewed at a common image scale, the two participants' momentum changes should be equal and opposite: `m_left Δv_left + m_right Δv_right ≈ 0`. The object with the smaller velocity change appears heavier under that model. Doubling **both** masses leaves their ratio and the predicted motion unchanged, so this video alone cannot give grams. The app fits velocities from decoded presentation times, profiles a positive left/right ratio against their fit errors, and refuses estimates when body identity, timing, camera stability or the two-body model is unsupported. Its displayed interval accounts for velocity-fit error **conditional on the model**; it does not rule out tracking mistakes or outside forces. [Method and rejection gates](evidence/v49/TECHNICAL_CHANGE.md) · [scientific foundations](docs/SCIENTIFIC_FOUNDATIONS.md)

RC9 produced 126 short image paths in A and B but could not group the disks into an admissible two-object pair. v49 estimates an in-recording brightness background, groups changed pixels, maintains tentative identities through brief gaps **without inventing positions**, and finds the motion change from the pictures. It falls back to the established boundary path or withholds the ratio when its gates fail. [Foreground source](android/app/src/main/java/org/framechanics/app/p12/P12TemporalForegroundReconstruction.kt) · [visual change](android/app/src/main/java/org/framechanics/app/p12/P12VisualChangeLocator.kt) · [relative-mass engine](android/app/src/main/java/org/framechanics/app/p12/P12RelativeMassEngine.kt) · [ratio profile](android/app/src/main/java/org/framechanics/app/p12/P12MomentumRatioProfile.kt)

## Inspect and reproduce

- [Reproduce the archived and independently decoded results](V49_REPRODUCE.md): `python validation/two_object/verify_published_score.py` from a clean environment.
- [Evidence index](evidence/INDEX.md) and [v47–v49 chronology](evidence/v49/CHRONOLOGY.md) include the first failed H run and rejected regressions. A/B/C were reused development cases; H became a development case after its first v47 failure.
- [Architecture](docs/ARCHITECTURE.md), [limitations](LIMITATIONS.md), and [attribution](ATTRIBUTION.md) distinguish implemented observations from physical validation. The [RC9 README](RC9_README_ARCHIVED.md) preserves the earlier public presentation.

Reliable arbitrary-object tracking, physical collision identification, metric velocity, and physical mass accuracy remain **unverified**. No absolute mass is claimed. The verified synthetic positive clips required roughly 133–139 seconds from tap to saved result, including polling and retrieval; speed remains a usability limitation.

I formulated the research question, designed the experiments, tested the app, and directed revisions. ChatGPT and Codex substantially assisted with mathematics, software, and validation.
