# Scientific foundations: observations before interpretations

This page describes the **RC9 production path** and its limits. Longer [research specifications](SCIENTIFIC_SPEC.md) contain intended models that are not all implemented or validated. A model equation below is a conditional relationship, not a claim that RC9 established every variable from real media. [Architecture](ARCHITECTURE.md) · [Results terms](OUTPUT_REFERENCE.md)

![Theoretical resonance and collision scale ambiguities](../visuals/identifiability.svg)

*Theoretical illustration, not fitted data. Figure source: [render_figures.py](../tools/render_figures.py).*

## Mechanical resonance and the original mass question

For one ideal linear mode, `f = (1/2π)√(k_eff/m_eff)`, with `k_eff` in N/m and `m_eff` in kg, giving `f` in Hz. If both effective stiffness and effective mass are multiplied by the same positive factor, `f` is unchanged. A recorded peak also mixes excitation, body response, supporting surface, room and microphone response. Thus even a correctly measured peak frequency cannot by itself determine object mass.

RC9 [analyzes bounded frequency-domain components](../android/app/src/main/java/org/framechanics/app/gate6/generalized/GeneralizedLocalAcousticInference.kt) and presents them as **source-unresolved acoustic modal observations** with frequency intervals. The A screenshot shows components near 984, 2280 and 2760 Hz, but no independently identified body mode. Their intervals are algorithmic signal ranges, not a calibrated posterior over material or mass. The supplied A/B/D clips test timing and withholding, not mechanical resonance truth. See [the original Results screen](../evidence/rc9/RC9-A-Results-screen.png).

## Decoded audio, RMS and transients

For one 10 ms bin containing `N` decoded sample frames and `C` channels, RC9's normalized statistic is `RMS = √[(1/N) Σ_n (1/C) Σ_c x[n,c]²]`. `x` is digital full-scale amplitude, so this is dimensionless; it is **not** sound pressure in pascals or calibrated dB SPL. The [PCM reader](../android/app/src/main/java/org/framechanics/app/p6/P6AudioEvidenceReader.kt) supplies sample time and channel mean-square to the [timeline accumulator](../android/app/src/main/java/org/framechanics/app/p6/P6RmsTimeline.kt), which groups by 10,000 µs presentation-time bins, tracks gaps/reorder and retains a whole-stream maximum even if stored waveform bins reach their bound.

The synthetic A/B inputs have identical rendered frames and B's audio was deliberately delayed 400 ms. RC9's strongest windows began at 1.500 and 1.900 s. A separate PyAV decode recovered the same window starts. This gives **0 ms difference between two bin-start shifts for these files**, not 0 ms uncertainty in physical contact timing: bin width is 10 ms, the acoustic source is unresolved, and microphone propagation or recording delays would matter in a real scene. [Archived app fields](../evidence/rc9/archived_app_outputs_selected.json) · [independent decode](../evidence/rc9/independent_ab_pcm_rms.json) · [reproduce](../REPRODUCE.md)

The [bounded transient analyzer](../android/app/src/main/java/org/framechanics/app/p6/BoundedAcousticAnalyzer.kt) uses short-window energy change and spectral features to nominate acoustic event intervals. A loud interval, spectral peak or transient is not automatically a collision. The displayed A/B transient centers also differ by 400 ms, but they use a different statistic from the RMS maximum and have no verified contact/source assignment. D retains these acoustic observations while image motion is refused.

## Image trajectories, projection and time

