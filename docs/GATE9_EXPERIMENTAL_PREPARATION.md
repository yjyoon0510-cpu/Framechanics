# Gate 9 experimental-validation preparation

Gate 9 is not complete. This document defines the future held-out experimental infrastructure; P1-P9 in `docs/DEFERRED_PHYSICAL_VALIDATION.md` remain the executable device campaign.

## Machine-checkable campaign pre-registration

Before collecting a future-phone trial, copy `validation/gate9/campaign_manifest_template.json` into that new evidence envelope, replace all `NOT_RECORDED`/template values, preregister positive per-family trial counts, independent held-out trial IDs, and a justified sample-size/coverage-precision design, then run:

```text
python tools/validate_gate9_campaign.py PATH_TO_NEW_CAMPAIGN_MANIFEST.json
```

The template is intentionally invalid until those fields, the new-device/build identity, annotation location, and new evidence root are replaced. The validator checks campaign structure only: it requires new-device separation from the frozen Samsung roots, all seven trial families, positive family allocations, an internally consistent independent held-out count, declared coverage precision and categorical-calibration justification, the declared held-out strata and metrics, independent ground-truth uncertainty fields, validation-only PTS/sample annotations, and disjoint training/held-out IDs. It rejects a premature `EXPERIMENTALLY_VALIDATED` or `PHYSICALLY_VERIFIED` status. A passing manifest is neither evidence that the chosen sample size is statistically adequate nor a scientific result; the preregistered justification must be reviewed before collection.

## Ground-truth procedures

| Quantity | Procedure | Ground-truth uncertainty |
|---|---|---|
| Geometric scale/dimensions | Ruler or calibrated scale board in scene; independently measure object dimensions. | Mark spacing and placement/readout uncertainty. |
| Mass/mass ratio | Calibrated kitchen/laboratory scale with repeat readings. | Scale resolution, repeatability, tare, and rounding. |
| Trajectory/timing | External high-speed/reference video or controlled timing marker where available. | Synchronization, exposure/readout, and annotation interval. |
| Rotation | Asymmetric visible marker and high-speed reference where needed. | Marker localization/symmetry and frame-timing uncertainty. |
| Contact/support condition | Written scene protocol plus repeated trial labels; use force/impact instrumentation when available. | Contact-time resolution and observer disagreement. |
| Audio | Clean and contamination conditions, microphone distance/orientation record, optional calibrated recorder. | Microphone calibration/placement and room/support variability. |

## Held-out strata

Pre-register distinct objects, scenes, camera-motion levels, occlusion levels, clean/noisy/speech audio, body count, support-contact type, and device. Do not tune on the held-out stratum. Report point error, interval coverage, categorical alternative calibration when validated, abstention/failure correctness, and model discrepancy separately.

## Minimum trial families

1. Known scale and simple one/two-body trajectories.
2. Known mass ratios and calibrated absolute anchors.
3. Central and off-center impacts with observable rotation.
4. Support/friction/bounce conditions and external-force controls.
5. Three-body and unresolved-order conditions.
6. Repeated impacts/modes under clean, speech/noise, and overlapping-source audio.
7. Camera motion and temporary occlusion controls.

No result receives `EXPERIMENTALLY_VALIDATED` before these procedures, uncertainties, pre-registered metrics, and held-out results are retained in a new-device evidence envelope.

Every P4–P8 trial must retain the verified cross-gate lineage graph and typed calibration artifacts used by its result. The campaign validator's structural checks do not validate those measurements; experimental review must additionally verify artifact integrity, scope, ground-truth independence, and that no synthetic evidence entered a physical result.
