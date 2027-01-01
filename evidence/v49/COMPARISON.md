# RC9 to v49: measured outcomes

All ratios below are **initially left / initially right**. The reference is independently decoded from synthetic disk colors by the included evaluator. The app values come from original saved Android JSON, not from the video generator. The ranges are the app's conditional 95% velocity-error profiles, not experimentally calibrated physical uncertainty.

| Clip | Independent rendered reference | Saved v49 app ratio [range] | Relative ratio error | Identity switch samples |
| --- | ---: | --- | ---: | ---: |
| A | 2.00036 | 1.99746 [1.83802, 2.18022] | 0.15% | 0 |
| B | 2.00036 | 1.99746 [1.83802, 2.18022] | 0.15% | 0 |
| C | 1.00016 | 1.02712 [0.95487, 1.10499] | 2.70% | 0 |
| H | 0.66606 | 0.66279 [0.57155, 0.76241] | 0.49% | 0 |

The v49 C range includes 1, so Results does **not** identify a heavier side. A/B identify initially left as heavier; silent H identifies initially right as heavier. D is near black and retains no visual mass estimate. RC9 had no admissible two-object pair for A/B/C; a comparable RC9 body identity-switch count, disk-center error, object velocity error or mass-ratio error is **undefined**, not zero. RC9's 126 A/B visual feature trajectories were not the two disk bodies.

| Clip | v49 left pre/post source-pixel velocity error (px/s) | Right pre/post error (px/s) | Median left/right center error (source px) |
| --- | --- | --- | --- |
| A | -0.28, -0.44 | -0.25, -0.26 | 1.95, 2.00 |
| B | -0.28, -0.44 | -0.25, -0.26 | 1.95, 2.00 |
| C | -3.91, +0.84 | -0.25, -0.28 | 2.01, 2.06 |
| H | +0.18, -0.35 | +0.01, -0.07 | 2.03, 1.98 |

The app fits velocities in its declared 320 × 180 raster. The scorer multiplies them by two before comparison with independently fitted centers in the 640 × 360 encoded media. Errors are app minus reference. Each track had **87 scored positions in A, B and H, and 88 in C**. At none of those scored positions was the reported center closer to the other synthetic disk's independently decoded center; this is the limited meaning of zero detected identity switches. It does not establish identity reliability on arbitrary recordings.

Both RC9 and v49 measured A's strongest complete 10 ms audio RMS bin as **1.500–1.510 s**, B's as **1.900–1.910 s**, yielding B−A **+400,000 µs**. The independent encoded reference specifies a +400 ms shift; the bin-start error is 0 ms. This is not exact sound onset or physical contact time. Without within-bin timing, the corresponding time difference can lie in 390–410 ms. C and D retained A's 1.500–1.510 s audio bin. H is silent and produced no audio result.

v49 reported conditional A/B ratios 1.99746 [1.83802, 2.18022], C 1.02712 [0.95487, 1.10499], and H 0.66279 [0.57155, 0.76241]. These values and all table numbers are read from [the independent score](v49_saved_results_score.json), reproducible with [the evaluator](../../validation/two_object/score_saved_results.py) and [original saved records](records/). RC9 observations are in [the archived RC9 evidence](../rc9/).

RC9 A/B/C single-run Analyze times were 44.59, 43.68 and 63.65 s (mean 50.64 s), D 43.77 s. The v49 tap-to-saved-result upper bounds were A 133.8, B 133.9, C 132.8, D 74.2, H 139.2 s **including UI polling and JSON retrieval**. These are not method-matched timings and do not establish a precise speed ratio. The v49 delay remains a practical limitation.