A pixel position `(u,v)` is a projected image coordinate. Its change is in pixels; dividing a fitted change by decoded frame presentation-time difference gives px/s. A world velocity in m/s requires a measured scene scale or camera/geometry calibration and a supported motion plane or depth model. Camera translation, rotation, perspective, parallax, rolling-shutter readout, exposure and motion blur can alter apparent position. [Android MediaCodec BufferInfo](https://developer.android.com/reference/android/media/MediaCodec.BufferInfo) describes presentation timestamps; [CaptureResult](https://developer.android.com/reference/android/hardware/camera2/CaptureResult) exposes camera timing/skew metadata where available. These references were consulted for publication explanation, not asserted as historical design sources.

RC9 [samples decoded luma and builds sparse feature tracklets](../android/app/src/main/java/org/framechanics/app/p6/P7BoundedVisualTrackletExtractor.kt). [P23 motion-region scoring](../android/app/src/main/java/org/framechanics/app/p23/P23DominantMotion.kt) compares motion with estimated background behavior. [P6 presentation](../android/app/src/main/java/org/framechanics/app/p6/P6ProductSubmitController.kt) retains a bounded set of anonymous candidates, and low-light admission can withhold visual motion entirely. Neither feature coherence nor region overlap proves physical-object identity. The P26/P27 bottle audit found the selected track on the annotated object in 0/7 reviewed visible frames, including a static-door failure. The offline retention experiment reached 3/7 candidate overlap, but four frames still lacked it and no RC9 physical tracking score was established. [Audit and figure](../evidence/tracking/)

## Conditional translational mechanics

Under a brief, isolated two-body impulse with correct persistent participants in a common frame, `m_A Δv_A + m_B Δv_B ≈ 0`. If the velocity-change vectors are opposite and significant relative to fit uncertainty, the ratio `m_A/m_B` may be constrained. The common transformation `(m_A,m_B,J) → (λm_A,λm_B,λJ)` leaves the ideal velocity changes unchanged for any `λ>0`; absolute mass is structurally unidentified without an independent anchor. External impulse, rotation, wrong identity or camera error can break the simple model.

The [P12 estimator](../android/app/src/main/java/org/framechanics/app/p12/P12RelativeMassEngine.kt) requires two continuous candidates with at least three samples on each side of an event in 350 ms fit windows, bounded camera motion and a comparable audio clock when an audio interval is used. It fits a positive ratio from the two image-plane velocity-change vectors, checks magnitude versus fit error, near-opposite direction (`cosine ≤ -0.95`) and standardized residual (`≤2.5`). The reported interval uses a first-order fit-variance propagation and is explicitly **model-dependent**. The model does not identify absolute grams. Three constructed ratio MP4s passed selected end-to-end device assertions; a fourth ambiguous three-body MP4 correctly refused. The logs do not preserve the exact estimated ratios, and these fixtures do not validate real-object reconstruction. [Tests and logs](../evidence/physics/)

For a one-body rebound against an assumed passive stationary environment, an effective normal restitution is `e = -v_after,n/v_before,n`, dimensionless. RC9's [P22 estimator](../android/app/src/main/java/org/framechanics/app/p22/P22WallImpactEngine.kt) uses the image-plane velocity-change direction as a **normal proxy**, not a detected 3D wall normal. It checks one continuous candidate, pre/post fit coverage, reversal significance, tangential consistency and a passive-range condition. It reports no mass or impulse without independent calibration and withholds the estimate in a constructed two-body ambiguity fixture. The accepted rebound fixture has declared truth `e=0.5`; its device log records assertion PASS, not the exact app value. This is conditional software validation, not measured restitution of a real material. [Fixture](../testdata/p22_e2e/p22_wall_impact_rebound.truth.json) · [test](../android/app/src/androidTest/java/org/framechanics/app/p22/P22WallImpactMediaEndToEndTest.kt)

## Uncertainty, observability and admissibility

Uncertainty in pixel localization, association, frame timing, scale, camera state, acoustic onset, physical source and model choice cannot be collapsed into one optimizer error bar. RC9 reports some local fit-based intervals and source/provenance diagnostics, but these intervals do **not** establish empirically calibrated coverage across real recordings. A 10 ms RMS bin is a measurement window, not a confidence interval. A candidate timing interval is not an exact contact instant. [Detailed uncertainty specification](UNCERTAINTY_IDENTIFIABILITY.md) · [NIST measurement uncertainty guide](https://www.nist.gov/itl/sed/topic-areas/measurement-uncertainty)

The Results screen can withhold metric velocity without scale, absolute mass without a calibrated anchor, and image motion under insufficient illumination. A/B/C did not yield an admissible body pair. These outcomes preserve the distinction between a software stage executing and a physical quantity being identified. [Actual A/B/C/D record](../evidence/rc9/RC9-A-B-C-D-RESULTS.md)

## Physics references

- [OpenStax, Simple Harmonic Motion](https://openstax.org/books/university-physics-volume-1/pages/15-1-simple-harmonic-motion) for the ideal frequency dependence.
- [OpenStax, Conservation of Linear Momentum](https://openstax.org/books/university-physics-volume-1/pages/9-3-conservation-of-linear-momentum) for the isolated-system relation.
- [OpenStax, Inelastic Collisions in One Dimension](https://openstax.org/books/college-physics-ap-courses-2e/pages/8-5-inelastic-collisions-in-one-dimension) for ideal collision models.

These were checked while preparing this publication snapshot. They are explanations of established physics, not evidence of historical project authorship or proof of RC9 physical accuracy.
