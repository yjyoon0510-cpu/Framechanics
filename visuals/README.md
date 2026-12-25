# Visuals and source evidence

Figures use a light opaque background, dark text and restrained color so labels remain legible in GitHub light and dark modes. [render_figures.py](../tools/render_figures.py) regenerates the seven SVGs from included evidence using Matplotlib (`python -m pip install matplotlib`, then `python tools/render_figures.py` from the root); it does not run Android or a physical experiment. The PNG assets are original copies or decoded synthetic stills, not re-created app interfaces.

| Visual | Source and significance | Evidence class |
| --- | --- | --- |
| [architecture.svg](architecture.svg) | [RC9 source map](../docs/ARCHITECTURE.md), especially [P6 controller](../android/app/src/main/java/org/framechanics/app/p6/P6ProductSubmitController.kt). Shows implemented stages and the observation/interpretation boundary. | Implementation diagram |
| [identifiability.svg](identifiability.svg) | Ideal frequency and isolated impulse equations in [scientific foundations](../docs/SCIENTIFIC_FOUNDATIONS.md). Explains structural ambiguities; no data were fitted. | Theoretical illustration |
| [tracking_stage.svg](tracking_stage.svg) | [P27 original stage counts](../evidence/tracking/P27-original-feature-attribution-evaluation.json) and [offline retention experiment](../evidence/tracking/bounded_retention_evaluation_20261025.json). Shows all seven visible reference frames, including failures. | Real-recording audit plus offline evaluator |
| [acoustic_timing.svg](acoustic_timing.svg) | [Persisted RC9 field extract](../evidence/rc9/archived_app_outputs_selected.json) and [independent PCM decode](../evidence/rc9/independent_ab_pcm_rms.json). Displays 10 ms digital RMS windows and +400 ms bin-start shift. | Synthetic timing validation |
| [physics_fixtures.svg](physics_fixtures.svg) | [P12](../evidence/physics/P12MassRatioMediaEndToEndTest-RC9-device-log.txt) and [P22](../evidence/physics/P22WallImpactMediaEndToEndTest-RC9-device-log.txt) device logs plus [fixture truth](../testdata/p12_e2e/). Logs record PASS, not exact inferred values. | Constructed fixture validation |
| [performance.svg](performance.svg) | [Original RC9 receipt](../evidence/rc9/RC9-device-validation.json). One run per clip, including the dark D regression. | Device timing observation |
| [development_timeline.svg](development_timeline.svg) | [P26/P27 audit](../evidence/tracking/), retained [Git patch dates](../evidence/development/) and [RC9 receipt](../evidence/rc9/). Not a reconstructed full commit history. | Historical summary |
| [A-frame45-decoded.png](A-frame45-decoded.png), [D-frame45-decoded.png](D-frame45-decoded.png) | Decoded frame 45 from the included synthetic [A](../testdata/synthetic_abcd/media/A.mp4) and [D](../testdata/synthetic_abcd/media/D.mp4) MP4s, saved losslessly for explanation. | Synthetic input stills |

Original unaltered [RC9 screenshots](../evidence/rc9/) and the approved [P26 candidate contact sheet](../evidence/tracking/P26-original-candidate-contact-sheet.png) live in `evidence/` with [original SHA-256 provenance](../evidence/ORIGINS.json). The contact sheet comes from a real indoor scene, not a synthetic render.
