# Development history and source provenance

![Timeline of dated retained audits and commits](../visuals/development_timeline.svg)

*Dates are taken from original audit folders and commit metadata, not an invented full Git history. [Figure sources](../visuals/README.md).*

The retained [RC6 analysis](../evidence/development/RC6-analysis-interface.png) and [RC6 Results](../evidence/development/RC6-results-interface.png) screenshots are genuine earlier phone interfaces. They show how scientific refusals appeared before RC9; they are not designs or screenshots recreated from the current UI.

This is a publication snapshot of the verified RC9 source, not a replay of the complete development Git history. The original repository and archives remain on the owner's machine. The local Git root begins at a P30 checkpoint on 2026-11-21; earlier P-stage details come from retained original receipts, not fabricated commits. The publication copy intentionally has no imported `.git` directory because the full private history has not been cleared for release.

| Stage | Observation or decision | Original evidence |
| --- | --- | --- |
| P26/P27 bottle audit, October 2026 | A selected region failed the visible-bottle reference: 0/7 positive-frame hits; two late samples mapped to static door/wood. P27 feature admission and linking worked in seven reviewed frames, but final selection covered none. | [annotation and stage audits](../evidence/tracking/), [contact sheet](../evidence/tracking/P26-original-candidate-contact-sheet.png) |
| Candidate retention experiment | An offline evaluator retaining 15 eligible anonymous candidates gave candidate overlap on 3/7 reviewed frames rather than 0/7 for one selected winner; four frames stayed uncovered. RC9 production separately retains up to 16 anonymous candidates, but the evaluator's 3/7 result is not a measured RC9 device score and does not establish object identity. | [bounded retention result](../evidence/tracking/bounded_retention_evaluation_20261025.json) · [RC9 code](../android/app/src/main/java/org/framechanics/app/p6/P6ProductSubmitController.kt) |
| Near-black correction | Apparent visual features in poor illumination led to a guard that withholds unsupported visual motion while retaining audio. | [actual Git patch](../evidence/development/diff-near-black-refusal.patch), [RC6 original screen](../evidence/development/RC6-results-interface.png) |
| RC8, commit `8de5905` | Added a bounded PCM RMS timeline and product presentation. | [actual Git patch](../evidence/development/diff-acoustic-rms-timeline.patch) |
| RC9, commit `a453352aa7e1586d0ab7cdeb49c9c826acea6e31` | Removed redundant full-frame luma copying. Exact serialized arrays matched RC8 on A/B/C/D; single-run bright average decreased 61.19→50.64 s, while D slowed. | [actual Git patch](../evidence/development/diff-rc9-direct-luma.patch), [device receipt](../evidence/rc9/RC9-device-validation.json) |
| December 2026 packaging | Selected host/device tests passed, source archive was sanitized, and private recorded evidence remained outside the shareable source. | [RC9 Results](../evidence/rc9/RC9-A-B-C-D-RESULTS.md), [source scope](../evidence/rc9/SOURCE_SCOPE.md) |

Original source archive SHA-256: `2BB8FD129A1BD53968A59ACB87DD7C89B6F92668115E51D1D7049FB708DD2B6F`. The original P34 build manifest records 399 source/build inputs with SHA-256 `584DD05965C9FFC21E9027702916D141418944F41072B98C6292D75A42D54066`. This publication snapshot excludes the three private-evidence JVM tests listed in [SOURCE_SCOPE.md](../evidence/rc9/SOURCE_SCOPE.md) and all machine-local launchers; no Android production or Gradle build input was intentionally changed. Its selected historical patches are genuine `git diff` outputs, with commits identified in the patch headers. They do not attribute individual authorship.
